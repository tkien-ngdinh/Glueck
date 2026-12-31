/**
 * T02b FCM Push Event Core (owned by G4 - Quỳnh).
 *
 * Pure, dependency-injected domain logic responsible for:
 * 1. Strict allowlist payload sanitization (Zero-PHI/PII in push).
 * 2. Per-caller sliding-window rate limiting and server-side caller authorization.
 * 3. Per-recipient C02 permission filtering (profile ownership, Scope x Action grants,
 *    server-time TTL, engagement isolation, and decoupled CallPolicy verification).
 * 4. Atomic retry-safe inbox delivery state (`PENDING` -> `DELIVERED` | `FAILED`) keyed by
 *    `SHA-256(callerUid + eventId)`, server-stamped `recipientAccountId`, data-only FCM
 *    multicast fan-out, and stale token pruning.
 */

import { createHash } from "crypto";

export type PushEventType =
  | "CALL_INCOMING"
  | "CALL_REVOKED"
  | "CALL_MISSED"
  | "HELP_REQUEST_CREATED"
  | "HELP_REQUEST_CLAIMED"
  | "HELP_REQUEST_UNCLAIMED"
  | "CHAT_MESSAGE_NEW"
  | "HEALTH_THRESHOLD_EXCEEDED"
  | "ACCESS_CHANGED"
  | "SYNC_HINT";

export type PushGenericTitleKey =
  | "push_title_call_incoming"
  | "push_title_call_revoked"
  | "push_title_call_missed"
  | "push_title_help_request"
  | "push_title_chat_message"
  | "push_title_health_threshold"
  | "push_title_access_changed"
  | "push_title_sync_hint";

export interface SanitizedFcmDataPayload {
  eventId: string;
  eventType: PushEventType;
  targetRouteId: string;
  genericTitleKey: PushGenericTitleKey;
  occurredAtEpochMillis: string;
  profileId?: string;
  engagementId?: string;
  senderAccountId?: string;
  /** Server-stamped intended recipient UID for shared-device isolation on Android. */
  recipientAccountId?: string;
}

export type PushValidationResult =
  | { ok: true; recipientAccountIds: string[]; data: SanitizedFcmDataPayload }
  | { ok: false; code: "INVALID_PAYLOAD" | "DISALLOWED_KEYS"; reason: string };

export type PushInboxClaimResult = "CLAIMED" | "ALREADY_DELIVERED" | "IN_PROGRESS";
export type PushDeliveryStatus = "DELIVERED" | "FAILED";

export interface GrantSnapshot {
  status: string;
  targetType: string;
  profileId: string;
  ownerAccountId: string;
  granteeAccountId: string;
  role?: string | null;
  engagementId?: string | null;
  effectiveFromMs: number;
  expiresAtMs: number | null;
  scopes: Record<string, string[]>;
}

export interface CallPolicySnapshot {
  id: string;
  callerAccountId: string;
  calleeAccountId: string;
  profileId?: string | null;
  engagementId?: string | null;
  isRevoked: boolean;
  canInitiate: boolean;
  allowedAudio: boolean;
  allowedVideo: boolean;
  effectiveFromMs: number;
  expiresAtMs: number | null;
}

export interface CallParticipantSnapshot {
  profileId: string | null;
  participants: string[];
}

export interface DeviceTokenRecord {
  tokenId: string;
  token: string;
}

export interface MulticastSendResult {
  successCount: number;
  failureCount: number;
  invalidTokens: string[];
}

/**
 * Per-caller rate limiter abstraction to prevent push fan-out spam.
 */
export interface PushRateLimiter {
  /** Consumes one request quota for [callerUid] at [nowMs]. Returns false when limit exceeded. */
  consume(callerUid: string, nowMs: number): boolean;
}

/**
 * Lightweight in-memory sliding-window rate limiter keyed by callerUid.
 * Scoped per running server instance (resets on restart; suitable for single-instance Render Free Tier).
 */
export class InMemorySlidingWindowRateLimiter implements PushRateLimiter {
  private readonly timestampsByCaller = new Map<string, number[]>();

  constructor(
    private readonly maxRequests: number = 30,
    private readonly windowMs: number = 60_000,
  ) {}

