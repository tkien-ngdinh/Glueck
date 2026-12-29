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
 * sweep become `startCallSweeper`: once a minute it ends unanswered rings (MISSED), re-checks C02
 * of every running call and retries rooms that could not be closed. Every media report and token
 * request re-checks C02 as well, and a ring also times out lazily on its next read (`expireRing`).
 *
 * Render Free Tier sleeps without requests, so during a call the app repeats its media report every
 * 20 seconds: that keeps the server awake and bounds how long a revoked call stays connected.
 */

import { randomUUID } from "crypto";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import type { AuthenticatedHttpHandler, HttpLikeResponse } from "../shared/httpAuthMiddleware";
import {
  CallError,
  acceptCall,
  authorizeToken,
  cleanupPath,
  createCall,
  endCall,
  rejectCall,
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
  /** The name an account shows to others, or null. */
  displayName: (uid: unknown) => Promise<string | null>;
  /** Server-side resolver enriching call context with authoritative engagementId from channel or call policy. */
  resolveEngagementId?: (callerUid: string, calleeUid: string, context: Record<string, unknown>) => Promise<string | null>;
}

const HTTP_STATUS: Record<CallError["code"], number> = {
  unauthenticated: 401,
  "permission-denied": 403,
  "failed-precondition": 412,
  "already-exists": 409,
  "resource-exhausted": 429,
  "not-found": 404,
};

/** Closes the room and, only once LiveKit confirms, drops it from the retry list. */
async function closeAndForget(deps: CallRouteDeps, room: RoomCleanup): Promise<void> {
  const cfg = deps.livekit();
  if (!cfg || !(await deps.closeRoom(cfg, room.roomName))) return;
  await deps.calls.store.run(async (tx) => tx.set(cleanupPath(room.callId), { ...room, pending: false }));
}

/** The room of a call that just ended must not stay open (revocation, hang-up, failure). */
async function closeIfEnded(deps: CallRouteDeps, call: CallDoc): Promise<void> {
  if (call.status !== "ENDED") return;
  await closeAndForget(deps, { callId: call.callId, roomName: call.roomName });
}

function sendCall(res: HttpLikeResponse, call: CallDoc): void {
  res.status(200).json({ ok: true, call: toSummary(call) });
}

/**
 * Runs [work] and turns domain errors into the JSON error body. Anything else is logged by class
 * only (no call data) and reported as a retryable 503.
 */
