/**
 * `/calls/*` routes of the Render server (#112): auth, error mapping, C02, idempotency, T02b push,
 * LiveKit token and room close. Runs the real standalone HTTP server with an in-memory call store.
 */

import * as assert from "node:assert/strict";
import type { AddressInfo } from "node:net";
import { describe, it } from "node:test";
import { createStandalonePushServer } from "../g4_push/standaloneServer";
import type { CallDeps, CallDoc, CallStore, PolicyCheck, PolicyResult } from "./callCore";
import { authDisplayName, createCallRoutes, incomingCallNotifier, sweepCalls, type CallLists, type CallRouteDeps } from "./callRoutes";
import type { PushDispatchDeps, SanitizedFcmDataPayload } from "../g4_push/pushCore";
import { closeRoom, type LiveKitConfig } from "./livekitAdmin";

const TOKENS: Record<string, string> = { "tok-alice": "alice", "tok-bob": "bob", "tok-eve": "eve" };
const LIVEKIT: LiveKitConfig = { url: "wss://livekit.example.invalid", apiKey: "key", apiSecret: "secret-secret-secret" };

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

function setup(options: { livekit?: LiveKitConfig | null; policy?: PolicyResult } = {}) {
  let clock = 1_000_000;
  let n = 0;
  const state = {
    policy: options.policy ?? ({ ok: true, policyId: "p1", allowedAudio: true, allowedVideo: true } as PolicyResult),
  };
  const checkPolicy: PolicyCheck = async () => state.policy;
  const store = memoryStore();
  const calls: CallDeps = { store, checkPolicy, newId: () => `c${++n}`, now: () => clock };
  const rung: string[] = [];
  const closed: string[] = [];
  const deps: CallRouteDeps = {
    calls,
    livekit: () => (options.livekit === undefined ? LIVEKIT : options.livekit),
    closeRoom: async (_cfg, room) => (closed.push(room), true),
    notifyIncoming: async (call: CallDoc) => void rung.push(call.callId),
    displayName: async (uid) => (uid === "alice" ? "Alice" : null),
  };
  const server = createStandalonePushServer(undefined, {
    extraRoutes: createCallRoutes(deps),
    verifyIdToken: async (token) => {
      const uid = TOKENS[token];
      if (!uid) throw new Error("auth/invalid");
      return { uid };
    },
  });
  const inCollection = (...statuses: string[]) => async () =>
    [...store.docs].filter(([path, d]) => path.startsWith("calls/") && statuses.includes(d.status as string)).map(([, d]) => d as unknown as CallDoc);
  const lists: CallLists = {
    ringing: inCollection("RINGING"),
    running: inCollection("CONNECTING", "IN_CALL", "RECONNECTING"),
    cleanup: async () =>
      [...store.docs]
        .filter(([path, d]) => path.startsWith("call_cleanup/") && d.pending === true)
        .map(([, d]) => d as unknown as { callId: string; roomName: string }),
  };
  return { server, state, rung, closed, deps, lists, tick: (ms: number) => (clock += ms) };
}

async function withServer(
  server: ReturnType<typeof createStandalonePushServer>,
  run: (post: (path: string, as: string | null, body?: unknown) => Promise<{ status: number; json: any }>) => Promise<void>,
): Promise<void> {
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  const post = async (path: string, as: string | null, body: unknown = {}) => {
    const res = await fetch(`${base}${path}`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...(as ? { Authorization: `Bearer tok-${as}` } : {}) },
      body: JSON.stringify(body),
    });
    return { status: res.status, json: await res.json() };
  };
  try {
    await run(post);
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
}

const start = (requestId = "r1", callee = "bob", mediaType = "VIDEO") => ({ requestId, calleeAccountId: callee, mediaType });

