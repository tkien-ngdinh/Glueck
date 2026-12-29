/**
 * Unit & HTTP integration tests for Gemini AI Gateway (/ai/assistant & /ai/summarize, #129).
 */

import * as assert from "node:assert/strict";
import type { AddressInfo } from "node:net";
import { describe, it } from "node:test";
import { InMemorySlidingWindowRateLimiter } from "../g4_push/pushCore";
import { createStandalonePushServer } from "../g4_push/standaloneServer";
import {
  InMemorySummaryCache,
  type AiModelClient,
  type AiProfileAccessChecker,
} from "./aiCore";
import { createAiRoutes } from "./aiRoutes";

const NOW = 1_766_900_000_000;

function createAiTestServer(options: {
  modelReply?: string | (() => Promise<{ text: string; model: string }>);
  allowProfile?: boolean;
  maxRequestsPerMin?: number;
} = {}) {
  let modelCalls = 0;
  const modelClient: AiModelClient = {
    generate: async () => {
      modelCalls += 1;
      if (typeof options.modelReply === "function") {
        return options.modelReply();
      }
      return {
        text:
          options.modelReply ??
          JSON.stringify({
            replyText: "Tôi đã chuẩn bị đề xuất nhắc uống thuốc lúc 19:00. Vui lòng xác nhận.",
            actionProposal: {
              kind: "CREATE_MEDICATION_REMINDER",
              title: "Tạo nhắc uống thuốc 19:00",
              summary: "Nhắc uống thuốc buổi tối",
              detail: "Áp dụng sau khi bạn bấm Xác nhận",
              items: [{ title: "Cữ tối", subtitle: "19:00 hằng ngày", trailing: "S04" }],
            },
          }),
        model: "gemini-2.5-flash",
      };
    },
  };
  const profileAccess: AiProfileAccessChecker = {
    canReadProfile: async () => options.allowProfile ?? true,
  };
  const server = createStandalonePushServer(undefined, {
    extraRoutes: createAiRoutes({
      modelClient,
      profileAccess,
      rateLimiter: new InMemorySlidingWindowRateLimiter(options.maxRequestsPerMin ?? 20, 60_000),
      summaryCache: new InMemorySummaryCache(),
      now: () => NOW,
    }),
    verifyIdToken: async (token) => {
      if (!token.startsWith("tok-")) throw new Error("auth/invalid");
      return { uid: token.slice(4) };
    },
  });
  return { server, getModelCalls: () => modelCalls };
}

