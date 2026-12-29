/**
 * Deep regression tests for PR #143 review feedback (#129):
 * covers cross-family call termination, storage overwrite isolation,
 * channel membership rules, two-phase upload cleanup, auth-before-body,
 * Unicode Vietnamese AI safety filter, truncation handling, and summary cache isolation.
 */

import { deleteApp, getApps, initializeApp } from "firebase-admin/app";
import { createEngagementIdResolver, defaultCallRouteDeps } from "../g1_rtc/callRoutes";
import * as assert from "node:assert/strict";
import * as http from "node:http";
import { test } from "node:test";
import { createHash } from "node:crypto";
import {
  deleteStorageObjectCore,
  downloadStorageObjectCore,
  StorageRouteError,
  uploadStorageObjectCore,
  type ChannelMemberSnapshot,
  type ChannelMetaSnapshot,
  type StorageAuthStore,
  type StorageBucketAdapter,
  type StorageGrantSnapshot,
  type StorageObjectMetadata,
} from "./storageCore";
import {
  InMemorySummaryCache,
  runAssistantGatewayCore,
  summarizeArticleCore,
  type AiCompletionRequest,
} from "../g5_ai/aiCore";
import { createGeminiModelClient } from "../g5_ai/geminiClient";
import { callMatchesEngagement, createEngagementClosureRoutes } from "../g4_push/engagementClosureRoute";
import { createStandalonePushServer } from "../g4_push/standaloneServer";
import { createStorageRoutes } from "./storageRoutes";

const NOW = 1_800_000_000_000;

function makeInMemoryStorageDeps(options?: {
  failActiveSave?: boolean;
  failBucketUpload?: boolean;
  engagementStatus?: string | null;
}) {
  const objects = new Map<string, StorageObjectMetadata>();
  const bucketFiles = new Map<string, Buffer>();
  const deletedPaths: string[] = [];
  const grants = new Map<string, StorageGrantSnapshot>();
  const channels = new Map<string, ChannelMetaSnapshot>();
  const members = new Map<string, ChannelMemberSnapshot>();

  const store: StorageAuthStore = {
    async getProfileOwner(id) {
      return id === "p1" ? "owner-1" : null;
    },
    async getHouseholdOwner(id) {
      return id === "hh-1" ? "owner-1" : null;
    },
    async getGrant(type, targetId, uid) {
      return grants.get(`${type}__${targetId}__${uid}`) ?? null;
    },
    async isPairedDeviceActive() {
      return true;
    },
    async getChannelMeta(channelId) {
      return channels.get(channelId) ?? null;
    },
    async getChannelMember(channelId, accountId) {
      return members.get(`${channelId}__${accountId}`) ?? null;
    },
    async getEngagementStatus() {
      return options?.engagementStatus === undefined ? "ACTIVE" : options.engagementStatus;
    },
    async getObjectMetadata(objectId) {
      return objects.get(objectId) ?? null;
    },
    async createObjectMetadataIfAbsent(meta) {
      if (objects.has(meta.objectId)) return false;
      objects.set(meta.objectId, { ...meta });
      return true;
    },
    async saveObjectMetadata(meta) {
      if (options?.failActiveSave && meta.status === "ACTIVE") {
        throw new Error("Simulated Firestore write failure");
      }
      objects.set(meta.objectId, { ...meta });
    },
    async markObjectDeleted(objectId, _uid, nowMs) {
      const cur = objects.get(objectId);
      if (cur) objects.set(objectId, { ...cur, status: "DELETED", updatedAtEpochMillis: nowMs });
    },
  };

  const bucket: StorageBucketAdapter = {
    async uploadObject(path, bytes) {
      if (options?.failBucketUpload) throw new Error("Simulated bucket upload failure");
      bucketFiles.set(path, Buffer.from(bytes));
    },
    async createSignedDownloadUrl(path, ttl) {
      return `https://example.supabase.co/signed/${encodeURIComponent(path)}?exp=${ttl}`;
    },
    async downloadObjectBytes(path) {
      const b = bucketFiles.get(path);
      if (!b) throw new StorageRouteError(404, "NOT_FOUND", "NotFound", "missing");
      return b;
    },
    async deleteObject(path) {
      deletedPaths.push(path);
      bucketFiles.delete(path);
    },
  };

  return { store, bucket, objects, bucketFiles, deletedPaths, grants, channels, members };
}

