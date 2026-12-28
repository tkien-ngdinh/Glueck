/**
 * Pure C02-enforced Supabase Private Storage Proxy core (#129).
 *
 * Security invariants:
 * - Every upload, download, and delete verifies C02 permissions server-side against
 *   Firestore ownership, `profile_grants` (PROFILE / HOUSEHOLD), or `care_chat_channels`
 *   membership (`CARE_CHAT`).
 * - Never issues permanent public URLs; downloads return either short-lived signed URLs
 *   (<= 300s, default 120s) or proxied base64 bytes alongside an authoritative SHA-256 hash.
 * - Zero-PHI: never logs file bytes, filenames, medical metadata, or signed URLs.
 */

import { createHash, randomUUID } from "crypto";

export const MAX_STORAGE_FILE_BYTES = 10 * 1024 * 1024; // 10 MB raw file
export const MAX_STORAGE_UPLOAD_BODY_BYTES = 16 * 1024 * 1024; // ~13.3 MB base64 + JSON envelope
export const DEFAULT_SIGNED_URL_TTL_SECONDS = 120;
export const MAX_SIGNED_URL_TTL_SECONDS = 300;

export const PROFILE_STORAGE_SCOPES = [
  "PROFILE_CORE",
  "MEDICATION",
  "VISITS_REPORTS",
  "HEALTH_TRACKING",
  "MATERNAL_CHILD",
  "VACCINATION",
  "CARE_TASKS_HANDOFF",
  "EMERGENCY_CARD",
] as const;

export const HOUSEHOLD_STORAGE_SCOPES = [
  "HOUSEHOLD_INVENTORY",
  "SHARED_ASSETS",
] as const;

export const CHANNEL_STORAGE_SCOPES = ["CARE_CHAT"] as const;

export const ALLOWED_STORAGE_MIME_TYPES = [
  "image/jpeg",
  "image/png",
  "image/webp",
  "image/heic",
  "application/pdf",
  "text/plain",
] as const;

export type StorageTargetType = "PROFILE" | "HOUSEHOLD" | "CHANNEL";
export type StorageAction = "READ" | "WRITE" | "DELETE";
export type DownloadMode = "signed_url" | "proxy";

export interface StorageGrantSnapshot {
  targetType: string;
  profileId: string;
  ownerAccountId: string;
  granteeAccountId: string;
  role: string;
  status: string;
  engagementId: string | null;
  pairedDeviceId: string | null;
  effectiveFromMs: number;
  expiresAtMs: number | null;
  scopes: Record<string, string[]>;
}

export interface ChannelMetaSnapshot {
  channelId: string;
  type: string;
  profileId: string | null;
  ownerAccountId: string | null;
}

export interface ChannelMemberSnapshot {
  accountId: string;
  role: string;
  joinedAtEpochMillis: number | null;
  removedAtEpochMillis: number | null;
}

export interface StorageObjectMetadata {
  objectId: string;
  storagePath: string;
  targetType: StorageTargetType;
  targetId: string;
  scope: string;
  engagementId: string | null;
  mimeType: string;
  sizeBytes: number;
  sha256: string;
  uploadedByUid: string;
  status: "ACTIVE" | "DELETED";
  createdAtEpochMillis: number;
  updatedAtEpochMillis: number;
}

export interface StorageAuthStore {
  getProfileOwner(profileId: string): Promise<string | null>;
  getHouseholdOwner(householdId: string): Promise<string | null>;
  getGrant(
    targetType: "PROFILE" | "HOUSEHOLD",
    targetId: string,
    granteeUid: string,
  ): Promise<StorageGrantSnapshot | null>;
  isPairedDeviceActive(householdId: string, deviceId: string): Promise<boolean>;
  getChannelMeta(channelId: string): Promise<ChannelMetaSnapshot | null>;
  getChannelMember(channelId: string, accountId: string): Promise<ChannelMemberSnapshot | null>;
  getObjectMetadata(objectId: string): Promise<StorageObjectMetadata | null>;
  saveObjectMetadata(meta: StorageObjectMetadata): Promise<void>;
  markObjectDeleted(objectId: string, deletedByUid: string, nowMs: number): Promise<void>;
}

