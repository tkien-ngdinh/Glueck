/**
 * Shared HTTP authentication middleware, CORS, and JSON error utilities for Glueck's
 * zero-Blaze standalone backend (Render Free Tier + Firebase Local Emulator).
 *
 * Reusable across G4 (T02b Push), G1 (#112 LiveKit HTTP), and Week 5 Storage/Gemini routes.
 */

import { getAuth } from "firebase-admin/auth";

export interface HttpLikeRequest {
  method?: string;
  url?: string;
  headers: Record<string, string | string[] | undefined>;
  body: unknown;
  /** Populated by [authenticateFirebaseRequest] once Bearer ID token is verified. */
  auth?: VerifiedFirebaseAuth;
}

export interface HttpLikeResponse {
  status(code: number): HttpLikeResponse;
  json(payload: unknown): void;
  setHeader?(name: string, value: string): void;
  end?(body?: string): void;
}

export interface VerifiedFirebaseAuth {
  uid: string;
  email?: string | null;
}

export interface JsonErrorBody {
  ok: false;
  error: string;
  message?: string;
}

export type VerifyIdTokenFn = (idToken: string) => Promise<VerifiedFirebaseAuth>;

export type AuthenticatedHttpHandler = (
  req: HttpLikeRequest & { auth: VerifiedFirebaseAuth },
  res: HttpLikeResponse,
) => Promise<void> | void;

export interface CorsOptions {
  /** Comma-separated origins from env or "*" for mobile/dev clients. */
  allowedOrigins?: string;
  allowedMethods?: string;
  allowedHeaders?: string;
}

const DEFAULT_ALLOWED_METHODS = "GET, POST, OPTIONS";
const DEFAULT_ALLOWED_HEADERS = "Authorization, Content-Type";

/**
 * Extracts a Firebase Auth Bearer ID token from HTTP request headers.
 *
 * @param headers Incoming HTTP headers map.
 * @returns Trimmed Bearer token string, or null if absent/malformed.
 */
export function extractBearerToken(
  headers: Record<string, string | string[] | undefined>,
): string | null {
  const raw = headers["authorization"] ?? headers["Authorization"];
  const header = Array.isArray(raw) ? raw[0] : raw;
  if (!header) return null;
  const match = /^Bearer\s+(\S+)$/i.exec(header.trim());
  return match && match[1].length > 0 ? match[1] : null;
}

/**
 * Default Firebase Admin SDK ID token verifier (Spark-compatible, zero-Blaze).
 *
 * @param idToken Raw Firebase Auth JWT ID token from client.
 * @returns Verified [VerifiedFirebaseAuth] containing UID and optional email.
 */
export async function defaultVerifyFirebaseIdToken(
  idToken: string,
): Promise<VerifiedFirebaseAuth> {
  const decoded = await getAuth().verifyIdToken(idToken);
  return {
    uid: decoded.uid,
    email: decoded.email ?? null,
  };
}

/**
 * Sends a standardized JSON error payload matching Glueck backend contract.
 *
 * @param res Outgoing HTTP response adapter.
 * @param statusCode HTTP status code (4xx/5xx).
 * @param error Machine-readable error code (e.g. UNAUTHENTICATED, FORBIDDEN).
 * @param message Optional safe human-readable explanation (never contains PHI/PII or tokens).
 */
export function sendJsonError(
  res: HttpLikeResponse,
  statusCode: number,
  error: string,
  message?: string,
): void {
  const body: JsonErrorBody = message
    ? { ok: false, error, message }
    : { ok: false, error };
  res.status(statusCode).json(body);
}

/**
 * Resolves the `Access-Control-Allow-Origin` header value from configuration and request origin.
 *
 * @param requestOrigin Incoming `Origin` header value if present.
 * @param allowedOriginsConfig Configured allowed origins (`*` or comma-separated list).
 * @returns Allowed origin value or null when origin is disallowed.
 */
export function resolveCorsOrigin(
  requestOrigin: string | undefined,
  allowedOriginsConfig: string = "*",
): string | null {
  const trimmed = allowedOriginsConfig.trim();
  if (trimmed === "" || trimmed === "*") {
    return "*";
  }
  if (!requestOrigin) return null;
  const allowlist = trimmed
    .split(",")
    .map((item) => item.trim())
    .filter((item) => item.length > 0);
  return allowlist.includes(requestOrigin) ? requestOrigin : null;
}

