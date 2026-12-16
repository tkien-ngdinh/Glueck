import * as assert from "node:assert/strict";
import { test } from "node:test";
import {
  RING_TIMEOUT_MS,
  acceptCall,
  authorizeToken,
  createCall,
  endCall,
  reportMedia,
  revokeCall,
  sweepRinging,
  sweepRunning,
  type CallDeps,
  type CallStore,
  type PolicyCheck,
  type PolicyResult,
} from "./callCore";
import { evaluatePolicies } from "./callStore";

function memoryStore(): CallStore & { docs: Map<string, Record<string, unknown>> } {
  const docs = new Map<string, Record<string, unknown>>();
  return {
    docs,
    run: async (fn) => {
      const writes: Array<[string, Record<string, unknown>]> = [];
      const result = await fn({
        get: async (p) => (docs.has(p) ? structuredClone(docs.get(p)) : undefined),
        set: (p, d) => void writes.push([p, structuredClone(d)]),
      });
      for (const [p, d] of writes) docs.set(p, d);
      return result;
    },
  };
}

function setup(policy: PolicyResult = { ok: true, policyId: "p1", allowedAudio: true, allowedVideo: true }) {
  let clock = 1_000_000;
  let n = 0;
  const state = { policy };
  const store = memoryStore();
  const checkPolicy: PolicyCheck = async () => state.policy;
  const deps: CallDeps = { store, checkPolicy, newId: () => `c${++n}`, now: () => clock };
  return { deps, state, store, tick: (ms: number) => (clock += ms) };
}

const req = (requestId = "r1", callee = "bob", media: "AUDIO" | "VIDEO" = "VIDEO") => ({
  requestId,
  calleeAccountId: callee,
  mediaType: media,
});

test("create rings, accept connects, both media up is IN_CALL, hang up is COMPLETED", async () => {
  const { deps, tick } = setup();
  const call = await createCall(deps, "alice", req());
  assert.equal(call.status, "RINGING");
  await assert.rejects(authorizeToken(deps, "alice", call.callId), { contractError: "Conflict" });
  await assert.rejects(acceptCall(deps, "alice", call.callId), { contractError: "Forbidden" });

  const accepted = await acceptCall(deps, "bob", call.callId);
  assert.equal(accepted.status, "CONNECTING");
  assert.deepEqual(await authorizeToken(deps, "alice", call.callId), {
    room: "call-c1",
    identity: "alice",
    video: true,
    ttlSeconds: 600,
    expiresInMillis: null,
  });

  assert.equal((await reportMedia(deps, "alice", call.callId, "CONNECTED")).status, "CONNECTING");
  tick(5000);
  const live = await reportMedia(deps, "bob", call.callId, "CONNECTED");
  assert.equal(live.status, "IN_CALL");
  assert.equal(live.connectedAtEpochMillis, 1_005_000);

  assert.equal((await reportMedia(deps, "bob", call.callId, "RECONNECTING")).status, "RECONNECTING");
  assert.equal((await reportMedia(deps, "bob", call.callId, "CONNECTED")).status, "IN_CALL");

  tick(60_000);
  const ended = await endCall(deps, "alice", call.callId);
  assert.equal(ended.endReason, "COMPLETED");
  assert.equal(ended.endedAtEpochMillis! - ended.connectedAtEpochMillis!, 60_000);
  assert.equal((await endCall(deps, "bob", call.callId)).revision, ended.revision);
});

test("caller cancels, callee rejects, ring times out", async () => {
  const { deps, tick } = setup();
  const a = await createCall(deps, "alice", req("r1"));
  assert.equal((await endCall(deps, "alice", a.callId)).endReason, "CANCELLED");
  const b = await createCall(deps, "alice", req("r2"));
  assert.equal((await endCall(deps, "bob", b.callId)).endReason, "REJECTED");
  const c = await createCall(deps, "alice", req("r3"));
  tick(RING_TIMEOUT_MS + 1);
  await assert.rejects(acceptCall(deps, "bob", c.callId), { contractError: "Conflict" });
  const missed = await sweepRinging(deps, [c]);
  assert.equal(missed, 0, "accept already stored MISSED");
  assert.equal((await endCall(deps, "alice", c.callId)).endReason, "MISSED");
});

