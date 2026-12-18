/**
 * Real Firebase Local Emulator E2E test for T02b FCM Push Dispatcher (#81).
 *
 * Covers BOTH entry points against live Firestore + Auth Emulator (zero-cost, no Blaze):
 * 1. Functions HTTP handler path (`handleDispatchPushHttp`)
 * 2. Primary zero-Blaze standalone Node HTTP server (`createStandalonePushServer`) over real TCP loopback
 *    including `/healthz`, real Auth Emulator Bearer verification, idempotency, malformed expiresAt fail-closed,
 *    and HTTP 413 on oversized (>64KB) payloads.
 */

import * as assert from "node:assert/strict";
import { describe, it, before, after } from "node:test";
import { initializeApp, deleteApp, getApps } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { dispatchPushEventCore, inboxDocumentId, InMemorySlidingWindowRateLimiter } from "../../lib/g4_push/pushCore.js";
import { firestorePushStore, emulatorDryRunTransport } from "../../lib/g4_push/pushStore.js";
import { handleDispatchPushHttp } from "../../lib/g4_push/dispatchPushEvent.js";
import { createStandalonePushServer } from "../../lib/g4_push/standaloneServer.js";

const PROJECT_ID = process.env.FIREBASE_TEST_PROJECT_ID || "glueck-app-60a0d";
const AUTH_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST || "127.0.0.1:9099";
const FIRESTORE_HOST = process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8080";
const API_KEY = "AIza" + "0".repeat(35);

process.env.FIREBASE_AUTH_EMULATOR_HOST = AUTH_HOST;
process.env.FIRESTORE_EMULATOR_HOST = FIRESTORE_HOST;

async function createAndSignInEmulatorUser(email, password) {
  const res = await fetch(
    `http://${AUTH_HOST}/identitytoolkit.googleapis.com/v1/accounts:signUp?key=${API_KEY}`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email, password, returnSecureToken: true }),
    },
  );
  const body = await res.json();
  assert.equal(res.ok, true, `Auth signUp failed for ${email}: ${JSON.stringify(body)}`);
  return { uid: body.localId, idToken: body.idToken };
}

