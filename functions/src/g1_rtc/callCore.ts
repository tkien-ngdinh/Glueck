/**
 * C11 call state machine. Pure logic over a transactional store so it runs the same on Firestore
 * (production, emulator) and in memory (unit tests). Time is always passed in by the caller.
 *
 * Collections (written by the server only; clients may read their own call, see firestore.rules):
 *   calls/{callId}                    the call (CallSessionSummary + server-only fields)
 *   call_requests/{caller__request}   idempotency key -> callId
 *   call_busy/{accountId}             the one unfinished call of an account
 *   call_cleanup/{callId}             LiveKit room of an ended call still to be closed
 */

export type MediaType = "AUDIO" | "VIDEO";
export type CallStatus = "RINGING" | "CONNECTING" | "IN_CALL" | "RECONNECTING" | "ENDED";
export type EndReason =
  | "COMPLETED"
  | "CANCELLED"
  | "REJECTED"
  | "BUSY"
  | "MISSED"
  | "PERMISSION_REVOKED"
  | "FAILED";

export const RING_TIMEOUT_MS = 45_000;
export const TOKEN_TTL_SECONDS = 10 * 60;

export interface CallContext {
  channelId?: string;
  profileId?: string;
  engagementId?: string;
}

export interface CallDoc {
  callId: string;
  callerAccountId: string;
  calleeAccountId: string;
  participants: [string, string];
  mediaType: MediaType;
  context: CallContext | null;
  status: CallStatus;
  endReason: EndReason | null;
  createdAtEpochMillis: number;
  connectedAtEpochMillis: number | null;
  endedAtEpochMillis: number | null;
  ringExpiresAtEpochMillis: number;
  revision: number;
  /** Which sides have reported their media as connected. Server-only. */
  mediaUp: { caller: boolean; callee: boolean };
  roomName: string;
  policyId: string | null;
  /** Names shown on S11, saved when the call is created. */
  callerDisplayName?: string;
  calleeDisplayName?: string;
}

export type CallErrorCode =
  | "unauthenticated"
  | "permission-denied"
  | "failed-precondition" // Expired
  | "already-exists" // Conflict
  | "resource-exhausted" // Busy
  | "not-found";

export class CallError extends Error {
  constructor(
    readonly code: CallErrorCode,
    message: string,
    /** Maps to the Kotlin ContractError the client rebuilds. */
    readonly contractError: "Unauthenticated" | "Forbidden" | "Expired" | "Conflict" | "Busy" | "NotFound",
  ) {
    super(message);
  }
}

export const forbidden = (m = "Forbidden") => new CallError("permission-denied", m, "Forbidden");
export const expired = (m = "CallPolicy expired") => new CallError("failed-precondition", m, "Expired");
export const conflict = (m: string) => new CallError("already-exists", m, "Conflict");
export const busy = (m = "Caller already has a call") => new CallError("resource-exhausted", m, "Busy");

/** Minimal transactional document store. */
export interface Tx {
  get(path: string): Promise<Record<string, unknown> | undefined>;
  set(path: string, data: Record<string, unknown>): void;
}

export interface CallStore {
  run<T>(fn: (tx: Tx) => Promise<T>): Promise<T>;
}

export type PolicyResult =
  | { ok: true; policyId: string; allowedAudio: boolean; allowedVideo: boolean; expiresAtEpochMillis?: number | null }
  | { ok: false; reason: "forbidden" | "expired" };

/** C02 decision for `caller` ringing `callee`. Evaluated again on accept, token and policy change. */
export type PolicyCheck = (
  caller: string,
  callee: string,
  context: CallContext | null,
  nowMs: number,
) => Promise<PolicyResult>;

export interface CallDeps {
  store: CallStore;
  checkPolicy: PolicyCheck;
  newId: () => string;
  now: () => number;
}

const callPath = (id: string) => `calls/${id}`;
const busyPath = (account: string) => `call_busy/${account}`;
const requestPath = (caller: string, requestId: string) => `call_requests/${caller}__${requestId}`;
export const cleanupPath = (id: string) => `call_cleanup/${id}`;

const fingerprint = (callee: string, media: MediaType, ctx: CallContext | null) =>
  JSON.stringify([callee, media, ctx?.channelId ?? null, ctx?.profileId ?? null, ctx?.engagementId ?? null]);

const MAX_ID = 128;
export const validId = (v: unknown): v is string => typeof v === "string" && v.length > 0 && v.length <= MAX_ID && !v.includes("/");

function requireOk(result: PolicyResult, media: MediaType): asserts result is Extract<PolicyResult, { ok: true }> {
  if (!result.ok) throw result.reason === "expired" ? expired() : forbidden("Call not allowed by C02");
  if (media === "AUDIO" ? !result.allowedAudio : !result.allowedVideo) throw forbidden("Media type not allowed by C02");
}

