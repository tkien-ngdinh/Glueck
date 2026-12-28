/**
 * HTTP routes for Supabase Storage Proxy on Glueck's standalone Render server (#129).
 * Exposes `POST /storage/upload`, `POST /storage/download`, and `POST /storage/delete`
 * behind mandatory Firebase Auth Bearer ID token verification.
 */

import type { AuthenticatedHttpHandler, HttpLikeResponse } from "../shared/httpAuthMiddleware";
import type { StandaloneRouteDefinition } from "../g4_push/standaloneServer";
import {
  deleteStorageObjectCore,
  downloadStorageObjectCore,
  MAX_STORAGE_UPLOAD_BODY_BYTES,
  StorageRouteError,
  uploadStorageObjectCore,
  type StorageCoreDeps,
} from "./storageCore";
import { createSupabaseBucketAdapter, firestoreStorageAuthStore } from "./storageStore";

function bodyRecord(body: unknown): Record<string, unknown> {
  return typeof body === "object" && body !== null && !Array.isArray(body)
    ? (body as Record<string, unknown>)
    : {};
}

function handleStorageError(res: HttpLikeResponse, err: unknown): void {
  if (err instanceof StorageRouteError) {
    res.status(err.statusCode).json({
      ok: false,
      error: err.errorCode,
      contractError: err.contractError,
      message: err.message,
    });
    return;
  }
  const errorClass = err instanceof Error ? err.name : typeof err;
  console.error(`[G4Storage] Route failed (${errorClass})`);
  res.status(503).json({
    ok: false,
    error: "STORAGE_UNAVAILABLE",
    contractError: "Retryable",
    message: "Storage proxy temporarily unavailable.",
  });
}

function defaultStorageDeps(): StorageCoreDeps {
  return {
    store: firestoreStorageAuthStore(),
    bucket: createSupabaseBucketAdapter(),
  };
}

export function createStorageRoutes(deps?: StorageCoreDeps): StandaloneRouteDefinition[] {
  const resolveDeps = (): StorageCoreDeps => deps ?? defaultStorageDeps();

  const wrap = (fn: AuthenticatedHttpHandler): AuthenticatedHttpHandler => async (req, res) => {
    try {
      await fn(req, res);
    } catch (err) {
      handleStorageError(res, err);
    }
  };

  return [
    {
      method: "POST",
      path: "/storage/upload",
      requireAuth: true,
      maxBodyBytes: MAX_STORAGE_UPLOAD_BODY_BYTES,
      handler: wrap(async (req, res) => {
        const result = await uploadStorageObjectCore(resolveDeps(), req.auth.uid, bodyRecord(req.body));
        res.status(200).json({ ok: true, ...result });
      }),
    },
    {
      method: "POST",
      path: "/storage/download",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        const result = await downloadStorageObjectCore(resolveDeps(), req.auth.uid, bodyRecord(req.body));
        res.status(200).json({ ok: true, ...result });
      }),
    },
    {
      method: "POST",
      path: "/storage/delete",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        const result = await deleteStorageObjectCore(resolveDeps(), req.auth.uid, bodyRecord(req.body));
        res.status(200).json({ ok: true, ...result });
      }),
    },
  ];
}