export interface StorageBucketAdapter {
  uploadObject(storagePath: string, bytes: Buffer, mimeType: string): Promise<void>;
  createSignedDownloadUrl(storagePath: string, expiresInSeconds: number): Promise<string>;
  downloadObjectBytes(storagePath: string): Promise<Buffer>;
  deleteObject(storagePath: string): Promise<void>;
}

export interface StorageCoreDeps {
  store: StorageAuthStore;
  bucket: StorageBucketAdapter;
  now?: () => number;
  newObjectId?: () => string;
}

export class StorageRouteError extends Error {
  constructor(
    readonly statusCode: number,
    readonly errorCode: string,
    readonly contractError: "Unauthenticated" | "Forbidden" | "Expired" | "NotFound" | "InvalidInput" | "Retryable",
    message: string,
  ) {
    super(message);
  }
}

const OPAQUE_ID_REGEX = /^[A-Za-z0-9][A-Za-z0-9._@-]{0,127}$/;
const SHA256_HEX_REGEX = /^[a-f0-9]{64}$/i;

export function isValidOpaqueId(value: unknown): value is string {
  return (
    typeof value === "string" &&
    OPAQUE_ID_REGEX.test(value) &&
    !value.includes("..") &&
    !value.includes("/") &&
    !value.includes("\\")
  );
}

export function isValidScopeForTarget(targetType: StorageTargetType, scope: string): boolean {
  if (targetType === "PROFILE") {
    return (PROFILE_STORAGE_SCOPES as readonly string[]).includes(scope);
  }
  if (targetType === "HOUSEHOLD") {
    return (HOUSEHOLD_STORAGE_SCOPES as readonly string[]).includes(scope);
  }
  return (CHANNEL_STORAGE_SCOPES as readonly string[]).includes(scope);
}

export function buildStoragePath(
  targetType: StorageTargetType,
  targetId: string,
  scope: string,
  objectId: string,
): string {
  const prefix =
    targetType === "PROFILE"
      ? "profiles"
      : targetType === "HOUSEHOLD"
        ? "households"
        : "channels";
  return `${prefix}/${targetId}/${scope}/${objectId}`;
}

function requireGrantActive(grant: StorageGrantSnapshot, nowMs: number): void {
  if (grant.status === "EXPIRED") {
    throw new StorageRouteError(403, "GRANT_EXPIRED", "Expired", "Access grant has expired.");
  }
  if (grant.status !== "ACTIVE") {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Access grant is not active.");
  }
  if (grant.effectiveFromMs > nowMs) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Access grant is not effective yet.");
  }
  if (grant.expiresAtMs !== null && nowMs >= grant.expiresAtMs) {
    throw new StorageRouteError(403, "GRANT_EXPIRED", "Expired", "Access grant has expired.");
  }
}

async function authorizeProfileStorage(
  store: StorageAuthStore,
  actorUid: string,
  profileId: string,
  scope: string,
  action: StorageAction,
  engagementId: string | null,
  nowMs: number,
): Promise<{ isOwner: boolean; ownerAccountId: string }> {
  const owner = await store.getProfileOwner(profileId);
  if (!owner) {
    throw new StorageRouteError(404, "NOT_FOUND", "NotFound", "Target profile not found.");
  }
  if (owner === actorUid) {
    return { isOwner: true, ownerAccountId: owner };
  }
  if (action === "DELETE") {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Only the profile owner can delete files.");
  }

  const grant = await store.getGrant("PROFILE", profileId, actorUid);
  if (!grant) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "No active C02 grant for this profile.");
  }
  if (
    grant.targetType !== "PROFILE" ||
    grant.profileId !== profileId ||
    grant.ownerAccountId !== owner ||
    grant.granteeAccountId !== actorUid
  ) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Grant identity mismatch.");
  }
  requireGrantActive(grant, nowMs);

  const allowedActions = grant.scopes[scope] ?? [];
  if (!allowedActions.includes(action)) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Missing required C02 scope action.");
  }

  // Match C01/C02 engagement isolation in firebase/storage.rules
  const isHelperScoped = grant.engagementId !== null || grant.role === "EXTERNAL_HELPER";
  if (isHelperScoped) {
    const matchesEngagement = engagementId !== null && grant.engagementId === engagementId;
    const generalRead = engagementId === null && action === "READ";
    if (!matchesEngagement && !generalRead) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Engagement scope mismatch.");
    }
  } else if (engagementId !== null && grant.engagementId !== null && grant.engagementId !== engagementId) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Engagement scope mismatch.");
  }

  return { isOwner: false, ownerAccountId: owner };
}