export const allows = (result: PolicyResult, media: MediaType): boolean =>
  result.ok && (media === "AUDIO" ? result.allowedAudio : result.allowedVideo);

const isRunning = (call: CallDoc) => call.status !== "ENDED";
const asCall = (raw: Record<string, unknown> | undefined): CallDoc | undefined => raw as unknown as CallDoc | undefined;

function end(call: CallDoc, reason: EndReason, now: number): CallDoc {
  return {
    ...call,
    status: "ENDED",
    endReason: reason,
    endedAtEpochMillis: now,
    revision: call.revision + 1,
  };
}

/** Writes `next` and frees both accounts when the call is over. Caller has already read both busy docs. */
function save(tx: Tx, next: CallDoc): void {
  tx.set(callPath(next.callId), next as unknown as Record<string, unknown>);
  if (next.status === "ENDED") {
    for (const account of next.participants) tx.set(busyPath(account), { callId: null });
    // Saved with the end itself, so a failed or interrupted room close is retried by the sweep.
    tx.set(cleanupPath(next.callId), { callId: next.callId, roomName: next.roomName, pending: true });
  }
}

async function load(tx: Tx, callId: string, actor: string): Promise<CallDoc> {
  // Unknown call and someone else's call look the same (C11).
  const call = asCall(await tx.get(callPath(callId)));
  if (!call || !call.participants.includes(actor)) throw forbidden();
  return call;
}

/** Lazily ends a ringing call whose time is up, so a missed call never depends on a scheduler. */
function expireRing(call: CallDoc, now: number): CallDoc {
  return call.status === "RINGING" && now >= call.ringExpiresAtEpochMillis ? end(call, "MISSED", now) : call;
}

export async function createCall(
  deps: CallDeps,
  actor: string,
  input: {
    requestId: unknown;
    calleeAccountId: unknown;
    mediaType: unknown;
    context?: CallContext | null;
    /** Looked up by the server, never taken from the client. */
    callerDisplayName?: string | null;
    calleeDisplayName?: string | null;
  },
): Promise<CallDoc> {
  const { requestId, calleeAccountId, mediaType } = input;
  if (!validId(requestId) || !validId(calleeAccountId) || (mediaType !== "AUDIO" && mediaType !== "VIDEO")) {
    throw forbidden("Invalid call request");
  }
  if (calleeAccountId === actor) throw forbidden("Cannot call yourself");
  const context = sanitizeContext(input.context);
  const now = deps.now();

  const decision = await deps.checkPolicy(actor, calleeAccountId, context, now);
  requireOk(decision, mediaType);

  return deps.store.run(async (tx) => {
    const key = requestPath(actor, requestId);
    const print = fingerprint(calleeAccountId, mediaType, context);
    const prior = await tx.get(key);
    if (prior) {
      if (prior.fingerprint !== print) throw conflict("requestId reused for a different request");
      const existing = asCall(await tx.get(callPath(prior.callId as string)));
      if (existing) return existing;
    }
    const callerBusy = (await tx.get(busyPath(actor)))?.callId as string | null | undefined;
    const calleeBusy = (await tx.get(busyPath(calleeAccountId)))?.callId as string | null | undefined;
    // A stale busy pointer (ring never swept) must not block anyone.
    const live = async (id: string | null | undefined) => {
      if (!id) return false;
      const c = asCall(await tx.get(callPath(id)));
      return !!c && isRunning(expireRing(c, now)) === true;
    };
    if (await live(callerBusy)) throw busy();
    const calleeIsBusy = await live(calleeBusy);

    const callId = deps.newId();
    const base: CallDoc = {
      callId,
      callerAccountId: actor,
      calleeAccountId,
      participants: [actor, calleeAccountId],
      mediaType,
      context,
      status: "RINGING",
      endReason: null,
      createdAtEpochMillis: now,
      connectedAtEpochMillis: null,
      endedAtEpochMillis: null,
      ringExpiresAtEpochMillis: now + RING_TIMEOUT_MS,
      revision: 1,
      mediaUp: { caller: false, callee: false },
      roomName: `call-${callId}`,
      policyId: decision.policyId,
      // Left out when unknown: Firestore rejects undefined fields.
      ...(input.callerDisplayName ? { callerDisplayName: input.callerDisplayName } : {}),
      ...(input.calleeDisplayName ? { calleeDisplayName: input.calleeDisplayName } : {}),
    };
    const call = calleeIsBusy ? end(base, "BUSY", now) : base;
    tx.set(key, { callId, fingerprint: print });
    tx.set(callPath(callId), call as unknown as Record<string, unknown>);
    if (!calleeIsBusy) {
      tx.set(busyPath(actor), { callId });
      tx.set(busyPath(calleeAccountId), { callId });
    }
    return call;
  });
}

