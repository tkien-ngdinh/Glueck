/**
 * Unit tests for shared Firebase Auth middleware (`httpAuthMiddleware.ts`),
 * CORS/error contract, and standalone Render HTTP server (`standaloneServer.ts`).
 */

import * as assert from "node:assert/strict";
import type { AddressInfo } from "node:net";
import { describe, it } from "node:test";
import {
  extractBearerToken,
  resolveCorsOrigin,
  withFirebaseAuth,
  type HttpLikeResponse,
} from "../shared/httpAuthMiddleware";
import {
  dispatchPushEventCore,
  InMemorySlidingWindowRateLimiter,
  type PushStore,
  type PushTransport,
} from "./pushCore";
import type { DispatchHttpDeps } from "./dispatchPushEvent";
import { createStandalonePushServer } from "./standaloneServer";

const NOW = 1_766_100_000_000;
const OWNER = "uid-owner-109";

function createMinimalPushDeps(verifyUid = OWNER): {
  deps: DispatchHttpDeps;
  verifyCalls: () => number;
} {
  let verifyCount = 0;

  const store: PushStore = {
    hasThresholdBreach: async () => false,
    getProfileOwner: async () => OWNER,
    getProfileGrant: async () => null,
    getCallPolicies: async () => [],
    getCall: async () => null,
    getDeviceTokens: async () => [{ tokenId: "tok-1", token: "fcm_token_valid_device_001" }],
    deleteDeviceTokens: async () => undefined,
    claimPushInboxDelivery: async () => "CLAIMED",
    markPushInboxDelivery: async () => undefined,
  };

  const transport: PushTransport = {
    sendDataMulticast: async (tokens) => ({
      successCount: tokens.length,
      failureCount: 0,
      invalidTokens: [],
    }),
  };

  return {
    deps: {
      store,
      transport,
      now: () => NOW,
      rateLimiter: new InMemorySlidingWindowRateLimiter(30, 60_000),
      verifyIdToken: async (token: string) => {
        verifyCount += 1;
        if (token !== "valid-firebase-id-token") {
          throw new Error("auth/id-token-expired");
        }
        return verifyUid;
      },
    },
    verifyCalls: () => verifyCount,
  };
}

