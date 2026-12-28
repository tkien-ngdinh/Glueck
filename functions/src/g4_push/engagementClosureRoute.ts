/**
 * C10-T06 Closure hook for C11 RTC disconnect on zero-Blaze Render (#129).
 *
 * When a support engagement is closed or canceled on S10, the client revokes the
 * engagement's C02 grant & CallPolicy in Firestore and calls `POST /calls/revoke-engagement`
 * so any active C11 call linked to that engagement is ended immediately (PERMISSION_REVOKED)
 * and its LiveKit room is closed without waiting for the 60s sweeper.
 */

import { randomUUID } from "crypto";
import { getFirestore } from "firebase-admin/firestore";
import { sendJsonError, type AuthenticatedHttpHandler } from "../shared/httpAuthMiddleware";
import { revokeCall, validId, type CallDeps, type CallDoc } from "../g1_rtc/callCore";
import { firestoreCallStore, firestorePolicyCheck } from "../g1_rtc/callStore";
import { closeRoom, readLiveKitConfig, type LiveKitConfig } from "../g1_rtc/livekitAdmin";
import type { StandaloneRouteDefinition } from "./standaloneServer";

export interface EngagementCallRevokeDeps {
  canCloseEngagement: (actorUid: string, profileId: string, engagementId: string) => Promise<boolean>;
  listUnfinishedCallsForEngagement: (profileId: string, engagementId: string) => Promise<CallDoc[]>;
  revokeCallById: (callId: string) => Promise<CallDoc | null | undefined>;
  closeLiveKitRoom: (roomName: string) => Promise<boolean>;
}

function defaultDeps(): EngagementCallRevokeDeps {
  const db = getFirestore();
  const callDeps: CallDeps = {
    store: firestoreCallStore(),
    checkPolicy: firestorePolicyCheck,
    newId: randomUUID,
    now: Date.now,
  };

  return {
    async canCloseEngagement(actorUid, profileId, engagementId) {
      const profileSnap = await db.collection("profiles").doc(profileId).get();
      if (!profileSnap.exists) return false;
      if (profileSnap.get("ownerAccountId") === actorUid) return true;
      const engSnap = await db
        .collection("profiles")
        .doc(profileId)
        .collection("engagements")
        .doc(engagementId)
        .get();
      if (!engSnap.exists) return false;
      const d = engSnap.data() ?? {};
      return d.ownerAccountId === actorUid || d.helperUid === actorUid || d.createdByAccountId === actorUid;
    },

    async listUnfinishedCallsForEngagement(profileId, engagementId) {
      const snap = await db
        .collection("calls")
        .where("status", "in", ["RINGING", "CONNECTING", "IN_CALL", "RECONNECTING"])
        .get();
      return snap.docs
        .map((doc) => doc.data() as CallDoc)
        .filter(
          (call) =>
            call.context?.engagementId === engagementId ||
            (call.context?.profileId === profileId && call.context?.engagementId === engagementId),
        );
    },

    async revokeCallById(callId) {
      return revokeCall(callDeps, callId);
    },

    async closeLiveKitRoom(roomName) {
      const cfg: LiveKitConfig | null = readLiveKitConfig();
      if (!cfg) return false;
      return closeRoom(cfg, roomName);
    },
  };
}

export function createEngagementClosureRoutes(
  customDeps?: EngagementCallRevokeDeps,
): StandaloneRouteDefinition[] {
  const handler: AuthenticatedHttpHandler = async (req, res) => {
    const body =
      typeof req.body === "object" && req.body !== null && !Array.isArray(req.body)
        ? (req.body as Record<string, unknown>)
        : {};
    const profileId = body.profileId;
    const engagementId = body.engagementId;
    if (!validId(profileId) || !validId(engagementId)) {
      sendJsonError(res, 400, "INVALID_PAYLOAD", "Valid profileId and engagementId are required.");
      return;
    }

    const deps = customDeps ?? defaultDeps();
    const allowed = await deps.canCloseEngagement(req.auth.uid, profileId, engagementId);
    if (!allowed) {
      sendJsonError(res, 403, "FORBIDDEN", "Not authorized to close calls for this engagement.");
      return;
    }

    const activeCalls = await deps.listUnfinishedCallsForEngagement(profileId, engagementId);
    const revokedCallIds: string[] = [];
    const closedRooms: string[] = [];

    for (const call of activeCalls) {
      const ended = await deps.revokeCallById(call.callId);
      if (ended && ended.status === "ENDED") {
        revokedCallIds.push(ended.callId);
        if (await deps.closeLiveKitRoom(ended.roomName)) {
          closedRooms.push(ended.roomName);
        }
      }
    }

    res.status(200).json({
      ok: true,
      profileId,
      engagementId,
      revokedCallIds,
      closedRooms,
    });
  };

  return [
    {
      method: "POST",
      path: "/calls/revoke-engagement",
      requireAuth: true,
      handler,
    },
  ];
}
