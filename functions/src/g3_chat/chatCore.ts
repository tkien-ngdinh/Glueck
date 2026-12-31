/**
 * Pure server-authoritative C25 Chat & Channel Management core (#134).
 *
 * Security invariants:
 * - Zero client privilege escalation: channel creation, membership, invites, leaving,
 *   and `published_sources/{sourceType}:{sourceId}` publication run only here.
 * - Max 6 active/pending accounts per channel in demo scope.
 * - New members only see messages with `sentAtEpochMillis >= joinedAtEpochMillis`.
 * - Medical/document/task cards verify READ access for EVERY active channel member before commit;
 *   if any member lacks scope, returns 403 `RECIPIENT_MISSING_SCOPE` without opening access.
 * - Message publishing is idempotent by `(senderUid, clientMessageId)`.
 * - Push payload for `CHAT_MESSAGE_NEW` is Zero-PHI (opaque IDs and generic title key only).
 */

import { createHash, randomUUID } from "crypto";

export const MAX_CHANNEL_MEMBERS = 6;
export const MAX_TEXT_LENGTH = 800;
export const MAX_IMAGE_BYTES = 5 * 1024 * 1024;
export const MAX_VIDEO_BYTES = 20 * 1024 * 1024;
export const MAX_VIDEO_DURATION_MS = 30_000;
export const MAX_VOICE_BYTES = 5 * 1024 * 1024;
export const MAX_VOICE_DURATION_MS = 60_000;

export type ChannelType = "FAMILY" | "DIRECT_1ON1" | "CARE_ENGAGEMENT";
export type ChannelMemberRole = "READER" | "MEMBER" | "ADMIN";
export type ChatMessageType =
  | "TEXT"
  | "MEDIA_IMAGE"
  | "MEDIA_VIDEO"
  | "VOICE"
  | "DOCUMENT_REF"
  | "TASK_REF"
  | "LOCATION_CARD"
  | "CALL_CARD";

export interface ChannelMeta {
  channelId: string;
  type: ChannelType;
  title: string;
  profileId: string | null;
  engagementId: string | null;
  ownerAccountId: string;
  closed: boolean;
  expiresAtEpochMillis: number | null;
  memberAccountIds: string[];
  createdAtEpochMillis: number;
  updatedAtEpochMillis: number;
  lastMessagePreview: string | null;
  lastMessageAtEpochMillis: number | null;
  lastMessageSenderId: string | null;
}

export interface ChannelMember {
  accountId: string;
  role: ChannelMemberRole;
  joinedAtEpochMillis: number;
  removedAtEpochMillis: number | null;
  muted: boolean;
}

export interface ChannelInvite {
  channelId: string;
  channelTitle: string;
  channelType: ChannelType;
  inviteeAccountId: string;
  invitedByAccountId: string;
  role: ChannelMemberRole;
  status: "PENDING" | "ACCEPTED" | "DECLINED";
  createdAtEpochMillis: number;
  respondedAtEpochMillis: number | null;
}

export interface ChatMessageSourceRef {
  sourceType: string;
  sourceId: string;
  scope?: string | null;
  profileId?: string | null;
}

export interface PublishedChatMessage {
  messageId: string;
  channelId: string;
  clientMessageId: string;
  senderAccountId: string;
  type: ChatMessageType;
  text: string | null;
  replyToMessageId: string | null;
  mediaDocumentId: string | null;
  mediaMimeType: string | null;
  mediaSizeBytes: number | null;
  mediaDurationMs: number | null;
  sourceRef: ChatMessageSourceRef | null;
  locationShareId: string | null;
  callId: string | null;
  callStatus: string | null;
  callEndReason: string | null;
  callMediaType: string | null;
  sentAtEpochMillis: number;
}

export interface AuthoritativeCallRecord {
  callId: string;
  participants: string[];
  profileId: string | null;
  status: string;
  endReason: string | null;
  mediaType: string;
}

export interface AuthoritativeSourceRecord {
  sourceType: string;
  sourceId: string;
  profileId: string | null;
  scope: string;
}