async function withServer(
  server: ReturnType<typeof createStandalonePushServer>,
  run: (baseUrl: string) => Promise<void>,
): Promise<void> {
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const address = server.address() as AddressInfo;
  const baseUrl = `http://127.0.0.1:${address.port}`;
  try {
    await run(baseUrl);
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
}

describe("Shared Firebase Auth Middleware & Standalone Render Server (#109)", () => {
  it("extracts Bearer tokens case-insensitively and rejects malformed Authorization headers", () => {
    assert.equal(extractBearerToken({ authorization: "Bearer abc.def.ghi" }), "abc.def.ghi");
    assert.equal(extractBearerToken({ Authorization: "bearer token-123" }), "token-123");
    assert.equal(extractBearerToken({ authorization: "Basic dXNlcjpwYXNz" }), null);
    assert.equal(extractBearerToken({ authorization: "Bearer   " }), null);
    assert.equal(extractBearerToken({}), null);
  });

  it("resolves wildcard and explicit CORS allowlists cleanly", () => {
    assert.equal(resolveCorsOrigin("https://app.glueck.local", "*"), "*");
    assert.equal(
      resolveCorsOrigin("https://app.glueck.local", "https://app.glueck.local,https://admin.glueck.local"),
      "https://app.glueck.local",
    );
    assert.equal(
      resolveCorsOrigin("https://evil.example", "https://app.glueck.local"),
      null,
    );
  });

  it("blocks unauthenticated requests with 401 and attaches req.auth on valid tokens", async () => {
    let seenUid: string | null = null;
    const protectedHandler = withFirebaseAuth(
      (req, res) => {
        seenUid = req.auth.uid;
        res.status(200).json({ ok: true, uid: req.auth.uid });
      },
      async (token) => {
        if (token === "good-token") return { uid: "uid-verified-1", email: "user@glueck.local" };
        throw new Error("Invalid token");
      },
    );

    const makeCapture = () => {
      let status = 0;
      let payload: Record<string, unknown> = {};
      const res: HttpLikeResponse = {
        status(code) {
          status = code;
          return res;
        },
        json(body) {
          payload = body as Record<string, unknown>;
        },
      };
      return { res, status: () => status, payload: () => payload };
    };

    const noHeader = makeCapture();
    await protectedHandler({ method: "POST", headers: {}, body: {} }, noHeader.res);
    assert.equal(noHeader.status(), 401);
    assert.equal(noHeader.payload().error, "UNAUTHENTICATED");

    const badToken = makeCapture();
    await protectedHandler(
      { method: "POST", headers: { authorization: "Bearer expired-token" }, body: {} },
      badToken.res,
    );
    assert.equal(badToken.status(), 401);
    assert.equal(badToken.payload().error, "UNAUTHENTICATED");

    const good = makeCapture();
    await protectedHandler(
      { method: "POST", headers: { authorization: "Bearer good-token" }, body: {} },
      good.res,
    );
    assert.equal(good.status(), 200);
    assert.equal(seenUid, "uid-verified-1");
    assert.equal(good.payload().uid, "uid-verified-1");
  });

  it("serves GET /healthz (200), CORS preflight (204), auth-protected POST /dispatchPushEvent, and extensible shared routes", async () => {
    const { deps, verifyCalls } = createMinimalPushDeps();
    const server = createStandalonePushServer(deps, {
      extraRoutes: [
        {
          method: "POST",
          path: "/v1/shared-echo",
          requireAuth: true,
          handler: (req, res) => {
            res.status(200).json({ ok: true, callerUid: req.auth.uid });
          },
        },
      ],
    });

    await withServer(server, async (baseUrl) => {
      // 1. Healthcheck returns 200 with CORS headers
      const health = await fetch(`${baseUrl}/healthz`);
      assert.equal(health.status, 200);
      assert.equal(health.headers.get("access-control-allow-origin"), "*");
      const healthBody = (await health.json()) as { ok: boolean; service: string; routes: string[] };
      assert.equal(healthBody.ok, true);
      assert.equal(healthBody.service, "glueck-backend");
      assert.ok(healthBody.routes.includes("/dispatchPushEvent"));
      assert.ok(healthBody.routes.includes("/v1/shared-echo"));

      // 2. OPTIONS preflight returns 204
      const preflight = await fetch(`${baseUrl}/dispatchPushEvent`, { method: "OPTIONS" });
      assert.equal(preflight.status, 204);
      assert.equal(preflight.headers.get("access-control-allow-headers"), "Authorization, Content-Type");

      // 3. Unauthenticated POST /dispatchPushEvent -> 401
      const unauth = await fetch(`${baseUrl}/dispatchPushEvent`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({}),
      });
      assert.equal(unauth.status, 401);
      const unauthJson = (await unauth.json()) as { ok: boolean; error: string };
      assert.equal(unauthJson.ok, false);
      assert.equal(unauthJson.error, "UNAUTHENTICATED");

      // 4. Authenticated POST /dispatchPushEvent -> 200 and verifyIdToken called once (not twice)
      const beforeVerify = verifyCalls();
      const pushRes = await fetch(`${baseUrl}/dispatchPushEvent`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer valid-firebase-id-token",
        },
        body: JSON.stringify({
          recipientAccountIds: [OWNER],
          eventId: "evt-render-109",
          eventType: "SYNC_HINT",
          targetRouteId: "home",
          genericTitleKey: "push_title_sync_hint",
          occurredAtEpochMillis: NOW,
        }),
      });
      assert.equal(pushRes.status, 200);
      assert.equal(verifyCalls() - beforeVerify, 1);
      const pushJson = (await pushRes.json()) as { ok: boolean; fcmSentCount: number };
      assert.equal(pushJson.ok, true);
      assert.equal(pushJson.fcmSentCount, 1);

      // 5. Shared auth middleware protects extra routes (template for #112 LiveKit & Week 5)
      const sharedUnauth = await fetch(`${baseUrl}/v1/shared-echo`, { method: "POST" });
      assert.equal(sharedUnauth.status, 401);

      const sharedOk = await fetch(`${baseUrl}/v1/shared-echo`, {
        method: "POST",
        headers: { Authorization: "Bearer valid-firebase-id-token" },
      });
      assert.equal(sharedOk.status, 200);
      const sharedBody = (await sharedOk.json()) as { ok: boolean; callerUid: string };
      assert.equal(sharedBody.callerUid, OWNER);

      // 6. Unknown route -> 404, wrong method -> 405, malformed JSON -> 400
      const notFound = await fetch(`${baseUrl}/does-not-exist`);
      assert.equal(notFound.status, 404);

      const wrongMethod = await fetch(`${baseUrl}/dispatchPushEvent`, { method: "GET" });
      assert.equal(wrongMethod.status, 405);

      const badJson = await fetch(`${baseUrl}/dispatchPushEvent`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer valid-firebase-id-token",
        },
        body: "{broken-json",
      });
      assert.equal(badJson.status, 400);
      const badJsonBody = (await badJson.json()) as { ok: boolean; error: string };
      assert.equal(badJsonBody.error, "INVALID_PAYLOAD");
    });
  });

  it("treats fresh IN_PROGRESS inbox receipts safely without duplicate FCM fan-out (#81 follow-up)", async () => {
    let fcmCalls = 0;
    const store: PushStore = {
      hasThresholdBreach: async () => false,
      getProfileOwner: async () => OWNER,
      getProfileGrant: async () => null,
      getCallPolicies: async () => [],
      getCall: async () => null,
      getDeviceTokens: async () => [{ tokenId: "tok-1", token: "fcm_token_valid_device_001" }],
      deleteDeviceTokens: async () => undefined,
      claimPushInboxDelivery: async () => "IN_PROGRESS",
      markPushInboxDelivery: async () => undefined,
    };
    const transport: PushTransport = {
      sendDataMulticast: async (tokens) => {
        fcmCalls += 1;
        return { successCount: tokens.length, failureCount: 0, invalidTokens: [] };
      },
    };

    const res = await dispatchPushEventCore(
      { store, transport, now: () => NOW },
      OWNER,
      {
        recipientAccountIds: [OWNER],
        eventId: "evt-in-progress-01",
        eventType: "SYNC_HINT",
        targetRouteId: "home",
        genericTitleKey: "push_title_sync_hint",
        occurredAtEpochMillis: NOW,
      },
    );
    assert.equal(res.ok, true);
    if (!res.ok) return;
    assert.equal(fcmCalls, 0);
    assert.equal(res.deduplicatedCount, 1);
    assert.deepEqual(res.deliveredAccountIds, []);
  });

  it("catches thrown errors from extraRoutes, returns 500 JSON, and keeps the server alive", async () => {
    const { deps } = createMinimalPushDeps();
    const server = createStandalonePushServer(deps, {
      extraRoutes: [
        {
          method: "POST",
          path: "/v1/boom",
          requireAuth: true,
          handler: async () => {
            throw new TypeError("Simulated handler failure");
          },
        },
      ],
    });

    await withServer(server, async (baseUrl) => {
      const boomRes = await fetch(`${baseUrl}/v1/boom`, {
        method: "POST",
        headers: { Authorization: "Bearer valid-firebase-id-token" },
      });
      assert.equal(boomRes.status, 500);
      const boomBody = (await boomRes.json()) as { ok: boolean; error: string };
      assert.equal(boomBody.ok, false);
      assert.equal(boomBody.error, "INTERNAL_ERROR");

      // Server process must stay healthy for subsequent requests
      const healthRes = await fetch(`${baseUrl}/healthz`);
      assert.equal(healthRes.status, 200);
    });
  });
});
