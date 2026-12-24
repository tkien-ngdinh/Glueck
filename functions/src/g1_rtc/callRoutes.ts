/**
 * C11 calls over HTTP for the zero-Blaze Render server (#112, Phương án 2).
 *
 * Same state machine as the Cloud Functions in `calls.ts` (`callCore.ts` is shared), but each
 * operation is a `POST /calls/*` route behind the Firebase ID-token middleware, so no Blaze plan
 * is needed. Replies are `{ ok: true, call }` / `{ ok: true, url, token, expiresInMillis }`; errors
 * are `{ ok: false, error, contractError, message }` where `contractError` is the name the app
 * rebuilds into a Kotlin `ContractError` (same names as the callable `details.contractError`).
 *
 * Render has no Firestore triggers or Cloud Scheduler, so `onCallPolicyChanged` and the scheduled
 * sweep become `startCallSweeper`: once a minute it ends unanswered rings (MISSED) and re-checks C02
 * of every running call, closing the rooms of those no longer allowed. Every media report and token
 * request re-checks C02 as well, and a ring also times out lazily on its next read (`expireRing`).
 */

import { randomUUID } from "crypto";
import { getFirestore } from "firebase-admin/firestore";
import type { AuthenticatedHttpHandler, HttpLikeResponse } from "../shared/httpAuthMiddleware";
import {
  CallError,
  acceptCall,
  authorizeToken,
  createCall,
  endCall,
  forbidden,
  conflict,
  reportMedia,
  sweepRinging,
  sweepRunning,
  toSummary,
  validId,
  type CallDeps,
  type CallDoc,
} from "./callCore";
import { firestoreCallStore, firestorePolicyCheck } from "./callStore";
import { closeRoom, readLiveKitConfig, type LiveKitConfig } from "./livekitAdmin";
import { createLiveKitToken } from "./livekitToken";
import {
  dispatchPushEventCore,
  InMemorySlidingWindowRateLimiter,
  type PushDispatchDeps,
} from "../g4_push/pushCore";
import { firestorePushStore, selectRuntimePushTransport } from "../g4_push/pushStore";
import type { StandaloneRouteDefinition } from "../g4_push/standaloneServer";

export interface CallRouteDeps {
  calls: CallDeps;
  /** LiveKit Cloud credentials, or null when the server is not configured for tokens. */
  livekit: () => LiveKitConfig | null;
  closeRoom: (cfg: LiveKitConfig, room: string) => Promise<boolean>;
  /** Tells the callee's devices a call is ringing (T02b `CALL_INCOMING`). Best effort. */
  notifyIncoming: (call: CallDoc) => Promise<void>;
}

const HTTP_STATUS: Record<CallError["code"], number> = {
  unauthenticated: 401,
  "permission-denied": 403,
  "failed-precondition": 412,
  "already-exists": 409,
  "resource-exhausted": 429,
  "not-found": 404,
};

/** The room of a call that just ended must not stay open (revocation, hang-up, failure). */
async function closeIfEnded(deps: CallRouteDeps, call: CallDoc): Promise<void> {
  if (call.status !== "ENDED") return;
  const cfg = deps.livekit();
  if (cfg) await deps.closeRoom(cfg, call.roomName);
}

function sendCall(res: HttpLikeResponse, call: CallDoc): void {
  res.status(200).json({ ok: true, call: toSummary(call) });
}

/**
 * Runs [work] and turns domain errors into the JSON error body. Anything else is logged by class
 * only (no call data) and reported as a retryable 503.
 */
function guarded(work: AuthenticatedHttpHandler): AuthenticatedHttpHandler {
  return async (req, res) => {
    try {
      await work(req, res);
    } catch (e) {
      if (e instanceof CallError) {
        res.status(HTTP_STATUS[e.code]).json({
          ok: false,
          error: e.code.toUpperCase().replace(/-/g, "_"),
          contractError: e.contractError,
          message: e.message,
        });
        return;
      }
      console.error(`[C11] call route failed (${e instanceof Error ? e.name : typeof e})`);
      res.status(503).json({
        ok: false,
        error: "UNAVAILABLE",
        contractError: "Retryable",
        message: "Temporary error",
      });
    }
  };
}

