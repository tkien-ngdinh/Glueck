/**
 * T02b FCM Push Event HTTP endpoint (owned by G4 - Quỳnh).
 *
 * Verifies the caller's Firebase Auth ID token, runs strict Zero-PHI/PII payload
 * sanitization and server-side C02 permission filtering via [dispatchPushEventCore],
 * and delivers data-only FCM multicast messages + sanitized push_inbox receipts.
 *
 * Shared by both Firebase Functions (Local Emulator / Cloud Functions) and the
 * zero-Blaze standalone HTTP server ([standaloneServer.ts]) for Render Free Tier.
 */

import { getAuth } from "firebase-admin/auth";
import { onRequest } from "firebase-functions/v2/https";
import {
  dispatchPushEventCore,
  type PushDispatchDeps,
} from "./pushCore";
import { firestorePushStore, selectRuntimePushTransport } from "./pushStore";

export {
  validateAndBuildPushPayload,
  dispatchPushEventCore,
  toFcmStringMap,
  isValidOpaqueId,
  type PushEventType,
  type PushGenericTitleKey,
  type SanitizedFcmDataPayload,
  type PushValidationResult,
  type DispatchPushOutcome,
  type PushStore,
  type PushTransport,
  type PushDispatchDeps,
} from "./pushCore";

export interface HttpLikeRequest {
  method?: string;
  headers: Record<string, string | string[] | undefined>;
  body: unknown;
}

export interface HttpLikeResponse {
  status(code: number): HttpLikeResponse;
  json(payload: unknown): void;
}

export interface DispatchHttpDeps extends PushDispatchDeps {
  /** Verifies a Firebase Auth Bearer ID token and returns the authenticated UID. */
  verifyIdToken: (idToken: string) => Promise<string>;
}

function extractBearerToken(headers: Record<string, string | string[] | undefined>): string | null {
  const raw = headers["authorization"] ?? headers["Authorization"];
  const header = Array.isArray(raw) ? raw[0] : raw;
  if (!header || !header.startsWith("Bearer ")) return null;
  const token = header.slice("Bearer ".length).trim();
  return token.length > 0 ? token : null;
}

function defaultHttpDeps(): DispatchHttpDeps {
  return {
    store: firestorePushStore(),
    transport: selectRuntimePushTransport(),
    now: Date.now,
    verifyIdToken: async (idToken: string) => {
      const decoded = await getAuth().verifyIdToken(idToken);
      return decoded.uid;
    },
  };
}

/**
 * Framework-agnostic HTTP handler shared between Firebase Functions and standalone Node server.
 *
 * @param req Incoming HTTP request with parsed JSON body.
 * @param res Outgoing HTTP response writer.
 * @param deps Optional dependency overrides for unit and emulator testing.
 */
export async function handleDispatchPushHttp(
  req: HttpLikeRequest,
  res: HttpLikeResponse,
  deps: DispatchHttpDeps = defaultHttpDeps(),
): Promise<void> {
  if (req.method !== "POST") {
    res.status(405).json({ ok: false, error: "METHOD_NOT_ALLOWED" });
    return;
  }

  const bearerToken = extractBearerToken(req.headers);
  if (!bearerToken) {
    res.status(401).json({ ok: false, error: "UNAUTHENTICATED" });
    return;
  }

  let callerUid: string;
  try {
    callerUid = await deps.verifyIdToken(bearerToken);
  } catch {
    res.status(401).json({ ok: false, error: "UNAUTHENTICATED" });
    return;
  }

  try {
    const outcome = await dispatchPushEventCore(deps, callerUid, req.body);
    if (!outcome.ok) {
      res.status(outcome.status).json({
        ok: false,
        error: outcome.error,
        message: outcome.message,
      });
      return;
    }

    res.status(200).json({
      ok: true,
      eventId: outcome.eventId,
      eventType: outcome.eventType,
      deliveredAccountIds: outcome.deliveredAccountIds,
      deniedAccountIds: outcome.deniedAccountIds,
      recipientCount: outcome.deliveredAccountIds.length,
      fcmSentCount: outcome.fcmSentCount,
      fcmFailedCount: outcome.fcmFailedCount,
      prunedTokenCount: outcome.prunedTokenCount,
      fcmDataPayload: outcome.fcmDataPayload,
    });
  } catch {
    // Never echo internal error messages or stack traces to prevent leaking private IDs.
    res.status(500).json({ ok: false, error: "INTERNAL_ERROR" });
  }
}

/**
 * HTTP Cloud Function (region asia-southeast1) for dispatching sanitized T02b push events.
 */
export const dispatchPushEvent = onRequest(
  { region: "asia-southeast1" },
  async (req, res) => {
    await handleDispatchPushHttp(req, res);
  },
);