function sanitizeContext(raw: CallContext | null | undefined): CallContext | null {
  if (!raw) return null;
  const out: CallContext = {};
  for (const k of ["channelId", "profileId", "engagementId"] as const) {
    const v = raw[k];
    if (v == null) continue;
    if (!validId(v)) throw forbidden("Invalid call context");
    out[k] = v;
  }
  return Object.keys(out).length ? out : null;
}

export async function acceptCall(deps: CallDeps, actor: string, callId: unknown): Promise<CallDoc> {
  if (!validId(callId)) throw forbidden();
  const now = deps.now();
  const current = await deps.store.run((tx) => load(tx, callId, actor));
  if (current.calleeAccountId !== actor) throw forbidden("Only the callee can accept");
  if (current.status === "RINGING") {
    // Permission is checked again for the callee's side of the same pair.
    const decision = await deps.checkPolicy(current.callerAccountId, actor, current.context, now);
    if (!allows(decision, current.mediaType)) {
      return deps.store.run(async (tx) => {
        const fresh = await load(tx, callId, actor);
        if (!isRunning(fresh)) return fresh;
        const ended = end(fresh, "PERMISSION_REVOKED", now);
        save(tx, ended);
        return ended;
      });
    }
  }
  const result = await deps.store.run(async (tx) => {
    const call = expireRing(await load(tx, callId, actor), now);
    if (call.status === "ENDED") {
      save(tx, call); // persist a ring that just timed out; the throw happens after the commit
      return { call, over: true };
    }
    if (call.status !== "RINGING") return { call, over: false }; // retry of an accepted call
    const next: CallDoc = { ...call, status: "CONNECTING", revision: call.revision + 1 };
    save(tx, next);
    return { call: next, over: false };
  });
  if (result.over) throw conflict("Call already ended");
  return result.call;
}

export async function endCall(deps: CallDeps, actor: string, callId: unknown): Promise<CallDoc> {
  if (!validId(callId)) throw forbidden();
  const now = deps.now();
  return deps.store.run(async (tx) => {
    const call = await load(tx, callId, actor);
    if (call.status === "ENDED") return call;
    let reason: EndReason;
    if (call.connectedAtEpochMillis != null) reason = "COMPLETED";
    else if (call.status === "RINGING" && actor === call.calleeAccountId) reason = "REJECTED";
    else reason = "CANCELLED";
    if (call.status === "RINGING" && now >= call.ringExpiresAtEpochMillis) reason = "MISSED";
    const ended = end(call, reason, now);
    save(tx, ended);
    return ended;
  });
}

/**
 * The callee turns a ringing call down. Checked and written in one transaction: if `accept` on
 * another device wins, this is a Conflict and the accepted call stays up.
 */
export async function rejectCall(deps: CallDeps, actor: string, callId: unknown): Promise<CallDoc> {
  if (!validId(callId)) throw forbidden();
  const now = deps.now();
  return deps.store.run(async (tx) => {
    const call = await load(tx, callId, actor);
    if (call.calleeAccountId !== actor) throw forbidden("Only the callee can reject");
    if (call.status === "ENDED") return call;
    if (call.status !== "RINGING") throw conflict("Only a ringing call can be rejected");
    const ended = end(call, now >= call.ringExpiresAtEpochMillis ? "MISSED" : "REJECTED", now);
    save(tx, ended);
    return ended;
  });
}

/** A side reports what its LiveKit connection is doing. IN_CALL needs both sides up. */
export async function reportMedia(
  deps: CallDeps,
  actor: string,
  callId: unknown,
  state: unknown,
): Promise<CallDoc> {
  if (!validId(callId)) throw forbidden();
  if (state !== "CONNECTED" && state !== "RECONNECTING" && state !== "FAILED") throw forbidden("Invalid media state");
  const now = deps.now();
  if (state !== "FAILED") {
    // A policy that ran out by the clock fires no trigger, so every report is also a C02 check.
    const current = await deps.store.run((tx) => load(tx, callId, actor));
    if (current.status !== "ENDED" && current.status !== "RINGING" && !(await stillAllowed(deps, current, now))) {
      return (await revokeCall(deps, callId)) ?? deps.store.run((tx) => load(tx, callId, actor));
    }
  }
  return deps.store.run(async (tx) => {
    const call = await load(tx, callId, actor);
    if (call.status === "ENDED" || call.status === "RINGING") return call;
    const side = actor === call.callerAccountId ? "caller" : "callee";
    if (state === "FAILED") {
      const ended = end(call, "FAILED", now);
      save(tx, ended);
      return ended;
    }
    const mediaUp = { ...call.mediaUp, [side]: state === "CONNECTED" };
    let next: CallDoc = { ...call, mediaUp };
    if (state === "CONNECTED" && mediaUp.caller && mediaUp.callee) {
      next = { ...next, status: "IN_CALL", connectedAtEpochMillis: call.connectedAtEpochMillis ?? now };
    } else if (state === "RECONNECTING" && call.status === "IN_CALL") {
      next = { ...next, status: "RECONNECTING" };
    }
    // The app repeats its state as a heartbeat (C02 re-check); that alone is not a new revision.
    if (next.status === call.status && call.mediaUp[side] === mediaUp[side]) return call;
    next.revision = call.revision + 1;
    save(tx, next);
    return next;
  });
}

