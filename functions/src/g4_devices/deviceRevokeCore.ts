/**
 * C22 Remote Device Revocation Core (owned by G4 - Quỳnh, #114).
 *
 * Pure, dependency-injected domain logic responsible for:
 * 1. Strict request allowlist validation (Zero-PHI/PII).
 * 2. Server-side authorization: only the household owner or the device's own paired account
 *    may revoke a paired device.
 * 3. Idempotent revocation of `households/{householdId}/devices/{deviceId}`, paired C02
 *    household grant revocation (for non-owner accounts), optional Firebase Auth refresh-token
 *    revocation so the remote device loses access immediately, and append-only audit logging.
 */

import { isValidOpaqueId } from "../g4_push/pushCore";

export interface PairedDeviceSnapshot {
  deviceId: string;
  householdId: string;
  ownerAccountId: string;
  pairedAccountId: string;
  status: "ACTIVE" | "REVOKED" | string;
  fcmTokenId?: string | null;
}

export interface DeviceRevokeRequest {
  householdId: string;
  deviceId: string;
  reason?: string;
  revokeAuthTokens: boolean;
}

export type DeviceRevokeValidationResult =
  | { ok: true; data: DeviceRevokeRequest }
  | { ok: false; code: "INVALID_PAYLOAD" | "DISALLOWED_KEYS"; message: string };

/**
 * Persistence and Firebase Auth administration adapter for C22 remote device revocation.
 */
export interface DeviceRevokeStore {
  /** Reads the household ownerAccountId, or null if the household does not exist. */
  getHouseholdOwner(householdId: string): Promise<string | null>;
  /** Reads the target device document under `households/{householdId}/devices/{deviceId}`. */
  getPairedDevice(householdId: string, deviceId: string): Promise<PairedDeviceSnapshot | null>;
  /**
   * Atomically transitions the device document to `REVOKED` and returns whether it was
   * already revoked before this call.
   */
  markDeviceRevoked(
    householdId: string,
    deviceId: string,
    revokedByUid: string,
    reason: string | null,
    nowMs: number,
  ): Promise<{ alreadyRevoked: boolean }>;
  /**
   * Revokes the `HOUSEHOLD__<householdId>__<granteeUid>` C02 grant if it exists and is active.
   * Returns true if a grant document was transitioned to `REVOKED`.
   */
  revokeHouseholdGrantIfActive(
    householdId: string,
    granteeUid: string,
    nowMs: number,
  ): Promise<boolean>;
  /** Removes a specific FCM token document for the revoked device if known. */
  deleteDeviceFcmToken(uid: string, fcmTokenId: string): Promise<void>;
  /** Revokes Firebase Auth refresh tokens for the paired account so active sessions expire. */
  revokeUserRefreshTokens(uid: string): Promise<boolean>;
  /** Appends a non-PII `DEVICE_REVOKED` audit record under `access_audits`. */
  appendRevocationAudit(
    ownerAccountId: string,
    actorUid: string,
    householdId: string,
    deviceId: string,
    pairedAccountId: string,
    nowMs: number,
  ): Promise<void>;
}

export interface DeviceRevokeDeps {
  store: DeviceRevokeStore;
  now: () => number;
}

export type DeviceRevokeOutcome =
  | {
      ok: true;
      status: 200;
      householdId: string;
      deviceId: string;
      deviceStatus: "REVOKED";
      alreadyRevoked: boolean;
      pairedAccountId: string;
      grantRevoked: boolean;
      refreshTokensRevoked: boolean;
      revokedAtEpochMillis: number;
    }
  | {
      ok: false;
      status: 400 | 401 | 403 | 404;
      error: "UNAUTHENTICATED" | "INVALID_PAYLOAD" | "DISALLOWED_KEYS" | "FORBIDDEN" | "NOT_FOUND";
      message: string;
    };

const ALLOWED_REVOKE_KEYS = new Set<string>([
  "householdId",
  "deviceId",
  "reason",
  "revokeAuthTokens",
]);

const MAX_REASON_LENGTH = 160;

/**
 * Validates and sanitizes an untrusted JSON body for `POST /devices/revoke`.
 *
 * @param rawBody Untrusted parsed JSON body.
 * @returns Structured validation result.
 */
