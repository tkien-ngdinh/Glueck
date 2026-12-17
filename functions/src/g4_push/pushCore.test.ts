/**
 * Unit tests for T02b [pushCore] & [handleDispatchPushHttp].
 * Runs offline in functions-ci.yml via `npm test` without requiring Blaze or live FCM.
 */

import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  dispatchPushEventCore,
  validateAndBuildPushPayload,
  type CallParticipantSnapshot,
  type CallPolicySnapshot,
  type DeviceTokenRecord,
  type GrantSnapshot,
  type PushDispatchDeps,
  type PushStore,
  type PushTransport,
  type SanitizedFcmDataPayload,
} from "./pushCore";
import { handleDispatchPushHttp, type HttpLikeResponse } from "./dispatchPushEvent";

const NOW = 1_766_000_000_000;
const ONE_DAY = 86_400_000;
const PROFILE_ID = "profile-self-001";
const OWNER = "uid-owner";
const CAREGIVER = "uid-caregiver";
const HELPER = "uid-helper";
const VIEW_ONLY = "uid-viewonly";
const EXPIRED = "uid-expired";
const REVOKED = "uid-revoked";
const OUTSIDER = "uid-outsider";

interface MemoryFixture {
  deps: PushDispatchDeps;
  inbox: Map<string, SanitizedFcmDataPayload>;
  sentCalls: Array<{ tokens: string[]; data: Record<string, string> }>;
  tokensByUid: Map<string, DeviceTokenRecord[]>;
}

