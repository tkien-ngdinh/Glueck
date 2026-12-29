/**
 * Unit & HTTP integration tests for Supabase Private Storage Proxy (#129).
 * Covers C02 PROFILE / HOUSEHOLD / CARE_CHAT authorization, SHA-256 verification,
 * short-lived signed URLs, proxy download, and immediate 403 after grant revocation.
 */

import * as assert from "node:assert/strict";
import { createHash } from "crypto";
import type { AddressInfo } from "node:net";
import { describe, it } from "node:test";
import { createStandalonePushServer } from "../g4_push/standaloneServer";
import {
  type ChannelMemberSnapshot,
  type ChannelMetaSnapshot,
  type StorageAuthStore,
  type StorageBucketAdapter,
  type StorageGrantSnapshot,
  type StorageObjectMetadata,
} from "./storageCore";
import { createStorageRoutes } from "./storageRoutes";

const NOW = 1_766_900_000_000;

function createMemoryStorageEnv() {
  const owners = {
    profiles: new Map<string, string>([["profile-1", "uid-owner"]]),
    households: new Map<string, string>([["hh-1", "uid-owner"]]),
  };
  const grants = new Map<string, StorageGrantSnapshot>();
  const activeDevices = new Set<string>(["hh-1::dev-active"]);
  const channels = new Map<string, ChannelMetaSnapshot>([
    ["ch-family", { channelId: "ch-family", type: "FAMILY", profileId: null, ownerAccountId: "uid-owner" }],
    ["ch-eng", { channelId: "ch-eng", type: "CARE_ENGAGEMENT", profileId: "profile-1", ownerAccountId: "uid-owner" }],
  ]);
  const members = new Map<string, ChannelMemberSnapshot>([
    ["ch-family::uid-owner", { accountId: "uid-owner", role: "OWNER", joinedAtEpochMillis: NOW - 1000, removedAtEpochMillis: null }],
    ["ch-family::uid-member", { accountId: "uid-member", role: "MEMBER", joinedAtEpochMillis: NOW - 1000, removedAtEpochMillis: null }],
    ["ch-family::uid-removed", { accountId: "uid-removed", role: "MEMBER", joinedAtEpochMillis: NOW - 2000, removedAtEpochMillis: NOW - 500 }],
    ["ch-eng::uid-helper", { accountId: "uid-helper", role: "EXTERNAL_HELPER", joinedAtEpochMillis: NOW - 1000, removedAtEpochMillis: null }],
  ]);
  const objects = new Map<string, StorageObjectMetadata>();
  const blobs = new Map<string, Buffer>();

  const store: StorageAuthStore = {
    getProfileOwner: async (id) => owners.profiles.get(id) ?? null,
    getHouseholdOwner: async (id) => owners.households.get(id) ?? null,
    getGrant: async (t, id, uid) => grants.get(`${t}__${id}__${uid}`) ?? null,
    isPairedDeviceActive: async (hh, dev) => activeDevices.has(`${hh}::${dev}`),
    getChannelMeta: async (id) => channels.get(id) ?? null,
    getChannelMember: async (ch, uid) => members.get(`${ch}::${uid}`) ?? null,
    getObjectMetadata: async (id) => objects.get(id) ?? null,
    saveObjectMetadata: async (meta) => void objects.set(meta.objectId, structuredClone(meta)),
    markObjectDeleted: async (id, _uid, nowMs) => {
      const existing = objects.get(id);
      if (existing) objects.set(id, { ...existing, status: "DELETED", updatedAtEpochMillis: nowMs });
    },
  };

  const bucket: StorageBucketAdapter = {
    uploadObject: async (p, bytes) => void blobs.set(p, Buffer.from(bytes)),
    createSignedDownloadUrl: async (p, ttl) => `https://supabase.example.invalid/storage/v1/object/sign/glueck-private/${p}?token=short&exp=${ttl}`,
    downloadObjectBytes: async (p) => {
      const b = blobs.get(p);
      if (!b) throw new Error("missing");
      return Buffer.from(b);
    },
    deleteObject: async (p) => void blobs.delete(p),
  };

  const server = createStandalonePushServer(undefined, {
    extraRoutes: createStorageRoutes({ store, bucket, now: () => NOW }),
    verifyIdToken: async (token) => {
      if (!token.startsWith("tok-")) throw new Error("auth/invalid");
      return { uid: token.slice(4) };
    },
  });

  return { server, grants, activeDevices, objects, blobs };
}