export function validateDeviceRevokeRequest(rawBody: unknown): DeviceRevokeValidationResult {
  if (typeof rawBody !== "object" || rawBody === null || Array.isArray(rawBody)) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      message: "Request body must be a JSON object.",
    };
  }

  const record = rawBody as Record<string, unknown>;
  const disallowed = Object.keys(record).filter((k) => !ALLOWED_REVOKE_KEYS.has(k));
  if (disallowed.length > 0) {
    return {
      ok: false,
      code: "DISALLOWED_KEYS",
      message: `Disallowed keys rejected: ${disallowed.sort().join(", ")}`,
    };
  }

  const householdId = record["householdId"];
  const deviceId = record["deviceId"];
  if (!isValidOpaqueId(householdId) || !isValidOpaqueId(deviceId)) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      message: "householdId and deviceId must be valid opaque identifiers.",
    };
  }

  const rawReason = record["reason"];
  let reason: string | undefined;
  if (rawReason !== undefined && rawReason !== null) {
    if (typeof rawReason !== "string") {
      return {
        ok: false,
        code: "INVALID_PAYLOAD",
        message: "reason must be a string when provided.",
      };
    }
    const trimmed = rawReason.trim();
    if (trimmed.length > MAX_REASON_LENGTH) {
      return {
        ok: false,
        code: "INVALID_PAYLOAD",
        message: `reason must be at most ${MAX_REASON_LENGTH} characters.`,
      };
    }
    if (trimmed.length > 0) reason = trimmed;
  }

  const rawRevokeAuth = record["revokeAuthTokens"];
  if (rawRevokeAuth !== undefined && typeof rawRevokeAuth !== "boolean") {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      message: "revokeAuthTokens must be a boolean when provided.",
    };
  }

  return {
    ok: true,
    data: {
      householdId,
      deviceId,
      reason,
      revokeAuthTokens: rawRevokeAuth !== false,
    },
  };
}

/**
 * Executes C22 remote device revocation with strict ownership checks and idempotency.
 *
 * @param deps Store and clock dependencies.
 * @param callerUid Authenticated Firebase UID from verified Bearer ID token.
 * @param rawBody Untrusted JSON payload.
 * @returns Structured HTTP outcome.
 */
export async function revokePairedDeviceCore(
  deps: DeviceRevokeDeps,
  callerUid: string,
  rawBody: unknown,
): Promise<DeviceRevokeOutcome> {
  if (!isValidOpaqueId(callerUid)) {
    return {
      ok: false,
      status: 401,
      error: "UNAUTHENTICATED",
      message: "Authenticated caller UID is required.",
    };
  }

  const validation = validateDeviceRevokeRequest(rawBody);
  if (!validation.ok) {
    return {
      ok: false,
      status: 400,
      error: validation.code,
      message: validation.message,
    };
  }

  const { householdId, deviceId, reason, revokeAuthTokens } = validation.data;
  const ownerAccountId = await deps.store.getHouseholdOwner(householdId);
  if (!ownerAccountId) {
    return {
      ok: false,
      status: 404,
      error: "NOT_FOUND",
      message: "Household or device not found.",
    };
  }

  const device = await deps.store.getPairedDevice(householdId, deviceId);
  if (!device) {
    return {
      ok: false,
      status: 404,
      error: "NOT_FOUND",
      message: "Paired device not found.",
    };
  }

  const isOwner = ownerAccountId === callerUid;
  const isSelfDeviceAccount = device.pairedAccountId === callerUid;
  if (!isOwner && !isSelfDeviceAccount) {
    return {
      ok: false,
      status: 403,
      error: "FORBIDDEN",
      message: "Only the household owner or the paired account may revoke this device.",
    };
  }

  const nowMs = deps.now();
  const { alreadyRevoked } = await deps.store.markDeviceRevoked(
    householdId,
    deviceId,
    callerUid,
    reason ?? null,
    nowMs,
  );

  let grantRevoked = false;
  let refreshTokensRevoked = false;

  // Never revoke the household owner's own grants or active auth tokens on self-unlink.
  const revokingOtherAccount = device.pairedAccountId !== ownerAccountId && device.pairedAccountId !== callerUid;

  if (!alreadyRevoked) {
    if (device.fcmTokenId) {
      try {
        await deps.store.deleteDeviceFcmToken(device.pairedAccountId, device.fcmTokenId);
      } catch (err) {
        const errorClass = err instanceof Error ? err.name : typeof err;
        console.warn(`[C22] Failed to prune revoked device FCM token (${errorClass})`);
      }
    }

    if (revokingOtherAccount) {
      grantRevoked = await deps.store.revokeHouseholdGrantIfActive(
        householdId,
        device.pairedAccountId,
        nowMs,
      );
      if (revokeAuthTokens) {
        try {
          refreshTokensRevoked = await deps.store.revokeUserRefreshTokens(device.pairedAccountId);
        } catch (err) {
          const errorClass = err instanceof Error ? err.name : typeof err;
          console.warn(`[C22] Refresh token revocation skipped (${errorClass})`);
        }
      }
    }

    await deps.store.appendRevocationAudit(
      ownerAccountId,
      callerUid,
      householdId,
      deviceId,
      device.pairedAccountId,
      nowMs,
    );
  }

  return {
    ok: true,
    status: 200,
    householdId,
    deviceId,
    deviceStatus: "REVOKED",
    alreadyRevoked,
    pairedAccountId: device.pairedAccountId,
    grantRevoked,
    refreshTokensRevoked,
    revokedAtEpochMillis: nowMs,
  };
}