async function authorizeHouseholdStorage(
  store: StorageAuthStore,
  actorUid: string,
  householdId: string,
  scope: string,
  action: StorageAction,
  nowMs: number,
): Promise<{ isOwner: boolean; ownerAccountId: string }> {
  const owner = await store.getHouseholdOwner(householdId);
  if (!owner) {
    throw new StorageRouteError(404, "NOT_FOUND", "NotFound", "Target household not found.");
  }
  if (owner === actorUid) {
    return { isOwner: true, ownerAccountId: owner };
  }
  if (action === "DELETE") {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Only the household owner can delete files.");
  }

  const grant = await store.getGrant("HOUSEHOLD", householdId, actorUid);
  if (!grant) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "No active C02 grant for this household.");
  }
  if (
    grant.targetType !== "HOUSEHOLD" ||
    grant.profileId !== householdId ||
    grant.ownerAccountId !== owner ||
    grant.granteeAccountId !== actorUid
  ) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Household grant identity mismatch.");
  }
  requireGrantActive(grant, nowMs);

  const allowedActions = grant.scopes[scope] ?? [];
  if (!allowedActions.includes(action)) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Missing required household scope action.");
  }

  if (scope === "SHARED_ASSETS" && grant.pairedDeviceId) {
    const active = await store.isPairedDeviceActive(householdId, grant.pairedDeviceId);
    if (!active) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Paired device has been revoked.");
    }
  }

  return { isOwner: false, ownerAccountId: owner };
}

async function authorizeChannelStorage(
  store: StorageAuthStore,
  actorUid: string,
  channelId: string,
  action: StorageAction,
  uploadedByUid: string | null,
  nowMs: number,
): Promise<{ isOwner: boolean; ownerAccountId: string }> {
  const channel = await store.getChannelMeta(channelId);
  if (!channel) {
    throw new StorageRouteError(404, "NOT_FOUND", "NotFound", "Chat channel not found.");
  }
  const member = await store.getChannelMember(channelId, actorUid);
  if (!member || member.joinedAtEpochMillis === null || member.removedAtEpochMillis !== null) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Actor is not an active member of this channel.");
  }

  const isChannelOwner = member.role === "OWNER" || channel.ownerAccountId === actorUid;

  if (channel.type === "CARE_ENGAGEMENT") {
    if (!channel.profileId) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Engagement channel missing profile binding.");
    }
    const profileAction: StorageAction = action === "DELETE" ? "WRITE" : action;
    await authorizeProfileStorage(store, actorUid, channel.profileId, "CARE_CHAT", profileAction, null, nowMs);
  }

  if (action === "DELETE" && !isChannelOwner && uploadedByUid !== actorUid) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Only the channel owner or uploader can delete this attachment.");
  }

  return { isOwner: isChannelOwner, ownerAccountId: channel.ownerAccountId ?? actorUid };
}

export async function authorizeStorageAccess(
  store: StorageAuthStore,
  actorUid: string,
  targetType: StorageTargetType,
  targetId: string,
  scope: string,
  action: StorageAction,
  engagementId: string | null,
  uploadedByUid: string | null,
  nowMs: number,
): Promise<{ isOwner: boolean; ownerAccountId: string }> {
  if (!isValidScopeForTarget(targetType, scope)) {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Scope does not match targetType.");
  }
  if (targetType === "PROFILE") {
    return authorizeProfileStorage(store, actorUid, targetId, scope, action, engagementId, nowMs);
  }
  if (targetType === "HOUSEHOLD") {
    return authorizeHouseholdStorage(store, actorUid, targetId, scope, action, nowMs);
  }
  return authorizeChannelStorage(store, actorUid, targetId, action, uploadedByUid, nowMs);
}