export interface ChatStore {
  getProfileOwner(profileId: string): Promise<string | null>;
  getEngagement(profileId: string, engagementId: string): Promise<{ status: string; expiresAtEpochMillis: number | null } | null>;
  hasProfileScope(uid: string, profileId: string, scope: string, action: "READ" | "WRITE", nowMs: number, engagementId?: string | null): Promise<boolean>;
  getCallRecord?(callId: string): Promise<AuthoritativeCallRecord | null>;
  getAuthoritativeSource?(channelId: string, profileId: string | null, sourceType: string, sourceId: string): Promise<AuthoritativeSourceRecord | null>;
  accountExists(uid: string): Promise<boolean>;
  getChannel(channelId: string): Promise<ChannelMeta | null>;
  saveChannel(meta: ChannelMeta): Promise<void>;
  getMember(channelId: string, accountId: string): Promise<ChannelMember | null>;
  listMembers(channelId: string): Promise<ChannelMember[]>;
  saveMember(channelId: string, member: ChannelMember): Promise<void>;
  getInvite(channelId: string, inviteeAccountId: string): Promise<ChannelInvite | null>;
  listChannelInvites(channelId: string): Promise<ChannelInvite[]>;
  saveInvite(invite: ChannelInvite): Promise<void>;
  listChannelsForMember(uid: string): Promise<ChannelMeta[]>;
  listPendingInvitesForUser(uid: string): Promise<ChannelInvite[]>;
  getMessage(channelId: string, messageId: string): Promise<PublishedChatMessage | null>;
  commitPublishedMessage(
    message: PublishedChatMessage,
    publishedSources: Array<{ sourceKey: string; createdByAccountId: string; sentAtEpochMillis: number }>,
    lastPreview: string,
  ): Promise<boolean>;
  updateReadCursor(channelId: string, accountId: string, lastReadAtEpochMillis: number): Promise<number>;
  setMemberMuted(channelId: string, accountId: string, muted: boolean): Promise<void>;
  getMemberReadCursor(channelId: string, accountId: string): Promise<number>;
  getChannelMessageCountSince?(channelId: string, sinceMs: number, excludeSenderUid: string): Promise<number>;
}

export interface ChatPushDispatcher {
  notifyChatMessageNew(params: {
    callerUid: string;
    channelId: string;
    profileId: string | null;
    engagementId: string | null;
    messageId: string;
    recipientAccountIds: string[];
    occurredAtEpochMillis: number;
  }): Promise<number>;
}

export interface ChatCoreDeps {
  store: ChatStore;
  push?: ChatPushDispatcher;
  now?: () => number;
  newChannelId?: () => string;
}

export class ChatRouteError extends Error {
  constructor(
    public readonly statusCode: number,
    public readonly errorCode: string,
    public readonly contractError: string,
    message: string,
  ) {
    super(message);
    this.name = "ChatRouteError";
  }
}

const VALID_ID = /^[A-Za-z0-9._:-]{1,128}$/;

function requireOpaqueId(raw: unknown, field: string): string {
  if (typeof raw !== "string" || !VALID_ID.test(raw.trim())) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", `Invalid ${field}.`);
  }
  return raw.trim();
}

function optionalOpaqueId(raw: unknown, field: string): string | null {
  if (raw === undefined || raw === null || raw === "") return null;
  return requireOpaqueId(raw, field);
}

function optionalCleanText(raw: unknown, maxLen: number, field: string): string | null {
  if (raw === undefined || raw === null) return null;
  if (typeof raw !== "string") {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", `Invalid ${field}.`);
  }
  const trimmed = raw.trim();
  if (trimmed.length === 0) return null;
  if (trimmed.length > maxLen) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", `${field} exceeds ${maxLen} characters.`);
  }
  return trimmed;
}

function parseChannelType(raw: unknown): ChannelType {
  if (raw === "FAMILY" || raw === "DIRECT_1ON1" || raw === "CARE_ENGAGEMENT") return raw;
  throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "type must be FAMILY, DIRECT_1ON1, or CARE_ENGAGEMENT.");
}

function parseRole(raw: unknown, fallback: ChannelMemberRole = "MEMBER"): ChannelMemberRole {
  if (raw === undefined || raw === null || raw === "") return fallback;
  if (raw === "READER" || raw === "MEMBER" || raw === "ADMIN") return raw;
  throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "role must be READER, MEMBER, or ADMIN.");
}

function parseMessageType(raw: unknown): ChatMessageType {
  const valid: ChatMessageType[] = [
    "TEXT",
    "MEDIA_IMAGE",
    "MEDIA_VIDEO",
    "VOICE",
    "DOCUMENT_REF",
    "TASK_REF",
    "LOCATION_CARD",
    "CALL_CARD",
  ];
  if (typeof raw === "string" && (valid as string[]).includes(raw)) {
    return raw as ChatMessageType;
  }
  throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Unsupported message type.");
}

export function deterministicMessageId(senderUid: string, clientMessageId: string): string {
  return createHash("sha256").update(`${senderUid}:${clientMessageId}`).digest("hex").slice(0, 32);
}

function isMemberActive(member: ChannelMember | null, nowMs: number): member is ChannelMember {
  return (
    member !== null &&
    member.removedAtEpochMillis === null &&
    member.joinedAtEpochMillis > 0 &&
    member.joinedAtEpochMillis <= nowMs
  );
}

