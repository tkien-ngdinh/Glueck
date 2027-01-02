/**
 * C10-T06 closure hook for immediate C11 RTC disconnect on zero-Blaze Render (#129).
 *
 * Security invariants:
 * - Always loads the engagement document strictly under `profiles/{profileId}/engagements/{engagementId}`
 *   before granting owner or helper access (prevents cross-family call termination).
 * - Filters active calls with strict AND (`profileId === X && engagementId === Y`).
 * - Recognizes helpers via `helperUid`, `createdByAccountId`, `acceptedByAccountId`,
 *   engagement-scoped `profile_grants` (including REVOKED grants after the engagement is CLOSED),
 *   or an assigned shift on the engagement.
 * - Marks LiveKit room cleanup as pending whenever room closure fails while LiveKit is configured
 *   so the background sweeper retries automatically.
 */

import { randomUUID } from "crypto";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { sendJsonError, type AuthenticatedHttpHandler } from "../shared/httpAuthMiddleware";
import { cleanupPath, revokeCall, validId, type CallDeps, type CallDoc } from "../g1_rtc/callCore";
import { firestoreCallStore, firestorePolicyCheck } from "../g1_rtc/callStore";
import { closeRoom, readLiveKitConfig, type LiveKitConfig } from "../g1_rtc/livekitAdmin";
import type { StandaloneRouteDefinition } from "./standaloneServer";

export interface EngagementCallRevokeDeps {
  /** Returns whether [actorUid] may terminate C11 calls belonging to ([profileId], [engagementId]). */
  canCloseEngagement: (actorUid: string, profileId: string, engagementId: string) => Promise<boolean>;
  /** Lists active calls bound to both [profileId] and [engagementId]. */
  listUnfinishedCallsForEngagement: (profileId: string, engagementId: string) => Promise<CallDoc[]>;
  /** Ends the call atomically with reason PERMISSION_REVOKED. */
  revokeCallById: (callId: string) => Promise<CallDoc | null | undefined>;
  /** Closes the LiveKit room and returns true if confirmed closed. */
  closeLiveKitRoom: (roomName: string) => Promise<boolean>;
  /** Optional check indicating whether LiveKit room teardown is expected on this server. */
  isLiveKitConfigured?: () => boolean;
  /** Optional hook to persist pending room cleanup for the periodic sweeper. */
  markRoomCleanupPending?: (callId: string, roomName: string) => Promise<void>;
}

function toEpochMillis(raw: unknown): number | null {
  if (raw instanceof Timestamp) return raw.toMillis();
  if (typeof raw === "number" && Number.isFinite(raw)) return raw;
  return null;
}

/**
 * Pure helper evaluating whether an unfinished call belongs strictly to both
 * [profileId] and [engagementId].
 */
export function callMatchesEngagement(
  call: Pick<CallDoc, "context">,
  profileId: string,
  engagementId: string,
): boolean {
  return call.context?.profileId === profileId && call.context?.engagementId === engagementId;
}

/**
 * Pure helper evaluating whether an unfinished call involves [targetAccountId] when
 * scoping a single-helper C23 shift handover disconnect (never disconnects other helpers).
 */
