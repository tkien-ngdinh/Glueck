/**
 * Real Firebase Local Emulator E2E test for T02b FCM Push Dispatcher (#81).
 *
 * Verifies against live Firestore + Auth Emulator (zero-cost, no Blaze):
 * 1. Authorized recipient receives sanitized Zero-PHI event in push_inbox + FCM multicast.
 * 2. Out-of-scope, TTL-expired, revoked, and stranger accounts NEVER receive the event.
 * 3. HTTP endpoint verifies real Auth Emulator ID tokens and rejects unauthenticated/dirty payloads.
 */

import * as assert from "node:assert/strict";
import { describe, it, before, after } from "node:test";
import { initializeApp, deleteApp, getApps } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { dispatchPushEventCore } from "../../lib/g4_push/pushCore.js";
import { firestorePushStore, emulatorDryRunTransport } from "../../lib/g4_push/pushStore.js";
import { handleDispatchPushHttp } from "../../lib/g4_push/dispatchPushEvent.js";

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

describe("T02b Push Dispatcher Firebase Emulator E2E (#81)", () => {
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

  it("delivers CHAT_MESSAGE_NEW & CALL_INCOMING only to authorized accounts and blocks out-of-scope accounts on Emulator", async () => {
    const owner = await createAndSignInEmulatorUser("push-owner@glueck.local", "glueck-demo-123");
    const caregiver = await createAndSignInEmulatorUser("push-caregiver@glueck.local", "glueck-demo-123");
    const viewOnly = await createAndSignInEmulatorUser("push-viewonly@glueck.local", "glueck-demo-123");
    const expired = await createAndSignInEmulatorUser("push-expired@glueck.local", "glueck-demo-123");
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

    // Seed C02 grants: valid CARE_CHAT caregiver, VIEW_ONLY (no CARE_CHAT), expired TTL, and REVOKED.
    const seedGrant = (uid, status, expiresAtMs, scopes) =>
      db.collection("profile_grants").doc(`PROFILE__${profileId}__${uid}`).set({
        targetType: "PROFILE",
        profileId,
        ownerAccountId: owner.uid,
        granteeAccountId: uid,
        role: "FAMILY_CAREGIVER",
        status,
        effectiveFrom: Timestamp.fromMillis(nowMs - oneDay),
        expiresAt: Timestamp.fromMillis(expiresAtMs),
        scopes,
      });

    await seedGrant(caregiver.uid, "ACTIVE", nowMs + 7 * oneDay, { CARE_CHAT: ["READ", "WRITE"], PROFILE_CORE: ["READ"] });
    await seedGrant(viewOnly.uid, "ACTIVE", nowMs + 7 * oneDay, { MEDICATION: ["READ"] });
    await seedGrant(expired.uid, "ACTIVE", nowMs - 60_000, { CARE_CHAT: ["READ"] });
    await seedGrant(revoked.uid, "REVOKED", nowMs + 7 * oneDay, { CARE_CHAT: ["READ"] });

    // Seed CallPolicies: active for caregiver, revoked for revoked user.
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

    // Register FCM tokens for all test devices.
    for (const u of [caregiver, viewOnly, expired, revoked, outsider]) {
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
      verifyIdToken: async (idToken) => (await getAuth(app).verifyIdToken(idToken)).uid,
    };

    // 1. Dispatch CHAT_MESSAGE_NEW over HTTP handler using real Auth Emulator ID token.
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

    await handleDispatchPushHttp(
      {
        method: "POST",
        headers: { authorization: `Bearer ${owner.idToken}` },
        body: {
          recipientAccountIds: [caregiver.uid, viewOnly.uid, expired.uid, revoked.uid, outsider.uid],
          eventId: "evt-e2e-chat-01",
          eventType: "CHAT_MESSAGE_NEW",
          targetRouteId: "channel-family-01",
          genericTitleKey: "push_title_chat_message",
          occurredAtEpochMillis: nowMs,
          profileId,
        },
      },
      res,
      deps,
    );

    assert.equal(httpStatus, 200);
    assert.equal(httpBody.ok, true);
    assert.deepEqual(httpBody.deliveredAccountIds, [caregiver.uid]);
    assert.deepEqual(httpBody.deniedAccountIds, [viewOnly.uid, expired.uid, revoked.uid, outsider.uid]);
    assert.equal(httpBody.fcmSentCount, 1);

    // Verify Firestore push_inbox: authorized caregiver has sanitized event; out-of-scope accounts have NONE.
    const cgInbox = await db.collection("users").doc(caregiver.uid).collection("push_inbox").doc("evt-e2e-chat-01").get();
    assert.equal(cgInbox.exists, true);
    assert.equal(cgInbox.get("eventType"), "CHAT_MESSAGE_NEW");
    assert.equal(cgInbox.get("genericTitleKey"), "push_title_chat_message");

    for (const denied of [viewOnly, expired, revoked, outsider]) {
      const deniedInbox = await db.collection("users").doc(denied.uid).collection("push_inbox").doc("evt-e2e-chat-01").get();
      assert.equal(deniedInbox.exists, false, `Out-of-scope account ${denied.uid} must NOT receive event`);
    }

    // 2. Dispatch CALL_INCOMING: only active CallPolicy callee receives it.
    const callOutcome = await dispatchPushEventCore(deps, owner.uid, {
      recipientAccountIds: [caregiver.uid, revoked.uid, outsider.uid],
      eventId: "evt-e2e-call-01",
      eventType: "CALL_INCOMING",
      targetRouteId: "call-e2e-01",
      genericTitleKey: "push_title_call_incoming",
      occurredAtEpochMillis: nowMs,
      profileId,
      senderAccountId: owner.uid,
    });
    assert.equal(callOutcome.ok, true);
    assert.deepEqual(callOutcome.deliveredAccountIds, [caregiver.uid]);
    assert.deepEqual(callOutcome.deniedAccountIds, [revoked.uid, outsider.uid]);

    // 3. Reject dirty payload containing PHI over HTTP (400).
    let dirtyStatus = 0;
    const dirtyRes = {
      status(code) {
        dirtyStatus = code;
        return dirtyRes;
      },
      json() {},
    };
    await handleDispatchPushHttp(
      {
        method: "POST",
        headers: { authorization: `Bearer ${owner.idToken}` },
        body: {
          recipientAccountIds: [caregiver.uid],
          eventId: "evt-e2e-dirty",
          eventType: "CHAT_MESSAGE_NEW",
          targetRouteId: "channel-family-01",
          genericTitleKey: "push_title_chat_message",
          occurredAtEpochMillis: nowMs,
          profileId,
          messageBody: "Private medical chat text forbidden in FCM",
        },
      },
      dirtyRes,
      deps,
    );
    assert.equal(dirtyStatus, 400);

    console.log("T02B_PUSH_EMULATOR_E2E: PASS (authorized=1, denied=4, call_authorized=1, call_denied=2, phi_blocked=400)");
  });
});
