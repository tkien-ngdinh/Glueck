/**
 * Primary zero-Blaze standalone HTTP server for Glueck backend (owned by G4 - Quỳnh, #109).
 *
 * Uses only Node's built-in `http` module + `firebase-admin` (Spark-compatible) so Glueck's
 * backend routes (T02b FCM Push, and upcoming #112 LiveKit / Week 5 Storage & Gemini routes)
 * run for $0 on Render Free Tier or locally without upgrading Firebase to Blaze.
 */

import { createServer, type IncomingMessage, type Server, type ServerResponse } from "http";
import { cert, getApps, initializeApp, type ServiceAccount } from "firebase-admin/app";
import {
  applyCorsHeaders,
  defaultVerifyFirebaseIdToken,
  sendJsonError,
  type AuthenticatedHttpHandler,
  type CorsOptions,
  type HttpLikeResponse,
  type VerifyIdTokenFn,
} from "../shared/httpAuthMiddleware";
import { createCallRoutes, startCallSweeper } from "../g1_rtc/callRoutes";
import { createHelpRoutes, defaultHelpRouteDeps, startHelpEventSweeper } from "../g1_help/helpRoutes";
import {
  handleDispatchPushHttp,
  type DispatchHttpDeps,
} from "./dispatchPushEvent";
import {
  handleRevokeDeviceHttp,
  type DeviceRevokeHttpDeps,
} from "../g4_devices/revokeDevice";
import {
  handlePairDeviceHttp,
  type PairDeviceHttpDeps,
} from "../g4_devices/pairDevice";
import { createStorageRoutes } from "../g4_storage/storageRoutes";
import { createAiRoutes } from "../g5_ai/aiRoutes";
import { createEngagementClosureRoutes } from "./engagementClosureRoute";
import { createChatRoutes } from "../g3_chat/chatRoutes";

export const MAX_BODY_BYTES = 64 * 1024;

export interface StandaloneRouteDefinition {
  method: "GET" | "POST";
  path: string;
  requireAuth: boolean;
  handler: AuthenticatedHttpHandler;
  /** Optional per-route JSON body byte limit (defaults to MAX_BODY_BYTES = 64KB). */
  maxBodyBytes?: number;
}

export interface StandaloneServerOptions {
  /** Optional additional routes sharing the server's CORS, JSON body parser, and auth middleware. */
  extraRoutes?: StandaloneRouteDefinition[];
  /** Optional CORS header overrides. */
  cors?: CorsOptions;
  /** Optional custom ID token verifier (defaults to deps.verifyIdToken or Firebase Admin Auth). */
  verifyIdToken?: VerifyIdTokenFn;
  /** Optional C22 device revocation dependency overrides for unit/emulator testing. */
  deviceRevokeDeps?: DeviceRevokeHttpDeps;
  /** Optional C22 device pairing dependency overrides for unit/emulator testing. */
  pairDeviceDeps?: PairDeviceHttpDeps;
}

/**
 * Initializes the default Firebase Admin app from Render/local environment variables.
 * Supports `FIREBASE_SERVICE_ACCOUNT_JSON` (raw JSON) or `FIREBASE_SERVICE_ACCOUNT_BASE64`,
 * falling back to project-id initialization for Firebase Local Emulator Suite.
 */
export function initAdminFromEnv(): void {
  if (getApps().length > 0) return;

  const rawJson = process.env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();
  const rawBase64 = process.env.FIREBASE_SERVICE_ACCOUNT_BASE64?.trim();

  if (rawJson || rawBase64) {
    try {
      const jsonText = rawJson || Buffer.from(rawBase64!, "base64").toString("utf8");
      const parsed = JSON.parse(jsonText) as ServiceAccount;
      initializeApp({ credential: cert(parsed) });
      return;
    } catch (err) {
      const errorClass = err instanceof Error ? err.name : typeof err;
      throw new Error(`Failed to parse Firebase service account credentials (${errorClass}).`);
    }
  }

  const projectId =
    process.env.GCLOUD_PROJECT ?? process.env.FIREBASE_PROJECT_ID ?? "glueck-app-60a0d";
  initializeApp({ projectId });
}

const BODY_READ_TIMEOUT_MS = 30_000;

