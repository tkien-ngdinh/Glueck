/**
 * HTTP routes for Gemini AI Gateway on Glueck's standalone Render server (#129).
 * Exposes `POST /ai/assistant` (C14) and `POST /ai/summarize` (C15) behind Firebase Auth.
 */

import type { AuthenticatedHttpHandler, HttpLikeResponse } from "../shared/httpAuthMiddleware";
import { InMemorySlidingWindowRateLimiter } from "../g4_push/pushCore";
import type { StandaloneRouteDefinition } from "../g4_push/standaloneServer";
import {
  AiGatewayError,
  InMemorySummaryCache,
  runAssistantGatewayCore,
  summarizeArticleCore,
  type AiGatewayDeps,
} from "./aiCore";
import { createGeminiModelClient, firestoreAiProfileAccessChecker } from "./geminiClient";

function bodyRecord(body: unknown): Record<string, unknown> {
  return typeof body === "object" && body !== null && !Array.isArray(body)
    ? (body as Record<string, unknown>)
    : {};
}

function handleAiError(res: HttpLikeResponse, err: unknown): void {
  if (err instanceof AiGatewayError) {
    res.status(err.statusCode).json({
      ok: false,
      error: err.errorCode,
      contractError: err.contractError,
      message: err.message,
    });
    return;
  }
  const errorClass = err instanceof Error ? err.name : typeof err;
  console.error(`[G5AiGateway] Route failed (${errorClass})`);
  res.status(503).json({
    ok: false,
    error: "AI_UNAVAILABLE",
    contractError: "Retryable",
    message: "AI gateway temporarily unavailable.",
  });
}

export function createAiRoutes(deps?: AiGatewayDeps): StandaloneRouteDefinition[] {
  const sharedLimiter = deps?.rateLimiter ?? new InMemorySlidingWindowRateLimiter(20, 60_000);
  const sharedCache = deps?.summaryCache ?? new InMemorySummaryCache();

  const resolveDeps = (): AiGatewayDeps =>
    deps ?? {
      modelClient: createGeminiModelClient(),
      profileAccess: firestoreAiProfileAccessChecker(),
      rateLimiter: sharedLimiter,
      summaryCache: sharedCache,
    };

  const wrap = (fn: AuthenticatedHttpHandler): AuthenticatedHttpHandler => async (req, res) => {
    try {
      await fn(req, res);
    } catch (err) {
      handleAiError(res, err);
    }
  };

  return [
    {
      method: "POST",
      path: "/ai/assistant",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        const result = await runAssistantGatewayCore(resolveDeps(), req.auth.uid, bodyRecord(req.body));
        res.status(200).json({ ok: true, ...result });
      }),
    },
    {
      method: "POST",
      path: "/ai/summarize",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        const result = await summarizeArticleCore(resolveDeps(), req.auth.uid, bodyRecord(req.body));
        res.status(200).json({ ok: true, ...result });
      }),
    },
  ];
}
