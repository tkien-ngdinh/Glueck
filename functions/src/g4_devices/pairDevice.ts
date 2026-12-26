/**
 * C22 Device Pairing HTTP endpoint (`POST /devices/pair`, owned by G4 - Quỳnh, #114).
 *
 * Allows a brand-new account (0 grants) to pair by short manual code (`GLK-PAIR-XXXX`) or
 * full QR payload without listing `device_pair_tokens` from the client. Atomically consumes
 * the single-use token, registers `households/{householdId}/devices/{deviceId}`, and grants
 * `HOUSEHOLD / SHARED_ASSETS (READ, WRITE)` tied to `pairedDeviceId`.
 */

import { randomUUID } from "crypto";
import { FieldValue, Timestamp, getFirestore } from "firebase-admin/firestore";
import { onRequest } from "firebase-functions/v2/https";
import { isValidOpaqueId } from "../g4_push/pushCore";
import {
  authenticateFirebaseRequest,
  defaultVerifyFirebaseIdToken,
  sendJsonError,
  type HttpLikeRequest,
  type HttpLikeResponse,
} from "../shared/httpAuthMiddleware";

export interface PairDeviceRequest {
  householdId: string;
  tokenId?: string;
  pairCode: string;
  deviceName: string;
  pairedDisplayName: string;
}

export interface PairDeviceResult {
  deviceId: string;
  householdId: string;
  ownerAccountId: string;
  deviceName: string;
  pairedAccountId: string;
  pairedDisplayName: string;
  pairTokenId: string;
  status: "ACTIVE";
  grantGranted: boolean;
}

export type PairDeviceOutcome =
  | { ok: true; status: 200; device: PairDeviceResult }
  | { ok: false; status: 400 | 401 | 403 | 404 | 409 | 410 | 429; error: string; message: string };

export interface PairDeviceStore {
  /** Executes atomic token lookup, consumption, device registration, and SHARED_ASSETS grant. */
  pairByTokenOrCode(
    callerUid: string,
    req: PairDeviceRequest,
    nowMs: number,
  ): Promise<PairDeviceOutcome>;
}

/** Sliding-window brute-force limiter protecting 4-character manual pairing codes. */
export interface PairAttemptLimiter {
  checkAllowed(callerUid: string, householdId: string, nowMs: number): boolean;
  recordFailure(callerUid: string, householdId: string, nowMs: number): void;
  recordSuccess(callerUid: string, householdId: string): void;
}

export interface PairDeviceHttpDeps {
  store: PairDeviceStore;
  now: () => number;
  verifyIdToken: (idToken: string) => Promise<string>;
  rateLimiter?: PairAttemptLimiter;
}

const DEFAULT_PAIR_WINDOW_MS = 15 * 60 * 1000;
const DEFAULT_MAX_FAILS_PER_CALLER = 5;
const DEFAULT_MAX_FAILS_PER_HOUSEHOLD = 15;

/**
 * Creates an in-memory sliding-window rate limiter for `POST /devices/pair`.
 *
 * @param maxPerCaller Max failed attempts per (callerUid, householdId) in window.
 * @param maxPerHousehold Max failed attempts across all callers for a household in window.
 * @param windowMs Sliding window duration in milliseconds.
 */
export function createPairAttemptLimiter(
  maxPerCaller = DEFAULT_MAX_FAILS_PER_CALLER,
  maxPerHousehold = DEFAULT_MAX_FAILS_PER_HOUSEHOLD,
  windowMs = DEFAULT_PAIR_WINDOW_MS,
): PairAttemptLimiter {
  const callerBuckets = new Map<string, number[]>();
  const householdBuckets = new Map<string, number[]>();

  const prune = (map: Map<string, number[]>, key: string, nowMs: number): number[] => {
    const cutoff = nowMs - windowMs;
    const kept = (map.get(key) ?? []).filter((ts) => ts > cutoff);
    if (kept.length === 0) map.delete(key);
    else map.set(key, kept);
    return kept;
  };

  return {
    checkAllowed(callerUid: string, householdId: string, nowMs: number): boolean {
      const callerKey = `${callerUid}::${householdId}`;
      const callerHits = prune(callerBuckets, callerKey, nowMs);
      const hhHits = prune(householdBuckets, householdId, nowMs);
      return callerHits.length < maxPerCaller && hhHits.length < maxPerHousehold;
    },
    recordFailure(callerUid: string, householdId: string, nowMs: number): void {
      const callerKey = `${callerUid}::${householdId}`;
      const callerHits = prune(callerBuckets, callerKey, nowMs);
      callerHits.push(nowMs);
      callerBuckets.set(callerKey, callerHits);
      const hhHits = prune(householdBuckets, householdId, nowMs);
      hhHits.push(nowMs);
      householdBuckets.set(householdId, hhHits);
    },
    recordSuccess(callerUid: string, householdId: string): void {
      callerBuckets.delete(`${callerUid}::${householdId}`);
    },
  };
}

