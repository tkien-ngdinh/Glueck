/** `/help/*` routes (C18, #112) on the real standalone server with an in-memory store. */

import * as assert from "node:assert/strict";
import type { AddressInfo } from "node:net";
import { describe, it } from "node:test";
import { evaluatePolicies } from "../g1_rtc/callStore";
import { createStandalonePushServer } from "../g4_push/standaloneServer";
import { canSendHelp, type PushDispatchDeps } from "../g4_push/pushCore";
import type { HelpEvent, HelpStore } from "./helpCore";
import { createHelpRoutes, sweepHelpEvents, type HelpRouteDeps } from "./helpRoutes";

function setup() {
  const docs = new Map<string, Record<string, unknown>>();
  /** `requester>helper` pairs C02 no longer allows. */
  const revoked = new Set<string>();
  /** `requester>helper` pairs whose only CallPolicy belongs to the named profile. */
  const policyProfile = new Map<string, string>();
  /** Accounts that may read profile-1 but not change it. */
  const readOnly = new Set<string>();
  const delivered = new Set<string>();
  const sent: Array<{ eventId: string; to: string }> = [];
  const state = { pushUp: true };
  const clock = 1_000_000;

  // Transactions are serialised, like Firestore makes conflicting ones.
  let queue: Promise<unknown> = Promise.resolve();
  const store: HelpStore = {
    run: (fn) => {
      const next = queue.then(async () => {
        const writes: Array<[string, Record<string, unknown>]> = [];
        const result = await fn({
          get: async (p) => (docs.has(p) ? structuredClone(docs.get(p)) : undefined),
          set: (p, d) => void writes.push([p, structuredClone(d)]),
          canUseProfile: async (uid, profileId, nowMs) =>
            uid !== "eve" && canSendHelp(push.store, uid, profileId, nowMs),
          checkPolicy: async (caller, callee, context, nowMs) => {
            const pair = `${caller}>${callee}`;
            const data = { profileId: policyProfile.get(pair) ?? "profile-1", isRevoked: revoked.has(pair) };
            return evaluatePolicies([{ id: "p", data }], context, nowMs);
          },
        });
        for (const [p, d] of writes) docs.set(p, d);
        return result;
      });
      queue = next.catch(() => undefined);
      return next;
    },
  };

  const push: PushDispatchDeps = {
    store: {
      getProfileOwner: async () => "alice",
      // bob and carol work on alice's profile.
      getProfileGrant: async (profileId, uid) => ({
        status: "ACTIVE", targetType: "PROFILE", profileId, ownerAccountId: "alice", granteeAccountId: uid,
        role: "FAMILY_CAREGIVER", effectiveFromMs: 0, expiresAtMs: null,
        scopes: { PROFILE_CORE: readOnly.has(uid) ? ["READ"] : ["READ", "WRITE"] },
      }),
      getCallPolicies: async () => [],
      getCall: async () => null,
      hasThresholdBreach: async () => false,
      getDeviceTokens: async (uid) => [{ tokenId: uid, token: `fcm_token_of_${uid}_device` }],
      deleteDeviceTokens: async () => undefined,
      claimPushInboxDelivery: async (uid, id) => (delivered.has(`${uid}/${id}`) ? "ALREADY_DELIVERED" : "CLAIMED"),
      markPushInboxDelivery: async (uid, id, status) => void (status === "DELIVERED" && delivered.add(`${uid}/${id}`)),
    },
    transport: {
      sendDataMulticast: async (tokens, data) => {
        if (!state.pushUp) throw new Error("FCM down");
        sent.push({ eventId: data.eventId, to: data.recipientAccountId });
        return { successCount: tokens.length, failureCount: 0, invalidTokens: [] };
      },
    },
    now: () => clock,
  };

  const deps: HelpRouteDeps = {
    help: { store, now: () => clock },
    push: () => push,
    pendingEvents: async () =>
      [...docs]
        .filter(([path, d]) => path.startsWith("help_events/") && d.pending === true)
        .map(([, d]) => d as unknown as HelpEvent),
  };
  const server = createStandalonePushServer(undefined, {
    extraRoutes: createHelpRoutes(deps),
    verifyIdToken: async (token) => ({ uid: token.replace("tok-", "") }),
  });
  const requests = () => [...docs].filter(([path]) => path.startsWith("help_requests/")).map(([, d]) => d);
  return { server, deps, docs, revoked, policyProfile, readOnly, sent, state, requests };
}

