/**
 * Firestore Admin adapter for C25 Chat & Channel Management (#134).
 */

import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { dispatchPushEventCore, grantAllowsScopeAction, isGrantActiveNow } from "../g4_push/pushCore";
import { firestorePushStore, selectRuntimePushTransport } from "../g4_push/pushStore";
import type {
  AuthoritativeCallRecord,
  AuthoritativeSourceRecord,
  ChannelInvite,
  ChannelMember,
  ChannelMemberRole,
  ChannelMeta,
  ChannelType,
  ChatPushDispatcher,
  ChatStore,
  PublishedChatMessage,
} from "./chatCore";

function toMillis(raw: unknown): number | null {
  if (raw instanceof Timestamp) return raw.toMillis();
  if (typeof raw === "number" && Number.isFinite(raw)) return raw;
  return null;
}

function asChannelType(raw: unknown): ChannelType {
  if (raw === "DIRECT_1ON1" || raw === "CARE_ENGAGEMENT") return raw;
  return "FAMILY";
}

function asRole(raw: unknown): ChannelMemberRole {
  if (raw === "READER" || raw === "ADMIN") return raw;
  return "MEMBER";
}

function parseChannelMeta(id: string, data: Record<string, unknown>): ChannelMeta {
  return {
    channelId: id,
    type: asChannelType(data.type),
    title: typeof data.title === "string" ? data.title : id,
    profileId: typeof data.profileId === "string" && data.profileId.length > 0 ? data.profileId : null,
    engagementId: typeof data.engagementId === "string" && data.engagementId.length > 0 ? data.engagementId : null,
    ownerAccountId: typeof data.ownerAccountId === "string" ? data.ownerAccountId : "",
    closed: data.closed === true,
    expiresAtEpochMillis: toMillis(data.expiresAtEpochMillis),
    memberAccountIds: Array.isArray(data.memberAccountIds)
      ? data.memberAccountIds.filter((v): v is string => typeof v === "string")
      : [],
    createdAtEpochMillis: toMillis(data.createdAtEpochMillis) ?? 0,
    updatedAtEpochMillis: toMillis(data.updatedAtEpochMillis) ?? 0,
    lastMessagePreview: typeof data.lastMessagePreview === "string" ? data.lastMessagePreview : null,
    lastMessageAtEpochMillis: toMillis(data.lastMessageAtEpochMillis),
    lastMessageSenderId: typeof data.lastMessageSenderId === "string" ? data.lastMessageSenderId : null,
  };
}

function parseMember(id: string, data: Record<string, unknown>): ChannelMember {
  return {
    accountId: id,
    role: asRole(data.role),
    joinedAtEpochMillis: toMillis(data.joinedAtEpochMillis) ?? 0,
    removedAtEpochMillis: toMillis(data.removedAtEpochMillis),
    muted: data.muted === true,
  };
}

function parseInvite(data: Record<string, unknown>): ChannelInvite {
  const status =
    data.status === "ACCEPTED" ? "ACCEPTED" : data.status === "DECLINED" ? "DECLINED" : "PENDING";
  return {
    channelId: typeof data.channelId === "string" ? data.channelId : "",
    channelTitle: typeof data.channelTitle === "string" ? data.channelTitle : "",
    channelType: asChannelType(data.channelType),
    inviteeAccountId: typeof data.inviteeAccountId === "string" ? data.inviteeAccountId : "",
    invitedByAccountId: typeof data.invitedByAccountId === "string" ? data.invitedByAccountId : "",
    role: asRole(data.role),
    status,
    createdAtEpochMillis: toMillis(data.createdAtEpochMillis) ?? 0,
    respondedAtEpochMillis: toMillis(data.respondedAtEpochMillis),
  };
}