const defaultPairAttemptLimiter = createPairAttemptLimiter();

const ALLOWED_PAIR_KEYS = new Set<string>([
  "householdId",
  "tokenId",
  "pairCode",
  "deviceName",
  "pairedDisplayName",
]);

/**
 * Validates and sanitizes an untrusted JSON payload for `POST /devices/pair`.
 *
 * @param rawBody Untrusted parsed JSON body.
 * @returns Validated [PairDeviceRequest] or structured error.
 */
export function validatePairDeviceRequest(
  rawBody: unknown,
): { ok: true; data: PairDeviceRequest } | { ok: false; code: string; message: string } {
  if (typeof rawBody !== "object" || rawBody === null || Array.isArray(rawBody)) {
    return { ok: false, code: "INVALID_PAYLOAD", message: "Request body must be a JSON object." };
  }
  const record = rawBody as Record<string, unknown>;
  const disallowed = Object.keys(record).filter((k) => !ALLOWED_PAIR_KEYS.has(k));
  if (disallowed.length > 0) {
    return { ok: false, code: "DISALLOWED_KEYS", message: `Disallowed keys rejected: ${disallowed.sort().join(", ")}` };
  }

  const householdId = record["householdId"];
  const tokenId = record["tokenId"];
  const pairCode = record["pairCode"];
  const deviceName = record["deviceName"];
  const pairedDisplayName = record["pairedDisplayName"];

  if (!isValidOpaqueId(householdId)) {
    return { ok: false, code: "INVALID_PAYLOAD", message: "householdId must be a valid opaque ID." };
  }
  if (tokenId !== undefined && tokenId !== null && !isValidOpaqueId(tokenId)) {
    return { ok: false, code: "INVALID_PAYLOAD", message: "tokenId must be a valid opaque ID." };
  }
  if (typeof pairCode !== "string" || pairCode.trim().length < 6 || pairCode.trim().length > 64) {
    return { ok: false, code: "INVALID_PAYLOAD", message: "pairCode must be 6..64 characters." };
  }
  if (typeof deviceName !== "string" || deviceName.trim().length === 0 || deviceName.trim().length > 80) {
    return { ok: false, code: "INVALID_PAYLOAD", message: "deviceName must be 1..80 characters." };
  }
  if (typeof pairedDisplayName !== "string" || pairedDisplayName.trim().length === 0 || pairedDisplayName.trim().length > 80) {
    return { ok: false, code: "INVALID_PAYLOAD", message: "pairedDisplayName must be 1..80 characters." };
  }

  return {
    ok: true,
    data: {
      householdId,
      tokenId: typeof tokenId === "string" ? tokenId : undefined,
      pairCode: pairCode.trim().toUpperCase(),
      deviceName: deviceName.trim(),
      pairedDisplayName: pairedDisplayName.trim(),
    },
  };
}

/**
 * Production/Emulator Firestore Admin implementation of [PairDeviceStore].
 *
 * @returns Configured [PairDeviceStore].
 */