test("sweep ends an unanswered ring as MISSED and frees both accounts", async () => {
  const { deps, tick } = setup();
  const c = await createCall(deps, "alice", req());
  tick(RING_TIMEOUT_MS);
  assert.equal(await sweepRinging(deps, [c]), 1);
  assert.equal((await createCall(deps, "alice", req("r2"))).status, "RINGING");
});

test("requestId: same request returns the same call, another request is Conflict", async () => {
  const { deps } = setup();
  const first = await createCall(deps, "alice", req());
  assert.equal((await createCall(deps, "alice", req())).callId, first.callId);
  await assert.rejects(createCall(deps, "alice", req("r1", "carol")), { contractError: "Conflict" });
  await endCall(deps, "alice", first.callId);
  assert.equal((await createCall(deps, "alice", req())).callId, first.callId, "retry after end returns the old call");
});

test("busy: caller with a call gets Busy, busy callee gets an ended BUSY call", async () => {
  const { deps } = setup();
  await createCall(deps, "alice", req("r1", "bob"));
  await assert.rejects(createCall(deps, "alice", req("r2", "carol")), { contractError: "Busy" });
  const toBusy = await createCall(deps, "carol", req("r3", "bob"));
  assert.equal(toBusy.status, "ENDED");
  assert.equal(toBusy.endReason, "BUSY");
  // Crossed calls: the second one finds both busy.
  await assert.rejects(createCall(deps, "bob", req("r4", "alice")), { contractError: "Busy" });
});

test("C02 denial: no call is created; wrong media type is Forbidden; expired is Expired", async () => {
  const { deps, state, store } = setup({ ok: false, reason: "forbidden" });
  await assert.rejects(createCall(deps, "alice", req()), { contractError: "Forbidden" });
  assert.equal(store.docs.size, 0);
  state.policy = { ok: false, reason: "expired" };
  await assert.rejects(createCall(deps, "alice", req()), { contractError: "Expired" });
  state.policy = { ok: true, policyId: "p", allowedAudio: true, allowedVideo: false };
  await assert.rejects(createCall(deps, "alice", req("r1", "bob", "VIDEO")), { contractError: "Forbidden" });
  assert.equal((await createCall(deps, "alice", req("r2", "bob", "AUDIO"))).status, "RINGING");
});

test("strangers and unknown ids get Forbidden; invalid input is refused", async () => {
  const { deps } = setup();
  const call = await createCall(deps, "alice", req());
  await assert.rejects(endCall(deps, "mallory", call.callId), { contractError: "Forbidden" });
  await assert.rejects(acceptCall(deps, "bob", "nope"), { contractError: "Forbidden" });
  await assert.rejects(authorizeToken(deps, "mallory", call.callId), { contractError: "Forbidden" });
  await assert.rejects(createCall(deps, "alice", req("r9", "alice")), { contractError: "Forbidden" });
  await assert.rejects(createCall(deps, "alice", { ...req("r9"), mediaType: "FAX" }), { contractError: "Forbidden" });
  await assert.rejects(createCall(deps, "alice", req("a/b")), { contractError: "Forbidden" });
});

test("revocation: token is refused and the call ends PERMISSION_REVOKED", async () => {
  const { deps, state } = setup();
  const call = await createCall(deps, "alice", req());
  await acceptCall(deps, "bob", call.callId);
  state.policy = { ok: false, reason: "forbidden" };
  await assert.rejects(authorizeToken(deps, "bob", call.callId), { contractError: "Forbidden" });
  const after = await endCall(deps, "alice", call.callId);
  assert.equal(after.status, "ENDED");
  assert.equal(after.endReason, "PERMISSION_REVOKED");
  await assert.rejects(authorizeToken(deps, "bob", call.callId), { contractError: "Conflict" });
});

test("revocation while ringing: accept ends the call instead of connecting", async () => {
  const { deps, state } = setup();
  const call = await createCall(deps, "alice", req());
  state.policy = { ok: false, reason: "expired" };
  const result = await acceptCall(deps, "bob", call.callId);
  assert.equal(result.endReason, "PERMISSION_REVOKED");
});

