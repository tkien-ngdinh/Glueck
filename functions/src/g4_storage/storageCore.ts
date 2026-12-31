/**
 * Pure C02-enforced Supabase Private Storage Proxy core (#129).
 *
 * Security invariants:
 * - Every upload, download, and delete verifies C02 permissions server-side against
 *   Firestore ownership, `profile_grants` (PROFILE / HOUSEHOLD), or `care_chat_channels`
 *   membership (`CARE_CHAT`) mirroring Android `channelItemAllowed` and Firestore `activeChannelMember()`.
 * - Existing `objectId`s cannot be overwritten across targets, scopes, engagements, or by a
 *   different uploader. Overwrites write to a versioned bucket key before committing metadata.
 * - New uploads use two-phase `PENDING` -> `ACTIVE` metadata creation with compensating cleanup
 *   so failed metadata or upload steps never leave unreferenced orphan files.
 * - Never issues permanent public URLs; downloads return short-lived signed URLs (<= 300s)
 *   or proxied bytes alongside an authoritative SHA-256 hash.
 */

import { createHash, randomUUID } from "crypto";

export const MAX_STORAGE_FILE_BYTES = 10 * 1024 * 1024; // 10 MB raw file
export const MAX_CHAT_IMAGE_BYTES = 5 * 1024 * 1024; // 5 MB chat image (C25 spec)
export const MAX_CHAT_VIDEO_BYTES = 20 * 1024 * 1024; // 20 MB short video <=30s (C25 spec)
export const MAX_CHAT_VOICE_BYTES = 5 * 1024 * 1024; // 5 MB voice note <=60s (C25 spec)
export const MAX_STORAGE_UPLOAD_BODY_BYTES = 28 * 1024 * 1024; // ~26.7 MB base64 + JSON envelope for 20 MB video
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
  "CARE_CHAT",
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
  "video/mp4",
  "audio/mp4",
  "audio/m4a",
  "audio/aac",
] as const;

export const CHAT_ONLY_MIME_TYPES = new Set<string>([
  "video/mp4",
  "audio/mp4",
  "audio/m4a",
  "audio/aac",
]);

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
  /** True when the channel has been closed (e.g. after engagement closure). */
  closed?: boolean;
  /** Epoch millis when a CARE_ENGAGEMENT channel expires. */
  expiresAtEpochMillis?: number | null;
  /** Engagement ID bound to a CARE_ENGAGEMENT channel. */
  engagementId?: string | null;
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
  status: "PENDING" | "ACTIVE" | "DELETED";
  createdAtEpochMillis: number;
  updatedAtEpochMillis: number;
}