function bodyOf(req: { body: unknown }): Record<string, unknown> {
  const body = req.body;
  return typeof body === "object" && body !== null && !Array.isArray(body) ? (body as Record<string, unknown>) : {};
}

async function readCall(deps: CallDeps, callId: string): Promise<CallDoc | undefined> {
  return (await deps.store.run((tx) => tx.get(`calls/${callId}`))) as unknown as CallDoc | undefined;
}

/** The six `/calls/*` routes. Mount them as `extraRoutes` of the standalone server. */
export function createCallRoutes(deps: CallRouteDeps = defaultCallRouteDeps()): StandaloneRouteDefinition[] {
  const route = (path: string, handler: AuthenticatedHttpHandler): StandaloneRouteDefinition => ({
    method: "POST",
    path,
    requireAuth: true,
    handler: guarded(handler),
  });

  return [
    route("/calls/start", async (req, res) => {
      const body = bodyOf(req);
      const call = await createCall(deps.calls, req.auth.uid, {
        requestId: body.requestId,
        calleeAccountId: body.calleeAccountId,
        mediaType: body.mediaType,
        context: body.context as never,
      });
      await closeIfEnded(deps, call);
      // A retried request returns the same ringing call; the push is deduplicated by its event ID.
      if (call.status === "RINGING") await deps.notifyIncoming(call);
      sendCall(res, call);
    }),

    route("/calls/accept", async (req, res) => {
      const call = await acceptCall(deps.calls, req.auth.uid, bodyOf(req).callId);
      await closeIfEnded(deps, call);
      sendCall(res, call);
    }),

    // The callee turns a ringing call down. `/calls/end` also does this for a callee, but a reject
    // must never hang up or cancel anything else, so it is checked here.
    route("/calls/reject", async (req, res) => {
      const callId = bodyOf(req).callId;
      if (!validId(callId)) throw forbidden();
      const call = await readCall(deps.calls, callId);
      if (!call || !call.participants.includes(req.auth.uid)) throw forbidden();
      if (call.calleeAccountId !== req.auth.uid) throw forbidden("Only the callee can reject");
      if (call.status !== "RINGING" && call.status !== "ENDED") throw conflict("Only a ringing call can be rejected");
      const ended = await endCall(deps.calls, req.auth.uid, callId);
      await closeIfEnded(deps, ended);
      sendCall(res, ended);
    }),

    route("/calls/end", async (req, res) => {
      const call = await endCall(deps.calls, req.auth.uid, bodyOf(req).callId);
      await closeIfEnded(deps, call);
      sendCall(res, call);
    }),

    route("/calls/media", async (req, res) => {
      const body = bodyOf(req);
      const call = await reportMedia(deps.calls, req.auth.uid, body.callId, body.state);
      await closeIfEnded(deps, call);
      sendCall(res, call);
    }),

    /** LiveKit token for one participant of one accepted call. C02 is checked again on every request. */
    route("/calls/token", async (req, res) => {
      const actor = req.auth.uid;
      const callId = bodyOf(req).callId;
      const cfg = deps.livekit();
      if (!cfg) throw new CallError("not-found", "LiveKit is not configured", "NotFound");
      try {
        const { expiresInMillis, ...claims } = await authorizeToken(deps.calls, actor, callId);
        const token = createLiveKitToken({ apiKey: cfg.apiKey, apiSecret: cfg.apiSecret, ...claims });
        res.status(200).json({ ok: true, url: cfg.url, token, expiresInMillis });
      } catch (e) {
        // authorizeToken may have just ended the call because C02 no longer allows it.
        if (e instanceof CallError && validId(callId)) {
          const call = await readCall(deps.calls, callId);
          if (call?.participants?.includes(actor)) await closeIfEnded(deps, call);
        }
        throw e;
      }
    }),
  ];
}

