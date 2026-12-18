/**
 * Primary zero-Blaze standalone HTTP server for T02b FCM Push Dispatcher (owned by G4 - Quỳnh).
 *
 * Uses only Node's built-in `http` module + `firebase-admin` (Spark-compatible) so the
 * push dispatcher can be hosted for $0 on Render Free Tier or run locally without upgrading
 * Firebase to the Blaze plan or linking a payment card.
 */

import { createServer, type IncomingMessage, type Server, type ServerResponse } from "http";
import { cert, getApps, initializeApp, type ServiceAccount } from "firebase-admin/app";
import {
  handleDispatchPushHttp,
  type DispatchHttpDeps,
  type HttpLikeResponse,
} from "./dispatchPushEvent";

export const MAX_BODY_BYTES = 64 * 1024;

function initAdminFromEnv(): void {
  if (getApps().length > 0) return;
  const rawJson = process.env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();
  if (rawJson) {
    const parsed = JSON.parse(rawJson) as ServiceAccount;
    initializeApp({ credential: cert(parsed) });
    return;
  }
  const projectId = process.env.GCLOUD_PROJECT ?? process.env.FIREBASE_PROJECT_ID ?? "glueck-app-60a0d";
  initializeApp({ projectId });
}

function readJsonBody(req: IncomingMessage): Promise<unknown> {
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = [];
    let total = 0;
    let settled = false;

    const fail = (err: Error): void => {
      if (settled) return;
      settled = true;
      reject(err);
    };

    req.on("data", (chunk: Buffer) => {
      if (settled) return;
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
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

    req.on("error", (err) => fail(err));
  });
}

function wrapResponse(res: ServerResponse): HttpLikeResponse {
  let statusCode = 200;
  const adapter: HttpLikeResponse = {
    status(code: number): HttpLikeResponse {
      statusCode = code;
      return adapter;
    },
    json(payload: unknown): void {
      const body = JSON.stringify(payload);
      res.writeHead(statusCode, {
        "Content-Type": "application/json; charset=utf-8",
        "Content-Length": Buffer.byteLength(body),
      });
      res.end(body);
    },
  };
  return adapter;
}

/**
 * Creates a configured Node HTTP server exposing `GET /healthz` and `POST /dispatchPushEvent`.
 * Returns a clean `413 Payload Too Large` JSON response before closing oversized requests.
 *
 * @param deps Optional dependency overrides for emulator/integration testing.
 * @returns Node HTTP [Server] instance (caller calls `.listen(...)`).
 */
export function createStandalonePushServer(deps?: DispatchHttpDeps): Server {
  return createServer(async (req, res) => {
    const wrapped = wrapResponse(res);
    const urlPath = (req.url ?? "/").split("?")[0];

    if (req.method === "GET" && urlPath === "/healthz") {
      wrapped.status(200).json({
        ok: true,
        service: "glueck-t02b-standalone-push",
        mode: "spark-free-tier",
        timestampUtc: new Date().toISOString(),
      });
      return;
    }

    if (urlPath === "/dispatchPushEvent") {
      let body: unknown = null;
      if (req.method === "POST") {
        try {
          body = await readJsonBody(req);
        } catch (err) {
          if (err instanceof Error && err.message === "BODY_TOO_LARGE") {
            const payload = JSON.stringify({
              ok: false,
              error: "PAYLOAD_TOO_LARGE",
              message: "Request body exceeds 64KB limit.",
            });
            res.writeHead(413, {
              "Content-Type": "application/json; charset=utf-8",
              "Content-Length": Buffer.byteLength(payload),
              Connection: "close",
            });
            res.end(payload, () => req.destroy());
            return;
          }
          wrapped.status(400).json({ ok: false, error: "INVALID_PAYLOAD", message: "Malformed JSON body." });
          return;
        }
      }
      await handleDispatchPushHttp(
        { method: req.method, headers: req.headers, body },
        wrapped,
        deps,
      );
      return;
    }

    wrapped.status(404).json({ ok: false, error: "NOT_FOUND" });
  });
}

/**
 * Starts the standalone T02b HTTP server from environment configuration.
 *
 * @returns Listening Node HTTP [Server] instance.
 */
export function startStandalonePushServer(): Server {
  initAdminFromEnv();
  const port = Number(process.env.PORT ?? "8081");
  const host = process.env.HOST ?? "127.0.0.1";
  const server = createStandalonePushServer();
  server.listen(port, host, () => {
    console.log(`Glueck T02b standalone push server listening on http://${host}:${port}`);
  });
  return server;
}

if (require.main === module) {
  startStandalonePushServer();
}