async function assertChannelActive(
  store: ChatStore,
  channel: ChannelMeta,
  nowMs: number,
): Promise<void> {
  if (channel.closed) {
    throw new ChatRouteError(403, "CHANNEL_CLOSED", "Forbidden", "Channel has been closed.");
  }
  if (channel.type === "CARE_ENGAGEMENT") {
    if (!channel.profileId || !channel.engagementId) {
      throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Engagement channel is missing bindings.");
    }
    if (channel.expiresAtEpochMillis === null || channel.expiresAtEpochMillis <= nowMs) {
      throw new ChatRouteError(403, "GRANT_EXPIRED", "Expired", "Engagement channel has expired.");
    }
    const eng = await store.getEngagement(channel.profileId, channel.engagementId);
    if (!eng || (eng.status !== "AGREED" && eng.status !== "ACTIVE")) {
      throw new ChatRouteError(403, "ENGAGEMENT_INACTIVE", "Forbidden", "Linked engagement is no longer active.");
    }
  }
}

function buildPreview(type: ChatMessageType, text: string | null): string {
  if (text && text.length > 0) return text.slice(0, 80);
  switch (type) {
    case "MEDIA_IMAGE": return "[Ảnh]";
    case "MEDIA_VIDEO": return "[Video ngắn]";
    case "VOICE": return "[Tin nhắn thoại]";
    case "DOCUMENT_REF": return "[Tài liệu]";
    case "TASK_REF": return "[Công việc]";
    case "LOCATION_CARD": return "[Vị trí]";
    case "CALL_CARD": return "[Cuộc gọi]";
    default: return "";
  }
}

function isSourceMedicalOrScoped(sourceRef: ChatMessageSourceRef): boolean {
  const scope = sourceRef.scope?.trim();
  return Boolean(scope && scope !== "CARE_CHAT");
}

export async function createChannelCore(
  deps: ChatCoreDeps,
  actorUid: string,
  body: Record<string, unknown>,
): Promise<{ channel: ChannelMeta; invitedAccountIds: string[] }> {
  const nowMs = (deps.now ?? Date.now)();
  const type = parseChannelType(body.type);
  const title = optionalCleanText(body.title, 80, "title");
  if (!title) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Channel title is required.");
  }

  const profileId = optionalOpaqueId(body.profileId, "profileId");
  const engagementId = optionalOpaqueId(body.engagementId, "engagementId");
  const rawInvitees = Array.isArray(body.inviteAccountIds) ? body.inviteAccountIds : [];
  const invitees = [...new Set(
    rawInvitees
      .filter((v): v is string => typeof v === "string")
      .map((v) => v.trim())
      .filter((v) => v.length > 0 && v !== actorUid),
  )];
  for (const uid of invitees) {
    if (!VALID_ID.test(uid)) {
      throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Invalid invitee account ID.");
    }
  }
  if (1 + invitees.length > MAX_CHANNEL_MEMBERS) {
    throw new ChatRouteError(400, "MEMBER_LIMIT_EXCEEDED", "InvalidInput", `Channels support at most ${MAX_CHANNEL_MEMBERS} members.`);
  }
  if (type === "DIRECT_1ON1" && invitees.length !== 1) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "DIRECT_1ON1 channel requires exactly 1 invitee.");
  }

  let expiresAtEpochMillis: number | null = null;
  if (type === "FAMILY") {
    if (!profileId) {
      throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "FAMILY channel requires profileId.");
    }
    const allowed = await deps.store.hasProfileScope(actorUid, profileId, "CARE_CHAT", "WRITE", nowMs);
    if (!allowed) {
      throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Missing CARE_CHAT WRITE permission on profile.");
    }
  } else if (type === "DIRECT_1ON1") {
    // Do not bind an arbitrary profileId to a 1-1 channel unless caller has verified CARE_CHAT access on it.
    if (profileId) {
      const allowed = await deps.store.hasProfileScope(actorUid, profileId, "CARE_CHAT", "READ", nowMs);
      if (!allowed) {
        throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Cannot bind a DIRECT_1ON1 channel to a profile you cannot access.");
      }
    }
  } else if (type === "CARE_ENGAGEMENT") {
    if (!profileId || !engagementId) {
      throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "CARE_ENGAGEMENT channel requires profileId and engagementId.");
    }
    const eng = await deps.store.getEngagement(profileId, engagementId);
    if (!eng || (eng.status !== "AGREED" && eng.status !== "ACTIVE")) {
      throw new ChatRouteError(403, "ENGAGEMENT_INACTIVE", "Forbidden", "Engagement must be AGREED or ACTIVE.");
    }
    if (eng.expiresAtEpochMillis !== null && eng.expiresAtEpochMillis <= nowMs) {
      throw new ChatRouteError(403, "GRANT_EXPIRED", "Expired", "Engagement has expired.");
    }
    expiresAtEpochMillis = eng.expiresAtEpochMillis ?? (nowMs + 30 * 24 * 60 * 60 * 1000);
    const allowed = await deps.store.hasProfileScope(actorUid, profileId, "CARE_CHAT", "WRITE", nowMs, engagementId);
    if (!allowed) {
      throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Missing CARE_CHAT WRITE permission for engagement.");
    }
  }

  const channelId = optionalOpaqueId(body.channelId, "channelId") ?? (deps.newChannelId ?? (() => `ch-${randomUUID().slice(0, 12)}`))();
  const existing = await deps.store.getChannel(channelId);
  if (existing) {
    if (existing.ownerAccountId === actorUid && existing.type === type && existing.title === title) {
      return { channel: existing, invitedAccountIds: [] };
    }
    throw new ChatRouteError(409, "CHANNEL_EXISTS", "Conflict", "Channel ID already exists.");
  }

  const meta: ChannelMeta = {
    channelId,
    type,
    title,
    profileId,
    engagementId,
    ownerAccountId: actorUid,
    closed: false,
    expiresAtEpochMillis,
    memberAccountIds: [actorUid],
    createdAtEpochMillis: nowMs,
    updatedAtEpochMillis: nowMs,
    lastMessagePreview: null,
    lastMessageAtEpochMillis: null,
    lastMessageSenderId: null,
  };
  await deps.store.saveChannel(meta);
  await deps.store.saveMember(channelId, {
    accountId: actorUid,
    role: "ADMIN",
    joinedAtEpochMillis: nowMs,
    removedAtEpochMillis: null,
    muted: false,
  });

  const invitedAccountIds: string[] = [];
  for (const inviteeUid of invitees) {
    await deps.store.saveInvite({
      channelId,
      channelTitle: title,
      channelType: type,
      inviteeAccountId: inviteeUid,
      invitedByAccountId: actorUid,
      role: "MEMBER",
      status: "PENDING",
      createdAtEpochMillis: nowMs,
      respondedAtEpochMillis: null,
    });
    invitedAccountIds.push(inviteeUid);
  }
  return { channel: meta, invitedAccountIds };
}

