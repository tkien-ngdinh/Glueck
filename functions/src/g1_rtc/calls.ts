import { randomUUID } from "crypto";
import { getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall, type CallableRequest } from "firebase-functions/v2/https";
import { onDocumentWritten } from "firebase-functions/v2/firestore";
import { onSchedule } from "firebase-functions/v2/scheduler";
import {
  CallError,
  acceptCall,
  authorizeToken,
  createCall,
  endCall,
  reportMedia,
  revokeCall,
  sweepRinging,
  sweepRunning,
  validId,
  toSummary,
  type CallDeps,
  type CallDoc,
} from "./callCore";
import { firestoreCallStore, firestorePolicyCheck } from "./callStore";
import { createLiveKitToken } from "./livekitToken";
import { closeRoom, readLiveKitConfig } from "./livekitAdmin";

const REGION = "asia-southeast1";

const deps = (): CallDeps => ({
  store: firestoreCallStore(),
  checkPolicy: firestorePolicyCheck,
  newId: randomUUID,
  now: Date.now,
});

function actorOf(request: CallableRequest): string {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError("unauthenticated", "Sign in first", { contractError: "Unauthenticated" });
  return uid;
}

/** Maps domain errors to HttpsError carrying the contract error name the app rebuilds. */
async function guard<T>(fn: () => Promise<T>): Promise<T> {
  try {
    return await fn();
  } catch (e) {
    if (e instanceof CallError) throw new HttpsError(e.code, e.message, { contractError: e.contractError });
    if (e instanceof HttpsError) throw e;
    console.error("call function failed", e);
    throw new HttpsError("unavailable", "Temporary error", { contractError: "Retryable" });
  }
}

/** The room of a call that just ended must not stay open (revocation, hang-up, failure). */
async function closeIfEnded(call: CallDoc): Promise<void> {
  if (call.status !== "ENDED") return;
  const cfg = readLiveKitConfig();
  if (cfg) await closeRoom(cfg, call.roomName);
}

export const createCallFn = onCall({ region: REGION }, (request) =>
  guard(async () => {
    const call = await createCall(deps(), actorOf(request), request.data ?? {});
    await closeIfEnded(call);
    return toSummary(call);
  }),
);

export const acceptCallFn = onCall({ region: REGION }, (request) =>
  guard(async () => {
    const call = await acceptCall(deps(), actorOf(request), request.data?.callId);
    await closeIfEnded(call);
    return toSummary(call);
  }),
);

export const endCallFn = onCall({ region: REGION }, (request) =>
  guard(async () => {
    const call = await endCall(deps(), actorOf(request), request.data?.callId);
    await closeIfEnded(call);
    return toSummary(call);
  }),
);

export const reportCallMediaFn = onCall({ region: REGION }, (request) =>
  guard(async () => {
    const call = await reportMedia(deps(), actorOf(request), request.data?.callId, request.data?.state);
    await closeIfEnded(call);
    return toSummary(call);
  }),
);

/** LiveKit token for one participant of one accepted call. C02 is checked again on every request. */
export const getCallTokenFn = onCall({ region: REGION }, (request) =>
  guard(async () => {
    const actor = actorOf(request);
    const cfg = readLiveKitConfig();
    if (!cfg) throw new HttpsError("not-found", "LiveKit is not configured", { contractError: "NotFound" });
    try {
      const grant = await authorizeToken(deps(), actor, request.data?.callId);
      const { expiresInMillis, ...claims } = grant;
      const token = createLiveKitToken({ apiKey: cfg.apiKey, apiSecret: cfg.apiSecret, ...claims });
      return { url: cfg.url, token, expiresInMillis };
    } catch (e) {
      // authorizeToken may have just ended the call because C02 no longer allows it.
      const id = request.data?.callId;
      if (e instanceof CallError && validId(id)) {
        const snap = await getFirestore().doc(`calls/${id}`).get();
        const call = snap.data() as CallDoc | undefined;
        if (call?.participants?.includes(actor)) await closeIfEnded(call);
      }
      throw e;
    }
  }),
);

/**
 * C02 changed: re-check every unfinished call of that pair and close the rooms of those no longer
 * allowed. Without this, a revocation mid-call would only be noticed at the next token request.
 */
export const onCallPolicyChangedFn = onDocumentWritten(
  { region: REGION, document: "call_policies/{policyId}" },
  async (event) => {
    const pair = event.data?.after?.data() ?? event.data?.before?.data();
    const a = pair?.callerAccountId as string | undefined;
    const b = pair?.calleeAccountId as string | undefined;
    if (!a || !b) return;
    const d = deps();
    for (const call of await runningCallsOf(a)) {
      if (!call.participants.includes(b)) continue;
      const decision = await d.checkPolicy(call.callerAccountId, call.calleeAccountId, call.context, d.now());
      const allowed = decision.ok && (call.mediaType === "AUDIO" ? decision.allowedAudio : decision.allowedVideo);
      if (allowed) continue;
      const ended = await revokeCall(d, call.callId);
      if (ended) await closeIfEnded(ended);
    }
  },
);

async function runningCallsOf(account: string): Promise<CallDoc[]> {
  const snap = await getFirestore().collection("calls").where("participants", "array-contains", account).get();
  return snap.docs.map((d) => d.data() as CallDoc).filter((c) => c.status !== "ENDED");
}

/** Rings that nobody answered become MISSED even if nobody opens the app. */
export const sweepRingingCallsFn = onSchedule({ region: REGION, schedule: "every 1 minutes" }, async () => {
  const snap = await getFirestore().collection("calls").where("status", "==", "RINGING").get();
  const ringing = snap.docs.map((d) => d.data() as CallDoc);
  await sweepRinging(deps(), ringing);
  // A policy that expires by the clock changes no document: end those calls and close their rooms.
  const running = await getFirestore()
    .collection("calls")
    .where("status", "in", ["CONNECTING", "IN_CALL", "RECONNECTING"])
    .get();
  const ended = await sweepRunning(deps(), running.docs.map((d) => d.data() as CallDoc));
  await Promise.all(ended.map(closeIfEnded));
});