export function guarded(work: AuthenticatedHttpHandler): AuthenticatedHttpHandler {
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

export function bodyOf(req: { body: unknown }): Record<string, unknown> {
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
      const rawCtx =
        typeof body.context === "object" && body.context !== null && !Array.isArray(body.context)
          ? { ...(body.context as Record<string, unknown>) }
          : {};
      if (deps.resolveEngagementId && typeof body.calleeAccountId === "string") {
        const resolvedEng = await deps.resolveEngagementId(req.auth.uid, body.calleeAccountId, rawCtx);
        if (resolvedEng) {
          if (typeof rawCtx.engagementId === "string" && rawCtx.engagementId.length > 0 && rawCtx.engagementId !== resolvedEng) {
            throw new CallError("permission-denied", "Call engagementId does not match channel or policy.", "Forbidden");
          }
          rawCtx.engagementId = resolvedEng;
        }
      }
      const [callerDisplayName, calleeDisplayName] = await Promise.all([
        deps.displayName(req.auth.uid),
        deps.displayName(body.calleeAccountId),
      ]);
      const call = await createCall(deps.calls, req.auth.uid, {
        requestId: body.requestId,
        calleeAccountId: body.calleeAccountId,
        mediaType: body.mediaType,
        context: rawCtx as never,
        callerDisplayName,
        calleeDisplayName,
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

    // `/calls/end` also turns a ringing call down for a callee, but a reject must never hang up or
    // cancel anything else.
    route("/calls/reject", async (req, res) => {
      const ended = await rejectCall(deps.calls, req.auth.uid, bodyOf(req).callId);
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

/** A room still to be closed (`call_cleanup/{callId}`). */
export interface RoomCleanup {
  callId: string;
  roomName: string;
}

/** The calls a sweep looks at. */
export interface CallLists {
  ringing: () => Promise<CallDoc[]>;
  running: () => Promise<CallDoc[]>;
  cleanup: () => Promise<RoomCleanup[]>;
}

/** Ends unanswered rings and calls C02 no longer allows, and closes their rooms. Returns how many ended. */
export async function sweepCalls(deps: CallRouteDeps, lists: CallLists): Promise<number> {
  const missed = await sweepRinging(deps.calls, await lists.ringing());
  // Rings that just timed out, and rooms an earlier close left open.
  await Promise.all(
    (await lists.cleanup()).map(({ callId, roomName }) => closeAndForget(deps, { callId, roomName })),
  );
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
  cleanup: async () =>
    (await getFirestore().collection("call_cleanup").where("pending", "==", true).get()).docs.map(
      (d) => d.data() as RoomCleanup,
    ),
});

/** Runs [sweepCalls] at start-up (after a sleep) and every [SWEEP_INTERVAL_MS]. A failed sweep is logged by class only and retried next time. */
export function startCallSweeper(
  deps: CallRouteDeps = defaultCallRouteDeps(),
  lists: CallLists = firestoreCallLists(),
  intervalMs = SWEEP_INTERVAL_MS,
): () => void {
  let running = false;
  const sweep = () => {
    if (running) return;
    running = true;
    sweepCalls(deps, lists)
      .catch((e) => console.error(`[C11] call sweep failed (${e instanceof Error ? e.name : typeof e})`))
      .finally(() => {
        running = false;
      });
  };
  sweep();
  const timer = setInterval(sweep, intervalMs);
  timer.unref();
  return () => clearInterval(timer);
}

// ───────────────────────────── production wiring ─────────────────────────────

const RATE_LIMITER = new InMemorySlidingWindowRateLimiter(30, 60_000);

export function defaultPushDeps(): PushDispatchDeps {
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

/** Firebase Auth name, else the part of the email before `@`. Never the full email. */
export function authDisplayName(getUser: (uid: string) => Promise<{ displayName?: string; email?: string }>) {
  return async (uid: unknown): Promise<string | null> => {
    if (!validId(uid)) return null;
    try {
      const user = await getUser(uid);
      return (user.displayName?.trim() || user.email?.split("@")[0] || "").slice(0, 80) || null;
    } catch {
      // A call without a name is better than no call.
      return null;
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
    resolveEngagementId: createEngagementIdResolver({
      getChannel: async (channelId) => {
        const snap = await getFirestore().collection("care_chat_channels").doc(channelId).get();
        return snap.exists ? (snap.data() ?? {}) : null;
      },
      checkCallPolicy: (callerUid, calleeUid, context, nowMs) =>
        firestorePolicyCheck(callerUid, calleeUid, context, nowMs),
      getCallPolicyEngagementId: async (policyId) => {
        const snap = await getFirestore().collection("call_policies").doc(policyId).get();
        const engId = snap.exists ? snap.get("engagementId") : null;
        return typeof engId === "string" ? engId : null;
      },
      getProfileGrant: async (profileId, uid) => {
        const snap = await getFirestore().collection("profile_grants").doc(`PROFILE__${profileId}__${uid}`).get();
        return snap.exists ? (snap.data() ?? {}) : null;
      },
    }),
    displayName: authDisplayName((uid) => getAuth().getUser(uid)),
  };
}

export interface EngagementLookupStore {
  getChannel(channelId: string): Promise<Record<string, unknown> | null>;
  checkCallPolicy(
    callerUid: string,
    calleeUid: string,
    context: Record<string, unknown>,
    nowMs: number,
  ): Promise<{ ok: boolean; policyId?: string }>;
  getCallPolicyEngagementId(policyId: string): Promise<string | null>;
  getProfileGrant(profileId: string, uid: string): Promise<Record<string, unknown> | null>;
}

/** Resolves the active C10 engagementId from channel -> call_policy -> ACTIVE profile_grant. */
export function createEngagementIdResolver(
  lookup: EngagementLookupStore,
  now: () => number = Date.now,
): NonNullable<CallRouteDeps["resolveEngagementId"]> {
  return async (callerUid, calleeUid, context) => {
    const channelId = typeof context.channelId === "string" ? context.channelId.trim() : "";
    if (channelId && validId(channelId)) {
      const ch = await lookup.getChannel(channelId);
      if (ch && ch.type === "CARE_ENGAGEMENT" && typeof ch.engagementId === "string" && ch.engagementId.trim().length > 0) {
        return ch.engagementId.trim();
      }
    }
    const policy = await lookup.checkCallPolicy(callerUid, calleeUid, context, now());
    if (policy.ok && policy.policyId) {
      const engId = await lookup.getCallPolicyEngagementId(policy.policyId);
      if (typeof engId === "string" && engId.trim().length > 0) return engId.trim();
    }
    const profileId = typeof context.profileId === "string" ? context.profileId.trim() : "";
    if (profileId && validId(profileId)) {
      for (const uid of [callerUid, calleeUid]) {
        if (!validId(uid)) continue;
        const g = await lookup.getProfileGrant(profileId, uid);
        if (g && g.status === "ACTIVE" && typeof g.engagementId === "string" && g.engagementId.trim().length > 0) {
          return g.engagementId.trim();
        }
      }
    }
    return null;
  };
}