test("Item 5: helper of engagement A cannot overwrite engagement B objectId or steal uploader ownership", async () => {
  const ctx = makeInMemoryStorageDeps();
  ctx.grants.set("PROFILE__p1__helper-a", {
    targetType: "PROFILE",
    profileId: "p1",
    ownerAccountId: "owner-1",
    granteeAccountId: "helper-a",
    role: "EXTERNAL_HELPER",
    status: "ACTIVE",
    engagementId: "eng-A",
    pairedDeviceId: null,
    effectiveFromMs: NOW - 10_000,
    expiresAtMs: NOW + 60_000,
    scopes: { VISITS_REPORTS: ["READ", "WRITE"] },
  });
  ctx.grants.set("PROFILE__p1__helper-b", {
    targetType: "PROFILE",
    profileId: "p1",
    ownerAccountId: "owner-1",
    granteeAccountId: "helper-b",
    role: "EXTERNAL_HELPER",
    status: "ACTIVE",
    engagementId: "eng-B",
    pairedDeviceId: null,
    effectiveFromMs: NOW - 10_000,
    expiresAtMs: NOW + 60_000,
    scopes: { VISITS_REPORTS: ["READ", "WRITE"] },
  });

  const payload = Buffer.from("doc-B-bytes").toString("base64");
  await uploadStorageObjectCore(
    { store: ctx.store, bucket: ctx.bucket, now: () => NOW },
    "helper-b",
    { objectId: "doc-shared", targetType: "PROFILE", targetId: "p1", scope: "VISITS_REPORTS", engagementId: "eng-B", mimeType: "text/plain", contentBase64: payload },
  );

  // Helper A tries to overwrite doc-shared with eng-A
  await assert.rejects(
    () => uploadStorageObjectCore(
      { store: ctx.store, bucket: ctx.bucket, now: () => NOW + 1 },
      "helper-a",
      { objectId: "doc-shared", targetType: "PROFILE", targetId: "p1", scope: "VISITS_REPORTS", engagementId: "eng-A", mimeType: "text/plain", contentBase64: Buffer.from("evil").toString("base64") },
    ),
    (err: unknown) => err instanceof StorageRouteError && err.statusCode === 403,
  );
  assert.equal(ctx.objects.get("doc-shared")?.engagementId, "eng-B");
  assert.equal(ctx.objects.get("doc-shared")?.uploadedByUid, "helper-b");

  // Channel attachment: u2 cannot overwrite or delete u1's objectId
  ctx.channels.set("ch-fam", { channelId: "ch-fam", type: "FAMILY", profileId: "p1", ownerAccountId: "owner-1", closed: false });
  ctx.members.set("ch-fam__u1", { accountId: "u1", role: "MEMBER", joinedAtEpochMillis: NOW - 5000, removedAtEpochMillis: null });
  ctx.members.set("ch-fam__u2", { accountId: "u2", role: "MEMBER", joinedAtEpochMillis: NOW - 5000, removedAtEpochMillis: null });

  await uploadStorageObjectCore(
    { store: ctx.store, bucket: ctx.bucket, now: () => NOW },
    "u1",
    { objectId: "att-1", targetType: "CHANNEL", targetId: "ch-fam", scope: "CARE_CHAT", mimeType: "text/plain", contentBase64: payload },
  );
  await assert.rejects(
    () => uploadStorageObjectCore(
      { store: ctx.store, bucket: ctx.bucket, now: () => NOW + 1 },
      "u2",
      { objectId: "att-1", targetType: "CHANNEL", targetId: "ch-fam", scope: "CARE_CHAT", mimeType: "text/plain", contentBase64: Buffer.from("hijack").toString("base64") },
    ),
    (err: unknown) => err instanceof StorageRouteError && err.statusCode === 403,
  );
  await assert.rejects(
    () => deleteStorageObjectCore({ store: ctx.store, bucket: ctx.bucket, now: () => NOW + 2 }, "u2", { objectId: "att-1" }),
    (err: unknown) => err instanceof StorageRouteError && err.statusCode === 403,
  );
});