export interface PublishedSourceSnapshot {
  createdByAccountId: string;
  sentAtEpochMillis: number;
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
  getPublishedSource?(channelId: string, sourceKey: string): Promise<PublishedSourceSnapshot | null>;
  getEngagementStatus?(profileId: string, engagementId: string): Promise<string | null>;
  getObjectMetadata(objectId: string): Promise<StorageObjectMetadata | null>;
  /** Atomically creates metadata only if the objectId does not already exist; returns false if taken. */
  createObjectMetadataIfAbsent?(meta: StorageObjectMetadata): Promise<boolean>;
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
const BASE64_REGEX = /^[A-Za-z0-9+/]+={0,2}$/;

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

function buildVersionedStoragePath(
  targetType: StorageTargetType,
  targetId: string,
  scope: string,
  objectId: string,
  nowMs: number,
): string {
  return `${buildStoragePath(targetType, targetId, scope, objectId)}__v${nowMs}_${randomUUID().slice(0, 8)}`;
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
    if (!matchesEngagement) {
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

/**
 * Authorizes chat attachment access mirroring Android `channelItemAllowed` and Firestore `activeChannelMember()`.
 */
async function authorizeChannelStorage(
  store: StorageAuthStore,
  actorUid: string,
  channelId: string,
  action: StorageAction,
  uploadedByUid: string | null,
  sentAtEpochMillis: number | null,
  nowMs: number,
): Promise<{ isOwner: boolean; ownerAccountId: string; boundEngagementId: string | null }> {
  const channel = await store.getChannelMeta(channelId);
  if (!channel) {
    throw new StorageRouteError(404, "NOT_FOUND", "NotFound", "Chat channel not found.");
  }
  if (channel.type !== "FAMILY" && channel.type !== "DIRECT_1ON1" && channel.type !== "CARE_ENGAGEMENT") {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Unsupported channel type.");
  }
  if (channel.closed === true) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Chat channel is closed.");
  }

  const member = await store.getChannelMember(channelId, actorUid);
  if (
    !member ||
    (member.role !== "READER" && member.role !== "MEMBER" && member.role !== "ADMIN" && member.role !== "OWNER") ||
    member.joinedAtEpochMillis === null ||
    !Number.isFinite(member.joinedAtEpochMillis) ||
    member.joinedAtEpochMillis <= 0 ||
    member.joinedAtEpochMillis > nowMs ||
    member.removedAtEpochMillis !== null
  ) {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Actor is not an active member of this channel.");
  }

  const isChannelOwner = member.role === "OWNER" || member.role === "ADMIN" || channel.ownerAccountId === actorUid;
  const isStrictOwner = member.role === "OWNER" || channel.ownerAccountId === actorUid;
  let boundEngagementId: string | null = null;

  if (channel.type === "CARE_ENGAGEMENT") {
    if (!channel.profileId || !channel.engagementId) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Engagement channel missing profile or engagement binding.");
    }
    if (
      typeof channel.expiresAtEpochMillis !== "number" ||
      !Number.isFinite(channel.expiresAtEpochMillis) ||
      channel.expiresAtEpochMillis <= nowMs
    ) {
      throw new StorageRouteError(403, "GRANT_EXPIRED", "Expired", "Engagement chat channel has expired.");
    }
    const engStatus = store.getEngagementStatus
      ? await store.getEngagementStatus(channel.profileId, channel.engagementId)
      : null;
    if (engStatus !== "AGREED" && engStatus !== "ACTIVE") {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Linked engagement is no longer active.");
    }
    boundEngagementId = channel.engagementId;
    const profileAction: StorageAction = action === "DELETE" ? "WRITE" : action;
    await authorizeProfileStorage(
      store,
      actorUid,
      channel.profileId,
      "CARE_CHAT",
      profileAction,
      channel.engagementId,
      nowMs,
    );
  }

  if (action === "WRITE" && member.role === "READER") {
    throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Read-only channel members cannot upload attachments.");
  }

  if (action === "READ") {
    const isUploader = uploadedByUid !== null && uploadedByUid === actorUid;
    if (!isUploader) {
      if (
        sentAtEpochMillis === null ||
        !Number.isFinite(sentAtEpochMillis) ||
        sentAtEpochMillis < member.joinedAtEpochMillis ||
        sentAtEpochMillis > nowMs
      ) {
        throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Attachment was sent before member joined this channel.");
      }
    }
  }

  if (action === "DELETE") {
    if (member.role === "READER" || (!isChannelOwner && uploadedByUid !== actorUid)) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Only the channel owner, admin, or uploader can delete this attachment.");
    }
  }