export interface StorageUploadResult {
  objectId: string;
  targetType: StorageTargetType;
  targetId: string;
  scope: string;
  mimeType: string;
  sizeBytes: number;
  sha256: string;
  uploadedAtUtc: string;
}

export interface StorageDownloadResult {
  objectId: string;
  mode: DownloadMode;
  mimeType: string;
  sizeBytes: number;
  sha256: string;
  signedUrl?: string;
  expiresInSeconds?: number;
  contentBase64?: string;
}

export interface StorageDeleteResult {
  objectId: string;
  deleted: boolean;
}

export async function uploadStorageObjectCore(
  deps: StorageCoreDeps,
  actorUid: string,
  rawBody: Record<string, unknown>,
): Promise<StorageUploadResult> {
  const nowMs = (deps.now ?? Date.now)();
  const targetTypeRaw = rawBody.targetType;
  if (targetTypeRaw !== "PROFILE" && targetTypeRaw !== "HOUSEHOLD" && targetTypeRaw !== "CHANNEL") {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "targetType must be PROFILE, HOUSEHOLD, or CHANNEL.");
  }
  const targetId = rawBody.targetId;
  if (!isValidOpaqueId(targetId)) {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Invalid targetId.");
  }
  const scope = typeof rawBody.scope === "string" ? rawBody.scope.trim() : "";
  if (!isValidScopeForTarget(targetTypeRaw, scope)) {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Invalid scope for targetType.");
  }

  const engagementIdRaw = rawBody.engagementId;
  const engagementId =
    engagementIdRaw === undefined || engagementIdRaw === null || engagementIdRaw === ""
      ? null
      : isValidOpaqueId(engagementIdRaw)
        ? engagementIdRaw
        : (() => {
            throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Invalid engagementId.");
          })();

  const mimeType = typeof rawBody.mimeType === "string" ? rawBody.mimeType.trim().toLowerCase() : "";
  if (!(ALLOWED_STORAGE_MIME_TYPES as readonly string[]).includes(mimeType)) {
    throw new StorageRouteError(400, "UNSUPPORTED_MEDIA_TYPE", "InvalidInput", "Unsupported mimeType.");
  }

  const contentBase64 = typeof rawBody.contentBase64 === "string" ? rawBody.contentBase64.trim() : "";
  if (!contentBase64) {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "contentBase64 is required.");
  }

  const bytes = Buffer.from(contentBase64, "base64");
  if (bytes.length === 0 || bytes.length > MAX_STORAGE_FILE_BYTES) {
    throw new StorageRouteError(
      400,
      "INVALID_PAYLOAD",
      "InvalidInput",
      `File size must be between 1 byte and ${MAX_STORAGE_FILE_BYTES} bytes.`,
    );
  }

  const sha256 = createHash("sha256").update(bytes).digest("hex");
  const expectedSha = typeof rawBody.expectedSha256 === "string" ? rawBody.expectedSha256.trim().toLowerCase() : "";
  if (expectedSha) {
    if (!SHA256_HEX_REGEX.test(expectedSha) || expectedSha !== sha256) {
      throw new StorageRouteError(400, "SHA256_MISMATCH", "InvalidInput", "Uploaded content SHA-256 mismatch.");
    }
  }

  let objectId: string;
  if (rawBody.objectId !== undefined && rawBody.objectId !== null && rawBody.objectId !== "") {
    if (!isValidOpaqueId(rawBody.objectId)) {
      throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Invalid objectId.");
    }
    objectId = rawBody.objectId;
  } else {
    objectId = (deps.newObjectId ?? (() => `obj-${randomUUID()}`))();
  }

  await authorizeStorageAccess(
    deps.store,
    actorUid,
    targetTypeRaw,
    targetId,
    scope,
    "WRITE",
    engagementId,
    actorUid,
    nowMs,
  );

  // Prevent overwriting an object owned by a different target/scope
  const existing = await deps.store.getObjectMetadata(objectId);
  if (
    existing &&
    existing.status === "ACTIVE" &&
    (existing.targetType !== targetTypeRaw || existing.targetId !== targetId || existing.scope !== scope)
  ) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "objectId belongs to a different target or scope.");
  }

  const storagePath = buildStoragePath(targetTypeRaw, targetId, scope, objectId);
  await deps.bucket.uploadObject(storagePath, bytes, mimeType);

  await deps.store.saveObjectMetadata({
    objectId,
    storagePath,
    targetType: targetTypeRaw,
    targetId,
    scope,
    engagementId,
    mimeType,
    sizeBytes: bytes.length,
    sha256,
    uploadedByUid: actorUid,
    status: "ACTIVE",
    createdAtEpochMillis: existing?.createdAtEpochMillis ?? nowMs,
    updatedAtEpochMillis: nowMs,
  });

  return {
    objectId,
    targetType: targetTypeRaw,
    targetId,
    scope,
    mimeType,
    sizeBytes: bytes.length,
    sha256,
    uploadedAtUtc: new Date(nowMs).toISOString(),
  };
}