/**
 * Applies standard CORS headers to an HTTP response and handles `OPTIONS` preflight requests.
 *
 * @param req Incoming HTTP request.
 * @param res Outgoing HTTP response adapter.
 * @param options Optional CORS configuration overrides.
 * @returns True if the request was an `OPTIONS` preflight and has been completely handled.
 */
export function applyCorsHeaders(
  req: Pick<HttpLikeRequest, "method" | "headers">,
  res: HttpLikeResponse,
  options: CorsOptions = {},
): boolean {
  const rawOrigin = req.headers["origin"] ?? req.headers["Origin"];
  const origin = Array.isArray(rawOrigin) ? rawOrigin[0] : rawOrigin;
  const allowedOrigin = resolveCorsOrigin(
    origin,
    options.allowedOrigins ?? process.env.GLUECK_CORS_ORIGINS ?? "*",
  );

  if (res.setHeader) {
    if (allowedOrigin) {
      res.setHeader("Access-Control-Allow-Origin", allowedOrigin);
      if (allowedOrigin !== "*") {
        res.setHeader("Vary", "Origin");
      }
    }
    res.setHeader("Access-Control-Allow-Methods", options.allowedMethods ?? DEFAULT_ALLOWED_METHODS);
    res.setHeader("Access-Control-Allow-Headers", options.allowedHeaders ?? DEFAULT_ALLOWED_HEADERS);
    res.setHeader("Access-Control-Max-Age", "86400");
  }

  if (req.method === "OPTIONS") {
    res.status(204);
    if (res.end) {
      res.end();
    } else {
      res.json({});
    }
    return true;
  }
  return false;
}

/**
 * Authenticates an incoming HTTP request using a Bearer Firebase ID token.
 * Populates `req.auth` on success or writes a `401 UNAUTHENTICATED` JSON error on failure.
 *
 * @param req Incoming HTTP request.
 * @param res Outgoing HTTP response adapter.
 * @param verifyIdToken Token verifier function (defaults to Firebase Admin SDK).
 * @returns Verified [VerifiedFirebaseAuth] on success, or null after writing 401 response.
 */
export async function authenticateFirebaseRequest(
  req: HttpLikeRequest,
  res: HttpLikeResponse,
  verifyIdToken: VerifyIdTokenFn = defaultVerifyFirebaseIdToken,
): Promise<VerifiedFirebaseAuth | null> {
  if (req.auth && req.auth.uid.length > 0) {
    return req.auth;
  }

  const token = extractBearerToken(req.headers);
  if (!token) {
    sendJsonError(res, 401, "UNAUTHENTICATED", "Missing or malformed Authorization Bearer token.");
    return null;
  }

  try {
    const verified = await verifyIdToken(token);
    if (!verified || typeof verified.uid !== "string" || verified.uid.trim().length === 0) {
      sendJsonError(res, 401, "UNAUTHENTICATED", "Invalid Firebase ID token.");
      return null;
    }
    req.auth = verified;
    return verified;
  } catch (err) {
    // Log only error class name (never token, email, or payload).
    const errorClass = err instanceof Error ? err.name : typeof err;
    console.warn(`[AuthMiddleware] Token verification rejected (${errorClass})`);
    sendJsonError(res, 401, "UNAUTHENTICATED", "Invalid or expired Firebase ID token.");
    return null;
  }
}

/**
 * Wraps an HTTP handler with mandatory Firebase Auth Bearer ID token verification.
 * Designed as shared middleware for all protected routes on Glueck's Render backend.
 *
 * @param handler Downstream handler receiving a guaranteed `req.auth`.
 * @param verifyIdToken Optional token verifier override for testing.
 * @returns Protected HTTP handler function.
 */
export function withFirebaseAuth(
  handler: AuthenticatedHttpHandler,
  verifyIdToken: VerifyIdTokenFn = defaultVerifyFirebaseIdToken,
): (req: HttpLikeRequest, res: HttpLikeResponse) => Promise<void> {
  return async (req: HttpLikeRequest, res: HttpLikeResponse): Promise<void> => {
    const verified = await authenticateFirebaseRequest(req, res, verifyIdToken);
    if (!verified) return;
    await handler(req as HttpLikeRequest & { auth: VerifiedFirebaseAuth }, res);
  };
}