describe("C11 /calls/* on the Render server", () => {
  it("saves the names it looked up with the call and ignores names sent by the client", async () => {
    const { server } = setup();
    await withServer(server, async (post) => {
      const res = await post("/calls/start", "alice", { ...start(), calleeDisplayName: "Forged" });
      assert.equal(res.json.call.callerDisplayName, "Alice");
      assert.equal("calleeDisplayName" in res.json.call, false);
    });
  });

  it("takes a name from Firebase Auth without ever exposing the email", async () => {
    const users: Record<string, { displayName?: string; email?: string }> = {
      named: { displayName: " Thu Hà ", email: "ha@example.test" },
      unnamed: { email: "thu.ha@example.test" },
      empty: {},
    };
    const nameOf = authDisplayName(async (uid) => {
      if (!users[uid]) throw new Error("auth/user-not-found");
      return users[uid];
    });
    assert.equal(await nameOf("named"), "Thu Hà");
    assert.equal(await nameOf("unnamed"), "thu.ha");
    assert.equal(await nameOf("empty"), null);
    assert.equal(await nameOf("ghost"), null);
    assert.equal(await nameOf(undefined), null);
  });

  it("rejects a request without a valid Firebase ID token", async () => {
    const { server, rung } = setup();
    await withServer(server, async (post) => {
      assert.equal((await post("/calls/start", null, start())).status, 401);
      assert.equal((await post("/calls/start", "mallory", start())).status, 401);
      assert.deepEqual(rung, []);
    });
  });

  it("start rings the callee once and a retried request returns the same call", async () => {
    const { server, rung } = setup();
    await withServer(server, async (post) => {
      const first = await post("/calls/start", "alice", start());
      assert.equal(first.status, 200);
      assert.equal(first.json.ok, true);
      assert.equal(first.json.call.status, "RINGING");
      assert.equal(first.json.call.callerAccountId, "alice");
      assert.equal("roomName" in first.json.call, false, "server-only fields stay on the server");

      const retry = await post("/calls/start", "alice", start());
      assert.equal(retry.json.call.callId, first.json.call.callId);
      assert.deepEqual(rung, [first.json.call.callId, first.json.call.callId]);

      const reused = await post("/calls/start", "alice", start("r1", "bob", "AUDIO"));
      assert.equal(reused.status, 409);
      assert.equal(reused.json.contractError, "Conflict");
    });
  });

  it("maps C02 and busy failures to the contract errors the app rebuilds", async () => {
    const { server, state, rung } = setup();
    await withServer(server, async (post) => {
      state.policy = { ok: false, reason: "forbidden" };
      const denied = await post("/calls/start", "alice", start());
      assert.equal(denied.status, 403);
      assert.equal(denied.json.contractError, "Forbidden");

      state.policy = { ok: false, reason: "expired" };
      const expired = await post("/calls/start", "alice", start("r2"));
      assert.equal(expired.status, 412);
      assert.equal(expired.json.contractError, "Expired");

      state.policy = { ok: true, policyId: "p1", allowedAudio: true, allowedVideo: false };
      const noVideo = await post("/calls/start", "alice", start("r3", "bob", "VIDEO"));
      assert.equal(noVideo.json.contractError, "Forbidden");

      state.policy = { ok: true, policyId: "p1", allowedAudio: true, allowedVideo: true };
      assert.equal((await post("/calls/start", "alice", start("r4"))).status, 200);
      const busy = await post("/calls/start", "alice", start("r5", "eve"));
      assert.equal(busy.status, 429);
      assert.equal(busy.json.contractError, "Busy");
      assert.equal(rung.length, 1, "refused calls never ring");
    });
  });

  it("a callee who is already in a call gets BUSY and nobody is rung", async () => {
    const { server, rung, closed } = setup();
    await withServer(server, async (post) => {
      await post("/calls/start", "alice", start("r1", "bob"));
      const second = await post("/calls/start", "eve", start("r2", "bob"));
      assert.equal(second.status, 200);
      assert.equal(second.json.call.status, "ENDED");
      assert.equal(second.json.call.endReason, "BUSY");
      assert.equal(rung.length, 1);
      assert.equal(closed.length, 1, "the room of a call that ended at once is closed");
    });
  });

  it("only the callee accepts, and the token needs an accepted call", async () => {
    const { server } = setup();
    await withServer(server, async (post) => {
      const { json } = await post("/calls/start", "alice", start());
      const callId = json.call.callId;

      assert.equal((await post("/calls/accept", "alice", { callId })).json.contractError, "Forbidden");
      assert.equal((await post("/calls/accept", "eve", { callId })).json.contractError, "Forbidden");
      assert.equal((await post("/calls/token", "bob", { callId })).json.contractError, "Conflict");

      const accepted = await post("/calls/accept", "bob", { callId });
      assert.equal(accepted.json.call.status, "CONNECTING");

      const token = await post("/calls/token", "bob", { callId });
      assert.equal(token.status, 200);
      assert.equal(token.json.url, LIVEKIT.url);
      assert.equal(token.json.token.split(".").length, 3, "a signed LiveKit JWT");
      assert.equal((await post("/calls/token", "eve", { callId })).json.contractError, "Forbidden");
    });
  });

  it("the token route is NotFound when LiveKit is not configured", async () => {
    const { server } = setup({ livekit: null });
    await withServer(server, async (post) => {
      const { json } = await post("/calls/start", "alice", start());
      await post("/calls/accept", "bob", { callId: json.call.callId });
      const token = await post("/calls/token", "bob", { callId: json.call.callId });
      assert.equal(token.status, 404);
      assert.equal(token.json.contractError, "NotFound");
    });
  });

  it("reject: only the callee, only while ringing, ends REJECTED and closes the room", async () => {
    const { server, closed } = setup();
    await withServer(server, async (post) => {
      const { json } = await post("/calls/start", "alice", start());
      const callId = json.call.callId;

      assert.equal((await post("/calls/reject", "alice", { callId })).json.contractError, "Forbidden");
      assert.equal((await post("/calls/reject", "eve", { callId })).json.contractError, "Forbidden");
      assert.deepEqual(closed, []);

      const rejected = await post("/calls/reject", "bob", { callId });
      assert.equal(rejected.status, 200);
      assert.equal(rejected.json.call.status, "ENDED");
      assert.equal(rejected.json.call.endReason, "REJECTED");
      assert.deepEqual(closed, [`call-${callId}`]);

      // A retry returns the finished call unchanged.
      assert.equal((await post("/calls/reject", "bob", { callId })).json.call.endReason, "REJECTED");
    });
  });

  it("reject never hangs up a call that was already accepted", async () => {
    const { server } = setup();
    await withServer(server, async (post) => {
      const { json } = await post("/calls/start", "alice", start());
      await post("/calls/accept", "bob", { callId: json.call.callId });
      const late = await post("/calls/reject", "bob", { callId: json.call.callId });
      assert.equal(late.status, 409);
      assert.equal(late.json.contractError, "Conflict");
    });
  });

  it("end: the caller cancels a ring and either side completes a connected call", async () => {
    const { server, closed } = setup();
    await withServer(server, async (post) => {
      const ring = (await post("/calls/start", "alice", start("r1"))).json.call.callId;
      const cancelled = await post("/calls/end", "alice", { callId: ring });
      assert.equal(cancelled.json.call.endReason, "CANCELLED");

      const live = (await post("/calls/start", "alice", start("r2"))).json.call.callId;
      await post("/calls/accept", "bob", { callId: live });
      await post("/calls/media", "alice", { callId: live, state: "CONNECTED" });
      const up = await post("/calls/media", "bob", { callId: live, state: "CONNECTED" });
      assert.equal(up.json.call.status, "IN_CALL");

      const done = await post("/calls/end", "bob", { callId: live });
      assert.equal(done.json.call.endReason, "COMPLETED");
      assert.equal(closed.length, 2);
      assert.equal((await post("/calls/end", "eve", { callId: live })).json.contractError, "Forbidden");
    });
  });

  it("a revoked C02 policy ends the call on the next media report and closes the room", async () => {
    const { server, state, closed } = setup();
    await withServer(server, async (post) => {
      const callId = (await post("/calls/start", "alice", start())).json.call.callId;
      await post("/calls/accept", "bob", { callId });
      state.policy = { ok: false, reason: "forbidden" };
      const report = await post("/calls/media", "alice", { callId, state: "CONNECTED" });
      assert.equal(report.json.call.status, "ENDED");
      assert.equal(report.json.call.endReason, "PERMISSION_REVOKED");
      assert.deepEqual(closed, [`call-${callId}`]);
      assert.equal((await post("/calls/token", "alice", { callId })).json.contractError, "Conflict");
    });
  });

  it("an unanswered ring turns MISSED when the callee tries to accept it late", async () => {
    const { server, tick } = setup();
    await withServer(server, async (post) => {
      const callId = (await post("/calls/start", "alice", start())).json.call.callId;
      tick(60_000);
      const late = await post("/calls/accept", "bob", { callId });
      assert.equal(late.status, 409);
      assert.equal(late.json.contractError, "Conflict");
      assert.equal((await post("/calls/end", "alice", { callId })).json.call.endReason, "MISSED");
    });
  });

  it("malformed input never reaches the state machine and unknown routes stay 404", async () => {
    const { server, rung } = setup();
    await withServer(server, async (post) => {
      assert.equal((await post("/calls/start", "alice", {})).json.contractError, "Forbidden");
      assert.equal((await post("/calls/start", "alice", start("r1", "alice"))).json.contractError, "Forbidden");
      assert.equal((await post("/calls/accept", "bob", { callId: "../x" })).json.contractError, "Forbidden");
      assert.equal((await post("/calls/accept", "bob", { callId: "missing" })).json.contractError, "Forbidden");
      assert.equal((await post("/calls/media", "bob", { callId: "c1", state: "NOPE" })).status, 403);
      assert.equal((await post("/calls/nope", "alice")).status, 404);
      assert.deepEqual(rung, []);
    });
  });
});