async function stillAllowed(deps: CallDeps, call: CallDoc, now: number): Promise<boolean> {
  return allows(await deps.checkPolicy(call.callerAccountId, call.calleeAccountId, call.context, now), call.mediaType);
}

export type TokenGrant = {
  room: string;
  identity: string;
  video: boolean;
  ttlSeconds: number;
  /** How long until the policy runs out; null when it has no end. */
  expiresInMillis: number | null;
};

/**
 * Token only for a participant of a call that is accepted and still allowed by C02. A revoked or
 * expired policy ends the call right here, so a revoked person can never get a fresh token.
 */
export async function authorizeToken(deps: CallDeps, actor: string, callId: unknown): Promise<TokenGrant> {
  if (!validId(callId)) throw forbidden();
  const now = deps.now();
  const call = await deps.store.run((tx) => load(tx, callId, actor));
  if (call.status === "ENDED") throw conflict("Call already ended");
  if (call.status === "RINGING") throw conflict("Accept the call first");
  const decision = await deps.checkPolicy(call.callerAccountId, call.calleeAccountId, call.context, now);
  if (!decision.ok || !allows(decision, call.mediaType)) {
    await deps.store.run(async (tx) => {
      const fresh = await load(tx, callId, actor);
      if (isRunning(fresh)) save(tx, end(fresh, "PERMISSION_REVOKED", now));
    });
    throw decision.ok || decision.reason === "forbidden" ? forbidden("Call permission revoked") : expired();
  }
  const expiresInMillis = decision.expiresAtEpochMillis == null ? null : decision.expiresAtEpochMillis - now;
  const ttlSeconds =
    expiresInMillis == null
      ? TOKEN_TTL_SECONDS
      : Math.max(1, Math.min(TOKEN_TTL_SECONDS, Math.floor(expiresInMillis / 1000)));
  return { room: call.roomName, identity: actor, video: call.mediaType === "VIDEO", ttlSeconds, expiresInMillis };
}

/** Ends one unfinished call with PERMISSION_REVOKED. Used by the policy-change trigger. */
export async function revokeCall(deps: CallDeps, callId: string): Promise<CallDoc | undefined> {
  const now = deps.now();
  return deps.store.run(async (tx) => {
    const fresh = asCall(await tx.get(callPath(callId)));
    if (!fresh || !isRunning(fresh)) return undefined;
    const next = end(fresh, "PERMISSION_REVOKED", now);
    save(tx, next);
    return next;
  });
}

/** Ends ringing calls past their time. Used by the scheduled sweep. */
export async function sweepRinging(deps: CallDeps, ringing: CallDoc[]): Promise<number> {
  const now = deps.now();
  let count = 0;
  for (const c of ringing) {
    await deps.store.run(async (tx) => {
      const fresh = asCall(await tx.get(callPath(c.callId)));
      if (!fresh) return;
      const next = expireRing(fresh, now);
      if (next !== fresh) {
        save(tx, next);
        count++;
      }
    });
  }
  return count;
}

/** Ends accepted calls C02 no longer allows. Returns them so their rooms can be closed. */
export async function sweepRunning(deps: CallDeps, running: CallDoc[]): Promise<CallDoc[]> {
  const ended: CallDoc[] = [];
  for (const call of running) {
    if (await stillAllowed(deps, call, deps.now())) continue;
    const next = await revokeCall(deps, call.callId);
    if (next) ended.push(next);
  }
  return ended;
}

/** Client-visible fields only; mediaUp, roomName and policyId stay on the server. */
export function toSummary(call: CallDoc): Record<string, unknown> {
  return {
    callId: call.callId,
    callerAccountId: call.callerAccountId,
    calleeAccountId: call.calleeAccountId,
    mediaType: call.mediaType,
    context: call.context,
    status: call.status,
    endReason: call.endReason,
    createdAtEpochMillis: call.createdAtEpochMillis,
    connectedAtEpochMillis: call.connectedAtEpochMillis,
    endedAtEpochMillis: call.endedAtEpochMillis,
    revision: call.revision,
    ...(call.callerDisplayName ? { callerDisplayName: call.callerDisplayName } : {}),
    ...(call.calleeDisplayName ? { calleeDisplayName: call.calleeDisplayName } : {}),
  };
}