  return { isOwner: isStrictOwner, ownerAccountId: channel.ownerAccountId ?? actorUid, boundEngagementId };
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
  sentAtEpochMillis: number | null = null,
): Promise<{ isOwner: boolean; ownerAccountId: string; boundEngagementId?: string | null }> {
  if (!isValidScopeForTarget(targetType, scope)) {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Scope does not match targetType.");
  }
  if (targetType === "PROFILE") {
    return authorizeProfileStorage(store, actorUid, targetId, scope, action, engagementId, nowMs);
  }
  if (targetType === "HOUSEHOLD") {
    return authorizeHouseholdStorage(store, actorUid, targetId, scope, action, nowMs);
  }
  return authorizeChannelStorage(store, actorUid, targetId, action, uploadedByUid, sentAtEpochMillis, nowMs);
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

function maxBytesForUpload(targetType: StorageTargetType, mimeType: string): number {
  if (targetType === "CHANNEL") {
    if (mimeType === "video/mp4") return MAX_CHAT_VIDEO_BYTES;
    if (mimeType.startsWith("audio/")) return MAX_CHAT_VOICE_BYTES;
    if (mimeType.startsWith("image/")) return MAX_CHAT_IMAGE_BYTES;
  }
  return MAX_STORAGE_FILE_BYTES;
}

function decodeValidatedBase64(raw: string, maxBytes: number = MAX_STORAGE_FILE_BYTES): Buffer {
  const compact = raw.replace(/\s+/g, "");
  if (!compact || compact.length % 4 !== 0 || !BASE64_REGEX.test(compact)) {
    throw new StorageRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "contentBase64 is not valid base64.");
  }
  const bytes = Buffer.from(compact, "base64");
  if (bytes.length === 0 || bytes.length > maxBytes) {
    throw new StorageRouteError(
      400,
      "INVALID_PAYLOAD",
      "InvalidInput",
      `File size must be between 1 byte and ${maxBytes} bytes.`,
    );
  }
  return bytes;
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
  const requestedEngagementId =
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
  if (CHAT_ONLY_MIME_TYPES.has(mimeType) && targetTypeRaw !== "CHANNEL") {
    throw new StorageRouteError(
      400,
      "UNSUPPORTED_MEDIA_TYPE",
      "InvalidInput",
      "Video and audio uploads are only supported for CARE_CHAT channels.",
    );
  }

  const contentBase64 = typeof rawBody.contentBase64 === "string" ? rawBody.contentBase64 : "";
  const bytes = decodeValidatedBase64(contentBase64, maxBytesForUpload(targetTypeRaw, mimeType));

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

  const auth = await authorizeStorageAccess(
    deps.store,
    actorUid,
    targetTypeRaw,
    targetId,
    scope,
    "WRITE",
    requestedEngagementId,
    actorUid,
    nowMs,
  );

  let effectiveEngagementId = requestedEngagementId;
  if (targetTypeRaw === "CHANNEL" && auth.boundEngagementId) {
    if (requestedEngagementId !== null && requestedEngagementId !== auth.boundEngagementId) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Engagement ID does not match channel binding.");
    }
    effectiveEngagementId = auth.boundEngagementId;
  }

  const existing = await deps.store.getObjectMetadata(objectId);
  if (existing) {
    if (existing.status === "DELETED") {
      throw new StorageRouteError(409, "OBJECT_ID_CONFLICT", "InvalidInput", "objectId has already been deleted and cannot be reused.");
    }
    if (existing.status === "PENDING") {
      throw new StorageRouteError(409, "UPLOAD_IN_PROGRESS", "Retryable", "Upload for this objectId is already in progress.");
    }
    if (existing.targetType !== targetTypeRaw || existing.targetId !== targetId || existing.scope !== scope) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "objectId belongs to a different target or scope.");
    }

    // Re-authorize against the authoritative stored engagementId & ownership (Item 5)
    const existingAuth = await authorizeStorageAccess(
      deps.store,
      actorUid,
      existing.targetType,
      existing.targetId,
      existing.scope,
      "WRITE",
      existing.engagementId,
      existing.uploadedByUid,
      nowMs,
    );
    if (existing.engagementId !== effectiveEngagementId) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Cannot reassign objectId to a different engagement.");
    }
    if (!existingAuth.isOwner && existing.uploadedByUid !== actorUid) {
      throw new StorageRouteError(403, "FORBIDDEN", "Forbidden", "Cannot overwrite an object uploaded by another account.");
    }

    // Write to a new versioned key so existing bytes stay intact if metadata save fails.
    const nextPath = buildVersionedStoragePath(targetTypeRaw, targetId, scope, objectId, nowMs);
    await deps.bucket.uploadObject(nextPath, bytes, mimeType);
    try {
      await deps.store.saveObjectMetadata({
        objectId,
        storagePath: nextPath,
        targetType: existing.targetType,
        targetId: existing.targetId,
        scope: existing.scope,
        engagementId: existing.engagementId,
        mimeType,
        sizeBytes: bytes.length,
        sha256,
        uploadedByUid: existing.uploadedByUid,
        status: "ACTIVE",
        createdAtEpochMillis: existing.createdAtEpochMillis,
        updatedAtEpochMillis: nowMs,
      });
    } catch (err) {
      await deps.bucket.deleteObject(nextPath).catch(() => undefined);
      throw err;
    }
    if (existing.storagePath && existing.storagePath !== nextPath) {
      await deps.bucket.deleteObject(existing.storagePath).catch(() => undefined);
    }
  } else {
    // Two-phase create: reserve PENDING metadata first, upload bytes, then promote to ACTIVE (Item 7).
    const storagePath = buildStoragePath(targetTypeRaw, targetId, scope, objectId);
    const pendingMeta: StorageObjectMetadata = {
      objectId,
      storagePath,
      targetType: targetTypeRaw,
      targetId,
      scope,
      engagementId: effectiveEngagementId,
      mimeType,
      sizeBytes: bytes.length,
      sha256,
      uploadedByUid: actorUid,
      status: "PENDING",
      createdAtEpochMillis: nowMs,
      updatedAtEpochMillis: nowMs,
    };

    if (deps.store.createObjectMetadataIfAbsent) {
      const reserved = await deps.store.createObjectMetadataIfAbsent(pendingMeta);
      if (!reserved) {
        throw new StorageRouteError(409, "OBJECT_ID_CONFLICT", "Retryable", "objectId is already reserved.");
      }
    } else {
      await deps.store.saveObjectMetadata(pendingMeta);
    }

    try {
      await deps.bucket.uploadObject(storagePath, bytes, mimeType);
    } catch (err) {
      await deps.store.markObjectDeleted(objectId, actorUid, nowMs).catch(() => undefined);
      throw err;
    }

    try {
      await deps.store.saveObjectMetadata({
        ...pendingMeta,
        status: "ACTIVE",
      });
    } catch (err) {
      await deps.bucket.deleteObject(storagePath).catch(() => undefined);
      await deps.store.markObjectDeleted(objectId, actorUid, nowMs).catch(() => undefined);
      throw err;
    }
  }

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

