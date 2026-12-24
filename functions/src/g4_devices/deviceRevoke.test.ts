/**
 * Unit & HTTP integration tests for C22 remote device revocation (`deviceRevokeCore`,
 * `handleRevokeDeviceHttp`, and `standaloneServer` `/devices/revoke` route).
 */

import * as assert from "node:assert/strict";
import type { AddressInfo } from "node:net";
import { describe, it } from "node:test";
import {
  revokePairedDeviceCore,
  validateDeviceRevokeRequest,
  type DeviceRevokeDeps,
  type DeviceRevokeStore,
  type PairedDeviceSnapshot,
} from "./deviceRevokeCore";
import { handleRevokeDeviceHttp, type DeviceRevokeHttpDeps } from "./revokeDevice";
import { createStandalonePushServer } from "../g4_push/standaloneServer";
import type { HttpLikeResponse } from "../shared/httpAuthMiddleware";

const NOW = 1_766_500_000_000;
const HOUSEHOLD = "household-demo-001";
const OWNER = "uid-owner";
const HELPER = "uid-helper";
const STRANGER = "uid-stranger";

interface MemoryDeviceFixture {
  deps: DeviceRevokeDeps;
  httpDeps: DeviceRevokeHttpDeps;
  devices: Map<string, PairedDeviceSnapshot>;
  activeGrants: Set<string>;
  revokedAuthUids: string[];
  deletedFcmTokens: Array<{ uid: string; tokenId: string }>;
  audits: Array<{ actorUid: string; deviceId: string }>;
}

function createMemoryFixture(): MemoryDeviceFixture {
  const devices = new Map<string, PairedDeviceSnapshot>([
    [
      "dev-helper-01",
      {
        deviceId: "dev-helper-01",
        householdId: HOUSEHOLD,
        ownerAccountId: OWNER,
        pairedAccountId: HELPER,
        status: "ACTIVE",
        fcmTokenId: "fcm-helper-dev-01",
      },
    ],
    [
      "dev-owner-01",
      {
        deviceId: "dev-owner-01",
        householdId: HOUSEHOLD,
        ownerAccountId: OWNER,
        pairedAccountId: OWNER,
        status: "ACTIVE",
        fcmTokenId: "fcm-owner-dev-01",
      },
    ],
  ]);

  const activeGrants = new Set<string>([`HOUSEHOLD__${HOUSEHOLD}__${HELPER}`]);
  const revokedAuthUids: string[] = [];
  const deletedFcmTokens: Array<{ uid: string; tokenId: string }> = [];
  const audits: Array<{ actorUid: string; deviceId: string }> = [];

  const store: DeviceRevokeStore = {
    getHouseholdOwner: async (hId) => (hId === HOUSEHOLD ? OWNER : null),
    getPairedDevice: async (hId, dId) => {
      if (hId !== HOUSEHOLD) return null;
      return devices.get(dId) ?? null;
    },
    markDeviceRevoked: async (_hId, dId) => {
      const existing = devices.get(dId);
      if (!existing) throw new Error("DEVICE_NOT_FOUND");
      if (existing.status === "REVOKED") return { alreadyRevoked: true };
      devices.set(dId, { ...existing, status: "REVOKED" });
      return { alreadyRevoked: false };
    },
    revokeHouseholdGrantIfActive: async (hId, uid) => {
      const key = `HOUSEHOLD__${hId}__${uid}`;
      if (!activeGrants.has(key)) return false;
      activeGrants.delete(key);
      return true;
    },
    deleteDeviceFcmToken: async (uid, tokenId) => {
      deletedFcmTokens.push({ uid, tokenId });
    },
    revokeUserRefreshTokens: async (uid) => {
      revokedAuthUids.push(uid);
      return true;
    },
    appendRevocationAudit: async (_owner, actorUid, _hId, deviceId) => {
      audits.push({ actorUid, deviceId });
    },
  };

  const deps: DeviceRevokeDeps = { store, now: () => NOW };
  const httpDeps: DeviceRevokeHttpDeps = {
    ...deps,
    verifyIdToken: async (token) => (token === "token-owner" ? OWNER : token === "token-stranger" ? STRANGER : HELPER),
  };

  return { deps, httpDeps, devices, activeGrants, revokedAuthUids, deletedFcmTokens, audits };
}