export function firestorePairDeviceStore(): PairDeviceStore {
  const db = getFirestore();

  return {
    async pairByTokenOrCode(callerUid, req, nowMs): Promise<PairDeviceOutcome> {
      const hhRef = db.collection("households").doc(req.householdId);
      const tokensCol = hhRef.collection("device_pair_tokens");

      let resolvedTokenId = req.tokenId;
      if (!resolvedTokenId) {
        const querySnap = await tokensCol
          .where("pairCode", "==", req.pairCode)
          .where("status", "==", "ACTIVE")
          .limit(1)
          .get();
        if (querySnap.empty) {
          return { ok: false, status: 404, error: "NOT_FOUND", message: "Pairing code not found or already used." };
        }
        resolvedTokenId = querySnap.docs[0].id;
      }

      const tokenRef = tokensCol.doc(resolvedTokenId);
      const deviceId = `dev-${randomUUID()}`;
      const deviceRef = hhRef.collection("devices").doc(deviceId);
      const grantRef = db.collection("profile_grants").doc(`HOUSEHOLD__${req.householdId}__${callerUid}`);

      return db.runTransaction(async (tx) => {
        const [hhSnap, tokSnap, grantSnap] = await Promise.all([
          tx.get(hhRef),
          tx.get(tokenRef),
          tx.get(grantRef),
        ]);

        if (!hhSnap.exists) {
          return { ok: false, status: 404, error: "NOT_FOUND", message: "Household not found." };
        }
        const ownerAccountId = typeof hhSnap.get("ownerAccountId") === "string" ? (hhSnap.get("ownerAccountId") as string) : "";
        if (!ownerAccountId) {
          return { ok: false, status: 404, error: "NOT_FOUND", message: "Household owner missing." };
        }
        if (!tokSnap.exists) {
          return { ok: false, status: 404, error: "NOT_FOUND", message: "Pairing token not found." };
        }
        const tokData = tokSnap.data() ?? {};
        if (tokData.status !== "ACTIVE") {
          return { ok: false, status: 409, error: "CONFLICT", message: "Pairing token already used or revoked." };
        }
        const storedCode = typeof tokData.pairCode === "string" ? tokData.pairCode.trim().toUpperCase() : "";
        if (storedCode !== req.pairCode) {
          return { ok: false, status: 403, error: "FORBIDDEN", message: "Pairing verification code mismatch." };
        }
        const expiresAt = tokData.expiresAt instanceof Timestamp ? tokData.expiresAt.toMillis() : 0;
        if (nowMs >= expiresAt) {
          return { ok: false, status: 410, error: "EXPIRED", message: "Pairing token has expired." };
        }

        tx.update(tokenRef, {
          status: "USED",
          consumedByAccountId: callerUid,
          consumedDeviceId: deviceId,
          updatedAt: FieldValue.serverTimestamp(),
        });

        tx.set(deviceRef, {
          deviceId,
          householdId: req.householdId,
          ownerAccountId,
          deviceName: req.deviceName,
          platform: "android",
          pairedAccountId: callerUid,
          pairedDisplayName: req.pairedDisplayName,
          pairTokenId: resolvedTokenId,
          status: "ACTIVE",
          pairedAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
          revokedAt: null,
          revokedByAccountId: null,
        });

        let grantGranted = false;
        if (callerUid !== ownerAccountId) {
          const prevRev = grantSnap.exists && typeof grantSnap.get("revision") === "number"
            ? (grantSnap.get("revision") as number)
            : 0;
          const prevData = grantSnap.exists ? (grantSnap.data() ?? {}) : {};
          const prevExpiresAt = prevData.expiresAt instanceof Timestamp ? prevData.expiresAt : null;
          const isExistingActive =
            grantSnap.exists &&
            prevData.status === "ACTIVE" &&
            (prevExpiresAt === null || prevExpiresAt.toMillis() > nowMs);

          const existingScopes: Record<string, string[]> =
            isExistingActive && typeof prevData.scopes === "object" && prevData.scopes !== null
              ? { ...(prevData.scopes as Record<string, string[]>) }
              : {};
          const priorSharedActions: string[] = isExistingActive
            ? Array.isArray(prevData.pairedPreviousSharedAssetsActions)
              ? [...(prevData.pairedPreviousSharedAssetsActions as string[])]
              : Array.isArray(existingScopes["SHARED_ASSETS"])
                ? [...existingScopes["SHARED_ASSETS"]]
                : []
            : [];

          existingScopes["SHARED_ASSETS"] = ["READ", "WRITE"];

          const nextGrant: Record<string, unknown> = {
            targetType: "HOUSEHOLD",
            profileId: req.householdId,
            ownerAccountId,
            granteeAccountId: callerUid,
            role: isExistingActive && typeof prevData.role === "string" ? prevData.role : "EXTERNAL_HELPER",
            status: "ACTIVE",
            pairedDeviceId: deviceId,
            pairedPreviousSharedAssetsActions: priorSharedActions,
            effectiveFrom:
              isExistingActive && prevData.effectiveFrom instanceof Timestamp
                ? prevData.effectiveFrom
                : Timestamp.fromMillis(nowMs),
            expiresAt: isExistingActive ? prevExpiresAt : null,
            scopes: existingScopes,
            revision: prevRev + 1,
            updatedAt: FieldValue.serverTimestamp(),
          };
          if (isExistingActive && typeof prevData.purpose === "string") {
            nextGrant.purpose = prevData.purpose;
          }
          if (isExistingActive && typeof prevData.engagementId === "string") {
            nextGrant.engagementId = prevData.engagementId;
          }

          tx.set(grantRef, nextGrant);
          grantGranted = true;
        }

        return {
          ok: true,
          status: 200,
          device: {
            deviceId,
            householdId: req.householdId,
            ownerAccountId,
            deviceName: req.deviceName,
            pairedAccountId: callerUid,
            pairedDisplayName: req.pairedDisplayName,
            pairTokenId: resolvedTokenId!,
            status: "ACTIVE",
            grantGranted,
          },
        };
      });
    },
  };
}

