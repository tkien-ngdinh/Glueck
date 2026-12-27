import { getApps, initializeApp } from "firebase-admin/app";
import { onRequest } from "firebase-functions/v2/https";

// The Admin SDK needs its default app before any handler touches Firestore.
if (getApps().length === 0) initializeApp();

/**
 * Health-check endpoint cho Firebase Emulator & CI smoke test.
 * Các module G1 (LiveKit token), G4 (T02b Push Router), G5 (AI Gateway) sẽ export từ src/.
 */
export const healthz = onRequest({ region: "asia-southeast1" }, (_req, res) => {
  res.status(200).json({
    ok: true,
    service: "glueck-functions",
    timestampUtc: new Date().toISOString(),
  });
});

// C11 calls (G1, #82). Callable names are the public API the app uses.
export {
  createCallFn as createCall,
  acceptCallFn as acceptCall,
  endCallFn as endCall,
  reportCallMediaFn as reportCallMedia,
  getCallTokenFn as getCallToken,
  onCallPolicyChangedFn as onCallPolicyChanged,
  sweepRingingCallsFn as sweepRingingCalls,
} from "./g1_rtc/calls";

// T02b FCM Push Event Router (G4, #81).
export { dispatchPushEvent } from "./g4_push/dispatchPushEvent";

// C22 Remote Device Revocation (G4, #114).
export { revokeDevice } from "./g4_devices/revokeDevice";
export { pairDevice } from "./g4_devices/pairDevice";
