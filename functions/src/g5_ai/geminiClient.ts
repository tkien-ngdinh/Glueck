/**
 * Server-side Gemini REST API client & Firestore C02 profile access checker (#129).
 * Keeps GEMINI_API_KEY strictly on the Render server (x-goog-api-key header, never in URLs/APK).
 */

import { getFirestore, Timestamp } from "firebase-admin/firestore";
import {
  AiGatewayError,
  type AiCompletionRequest,
  type AiCompletionResponse,
  type AiModelClient,
  type AiProfileAccessChecker,
} from "./aiCore";
import type { FetchLike } from "../g4_storage/storageStore";

export const DEFAULT_GEMINI_MODEL = "gemini-2.5-flash";
export const DEFAULT_GEMINI_TIMEOUT_MS = 15_000;

export interface GeminiConfig {
  apiKey: string;
  model: string;
  timeoutMs: number;
}

export function readGeminiConfig(): GeminiConfig | null {
  const apiKey = process.env.GEMINI_API_KEY?.trim();
  if (!apiKey) return null;
  const model = process.env.GEMINI_MODEL?.trim() || DEFAULT_GEMINI_MODEL;
  const parsedTimeout = Number(process.env.GEMINI_TIMEOUT_MS ?? DEFAULT_GEMINI_TIMEOUT_MS);
  const timeoutMs =
    Number.isFinite(parsedTimeout) && parsedTimeout >= 2000 && parsedTimeout <= 30_000
      ? parsedTimeout
      : DEFAULT_GEMINI_TIMEOUT_MS;
  return { apiKey, model, timeoutMs };
}

export function createGeminiModelClient(
  getConfig: () => GeminiConfig | null = readGeminiConfig,
  fetchImpl: FetchLike = fetch as unknown as FetchLike,
): AiModelClient {
  return {
    async generate(req: AiCompletionRequest): Promise<AiCompletionResponse> {
      const cfg = getConfig();
      if (!cfg) {
        throw new AiGatewayError(
          503,
          "AI_NOT_CONFIGURED",
          "Retryable",
          "Gemini API is not configured on this server.",
        );
      }

      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), cfg.timeoutMs);

      try {
        const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(cfg.model)}:generateContent`;
        const payload = {
          systemInstruction: {
            parts: [{ text: req.systemInstruction }],
          },
          contents: [
            {
              role: "user",
              parts: [{ text: req.userPrompt }],
            },
          ],
          generationConfig: {
            temperature: 0.2,
            maxOutputTokens: req.maxOutputTokens ?? 512,
            ...(req.responseMimeType ? { responseMimeType: req.responseMimeType } : {}),
          },
        };

        const res = await fetchImpl(endpoint, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "x-goog-api-key": cfg.apiKey,
          },
          body: JSON.stringify(payload),
          signal: controller.signal,
        });

        if (res.status === 429) {
          throw new AiGatewayError(429, "UPSTREAM_RATE_LIMITED", "RateLimited", "Gemini quota temporarily exhausted.");
        }
        if (!res.ok) {
          throw new AiGatewayError(502, "AI_UPSTREAM_ERROR", "Retryable", `Gemini request failed (HTTP ${res.status}).`);
        }

        const data = (await res.json()) as {
          candidates?: Array<{
            finishReason?: string;
            content?: { parts?: Array<{ text?: string }> };
          }>;
        };
        const candidate = data.candidates?.[0];
        const finishReason = typeof candidate?.finishReason === "string" ? candidate.finishReason : undefined;

        if (
          finishReason === "SAFETY" ||
          finishReason === "RECITATION" ||
          finishReason === "BLOCKLIST" ||
          finishReason === "PROHIBITED_CONTENT" ||
          finishReason === "SPII"
        ) {
          throw new AiGatewayError(
            422,
            "AI_CONTENT_BLOCKED",
            "InvalidInput",
            `Gemini blocked output (${finishReason}).`,
          );
        }

        const text =
          candidate?.content?.parts
            ?.map((p) => (typeof p.text === "string" ? p.text : ""))
            .join("")
            .trim() ?? "";

        if (!text) {
          throw new AiGatewayError(502, "AI_EMPTY_RESPONSE", "Retryable", "Gemini returned no text candidate.");
        }

        return { text, model: cfg.model, ...(finishReason ? { finishReason } : {}) };
      } catch (err) {
        if (err instanceof AiGatewayError) throw err;
        if (err instanceof Error && err.name === "AbortError") {
          throw new AiGatewayError(504, "AI_TIMEOUT", "Timeout", "Gemini request timed out.");
        }
        throw new AiGatewayError(503, "AI_UNAVAILABLE", "Retryable", "AI service temporarily unavailable.");
      } finally {
        clearTimeout(timer);
      }
    },
  };
}

function toMillis(v: unknown): number | null {
  if (v instanceof Timestamp) return v.toMillis();
  if (typeof v === "number" && Number.isFinite(v)) return v;
  return null;
}

export function firestoreAiProfileAccessChecker(): AiProfileAccessChecker {
  const db = getFirestore();
  return {
    async canReadProfile(actorUid: string, profileId: string, nowMs: number): Promise<boolean> {
      const profileSnap = await db.collection("profiles").doc(profileId).get();
      if (!profileSnap.exists) return false;
      const owner = profileSnap.get("ownerAccountId");
      if (owner === actorUid) return true;

      const grantSnap = await db.collection("profile_grants").doc(`PROFILE__${profileId}__${actorUid}`).get();
      if (!grantSnap.exists) return false;
      const d = grantSnap.data() ?? {};
      if (
        d.targetType !== "PROFILE" ||
        d.profileId !== profileId ||
        d.ownerAccountId !== owner ||
        d.granteeAccountId !== actorUid ||
        d.status !== "ACTIVE"
      ) {
        return false;
      }
      const effectiveFrom = toMillis(d.effectiveFrom) ?? 0;
      const expiresAt = toMillis(d.expiresAt);
      if (nowMs < effectiveFrom) return false;
      if (expiresAt !== null && nowMs >= expiresAt) return false;
      const scopes = (typeof d.scopes === "object" && d.scopes !== null ? d.scopes : {}) as Record<string, unknown>;
      return Object.values(scopes).some((actions) => Array.isArray(actions) && actions.includes("READ"));
    },
  };
}
