import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  ChatRouteError,
  createChannelCore,
  inviteMemberCore,
  leaveChannelCore,
  listChannelsCore,
  publishMessageCore,
  respondInviteCore,
  setMuteCore,
  updateReadCursorCore,
  type ChannelInvite,
  type ChannelMember,
  type ChannelMeta,
  type ChatPushDispatcher,
  type ChatStore,
  type PublishedChatMessage,
} from "./chatCore";
import {
  downloadStorageObjectCore,
  extractChatDocumentIdFromObjectId,
  StorageRouteError,
  type StorageAuthStore,
  type StorageBucketAdapter,
  type StorageObjectMetadata,
} from "../g4_storage/storageCore";
import { grantAllowsScopeAction, isGrantActiveNow, type GrantSnapshot } from "../g4_push/pushCore";

function makeInMemoryChatStore() {
  const channels = new Map<string, ChannelMeta>();
  const members = new Map<string, Map<string, ChannelMember>>();
  const invites = new Map<string, Map<string, ChannelInvite>>();
  const messages = new Map<string, Map<string, PublishedChatMessage>>();
  const publishedSources = new Map<string, { createdByAccountId: string; sentAtEpochMillis: number }>();
  const cursors = new Map<string, number>();
  const profileOwners = new Map<string, string>([["p1", "owner"]]);
  const grants = new Map<string, Set<string>>();
  const engagements = new Map<string, { status: string; expiresAtEpochMillis: number | null }>();

  const store: ChatStore = {
    getProfileOwner: async (pid) => profileOwners.get(pid) ?? null,
    getEngagement: async (pid, eid) => engagements.get(`${pid}:${eid}`) ?? null,
    hasProfileScope: async (uid, pid, scope, action) => {
      if (profileOwners.get(pid) === uid) return true;
      return grants.get(`${uid}:${pid}:${scope}`)?.has(action) ?? false;
    },
    accountExists: async () => true,
    getChannel: async (cid) => channels.get(cid) ?? null,
    saveChannel: async (meta) => { channels.set(meta.channelId, meta); },
    getMember: async (cid, uid) => members.get(cid)?.get(uid) ?? null,
    listMembers: async (cid) => [...(members.get(cid)?.values() ?? [])],
    saveMember: async (cid, m) => {
      const map = members.get(cid) ?? new Map();
      map.set(m.accountId, m);
      members.set(cid, map);
    },
    getInvite: async (cid, uid) => invites.get(cid)?.get(uid) ?? null,
    listChannelInvites: async (cid) => [...(invites.get(cid)?.values() ?? [])],
    saveInvite: async (inv) => {
      const map = invites.get(inv.channelId) ?? new Map();
      map.set(inv.inviteeAccountId, inv);
      invites.set(inv.channelId, map);
    },
    listChannelsForMember: async (uid) => [...channels.values()].filter((c) => c.memberAccountIds.includes(uid)),
    listPendingInvitesForUser: async (uid) => {
      const res: ChannelInvite[] = [];
      for (const map of invites.values()) {
        for (const inv of map.values()) {
          if (inv.inviteeAccountId === uid && inv.status === "PENDING") res.push(inv);
        }
      }
      return res;
    },
    getMessage: async (cid, mid) => messages.get(cid)?.get(mid) ?? null,
    commitPublishedMessage: async (msg, pubs, lastPreview) => {
      const map = messages.get(msg.channelId) ?? new Map();
      if (map.has(msg.messageId)) return false;
      map.set(msg.messageId, msg);
      messages.set(msg.channelId, map);
      for (const p of pubs) {
        publishedSources.set(`${msg.channelId}/${p.sourceKey}`, {
          createdByAccountId: p.createdByAccountId,
          sentAtEpochMillis: p.sentAtEpochMillis,
        });
      }
      const ch = channels.get(msg.channelId);
      if (ch) {
        channels.set(msg.channelId, {
          ...ch,
          lastMessagePreview: lastPreview,
          lastMessageAtEpochMillis: msg.sentAtEpochMillis,
          lastMessageSenderId: msg.senderAccountId,
          updatedAtEpochMillis: msg.sentAtEpochMillis,
        });
      }
      return true;
    },
    updateReadCursor: async (cid, uid, ts) => {
      const key = `${cid}:${uid}`;
      const next = Math.max(cursors.get(key) ?? 0, ts);
      cursors.set(key, next);
      return next;
    },
    setMemberMuted: async (cid, uid, muted) => {
      const m = members.get(cid)?.get(uid);
      if (m) members.get(cid)!.set(uid, { ...m, muted });
    },
    getMemberReadCursor: async (cid, uid) => cursors.get(`${cid}:${uid}`) ?? 0,
    getChannelMessageCountSince: async (cid, sinceMs, excludeUid) =>
      [...(messages.get(cid)?.values() ?? [])].filter((m) => m.sentAtEpochMillis >= sinceMs && m.senderAccountId !== excludeUid).length,
  };

  return { store, grants, engagements, publishedSources };
}