export async function inviteMemberCore(
  deps: ChatCoreDeps,
  actorUid: string,
  body: Record<string, unknown>,
): Promise<{ invite: ChannelInvite }> {
  const nowMs = (deps.now ?? Date.now)();
  const channelId = requireOpaqueId(body.channelId, "channelId");
  const inviteeUid = requireOpaqueId(body.inviteeAccountId, "inviteeAccountId");
  const role = parseRole(body.role, "MEMBER");

  const channel = await deps.store.getChannel(channelId);
  if (!channel) throw new ChatRouteError(404, "NOT_FOUND", "NotFound", "Channel not found.");
  await assertChannelActive(deps.store, channel, nowMs);
  if (channel.type === "DIRECT_1ON1") {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Cannot invite additional members to a 1-1 channel.");
  }

  const actorMember = await deps.store.getMember(channelId, actorUid);
  if (!isMemberActive(actorMember, nowMs) || actorMember.role !== "ADMIN") {
    throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Only channel administrators can invite members.");
  }
  if (inviteeUid === actorUid) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Cannot invite yourself.");
  }
  const existingMember = await deps.store.getMember(channelId, inviteeUid);
  if (isMemberActive(existingMember, nowMs)) {
    throw new ChatRouteError(409, "ALREADY_MEMBER", "Conflict", "User is already an active member.");
  }

  const activeMembers = (await deps.store.listMembers(channelId)).filter((m) => isMemberActive(m, nowMs));
  const pendingInvites = (await deps.store.listChannelInvites(channelId)).filter((i) => i.status === "PENDING");
  if (activeMembers.length + pendingInvites.filter((i) => i.inviteeAccountId !== inviteeUid).length + 1 > MAX_CHANNEL_MEMBERS) {
    throw new ChatRouteError(400, "MEMBER_LIMIT_EXCEEDED", "InvalidInput", `Channels support at most ${MAX_CHANNEL_MEMBERS} members.`);
  }

  const invite: ChannelInvite = {
    channelId,
    channelTitle: channel.title,
    channelType: channel.type,
    inviteeAccountId: inviteeUid,
    invitedByAccountId: actorUid,
    role,
    status: "PENDING",
    createdAtEpochMillis: nowMs,
    respondedAtEpochMillis: null,
  };
  await deps.store.saveInvite(invite);
  return { invite };
}