  consume(callerUid: string, nowMs: number): boolean {
    const cutoff = nowMs - this.windowMs;
    const history = (this.timestampsByCaller.get(callerUid) ?? []).filter((ts) => ts > cutoff);
    if (history.length >= this.maxRequests) {
      this.timestampsByCaller.set(callerUid, history);
      return false;
    }
    history.push(nowMs);
    this.timestampsByCaller.set(callerUid, history);
    if (this.timestampsByCaller.size > 500) {
      for (const [uid, times] of this.timestampsByCaller.entries()) {
        const active = times.filter((ts) => ts > cutoff);
        if (active.length === 0) this.timestampsByCaller.delete(uid);
        else this.timestampsByCaller.set(uid, active);
      }
    }
    return true;
  }
}

/**
 * Persistence abstraction for server-side C02 lookup, FCM device tokens, and retry-safe inbox receipts.
 */
export interface PushStore {
  hasThresholdBreach(profileId: string, eventId: string, authorUid: string): Promise<boolean>;
  /** Returns ownerAccountId for a profile, or null if not found. */
  getProfileOwner(profileId: string): Promise<string | null>;
  /** Returns the PROFILE grant document for (profileId, granteeUid), or null if absent. */
  getProfileGrant(profileId: string, granteeUid: string): Promise<GrantSnapshot | null>;
  /** Returns all CallPolicy records for a caller -> callee pair. */
  getCallPolicies(callerUid: string, calleeUid: string): Promise<CallPolicySnapshot[]>;
  /** Returns participant metadata for an existing C11 call, or null if absent. */
  getCall(callId: string): Promise<CallParticipantSnapshot | null>;
  /** Lists registered Android FCM tokens for a user account. */
  getDeviceTokens(uid: string): Promise<DeviceTokenRecord[]>;
  /** Deletes stale/invalid FCM token documents by tokenId. */
  deleteDeviceTokens(uid: string, tokenIds: string[]): Promise<void>;
  /**
   * Atomically claims delivery for `users/{uid}/push_inbox/{dedupeDocId}`.
   * - Creates a `PENDING` receipt if absent and returns `"CLAIMED"`.
   * - Re-claims when a previous attempt ended in `FAILED` (or a stale `PENDING`) so retry sends FCM.
   * - Returns `"ALREADY_DELIVERED"` when already delivered (true idempotency, skips duplicate FCM).
   * - Returns `"IN_PROGRESS"` when a fresh PENDING attempt (< 15s) is already underway.
   */
  claimPushInboxDelivery(
    uid: string,
    dedupeDocId: string,
    callerUid: string,
    payload: SanitizedFcmDataPayload,
    dispatchedAtEpochMillis: number,
  ): Promise<PushInboxClaimResult>;
  /** Records the final FCM delivery outcome (`DELIVERED` or `FAILED`) on the inbox receipt. */
  markPushInboxDelivery(
    uid: string,
    dedupeDocId: string,
    status: PushDeliveryStatus,
    updatedAtEpochMillis: number,
  ): Promise<void>;
}

/**
 * Delivery transport abstraction for sending data-only FCM multicast messages.
 */
export interface PushTransport {
  /** Sends a data-only FCM message to one or more device registration tokens. */
  sendDataMulticast(tokens: string[], data: Record<string, string>): Promise<MulticastSendResult>;
}

export interface PushDispatchDeps {
  store: PushStore;
  transport: PushTransport;
  now: () => number;
  rateLimiter?: PushRateLimiter;
}

export type DispatchPushOutcome =
  | {
      ok: true;
      status: 200;
      eventId: string;
      eventType: PushEventType;
      deliveredAccountIds: string[];
      deduplicatedCount: number;
      failedDeliveryCount: number;
      deniedCount: number;
      /** Populated only when caller is verified profile owner to avoid leaking membership/grants. */
      deniedAccountIds: string[];
      fcmSentCount: number;
      fcmFailedCount: number;
      prunedTokenCount: number;
      fcmDataPayload: SanitizedFcmDataPayload;
    }
  | {
      ok: false;
      status: 400 | 401 | 403 | 429;
      error: "UNAUTHENTICATED" | "INVALID_PAYLOAD" | "DISALLOWED_KEYS" | "FORBIDDEN" | "RATE_LIMITED";
      message: string;
    };