describe("C25 chatCore (#134)", () => {
  it("enforces invite acceptance, max 6 members, idempotency, mute and Zero-PHI push", async () => {
    let clock = 1_000_000;
    const pushed: Array<{ recipients: string[]; messageId: string }> = [];
    const { store, publishedSources } = makeInMemoryChatStore();
    const push: ChatPushDispatcher = {
      async notifyChatMessageNew(params) {
        pushed.push({ recipients: params.recipientAccountIds, messageId: params.messageId });
        return params.recipientAccountIds.length;
      },
    };
    const deps = { store, push, now: () => clock, newChannelId: () => "ch-fam-1" };

    const created = await createChannelCore(deps, "owner", {
      type: "FAMILY",
      title: "Gia đình bà Lan",
      profileId: "p1",
      inviteAccountIds: ["u2", "u3"],
    });
    assert.equal(created.channel.channelId, "ch-fam-1");
    assert.deepEqual(created.invitedAccountIds, ["u2", "u3"]);

    // Accepting invite sets joinedAtEpochMillis to current clock
    clock = 1_005_000;
    const acc = await respondInviteCore(deps, "u2", { channelId: "ch-fam-1", decision: "ACCEPT" });
    assert.equal(acc.status, "ACCEPTED");
    assert.equal(acc.joinedAtEpochMillis, 1_005_000);

    // Mute u2 suppresses push for u2
    await setMuteCore(deps, "u2", { channelId: "ch-fam-1", muted: true });
    clock = 1_006_000;
    const first = await publishMessageCore(deps, "owner", {
      channelId: "ch-fam-1",
      clientMessageId: "msg-1",
      type: "MEDIA_IMAGE",
      mediaDocumentId: "doc-img-1",
      mediaSizeBytes: 1024,
      text: "Đơn thuốc mới",
    });
    assert.equal(first.deduplicated, false);
    assert.equal(first.pushedRecipients, 0);
    assert.ok(publishedSources.has("ch-fam-1/DOCUMENT:doc-img-1"));

    // Retry with same clientMessageId is idempotent
    const retry = await publishMessageCore(deps, "owner", {
      channelId: "ch-fam-1",
      clientMessageId: "msg-1",
      type: "MEDIA_IMAGE",
      mediaDocumentId: "doc-img-1",
      text: "Đơn thuốc mới",
    });
    assert.equal(retry.deduplicated, true);

    // Unmute u2 & verify Zero-PHI push + monotonic read cursor
    await setMuteCore(deps, "u2", { channelId: "ch-fam-1", muted: false });
    clock = 1_007_000;
    await publishMessageCore(deps, "owner", {
      channelId: "ch-fam-1",
      clientMessageId: "msg-2",
      type: "TEXT",
      text: "Đã cập nhật",
    });
    assert.equal(pushed.length, 1);
    assert.deepEqual(pushed[0].recipients, ["u2"]);

    const cur1 = await updateReadCursorCore(deps, "u2", { channelId: "ch-fam-1", lastReadAtEpochMillis: 1_007_000 });
    const cur2 = await updateReadCursorCore(deps, "u2", { channelId: "ch-fam-1", lastReadAtEpochMillis: 1_001_000 });
    assert.equal(cur1.lastReadAtEpochMillis, 1_007_000);
    assert.equal(cur2.lastReadAtEpochMillis, 1_007_000);

    // Exceeding 6 members fails
    await inviteMemberCore(deps, "owner", { channelId: "ch-fam-1", inviteeAccountId: "u4" });
    await inviteMemberCore(deps, "owner", { channelId: "ch-fam-1", inviteeAccountId: "u5" });
    await inviteMemberCore(deps, "owner", { channelId: "ch-fam-1", inviteeAccountId: "u6" });
    await assert.rejects(
      () => inviteMemberCore(deps, "owner", { channelId: "ch-fam-1", inviteeAccountId: "u7" }),
      (e: unknown) => e instanceof ChatRouteError && e.errorCode === "MEMBER_LIMIT_EXCEEDED",
    );

    // Leaving hides channel immediately
    await leaveChannelCore(deps, "u2", { channelId: "ch-fam-1" });
    const u2List = await listChannelsCore(deps, "u2");
    assert.equal(u2List.channels.length, 0);
  });

  it("blocks medical references when any channel member lacks READ scope and enforces media limits", async () => {
    const clock = 2_000_000;
    const { store } = makeInMemoryChatStore();
    const deps = { store, now: () => clock, newChannelId: () => "ch-fam-2" };

    await createChannelCore(deps, "owner", {
      type: "FAMILY",
      title: "Gia đình",
      profileId: "p1",
      inviteAccountIds: ["u-no-med"],
    });
    await respondInviteCore(deps, "u-no-med", { channelId: "ch-fam-2", decision: "ACCEPT" });

    await assert.rejects(
      () =>
        publishMessageCore(deps, "owner", {
          channelId: "ch-fam-2",
          clientMessageId: "med-ref-1",
          type: "DOCUMENT_REF",
          sourceRef: { sourceType: "DOCUMENT", sourceId: "doc-med-1", scope: "MEDICATION", profileId: "p1" },
        }),
      (e: unknown) => e instanceof ChatRouteError && e.errorCode === "RECIPIENT_MISSING_SCOPE",
    );

    await assert.rejects(
      () =>
        publishMessageCore(deps, "owner", {
          channelId: "ch-fam-2",
          clientMessageId: "vid-too-long",
          type: "MEDIA_VIDEO",
          mediaDocumentId: "doc-vid",
          mediaSizeBytes: 500_000,
          mediaDurationMs: 45_000,
        }),
      (e: unknown) => e instanceof ChatRouteError && e.errorCode === "MEDIA_TOO_LONG",
    );

    await assert.rejects(
      () =>
        publishMessageCore(deps, "owner", {
          channelId: "ch-fam-2",
          clientMessageId: "voice-too-long",
          type: "VOICE",
          mediaDocumentId: "doc-voice",
          mediaSizeBytes: 500_000,
          mediaDurationMs: 65_000,
        }),
      (e: unknown) => e instanceof ChatRouteError && e.errorCode === "MEDIA_TOO_LONG",
    );
  });

  it("storageCore (#146 parity) requires published_sources/DOCUMENT:{id} with sentAt >= joinedAt", async () => {
    let publishedSentAt: number | null = null;
    const meta: StorageObjectMetadata = {
      objectId: "att-chat-1",
      storagePath: "channel/ch-1/CARE_CHAT/att-chat-1",
      targetType: "CHANNEL",
      targetId: "ch-1",
      scope: "CARE_CHAT",
      engagementId: null,
      mimeType: "audio/mp4",
      sizeBytes: 120,
      sha256: "a".repeat(64),
      uploadedByUid: "owner",
      status: "ACTIVE",
      createdAtEpochMillis: 1_000_000,
      updatedAtEpochMillis: 1_000_000,
    };
    const store: StorageAuthStore = {
      getProfileOwner: async () => "owner",
      getHouseholdOwner: async () => null,
      getGrant: async () => null,
      isPairedDeviceActive: async () => false,
      getChannelMeta: async () => ({ channelId: "ch-1", type: "FAMILY", profileId: "p1", ownerAccountId: "owner" }),
      getChannelMember: async (_cid, uid) => ({
        accountId: uid,
        role: uid === "owner" ? "ADMIN" : "MEMBER",
        joinedAtEpochMillis: 1_500_000,
        removedAtEpochMillis: null,
      }),
      getPublishedSource: async (_cid, key) =>
        key === "DOCUMENT:att-chat-1" && publishedSentAt !== null
          ? { createdByAccountId: "owner", sentAtEpochMillis: publishedSentAt }
          : null,
      getObjectMetadata: async () => meta,
      saveObjectMetadata: async () => undefined,
      markObjectDeleted: async () => undefined,
    };
    const bucket: StorageBucketAdapter = {
      uploadObject: async () => undefined,
      createSignedDownloadUrl: async () => "https://example.invalid/signed",
      downloadObjectBytes: async () => Buffer.from("voice-bytes"),
      deleteObject: async () => undefined,
    };
    const deps = { store, bucket, now: () => 2_000_000 };

    // Unsent draft cannot be downloaded by other members
    await assert.rejects(
      () => downloadStorageObjectCore(deps, "u2", { objectId: "att-chat-1", mode: "proxy" }),
      (e: unknown) => e instanceof StorageRouteError && e.statusCode === 403,
    );

    // Sent before u2 joined -> still forbidden
    publishedSentAt = 1_200_000;
    await assert.rejects(
      () => downloadStorageObjectCore(deps, "u2", { objectId: "att-chat-1", mode: "proxy" }),
      (e: unknown) => e instanceof StorageRouteError && e.statusCode === 403,
    );

    // Sent after u2 joined -> allowed
    publishedSentAt = 1_600_000;
    const dl = await downloadStorageObjectCore(deps, "u2", { objectId: "att-chat-1", mode: "proxy" });
    assert.equal(dl.mode, "proxy");

    // #148 Blocker 1 regression: RenderSupabaseDocumentRemote uploads objectId as c01.{docId}@{rev}(.r{n})?
    assert.equal(extractChatDocumentIdFromObjectId("c01.chat-abc-123@1"), "chat-abc-123");
    assert.equal(extractChatDocumentIdFromObjectId("c01.chat-abc-123@2.r1"), "chat-abc-123");
    const encodedMeta: StorageObjectMetadata = { ...meta, objectId: "c01.att-chat-1@1.r1" };
    const encodedDeps = {
      ...deps,
      store: { ...store, getObjectMetadata: async () => encodedMeta },
    };
    const encodedDl = await downloadStorageObjectCore(encodedDeps, "u2", { objectId: "c01.att-chat-1@1.r1", mode: "proxy" });
    assert.equal(encodedDl.mode, "proxy");
  });

  it("blocks forged CALL_CARD, bypassed DOCUMENT_REF scope, and unauthorized DIRECT_1ON1 profileId (#148 Blocker 4)", async () => {
    const clock = 3_000_000;
    const { store } = makeInMemoryChatStore();
    store.getCallRecord = async (callId) =>
      callId === "call-real"
        ? { callId, participants: ["owner", "u2"], profileId: "p1", status: "ENDED", endReason: "COMPLETED", mediaType: "VIDEO" }
        : null;
    store.getAuthoritativeSource = async (_ch, profileId, sourceType, sourceId) =>
      sourceType === "DOCUMENT" && sourceId === "doc-secret" && profileId === "p1"
        ? { sourceType, sourceId, profileId: "p1", scope: "MEDICATION" }
        : null;
    const deps = { store, now: () => clock, newChannelId: () => "ch-sec" };

    // Unauthorized DIRECT_1ON1 binding to p1 must fail
    await assert.rejects(
      () =>
        createChannelCore(deps, "stranger", {
          type: "DIRECT_1ON1",
          title: "1-1",
          profileId: "p1",
          inviteAccountIds: ["owner"],
        }),
      (e: unknown) => e instanceof ChatRouteError && e.statusCode === 403,
    );

    await createChannelCore(deps, "owner", {
      type: "FAMILY",
      title: "Bảo mật",
      profileId: "p1",
      inviteAccountIds: ["u2"],
    });
    await respondInviteCore(deps, "u2", { channelId: "ch-sec", decision: "ACCEPT" });

    // DOCUMENT_REF trying to bypass scope check with scope=CARE_CHAT must still be rejected using authoritative scope=MEDICATION
    await assert.rejects(
      () =>
        publishMessageCore(deps, "owner", {
          channelId: "ch-sec",
          clientMessageId: "bypass-1",
          type: "DOCUMENT_REF",
          sourceRef: { sourceType: "DOCUMENT", sourceId: "doc-secret", scope: "CARE_CHAT", profileId: "p1" },
        }),
      (e: unknown) => e instanceof ChatRouteError && e.errorCode === "RECIPIENT_MISSING_SCOPE",
    );

    // CALL_CARD with unknown call must be rejected
    await assert.rejects(
      () =>
        publishMessageCore(deps, "owner", {
          channelId: "ch-sec",
          clientMessageId: "fake-call",
          type: "CALL_CARD",
          callId: "call-forged",
          callStatus: "IN_CALL",
        }),
      (e: unknown) => e instanceof ChatRouteError && e.statusCode === 403,
    );

    // Valid CALL_CARD overrides client status with server-authoritative status
    const publishedCall = await publishMessageCore(deps, "owner", {
      channelId: "ch-sec",
      clientMessageId: "real-call",
      type: "CALL_CARD",
      callId: "call-real",
      callStatus: "IN_CALL",
      callEndReason: "FAILED",
      callMediaType: "AUDIO",
    });
    assert.equal(publishedCall.message.callStatus, "ENDED");
    assert.equal(publishedCall.message.callEndReason, "COMPLETED");
    assert.equal(publishedCall.message.callMediaType, "VIDEO");
  });

  it("blocks engagement-scoped EXTERNAL_HELPER from creating unscoped FAMILY channel (#148 r2 Blocker 1)", async () => {
    const now = 4_000_000;
    const helperGrant: GrantSnapshot = {
      status: "ACTIVE",
      targetType: "PROFILE",
      profileId: "p1",
      ownerAccountId: "owner",
      granteeAccountId: "helper-eng-a",
      role: "EXTERNAL_HELPER",
      engagementId: "eng-A",
      scopes: { CARE_CHAT: ["READ", "WRITE"] },
      effectiveFromMs: now - 10_000,
      expiresAtMs: now + 60_000,
    };
    const { store } = makeInMemoryChatStore();
    store.hasProfileScope = async (uid, profileId, scope, action, nowMs, engagementId) => {
      if (uid === "owner" && profileId === "p1") return true;
      if (uid !== "helper-eng-a") return false;
      if (!isGrantActiveNow(helperGrant, profileId, "owner", uid, nowMs)) return false;
      if (helperGrant.role === "EXTERNAL_HELPER" && !engagementId) return false;
      return grantAllowsScopeAction(helperGrant, scope, action, engagementId ?? undefined);
    };
    store.getEngagement = async (pId, engId) =>
      pId === "p1" && engId === "eng-A" ? { status: "ACTIVE", expiresAtEpochMillis: now + 60_000 } : null;

    const deps = { store, now: () => now, newChannelId: () => "ch-hlp" };

    // Must reject unscoped FAMILY channel creation (no engagementId)
    await assert.rejects(
      () =>
        createChannelCore(deps, "helper-eng-a", {
          type: "FAMILY",
          title: "Kênh vĩnh viễn trái phép",
          profileId: "p1",
        }),
      (e: unknown) => e instanceof ChatRouteError && e.statusCode === 403,
    );

    // Must still allow scoped CARE_ENGAGEMENT channel for eng-A
    const scoped = await createChannelCore(deps, "helper-eng-a", {
      type: "CARE_ENGAGEMENT",
      title: "Đợt A",
      profileId: "p1",
      engagementId: "eng-A",
    });
    assert.equal(scoped.channel.type, "CARE_ENGAGEMENT");
    assert.equal(scoped.channel.engagementId, "eng-A");
  });
});