export function firestoreChatStore(): ChatStore {
  const db = getFirestore();
  const pushStore = firestorePushStore();

  return {
    getProfileOwner: (profileId) => pushStore.getProfileOwner(profileId),

    async getEngagement(profileId, engagementId) {
      const snap = await db.collection("profiles").doc(profileId).collection("engagements").doc(engagementId).get();
      if (!snap.exists) return null;
      const d = snap.data() ?? {};
      return {
        status: typeof d.status === "string" ? d.status : "",
        expiresAtEpochMillis: toMillis(d.expiresAtEpochMillis ?? d.endAtEpochMillis ?? d.expiresAt),
      };
    },

    async hasProfileScope(uid, profileId, scope, action, nowMs, engagementId) {
      const owner = await pushStore.getProfileOwner(profileId);
      if (!owner) return false;
      if (owner === uid) return true;
      const grant = await pushStore.getProfileGrant(profileId, uid);
      if (!isGrantActiveNow(grant, profileId, owner, uid, nowMs)) return false;
      // Never allow an engagement-scoped EXTERNAL_HELPER to satisfy an unscoped check (e.g. FAMILY channel creation).
      if (grant.role === "EXTERNAL_HELPER" && !engagementId) return false;
      return grantAllowsScopeAction(grant, scope, action, engagementId ?? undefined);
    },

    async getCallRecord(callId): Promise<AuthoritativeCallRecord | null> {
      const snap = await db.collection("calls").doc(callId).get();
      if (!snap.exists) return null;
      const d = snap.data() ?? {};
      const participants = Array.isArray(d.participants)
        ? d.participants.filter((v): v is string => typeof v === "string")
        : [];
      return {
        callId: snap.id,
        participants,
        profileId: typeof d.profileId === "string" && d.profileId.length > 0 ? d.profileId : null,
        status: typeof d.status === "string" ? d.status : "ENDED",
        endReason: typeof d.endReason === "string" ? d.endReason : null,
        mediaType: typeof d.mediaType === "string" ? d.mediaType : "AUDIO",
      };
    },

    async getAuthoritativeSource(channelId, profileId, sourceType, sourceId): Promise<AuthoritativeSourceRecord | null> {
      if (sourceType === "DOCUMENT") {
        // Check profile-scoped document first when profileId is available
        if (profileId) {
          const pSnap = await db.collection("profiles").doc(profileId).collection("documents").doc(sourceId).get();
          if (pSnap.exists) {
            const scope = typeof pSnap.get("scope") === "string" ? (pSnap.get("scope") as string) : "PROFILE_CORE";
            return { sourceType, sourceId, profileId, scope };
          }
        }
        // Channel-scoped media attachment
        const cSnap = await db.collection("care_chat_channels").doc(channelId).collection("documents").doc(sourceId).get();
        if (cSnap.exists) {
          return { sourceType, sourceId, profileId: null, scope: "CARE_CHAT" };
        }
        return null;
      }
      if (sourceType === "CARE_TASK" && profileId) {
        const tSnap = await db.collection("profiles").doc(profileId).collection("care_tasks").doc(sourceId).get();
        if (tSnap.exists) {
          return { sourceType, sourceId, profileId, scope: "CARE_TASKS_HANDOFF" };
        }
        return null;
      }
      return null;
    },

    async accountExists(uid) {
      const snap = await db.collection("users").doc(uid).get();
      return snap.exists;
    },

    async getChannel(channelId) {
      const snap = await db.collection("care_chat_channels").doc(channelId).get();
      return snap.exists ? parseChannelMeta(snap.id, snap.data() ?? {}) : null;
    },

    async saveChannel(meta) {
      await db.collection("care_chat_channels").doc(meta.channelId).set({
        ...meta,
        serverUpdatedAt: FieldValue.serverTimestamp(),
      });
    },

    async getMember(channelId, accountId) {
      const snap = await db.collection("care_chat_channels").doc(channelId).collection("members").doc(accountId).get();
      return snap.exists ? parseMember(snap.id, snap.data() ?? {}) : null;
    },

    async listMembers(channelId) {
      const snap = await db.collection("care_chat_channels").doc(channelId).collection("members").get();
      return snap.docs.map((d) => parseMember(d.id, d.data()));
    },

    async saveMember(channelId, member) {
      await db.collection("care_chat_channels").doc(channelId).collection("members").doc(member.accountId).set({
        ...member,
        serverUpdatedAt: FieldValue.serverTimestamp(),
      });
    },

    async getInvite(channelId, inviteeAccountId) {
      const snap = await db.collection("care_chat_channels").doc(channelId).collection("invites").doc(inviteeAccountId).get();
      return snap.exists ? parseInvite(snap.data() ?? {}) : null;
    },

    async listChannelInvites(channelId) {
      const snap = await db.collection("care_chat_channels").doc(channelId).collection("invites").get();
      return snap.docs.map((d) => parseInvite(d.data()));
    },

    async saveInvite(invite) {
      await db.collection("care_chat_channels").doc(invite.channelId).collection("invites").doc(invite.inviteeAccountId).set({
        ...invite,
        serverUpdatedAt: FieldValue.serverTimestamp(),
      });
    },

    async listChannelsForMember(uid) {
      const snap = await db.collection("care_chat_channels").where("memberAccountIds", "array-contains", uid).get();
      return snap.docs.map((d) => parseChannelMeta(d.id, d.data()));
    },

    async listPendingInvitesForUser(uid) {
      const snap = await db
        .collectionGroup("invites")
        .where("inviteeAccountId", "==", uid)
        .where("status", "==", "PENDING")
        .get();
      return snap.docs.map((d) => parseInvite(d.data()));
    },

    async getMessage(channelId, messageId) {
      const snap = await db.collection("care_chat_channels").doc(channelId).collection("messages").doc(messageId).get();
      return snap.exists ? (snap.data() as PublishedChatMessage) : null;
    },

    async commitPublishedMessage(message, publishedSources, lastPreview) {
      const channelRef = db.collection("care_chat_channels").doc(message.channelId);
      const msgRef = channelRef.collection("messages").doc(message.messageId);
      return db.runTransaction(async (tx) => {
        const existing = await tx.get(msgRef);
        if (existing.exists) return false;
        tx.create(msgRef, {
          ...message,
          serverSentAt: FieldValue.serverTimestamp(),
        });
        for (const pub of publishedSources) {
          tx.set(channelRef.collection("published_sources").doc(pub.sourceKey), {
            createdByAccountId: pub.createdByAccountId,
            sentAtEpochMillis: pub.sentAtEpochMillis,
            serverPublishedAt: FieldValue.serverTimestamp(),
          });
        }
        tx.update(channelRef, {
          lastMessagePreview: lastPreview,
          lastMessageAtEpochMillis: message.sentAtEpochMillis,
          lastMessageSenderId: message.senderAccountId,
          updatedAtEpochMillis: message.sentAtEpochMillis,
          serverUpdatedAt: FieldValue.serverTimestamp(),
        });
        return true;
      });
    },

    async updateReadCursor(channelId, accountId, lastReadAtEpochMillis) {
      const ref = db.collection("care_chat_channels").doc(channelId).collection("read_cursors").doc(accountId);
      return db.runTransaction(async (tx) => {
        const snap = await tx.get(ref);
        const current = snap.exists ? toMillis(snap.get("lastReadAtEpochMillis")) ?? 0 : 0;
        const next = Math.max(current, lastReadAtEpochMillis);
        tx.set(ref, {
          accountId,
          lastReadAtEpochMillis: next,
          serverUpdatedAt: FieldValue.serverTimestamp(),
        });
        return next;
      });
    },

    async setMemberMuted(channelId, accountId, muted) {
      const ref = db.collection("care_chat_channels").doc(channelId).collection("members").doc(accountId);
      await ref.update({ muted, serverUpdatedAt: FieldValue.serverTimestamp() });
      await db.collection("care_chat_channels").doc(channelId).collection("member_prefs").doc(accountId).set({
        accountId,
        muted,
        serverUpdatedAt: FieldValue.serverTimestamp(),
      });
    },

    async getMemberReadCursor(channelId, accountId) {
      const snap = await db.collection("care_chat_channels").doc(channelId).collection("read_cursors").doc(accountId).get();
      return snap.exists ? toMillis(snap.get("lastReadAtEpochMillis")) ?? 0 : 0;
    },

    async getChannelMessageCountSince(channelId, sinceMs, excludeSenderUid) {
      const snap = await db
        .collection("care_chat_channels")
        .doc(channelId)
        .collection("messages")
        .where("sentAtEpochMillis", ">=", sinceMs)
        .orderBy("sentAtEpochMillis", "desc")
        .limit(50)
        .get();
      return snap.docs.filter((d) => d.get("senderAccountId") !== excludeSenderUid).length;
    },
  };
}

export function defaultChatPushDispatcher(): ChatPushDispatcher {
  return {
    async notifyChatMessageNew({ callerUid, channelId, profileId, engagementId, messageId, recipientAccountIds, occurredAtEpochMillis }) {
      const outcome = await dispatchPushEventCore(
        {
          store: firestorePushStore(),
          transport: selectRuntimePushTransport(),
          now: Date.now,
        },
        callerUid,
        {
          recipientAccountIds,
          eventId: `c25-${messageId}`,
          eventType: "CHAT_MESSAGE_NEW",
          targetRouteId: channelId,
          genericTitleKey: "push_title_chat_message",
          occurredAtEpochMillis,
          ...(profileId ? { profileId } : {}),
          ...(engagementId ? { engagementId } : {}),
        },
      );
      if (!outcome.ok) return 0;
      return outcome.deliveredAccountIds.length;
    },
  };
}