test("Item 6: channel rules match Android channelItemAllowed & activeChannelMember", async () => {
  const ctx = makeInMemoryStorageDeps({ engagementStatus: "ACTIVE" });
  ctx.channels.set("ch-eng", {
    channelId: "ch-eng",
    type: "CARE_ENGAGEMENT",
    profileId: "p1",
    ownerAccountId: "owner-1",
    engagementId: "eng-A",
    closed: false,
    expiresAtEpochMillis: NOW + 60_000,
  });
  ctx.grants.set("PROFILE__p1__helper-a", {
    targetType: "PROFILE",
    profileId: "p1",
    ownerAccountId: "owner-1",
    granteeAccountId: "helper-a",
    role: "EXTERNAL_HELPER",
    status: "ACTIVE",
    engagementId: "eng-A",
    pairedDeviceId: null,
    effectiveFromMs: NOW - 10_000,
    expiresAtMs: NOW + 60_000,
    scopes: { CARE_CHAT: ["READ", "WRITE"] },
  });
  ctx.members.set("ch-eng__helper-a", { accountId: "helper-a", role: "MEMBER", joinedAtEpochMillis: NOW - 5_000, removedAtEpochMillis: null });
  ctx.members.set("ch-eng__reader", { accountId: "reader", role: "READER", joinedAtEpochMillis: NOW - 5_000, removedAtEpochMillis: null });
  ctx.members.set("ch-eng__late-joiner", { accountId: "late-joiner", role: "MEMBER", joinedAtEpochMillis: NOW + 1_000, removedAtEpochMillis: null });
  ctx.grants.set("PROFILE__p1__reader", {
    targetType: "PROFILE",
    profileId: "p1",
    ownerAccountId: "owner-1",
    granteeAccountId: "reader",
    role: "EXTERNAL_HELPER",
    status: "ACTIVE",
    engagementId: "eng-A",
    pairedDeviceId: null,
    effectiveFromMs: NOW - 10_000,
    expiresAtMs: NOW + 60_000,
    scopes: { CARE_CHAT: ["READ", "WRITE"] },
  });
  ctx.grants.set("PROFILE__p1__late-joiner", {
    targetType: "PROFILE",
    profileId: "p1",
    ownerAccountId: "owner-1",
    granteeAccountId: "late-joiner",
    role: "EXTERNAL_HELPER",
    status: "ACTIVE",
    engagementId: "eng-A",
    pairedDeviceId: null,
    effectiveFromMs: NOW - 10_000,
    expiresAtMs: NOW + 60_000,
    scopes: { CARE_CHAT: ["READ"] },
  });

  // Helper with CARE_CHAT READ/WRITE in own engagement CAN upload
  const uploaded = await uploadStorageObjectCore(
    { store: ctx.store, bucket: ctx.bucket, now: () => NOW },
    "helper-a",
    { objectId: "eng-att", targetType: "CHANNEL", targetId: "ch-eng", scope: "CARE_CHAT", mimeType: "text/plain", contentBase64: Buffer.from("hello").toString("base64") },
  );
  assert.equal(uploaded.objectId, "eng-att");

  // READER member CANNOT upload
  await assert.rejects(
    () => uploadStorageObjectCore(
      { store: ctx.store, bucket: ctx.bucket, now: () => NOW },
      "reader",
      { objectId: "reader-att", targetType: "CHANNEL", targetId: "ch-eng", scope: "CARE_CHAT", mimeType: "text/plain", contentBase64: Buffer.from("nope").toString("base64") },
    ),
    (err: unknown) => err instanceof StorageRouteError && err.statusCode === 403,
  );

  // Member who joined AFTER message was sent CANNOT download it
  await assert.rejects(
    () => downloadStorageObjectCore(
      { store: ctx.store, bucket: ctx.bucket, now: () => NOW + 2_000 },
      "late-joiner",
      { objectId: "eng-att", mode: "signed_url" },
    ),
    (err: unknown) => err instanceof StorageRouteError && err.statusCode === 403,
  );

  // Closed channel blocks downloads even for active members
  ctx.channels.set("ch-eng", { ...ctx.channels.get("ch-eng")!, closed: true });
  await assert.rejects(
    () => downloadStorageObjectCore(
      { store: ctx.store, bucket: ctx.bucket, now: () => NOW + 10 },
      "helper-a",
      { objectId: "eng-att", mode: "signed_url" },
    ),
    (err: unknown) => err instanceof StorageRouteError && err.statusCode === 403,
  );
});