describe("T02b CALL_INCOMING from /calls/start", () => {
  const call = (context: CallDoc["context"] = { profileId: "profile-1" }): CallDoc => ({
    callId: "c1", callerAccountId: "alice", calleeAccountId: "bob", participants: ["alice", "bob"], mediaType: "VIDEO",
    context, status: "RINGING", endReason: null, createdAtEpochMillis: 1_000_000, connectedAtEpochMillis: null,
    endedAtEpochMillis: null, ringExpiresAtEpochMillis: 1_045_000, revision: 1, mediaUp: { caller: false, callee: false },
    roomName: "call-c1", policyId: "p1",
  });

  function push(allowed: boolean) {
    const sent: Array<{ tokens: string[]; data: SanitizedFcmDataPayload }> = [];
    const deps: PushDispatchDeps = {
      store: {
        getProfileOwner: async () => "alice",
        getProfileGrant: async () => null,
        getCallPolicies: async () => allowed
          ? [{ id: "p1", callerAccountId: "alice", calleeAccountId: "bob", profileId: "profile-1", engagementId: null, isRevoked: false, effectiveFromMs: 0, expiresAtMs: null, canInitiate: true, allowedAudio: true, allowedVideo: true }]
          : [],
        getCall: async () => null,
        hasThresholdBreach: async () => false,
        getDeviceTokens: async () => [{ tokenId: "t1", token: "fcm_token_valid_device_001" }],
        deleteDeviceTokens: async () => undefined,
        claimPushInboxDelivery: async () => "CLAIMED",
        markPushInboxDelivery: async () => undefined,
      },
      transport: {
        sendDataMulticast: async (tokens, data) => {
          sent.push({ tokens, data: data as unknown as SanitizedFcmDataPayload });
          return { successCount: tokens.length, failureCount: 0, invalidTokens: [] };
        },
      },
      now: () => 1_000_000,
    };
    return { deps, sent };
  }

  it("sends a data-only push to the callee, stamped with the caller as sender", async () => {
    const { deps, sent } = push(true);
    await incomingCallNotifier(() => deps)(call());
    assert.equal(sent.length, 1);
    assert.equal(sent[0].data.eventType, "CALL_INCOMING");
    assert.equal(sent[0].data.targetRouteId, "c1");
    assert.equal(sent[0].data.senderAccountId, "alice");
    assert.equal(sent[0].data.recipientAccountId, "bob");
    assert.equal(sent[0].data.profileId, "profile-1");
  });

  it("sends nothing when C02 no longer lets the caller ring the callee, and never throws", async () => {
    const { deps, sent } = push(false);
    await incomingCallNotifier(() => deps)(call());
    assert.equal(sent.length, 0);
    await incomingCallNotifier(() => { throw new Error("push store down"); })(call());
  });
});

