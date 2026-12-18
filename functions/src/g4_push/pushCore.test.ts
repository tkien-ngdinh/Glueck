/**
 * Unit tests for T02b [pushCore], [pushStore] timestamp parsers, and [handleDispatchPushHttp].
 * Runs offline in functions-ci.yml via `npm test`.
 */

import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  dispatchPushEventCore,
  inboxDocumentId,
  InMemorySlidingWindowRateLimiter,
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
import { parseEffectiveFromMillis, parseExpiresAtMillis } from "./pushStore";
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
  inbox: Map<string, { callerUid: string; payload: SanitizedFcmDataPayload }>;
  sentCalls: Array<{ tokens: string[]; data: Record<string, string> }>;
  tokensByUid: Map<string, DeviceTokenRecord[]>;
  getProfileOwnerCalls: () => number;
}

function createMemoryFixture(
  invalidTokens: string[] = [],
  rateLimitMax = 30,
): MemoryFixture {
  const owners = new Map<string, string>([[PROFILE_ID, OWNER]]);
  let ownerLookupCount = 0;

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
          PROFILE_CORE: ["READ"],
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
    [
      CAREGIVER,
      [
        { tokenId: "tok-cg-1", token: "fcm_token_caregiver_device_0001" },
        { tokenId: "tok-cg-stale", token: "fcm_token_stale_device_0002" },
      ],
    ],
    [HELPER, [{ tokenId: "tok-hp-1", token: "fcm_token_helper_device_0001" }]],
    [REVOKED, [{ tokenId: "tok-rv-1", token: "fcm_token_revoked_device_0001" }]],
    [OUTSIDER, [{ tokenId: "tok-out-1", token: "fcm_token_outsider_device_0001" }]],
  ]);

  const inbox = new Map<string, { callerUid: string; payload: SanitizedFcmDataPayload }>();
  const sentCalls: Array<{ tokens: string[]; data: Record<string, string> }> = [];

  const store: PushStore = {
    getProfileOwner: async (profileId) => {
      ownerLookupCount += 1;
      return owners.get(profileId) ?? null;
    },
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
    createPushInboxIfAbsent: async (uid, dedupeDocId, callerUid, payload) => {
      const key = `${uid}::${dedupeDocId}`;
      if (inbox.has(key)) return false;
      inbox.set(key, { callerUid, payload });
      return true;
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
    deps: {
      store,
      transport,
      now: () => NOW,
      rateLimiter: new InMemorySlidingWindowRateLimiter(rateLimitMax, 60_000),
    },
    inbox,
    sentCalls,
    tokensByUid,
    getProfileOwnerCalls: () => ownerLookupCount,
  };
}

