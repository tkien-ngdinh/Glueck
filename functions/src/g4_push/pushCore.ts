/**
 * T02b FCM Push Event Core (owned by G4 - Quỳnh).
 *
 * Pure, dependency-injected domain logic responsible for:
 * 1. Strict 8-key allowlist payload sanitization (Zero-PHI/PII in push).
 * 2. Server-side caller authorization and per-recipient C02 permission checks
 *    (profile ownership, Scope x Action grants, server-time TTL, engagement isolation,
 *    and decoupled CallPolicy verification).
 * 3. Data-only FCM multicast fan-out, invalid token pruning, and non-PII inbox receipts.
 */

export type PushEventType =
  | "CALL_INCOMING"
  | "CALL_REVOKED"
  | "CALL_MISSED"
  | "HELP_REQUEST_CREATED"
  | "HELP_REQUEST_CLAIMED"
  | "HELP_REQUEST_UNCLAIMED"
  | "CHAT_MESSAGE_NEW"
  | "ACCESS_CHANGED"
  | "SYNC_HINT";

export type PushGenericTitleKey =
  | "push_title_call_incoming"
  | "push_title_call_revoked"
  | "push_title_call_missed"
  | "push_title_help_request"
  | "push_title_chat_message"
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
}

export type PushValidationResult =
  | { ok: true; recipientAccountIds: string[]; data: SanitizedFcmDataPayload }
  | { ok: false; code: "INVALID_PAYLOAD" | "DISALLOWED_KEYS"; reason: string };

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
 * Persistence abstraction for server-side C02 lookup, FCM device tokens, and push inbox receipts.
 */
export interface PushStore {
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
  /** Persists a sanitized Zero-PHI delivery record to users/{uid}/push_inbox/{eventId}. */
  writePushInbox(
    uid: string,
    eventId: string,
    payload: SanitizedFcmDataPayload,
    dispatchedAtEpochMillis: number,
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
}

export type DispatchPushOutcome =
  | {
      ok: true;
      status: 200;
      eventId: string;
      eventType: PushEventType;
      deliveredAccountIds: string[];
      deniedAccountIds: string[];
      fcmSentCount: number;
      fcmFailedCount: number;
      prunedTokenCount: number;
      fcmDataPayload: SanitizedFcmDataPayload;
    }
  | {
      ok: false;
      status: 400 | 401 | 403;
      error: "UNAUTHENTICATED" | "INVALID_PAYLOAD" | "DISALLOWED_KEYS" | "FORBIDDEN";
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
  return (
    typeof value === "string" &&
    OPAQUE_ID_REGEX.test(value) &&
    !value.includes("..")
  );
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

  // Deduplicate recipientAccountIds while preserving order.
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
  return map;
}

/**
 * Checks whether a profile grant is active and valid at [nowMs], matching C02 firestore.rules.
 *
 * @param grant Grant snapshot loaded from Firestore.
 * @param expectedProfileId Target profile ID.
 * @param expectedOwnerId Verified profile owner UID.
 * @param expectedGranteeId Grantee UID being checked.
 * @param nowMs Authoritative server epoch millis.
 * @returns True if the grant is active and within its TTL window.
 */
function isGrantActiveNow(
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
  if (nowMs < grant.effectiveFromMs) return false;
  if (grant.expiresAtMs !== null && nowMs >= grant.expiresAtMs) return false;
  return true;
}

/**
 * Evaluates whether [grant] grants [action] on [scope] while honoring C10 engagement isolation.
 *
 * @param grant Active grant snapshot.
 * @param scope Target CareScope string.
 * @param action Target CareAction string.
 * @param engagementId Optional engagement ID from the event context.
 * @returns True if scope, action, and engagement rules allow access.
 */
function grantAllowsScopeAction(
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

/**
 * Checks whether an actor is owner of [profileId] or holds an active grant allowing [scope]/[action].
 */
async function hasProfileScope(
  store: PushStore,
  uid: string,
  profileId: string,
  scope: string,
  action: string,
  nowMs: number,
  engagementId?: string,
): Promise<boolean> {
  const ownerUid = await store.getProfileOwner(profileId);
  if (!ownerUid) return false;
  if (ownerUid === uid) return true;
  const grant = await store.getProfileGrant(profileId, uid);
  if (!isGrantActiveNow(grant, profileId, ownerUid, uid, nowMs)) return false;
  return grantAllowsScopeAction(grant, scope, action, engagementId);
}

/**
 * Evaluates C02 CallPolicy records at [nowMs], decoupled from medical profile grants.
 */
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
    if (nowMs < policy.effectiveFromMs) continue;
    if (policy.expiresAtMs !== null && nowMs >= policy.expiresAtMs) continue;
    if (!policy.canInitiate || (!policy.allowedAudio && !policy.allowedVideo)) continue;
    return true;
  }
  return false;
}

/**
 * Verifies whether the authenticated caller [callerUid] is permitted to dispatch [payload].
 */