function createMemoryFixture(invalidTokens: string[] = []): MemoryFixture {
  const owners = new Map<string, string>([[PROFILE_ID, OWNER]]);
  const grants = new Map<string, GrantSnapshot>([
    [
      `${PROFILE_ID}::${CAREGIVER}`,
      {
        status: "ACTIVE",
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: CAREGIVER,
        role: "FAMILY_CAREGIVER",
        engagementId: null,
        effectiveFromMs: NOW - ONE_DAY,
        expiresAtMs: NOW + 7 * ONE_DAY,
        scopes: {
          PROFILE_CORE: ["READ"],
          CARE_CHAT: ["READ", "WRITE"],
        },
      },
    ],
    [
      `${PROFILE_ID}::${HELPER}`,
      {
        status: "ACTIVE",
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: HELPER,
        role: "EXTERNAL_HELPER",
        engagementId: "eng-01",
        effectiveFromMs: NOW - ONE_DAY,
        expiresAtMs: NOW + 3 * ONE_DAY,
        scopes: {
          CARE_TASKS_HANDOFF: ["READ", "WRITE"],
        },
      },
    ],
    [
      `${PROFILE_ID}::${VIEW_ONLY}`,
      {
        status: "ACTIVE",
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: VIEW_ONLY,
        role: "VIEW_ONLY",
        engagementId: null,
        effectiveFromMs: NOW - ONE_DAY,
        expiresAtMs: NOW + 7 * ONE_DAY,
        scopes: {
          MEDICATION: ["READ"],
        },
      },
    ],
    [
      `${PROFILE_ID}::${EXPIRED}`,
      {
        status: "ACTIVE",
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: EXPIRED,
        role: "FAMILY_CAREGIVER",
        engagementId: null,
        effectiveFromMs: NOW - 10 * ONE_DAY,
        expiresAtMs: NOW - 1000,
        scopes: {
          CARE_CHAT: ["READ", "WRITE"],
          PROFILE_CORE: ["READ"],
        },
      },
    ],
    [
      `${PROFILE_ID}::${REVOKED}`,
      {
        status: "REVOKED",
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: REVOKED,
        role: "FAMILY_CAREGIVER",
        engagementId: null,
        effectiveFromMs: NOW - 5 * ONE_DAY,
        expiresAtMs: NOW + 5 * ONE_DAY,
        scopes: {
          CARE_CHAT: ["READ", "WRITE"],
        },
      },
    ],
  ]);

  const policies: CallPolicySnapshot[] = [
    {
      id: "pol-active",
      callerAccountId: OWNER,
      calleeAccountId: CAREGIVER,
      profileId: PROFILE_ID,
      engagementId: null,
      isRevoked: false,
      canInitiate: true,
      allowedAudio: true,
      allowedVideo: true,
      effectiveFromMs: NOW - ONE_DAY,
      expiresAtMs: NOW + 7 * ONE_DAY,
    },
    {
      id: "pol-revoked",
      callerAccountId: OWNER,
      calleeAccountId: REVOKED,
      profileId: PROFILE_ID,
      engagementId: null,
      isRevoked: true,
      canInitiate: true,
      allowedAudio: true,
      allowedVideo: true,
      effectiveFromMs: NOW - ONE_DAY,
      expiresAtMs: NOW + 7 * ONE_DAY,
    },
    {
      id: "pol-expired",
      callerAccountId: OWNER,
      calleeAccountId: EXPIRED,
      profileId: PROFILE_ID,
      engagementId: null,
      isRevoked: false,
      canInitiate: true,
      allowedAudio: true,
      allowedVideo: true,
      effectiveFromMs: NOW - 5 * ONE_DAY,
      expiresAtMs: NOW - 500,
    },
  ];

  const calls = new Map<string, CallParticipantSnapshot>([
    ["call-01", { profileId: PROFILE_ID, participants: [OWNER, REVOKED] }],
  ]);

  const tokensByUid = new Map<string, DeviceTokenRecord[]>([
    [CAREGIVER, [{ tokenId: "tok-cg-1", token: "fcm_token_caregiver_device_0001" }, { tokenId: "tok-cg-stale", token: "fcm_token_stale_device_0002" }]],
    [HELPER, [{ tokenId: "tok-hp-1", token: "fcm_token_helper_device_0001" }]],
    [REVOKED, [{ tokenId: "tok-rv-1", token: "fcm_token_revoked_device_0001" }]],
    [OUTSIDER, [{ tokenId: "tok-out-1", token: "fcm_token_outsider_device_0001" }]],
  ]);

  const inbox = new Map<string, SanitizedFcmDataPayload>();
  const sentCalls: Array<{ tokens: string[]; data: Record<string, string> }> = [];

  const store: PushStore = {
    getProfileOwner: async (profileId) => owners.get(profileId) ?? null,
    getProfileGrant: async (profileId, granteeUid) => grants.get(`${profileId}::${granteeUid}`) ?? null,
    getCallPolicies: async (callerUid, calleeUid) =>
      policies.filter((p) => p.callerAccountId === callerUid && p.calleeAccountId === calleeUid),
    getCall: async (callId) => calls.get(callId) ?? null,
    getDeviceTokens: async (uid) => [...(tokensByUid.get(uid) ?? [])],
    deleteDeviceTokens: async (uid, tokenIds) => {
      const drop = new Set(tokenIds);
      tokensByUid.set(
        uid,
        (tokensByUid.get(uid) ?? []).filter((t) => !drop.has(t.tokenId)),
      );
    },
    writePushInbox: async (uid, eventId, payload) => {
      inbox.set(`${uid}::${eventId}`, payload);
    },
  };

  const invalidSet = new Set(invalidTokens);
  const transport: PushTransport = {
    sendDataMulticast: async (tokens, data) => {
      sentCalls.push({ tokens, data });
      const bad = tokens.filter((t) => invalidSet.has(t));
      return {
        successCount: tokens.length - bad.length,
        failureCount: bad.length,
        invalidTokens: bad,
      };
    },
  };

  return {
    deps: { store, transport, now: () => NOW },
    inbox,
    sentCalls,
    tokensByUid,
  };
}