const C01_OBJECT_ID_REGEX = /^c01\.([A-Za-z0-9_-]{1,100})@\d+(?:\.r\d+)?$/;

/**
 * Extracts the authoritative C01 documentId from a Render Supabase `objectId`.
 * `RenderSupabaseDocumentRemote` encodes revisions as `c01.{documentId}@{revision}` (or `.r1`/`.r2`),
 * whereas `care_chat_channels/{channelId}/published_sources` stores keys as `DOCUMENT:{documentId}`.
 */
export function extractChatDocumentIdFromObjectId(objectId: string): string {
  const match = C01_OBJECT_ID_REGEX.exec(objectId);
  return match ? match[1] : objectId;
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
  // #146 parity fix: for CARE_CHAT attachments downloaded by someone other than the uploader,
  // verify against care_chat_channels/{channelId}/published_sources/DOCUMENT:{objectId} (mirroring
  // firestore.rules channelDocumentSent) instead of metadata createdAtEpochMillis.
  let channelSentAtMs: number | null = meta.createdAtEpochMillis;
  if (meta.targetType === "CHANNEL" && meta.uploadedByUid !== actorUid) {
    if (deps.store.getPublishedSource) {
      const docId = extractChatDocumentIdFromObjectId(meta.objectId);
      const published = await deps.store.getPublishedSource(meta.targetId, `DOCUMENT:${docId}`);
      channelSentAtMs =
        published && published.createdByAccountId === meta.uploadedByUid
          ? published.sentAtEpochMillis
          : null;
    } else {
      channelSentAtMs = null;
    }
  }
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
    channelSentAtMs,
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

  const requestedTtl =
    typeof rawBody.expiresInSeconds === "number" && Number.isFinite(rawBody.expiresInSeconds)
      ? Math.floor(rawBody.expiresInSeconds)
      : DEFAULT_SIGNED_URL_TTL_SECONDS;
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
    meta.createdAtEpochMillis,
  );

  await deps.bucket.deleteObject(meta.storagePath);
  await deps.store.markObjectDeleted(meta.objectId, actorUid, nowMs);

  return { objectId: meta.objectId, deleted: true };
}