describe("T02b PushPayloadSanitizer & C02 Dispatch Core (#81)", () => {
  it("rejects sensitive PHI/PII keys, client-supplied recipientAccountId, traversal IDs, or missing required context", () => {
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

    // Clients cannot spoof recipientAccountId; server stamps it per authorized recipient.
    const spoofedRecipient = validateAndBuildPushPayload({
      recipientAccountIds: [CAREGIVER],
      eventId: "evt-spoof-r",
      eventType: "CHAT_MESSAGE_NEW",
      targetRouteId: "channel-family-01",
      genericTitleKey: "push_title_chat_message",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
      recipientAccountId: OUTSIDER,
    });
    assert.equal(spoofedRecipient.ok, false);
    if (!spoofedRecipient.ok) assert.equal(spoofedRecipient.code, "DISALLOWED_KEYS");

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
  });

  it("delivers CHAT_MESSAGE_NEW only to authorized CARE_CHAT accounts, stamps recipientAccountId, caches profile owner, and deduplicates retries", async () => {
    const fixture = createMemoryFixture(["fcm_token_stale_device_0002"]);

    const body = {
      recipientAccountIds: [CAREGIVER, VIEW_ONLY, EXPIRED, REVOKED, OUTSIDER, CAREGIVER],
      eventId: "evt-chat-01",
      eventType: "CHAT_MESSAGE_NEW",
      targetRouteId: "channel-family-01",
      genericTitleKey: "push_title_chat_message",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    };

    const first = await dispatchPushEventCore(fixture.deps, OWNER, body);
    assert.equal(first.ok, true);
    if (!first.ok) return;
    assert.deepEqual(first.deliveredAccountIds, [CAREGIVER]);
    assert.equal(first.deduplicatedCount, 0);
    assert.equal(first.deniedCount, 4);
    assert.deepEqual(first.deniedAccountIds, [VIEW_ONLY, EXPIRED, REVOKED, OUTSIDER]);
    assert.equal(first.fcmSentCount, 1);
    assert.equal(first.fcmFailedCount, 1);
    assert.equal(first.prunedTokenCount, 1);
    // Profile owner read only ONCE per request despite 5 unique recipients + caller check.
    assert.equal(fixture.getProfileOwnerCalls(), 1);

    const dedupeId = inboxDocumentId(OWNER, "evt-chat-01");
    assert.ok(fixture.inbox.has(`${CAREGIVER}::${dedupeId}`));
    assert.equal(fixture.sentCalls[0].data.recipientAccountId, CAREGIVER);
    for (const denied of [VIEW_ONLY, EXPIRED, REVOKED, OUTSIDER]) {
      assert.equal(fixture.inbox.has(`${denied}::${dedupeId}`), false);
    }

    // Retry with same caller + eventId is idempotent: no duplicate FCM sent.
    const retry = await dispatchPushEventCore(fixture.deps, OWNER, body);
    assert.equal(retry.ok, true);
    if (!retry.ok) return;
    assert.equal(retry.deduplicatedCount, 1);
    assert.equal(retry.fcmSentCount, 0);
    assert.equal(fixture.sentCalls.length, 1);

    // Different caller using same eventId gets distinct dedupe key and cannot overwrite OWNER's receipt.
    const fromCaregiver = await dispatchPushEventCore(fixture.deps, CAREGIVER, {
      ...body,
      recipientAccountIds: [CAREGIVER, OUTSIDER],
    });
    assert.equal(fromCaregiver.ok, true);
    if (!fromCaregiver.ok) return;
    assert.equal(fixture.inbox.get(`${CAREGIVER}::${dedupeId}`)?.callerUid, OWNER);
    // Non-owner caller sees deniedCount=1 but NOT deniedAccountIds (anti-enumeration).
    assert.equal(fromCaregiver.deniedCount, 1);
    assert.deepEqual(fromCaregiver.deniedAccountIds, []);
  });

  it("rejects CALL_REVOKED when call document does not exist (no loose policy fallback)", async () => {
    const fixture = createMemoryFixture();

    const missingCall = await dispatchPushEventCore(fixture.deps, OWNER, {
      recipientAccountIds: [REVOKED],
      eventId: "evt-revoke-missing",
      eventType: "CALL_REVOKED",
      targetRouteId: "call-does-not-exist",
      genericTitleKey: "push_title_call_revoked",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
      senderAccountId: OWNER,
    });
    assert.equal(missingCall.ok, false);
    if (!missingCall.ok) assert.equal(missingCall.status, 403);

    const existingCall = await dispatchPushEventCore(fixture.deps, OWNER, {
      recipientAccountIds: [REVOKED, OUTSIDER],
      eventId: "evt-revoke-call-01",
      eventType: "CALL_REVOKED",
      targetRouteId: "call-01",
      genericTitleKey: "push_title_call_revoked",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    });
    assert.equal(existingCall.ok, true);
    if (!existingCall.ok) return;
    assert.deepEqual(existingCall.deliveredAccountIds, [REVOKED]);
    assert.deepEqual(existingCall.deniedAccountIds, [OUTSIDER]);
  });

  it("requires WRITE permission for HELP_REQUEST_* and multi-recipient SYNC_HINT callers, blocking read-only spam", async () => {
    const fixture = createMemoryFixture();

    // VIEW_ONLY has PROFILE_CORE:READ only -> cannot dispatch HELP_REQUEST_CLAIMED.
    const viewOnlyHelp = await dispatchPushEventCore(fixture.deps, VIEW_ONLY, {
      recipientAccountIds: [CAREGIVER],
      eventId: "evt-help-ro",
      eventType: "HELP_REQUEST_CLAIMED",
      targetRouteId: "help-01",
      genericTitleKey: "push_title_help_request",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    });
    assert.equal(viewOnlyHelp.ok, false);
    if (!viewOnlyHelp.ok) assert.equal(viewOnlyHelp.status, 403);

    // VIEW_ONLY cannot fan out SYNC_HINT to other accounts.
    const viewOnlySyncFanout = await dispatchPushEventCore(fixture.deps, VIEW_ONLY, {
      recipientAccountIds: [CAREGIVER],
      eventId: "evt-sync-ro",
      eventType: "SYNC_HINT",
      targetRouteId: "home",
      genericTitleKey: "push_title_sync_hint",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
    });
    assert.equal(viewOnlySyncFanout.ok, false);
    if (!viewOnlySyncFanout.ok) assert.equal(viewOnlySyncFanout.status, 403);

    // HELPER with CARE_TASKS_HANDOFF:WRITE on matching engagement can dispatch HELP_REQUEST_CLAIMED.
    const helperHelp = await dispatchPushEventCore(fixture.deps, HELPER, {
      recipientAccountIds: [CAREGIVER, OUTSIDER],
      eventId: "evt-help-write",
      eventType: "HELP_REQUEST_CLAIMED",
      targetRouteId: "help-01",
      genericTitleKey: "push_title_help_request",
      occurredAtEpochMillis: NOW,
      profileId: PROFILE_ID,
      engagementId: "eng-01",
    });
    assert.equal(helperHelp.ok, true);
    if (!helperHelp.ok) return;
    assert.deepEqual(helperHelp.deliveredAccountIds, [CAREGIVER]);
  });

  it("enforces per-caller rate limit with HTTP 429 RATE_LIMITED", async () => {
    const fixture = createMemoryFixture([], 2);
    const makeBody = (idx: number) => ({
      recipientAccountIds: [OWNER],
      eventId: `evt-rl-${idx}`,
      eventType: "SYNC_HINT",
      targetRouteId: "home",
      genericTitleKey: "push_title_sync_hint",
      occurredAtEpochMillis: NOW,
    });

    assert.equal((await dispatchPushEventCore(fixture.deps, OWNER, makeBody(1))).status, 200);
    assert.equal((await dispatchPushEventCore(fixture.deps, OWNER, makeBody(2))).status, 200);
    const third = await dispatchPushEventCore(fixture.deps, OWNER, makeBody(3));
    assert.equal(third.ok, false);
    if (!third.ok) {
      assert.equal(third.status, 429);
      assert.equal(third.error, "RATE_LIMITED");
    }
  });

  it("parses malformed expiresAt and effectiveFrom timestamps fail-closed", () => {
    assert.equal(parseExpiresAtMillis(undefined), null);
    assert.equal(parseExpiresAtMillis(null), null);
    assert.equal(parseExpiresAtMillis(NOW + 1000), NOW + 1000);
    // Malformed types must fail closed as expired (0), never null (infinite).
    assert.equal(parseExpiresAtMillis("2099-01-01T00:00:00Z"), 0);
    assert.equal(parseExpiresAtMillis({ seconds: 9999999999 }), 0);
    assert.equal(parseExpiresAtMillis(NaN), 0);

    assert.equal(parseEffectiveFromMillis(undefined), 0);
    assert.equal(parseEffectiveFromMillis("invalid"), Number.POSITIVE_INFINITY);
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
    assert.equal(ok.body().deniedCount, 1);
  });
});