export async function downloadStorageObjectCore(
  deps: StorageCoreDeps,
  actorUid: string,
  rawBody: Record<string, unknown>,
): Promise<StorageDownloadResult> {
  const nowMs = (deps.now ?? Date.now)();
  const objectId = rawBody.objectId;
  if (!isValidOpaqueId(objectId)) {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Invalid objectId.");
  }

  const modeRaw = rawBody.mode ?? "signed_url";
  if (modeRaw !== "signed_url" && modeRaw !== "proxy") {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "mode must be signed_url or proxy.");
  }

  const meta = await deps.store.getObjectMetadata(objectId);
  if (!meta || meta.status !== "ACTIVE") {
    throw new StorageRouteError(404, "NOT_FOUND", "NotFound", "Storage object not found.");
  }

  // Always authorize against the authoritative stored metadata, never client-supplied target/scope.
  await authorizeStorageAccess(
    deps.store,
    actorUid,
    meta.targetType,
    meta.targetId,
    meta.scope,
    "READ",
    meta.engagementId,
    meta.uploadedByUid,
    nowMs,
  );

  if (modeRaw === "proxy") {
    const bytes = await deps.bucket.downloadObjectBytes(meta.storagePath);
    return {
      objectId: meta.objectId,
      mode: "proxy",
      mimeType: meta.mimeType,
      sizeBytes: bytes.length,
      sha256: meta.sha256,
      contentBase64: bytes.toString("base64"),
    };
  }

  const requestedTtl = typeof rawBody.expiresInSeconds === "number" ? Math.floor(rawBody.expiresInSeconds) : DEFAULT_SIGNED_URL_TTL_SECONDS;
  const ttl = Math.max(30, Math.min(MAX_SIGNED_URL_TTL_SECONDS, requestedTtl));
  const signedUrl = await deps.bucket.createSignedDownloadUrl(meta.storagePath, ttl);

  return {
    objectId: meta.objectId,
    mode: "signed_url",
    mimeType: meta.mimeType,
    sizeBytes: meta.sizeBytes,
    sha256: meta.sha256,
    signedUrl,
    expiresInSeconds: ttl,
  };
}

export async function deleteStorageObjectCore(
  deps: StorageCoreDeps,
  actorUid: string,
  rawBody: Record<string, unknown>,
): Promise<StorageDeleteResult> {
  const nowMs = (deps.now ?? Date.now)();
  const objectId = rawBody.objectId;
  if (!isValidOpaqueId(objectId)) {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Invalid objectId.");
  }

  const meta = await deps.store.getObjectMetadata(objectId);
  if (!meta || meta.status !== "ACTIVE") {
    throw new StorageRouteError(404, "NOT_FOUND", "NotFound", "Storage object not found.");
  }

  await authorizeStorageAccess(
    deps.store,
    actorUid,
    meta.targetType,
    meta.targetId,
    meta.scope,
    "DELETE",
    meta.engagementId,
    meta.uploadedByUid,
    nowMs,
  );

  await deps.bucket.deleteObject(meta.storagePath);
  await deps.store.markObjectDeleted(meta.objectId, actorUid, nowMs);

  return { objectId: meta.objectId, deleted: true };
}