const ALLOWED_REQUEST_KEYS = new Set<string>([
  "recipientAccountIds",
  "eventId",
  "eventType",
  "targetRouteId",
  "genericTitleKey",
  "occurredAtEpochMillis",
  "profileId",
  "engagementId",
  "senderAccountId",
]);

const EXPECTED_TITLE_BY_EVENT: Record<PushEventType, PushGenericTitleKey> = {
  CALL_INCOMING: "push_title_call_incoming",
  CALL_REVOKED: "push_title_call_revoked",
  CALL_MISSED: "push_title_call_missed",
  HELP_REQUEST_CREATED: "push_title_help_request",
  HELP_REQUEST_CLAIMED: "push_title_help_request",
  HELP_REQUEST_UNCLAIMED: "push_title_help_request",
  CHAT_MESSAGE_NEW: "push_title_chat_message",
  HEALTH_THRESHOLD_EXCEEDED: "push_title_health_threshold",
  ACCESS_CHANGED: "push_title_access_changed",
  SYNC_HINT: "push_title_sync_hint",
};

const REQUIRED_CONTEXT_FIELDS_BY_EVENT: Record<
  PushEventType,
  ReadonlyArray<"senderAccountId" | "profileId">
> = {
  CALL_INCOMING: ["senderAccountId"],
  CALL_MISSED: ["senderAccountId"],
  CALL_REVOKED: [],
  HELP_REQUEST_CREATED: ["profileId"],
  HELP_REQUEST_CLAIMED: ["profileId"],
  HELP_REQUEST_UNCLAIMED: ["profileId"],
  CHAT_MESSAGE_NEW: ["profileId"],
  HEALTH_THRESHOLD_EXCEEDED: ["profileId"],
  ACCESS_CHANGED: [],
  SYNC_HINT: [],
};

const OPAQUE_ID_REGEX = /^[A-Za-z0-9._:-]{1,128}$/;

/**
 * Checks whether a value is a safe opaque identifier without whitespace or path traversal.
 *
 * @param value Candidate value to check.
 * @returns True if value is a safe opaque ID string.
 */
export function isValidOpaqueId(value: unknown): value is string {
  return typeof value === "string" && OPAQUE_ID_REGEX.test(value) && !value.includes("..");
}

/**
 * Derives a collision-resistant Firestore document ID scoped to `(callerUid, eventId)`
 * so one caller cannot overwrite another caller's push receipt while retries remain idempotent.
 *
 * @param callerUid Authenticated caller UID.
 * @param eventId Client-provided opaque event ID.
 * @returns 64-character lowercase SHA-256 hex digest.
 */
export function inboxDocumentId(callerUid: string, eventId: string): string {
  const key = `${callerUid.length}:${callerUid}${eventId}`;
  return createHash("sha256").update(key, "utf8").digest("hex");
}

/**
 * Validates and builds a sanitized, data-only FCM push payload from an untrusted request body.
 * Rejects any key outside ALLOWED_REQUEST_KEYS to guarantee Zero-PHI/PII push hygiene.
 *
 * @param rawBody Untrusted JSON request body.
 * @returns Structured validation result containing sanitized data or a rejection reason.
 */