export async function respondInviteCore(
  deps: ChatCoreDeps,
  actorUid: string,
  body: Record<string, unknown>,
): Promise<{ status: "ACCEPTED" | "DECLINED"; joinedAtEpochMillis: number | null }> {
  const nowMs = (deps.now ?? Date.now)();
  const channelId = requireOpaqueId(body.channelId, "channelId");
  const decision = body.decision;
  if (decision !== "ACCEPT" && decision !== "DECLINE") {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "decision must be ACCEPT or DECLINE.");
  }

  const channel = await deps.store.getChannel(channelId);
  if (!channel) throw new ChatRouteError(404, "NOT_FOUND", "NotFound", "Channel not found.");
  const invite = await deps.store.getInvite(channelId, actorUid);
  if (!invite || invite.status !== "PENDING") {
    throw new ChatRouteError(404, "INVITE_NOT_FOUND", "NotFound", "No pending invite found.");
  }

  if (decision === "DECLINE") {
    await deps.store.saveInvite({ ...invite, status: "DECLINED", respondedAtEpochMillis: nowMs });
    return { status: "DECLINED", joinedAtEpochMillis: null };
  }

  await assertChannelActive(deps.store, channel, nowMs);
  if (channel.type === "CARE_ENGAGEMENT" && channel.profileId && channel.engagementId) {
    const allowed = await deps.store.hasProfileScope(actorUid, channel.profileId, "CARE_CHAT", "READ", nowMs, channel.engagementId);
    if (!allowed) {
      throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Missing C02 CARE_CHAT grant to join engagement channel.");
    }
  }

  // Re-joining or accepting sets joinedAtEpochMillis = nowMs so older history stays hidden.
  await deps.store.saveMember(channelId, {
    accountId: actorUid,
    role: invite.role,
    joinedAtEpochMillis: nowMs,
    removedAtEpochMillis: null,
    muted: false,
  });
  await deps.store.saveInvite({ ...invite, status: "ACCEPTED", respondedAtEpochMillis: nowMs });
  const nextMembers = [...new Set([...channel.memberAccountIds, actorUid])];
  await deps.store.saveChannel({
    ...channel,
    memberAccountIds: nextMembers,
    updatedAtEpochMillis: nowMs,
  });
  return { status: "ACCEPTED", joinedAtEpochMillis: nowMs };
}

export async function leaveChannelCore(
  deps: ChatCoreDeps,
  actorUid: string,
  body: Record<string, unknown>,
): Promise<{ leftAtEpochMillis: number }> {
  const nowMs = (deps.now ?? Date.now)();
  const channelId = requireOpaqueId(body.channelId, "channelId");
  const targetUid = optionalOpaqueId(body.memberAccountId, "memberAccountId") ?? actorUid;

  const channel = await deps.store.getChannel(channelId);
  if (!channel) throw new ChatRouteError(404, "NOT_FOUND", "NotFound", "Channel not found.");
  const actorMember = await deps.store.getMember(channelId, actorUid);
  if (!isMemberActive(actorMember, nowMs)) {
    throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Not an active member of this channel.");
  }
  if (targetUid !== actorUid && actorMember.role !== "ADMIN") {
    throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Only channel administrators can remove others.");
  }
  const targetMember = await deps.store.getMember(channelId, targetUid);
  if (!targetMember || targetMember.removedAtEpochMillis !== null || targetMember.joinedAtEpochMillis <= 0 || targetMember.joinedAtEpochMillis > nowMs) {
    return { leftAtEpochMillis: targetMember?.removedAtEpochMillis ?? nowMs };
  }

  await deps.store.saveMember(channelId, {
    ...targetMember,
    removedAtEpochMillis: nowMs,
  });
  await deps.store.saveChannel({
    ...channel,
    memberAccountIds: channel.memberAccountIds.filter((uid) => uid !== targetUid),
    updatedAtEpochMillis: nowMs,
  });
  return { leftAtEpochMillis: nowMs };
}

