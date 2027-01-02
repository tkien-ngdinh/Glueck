/**
 * HTTP routes for C25 Chat & Channel Management on Glueck's standalone Render server (#134).
 */

import type { AuthenticatedHttpHandler, HttpLikeResponse } from "../shared/httpAuthMiddleware";
import type { StandaloneRouteDefinition } from "../g4_push/standaloneServer";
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
  type ChatCoreDeps,
} from "./chatCore";
import { defaultChatPushDispatcher, firestoreChatStore } from "./chatStore";

function bodyRecord(body: unknown): Record<string, unknown> {
  return typeof body === "object" && body !== null && !Array.isArray(body)
    ? (body as Record<string, unknown>)
    : {};
}

function handleChatError(res: HttpLikeResponse, err: unknown): void {
  if (err instanceof ChatRouteError) {
    res.status(err.statusCode).json({
      ok: false,
      error: err.errorCode,
      contractError: err.contractError,
      message: err.message,
    });
    return;
  }
  const errorClass = err instanceof Error ? err.name : typeof err;
  console.error(`[G3Chat] Route failed (${errorClass})`);
  res.status(503).json({
    ok: false,
    error: "CHAT_UNAVAILABLE",
    contractError: "Retryable",
    message: "Chat service temporarily unavailable.",
  });
}

function defaultChatDeps(): ChatCoreDeps {
  return {
    store: firestoreChatStore(),
    push: defaultChatPushDispatcher(),
  };
}

export function createChatRoutes(deps?: ChatCoreDeps): StandaloneRouteDefinition[] {
  const resolveDeps = (): ChatCoreDeps => deps ?? defaultChatDeps();
  const wrap = (fn: AuthenticatedHttpHandler): AuthenticatedHttpHandler => async (req, res) => {
    try {
      await fn(req, res);
    } catch (err) {
      handleChatError(res, err);
    }
  };

  return [
    {
      method: "POST",
      path: "/chat/channels/create",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        res.status(200).json({ ok: true, ...(await createChannelCore(resolveDeps(), req.auth.uid, bodyRecord(req.body))) });
      }),
    },
    {
      method: "POST",
      path: "/chat/channels/list",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        res.status(200).json({ ok: true, ...(await listChannelsCore(resolveDeps(), req.auth.uid)) });
      }),
    },
    {
      method: "POST",
      path: "/chat/channels/invite",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        res.status(200).json({ ok: true, ...(await inviteMemberCore(resolveDeps(), req.auth.uid, bodyRecord(req.body))) });
      }),
    },
    {
      method: "POST",
      path: "/chat/channels/respondInvite",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        res.status(200).json({ ok: true, ...(await respondInviteCore(resolveDeps(), req.auth.uid, bodyRecord(req.body))) });
      }),
    },
    {
      method: "POST",
      path: "/chat/channels/leave",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        res.status(200).json({ ok: true, ...(await leaveChannelCore(resolveDeps(), req.auth.uid, bodyRecord(req.body))) });
      }),
    },
    {
      method: "POST",
      path: "/chat/channels/read",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        res.status(200).json({ ok: true, ...(await updateReadCursorCore(resolveDeps(), req.auth.uid, bodyRecord(req.body))) });
      }),
    },
    {
      method: "POST",
      path: "/chat/channels/mute",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        res.status(200).json({ ok: true, ...(await setMuteCore(resolveDeps(), req.auth.uid, bodyRecord(req.body))) });
      }),
    },
    {
      method: "POST",
      path: "/chat/messages/publish",
      requireAuth: true,
      handler: wrap(async (req, res) => {
        res.status(200).json({ ok: true, ...(await publishMessageCore(resolveDeps(), req.auth.uid, bodyRecord(req.body))) });
      }),
    },
  ];
}