function readJsonBody(req: IncomingMessage, maxBytes: number = MAX_BODY_BYTES): Promise<unknown> {
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = [];
    let total = 0;
    let settled = false;

    const timer = setTimeout(() => {
      req.pause();
      fail(new Error("BODY_TIMEOUT"));
    }, BODY_READ_TIMEOUT_MS);

    const fail = (err: Error): void => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      reject(err);
    };

    req.on("data", (chunk: Buffer) => {
      if (settled) return;
      total += chunk.length;
      if (total > maxBytes) {
        chunks.length = 0;
        req.pause();
        fail(new Error("BODY_TOO_LARGE"));
        return;
      }
      chunks.push(chunk);
    });

    req.on("end", () => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      const text = Buffer.concat(chunks).toString("utf8").trim();
      if (!text) {
        resolve({});
        return;
      }
      try {
        resolve(JSON.parse(text));
      } catch {
        reject(new Error("INVALID_JSON"));
      }
    });

    req.on("aborted", () => fail(new Error("BODY_ABORTED")));
    req.on("error", (err) => fail(err));
  });
}

function sendErrorAndClose(
  res: ServerResponse,
  req: IncomingMessage,
  statusCode: number,
  error: string,
  message: string,
): void {
  const payload = JSON.stringify({ ok: false, error, message });
  if (!res.headersSent) {
    res.writeHead(statusCode, {
      "Content-Type": "application/json; charset=utf-8",
      "Content-Length": Buffer.byteLength(payload),
      Connection: "close",
    });
  }
  res.end(payload, () => req.destroy());
}

/**
 * Verifies the Firebase Bearer ID token before consuming any request body bytes.
 * Returns the verified auth context or null after sending a 401 and closing the socket.
 */
async function authenticateBeforeBody(
  req: IncomingMessage,
  res: ServerResponse,
  verifyToken: VerifyIdTokenFn,
): Promise<Awaited<ReturnType<VerifyIdTokenFn>> | null> {
  const rawHeader = req.headers.authorization;
  const headerValue = Array.isArray(rawHeader) ? rawHeader[0] : rawHeader;
  const match = typeof headerValue === "string" ? /^Bearer\s+(\S+)$/i.exec(headerValue.trim()) : null;
  if (!match) {
    sendErrorAndClose(res, req, 401, "UNAUTHENTICATED", "Missing or malformed Authorization Bearer token.");
    return null;
  }
  try {
    const verified = await verifyToken(match[1]);
    if (!verified || !verified.uid) {
      sendErrorAndClose(res, req, 401, "UNAUTHENTICATED", "Invalid Firebase ID token.");
      return null;
    }
    return verified;
  } catch {
    sendErrorAndClose(res, req, 401, "UNAUTHENTICATED", "Invalid or expired Firebase ID token.");
    return null;
  }
}

/**
 * Rejects requests whose declared Content-Length exceeds [maxBytes] before buffering the body.
 */
function rejectIfDeclaredTooLarge(
  req: IncomingMessage,
  res: ServerResponse,
  maxBytes: number,
): boolean {
  const rawLen = req.headers["content-length"];
  const val = Array.isArray(rawLen) ? rawLen[0] : rawLen;
  if (val === undefined) return false;
  const parsed = Number(val);
  if (!Number.isFinite(parsed) || parsed < 0) {
    sendErrorAndClose(res, req, 400, "INVALID_PAYLOAD", "Invalid Content-Length header.");
    return true;
  }
  if (parsed > maxBytes) {
    sendErrorAndClose(res, req, 413, "PAYLOAD_TOO_LARGE", `Request body exceeds ${maxBytes} byte limit.`);
    return true;
  }
  return false;
}

async function readAuthedJsonBody(
  req: IncomingMessage,
  res: ServerResponse,
  verifyToken: VerifyIdTokenFn,
  limit: number,
): Promise<{ auth: Awaited<ReturnType<VerifyIdTokenFn>>; body: unknown } | null> {
  const auth = await authenticateBeforeBody(req, res, verifyToken);
  if (!auth) return null;
  if (rejectIfDeclaredTooLarge(req, res, limit)) return null;
  try {
    const body = await readJsonBody(req, limit);
    return { auth, body };
  } catch (err) {
    if (err instanceof Error && err.message === "BODY_TOO_LARGE") {
      sendErrorAndClose(res, req, 413, "PAYLOAD_TOO_LARGE", `Request body exceeds ${limit} byte limit.`);
      return null;
    }
    if (err instanceof Error && err.message === "BODY_TIMEOUT") {
      sendErrorAndClose(res, req, 408, "REQUEST_TIMEOUT", "Request body read timed out.");
      return null;
    }
    sendErrorAndClose(res, req, 400, "INVALID_PAYLOAD", "Malformed JSON body.");
    return null;
  }
}

