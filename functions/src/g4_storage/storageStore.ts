/**
 * Firestore Admin C02 store + Supabase Private Storage REST adapter (#129).
 * Uses Node 20 built-in fetch (zero extra npm dependencies, Zero-Blaze $0).
 */

import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import {
  StorageRouteError,
  type ChannelMemberSnapshot,
  type ChannelMetaSnapshot,
  type StorageAuthStore,
  type StorageBucketAdapter,
  type StorageGrantSnapshot,
  type StorageObjectMetadata,
} from "./storageCore";

export interface SupabaseStorageConfig {
  url: string;
  serviceRoleKey: string;
  bucket: string;
}

export type FetchLike = (
  url: string,
  init?: {
    method?: string;
    headers?: Record<string, string>;
    body?: string | Uint8Array;
    signal?: AbortSignal;
  },
) => Promise<{
  ok: boolean;
  status: number;
  json(): Promise<unknown>;
  text(): Promise<string>;
  arrayBuffer(): Promise<ArrayBuffer>;
}>;

export function readSupabaseStorageConfig(): SupabaseStorageConfig | null {
  const url = process.env.SUPABASE_URL?.trim().replace(/\/+$/, "");
  const serviceRoleKey = process.env.SUPABASE_SERVICE_ROLE_KEY?.trim();
  const bucket = process.env.SUPABASE_STORAGE_BUCKET?.trim() || "glueck-private";
  if (!url || !serviceRoleKey) return null;
  return { url, serviceRoleKey, bucket };
}

function toEpochMillis(raw: unknown): number | null {
  if (raw instanceof Timestamp) return raw.toMillis();
  if (typeof raw === "number" && Number.isFinite(raw)) return raw;
  return null;
}

function encodeStoragePath(storagePath: string): string {
  return storagePath
    .split("/")
    .map((segment) => encodeURIComponent(segment))
    .join("/");
}