describe("C11 sweep on the Render server", () => {
  it("ends unanswered rings as MISSED and closes their rooms", async () => {
    const { server, deps, lists, closed, tick } = setup();
    await withServer(server, async (post) => {
      const callId = (await post("/calls/start", "alice", start())).json.call.callId;
      assert.equal(await sweepCalls(deps, lists), 0, "a fresh ring is left alone");
      tick(60_000);
      assert.equal(await sweepCalls(deps, lists), 1);
      assert.deepEqual(closed, [`call-${callId}`]);
      assert.equal(await sweepCalls(deps, lists), 0, "nothing left to sweep");
      assert.deepEqual(closed, [`call-${callId}`], "a closed room is not closed again by the sweep");
      assert.equal((await post("/calls/end", "alice", { callId })).json.call.endReason, "MISSED");
    });
  });

  it("ends a running call C02 no longer allows, even if nobody touches it", async () => {
    const { server, state, deps, lists, closed } = setup();
    await withServer(server, async (post) => {
      const callId = (await post("/calls/start", "alice", start())).json.call.callId;
      await post("/calls/accept", "bob", { callId });
      assert.equal(await sweepCalls(deps, lists), 0, "still allowed");
      state.policy = { ok: false, reason: "forbidden" };
      assert.equal(await sweepCalls(deps, lists), 1);
      assert.deepEqual(closed, [`call-${callId}`]);
      assert.equal((await post("/calls/end", "bob", { callId })).json.call.endReason, "PERMISSION_REVOKED");
    });
  });

  it("retries a room that could not be closed until LiveKit confirms", async () => {
    const { server, state, deps, lists } = setup();
    const attempts: string[] = [];
    let livekitUp = false;
    deps.closeRoom = async (_cfg, room) => (attempts.push(room), livekitUp);
    await withServer(server, async (post) => {
      const callId = (await post("/calls/start", "alice", start())).json.call.callId;
      await post("/calls/accept", "bob", { callId });
      state.policy = { ok: false, reason: "forbidden" };
      assert.equal(await sweepCalls(deps, lists), 1);
      assert.equal(attempts.length, 1);
      assert.equal(await sweepCalls(deps, lists), 0);
      assert.equal(attempts.length, 2, "tried again while LiveKit is down");
      livekitUp = true;
      await sweepCalls(deps, lists);
      await sweepCalls(deps, lists);
      assert.equal(attempts.length, 3, "nothing left once the room is closed");
    });
  });
});

