import { createHmac } from "crypto";

export interface LiveKitConfig {
  url: string;
  apiKey: string;
  apiSecret: string;
}

export function readLiveKitConfig(env: NodeJS.ProcessEnv = process.env): LiveKitConfig | null {
  const { LIVEKIT_URL: url, LIVEKIT_API_KEY: apiKey, LIVEKIT_API_SECRET: apiSecret } = env;
  return url && apiKey && apiSecret ? { url, apiKey, apiSecret } : null;
}

const b64 = (v: object) => Buffer.from(JSON.stringify(v)).toString("base64url");

/** Short-lived server token for `DeleteRoom`, which LiveKit allows with `roomCreate` (not `roomAdmin`). */
function adminToken(cfg: LiveKitConfig, nowSeconds: number): string {
  const head = b64({ alg: "HS256", typ: "JWT" });
  const body = b64({ iss: cfg.apiKey, nbf: nowSeconds - 10, exp: nowSeconds + 60, video: { roomCreate: true } });
  const sig = createHmac("sha256", cfg.apiSecret).update(`${head}.${body}`).digest("base64url");
  return `${head}.${body}.${sig}`;
}

/**
 * Closes the room, which disconnects both participants. C11 requires this on revocation: closing
 * the UI is not enough. Best effort; the token TTL (10 minutes) is the backstop and the call can
 * no longer get a fresh token once it is ENDED.
 */
export async function closeRoom(
  cfg: LiveKitConfig,
  room: string,
  fetchImpl: typeof fetch = fetch,
): Promise<boolean> {
  const base = cfg.url.replace(/^wss:/, "https:").replace(/^ws:/, "http:").replace(/\/$/, "");
  try {
    const res = await fetchImpl(`${base}/twirp/livekit.RoomService/DeleteRoom`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${adminToken(cfg, Math.floor(Date.now() / 1000))}`,
      },
      body: JSON.stringify({ room }),
    });
    return res.ok || res.status === 404;
  } catch {
    return false;
  }
}