export function validateAndBuildPushPayload(rawBody: unknown): PushValidationResult {
  if (typeof rawBody !== "object" || rawBody === null || Array.isArray(rawBody)) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "Request body must be a JSON object.",
    };
  }

  const record = rawBody as Record<string, unknown>;
  const disallowedKeys = Object.keys(record).filter((key) => !ALLOWED_REQUEST_KEYS.has(key));
  if (disallowedKeys.length > 0) {
    return {
      ok: false,
      code: "DISALLOWED_KEYS",
      reason: `Disallowed payload keys rejected: ${disallowedKeys.sort().join(", ")}`,
    };
  }

  const recipientsRaw = record["recipientAccountIds"];
  if (
    !Array.isArray(recipientsRaw) ||
    recipientsRaw.length === 0 ||
    recipientsRaw.length > 20 ||
    !recipientsRaw.every((uid) => isValidOpaqueId(uid))
  ) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "recipientAccountIds must be a non-empty array (max 20) of valid account IDs.",
    };
  }

  const eventId = record["eventId"];
  const targetRouteId = record["targetRouteId"];
  if (!isValidOpaqueId(eventId) || !isValidOpaqueId(targetRouteId)) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "eventId and targetRouteId must be valid opaque IDs.",
    };
  }

  const eventTypeRaw = record["eventType"];
  if (typeof eventTypeRaw !== "string" || !(eventTypeRaw in EXPECTED_TITLE_BY_EVENT)) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "Unknown or missing eventType.",
    };
  }
  const eventType = eventTypeRaw as PushEventType;

  const expectedTitleKey = EXPECTED_TITLE_BY_EVENT[eventType];
  if (record["genericTitleKey"] !== expectedTitleKey) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: `genericTitleKey must be '${expectedTitleKey}' for eventType '${eventType}'.`,
    };
  }

  const occurredAtRaw = record["occurredAtEpochMillis"];
  const occurredAtNum =
    typeof occurredAtRaw === "number"
      ? occurredAtRaw
      : typeof occurredAtRaw === "string"
        ? Number(occurredAtRaw)
        : NaN;
  if (!Number.isSafeInteger(occurredAtNum) || occurredAtNum <= 0) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "occurredAtEpochMillis must be a positive integer epoch timestamp.",
    };
  }

  const data: SanitizedFcmDataPayload = {
    eventId,
    eventType,
    targetRouteId,
    genericTitleKey: expectedTitleKey,
    occurredAtEpochMillis: String(occurredAtNum),
  };

  for (const optionalKey of ["profileId", "engagementId", "senderAccountId"] as const) {
    const optionalVal = record[optionalKey];
    if (optionalVal !== undefined && optionalVal !== null) {
      if (!isValidOpaqueId(optionalVal)) {
        return {
          ok: false,
          code: "INVALID_PAYLOAD",
          reason: `${optionalKey} must be a valid opaque ID when provided.`,
        };
      }
      data[optionalKey] = optionalVal;
    }
  }

  for (const requiredField of REQUIRED_CONTEXT_FIELDS_BY_EVENT[eventType]) {
    if (!data[requiredField]) {
      return {
        ok: false,
        code: "INVALID_PAYLOAD",
        reason: `${eventType} requires ${requiredField}.`,
      };
    }
  }

  const uniqueRecipients = Array.from(new Set(recipientsRaw));

  return {
    ok: true,
    recipientAccountIds: uniqueRecipients,
    data,
  };
}

/**
 * Converts a [SanitizedFcmDataPayload] into a flat string map safe for FCM data payloads.
 *
 * @param payload Sanitized push payload.
 * @returns String-only key-value map containing only allowlisted keys.
 */
export function toFcmStringMap(payload: SanitizedFcmDataPayload): Record<string, string> {
  const map: Record<string, string> = {
    eventId: payload.eventId,
    eventType: payload.eventType,
    targetRouteId: payload.targetRouteId,
    genericTitleKey: payload.genericTitleKey,
    occurredAtEpochMillis: payload.occurredAtEpochMillis,
  };
  if (payload.profileId) map.profileId = payload.profileId;
  if (payload.engagementId) map.engagementId = payload.engagementId;
  if (payload.senderAccountId) map.senderAccountId = payload.senderAccountId;
  if (payload.recipientAccountId) map.recipientAccountId = payload.recipientAccountId;
  return map;
}

interface RequestLookupCache {
  getProfileOwner(profileId: string): Promise<string | null>;
  getCall(callId: string): Promise<CallParticipantSnapshot | null>;
}

function createRequestCache(store: PushStore): RequestLookupCache {
  const ownerCache = new Map<string, string | null>();
  const callCache = new Map<string, CallParticipantSnapshot | null>();
  return {
    async getProfileOwner(profileId: string): Promise<string | null> {
      if (ownerCache.has(profileId)) return ownerCache.get(profileId) ?? null;
      const owner = await store.getProfileOwner(profileId);
      ownerCache.set(profileId, owner);
      return owner;
    },
    async getCall(callId: string): Promise<CallParticipantSnapshot | null> {
      if (callCache.has(callId)) return callCache.get(callId) ?? null;
      const call = await store.getCall(callId);
      callCache.set(callId, call);
      return call;
    },
  };
}