describe("T02b Push Dispatcher Firebase Emulator E2E (#81 — Functions & Standalone Server)", () => {
  let app;
  let db;

  before(async () => {
    for (const existing of getApps()) {
      await deleteApp(existing);
    }
    await fetch(`http://${AUTH_HOST}/emulator/v1/projects/${PROJECT_ID}/accounts`, {
      method: "DELETE",
    });
    app = initializeApp({ projectId: PROJECT_ID });
    db = getFirestore(app);
  });

  after(async () => {
    if (app) await deleteApp(app);
  });

  it("enforces C02 permissions, idempotency, malformed expiresAt fail-closed, and 413 across both Functions and Standalone HTTP server", async () => {
    const owner = await createAndSignInEmulatorUser("push-owner@glueck.local", "glueck-demo-123");
    const caregiver = await createAndSignInEmulatorUser("push-caregiver@glueck.local", "glueck-demo-123");
    const viewOnly = await createAndSignInEmulatorUser("push-viewonly@glueck.local", "glueck-demo-123");
    const expired = await createAndSignInEmulatorUser("push-expired@glueck.local", "glueck-demo-123");
    const malformed = await createAndSignInEmulatorUser("push-malformed@glueck.local", "glueck-demo-123");
    const revoked = await createAndSignInEmulatorUser("push-revoked@glueck.local", "glueck-demo-123");
    const outsider = await createAndSignInEmulatorUser("push-outsider@glueck.local", "glueck-demo-123");

    const nowMs = Date.now();
    const oneDay = 86_400_000;
    const profileId = `profile-push-e2e-${nowMs}`;

    await db.collection("profiles").doc(profileId).set({
      profileId,
      ownerAccountId: owner.uid,
      displayName: "Mẹ QA Push",
    });

    const seedGrant = (uid, status, expiresAtValue, scopes) =>
      db.collection("profile_grants").doc(`PROFILE__${profileId}__${uid}`).set({
        targetType: "PROFILE",
        profileId,
        ownerAccountId: owner.uid,
        granteeAccountId: uid,
        role: "FAMILY_CAREGIVER",
        status,
        effectiveFrom: Timestamp.fromMillis(nowMs - oneDay),
        expiresAt: expiresAtValue,
        scopes,
      });

    await seedGrant(caregiver.uid, "ACTIVE", Timestamp.fromMillis(nowMs + 7 * oneDay), {
      CARE_CHAT: ["READ", "WRITE"],
      PROFILE_CORE: ["READ"],
    });
    await seedGrant(viewOnly.uid, "ACTIVE", Timestamp.fromMillis(nowMs + 7 * oneDay), {
      MEDICATION: ["READ"],
    });
    await seedGrant(expired.uid, "ACTIVE", Timestamp.fromMillis(nowMs - 60_000), {
      CARE_CHAT: ["READ"],
    });
    // Malformed expiresAt string must fail closed as expired (not infinite).
    await seedGrant(malformed.uid, "ACTIVE", "2099-01-01T00:00:00Z", {
      CARE_CHAT: ["READ"],
    });
    await seedGrant(revoked.uid, "REVOKED", Timestamp.fromMillis(nowMs + 7 * oneDay), {
      CARE_CHAT: ["READ"],
    });

    await db.collection("call_policies").doc(`pol-active-${nowMs}`).set({
      callerAccountId: owner.uid,
      calleeAccountId: caregiver.uid,
      profileId,
      isRevoked: false,
      canInitiate: true,
      allowedAudio: true,
      allowedVideo: true,
      effectiveFrom: Timestamp.fromMillis(nowMs - oneDay),
      expiresAt: Timestamp.fromMillis(nowMs + 7 * oneDay),
    });
    await db.collection("call_policies").doc(`pol-revoked-${nowMs}`).set({
      callerAccountId: owner.uid,
      calleeAccountId: revoked.uid,
      profileId,
      isRevoked: true,
      canInitiate: true,
      allowedAudio: true,
      allowedVideo: true,
      effectiveFrom: Timestamp.fromMillis(nowMs - oneDay),
      expiresAt: Timestamp.fromMillis(nowMs + 7 * oneDay),
    });

    for (const u of [caregiver, viewOnly, expired, malformed, revoked, outsider]) {
      await db.collection("users").doc(u.uid).collection("fcm_tokens").doc("dev-01").set({
        token: `emulator_fcm_token_${u.uid}_android`,
        platform: "android",
        updatedAt: Timestamp.fromMillis(nowMs),
      });
    }

    const deps = {
      store: firestorePushStore(),
      transport: emulatorDryRunTransport(),
      now: () => nowMs,
      rateLimiter: new InMemorySlidingWindowRateLimiter(30, 60_000),
      verifyIdToken: async (idToken) => (await getAuth(app).verifyIdToken(idToken)).uid,
    };

    // --- Path A: Functions HTTP handler (`handleDispatchPushHttp`) ---
    let httpStatus = 0;
    let httpBody = null;
    const res = {
      status(code) {
        httpStatus = code;
        return res;
      },
      json(body) {
        httpBody = body;
      },
    };

    const chatPayload = {
      recipientAccountIds: [caregiver.uid, viewOnly.uid, expired.uid, malformed.uid, revoked.uid, outsider.uid],
      eventId: "evt-e2e-chat-01",
      eventType: "CHAT_MESSAGE_NEW",
      targetRouteId: "channel-family-01",
      genericTitleKey: "push_title_chat_message",
      occurredAtEpochMillis: nowMs,
      profileId,
    };

    await handleDispatchPushHttp(
      { method: "POST", headers: { authorization: `Bearer ${owner.idToken}` }, body: chatPayload },
      res,
      deps,
    );

    assert.equal(httpStatus, 200);
    assert.equal(httpBody.ok, true);
    assert.deepEqual(httpBody.deliveredAccountIds, [caregiver.uid]);
    assert.equal(httpBody.deniedCount, 5);
    assert.equal(httpBody.fcmSentCount, 1);

    const expectedInboxId = inboxDocumentId(owner.uid, "evt-e2e-chat-01");
    const cgInbox = await db.collection("users").doc(caregiver.uid).collection("push_inbox").doc(expectedInboxId).get();
    assert.equal(cgInbox.exists, true);
    assert.equal(cgInbox.get("recipientAccountId"), caregiver.uid);
    assert.equal(cgInbox.get("callerAccountId"), owner.uid);
    assert.equal(cgInbox.get("fcmStatus"), "DELIVERED");

    for (const denied of [viewOnly, expired, malformed, revoked, outsider]) {
      const deniedInbox = await db.collection("users").doc(denied.uid).collection("push_inbox").doc(expectedInboxId).get();
      assert.equal(deniedInbox.exists, false, `Denied account ${denied.uid} must NOT receive event`);
    }

    // Idempotent retry on Functions path: same caller + eventId does NOT resend FCM.
    let retryBody = null;
    await handleDispatchPushHttp(
      { method: "POST", headers: { authorization: `Bearer ${owner.idToken}` }, body: chatPayload },
      { status() { return this; }, json(b) { retryBody = b; } },
      deps,
    );
    assert.equal(retryBody.deduplicatedCount, 1);
    assert.equal(retryBody.fcmSentCount, 0);

    // --- Path B: Real Standalone Node HTTP Server (Render Free Tier path) ---
    const server = createStandalonePushServer(deps);
    await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
    const port = server.address().port;
    const baseUrl = `http://127.0.0.1:${port}`;

    try {
      const healthRes = await fetch(`${baseUrl}/healthz`);
      assert.equal(healthRes.status, 200);
      const healthJson = await healthRes.json();
      assert.equal(healthJson.ok, true);

      const callRes = await fetch(`${baseUrl}/dispatchPushEvent`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${owner.idToken}`,
        },
        body: JSON.stringify({
          recipientAccountIds: [caregiver.uid, revoked.uid, outsider.uid],
          eventId: "evt-e2e-standalone-call-01",
          eventType: "CALL_INCOMING",
          targetRouteId: "call-e2e-01",
          genericTitleKey: "push_title_call_incoming",
          occurredAtEpochMillis: nowMs,
          profileId,
          senderAccountId: owner.uid,
        }),
      });
      assert.equal(callRes.status, 200);
      const callJson = await callRes.json();
      assert.deepEqual(callJson.deliveredAccountIds, [caregiver.uid]);
      assert.equal(callJson.deniedCount, 2);
      assert.equal(callJson.fcmSentCount, 1);

      // Oversized body (> 64KB) must return clean HTTP 413 JSON response.
      const hugeRes = await fetch(`${baseUrl}/dispatchPushEvent`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${owner.idToken}`,
        },
        body: JSON.stringify({ padding: "x".repeat(70 * 1024) }),
      });
      assert.equal(hugeRes.status, 413);
      const hugeJson = await hugeRes.json();
      assert.equal(hugeJson.error, "PAYLOAD_TOO_LARGE");

      // Dirty PHI payload rejected with 400.
      const dirtyRes = await fetch(`${baseUrl}/dispatchPushEvent`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${owner.idToken}`,
        },
        body: JSON.stringify({
          recipientAccountIds: [caregiver.uid],
          eventId: "evt-e2e-dirty",
          eventType: "CHAT_MESSAGE_NEW",
          targetRouteId: "channel-family-01",
          genericTitleKey: "push_title_chat_message",
          occurredAtEpochMillis: nowMs,
          profileId,
          messageBody: "Private text forbidden in FCM",
        }),
      });
      assert.equal(dirtyRes.status, 400);
    } finally {
      await new Promise((resolve) => server.close(resolve));
    }

    // Verify CALL_INCOMING direct core call too.
    const coreCall = await dispatchPushEventCore(deps, owner.uid, {
      recipientAccountIds: [caregiver.uid, outsider.uid],
      eventId: "evt-e2e-core-call-02",
      eventType: "CALL_INCOMING",
      targetRouteId: "call-e2e-02",
      genericTitleKey: "push_title_call_incoming",
      occurredAtEpochMillis: nowMs,
      profileId,
      senderAccountId: owner.uid,
    });
    assert.equal(coreCall.ok, true);

    console.log("T02B_PUSH_EMULATOR_E2E: PASS (functions_path=OK, standalone_server=OK, idempotent=OK, malformed_fail_closed=OK, body_413=OK)");
  });
});