export async function listChannelsCore(
  deps: ChatCoreDeps,
  actorUid: string,
): Promise<{
  channels: Array<ChannelMeta & { myRole: ChannelMemberRole; joinedAtEpochMillis: number; muted: boolean; lastReadAtEpochMillis: number; unreadCount: number }>;
  pendingInvites: ChannelInvite[];
}> {
  const nowMs = (deps.now ?? Date.now)();
  const rawChannels = await deps.store.listChannelsForMember(actorUid);
  const channels = [];
  for (const ch of rawChannels) {
    if (ch.closed) continue;
    const member = await deps.store.getMember(ch.channelId, actorUid);
    if (!isMemberActive(member, nowMs)) continue;
    if (ch.type === "CARE_ENGAGEMENT") {
      if (!ch.profileId || !ch.engagementId || ch.expiresAtEpochMillis === null || ch.expiresAtEpochMillis <= nowMs) {
        continue;
      }
      const eng = await deps.store.getEngagement(ch.profileId, ch.engagementId);
      if (!eng || (eng.status !== "AGREED" && eng.status !== "ACTIVE")) continue;
    }
    const lastRead = await deps.store.getMemberReadCursor(ch.channelId, actorUid);
    const effectiveSince = Math.max(member.joinedAtEpochMillis, lastRead + 1);
    const unreadCount = deps.store.getChannelMessageCountSince
      ? await deps.store.getChannelMessageCountSince(ch.channelId, effectiveSince, actorUid)
      : 0;
    channels.push({
      ...ch,
      myRole: member.role,
      joinedAtEpochMillis: member.joinedAtEpochMillis,
      muted: member.muted,
      lastReadAtEpochMillis: lastRead,
      unreadCount,
    });
  }
  channels.sort((a, b) => (b.lastMessageAtEpochMillis ?? b.createdAtEpochMillis) - (a.lastMessageAtEpochMillis ?? a.createdAtEpochMillis));
  const pendingInvites = await deps.store.listPendingInvitesForUser(actorUid);
  return { channels, pendingInvites };
}