test("revokeCall ends a running call once and frees both accounts", async () => {
  const { deps } = setup();
  const call = await createCall(deps, "alice", req());
  await acceptCall(deps, "bob", call.callId);
  assert.equal((await revokeCall(deps, call.callId))?.endReason, "PERMISSION_REVOKED");
  assert.equal(await revokeCall(deps, call.callId), undefined);
  assert.equal((await createCall(deps, "alice", req("r2"))).status, "RINGING");
});

test("media FAILED ends the call; media reports before accept change nothing", async () => {
  const { deps } = setup();
  const call = await createCall(deps, "alice", req());
  assert.equal((await reportMedia(deps, "alice", call.callId, "CONNECTED")).status, "RINGING");
  await acceptCall(deps, "bob", call.callId);
  assert.equal((await reportMedia(deps, "alice", call.callId, "FAILED")).endReason, "FAILED");
});

test("evaluatePolicies mirrors the app: revoked, future, expired, initiate and media flags", () => {
  const now = 1000;
  const doc = (id: string, data: Record<string, unknown>) => ({ id, data });
  assert.deepEqual(evaluatePolicies([], null, now), { ok: false, reason: "forbidden" });
  assert.deepEqual(evaluatePolicies([doc("a", { isRevoked: true })], null, now), { ok: false, reason: "forbidden" });
  assert.deepEqual(evaluatePolicies([doc("a", { effectiveFrom: 2000 })], null, now), { ok: false, reason: "forbidden" });
  assert.deepEqual(evaluatePolicies([doc("a", { expiresAt: 1000 })], null, now), { ok: false, reason: "expired" });
  assert.deepEqual(evaluatePolicies([doc("a", { canInitiate: false })], null, now), { ok: false, reason: "forbidden" });
  assert.deepEqual(evaluatePolicies([doc("a", { allowedAudio: false, allowedVideo: false })], null, now), { ok: false, reason: "forbidden" });
  assert.deepEqual(evaluatePolicies([doc("a", { expiresAt: 10 }), doc("b", { allowedVideo: false })], null, now), {
    ok: true, policyId: "b", allowedAudio: true, allowedVideo: false, expiresAtEpochMillis: null,
  });
  assert.deepEqual(evaluatePolicies([doc("a", { profileId: "p1" })], { profileId: "p2" }, now), { ok: false, reason: "forbidden" });
  assert.deepEqual(evaluatePolicies([doc("a", { engagementId: "e1" })], { engagementId: "e2" }, now), { ok: false, reason: "forbidden" });
});

test("expiry: token TTL stops at the policy end, and a later report or sweep ends the call", async () => {
  const { deps, state } = setup({ ok: true, policyId: "p", allowedAudio: true, allowedVideo: true, expiresAtEpochMillis: 1_090_000 });
  const call = await createCall(deps, "alice", req());
  await acceptCall(deps, "bob", call.callId);
  const grant = await authorizeToken(deps, "bob", call.callId);
  assert.equal(grant.ttlSeconds, 90);
  assert.equal(grant.expiresInMillis, 90_000);
  assert.deepEqual(await sweepRunning(deps, [call]), []);
  state.policy = { ok: false, reason: "expired" };
  assert.equal((await reportMedia(deps, "bob", call.callId, "CONNECTED")).endReason, "PERMISSION_REVOKED");

  state.policy = { ok: true, policyId: "p", allowedAudio: true, allowedVideo: true };
  const next = await createCall(deps, "alice", req("r2"));
  await acceptCall(deps, "bob", next.callId);
  state.policy = { ok: false, reason: "expired" };
  const [swept] = await sweepRunning(deps, [next]);
  assert.equal(swept.endReason, "PERMISSION_REVOKED");
});

test("accept checks the media type: video turned off while ringing ends the call", async () => {
  const { deps, state } = setup();
  const call = await createCall(deps, "alice", req());
  state.policy = { ok: true, policyId: "p", allowedAudio: true, allowedVideo: false };
  assert.equal((await acceptCall(deps, "bob", call.callId)).endReason, "PERMISSION_REVOKED");
});