export function isGrantActiveNow(
  grant: GrantSnapshot | null,
  expectedProfileId: string,
  expectedOwnerId: string,
  expectedGranteeId: string,
  nowMs: number,
): grant is GrantSnapshot {
  if (!grant) return false;
  if (grant.status !== "ACTIVE") return false;
  if (grant.targetType !== "PROFILE") return false;
  if (grant.profileId !== expectedProfileId) return false;
  if (grant.ownerAccountId !== expectedOwnerId) return false;
  if (grant.granteeAccountId !== expectedGranteeId) return false;
  if (!Number.isFinite(grant.effectiveFromMs) || nowMs < grant.effectiveFromMs) return false;
  if (grant.expiresAtMs !== null && (!Number.isFinite(grant.expiresAtMs) || nowMs >= grant.expiresAtMs)) {
    return false;
  }
  return true;
}

export function grantAllowsScopeAction(
  grant: GrantSnapshot,
  scope: string,
  action: string,
  engagementId?: string,
): boolean {
  const actions = grant.scopes[scope];
  if (!Array.isArray(actions) || !actions.includes(action)) return false;
  const grantEngagement = grant.engagementId ?? null;
  if (grant.role === "EXTERNAL_HELPER") {
    if (!grantEngagement) return false;
    if (engagementId && grantEngagement !== engagementId) return false;
  } else if (engagementId && grantEngagement !== null && grantEngagement !== engagementId) {
    return false;
  }
  return true;
}

function grantHasAnyMutatingAction(grant: GrantSnapshot): boolean {
  for (const actions of Object.values(grant.scopes)) {
    if (Array.isArray(actions) && actions.some((a) => a === "WRITE" || a === "CONFIRM_INTAKE")) {
      return true;
    }
  }
  return false;
}

async function hasProfileScope(
  store: PushStore,
  cache: RequestLookupCache,
  uid: string,
  profileId: string,
  scope: string,
  action: string,
  nowMs: number,
  engagementId?: string,
): Promise<boolean> {
  const ownerUid = await cache.getProfileOwner(profileId);
  if (!ownerUid) return false;
  if (ownerUid === uid) return true;
  const grant = await store.getProfileGrant(profileId, uid);
  if (!isGrantActiveNow(grant, profileId, ownerUid, uid, nowMs)) return false;
  return grantAllowsScopeAction(grant, scope, action, engagementId);
}

function hasActiveCallPolicy(
  policies: CallPolicySnapshot[],
  profileId: string | undefined,
  engagementId: string | undefined,
  nowMs: number,
): boolean {
  for (const policy of policies) {
    if (profileId && policy.profileId && policy.profileId !== profileId) continue;
    if (engagementId && policy.engagementId && policy.engagementId !== engagementId) continue;
    if (policy.isRevoked) continue;
    if (!Number.isFinite(policy.effectiveFromMs) || nowMs < policy.effectiveFromMs) continue;
    if (policy.expiresAtMs !== null && (!Number.isFinite(policy.expiresAtMs) || nowMs >= policy.expiresAtMs)) {
      continue;
    }
    if (!policy.canInitiate || (!policy.allowedAudio && !policy.allowedVideo)) continue;
    return true;
  }
  return false;
}

/** Owner of [profileId], or WRITE on a care-coordination scope of it: who may send help events. */
export async function canSendHelp(
  store: PushStore,
  uid: string,
  profileId: string,
  nowMs: number,
  engagementId?: string,
  cache: RequestLookupCache = createRequestCache(store),
): Promise<boolean> {
  for (const scope of ["PROFILE_CORE", "CARE_TASKS_HANDOFF", "SUPPORT_SHIFTS"] as const) {
    if (await hasProfileScope(store, cache, uid, profileId, scope, "WRITE", nowMs, engagementId)) return true;
  }
  return false;
}