async function withServer(
  server: ReturnType<typeof createStandalonePushServer>,
  run: (post: (path: string, uid: string | null, body: unknown) => Promise<{ status: number; json: any }>) => Promise<void>,
) {
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  const post = async (p: string, uid: string | null, body: unknown) => {
    const res = await fetch(`${base}${p}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(uid ? { Authorization: `Bearer tok-${uid}` } : {}),
      },
      body: JSON.stringify(body),
    });
    return { status: res.status, json: await res.json() };
  };
  try {
    await run(post);
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
}

describe("Supabase Private Storage Proxy (/storage/*)", () => {
  it("rejects unauthenticated requests with 401", async () => {
    const { server } = createMemoryStorageEnv();
    await withServer(server, async (post) => {
      const res = await post("/storage/download", null, { objectId: "obj-1" });
      assert.equal(res.status, 401);
      assert.equal(res.json.error, "UNAUTHENTICATED");
    });
  });

  it("uploads with SHA-256, downloads with active C02 grant, and immediately returns 403 after revocation", async () => {
    const { server, grants } = createMemoryStorageEnv();
    const content = Buffer.from("Glueck C01 medical document sample bytes", "utf8");
    const sha256 = createHash("sha256").update(content).digest("hex");

    grants.set("PROFILE__profile-1__uid-caregiver", {
      targetType: "PROFILE",
      profileId: "profile-1",
      ownerAccountId: "uid-owner",
      granteeAccountId: "uid-caregiver",
      role: "FAMILY_CAREGIVER",
      status: "ACTIVE",
      engagementId: null,
      pairedDeviceId: null,
      effectiveFromMs: NOW - 10_000,
      expiresAtMs: NOW + 60_000,
      scopes: { PROFILE_CORE: ["READ", "WRITE"] },
    });

    await withServer(server, async (post) => {
      const up = await post("/storage/upload", "uid-caregiver", {
        targetType: "PROFILE",
        targetId: "profile-1",
        scope: "PROFILE_CORE",
        mimeType: "text/plain",
        contentBase64: content.toString("base64"),
        expectedSha256: sha256,
      });
      assert.equal(up.status, 200);
      assert.equal(up.json.sha256, sha256);
      const objectId = up.json.objectId;

      // Short-lived signed URL download
      const dlSigned = await post("/storage/download", "uid-caregiver", { objectId, expiresInSeconds: 9999 });
      assert.equal(dlSigned.status, 200);
      assert.equal(dlSigned.json.expiresInSeconds, 300); // capped at 300s
      assert.equal(dlSigned.json.sha256, sha256);
      assert.match(dlSigned.json.signedUrl, /object\/sign\/glueck-private/);

      // Proxy byte download matches exact SHA-256
      const dlProxy = await post("/storage/download", "uid-caregiver", { objectId, mode: "proxy" });
      assert.equal(dlProxy.status, 200);
      const downloadedSha = createHash("sha256").update(Buffer.from(dlProxy.json.contentBase64, "base64")).digest("hex");
      assert.equal(downloadedSha, sha256);

      // Non-owner cannot delete
      const delCaregiver = await post("/storage/delete", "uid-caregiver", { objectId });
      assert.equal(delCaregiver.status, 403);

      // Revoke grant -> immediate 403 Forbidden
      grants.set("PROFILE__profile-1__uid-caregiver", {
        ...grants.get("PROFILE__profile-1__uid-caregiver")!,
        status: "REVOKED",
      });
      const dlAfterRevoke = await post("/storage/download", "uid-caregiver", { objectId });
      assert.equal(dlAfterRevoke.status, 403);
      assert.equal(dlAfterRevoke.json.error, "FORBIDDEN");

      // Owner can still delete
      const delOwner = await post("/storage/delete", "uid-owner", { objectId });
      assert.equal(delOwner.status, 200);
      assert.equal(delOwner.json.deleted, true);
    });
  });

  it("enforces HOUSEHOLD SHARED_ASSETS paired device active check and CARE_CHAT ChannelMembership", async () => {
    const { server, grants, activeDevices } = createMemoryStorageEnv();
    const imgBytes = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);

    grants.set("HOUSEHOLD__hh-1__uid-helper", {
      targetType: "HOUSEHOLD",
      profileId: "hh-1",
      ownerAccountId: "uid-owner",
      granteeAccountId: "uid-helper",
      role: "EXTERNAL_HELPER",
      status: "ACTIVE",
      engagementId: null,
      pairedDeviceId: "dev-active",
      effectiveFromMs: NOW - 10_000,
      expiresAtMs: null,
      scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
    });

    await withServer(server, async (post) => {
      // Paired active device succeeds
      const hhUp = await post("/storage/upload", "uid-helper", {
        targetType: "HOUSEHOLD",
        targetId: "hh-1",
        scope: "SHARED_ASSETS",
        mimeType: "image/png",
        contentBase64: imgBytes.toString("base64"),
      });
      assert.equal(hhUp.status, 200);

      // Revoking paired device blocks subsequent download
      activeDevices.delete("hh-1::dev-active");
      const hhDlRevoked = await post("/storage/download", "uid-helper", { objectId: hhUp.json.objectId });
      assert.equal(hhDlRevoked.status, 403);

      // CARE_CHAT family channel: active member can upload, removed member gets 403
      const chUp = await post("/storage/upload", "uid-member", {
        targetType: "CHANNEL",
        targetId: "ch-family",
        scope: "CARE_CHAT",
        mimeType: "image/png",
        contentBase64: imgBytes.toString("base64"),
      });
      assert.equal(chUp.status, 200);

      const chRemoved = await post("/storage/download", "uid-removed", { objectId: chUp.json.objectId });
      assert.equal(chRemoved.status, 403);

      // CARE_ENGAGEMENT channel requires BOTH ChannelMembership AND C02 CARE_CHAT profile grant
      const engDenied = await post("/storage/upload", "uid-helper", {
        targetType: "CHANNEL",
        targetId: "ch-eng",
        scope: "CARE_CHAT",
        mimeType: "image/png",
        contentBase64: imgBytes.toString("base64"),
      });
      assert.equal(engDenied.status, 403);
    });
  });

  it("rejects mismatched SHA-256 and unsupported MIME types", async () => {
    const { server } = createMemoryStorageEnv();
    await withServer(server, async (post) => {
      const badMime = await post("/storage/upload", "uid-owner", {
        targetType: "PROFILE",
        targetId: "profile-1",
        scope: "PROFILE_CORE",
        mimeType: "application/x-msdownload",
        contentBase64: Buffer.from("abc").toString("base64"),
      });
      assert.equal(badMime.status, 400);
      assert.equal(badMime.json.error, "UNSUPPORTED_MEDIA_TYPE");

      const badSha = await post("/storage/upload", "uid-owner", {
        targetType: "PROFILE",
        targetId: "profile-1",
        scope: "PROFILE_CORE",
        mimeType: "text/plain",
        contentBase64: Buffer.from("abc").toString("base64"),
        expectedSha256: "0".repeat(64),
      });
      assert.equal(badSha.status, 400);
      assert.equal(badSha.json.error, "SHA256_MISMATCH");
    });
  });
});