export async function publishMessageCore(
  deps: ChatCoreDeps,
  actorUid: string,
  body: Record<string, unknown>,
): Promise<{ message: PublishedChatMessage; deduplicated: boolean; pushedRecipients: number }> {
  const nowMs = (deps.now ?? Date.now)();
  const channelId = requireOpaqueId(body.channelId, "channelId");
  const clientMessageId = requireOpaqueId(body.clientMessageId, "clientMessageId");
  const type = parseMessageType(body.type);
  const text = optionalCleanText(body.text, MAX_TEXT_LENGTH, "text");
  const replyToMessageId = optionalOpaqueId(body.replyToMessageId, "replyToMessageId");
  const mediaDocumentId = optionalOpaqueId(body.mediaDocumentId, "mediaDocumentId");
  const mediaMimeType = optionalCleanText(body.mediaMimeType, 80, "mediaMimeType");
  const mediaSizeBytes = typeof body.mediaSizeBytes === "number" && Number.isFinite(body.mediaSizeBytes) ? Math.floor(body.mediaSizeBytes) : null;
  const mediaDurationMs = typeof body.mediaDurationMs === "number" && Number.isFinite(body.mediaDurationMs) ? Math.floor(body.mediaDurationMs) : null;
  const locationShareId = optionalOpaqueId(body.locationShareId, "locationShareId");
  const callId = optionalOpaqueId(body.callId, "callId");
  const callStatus = optionalCleanText(body.callStatus, 40, "callStatus");
  const callEndReason = optionalCleanText(body.callEndReason, 40, "callEndReason");
  const callMediaType = optionalCleanText(body.callMediaType, 20, "callMediaType");

  if (type === "TEXT" && !text) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "TEXT message requires non-empty text.");
  }
  if (type === "MEDIA_IMAGE") {
    if (!mediaDocumentId) throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "MEDIA_IMAGE requires mediaDocumentId.");
    if (mediaSizeBytes !== null && (mediaSizeBytes <= 0 || mediaSizeBytes > MAX_IMAGE_BYTES)) {
      throw new ChatRouteError(400, "MEDIA_TOO_LARGE", "InvalidInput", "Image exceeds 5 MB limit.");
    }
  }
  if (type === "MEDIA_VIDEO") {
    if (!mediaDocumentId) throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "MEDIA_VIDEO requires mediaDocumentId.");
    if (mediaSizeBytes !== null && (mediaSizeBytes <= 0 || mediaSizeBytes > MAX_VIDEO_BYTES)) {
      throw new ChatRouteError(400, "MEDIA_TOO_LARGE", "InvalidInput", "Video exceeds 20 MB limit.");
    }
    if (mediaDurationMs !== null && (mediaDurationMs <= 0 || mediaDurationMs > MAX_VIDEO_DURATION_MS)) {
      throw new ChatRouteError(400, "MEDIA_TOO_LONG", "InvalidInput", "Video exceeds 30s limit.");
    }
  }
  if (type === "VOICE") {
    if (!mediaDocumentId) throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "VOICE requires mediaDocumentId.");
    if (mediaSizeBytes !== null && (mediaSizeBytes <= 0 || mediaSizeBytes > MAX_VOICE_BYTES)) {
      throw new ChatRouteError(400, "MEDIA_TOO_LARGE", "InvalidInput", "Voice note exceeds 5 MB limit.");
    }
    if (mediaDurationMs !== null && (mediaDurationMs <= 0 || mediaDurationMs > MAX_VOICE_DURATION_MS)) {
      throw new ChatRouteError(400, "MEDIA_TOO_LONG", "InvalidInput", "Voice note exceeds 60s limit.");
    }
  }
  if (type === "LOCATION_CARD" && !locationShareId) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "LOCATION_CARD requires locationShareId.");
  }
  if (type === "CALL_CARD" && !callId) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "CALL_CARD requires callId.");
  }

  let sourceRef: ChatMessageSourceRef | null = null;
  if (body.sourceRef && typeof body.sourceRef === "object" && !Array.isArray(body.sourceRef)) {
    const raw = body.sourceRef as Record<string, unknown>;
    const sourceType = requireOpaqueId(raw.sourceType, "sourceRef.sourceType");
    const sourceId = requireOpaqueId(raw.sourceId, "sourceRef.sourceId");
    const scope = optionalCleanText(raw.scope, 64, "sourceRef.scope");
    const srcProfileId = optionalOpaqueId(raw.profileId, "sourceRef.profileId");
    sourceRef = { sourceType, sourceId, scope, profileId: srcProfileId };
  }
  if ((type === "DOCUMENT_REF" || type === "TASK_REF") && !sourceRef) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", `${type} requires sourceRef.`);
  }

  const channel = await deps.store.getChannel(channelId);
  if (!channel) throw new ChatRouteError(404, "NOT_FOUND", "NotFound", "Channel not found.");
  await assertChannelActive(deps.store, channel, nowMs);

  const actorMember = await deps.store.getMember(channelId, actorUid);
  if (!isMemberActive(actorMember, nowMs) || actorMember.role === "READER") {
    throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Not allowed to post in this channel.");
  }
  if (channel.type === "CARE_ENGAGEMENT" && channel.profileId && channel.engagementId) {
    const canWrite = await deps.store.hasProfileScope(actorUid, channel.profileId, "CARE_CHAT", "WRITE", nowMs, channel.engagementId);
    if (!canWrite) {
      throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Missing CARE_CHAT WRITE grant.");
    }
  }

  const messageId = deterministicMessageId(actorUid, clientMessageId);
  const existing = await deps.store.getMessage(channelId, messageId);
  if (existing) {
    if (existing.senderAccountId === actorUid && existing.clientMessageId === clientMessageId) {
      return { message: existing, deduplicated: true, pushedRecipients: 0 };
    }
    throw new ChatRouteError(409, "MESSAGE_ID_CONFLICT", "Conflict", "clientMessageId already used for another message.");
  }

  // Verify CALL_CARD against authoritative server calls/{callId}; never trust client call status/reason.
  let effectiveCallStatus: string | null = callStatus;
  let effectiveCallEndReason: string | null = callEndReason;
  let effectiveCallMediaType: string | null = callMediaType;
  if (type === "CALL_CARD") {
    if (!callId) {
      throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "CALL_CARD requires callId.");
    }
    if (deps.store.getCallRecord) {
      const callRecord = await deps.store.getCallRecord(callId);
      if (!callRecord || !callRecord.participants.includes(actorUid)) {
        throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Only participants of a valid call may post its call card.");
      }
      effectiveCallStatus = callRecord.status;
      effectiveCallEndReason = callRecord.endReason;
      effectiveCallMediaType = callRecord.mediaType;
    } else {
      throw new ChatRouteError(503, "CHAT_UNAVAILABLE", "Retryable", "Call verification store unavailable.");
    }
  }

  // Enforce C02 READ permission for ALL active channel members when attaching a medical/profile reference.
  // Always prefer authoritative Firestore document/task scope over client-supplied `sourceRef.scope`.
  const activeMembers = (await deps.store.listMembers(channelId)).filter((m) => isMemberActive(m, nowMs));
  let effectiveSourceRef: ChatMessageSourceRef | null = sourceRef;
  if (sourceRef && (type === "DOCUMENT_REF" || type === "TASK_REF" || isSourceMedicalOrScoped(sourceRef))) {
    const requestedProfileId = sourceRef.profileId ?? channel.profileId;
    if (deps.store.getAuthoritativeSource) {
      const authSource = await deps.store.getAuthoritativeSource(
        channelId,
        requestedProfileId,
        sourceRef.sourceType,
        sourceRef.sourceId,
      );
      if (!authSource) {
        throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Referenced document or task not found or inaccessible.");
      }
      effectiveSourceRef = {
        sourceType: authSource.sourceType,
        sourceId: authSource.sourceId,
        scope: authSource.scope,
        profileId: authSource.profileId,
      };
    } else if (!sourceRef.scope) {
      throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Scoped reference requires authoritative scope.");
    }

    if (effectiveSourceRef && isSourceMedicalOrScoped(effectiveSourceRef)) {
      const targetProfileId = effectiveSourceRef.profileId ?? channel.profileId;
      if (!targetProfileId || !effectiveSourceRef.scope) {
        throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Scoped reference requires profileId and scope.");
      }
      for (const member of activeMembers) {
        const canRead = await deps.store.hasProfileScope(
          member.accountId,
          targetProfileId,
          effectiveSourceRef.scope,
          "READ",
          nowMs,
          channel.engagementId,
        );
        if (!canRead) {
          throw new ChatRouteError(
            403,
            "RECIPIENT_MISSING_SCOPE",
            "Forbidden",
            "A channel member lacks permission to view this medical reference. Choose a more restricted channel.",
          );
        }
      }
    }
  }

  const message: PublishedChatMessage = {
    messageId,
    channelId,
    clientMessageId,
    senderAccountId: actorUid,
    type,
    text,
    replyToMessageId,
    mediaDocumentId,
    mediaMimeType,
    mediaSizeBytes,
    mediaDurationMs,
    sourceRef: effectiveSourceRef,
    locationShareId,
    callId,
    callStatus: effectiveCallStatus,
    callEndReason: effectiveCallEndReason,
    callMediaType: effectiveCallMediaType,
    sentAtEpochMillis: nowMs,
  };

  const publishedSources: Array<{ sourceKey: string; createdByAccountId: string; sentAtEpochMillis: number }> = [];
  if (mediaDocumentId) {
    publishedSources.push({
      sourceKey: `DOCUMENT:${mediaDocumentId}`,
      createdByAccountId: actorUid,
      sentAtEpochMillis: nowMs,
    });
  }
  if (effectiveSourceRef) {
    const key = `${effectiveSourceRef.sourceType}:${effectiveSourceRef.sourceId}`;
    if (!publishedSources.some((p) => p.sourceKey === key)) {
      publishedSources.push({
        sourceKey: key,
        createdByAccountId: actorUid,
        sentAtEpochMillis: nowMs,
      });
    }
  }

  const created = await deps.store.commitPublishedMessage(message, publishedSources, buildPreview(type, text));
  if (!created) {
    const stored = await deps.store.getMessage(channelId, messageId);
    return { message: stored ?? message, deduplicated: true, pushedRecipients: 0 };
  }

  // Zero-PHI push notification to active, unmuted recipients (excluding sender).
  const recipients = activeMembers
    .filter((m) => m.accountId !== actorUid && !m.muted)
    .map((m) => m.accountId);
  let pushedRecipients = 0;
  if (deps.push && recipients.length > 0 && channel.profileId) {
    pushedRecipients = await deps.push
      .notifyChatMessageNew({
        callerUid: actorUid,
        channelId,
        profileId: channel.profileId,
        engagementId: channel.engagementId,
        messageId,
        recipientAccountIds: recipients,
        occurredAtEpochMillis: nowMs,
      })
      .catch(() => 0);
  }

  return { message, deduplicated: false, pushedRecipients };
}