function wrapResponse(res: ServerResponse): HttpLikeResponse {
  let statusCode = 200;
  const headers: Record<string, string> = {};

  const adapter: HttpLikeResponse = {
    status(code: number): HttpLikeResponse {
      statusCode = code;
      return adapter;
    },
    setHeader(name: string, value: string): void {
      headers[name] = value;
    },
    json(payload: unknown): void {
      const body = JSON.stringify(payload);
      res.writeHead(statusCode, {
        ...headers,
        "Content-Type": "application/json; charset=utf-8",
        "Content-Length": Buffer.byteLength(body),
      });
      res.end(body);
    },
    end(body?: string): void {
      res.writeHead(statusCode, headers);
      res.end(body);
    },
  };
  return adapter;
}

function resolveTokenVerifier(
  deps?: DispatchHttpDeps,
  options?: StandaloneServerOptions,
): VerifyIdTokenFn {
  if (options?.verifyIdToken) return options.verifyIdToken;
  if (deps?.verifyIdToken) {
    return async (idToken: string) => ({ uid: await deps.verifyIdToken(idToken) });
  }
  return defaultVerifyFirebaseIdToken;
}

/**
 * Creates a configured Node HTTP server exposing `GET /healthz`, `POST /dispatchPushEvent`,
 * and any registered shared routes behind CORS + Firebase Auth Bearer ID token middleware.
 *
 * @param deps Optional T02b push dependency overrides for emulator/unit testing.
 * @param options Optional CORS, auth verifier, and extensible route registrations.
 * @returns Node HTTP [Server] instance (caller calls `.listen(...)`).
 */