type Post = (path: string, as: string, body: unknown) => Promise<{ status: number; json: any }>;

async function withServer(server: ReturnType<typeof createStandalonePushServer>, run: (post: Post) => Promise<void>) {
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  try {
    await run(async (path, as, body) => {
      const res = await fetch(`${base}${path}`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: `Bearer tok-${as}` },
        body: JSON.stringify(body),
      });
      return { status: res.status, json: await res.json() };
    });
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
}

const draft = (extra: Record<string, unknown> = {}) => ({
  requestId: "h1", recipientAccountIds: ["carol", "bob"], profileId: "profile-1", reason: "TRANSPORT", note: "Đi khám", ...extra,
});

describe("C18 /help/*", () => {
  it("creates once: a retry returns the saved request and pushes nothing new", async () => {
    const { server, requests, sent } = setup();
    await withServer(server, async (post) => {
      const first = await post("/help/create", "alice", draft());
      assert.equal(first.status, 200);
      assert.equal(first.json.request.status, "WAITING");
      assert.deepEqual(first.json.request.participants, ["alice", "bob", "carol"]);
      assert.deepEqual((await post("/help/create", "alice", draft())).json.request, first.json.request);
      assert.equal(requests().length, 1);
      assert.deepEqual(sent.map((s) => s.to), ["bob", "carol"]);
      assert.equal((await post("/help/create", "alice", draft({ note: "khác" }))).json.contractError, "Conflict");
      assert.equal((await post("/help/create", "mallory", draft())).json.contractError, "Forbidden");
      // The same ID for another profile is another request, not a retry.
      assert.equal((await post("/help/create", "alice", draft({ profileId: "profile-2" }))).json.contractError, "Conflict");
    });
  });

  it("takes a location card from the sender's own C24 session, never from the request body", async () => {
    const { server, docs, requests, sent } = setup();
    const card = { shareId: "loc-1", mode: "SNAPSHOT", createdAtEpochMillis: 1000, expiresAtEpochMillis: 901000 };
    const session = {
      ...card, ownerAccountId: "alice", profileId: "profile-1", status: "ACTIVE",
      viewerAccountIds: ["bob", "carol"], latestPoint: { latitude: 10.5 },
    };
    const share = (id: string, extra: Record<string, unknown> = {}) =>
      docs.set(`profiles/profile-1/location_sessions/${id}`, { ...session, shareId: id, ...extra });
    share("loc-1");
    share("loc-other", { ownerAccountId: "bob" });
    share("loc-elsewhere", { profileId: "profile-2" });
    share("loc-stopped", { status: "STOPPED" });
    share("loc-narrow", { viewerAccountIds: ["bob"] });
    await withServer(server, async (post) => {
      for (const id of ["loc-missing", "loc-other", "loc-elsewhere", "loc-stopped", "loc-narrow"]) {
        const refused = await post("/help/create", "alice", draft({ locationShare: { ...card, shareId: id } }));
        assert.equal(refused.json.contractError, "Forbidden", id);
      }
      assert.equal(requests().length, 0);

      const forged = { ...card, expiresAtEpochMillis: 99_000_000, latitude: 1 };
      const first = await post("/help/create", "alice", draft({ locationShare: forged }));
      assert.equal(first.status, 200);
      assert.deepEqual(first.json.request.locationShare, card);
      assert.deepEqual(requests()[0].locationShare, card);
      // A retry is answered from the saved request, even after the share is gone.
      share("loc-1", { status: "STOPPED" });
      assert.deepEqual((await post("/help/create", "alice", draft({ locationShare: card }))).json.request, first.json.request);
      assert.equal((await post("/help/create", "alice", draft())).json.contractError, "Conflict");
      assert.equal(sent.length, 2);
    });
  });

  it("ignores a CallPolicy that belongs to another profile", async () => {
    const { server, requests, policyProfile } = setup();
    await withServer(server, async (post) => {
      policyProfile.set("alice>carol", "profile-2");
      assert.equal((await post("/help/create", "alice", draft())).json.contractError, "Forbidden");
      assert.equal(requests().length, 0);
      await post("/help/create", "alice", draft({ recipientAccountIds: ["bob"] }));
      policyProfile.set("alice>bob", "profile-2");
      const claim = { requestId: "h1", baseRevision: 1 };
      assert.equal((await post("/help/claim", "bob", claim)).json.contractError, "Forbidden");
      assert.equal(requests()[0].status, "WAITING");
    });
  });

  it("lets only a helper with WRITE claim, so every claim can tell the requester", async () => {
    const { server, requests, readOnly, sent, docs } = setup();
    await withServer(server, async (post) => {
      await post("/help/create", "alice", draft());
      readOnly.add("bob");
      const claim = { requestId: "h1", baseRevision: 1 };
      assert.equal((await post("/help/claim", "bob", claim)).json.contractError, "Forbidden");
      assert.equal(requests()[0].status, "WAITING");
      assert.equal(docs.has("help_events/help-claimed-h1"), false);
      assert.equal((await post("/help/claim", "carol", claim)).status, 200);
      assert.deepEqual(sent.filter((s) => s.eventId === "help-claimed-h1").map((s) => s.to), ["alice"]);
      assert.equal(docs.get("help_events/help-claimed-h1")!.pending, false);
    });
  });

  it("refuses a missing profile, a profile of others, a revoked recipient and bad drafts", async () => {
    const { server, requests, revoked } = setup();
    await withServer(server, async (post) => {
      assert.equal((await post("/help/create", "alice", draft({ profileId: undefined }))).json.contractError, "Forbidden");
      assert.equal((await post("/help/create", "eve", draft())).json.contractError, "Forbidden");
      revoked.add("alice>carol");
      assert.equal((await post("/help/create", "alice", draft())).json.contractError, "Forbidden");
      for (const bad of [{ recipientAccountIds: [] }, { recipientAccountIds: ["alice"] }, { note: "x".repeat(501) }, { requestId: "a/b" }]) {
        assert.equal((await post("/help/create", "alice", draft(bad))).json.contractError, "Conflict");
      }
      assert.equal(requests().length, 0);
    });
  });

  it("lets exactly one of two recipients win and tells the requester", async () => {
    const { server, sent } = setup();
    await withServer(server, async (post) => {
      await post("/help/create", "alice", draft());
      const claim = { requestId: "h1", baseRevision: 1 };
      const both = await Promise.all([post("/help/claim", "bob", claim), post("/help/claim", "carol", claim)]);
      assert.deepEqual(both.map((r) => r.status).sort(), [200, 409]);
      const winner = both.find((r) => r.status === 200)!.json.request.claim.accountId;
      // The winner's retry is not a second claim.
      assert.equal((await post("/help/claim", winner, claim)).status, 200);
      assert.equal(sent.filter((s) => s.eventId === "help-claimed-h1").length, 1);
      assert.equal((await post("/help/claim", "alice", claim)).json.contractError, "Forbidden");
      assert.equal((await post("/help/claim", "mallory", claim)).json.contractError, "Forbidden");
    });
  });

  it("refuses a recipient revoked after the request was sent", async () => {
    const { server, revoked, requests } = setup();
    await withServer(server, async (post) => {
      await post("/help/create", "alice", draft());
      revoked.add("alice>bob");
      const late = await post("/help/claim", "bob", { requestId: "h1", baseRevision: 1 });
      assert.equal(late.json.contractError, "Forbidden");
      assert.equal(requests()[0].status, "WAITING");
    });
  });

  it("only the requester cancels, either side completes, and finished stays finished", async () => {
    const { server } = setup();
    await withServer(server, async (post) => {
      await post("/help/create", "alice", draft());
      await post("/help/claim", "bob", { requestId: "h1", baseRevision: 1 });
      const id = { requestId: "h1" };
      assert.equal((await post("/help/cancel", "bob", id)).json.contractError, "Forbidden");
      assert.equal((await post("/help/complete", "carol", id)).json.contractError, "Forbidden");
      assert.equal((await post("/help/complete", "bob", id)).json.request.status, "COMPLETED");
      assert.equal((await post("/help/complete", "alice", id)).json.request.revision, 3);
      assert.equal((await post("/help/cancel", "alice", id)).json.contractError, "Conflict");
    });
  });

  it("keeps the event when delivery is interrupted and delivers it exactly once later", async () => {
    const { server, deps, state, sent, docs } = setup();
    await withServer(server, async (post) => {
      state.pushUp = false;
      assert.equal((await post("/help/create", "alice", draft())).status, 200);
      assert.equal(docs.get("help_events/help-created-h1")!.pending, true);
      state.pushUp = true;
      await sweepHelpEvents(deps);
      await sweepHelpEvents(deps);
      await post("/help/create", "alice", draft());
      assert.deepEqual(sent.map((s) => s.to), ["bob", "carol"]);
      assert.equal(docs.get("help_events/help-created-h1")!.pending, false);
    });
  });
});