describe("C11 reject racing accept", () => {
  it("answers Conflict and keeps the call when accept commits first", async () => {
    const { server, deps } = setup();
    await withServer(server, async (post) => {
      const callId = (await post("/calls/start", "alice", start())).json.call.callId;
      // The other device's accept lands just before the reject's first transaction.
      const run = deps.calls.store.run;
      let racing = true;
      deps.calls.store.run = async (fn) => {
        if (racing) {
          racing = false;
          assert.equal((await post("/calls/accept", "bob", { callId })).status, 200);
        }
        return run(fn);
      };
      const rejected = await post("/calls/reject", "bob", { callId });
      assert.equal(rejected.status, 409);
      assert.equal(rejected.json.contractError, "Conflict");
      assert.equal((await post("/calls/token", "bob", { callId })).status, 200);
    });
  });
});

describe("C11 media heartbeat", () => {
  it("re-checks C02 without bumping the revision while nothing changes", async () => {
    const { server } = setup();
    await withServer(server, async (post) => {
      const callId = (await post("/calls/start", "alice", start())).json.call.callId;
      await post("/calls/accept", "bob", { callId });
      await post("/calls/media", "alice", { callId, state: "CONNECTED" });
      const up = await post("/calls/media", "bob", { callId, state: "CONNECTED" });
      const beat = await post("/calls/media", "alice", { callId, state: "CONNECTED" });
      assert.equal(beat.json.call.status, "IN_CALL");
      assert.equal(beat.json.call.revision, up.json.call.revision);
    });
  });
});

describe("LiveKit DeleteRoom", () => {
  it("asks with the roomCreate grant and treats a missing room as closed", async () => {
    const seen: Array<{ url: string; grant: unknown; body: string }> = [];
    let status = 200;
    const fetchImpl = (async (url: string, init: RequestInit) => {
      const jwt = (init.headers as Record<string, string>).Authorization.split(" ")[1];
      const claims = JSON.parse(Buffer.from(jwt.split(".")[1], "base64url").toString());
      seen.push({ url, grant: claims.video, body: String(init.body) });
      return new Response("{}", { status });
    }) as typeof fetch;
    const cfg = { url: "wss://lk.example", apiKey: "k", apiSecret: "s" };

    assert.equal(await closeRoom(cfg, "call-1", fetchImpl), true);
    assert.deepEqual(seen[0], {
      url: "https://lk.example/twirp/livekit.RoomService/DeleteRoom",
      grant: { roomCreate: true },
      body: JSON.stringify({ room: "call-1" }),
    });
    status = 404;
    assert.equal(await closeRoom(cfg, "call-1", fetchImpl), true);
    status = 401;
    assert.equal(await closeRoom(cfg, "call-1", fetchImpl), false);
  });
});
