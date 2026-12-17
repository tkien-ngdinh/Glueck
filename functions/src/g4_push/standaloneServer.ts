/**
 * Zero-Blaze standalone HTTP server for T02b FCM Push Dispatcher (owned by G4 - Quỳnh).
 *
 * Uses only Node's built-in `http` module + `firebase-admin` (Spark-compatible) so the
 * push dispatcher can be hosted for $0 on Render Free Tier or run locally without upgrading
 * the Firebase project to the Blaze pay-as-you-go plan or linking a credit card.
 *
 * Environment variables:
 * - PORT: HTTP port to bind (default 8081).
 * - HOST: Interface to bind (default 127.0.0.1; set 0.0.0.0 on Render).
 * - FIREBASE_SERVICE_ACCOUNT_JSON: Optional raw JSON string of Spark service account key
 *   (or use GOOGLE_APPLICATION_CREDENTIALS file path / Emulator env vars).
 */

import { createServer, type IncomingMessage, type ServerResponse } from "http";
import { cert, getApps, initializeApp, type ServiceAccount } from "firebase-admin/app";
import { handleDispatchPushHttp, type HttpLikeResponse } from "./dispatchPushEvent";

const MAX_BODY_BYTES = 64 * 1024;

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
    req.on("data", (chunk: Buffer) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(new Error("BODY_TOO_LARGE"));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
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
    req.on("error", reject);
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
 * Starts the standalone T02b HTTP server exposing GET /healthz and POST /dispatchPushEvent.
 */
export function startStandalonePushServer(): void {
  initAdminFromEnv();
  const port = Number(process.env.PORT ?? "8081");
  const host = process.env.HOST ?? "127.0.0.1";

  const server = createServer(async (req, res) => {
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
        } catch {
          wrapped.status(400).json({ ok: false, error: "INVALID_PAYLOAD", message: "Malformed JSON body." });
          return;
        }
      }
      await handleDispatchPushHttp(
        { method: req.method, headers: req.headers, body },
        wrapped,
      );
      return;
    }

    wrapped.status(404).json({ ok: false, error: "NOT_FOUND" });
  });

  server.listen(port, host, () => {
    console.log(`Glueck T02b standalone push server listening on http://${host}:${port}`);
  });
}

if (require.main === module) {
  startStandalonePushServer();
}
