/**
 * C22 Remote Device Revocation HTTP endpoint (`POST /devices/revoke`, owned by G4 - Quỳnh).
 *
 * Shared handler backing both:
 * - Zero-Blaze Render Free Tier standalone Node HTTP server (`standaloneServer.ts`).
 * - Thin Firebase Functions wrapper (`revokeDevice`) for Local Emulator & Cloud parity.
 */

import { onRequest } from "firebase-functions/v2/https";
import {
  authenticateFirebaseRequest,
  defaultVerifyFirebaseIdToken,
  sendJsonError,
  type HttpLikeRequest,
  type HttpLikeResponse,
} from "../shared/httpAuthMiddleware";
import { revokePairedDeviceCore, type DeviceRevokeDeps } from "./deviceRevokeCore";
import { firestoreDeviceRevokeStore } from "./deviceRevokeStore";

export interface DeviceRevokeHttpDeps extends DeviceRevokeDeps {
  /** Verifies a Firebase Auth Bearer ID token and returns the authenticated UID. */
  verifyIdToken: (idToken: string) => Promise<string>;
}

function defaultDeviceRevokeDeps(): DeviceRevokeHttpDeps {
  return {
    store: firestoreDeviceRevokeStore(),
    now: Date.now,
    verifyIdToken: async (idToken: string) => {
      const verified = await defaultVerifyFirebaseIdToken(idToken);
      return verified.uid;
    },
  };
}

/**
 * Framework-agnostic HTTP handler for `POST /devices/revoke`.
 *
 * @param req Incoming HTTP request (may already hold `req.auth` from `withFirebaseAuth`).
 * @param res Outgoing HTTP response adapter.
 * @param deps Optional dependency overrides for unit and emulator testing.
 */
export async function handleRevokeDeviceHttp(
  req: HttpLikeRequest,
  res: HttpLikeResponse,
  deps: DeviceRevokeHttpDeps = defaultDeviceRevokeDeps(),
): Promise<void> {
  if (req.method !== "POST") {
    sendJsonError(res, 405, "METHOD_NOT_ALLOWED", "Only POST is allowed on /devices/revoke.");
    return;
  }

  const verified = await authenticateFirebaseRequest(req, res, async (token) => ({
    uid: await deps.verifyIdToken(token),
  }));
  if (!verified) return;

  try {
    const outcome = await revokePairedDeviceCore(deps, verified.uid, req.body);
    if (!outcome.ok) {
      sendJsonError(res, outcome.status, outcome.error, outcome.message);
      return;
    }

    res.status(200).json({
      ok: true,
      householdId: outcome.householdId,
      deviceId: outcome.deviceId,
      status: outcome.deviceStatus,
      alreadyRevoked: outcome.alreadyRevoked,
      pairedAccountId: outcome.pairedAccountId,
      grantRevoked: outcome.grantRevoked,
      refreshTokensRevoked: outcome.refreshTokensRevoked,
      revokedAtEpochMillis: outcome.revokedAtEpochMillis,
    });
  } catch (err) {
    const errorClass = err instanceof Error ? err.name : typeof err;
    console.error(`[C22] Unexpected device revoke handler error (${errorClass})`);
    sendJsonError(res, 500, "INTERNAL_ERROR", "Internal device revocation error.");
  }
}

/**
 * Thin HTTP Cloud Function wrapper (region asia-southeast1) delegating to [handleRevokeDeviceHttp].
 */
export const revokeDevice = onRequest(
  { region: "asia-southeast1" },
  async (req, res) => {
    await handleRevokeDeviceHttp(req, res);
  },
);