async function withServer(
  server: ReturnType<typeof createStandalonePushServer>,
  run: (post: (path: string, uid: string | null, body: unknown) => Promise<{ status: number; json: any }>) => Promise<void>,
) {
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  const post = async (p: string, uid: string | null, body: unknown) => {
    const res = await fetch(`${base}${p}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(uid ? { Authorization: `Bearer tok-${uid}` } : {}),
      },
      body: JSON.stringify(body),
    });
    return { status: res.status, json: await res.json() };
  };
  try {
    await run(post);
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
}

describe("Gemini AI Gateway (/ai/assistant & /ai/summarize)", () => {
  it("returns Vietnamese reply + validated allowlisted ActionProposal for C14", async () => {
    const { server } = createAiTestServer();
    await withServer(server, async (post) => {
      const res = await post("/ai/assistant", "uid-owner", {
        profileId: "profile-1",
        query: "Nhắc tôi uống thuốc tối lúc 19h",
      });
      assert.equal(res.status, 200);
      assert.equal(res.json.ok, true);
      assert.equal(res.json.actionProposal.kind, "CREATE_MEDICATION_REMINDER");
      assert.equal(res.json.actionProposal.targetScreen, "S04");
      assert.equal(res.json.actionProposal.requiresConfirmation, true);
      assert.equal(res.json.actionProposal.profileId, "profile-1");
      assert.equal(res.json.safetyFiltered, false);
    });
  });

  it("strips hallucinated actions outside the 4-item allowlist and blocks dosage-change proposals", async () => {
    const { server } = createAiTestServer({
      modelReply: JSON.stringify({
        replyText: "Đã hiểu yêu cầu của bạn.",
        actionProposal: { kind: "DELETE_ALL_RECORDS", title: "Xóa toàn bộ" },
      }),
    });
    await withServer(server, async (post) => {
      const hallucinated = await post("/ai/assistant", "uid-owner", {
        profileId: "profile-1",
        query: "Kiểm tra giúp tôi",
      });
      assert.equal(hallucinated.status, 200);
      assert.equal(hallucinated.json.actionProposal, null);
      assert.equal(hallucinated.json.safetyFiltered, true);

      const clinical = await post("/ai/assistant", "uid-owner", {
        profileId: "profile-1",
        query: "Tôi có nên tự tăng liều thuốc huyết áp hôm nay không?",
      });
      assert.equal(clinical.status, 200);
      assert.equal(clinical.json.actionProposal, null);
      assert.equal(clinical.json.safetyFiltered, true);
      assert.match(clinical.json.replyText, /bác sĩ|nhân viên y tế/i);
    });
  });

  it("enforces C02 profile access and per-user rate limit on /ai/assistant", async () => {
    const denied = createAiTestServer({ allowProfile: false });
    await withServer(denied.server, async (post) => {
      const res = await post("/ai/assistant", "uid-stranger", {
        profileId: "profile-1",
        query: "Xem lịch uống thuốc",
      });
      assert.equal(res.status, 403);
      assert.equal(res.json.error, "FORBIDDEN");
    });

    const limited = createAiTestServer({ maxRequestsPerMin: 2 });
    await withServer(limited.server, async (post) => {
      assert.equal((await post("/ai/assistant", "uid-owner", { profileId: "profile-1", query: "1" })).status, 200);
      assert.equal((await post("/ai/assistant", "uid-owner", { profileId: "profile-1", query: "2" })).status, 200);
      const third = await post("/ai/assistant", "uid-owner", { profileId: "profile-1", query: "3" });
      assert.equal(third.status, 429);
      assert.equal(third.json.error, "RATE_LIMITED");
    });
  });

  it("summarizes C15 article bound to articleId, caches by version/contentHash, and rejects short body", async () => {
    const { server, getModelCalls } = createAiTestServer({
      modelReply: "Đo huyết áp đúng tư thế giúp kết quả ổn định. Nên nghỉ 5 phút trước khi đo và ghi lại vào sổ theo dõi.",
    });
    const articleBody =
      "Để đo huyết áp tại nhà chính xác, người bệnh nên ngồi nghỉ yên tĩnh ít nhất 5 phút, đặt tay ngang tim trên mặt bàn phẳng, không uống cà phê trước khi đo 30 phút và ghi lại chỉ số vào cùng khung giờ mỗi ngày.";

    await withServer(server, async (post) => {
      const tooShort = await post("/ai/summarize", "uid-owner", {
        articleId: "art-bp-01",
        title: "Cách đo huyết áp",
        body: "Chỉ có tiêu đề ngắn.",
      });
      assert.equal(tooShort.status, 422);
      assert.equal(tooShort.json.error, "INSUFFICIENT_CONTENT");

      const first = await post("/ai/summarize", "uid-owner", {
        articleId: "art-bp-01",
        version: "v1",
        title: "Cách đo huyết áp tại nhà",
        body: articleBody,
      });
      assert.equal(first.status, 200);
      assert.equal(first.json.articleId, "art-bp-01");
      assert.equal(first.json.cached, false);
      assert.equal(first.json.isAiGenerated, true);
      assert.equal(getModelCalls(), 1);

      // Same articleId + version + body hits cache
      const second = await post("/ai/summarize", "uid-owner", {
        articleId: "art-bp-01",
        version: "v1",
        title: "Cách đo huyết áp tại nhà",
        body: articleBody,
      });
      assert.equal(second.status, 200);
      assert.equal(second.json.cached, true);
      assert.equal(getModelCalls(), 1);

      // Updated version invalidates cache
      const v2 = await post("/ai/summarize", "uid-owner", {
        articleId: "art-bp-01",
        version: "v2",
        title: "Cách đo huyết áp tại nhà",
        body: articleBody,
      });
      assert.equal(v2.status, 200);
      assert.equal(v2.json.cached, false);
      assert.equal(getModelCalls(), 2);
    });
  });
});