export function createStandalonePushServer(
  deps?: DispatchHttpDeps,
  options?: StandaloneServerOptions,
): Server {
  const verifyToken = resolveTokenVerifier(deps, options);
  const extraRoutes = options?.extraRoutes ?? [];

  // Handlers execute directly after authenticateBeforeBody() verifies the Bearer token.

  return createServer(async (req, res) => {
    const wrapped = wrapResponse(res);
    try {
    const urlPath = (req.url ?? "/").split("?")[0];

    if (applyCorsHeaders({ method: req.method, headers: req.headers }, wrapped, options?.cors)) {
      return;
    }

    if (urlPath === "/healthz") {
      if (req.method !== "GET") {
        sendJsonError(wrapped, 405, "METHOD_NOT_ALLOWED", "Only GET is allowed on /healthz.");
        return;
      }
      wrapped.status(200).json({
        ok: true,
        service: "glueck-backend",
        mode: "spark-free-tier",
        routes: ["/healthz", "/dispatchPushEvent", "/devices/pair", "/devices/revoke", ...extraRoutes.map((r) => r.path)],
        timestampUtc: new Date().toISOString(),
      });
      return;
    }

    if (urlPath === "/dispatchPushEvent") {
      if (req.method !== "POST") {
        sendJsonError(wrapped, 405, "METHOD_NOT_ALLOWED", "Only POST is allowed on /dispatchPushEvent.");
        return;
      }
      const parsed = await readAuthedJsonBody(req, res, verifyToken, MAX_BODY_BYTES);
      if (!parsed) return;
      await handleDispatchPushHttp(
        { method: req.method, url: urlPath, headers: req.headers, body: parsed.body, auth: parsed.auth },
        wrapped,
        deps,
      );
      return;
    }

    if (urlPath === "/devices/pair") {
      if (req.method !== "POST") {
        sendJsonError(wrapped, 405, "METHOD_NOT_ALLOWED", "Only POST is allowed on /devices/pair.");
        return;
      }
      const parsed = await readAuthedJsonBody(req, res, verifyToken, MAX_BODY_BYTES);
      if (!parsed) return;
      await handlePairDeviceHttp(
        { method: req.method, url: urlPath, headers: req.headers, body: parsed.body, auth: parsed.auth },
        wrapped,
        options?.pairDeviceDeps,
      );
      return;
    }

    if (urlPath === "/devices/revoke") {
      if (req.method !== "POST") {
        sendJsonError(wrapped, 405, "METHOD_NOT_ALLOWED", "Only POST is allowed on /devices/revoke.");
        return;
      }
      const parsed = await readAuthedJsonBody(req, res, verifyToken, MAX_BODY_BYTES);
      if (!parsed) return;
      await handleRevokeDeviceHttp(
        { method: req.method, url: urlPath, headers: req.headers, body: parsed.body, auth: parsed.auth },
        wrapped,
        options?.deviceRevokeDeps,
      );
      return;
    }

    const matchedExtra = extraRoutes.find((r) => r.path === urlPath);
    if (matchedExtra) {
      if (req.method !== matchedExtra.method) {
        sendJsonError(
          wrapped,
          405,
          "METHOD_NOT_ALLOWED",
          `Only ${matchedExtra.method} is allowed on ${matchedExtra.path}.`,
        );
        return;
      }

      const limit = matchedExtra.maxBodyBytes ?? MAX_BODY_BYTES;
      let authCtx: Awaited<ReturnType<VerifyIdTokenFn>> = { uid: "" };
      let body: unknown = {};

      if (matchedExtra.requireAuth) {
        const verified = await authenticateBeforeBody(req, res, verifyToken);
        if (!verified) return;
        authCtx = verified;
      }

      if (req.method === "POST") {
        if (rejectIfDeclaredTooLarge(req, res, limit)) return;
        try {
          body = await readJsonBody(req, limit);
        } catch (err) {
          if (err instanceof Error && err.message === "BODY_TOO_LARGE") {
            sendErrorAndClose(res, req, 413, "PAYLOAD_TOO_LARGE", `Request body exceeds ${limit} byte limit.`);
            return;
          }
          if (err instanceof Error && err.message === "BODY_TIMEOUT") {
            sendErrorAndClose(res, req, 408, "REQUEST_TIMEOUT", "Request body read timed out.");
            return;
          }
          sendErrorAndClose(res, req, 400, "INVALID_PAYLOAD", "Malformed JSON body.");
          return;
        }
      }

      await matchedExtra.handler(
        { method: req.method, url: urlPath, headers: req.headers, body, auth: authCtx },
        wrapped,
      );
      return;
    }

    sendJsonError(wrapped, 404, "NOT_FOUND", `Route not found: ${urlPath}`);
    } catch (err) {
      // Zero-PHI/PII: log only error class name; never crash the Node process on route errors.
      const errorClass = err instanceof Error ? err.name : typeof err;
      console.error(`[GlueckBackend] Unhandled route error (${errorClass})`);
      if (!res.headersSent) {
        sendJsonError(wrapped, 500, "INTERNAL_ERROR", "Internal server error.");
      } else if (!res.writableEnded) {
        res.end();
      }
    }
  });
}

/**
 * Starts the standalone Glueck HTTP server from environment configuration.
 * Defaults to `0.0.0.0` on Render (`RENDER=true`) and loopback `127.0.0.1` locally on macOS/dev.
 *
 * @returns Listening Node HTTP [Server] instance.
 */
export function startStandalonePushServer(): Server {
  initAdminFromEnv();
  const port = Number(process.env.PORT ?? "8081");
  const defaultHost = process.env.RENDER ? "0.0.0.0" : "127.0.0.1";
  const host = process.env.HOST ?? defaultHost;
  // #112: C11 calls (`/calls/*`) and C18 help requests (`/help/*`) share this server, its CORS and
  // its ID-token middleware.
  const help = defaultHelpRouteDeps();
  const server = createStandalonePushServer(undefined, {
    extraRoutes: [
      ...createCallRoutes(),
      ...createEngagementClosureRoutes(),
      ...createHelpRoutes(help),
      ...createStorageRoutes(),
      ...createAiRoutes(),
      ...createChatRoutes(),
    ],
  });
  const stopCalls = startCallSweeper();
  const stopHelp = startHelpEventSweeper(help);
  server.on("close", () => {
    stopCalls();
    stopHelp();
  });
  server.listen(port, host, () => {
    console.log(`Glueck backend server listening on http://${host}:${port}`);
  });
  return server;
}

if (require.main === module) {
  startStandalonePushServer();
}