export function callInvolvesAccount(
  call: Partial<Pick<CallDoc, "callerAccountId" | "calleeAccountId" | "participants">>,
  targetAccountId?: string | null,
): boolean {
  if (!targetAccountId) return true;
  if (call.callerAccountId === targetAccountId || call.calleeAccountId === targetAccountId) {
    return true;
  }
  return Array.isArray(call.participants) && call.participants.includes(targetAccountId);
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
      const engRef = db
        .collection("profiles")
        .doc(profileId)
        .collection("engagements")
        .doc(engagementId);
      const [profileSnap, engSnap] = await Promise.all([
        db.collection("profiles").doc(profileId).get(),
        engRef.get(),
      ]);

      // Engagement MUST exist strictly under the supplied profileId (prevents cross-family termination).
      if (!profileSnap.exists || !engSnap.exists) return false;
      const engData = engSnap.data() ?? {};
      if (typeof engData.profileId === "string" && engData.profileId !== profileId) return false;
      if (typeof engData.engagementId === "string" && engData.engagementId !== engagementId) return false;

      const profileOwner = profileSnap.get("ownerAccountId");
      if (profileOwner === actorUid) return true;
      if (
        engData.ownerAccountId === actorUid ||
        engData.helperUid === actorUid ||
        engData.createdByAccountId === actorUid ||
        engData.acceptedByAccountId === actorUid
      ) {
        return true;
      }

      // Check engagement-scoped C02 grant (allow REVOKED grant ONLY after engagement is CLOSED
      // so a helper who just self-revoked in the closure transaction can still terminate calls).
      const grantSnap = await db.collection("profile_grants").doc(`PROFILE__${profileId}__${actorUid}`).get();
      if (grantSnap.exists) {
        const g = grantSnap.data() ?? {};
        const matchesSlot =
          g.targetType === "PROFILE" &&
          g.profileId === profileId &&
          g.ownerAccountId === profileOwner &&
          g.granteeAccountId === actorUid &&
          g.engagementId === engagementId;
        if (matchesSlot) {
          if (g.status === "REVOKED" && engData.status === "CLOSED") {
            return true;
          }
          if (g.status === "ACTIVE") {
            const nowMs = Date.now();
            const effFrom = toEpochMillis(g.effectiveFrom) ?? 0;
            const expAt = toEpochMillis(g.expiresAt);
            const scopes = (typeof g.scopes === "object" && g.scopes !== null ? g.scopes : {}) as Record<string, unknown>;
            const hasShiftScope = Array.isArray(scopes.SUPPORT_SHIFTS) && scopes.SUPPORT_SHIFTS.length > 0;
            if (hasShiftScope && effFrom <= nowMs && (expAt === null || nowMs < expAt)) {
              return true;
            }
          }
        }
      }

      // Fallback: check whether actor holds a shift assigned under this engagement.
      const shiftSnap = await engRef
        .collection("shifts")
        .where("assignedHelperUid", "==", actorUid)
        .limit(1)
        .get();
      return !shiftSnap.empty;
    },

    async listUnfinishedCallsForEngagement(profileId, engagementId) {
      const snap = await db
        .collection("calls")
        .where("status", "in", ["RINGING", "CONNECTING", "IN_CALL", "RECONNECTING"])
        .get();
      return snap.docs
        .map((doc) => doc.data() as CallDoc)
        .filter((call) => callMatchesEngagement(call, profileId, engagementId));
    },

    async revokeCallById(callId) {
      return revokeCall(callDeps, callId);
    },

    isLiveKitConfigured() {
      return readLiveKitConfig() !== null;
    },

    async closeLiveKitRoom(roomName) {
      const cfg: LiveKitConfig | null = readLiveKitConfig();
      if (!cfg) return false;
      return closeRoom(cfg, roomName);
    },

    async markRoomCleanupPending(callId, roomName) {
      await callDeps.store.run(async (tx) => {
        tx.set(cleanupPath(callId), { callId, roomName, pending: true });
      });
    },
  };
}

/**
 * Registers `POST /calls/revoke-engagement` for immediate C10-T06 call termination.
 */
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
    const rawTargetUid = body.targetAccountId;
    if (!validId(profileId) || !validId(engagementId)) {
      sendJsonError(res, 400, "INVALID_PAYLOAD", "Valid profileId and engagementId are required.");
      return;
    }
    if (rawTargetUid !== undefined && rawTargetUid !== null && !validId(rawTargetUid)) {
      sendJsonError(res, 400, "INVALID_PAYLOAD", "targetAccountId must be a valid identifier when provided.");
      return;
    }
    const targetAccountId = typeof rawTargetUid === "string" ? rawTargetUid : null;

    const deps = customDeps ?? defaultDeps();
    const allowed = await deps.canCloseEngagement(req.auth.uid, profileId, engagementId);
    if (!allowed) {
      sendJsonError(res, 403, "FORBIDDEN", "Not authorized to close calls for this engagement.");
      return;
    }

    const activeCalls = await deps.listUnfinishedCallsForEngagement(profileId, engagementId);
    const revokedCallIds: string[] = [];
    const closedRooms: string[] = [];
    const failedRooms: string[] = [];
    const expectRoomClose = deps.isLiveKitConfigured ? deps.isLiveKitConfigured() : true;

    for (const call of activeCalls) {
      if (!callMatchesEngagement(call, profileId, engagementId)) continue;
      if (!callInvolvesAccount(call, targetAccountId)) continue;
      const ended = await deps.revokeCallById(call.callId);
      if (ended && ended.status === "ENDED") {
        revokedCallIds.push(ended.callId);
        if (expectRoomClose) {
          const closed = await deps.closeLiveKitRoom(ended.roomName);
          if (closed) {
            closedRooms.push(ended.roomName);
          } else {
            failedRooms.push(ended.roomName);
            await deps.markRoomCleanupPending?.(ended.callId, ended.roomName);
          }
        }
      }
    }

    res.status(200).json({
      ok: true,
      profileId,
      engagementId,
      revokedCallIds,
      closedRooms,
      failedRooms,
      roomCleanupPending: failedRooms.length > 0,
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