function defaultPairDeviceDeps(): PairDeviceHttpDeps {
  return {
    store: firestorePairDeviceStore(),
    now: Date.now,
    verifyIdToken: async (idToken) => (await defaultVerifyFirebaseIdToken(idToken)).uid,
    rateLimiter: defaultPairAttemptLimiter,
  };
}

/**
 * Framework-agnostic HTTP handler for `POST /devices/pair`.
 *
 * @param req Incoming HTTP request with parsed JSON body.
 * @param res Outgoing HTTP response adapter.
 * @param deps Optional dependency overrides for unit and emulator testing.
 */
export async function handlePairDeviceHttp(
  req: HttpLikeRequest,
  res: HttpLikeResponse,
  deps: PairDeviceHttpDeps = defaultPairDeviceDeps(),
): Promise<void> {
  if (req.method !== "POST") {
    sendJsonError(res, 405, "METHOD_NOT_ALLOWED", "Only POST is allowed on /devices/pair.");
    return;
  }

  const verified = await authenticateFirebaseRequest(req, res, async (token) => ({
    uid: await deps.verifyIdToken(token),
  }));
  if (!verified) return;

  const validation = validatePairDeviceRequest(req.body);
  if (!validation.ok) {
    sendJsonError(res, 400, validation.code, validation.message);
    return;
  }

  const nowMs = deps.now();
  const limiter = deps.rateLimiter ?? defaultPairAttemptLimiter;
  if (!limiter.checkAllowed(verified.uid, validation.data.householdId, nowMs)) {
    sendJsonError(
      res,
      429,
      "RATE_LIMITED",
      "Too many failed pairing attempts. Please wait before trying again.",
    );
    return;
  }

  try {
    const outcome = await deps.store.pairByTokenOrCode(verified.uid, validation.data, nowMs);
    if (!outcome.ok) {
      limiter.recordFailure(verified.uid, validation.data.householdId, nowMs);
      sendJsonError(res, outcome.status, outcome.error, outcome.message);
      return;
    }
    limiter.recordSuccess(verified.uid, validation.data.householdId);
    res.status(200).json({ ok: true, ...outcome.device });
  } catch (err) {
    const errorClass = err instanceof Error ? err.name : typeof err;
    console.error(`[C22] Unexpected device pair handler error (${errorClass})`);
    sendJsonError(res, 500, "INTERNAL_ERROR", "Internal device pairing error.");
  }
}

export const pairDevice = onRequest({ region: "asia-southeast1" }, async (req, res) => {
  await handlePairDeviceHttp(req, res);
});
