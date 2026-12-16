import { createHmac } from "crypto";

/**
 * C11 spike: LiveKit access token (HS256 JWT) for one participant in one room.
 *
 * Deliberately not exported from index.ts: it checks neither authentication nor C02.
 * The production token function belongs to #55.
 */
export interface LiveKitTokenOptions {
  apiKey: string;
  apiSecret: string;
  /** Account ID of the participant. */
  identity: string;
  /** Opaque room ID; must not contain health information. */
  room: string;
  /** False limits publishing to the microphone. */
  video: boolean;
  ttlSeconds?: number;
  nowSeconds?: number;
}

const DEFAULT_TTL_SECONDS = 10 * 60;

const encode = (value: object): string => Buffer.from(JSON.stringify(value)).toString("base64url");

export function createLiveKitToken(options: LiveKitTokenOptions): string {
  const { apiKey, apiSecret, identity, room, video } = options;
  if (!apiKey || !apiSecret || !identity || !room) {
    throw new Error("apiKey, apiSecret, identity and room are required");
  }
  const now = options.nowSeconds ?? Math.floor(Date.now() / 1000);
  const header = encode({ alg: "HS256", typ: "JWT" });
  const payload = encode({
    iss: apiKey,
    sub: identity,
    nbf: now - 10, // tolerate a LiveKit clock slightly behind ours
    exp: now + (options.ttlSeconds ?? DEFAULT_TTL_SECONDS),
    video: {
      roomJoin: true,
      room,
      canSubscribe: true,
      canPublish: true,
      canPublishData: false,
      canPublishSources: video ? ["microphone", "camera"] : ["microphone"],
    },
  });
  const signature = createHmac("sha256", apiSecret).update(`${header}.${payload}`).digest("base64url");
  return `${header}.${payload}.${signature}`;
}