export function firestoreStorageAuthStore(): StorageAuthStore {
  const db = getFirestore();

  return {
    async getProfileOwner(profileId: string): Promise<string | null> {
      const snap = await db.collection("profiles").doc(profileId).get();
      if (!snap.exists) return null;
      const owner = snap.get("ownerAccountId");
      return typeof owner === "string" && owner.length > 0 ? owner : null;
    },

    async getHouseholdOwner(householdId: string): Promise<string | null> {
      const snap = await db.collection("households").doc(householdId).get();
      if (!snap.exists) return null;
      const owner = snap.get("ownerAccountId");
      return typeof owner === "string" && owner.length > 0 ? owner : null;
    },

    async getGrant(
      targetType: "PROFILE" | "HOUSEHOLD",
      targetId: string,
      granteeUid: string,
    ): Promise<StorageGrantSnapshot | null> {
      const docId = `${targetType}__${targetId}__${granteeUid}`;
      const snap = await db.collection("profile_grants").doc(docId).get();
      if (!snap.exists) return null;
      const data = snap.data() ?? {};
      const rawScopes = (typeof data.scopes === "object" && data.scopes !== null ? data.scopes : {}) as Record<string, unknown>;
      const scopes: Record<string, string[]> = {};
      for (const [k, v] of Object.entries(rawScopes)) {
        if (Array.isArray(v)) {
          scopes[k] = v.filter((item): item is string => typeof item === "string");
        }
      }
      return {
        targetType: typeof data.targetType === "string" ? data.targetType : "",
        profileId: typeof data.profileId === "string" ? data.profileId : "",
        ownerAccountId: typeof data.ownerAccountId === "string" ? data.ownerAccountId : "",
        granteeAccountId: typeof data.granteeAccountId === "string" ? data.granteeAccountId : "",
        role: typeof data.role === "string" ? data.role : "",
        status: typeof data.status === "string" ? data.status : "REVOKED",
        engagementId: typeof data.engagementId === "string" && data.engagementId.length > 0 ? data.engagementId : null,
        pairedDeviceId: typeof data.pairedDeviceId === "string" && data.pairedDeviceId.length > 0 ? data.pairedDeviceId : null,
        effectiveFromMs: toEpochMillis(data.effectiveFrom) ?? 0,
        expiresAtMs: toEpochMillis(data.expiresAt),
        scopes,
      };
    },

    async isPairedDeviceActive(householdId: string, deviceId: string): Promise<boolean> {
      const snap = await db
        .collection("households")
        .doc(householdId)
        .collection("devices")
        .doc(deviceId)
        .get();
      return snap.exists && snap.get("status") === "ACTIVE";
    },

    async getChannelMeta(channelId: string): Promise<ChannelMetaSnapshot | null> {
      const snap = await db.collection("care_chat_channels").doc(channelId).get();
      if (!snap.exists) return null;
      const data = snap.data() ?? {};
      return {
        channelId: snap.id,
        type: typeof data.type === "string" ? data.type : "FAMILY",
        profileId: typeof data.profileId === "string" && data.profileId.length > 0 ? data.profileId : null,
        ownerAccountId: typeof data.ownerAccountId === "string" && data.ownerAccountId.length > 0 ? data.ownerAccountId : null,
        closed: data.closed === true,
        expiresAtEpochMillis: toEpochMillis(data.expiresAtEpochMillis),
        engagementId: typeof data.engagementId === "string" && data.engagementId.length > 0 ? data.engagementId : null,
      };
    },

    async getEngagementStatus(profileId: string, engagementId: string): Promise<string | null> {
      const snap = await db
        .collection("profiles")
        .doc(profileId)
        .collection("engagements")
        .doc(engagementId)
        .get();
      if (!snap.exists) return null;
      const status = snap.get("status");
      return typeof status === "string" ? status : null;
    },

    async getChannelMember(channelId: string, accountId: string): Promise<ChannelMemberSnapshot | null> {
      const snap = await db
        .collection("care_chat_channels")
        .doc(channelId)
        .collection("members")
        .doc(accountId)
        .get();
      if (!snap.exists) return null;
      const data = snap.data() ?? {};
      return {
        accountId: snap.id,
        role: typeof data.role === "string" ? data.role : "MEMBER",
        joinedAtEpochMillis: toEpochMillis(data.joinedAtEpochMillis),
        removedAtEpochMillis: toEpochMillis(data.removedAtEpochMillis),
      };
    },

    async getPublishedSource(
      channelId: string,
      sourceKey: string,
    ): Promise<{ createdByAccountId: string; sentAtEpochMillis: number } | null> {
      const snap = await db
        .collection("care_chat_channels")
        .doc(channelId)
        .collection("published_sources")
        .doc(sourceKey)
        .get();
      if (!snap.exists) return null;
      const data = snap.data() ?? {};
      const createdBy = typeof data.createdByAccountId === "string" ? data.createdByAccountId : "";
      const sentAt = toEpochMillis(data.sentAtEpochMillis);
      if (!createdBy || sentAt === null) return null;
      return { createdByAccountId: createdBy, sentAtEpochMillis: sentAt };
    },

    async getObjectMetadata(objectId: string): Promise<StorageObjectMetadata | null> {
      const snap = await db.collection("storage_objects").doc(objectId).get();
      if (!snap.exists) return null;
      const d = snap.data() ?? {};
      const targetType = d.targetType;
      if (targetType !== "PROFILE" && targetType !== "HOUSEHOLD" && targetType !== "CHANNEL") {
        return null;
      }
      return {
        objectId: snap.id,
        storagePath: typeof d.storagePath === "string" ? d.storagePath : "",
        targetType,
        targetId: typeof d.targetId === "string" ? d.targetId : "",
        scope: typeof d.scope === "string" ? d.scope : "",
        engagementId: typeof d.engagementId === "string" && d.engagementId.length > 0 ? d.engagementId : null,
        mimeType: typeof d.mimeType === "string" ? d.mimeType : "application/octet-stream",
        sizeBytes: typeof d.sizeBytes === "number" ? d.sizeBytes : 0,
        sha256: typeof d.sha256 === "string" ? d.sha256 : "",
        uploadedByUid: typeof d.uploadedByUid === "string" ? d.uploadedByUid : "",
        status: d.status === "DELETED" ? "DELETED" : d.status === "PENDING" ? "PENDING" : "ACTIVE",
        createdAtEpochMillis: toEpochMillis(d.createdAtEpochMillis) ?? 0,
        updatedAtEpochMillis: toEpochMillis(d.updatedAtEpochMillis) ?? 0,
      };
    },

    async createObjectMetadataIfAbsent(meta: StorageObjectMetadata): Promise<boolean> {
      try {
        await db.collection("storage_objects").doc(meta.objectId).create({
          ...meta,
          serverUpdatedAt: FieldValue.serverTimestamp(),
        });
        return true;
      } catch (err) {
        const code = (err as { code?: unknown } | null)?.code;
        if (code === 6 || code === "already-exists" || code === "ALREADY_EXISTS") {
          return false;
        }
        throw err;
      }
    },

    async saveObjectMetadata(meta: StorageObjectMetadata): Promise<void> {
      await db.collection("storage_objects").doc(meta.objectId).set({
        ...meta,
        serverUpdatedAt: FieldValue.serverTimestamp(),
      });
    },

    async markObjectDeleted(objectId: string, deletedByUid: string, nowMs: number): Promise<void> {
      await db.collection("storage_objects").doc(objectId).update({
        status: "DELETED",
        deletedByUid,
        updatedAtEpochMillis: nowMs,
        serverUpdatedAt: FieldValue.serverTimestamp(),
      });
    },
  };
}