/**
 * Verifies whether the authenticated caller [callerUid] is permitted to dispatch [payload].
 *
 * C02 alignment for HELP_REQUEST_*: per C02_access_checker.md, claiming/unclaiming/creating
 * help requests is a mutating care-coordination action; OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER,
 * and engagement-scoped EXTERNAL_HELPER hold WRITE on PROFILE_CORE, CARE_TASKS_HANDOFF, or
 * SUPPORT_SHIFTS, whereas VIEW_ONLY (READ-only) is properly blocked.
 */
async function isCallerAuthorized(
  store: PushStore,
  cache: RequestLookupCache,
  callerUid: string,
  recipients: string[],
  payload: SanitizedFcmDataPayload,
  nowMs: number,
): Promise<boolean> {
  switch (payload.eventType) {
    case "CALL_INCOMING":
    case "CALL_MISSED":
      return payload.senderAccountId === callerUid;

    case "CALL_REVOKED": {
      const call = await cache.getCall(payload.targetRouteId);
      if (!call) return false;
      if (call.participants.includes(callerUid)) return true;
      if (call.profileId) {
        const ownerUid = await cache.getProfileOwner(call.profileId);
        return ownerUid === callerUid;
      }
      return false;
    }

    case "HELP_REQUEST_CREATED":
    case "HELP_REQUEST_CLAIMED":
    case "HELP_REQUEST_UNCLAIMED":
      return canSendHelp(store, callerUid, payload.profileId!, nowMs, payload.engagementId, cache);

    case "CHAT_MESSAGE_NEW":
      return hasProfileScope(
        store,
        cache,
        callerUid,
        payload.profileId!,
        "CARE_CHAT",
        "WRITE",
        nowMs,
        payload.engagementId,
      );

    case "ACCESS_CHANGED": {
      const effectiveProfileId = payload.profileId ?? payload.targetRouteId;
      const ownerUid = await cache.getProfileOwner(effectiveProfileId);
      if (ownerUid && ownerUid === callerUid) return true;
      return recipients.length === 1 && recipients[0] === callerUid;
    }

    case "HEALTH_THRESHOLD_EXCEEDED":
      return recipients.length === 1 && recipients[0] === callerUid
        && payload.profileId === payload.targetRouteId && !payload.engagementId && !payload.senderAccountId
        && await hasProfileScope(store, cache, callerUid, payload.profileId, "HEALTH_TRACKING", "WRITE", nowMs)
        && await store.hasThresholdBreach(payload.profileId, payload.eventId, callerUid);

    case "SYNC_HINT": {
      if (!payload.profileId) {
        return recipients.every((uid) => uid === callerUid);
      }
      const ownerUid = await cache.getProfileOwner(payload.profileId);
      if (!ownerUid) return false;
      if (ownerUid === callerUid) return true;
      const grant = await store.getProfileGrant(payload.profileId, callerUid);
      if (!isGrantActiveNow(grant, payload.profileId, ownerUid, callerUid, nowMs)) return false;
      if (recipients.every((uid) => uid === callerUid)) return true;
      return grantHasAnyMutatingAction(grant);
    }
  }
}

/**
 * Verifies whether [recipientUid] is authorized under C02 rules to receive [payload] at [nowMs].
 */