// ───────────────────────────── sweep ─────────────────────────────

export const SWEEP_INTERVAL_MS = 60_000;

/** The calls a sweep looks at. */
export interface CallLists {
  ringing: () => Promise<CallDoc[]>;
  running: () => Promise<CallDoc[]>;
}

/** Ends unanswered rings and calls C02 no longer allows, and closes their rooms. Returns how many ended. */
export async function sweepCalls(deps: CallRouteDeps, lists: CallLists): Promise<number> {
  const missed = await sweepRinging(deps.calls, await lists.ringing());
  // A policy that expires by the clock changes no document: end those calls and close their rooms.
  const ended = await sweepRunning(deps.calls, await lists.running());
  await Promise.all(ended.map((call) => closeIfEnded(deps, call)));
  return missed + ended.length;
}

const firestoreCallLists = (): CallLists => ({
  ringing: async () =>
    (await getFirestore().collection("calls").where("status", "==", "RINGING").get()).docs.map((d) => d.data() as CallDoc),
  running: async () =>
    (
      await getFirestore().collection("calls").where("status", "in", ["CONNECTING", "IN_CALL", "RECONNECTING"]).get()
    ).docs.map((d) => d.data() as CallDoc),
});

/** Runs [sweepCalls] every [SWEEP_INTERVAL_MS]. A failed sweep is logged by class only and retried next time. */
export function startCallSweeper(
  deps: CallRouteDeps = defaultCallRouteDeps(),
  lists: CallLists = firestoreCallLists(),
  intervalMs = SWEEP_INTERVAL_MS,
): () => void {
  let running = false;
  const timer = setInterval(() => {
    if (running) return;
    running = true;
    sweepCalls(deps, lists)
      .catch((e) => console.error(`[C11] call sweep failed (${e instanceof Error ? e.name : typeof e})`))
      .finally(() => {
        running = false;
      });
  }, intervalMs);
  timer.unref();
  return () => clearInterval(timer);
}

// ───────────────────────────── production wiring ─────────────────────────────

const RATE_LIMITER = new InMemorySlidingWindowRateLimiter(30, 60_000);

function defaultPushDeps(): PushDispatchDeps {
  return { store: firestorePushStore(), transport: selectRuntimePushTransport(), now: Date.now, rateLimiter: RATE_LIMITER };
}

/** T02b `CALL_INCOMING` for the callee. The same C02 and rate-limit checks as `/dispatchPushEvent`. */
export function incomingCallNotifier(push: () => PushDispatchDeps = defaultPushDeps) {
  return async (call: CallDoc): Promise<void> => {
    try {
      const outcome = await dispatchPushEventCore(push(), call.callerAccountId, {
        recipientAccountIds: [call.calleeAccountId],
        eventId: `call-incoming-${call.callId}`,
        eventType: "CALL_INCOMING",
        targetRouteId: call.callId,
        genericTitleKey: "push_title_call_incoming",
        occurredAtEpochMillis: call.createdAtEpochMillis,
        senderAccountId: call.callerAccountId,
        ...(call.context?.profileId ? { profileId: call.context.profileId } : {}),
        ...(call.context?.engagementId ? { engagementId: call.context.engagementId } : {}),
      });
      if (!outcome.ok) console.warn(`[C11] CALL_INCOMING not sent (${outcome.error})`);
    } catch (e) {
      // The ring itself is already saved and the callee's app still sees it through Firestore.
      console.warn(`[C11] CALL_INCOMING failed (${e instanceof Error ? e.name : typeof e})`);
    }
  };
}

export function defaultCallRouteDeps(): CallRouteDeps {
  return {
    calls: {
      store: firestoreCallStore(),
      checkPolicy: firestorePolicyCheck,
      newId: randomUUID,
      now: Date.now,
    },
    livekit: () => readLiveKitConfig(),
    closeRoom: (cfg, room) => closeRoom(cfg, room),
    notifyIncoming: incomingCallNotifier(),
  };
}