export function createSupabaseBucketAdapter(
  getConfig: () => SupabaseStorageConfig | null = readSupabaseStorageConfig,
  fetchImpl: FetchLike = fetch as unknown as FetchLike,
): StorageBucketAdapter {
  function requireConfig(): SupabaseStorageConfig {
    const cfg = getConfig();
    if (!cfg) {
      throw new StorageRouteError(
        503,
        "STORAGE_NOT_CONFIGURED",
        "Retryable",
        "Supabase Storage is not configured on this server.",
      );
    }
    return cfg;
  }

  return {
    async uploadObject(storagePath: string, bytes: Buffer, mimeType: string): Promise<void> {
      const cfg = requireConfig();
      const encoded = encodeStoragePath(storagePath);
      const url = `${cfg.url}/storage/v1/object/${encodeURIComponent(cfg.bucket)}/${encoded}`;
      const res = await fetchImpl(url, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${cfg.serviceRoleKey}`,
          apikey: cfg.serviceRoleKey,
          "Content-Type": mimeType,
          "x-upsert": "false",
        },
        body: bytes,
      });
      if (!res.ok) {
        throw new StorageRouteError(
          502,
          "STORAGE_UPSTREAM_ERROR",
          "Retryable",
          `Supabase upload failed (HTTP ${res.status}).`,
        );
      }
    },

    async createSignedDownloadUrl(storagePath: string, expiresInSeconds: number): Promise<string> {
      const cfg = requireConfig();
      const encoded = encodeStoragePath(storagePath);
      const url = `${cfg.url}/storage/v1/object/sign/${encodeURIComponent(cfg.bucket)}/${encoded}`;
      const res = await fetchImpl(url, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${cfg.serviceRoleKey}`,
          apikey: cfg.serviceRoleKey,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ expiresIn: expiresInSeconds }),
      });
      if (!res.ok) {
        throw new StorageRouteError(
          502,
          "STORAGE_UPSTREAM_ERROR",
          "Retryable",
          `Supabase sign URL failed (HTTP ${res.status}).`,
        );
      }
      const data = (await res.json()) as { signedURL?: string; signedUrl?: string };
      const rawSigned = data.signedURL ?? data.signedUrl;
      if (typeof rawSigned !== "string" || rawSigned.length === 0) {
        throw new StorageRouteError(502, "STORAGE_UPSTREAM_ERROR", "Retryable", "Missing signedURL from Supabase.");
      }
      if (rawSigned.startsWith("http://") || rawSigned.startsWith("https://")) {
        return rawSigned;
      }
      const normalized = rawSigned.startsWith("/storage/v1")
        ? rawSigned
        : `/storage/v1${rawSigned.startsWith("/") ? rawSigned : `/${rawSigned}`}`;
      return `${cfg.url}${normalized}`;
    },

    async downloadObjectBytes(storagePath: string): Promise<Buffer> {
      const cfg = requireConfig();
      const encoded = encodeStoragePath(storagePath);
      const url = `${cfg.url}/storage/v1/object/authenticated/${encodeURIComponent(cfg.bucket)}/${encoded}`;
      const res = await fetchImpl(url, {
        method: "GET",
        headers: {
          Authorization: `Bearer ${cfg.serviceRoleKey}`,
          apikey: cfg.serviceRoleKey,
        },
      });
      if (res.status === 404) {
        throw new StorageRouteError(404, "NOT_FOUND", "NotFound", "Object bytes not found in storage bucket.");
      }
      if (!res.ok) {
        throw new StorageRouteError(
          502,
          "STORAGE_UPSTREAM_ERROR",
          "Retryable",
          `Supabase download failed (HTTP ${res.status}).`,
        );
      }
      return Buffer.from(await res.arrayBuffer());
    },

    async deleteObject(storagePath: string): Promise<void> {
      const cfg = requireConfig();
      const url = `${cfg.url}/storage/v1/object/${encodeURIComponent(cfg.bucket)}`;
      const res = await fetchImpl(url, {
        method: "DELETE",
        headers: {
          Authorization: `Bearer ${cfg.serviceRoleKey}`,
          apikey: cfg.serviceRoleKey,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ prefixes: [storagePath] }),
      });
      if (!res.ok && res.status !== 404) {
        throw new StorageRouteError(
          502,
          "STORAGE_UPSTREAM_ERROR",
          "Retryable",
          `Supabase delete failed (HTTP ${res.status}).`,
        );
      }
    },
  };
}
