import { onRequest } from "firebase-functions/v2/https";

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
