/**
 * T02b FCM Push Event HTTP endpoint (owned by G4 - Quỳnh).
 *
 * Shared framework-agnostic handler backing:
 * - Primary zero-Blaze deployment: Render Free Tier standalone Node HTTP server (`standaloneServer.ts`).
 * - Thin Firebase Functions wrapper (`dispatchPushEvent`) for Local Emulator & Cloud parity.
 */

import { onRequest } from "firebase-functions/v2/https";
import {
  authenticateFirebaseRequest,
  defaultVerifyFirebaseIdToken,
  sendJsonError,
  type HttpLikeRequest,
  type HttpLikeResponse,
} from "../shared/httpAuthMiddleware";
import {
  dispatchPushEventCore,
  InMemorySlidingWindowRateLimiter,
  type PushDispatchDeps,
} from "./pushCore";
import { firestorePushStore, selectRuntimePushTransport } from "./pushStore";

export {
  validateAndBuildPushPayload,
  dispatchPushEventCore,
  toFcmStringMap,
  isValidOpaqueId,
  inboxDocumentId,
  InMemorySlidingWindowRateLimiter,
  type PushEventType,
  type PushGenericTitleKey,
  type SanitizedFcmDataPayload,
  type PushValidationResult,
  type DispatchPushOutcome,
  type PushStore,
  type PushTransport,
  type PushRateLimiter,
  type PushDispatchDeps,
  type PushInboxClaimResult,
} from "./pushCore";

export type { HttpLikeRequest, HttpLikeResponse } from "../shared/httpAuthMiddleware";

export interface DispatchHttpDeps extends PushDispatchDeps {
  /** Verifies a Firebase Auth Bearer ID token and returns the authenticated UID. */
  verifyIdToken: (idToken: string) => Promise<string>;
}

const DEFAULT_RATE_LIMITER = new InMemorySlidingWindowRateLimiter(30, 60_000);

function defaultHttpDeps(): DispatchHttpDeps {
  return {
    store: firestorePushStore(),
    transport: selectRuntimePushTransport(),
    now: Date.now,
    rateLimiter: DEFAULT_RATE_LIMITER,
    verifyIdToken: async (idToken: string) => {
      const verified = await defaultVerifyFirebaseIdToken(idToken);
      return verified.uid;
    },
  };
}

/**
 * Framework-agnostic HTTP handler shared between standalone Render server and Firebase Functions.
 * Reuses shared [authenticateFirebaseRequest] middleware to verify Bearer Firebase ID tokens.
 *
 * @param req Incoming HTTP request with parsed JSON body (may carry pre-verified `req.auth`).
 * @param res Outgoing HTTP response writer.
 * @param deps Optional dependency overrides for unit and emulator testing.
 */
export async function handleDispatchPushHttp(
  req: HttpLikeRequest,
  res: HttpLikeResponse,
  deps: DispatchHttpDeps = defaultHttpDeps(),
): Promise<void> {
  if (req.method !== "POST") {
    sendJsonError(res, 405, "METHOD_NOT_ALLOWED", "Only POST is allowed on /dispatchPushEvent.");
    return;
  }

  const verified = await authenticateFirebaseRequest(req, res, async (token) => ({
    uid: await deps.verifyIdToken(token),
  }));
  if (!verified) return;

  try {
    const outcome = await dispatchPushEventCore(deps, verified.uid, req.body);
    if (!outcome.ok) {
      sendJsonError(res, outcome.status, outcome.error, outcome.message);
      return;
    }

    res.status(200).json({
      ok: true,
      eventId: outcome.eventId,
      eventType: outcome.eventType,
      deliveredAccountIds: outcome.deliveredAccountIds,
      deduplicatedCount: outcome.deduplicatedCount,
      failedDeliveryCount: outcome.failedDeliveryCount,
      deniedCount: outcome.deniedCount,
      deniedAccountIds: outcome.deniedAccountIds,
      recipientCount: outcome.deliveredAccountIds.length,
      fcmSentCount: outcome.fcmSentCount,
      fcmFailedCount: outcome.fcmFailedCount,
      prunedTokenCount: outcome.prunedTokenCount,
      fcmDataPayload: outcome.fcmDataPayload,
    });
  } catch (err) {
    const errorClass = err instanceof Error ? err.name : typeof err;
    console.error(`[T02b] Unexpected dispatch handler error (${errorClass})`);
    sendJsonError(res, 500, "INTERNAL_ERROR", "Internal push dispatch error.");
  }
}

/**
 * Thin HTTP Cloud Function wrapper (region asia-southeast1) delegating to [handleDispatchPushHttp].
 */
export const dispatchPushEvent = onRequest(
  { region: "asia-southeast1" },
  async (req, res) => {
    await handleDispatchPushHttp(req, res);
  },
);