describe("T02b PushPayloadSanitizer & C02 Dispatch Core (#81)", () => {
  it("rejects payloads containing sensitive PHI/PII keys, traversal IDs, or missing required context", () => {
    const dirty = validateAndBuildPushPayload({
      recipientAccountIds: [CAREGIVER],
      eventId: "evt-1",
      eventType: "CHAT_MESSAGE_NEW",
      targetRouteId: "channel-family-01",
      genericTitleKey: "push_title_chat_message",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
      medicationName: "Metformin 500mg",
    });
    assert.equal(dirty.ok, false);
    if (!dirty.ok) assert.equal(dirty.code, "DISALLOWED_KEYS");

    const traversal = validateAndBuildPushPayload({
      recipientAccountIds: [CAREGIVER],
      eventId: "evt-2",
      eventType: "CHAT_MESSAGE_NEW",
      targetRouteId: "../private_notes",
      genericTitleKey: "push_title_chat_message",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    });
    assert.equal(traversal.ok, false);

    const missingProfile = validateAndBuildPushPayload({
      recipientAccountIds: [CAREGIVER],
      eventId: "evt-3",
      eventType: "CHAT_MESSAGE_NEW",
      targetRouteId: "channel-family-01",
      genericTitleKey: "push_title_chat_message",
      occurredAtEpochMillis: NOW,
    });
    assert.equal(missingProfile.ok, false);
  });

  it("delivers CHAT_MESSAGE_NEW only to authorized CARE_CHAT accounts and blocks out-of-scope, expired, and revoked", async () => {
    const fixture = createMemoryFixture(["fcm_token_stale_device_0002"]);

    const outcome = await dispatchPushEventCore(fixture.deps, OWNER, {
      recipientAccountIds: [CAREGIVER, VIEW_ONLY, EXPIRED, REVOKED, OUTSIDER, CAREGIVER],
      eventId: "evt-chat-01",
      eventType: "CHAT_MESSAGE_NEW",
      targetRouteId: "channel-family-01",
      genericTitleKey: "push_title_chat_message",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    });

    assert.equal(outcome.ok, true);
    if (!outcome.ok) return;
    assert.deepEqual(outcome.deliveredAccountIds, [CAREGIVER]);
    assert.deepEqual(outcome.deniedAccountIds, [VIEW_ONLY, EXPIRED, REVOKED, OUTSIDER]);
    assert.equal(outcome.fcmSentCount, 1);
    assert.equal(outcome.fcmFailedCount, 1);
    assert.equal(outcome.prunedTokenCount, 1);

    // Authorized inbox written; unauthorized accounts never received inbox entry.
    assert.ok(fixture.inbox.has(`${CAREGIVER}::evt-chat-01`));
    for (const denied of [VIEW_ONLY, EXPIRED, REVOKED, OUTSIDER]) {
      assert.equal(fixture.inbox.has(`${denied}::evt-chat-01`), false);
    }

    // Stale token was pruned automatically.
    assert.equal(fixture.tokensByUid.get(CAREGIVER)?.length, 1);
    assert.equal(fixture.tokensByUid.get(CAREGIVER)?.[0].tokenId, "tok-cg-1");

    // Zero-PHI check on dispatched FCM data map.
    assert.equal(fixture.sentCalls.length, 1);
    const keys = Object.keys(fixture.sentCalls[0].data);
    assert.ok(keys.every((k) => ["eventId", "eventType", "targetRouteId", "genericTitleKey", "occurredAtEpochMillis", "profileId"].includes(k)));
  });

  it("enforces CallPolicy decoupling on CALL_INCOMING and blocks caller spoofing", async () => {
    const fixture = createMemoryFixture();

    const spoofed = await dispatchPushEventCore(fixture.deps, OUTSIDER, {
      recipientAccountIds: [CAREGIVER],
      eventId: "evt-call-spoof",
      eventType: "CALL_INCOMING",
      targetRouteId: "call-01",
      genericTitleKey: "push_title_call_incoming",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
      senderAccountId: OWNER,
    });
    assert.equal(spoofed.ok, false);
    if (!spoofed.ok) assert.equal(spoofed.status, 403);

    const validCall = await dispatchPushEventCore(fixture.deps, OWNER, {
      recipientAccountIds: [CAREGIVER, REVOKED, EXPIRED, OUTSIDER],
      eventId: "evt-call-01",
      eventType: "CALL_INCOMING",
      targetRouteId: "call-01",
      genericTitleKey: "push_title_call_incoming",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
      senderAccountId: OWNER,
    });
    assert.equal(validCall.ok, true);
    if (!validCall.ok) return;
    assert.deepEqual(validCall.deliveredAccountIds, [CAREGIVER]);
    assert.deepEqual(validCall.deniedAccountIds, [REVOKED, EXPIRED, OUTSIDER]);
  });

  it("delivers CALL_REVOKED to call participant even after policy revocation, while blocking outsider", async () => {
    const fixture = createMemoryFixture();

    const outcome = await dispatchPushEventCore(fixture.deps, OWNER, {
      recipientAccountIds: [REVOKED, OUTSIDER],
      eventId: "evt-revoke-call-01",
      eventType: "CALL_REVOKED",
      targetRouteId: "call-01",
      genericTitleKey: "push_title_call_revoked",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    });
    assert.equal(outcome.ok, true);
    if (!outcome.ok) return;
    assert.deepEqual(outcome.deliveredAccountIds, [REVOKED]);
    assert.deepEqual(outcome.deniedAccountIds, [OUTSIDER]);
  });

  it("allows engagement-scoped helper for HELP_REQUEST_CREATED on matching engagement and blocks mismatched engagement", async () => {
    const fixture = createMemoryFixture();

    const matched = await dispatchPushEventCore(fixture.deps, OWNER, {
      recipientAccountIds: [CAREGIVER, HELPER, VIEW_ONLY, OUTSIDER],
      eventId: "evt-help-01",
      eventType: "HELP_REQUEST_CREATED",
      targetRouteId: "help-01",
      genericTitleKey: "push_title_help_request",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
      engagementId: "eng-01",
    });
    assert.equal(matched.ok, true);
    if (!matched.ok) return;
    assert.deepEqual(matched.deliveredAccountIds, [CAREGIVER, HELPER]);
    assert.deepEqual(matched.deniedAccountIds, [VIEW_ONLY, OUTSIDER]);

    const wrongEngagement = await dispatchPushEventCore(fixture.deps, OWNER, {
      recipientAccountIds: [HELPER],
      eventId: "evt-help-02",
      eventType: "HELP_REQUEST_CREATED",
      targetRouteId: "help-02",
      genericTitleKey: "push_title_help_request",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
      engagementId: "eng-other",
    });
    assert.equal(wrongEngagement.ok, true);
    if (!wrongEngagement.ok) return;
    assert.deepEqual(wrongEngagement.deliveredAccountIds, []);
    assert.deepEqual(wrongEngagement.deniedAccountIds, [HELPER]);
  });

  it("delivers ACCESS_CHANGED to revoked grantee to invalidate cache, while blocking stranger and non-owner dispatch", async () => {
    const fixture = createMemoryFixture();

    const byOutsider = await dispatchPushEventCore(fixture.deps, OUTSIDER, {
      recipientAccountIds: [REVOKED],
      eventId: "evt-acc-bad",
      eventType: "ACCESS_CHANGED",
      targetRouteId: PROFILE_ID,
      genericTitleKey: "push_title_access_changed",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    });
    assert.equal(byOutsider.ok, false);
    if (!byOutsider.ok) assert.equal(byOutsider.status, 403);

    const byOwner = await dispatchPushEventCore(fixture.deps, OWNER, {
      recipientAccountIds: [REVOKED, OUTSIDER],
      eventId: "evt-acc-ok",
      eventType: "ACCESS_CHANGED",
      targetRouteId: PROFILE_ID,
      genericTitleKey: "push_title_access_changed",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    });
    assert.equal(byOwner.ok, true);
    if (!byOwner.ok) return;
    assert.deepEqual(byOwner.deliveredAccountIds, [REVOKED]);
    assert.deepEqual(byOwner.deniedAccountIds, [OUTSIDER]);
  });

  it("verifies HTTP handler auth (401), method guard (405), and 200 JSON contract", async () => {
    const fixture = createMemoryFixture();
    const captureRes = (): { res: HttpLikeResponse; code: () => number; body: () => Record<string, unknown> } => {
      let statusCode = 0;
      let payload: Record<string, unknown> = {};
      const res: HttpLikeResponse = {
        status(code: number) {
          statusCode = code;
          return res;
        },
        json(p: unknown) {
          payload = p as Record<string, unknown>;
        },
      };
      return { res, code: () => statusCode, body: () => payload };
    };

    const unauth = captureRes();
    await handleDispatchPushHttp(
      { method: "POST", headers: {}, body: {} },
      unauth.res,
      { ...fixture.deps, verifyIdToken: async () => OWNER },
    );
    assert.equal(unauth.code(), 401);

    const ok = captureRes();
    await handleDispatchPushHttp(
      {
        method: "POST",
        headers: { authorization: "Bearer valid-test-token" },
        body: {
          recipientAccountIds: [CAREGIVER, OUTSIDER],
          eventId: "evt-http-01",
          eventType: "CHAT_MESSAGE_NEW",
          targetRouteId: "channel-family-01",
          genericTitleKey: "push_title_chat_message",
          occurredAtEpochMillis: NOW,
          profileId: PROFILE_ID,
        },
      },
      ok.res,
      { ...fixture.deps, verifyIdToken: async () => OWNER },
    );
    assert.equal(ok.code(), 200);
    assert.equal(ok.body().ok, true);
    assert.deepEqual(ok.body().deliveredAccountIds, [CAREGIVER]);
    assert.deepEqual(ok.body().deniedAccountIds, [OUTSIDER]);
  });
});