describe("C22 Remote Device Revocation Core & Render HTTP Route (#114)", () => {
  it("validates payload allowlist and rejects disallowed PHI keys", () => {
    const dirty = validateDeviceRevokeRequest({
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
      patientDiagnosis: "forbidden",
    });
    assert.equal(dirty.ok, false);
    if (!dirty.ok) assert.equal(dirty.code, "DISALLOWED_KEYS");

    const badId = validateDeviceRevokeRequest({
      householdId: "../evil",
      deviceId: "dev-helper-01",
    });
    assert.equal(badId.ok, false);
  });

  it("allows household owner to remotely revoke helper device, revokes grant + auth tokens + FCM + audit, and is idempotent", async () => {
    const f = createMemoryFixture();

    const res1 = await revokePairedDeviceCore(f.deps, OWNER, {
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
      reason: "Kết thúc đợt hỗ trợ",
    });
    assert.equal(res1.ok, true);
    if (!res1.ok) return;
    assert.equal(res1.deviceStatus, "REVOKED");
    assert.equal(res1.alreadyRevoked, false);
    assert.equal(res1.grantRevoked, true);
    assert.equal(res1.refreshTokensRevoked, true);
    assert.equal(f.devices.get("dev-helper-01")?.status, "REVOKED");
    assert.equal(f.activeGrants.size, 0);
    assert.deepEqual(f.revokedAuthUids, [HELPER]);
    assert.deepEqual(f.deletedFcmTokens, [{ uid: HELPER, tokenId: "fcm-helper-dev-01" }]);
    assert.equal(f.audits.length, 1);

    // Retry is idempotent: returns 200 alreadyRevoked=true without double-auditing
    const res2 = await revokePairedDeviceCore(f.deps, OWNER, {
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
    });
    assert.equal(res2.ok, true);
    if (!res2.ok) return;
    assert.equal(res2.alreadyRevoked, true);
    assert.equal(f.audits.length, 1);
  });

  it("blocks strangers with 403 and returns 404 for unknown device; self-unlink keeps own auth session intact", async () => {
    const f = createMemoryFixture();

    const strangerRes = await revokePairedDeviceCore(f.deps, STRANGER, {
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
    });
    assert.equal(strangerRes.ok, false);
    if (!strangerRes.ok) assert.equal(strangerRes.status, 403);
    assert.equal(f.devices.get("dev-helper-01")?.status, "ACTIVE");

    const missingRes = await revokePairedDeviceCore(f.deps, OWNER, {
      householdId: HOUSEHOLD,
      deviceId: "dev-unknown",
    });
    assert.equal(missingRes.ok, false);
    if (!missingRes.ok) assert.equal(missingRes.status, 404);

    // Self-unlink by paired account marks device revoked without killing their own login
    const selfRes = await revokePairedDeviceCore(f.deps, HELPER, {
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
    });
    assert.equal(selfRes.ok, true);
    if (!selfRes.ok) return;
    assert.equal(selfRes.refreshTokensRevoked, false);
    assert.equal(selfRes.grantRevoked, false);
    assert.equal(f.revokedAuthUids.length, 0);
  });

  it("enforces HTTP auth (401), method guard (405), and live standaloneServer /devices/revoke route", async () => {
    const f = createMemoryFixture();

    let statusCode = 0;
    const captureRes: HttpLikeResponse = {
      status(code: number) {
        statusCode = code;
        return captureRes;
      },
      json() {
        // no-op
      },
    };
    await handleRevokeDeviceHttp({ method: "GET", headers: {}, body: {} }, captureRes, f.httpDeps);
    assert.equal(statusCode, 405);

    const server = createStandalonePushServer(undefined, {
      deviceRevokeDeps: f.httpDeps,
      verifyIdToken: async (token) => ({ uid: await f.httpDeps.verifyIdToken(token) }),
    });
    await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", () => resolve()));
    const { port } = server.address() as AddressInfo;
    const baseUrl = `http://127.0.0.1:${port}`;

    try {
      const unauth = await fetch(`${baseUrl}/devices/revoke`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ householdId: HOUSEHOLD, deviceId: "dev-helper-01" }),
      });
      assert.equal(unauth.status, 401);

      const forbidden = await fetch(`${baseUrl}/devices/revoke`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer token-stranger",
        },
        body: JSON.stringify({ householdId: HOUSEHOLD, deviceId: "dev-helper-01" }),
      });
      assert.equal(forbidden.status, 403);

      const ok = await fetch(`${baseUrl}/devices/revoke`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer token-owner",
        },
        body: JSON.stringify({ householdId: HOUSEHOLD, deviceId: "dev-helper-01" }),
      });
      assert.equal(ok.status, 200);
      const body = (await ok.json()) as Record<string, unknown>;
      assert.equal(body.ok, true);
      assert.equal(body.status, "REVOKED");
      assert.equal(body.grantRevoked, true);
    } finally {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });
});