async function isRecipientAuthorized(
  store: PushStore,
  cache: RequestLookupCache,
  callerUid: string,
  recipientUid: string,
  payload: SanitizedFcmDataPayload,
  nowMs: number,
): Promise<boolean> {
  switch (payload.eventType) {
    case "CALL_INCOMING":
    case "CALL_MISSED": {
      const policies = await store.getCallPolicies(payload.senderAccountId!, recipientUid);
      return hasActiveCallPolicy(policies, payload.profileId, payload.engagementId, nowMs);
    }

    case "CALL_REVOKED": {
      const call = await cache.getCall(payload.targetRouteId);
      return call !== null && call.participants.includes(recipientUid);
    }

    case "HELP_REQUEST_CREATED":
    case "HELP_REQUEST_CLAIMED":
    case "HELP_REQUEST_UNCLAIMED": {
      const profileId = payload.profileId!;
      const canCore = await hasProfileScope(
        store,
        cache,
        recipientUid,
        profileId,
        "PROFILE_CORE",
        "READ",
        nowMs,
        payload.engagementId,
      );
      if (canCore) return true;
      if (payload.engagementId) {
        const canHandoff = await hasProfileScope(
          store,
          cache,
          recipientUid,
          profileId,
          "CARE_TASKS_HANDOFF",
          "READ",
          nowMs,
          payload.engagementId,
        );
        if (canHandoff) return true;
        return hasProfileScope(
          store,
          cache,
          recipientUid,
          profileId,
          "SUPPORT_SHIFTS",
          "READ",
          nowMs,
          payload.engagementId,
        );
      }
      return false;
    }

    case "CHAT_MESSAGE_NEW":
      return hasProfileScope(
        store,
        cache,
        recipientUid,
        payload.profileId!,
        "CARE_CHAT",
        "READ",
        nowMs,
        payload.engagementId,
      );

    case "ACCESS_CHANGED": {
      const effectiveProfileId = payload.profileId ?? payload.targetRouteId;
      const ownerUid = await cache.getProfileOwner(effectiveProfileId);
      if (!ownerUid) return false;
      if (ownerUid === recipientUid) return true;
      const grant = await store.getProfileGrant(effectiveProfileId, recipientUid);
      return grant !== null && grant.ownerAccountId === ownerUid && grant.granteeAccountId === recipientUid;
    }

    case "HEALTH_THRESHOLD_EXCEEDED":
      return recipientUid === callerUid && payload.profileId === payload.targetRouteId
        && await hasProfileScope(store, cache, recipientUid, payload.profileId, "HEALTH_TRACKING", "READ", nowMs);

    case "SYNC_HINT": {
      if (!payload.profileId) {
        return recipientUid === callerUid;
      }
      const ownerUid = await cache.getProfileOwner(payload.profileId);
      if (!ownerUid) return false;
      if (ownerUid === recipientUid) return true;
      const grant = await store.getProfileGrant(payload.profileId, recipientUid);
      return isGrantActiveNow(grant, payload.profileId, ownerUid, recipientUid, nowMs);
    }
  }
}

async function shouldExposeDeniedIds(
  cache: RequestLookupCache,
  callerUid: string,
  payload: SanitizedFcmDataPayload,
): Promise<boolean> {
  const effectiveProfileId =
    payload.profileId ?? (payload.eventType === "ACCESS_CHANGED" ? payload.targetRouteId : undefined);
  if (!effectiveProfileId) return false;
  const ownerUid = await cache.getProfileOwner(effectiveProfileId);
  return ownerUid === callerUid;
}

/**
 * End-to-end server-side T02b push event dispatcher.
 *
 * Enforces rate limiting, payload hygiene, caller and per-recipient C02 authorization,
 * retry-safe idempotent inbox delivery tracking (`PENDING` -> `DELIVERED` | `FAILED`),
 * data-only FCM multicast fan-out (with server-stamped recipientAccountId), and stale token pruning.
 *
 * @param deps Store, transport, rate limiter, and server clock dependencies.
 * @param callerUid Verified UID from Firebase Auth ID token.
 * @param rawBody Untrusted JSON request payload.
 * @returns Structured HTTP outcome with delivery metrics.
 */