async function isCallerAuthorized(
  store: PushStore,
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
      const call = await store.getCall(payload.targetRouteId);
      if (call) {
        if (call.participants.includes(callerUid)) return true;
        if (call.profileId) {
          const ownerUid = await store.getProfileOwner(call.profileId);
          return ownerUid === callerUid;
        }
        return false;
      }
      if (payload.profileId) {
        const ownerUid = await store.getProfileOwner(payload.profileId);
        return ownerUid === callerUid;
      }
      return payload.senderAccountId === callerUid;
    }

    case "HELP_REQUEST_CREATED":
    case "HELP_REQUEST_CLAIMED":
    case "HELP_REQUEST_UNCLAIMED": {
      const profileId = payload.profileId!;
      const canCore = await hasProfileScope(
        store,
        callerUid,
        profileId,
        "PROFILE_CORE",
        "READ",
        nowMs,
        payload.engagementId,
      );
      if (canCore) return true;
      if (payload.engagementId) {
        return hasProfileScope(
          store,
          callerUid,
          profileId,
          "CARE_TASKS_HANDOFF",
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
        callerUid,
        payload.profileId!,
        "CARE_CHAT",
        "WRITE",
        nowMs,
        payload.engagementId,
      );

    case "ACCESS_CHANGED": {
      const effectiveProfileId = payload.profileId ?? payload.targetRouteId;
      const ownerUid = await store.getProfileOwner(effectiveProfileId);
      if (ownerUid && ownerUid === callerUid) return true;
      return recipients.length === 1 && recipients[0] === callerUid;
    }

    case "SYNC_HINT": {
      if (!payload.profileId) {
        return recipients.every((uid) => uid === callerUid);
      }
      const ownerUid = await store.getProfileOwner(payload.profileId);
      if (!ownerUid) return false;
      if (ownerUid === callerUid) return true;
      const grant = await store.getProfileGrant(payload.profileId, callerUid);
      return isGrantActiveNow(grant, payload.profileId, ownerUid, callerUid, nowMs);
    }
  }
}

/**
 * Verifies whether [recipientUid] is authorized under C02 rules to receive [payload] at [nowMs].
 */
async function isRecipientAuthorized(
  store: PushStore,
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
      const call = await store.getCall(payload.targetRouteId);
      if (call) {
        return call.participants.includes(recipientUid);
      }
      const policies = await store.getCallPolicies(
        payload.senderAccountId ?? callerUid,
        recipientUid,
      );
      return policies.length > 0;
    }

    case "HELP_REQUEST_CREATED":
    case "HELP_REQUEST_CLAIMED":
    case "HELP_REQUEST_UNCLAIMED": {
      const profileId = payload.profileId!;
      const canCore = await hasProfileScope(
        store,
        recipientUid,
        profileId,
        "PROFILE_CORE",
        "READ",
        nowMs,
        payload.engagementId,
      );
      if (canCore) return true;
      if (payload.engagementId) {
        return hasProfileScope(
          store,
          recipientUid,
          profileId,
          "CARE_TASKS_HANDOFF",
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
        recipientUid,
        payload.profileId!,
        "CARE_CHAT",
        "READ",
        nowMs,
        payload.engagementId,
      );

    case "ACCESS_CHANGED": {
      const effectiveProfileId = payload.profileId ?? payload.targetRouteId;
      const ownerUid = await store.getProfileOwner(effectiveProfileId);
      if (!ownerUid) return false;
      if (ownerUid === recipientUid) return true;
      // Newly revoked/expired grantees must still receive ACCESS_CHANGED to clear local caches;
      // strangers who never had a grant on this profile remain excluded.
      const grant = await store.getProfileGrant(effectiveProfileId, recipientUid);
      return grant !== null && grant.ownerAccountId === ownerUid && grant.granteeAccountId === recipientUid;
    }

    case "SYNC_HINT": {
      if (!payload.profileId) {
        return recipientUid === callerUid;
      }
      const ownerUid = await store.getProfileOwner(payload.profileId);
      if (!ownerUid) return false;
      if (ownerUid === recipientUid) return true;
      const grant = await store.getProfileGrant(payload.profileId, recipientUid);
      return isGrantActiveNow(grant, payload.profileId, ownerUid, recipientUid, nowMs);
    }
  }
}

/**
 * End-to-end server-side T02b push event dispatcher.
 *
 * Validates payload hygiene, enforces caller and per-recipient C02 permissions, writes
 * sanitized delivery receipts to each authorized recipient's push_inbox, dispatches
 * data-only FCM multicast messages, and prunes invalid registration tokens.
 *
 * @param deps Store, transport, and server clock dependencies.
 * @param callerUid Verified UID from Firebase Auth ID token.
 * @param rawBody Untrusted JSON request payload.
 * @returns Structured HTTP outcome with delivered and denied account lists.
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

  const validation = validateAndBuildPushPayload(rawBody);
  if (!validation.ok) {
    return {
      ok: false,
      status: 400,
      error: validation.code,
      message: validation.reason,
    };
  }

  const nowMs = deps.now();
  const { recipientAccountIds, data } = validation;
  const callerAllowed = await isCallerAuthorized(
    deps.store,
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
  const deniedAccountIds: string[] = [];
  let fcmSentCount = 0;
  let fcmFailedCount = 0;
  let prunedTokenCount = 0;
  const fcmMap = toFcmStringMap(data);

  for (const recipientUid of recipientAccountIds) {
    const allowed = await isRecipientAuthorized(
      deps.store,
      callerUid,
      recipientUid,
      data,
      nowMs,
    );
    if (!allowed) {
      deniedAccountIds.push(recipientUid);
      continue;
    }

    await deps.store.writePushInbox(recipientUid, data.eventId, data, nowMs);
    deliveredAccountIds.push(recipientUid);

    const tokenRecords = await deps.store.getDeviceTokens(recipientUid);
    if (tokenRecords.length === 0) continue;

    const sendRes = await deps.transport.sendDataMulticast(
      tokenRecords.map((r) => r.token),
      fcmMap,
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
  }

  return {
    ok: true,
    status: 200,
    eventId: data.eventId,
    eventType: data.eventType,
    deliveredAccountIds,
    deniedAccountIds,
    fcmSentCount,
    fcmFailedCount,
    prunedTokenCount,
    fcmDataPayload: data,
  };
}