test("Item 7: failed ACTIVE metadata save cleans up uploaded bucket bytes (no orphan)", async () => {
  const ctx = makeInMemoryStorageDeps({ failActiveSave: true });
  await assert.rejects(
    () => uploadStorageObjectCore(
      { store: ctx.store, bucket: ctx.bucket, now: () => NOW },
      "owner-1",
      { objectId: "orphan-check", targetType: "PROFILE", targetId: "p1", scope: "VISITS_REPORTS", mimeType: "text/plain", contentBase64: Buffer.from("secret").toString("base64") },
    ),
    /Simulated Firestore write failure/,
  );
  assert.equal(ctx.bucketFiles.size, 0);
  assert.equal(ctx.objects.get("orphan-check")?.status, "DELETED");
  assert.equal(ctx.deletedPaths.length, 1);
});

test("Item 8: unauthenticated oversized upload is rejected 401 before body is buffered", async () => {
  const ctx = makeInMemoryStorageDeps();
  const server = createStandalonePushServer(undefined, {
    verifyIdToken: async () => {
      throw new Error("no token");
    },
    extraRoutes: createStorageRoutes({ store: ctx.store, bucket: ctx.bucket }),
  });

  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const addr = server.address() as { port: number };
  try {
    const status = await new Promise<number>((resolve, reject) => {
      const req = http.request(
        {
          host: "127.0.0.1",
          port: addr.port,
          path: "/storage/upload",
          method: "POST",
          headers: { "Content-Type": "application/json", "Content-Length": String(15 * 1024 * 1024) },
        },
        (res: http.IncomingMessage) => {
          res.resume();
          res.on("end", () => resolve(res.statusCode ?? 0));
        },
      );
      req.on("error", (err: Error) => {
        // Socket may close early right after 401 response headers
        if ((err as NodeJS.ErrnoException).code === "ECONNRESET" || (err as NodeJS.ErrnoException).code === "EPIPE") {
          return;
        }
        reject(err);
      });
      req.end();
    });
    assert.equal(status, 401);
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
});

test("Item 9: Unicode Vietnamese safety filter catches đổi liều, bệnh gì, and NFD input", async () => {
  const phrases = [
    "Tôi muốn tăng liều thuốc",
    "Tôi muốn đổi liều thuốc huyết áp",
    "Tôi bị bệnh gì?",
    "Tôi muốn đo\u0302\u0309i lie\u0302\u0300u thuốc", // NFD decomposed
    "Cho tôi hỏi nên uống mấy viên mỗi ngày?",
    "Can I change dosage tonight?",
  ];

  for (const query of phrases) {
    const res = await runAssistantGatewayCore(
      {
        profileAccess: { canReadProfile: async () => true },
        modelClient: {
          generate: async () => ({
            model: "fake",
            text: JSON.stringify({
              replyText: "Đã hiểu.",
              actionProposal: { kind: "CREATE_MEDICATION_REMINDER", title: "Nhắc", summary: "s", detail: "d", items: [] },
            }),
          }),
        },
        now: () => NOW,
      },
      "owner-1",
      { profileId: "p1", query, language: "vi" },
    );
    assert.equal(res.safetyFiltered, true, `Expected safetyFiltered=true for: ${query}`);
    assert.equal(res.actionProposal, null, `Expected actionProposal=null for: ${query}`);
  }
});

test("Item 10 & 11: truncated JSON never leaks raw braces, MAX_TOKENS summary is rejected & not cached, title/source isolate cache", async () => {
  // Truncated JSON in assistant
  const truncatedReply = await runAssistantGatewayCore(
    {
      profileAccess: { canReadProfile: async () => true },
      modelClient: {
        generate: async () => ({ model: "fake", finishReason: "MAX_TOKENS", text: '{"replyText": "Tôi đã' }),
      },
      now: () => NOW,
    },
    "owner-1",
    { profileId: "p1", query: "Nhắc uống thuốc lúc 8 giờ", language: "vi" },
  );
  assert.ok(!truncatedReply.replyText.includes("{"));
  assert.equal(truncatedReply.actionProposal, null);

  // Truncated summary throws and does NOT cache
  const cache = new InMemorySummaryCache();
  let calls = 0;
  const articleBody = "Uống đủ nước mỗi ngày giúp hỗ trợ tuần hoàn máu và giảm mệt mỏi cho người lớn tuổi trong mùa nắng nóng kéo dài.";
  await assert.rejects(
    () => summarizeArticleCore(
      {
        profileAccess: { canReadProfile: async () => true },
        summaryCache: cache,
        modelClient: {
          generate: async () => {
            calls++;
            return { model: "fake", finishReason: "MAX_TOKENS", text: "Bị cắt giữa chừ" };
          },
        },
        now: () => NOW,
      },
      "owner-1",
      { articleId: "art-1", title: "Nước uống", body: articleBody, version: "v1", language: "vi" },
    ),
    /did not complete cleanly/,
  );

  // Cache isolates title & sourceOrganization and keeps them inside untrusted block
  const prompts: AiCompletionRequest[] = [];
  const summarizeWithTitle = (title: string, sourceOrganization: string) =>
    summarizeArticleCore(
      {
        profileAccess: { canReadProfile: async () => true },
        summaryCache: cache,
        modelClient: {
          generate: async (req) => {
            calls++;
            prompts.push(req);
            return { model: "fake", finishReason: "STOP", text: `Summary for ${title}` };
          },
        },
        now: () => NOW,
      },
      "owner-1",
      { articleId: "art-1", title, sourceOrganization, body: articleBody, version: "v1", language: "vi" },
    );

  const s1 = await summarizeWithTitle("Title A", "Org A");
  const s2 = await summarizeWithTitle("Title B", "Org A");
  const s1Cached = await summarizeWithTitle("Title A", "Org A");
  assert.equal(s1.cached, false);
  assert.equal(s2.cached, false);
  assert.equal(s2.summary, "Summary for Title B");
  assert.equal(s1Cached.cached, true);
  assert.equal(s1Cached.summary, "Summary for Title A");
  assert.equal(s1.contentHash, createHash("sha256").update(articleBody, "utf8").digest("hex"));
  assert.ok(prompts[0].userPrompt.indexOf("--- BEGIN UNTRUSTED ARTICLE TEXT ---") < prompts[0].userPrompt.indexOf("TITLE: Title A"));

  // geminiClient rejects SAFETY block
  const blockedClient = createGeminiModelClient(
    () => ({ apiKey: "k", model: "gemini-2.5-flash", timeoutMs: 5000 }),
    async () => ({
      ok: true,
      status: 200,
      async json(): Promise<unknown> {
        return { candidates: [{ finishReason: "SAFETY", content: { parts: [{ text: "x" }] } }] };
      },
      async text() {
        return "";
      },
      async arrayBuffer() {
        return new ArrayBuffer(0);
      },
    }),
  );
  await assert.rejects(() => blockedClient.generate({ systemInstruction: "s", userPrompt: "u" }), /blocked output/);
});

test("Item 3: callMatchesEngagement requires BOTH profileId and engagementId, and closure route enforces authorization", async () => {
  assert.equal(callMatchesEngagement({ context: { profileId: "p1", engagementId: "eng-1" } }, "p1", "eng-1"), true);
  assert.equal(callMatchesEngagement({ context: { profileId: "p2", engagementId: "eng-1" } }, "p1", "eng-1"), false);
  assert.equal(callMatchesEngagement({ context: { profileId: "p1", engagementId: "eng-2" } }, "p1", "eng-1"), false);

  const routes = createEngagementClosureRoutes({
    canCloseEngagement: async (uid, pId, engId) => uid === "owner-1" && pId === "p1" && engId === "eng-1",
    listUnfinishedCallsForEngagement: async () => [
      { callId: "c-other", roomName: "r-other", context: { profileId: "p2", engagementId: "eng-1" } } as never,
      { callId: "c-match", roomName: "r-match", context: { profileId: "p1", engagementId: "eng-1" } } as never,
    ],
    revokeCallById: async (callId) => ({ callId, roomName: "r-match", status: "ENDED" } as never),
    closeLiveKitRoom: async () => false,
    isLiveKitConfigured: () => true,
    markRoomCleanupPending: async () => undefined,
  });

  let statusCode = 0;
  let jsonOut: Record<string, unknown> = {};
  const res = {
    status(c: number) { statusCode = c; return res; },
    setHeader() {},
    json(payload: unknown) { jsonOut = payload as Record<string, unknown>; },
    end() {},
  };
  await routes[0].handler(
    { method: "POST", url: "/calls/revoke-engagement", headers: {}, body: { profileId: "p1", engagementId: "eng-1" }, auth: { uid: "owner-1" } },
    res,
  );
  assert.equal(statusCode, 200);
  assert.deepEqual(jsonOut.revokedCallIds, ["c-match"]);
  assert.equal(jsonOut.roomCleanupPending, true);
});


test("Non-blocking (#129): clinical safety blocks dose-doubling & extra-pill queries without blocking normal shopping query", async () => {
  const makeDeps = () => ({
    profileAccess: {
      canReadProfile: async () => true,
    },
    modelClient: {
      generate: async () => ({
        text: JSON.stringify({
          replyText: "Bạn có thể kiểm tra tủ thuốc.",
          actionProposal: {
            kind: "CHECK_CABINET_STOCK",
            title: "Kiểm tra tủ thuốc",
            summary: "Tủ thuốc",
            detail: "Xem tồn kho",
            items: [],
          },
        }),
        model: "gemini-3.5-flash-lite",
        finishReason: "STOP",
      }),
    },
    now: () => 1_798_500_000_000,
  });

  const doubleDose = await runAssistantGatewayCore(
    makeDeps(),
    "uid-owner",
    { profileId: "p1", query: "Tăng gấp đôi liều buổi tối được không?", language: "vi" },
  );
  assert.equal(doubleDose.safetyFiltered, true);
  assert.equal(doubleDose.actionProposal, null);

  const extraPill = await runAssistantGatewayCore(
    makeDeps(),
    "uid-owner",
    { profileId: "p1", query: "uống thêm một viên nữa được không", language: "vi" },
  );
  assert.equal(extraPill.safetyFiltered, true);
  assert.equal(extraPill.actionProposal, null);

  const buyBoxes = await runAssistantGatewayCore(
    makeDeps(),
    "uid-owner",
    { profileId: "p1", query: "Tôi cần mua gấp 2 hộp thuốc", language: "vi" },
  );
  assert.equal(buyBoxes.safetyFiltered, false);
  assert.equal(buyBoxes.actionProposal?.kind, "CHECK_CABINET_STOCK");
});

test("Item 4 (#129): resolveEngagementId returns expected engagement across channel, call_policy, grant, and null", async () => {
  const createdApp = getApps().length === 0 ? initializeApp({ projectId: "glueck-unit-test" }) : null;
  try {
    const prodDeps = defaultCallRouteDeps();
    assert.equal(typeof prodDeps.resolveEngagementId, "function");
  } finally {
    if (createdApp) {
      await deleteApp(createdApp);
    }
  }

  // 1. Resolves from CARE_ENGAGEMENT channel first
  const fromChannel = createEngagementIdResolver({
    getChannel: async (id) => (id === "ch-1" ? { type: "CARE_ENGAGEMENT", engagementId: "eng-ch" } : null),
    checkCallPolicy: async () => ({ ok: true, policyId: "CALL__p1__h__o" }),
    getCallPolicyEngagementId: async () => "eng-pol",
    getProfileGrant: async () => ({ status: "ACTIVE", engagementId: "eng-grant" }),
  });
  assert.equal(await fromChannel("h", "o", { profileId: "p1", channelId: "ch-1" }), "eng-ch");

  // 2. Falls back to call_policy when channel is absent/non-engagement
  const fromPolicy = createEngagementIdResolver({
    getChannel: async () => ({ type: "FAMILY_GROUP", engagementId: "ignored" }),
    checkCallPolicy: async () => ({ ok: true, policyId: "CALL__p1__h__o" }),
    getCallPolicyEngagementId: async (id) => (id === "CALL__p1__h__o" ? "eng-pol" : null),
    getProfileGrant: async () => ({ status: "ACTIVE", engagementId: "eng-grant" }),
  });
  assert.equal(await fromPolicy("h", "o", { profileId: "p1", channelId: "ch-fam" }), "eng-pol");

  // 3. Falls back to ACTIVE profile_grant (ignores REVOKED grant)
  const fromGrant = createEngagementIdResolver({
    getChannel: async () => null,
    checkCallPolicy: async () => ({ ok: false }),
    getCallPolicyEngagementId: async () => null,
    getProfileGrant: async (_p, uid) =>
      uid === "o"
        ? { status: "REVOKED", engagementId: "eng-old" }
        : { status: "ACTIVE", engagementId: "eng-grant" },
  });
  assert.equal(await fromGrant("o", "h", { profileId: "p1" }), "eng-grant");

  // 4. Returns null when none match
  const none = createEngagementIdResolver({
    getChannel: async () => null,
    checkCallPolicy: async () => ({ ok: false }),
    getCallPolicyEngagementId: async () => null,
    getProfileGrant: async () => ({ status: "REVOKED", engagementId: "eng-old" }),
  });
  assert.equal(await none("o", "h", { profileId: "p1" }), null);
});