export async function dispatchPushEventCore(
  deps: PushDispatchDeps,
  callerUid: string,
  rawBody: unknown,
): Promise<DispatchPushOutcome> {
  if (!isValidOpaqueId(callerUid)) {
    return {
      ok: false,
      status: 401,
      error: "UNAUTHENTICATED",
      message: "Authenticated caller UID is required.",
    };
  }

  const nowMs = deps.now();
  if (deps.rateLimiter && !deps.rateLimiter.consume(callerUid, nowMs)) {
    return {
      ok: false,
      status: 429,
      error: "RATE_LIMITED",
      message: "Too many push dispatch requests. Please retry later.",
    };
  }

  const validation = validateAndBuildPushPayload(rawBody);
  if (!validation.ok) {
    return {
      ok: false,
      status: 400,
      error: validation.code,
      message: validation.reason,
    };
  }

  const cache = createRequestCache(deps.store);
  const { recipientAccountIds, data } = validation;
  const callerAllowed = await isCallerAuthorized(
    deps.store,
    cache,
    callerUid,
    recipientAccountIds,
    data,
    nowMs,
  );
  if (!callerAllowed) {
    return {
      ok: false,
      status: 403,
      error: "FORBIDDEN",
      message: `Caller is not authorized to dispatch ${data.eventType}.`,
    };
  }

  const deliveredAccountIds: string[] = [];
  const deniedList: string[] = [];
  let deduplicatedCount = 0;
  let failedDeliveryCount = 0;
  let fcmSentCount = 0;
  let fcmFailedCount = 0;
  let prunedTokenCount = 0;
  const dedupeDocId = inboxDocumentId(callerUid, data.eventId);

  for (const recipientUid of recipientAccountIds) {
    const allowed = await isRecipientAuthorized(
      deps.store,
      cache,
      callerUid,
      recipientUid,
      data,
      nowMs,
    );
    if (!allowed) {
      deniedList.push(recipientUid);
      continue;
    }

    const recipientPayload: SanitizedFcmDataPayload = {
      ...data,
      recipientAccountId: recipientUid,
    };

    const claim = await deps.store.claimPushInboxDelivery(
      recipientUid,
      dedupeDocId,
      callerUid,
      recipientPayload,
      nowMs,
    );

    if (claim === "ALREADY_DELIVERED") {
      deliveredAccountIds.push(recipientUid);
      deduplicatedCount += 1;
      continue;
    }

    if (claim === "IN_PROGRESS") {
      deduplicatedCount += 1;
      continue;
    }

    try {
      const tokenRecords = await deps.store.getDeviceTokens(recipientUid);
      if (tokenRecords.length === 0) {
        await deps.store.markPushInboxDelivery(recipientUid, dedupeDocId, "DELIVERED", nowMs);
        deliveredAccountIds.push(recipientUid);
        continue;
      }

      const sendRes = await deps.transport.sendDataMulticast(
        tokenRecords.map((r) => r.token),
        toFcmStringMap(recipientPayload),
      );
      fcmSentCount += sendRes.successCount;
      fcmFailedCount += sendRes.failureCount;

      if (sendRes.invalidTokens.length > 0) {
        const invalidSet = new Set(sendRes.invalidTokens);
        const staleIds = tokenRecords
          .filter((r) => invalidSet.has(r.token))
          .map((r) => r.tokenId);
        if (staleIds.length > 0) {
          await deps.store.deleteDeviceTokens(recipientUid, staleIds);
          prunedTokenCount += staleIds.length;
        }
      }

      const nonInvalidFailures = sendRes.failureCount - sendRes.invalidTokens.length;
      const delivered = sendRes.successCount > 0 || nonInvalidFailures <= 0;
      await deps.store.markPushInboxDelivery(
        recipientUid,
        dedupeDocId,
        delivered ? "DELIVERED" : "FAILED",
        nowMs,
      );
      if (delivered) {
        deliveredAccountIds.push(recipientUid);
      } else {
        failedDeliveryCount += 1;
      }
    } catch (err) {
      // Log only error class name (Zero-PHI/PII: never log payload, tokens, or message bodies).
      const errorClass = err instanceof Error ? err.name : typeof err;
      console.error(`[T02b] Push delivery failed (${errorClass})`);
      fcmFailedCount += 1;
      failedDeliveryCount += 1;
      try {
        await deps.store.markPushInboxDelivery(recipientUid, dedupeDocId, "FAILED", nowMs);
      } catch (markErr) {
        const markErrClass = markErr instanceof Error ? markErr.name : typeof markErr;
        console.error(`[T02b] Failed to mark inbox receipt FAILED (${markErrClass})`);
      }
    }
  }

  const exposeDenied = await shouldExposeDeniedIds(cache, callerUid, data);

  return {
    ok: true,
    status: 200,
    eventId: data.eventId,
    eventType: data.eventType,
    deliveredAccountIds,
    deduplicatedCount,
    failedDeliveryCount,
    deniedCount: deniedList.length,
    deniedAccountIds: exposeDenied ? deniedList : [],
    fcmSentCount,
    fcmFailedCount,
    prunedTokenCount,
    fcmDataPayload: data,
  };
}