export async function updateReadCursorCore(
  deps: ChatCoreDeps,
  actorUid: string,
  body: Record<string, unknown>,
): Promise<{ lastReadAtEpochMillis: number }> {
  const nowMs = (deps.now ?? Date.now)();
  const channelId = requireOpaqueId(body.channelId, "channelId");
  const rawTs = body.lastReadAtEpochMillis;
  if (typeof rawTs !== "number" || !Number.isFinite(rawTs) || rawTs <= 0) {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "Invalid lastReadAtEpochMillis.");
  }
  const channel = await deps.store.getChannel(channelId);
  if (!channel) throw new ChatRouteError(404, "NOT_FOUND", "NotFound", "Channel not found.");
  const member = await deps.store.getMember(channelId, actorUid);
  if (!isMemberActive(member, nowMs)) {
    throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Not an active member.");
  }
  const clamped = Math.min(Math.floor(rawTs), nowMs);
  const effective = await deps.store.updateReadCursor(channelId, actorUid, clamped);
  return { lastReadAtEpochMillis: effective };
}

export async function setMuteCore(
  deps: ChatCoreDeps,
  actorUid: string,
  body: Record<string, unknown>,
): Promise<{ muted: boolean }> {
  const nowMs = (deps.now ?? Date.now)();
  const channelId = requireOpaqueId(body.channelId, "channelId");
  if (typeof body.muted !== "boolean") {
    throw new ChatRouteError(400, "INVALID_PAYLOAD", "InvalidInput", "muted must be a boolean.");
  }
  const member = await deps.store.getMember(channelId, actorUid);
  if (!isMemberActive(member, nowMs)) {
    throw new ChatRouteError(403, "FORBIDDEN", "Forbidden", "Not an active member.");
  }
  await deps.store.setMemberMuted(channelId, actorUid, body.muted);
  return { muted: body.muted };
}
