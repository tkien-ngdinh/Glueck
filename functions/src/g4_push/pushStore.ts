/**
 * Firestore Admin & Firebase Cloud Messaging adapters for T02b [PushStore] / [PushTransport].
 *
 * Works identically across:
 * - Standalone Spark-compatible Node HTTP server on Render Free Tier / local host
 *   using firebase-admin Messaging (free on Spark plan; no Blaze required).
 * - Firebase Local Emulator Suite (free, zero-card).
 */

import { getFirestore, Timestamp, type DocumentReference, type DocumentSnapshot } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import type {
  CallParticipantSnapshot,
  CallPolicySnapshot,
  DeviceTokenRecord,
  GrantSnapshot,
  MulticastSendResult,
  PushDeliveryStatus,
  PushInboxClaimResult,
  PushStore,
  PushTransport,
  SanitizedFcmDataPayload,
} from "./pushCore";

const INVALID_FCM_ERROR_CODES = new Set<string>([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
]);

const STALE_PENDING_RETRY_MS = 15_000;

/**
 * Parses `effectiveFrom` strictly (fail-closed).
 * - `undefined` or `null` -> `0` (immediately effective).
 * - Valid Firestore Timestamp or finite number -> epoch millis.
 * - Any unrecognized/malformed value -> `+Infinity` (never effective, fail-closed).
 *
 * @param value Raw Firestore field value.
 * @returns Effective start epoch millis or `+Infinity` when malformed.
 */
export function parseEffectiveFromMillis(value: unknown): number {
  if (value === undefined || value === null) return 0;
  if (value instanceof Timestamp) return value.toMillis();
  if (typeof value === "number" && Number.isFinite(value)) return value;
  return Number.POSITIVE_INFINITY;
}

/**
 * Parses `expiresAt` strictly (fail-closed).
 * - `undefined` or `null` -> `null` (genuinely no expiration set).
 * - Valid Firestore Timestamp or finite number -> epoch millis.
 * - Any unrecognized/malformed value (string, map, boolean, NaN) -> `0` (treated as expired, fail-closed).
 *
 * @param value Raw Firestore field value.
 * @returns Expiration epoch millis, `null` if unset, or `0` when malformed.
 */
export function parseExpiresAtMillis(value: unknown): number | null {
  if (value === undefined || value === null) return null;
  if (value instanceof Timestamp) return value.toMillis();
  if (typeof value === "number" && Number.isFinite(value)) return value;
  return 0;
}

function toScopesMap(raw: unknown): Record<string, string[]> {
  if (typeof raw !== "object" || raw === null || Array.isArray(raw)) return {};
  const result: Record<string, string[]> = {};
  for (const [scope, actions] of Object.entries(raw as Record<string, unknown>)) {
    if (Array.isArray(actions)) {
      result[scope] = actions.filter((a): a is string => typeof a === "string");
    }
  }
  return result;
}

/**
 * Builds a Firestore Admin SDK-backed [PushStore] reading C02 grants, CallPolicies,
 * device tokens, and managing retry-safe non-PII push_inbox delivery state via transactions.
 *
 * @param read How the C02 profile documents are read; pass a transaction's `get` to check and write
 * atomically.
 * @returns Production/Emulator [PushStore] implementation.
 */
export function firestorePushStore(
  read: (ref: DocumentReference) => Promise<DocumentSnapshot> = (ref) => ref.get(),
): PushStore {
  const db = getFirestore();

  return {
    async hasThresholdBreach(profileId, eventId, authorUid): Promise<boolean> {
      const logId = eventId.startsWith("c07-") ? eventId.slice(4) : "";
      if (!/^(steps-)?[a-f0-9-]{36}$/.test(logId)) return false;
      const profile = db.collection("profiles").doc(profileId);
      const log = await profile.collection("health_logs").doc(logId).get();
      const metric: unknown = log.get("metric");
      const value: unknown = log.get("value");
      const occurredAt: unknown = log.get("occurredAtEpochMillis");
      if (log.get("recordedByAccountId") !== authorUid || typeof metric !== "string"
        || !["Weight", "Steps", "Sleep", "Water", "BloodPressureSystolic", "BloodPressureDiastolic"].includes(metric)
        || typeof value !== "number" || !Number.isFinite(value) || typeof occurredAt !== "number") return false;
      const threshold = await profile.collection("health_thresholds").doc(metric).get();
      const effectiveAt: unknown = threshold.get("effectiveAtEpochMillis");
      const lower: unknown = threshold.get("lower");
      const upper: unknown = threshold.get("upper");
      return typeof effectiveAt === "number" && occurredAt >= effectiveAt
        && ((typeof lower === "number" && value < lower) || (typeof upper === "number" && value > upper));
    },
    async getProfileOwner(profileId: string): Promise<string | null> {
      const snap = await read(db.collection("profiles").doc(profileId));
      if (!snap.exists) return null;
      const owner = snap.get("ownerAccountId");
      return typeof owner === "string" && owner.length > 0 ? owner : null;
    },

    async getProfileGrant(profileId: string, granteeUid: string): Promise<GrantSnapshot | null> {
      const grantId = `PROFILE__${profileId}__${granteeUid}`;
      const snap = await read(db.collection("profile_grants").doc(grantId));
      if (!snap.exists) return null;
      const data = snap.data() ?? {};
      return {
        status: typeof data.status === "string" ? data.status : "",
        targetType: typeof data.targetType === "string" ? data.targetType : "",
        profileId: typeof data.profileId === "string" ? data.profileId : "",
        ownerAccountId: typeof data.ownerAccountId === "string" ? data.ownerAccountId : "",
        granteeAccountId: typeof data.granteeAccountId === "string" ? data.granteeAccountId : "",
        role: typeof data.role === "string" ? data.role : null,
        engagementId: typeof data.engagementId === "string" ? data.engagementId : null,
        effectiveFromMs: parseEffectiveFromMillis(data.effectiveFrom),
        expiresAtMs: parseExpiresAtMillis(data.expiresAt),
        scopes: toScopesMap(data.scopes),
      };
    },

    async getCallPolicies(callerUid: string, calleeUid: string): Promise<CallPolicySnapshot[]> {
      const snap = await db
        .collection("call_policies")
        .where("callerAccountId", "==", callerUid)
        .where("calleeAccountId", "==", calleeUid)
        .get();
      return snap.docs.map((docSnap) => {
        const data = docSnap.data();
        return {
          id: docSnap.id,
          callerAccountId: typeof data.callerAccountId === "string" ? data.callerAccountId : "",
          calleeAccountId: typeof data.calleeAccountId === "string" ? data.calleeAccountId : "",
          profileId: typeof data.profileId === "string" ? data.profileId : null,
          engagementId: typeof data.engagementId === "string" ? data.engagementId : null,
          isRevoked: data.isRevoked === true,
          canInitiate: data.canInitiate !== false,
          allowedAudio: data.allowedAudio !== false,
          allowedVideo: data.allowedVideo !== false,
          effectiveFromMs: parseEffectiveFromMillis(data.effectiveFrom),
          expiresAtMs: parseExpiresAtMillis(data.expiresAt),
        };
      });
    },

    async getCall(callId: string): Promise<CallParticipantSnapshot | null> {
      const snap = await db.collection("calls").doc(callId).get();
      if (!snap.exists) return null;
      const data = snap.data() ?? {};
      const participants = Array.isArray(data.participants)
        ? data.participants.filter((p): p is string => typeof p === "string")
        : [];
      return {
        profileId: typeof data.profileId === "string" ? data.profileId : null,
        participants,
      };
    },

    async getDeviceTokens(uid: string): Promise<DeviceTokenRecord[]> {
      const snap = await db.collection("users").doc(uid).collection("fcm_tokens").get();
      const records: DeviceTokenRecord[] = [];
      for (const docSnap of snap.docs) {
        const token = docSnap.get("token");
        if (typeof token === "string" && token.length >= 16) {
          records.push({ tokenId: docSnap.id, token });
        }
      }
      return records;
    },

    async deleteDeviceTokens(uid: string, tokenIds: string[]): Promise<void> {
      if (tokenIds.length === 0) return;
      const batch = db.batch();
      const col = db.collection("users").doc(uid).collection("fcm_tokens");
      for (const id of tokenIds) {
        batch.delete(col.doc(id));
      }
      await batch.commit();
    },

    async claimPushInboxDelivery(
      uid: string,
      dedupeDocId: string,
      callerUid: string,
      payload: SanitizedFcmDataPayload,
      dispatchedAtEpochMillis: number,
    ): Promise<PushInboxClaimResult> {
      const ref = db.collection("users").doc(uid).collection("push_inbox").doc(dedupeDocId);
      return db.runTransaction(async (tx) => {
        const snap = await tx.get(ref);
        if (!snap.exists) {
          tx.create(ref, {
            ...payload,
            callerAccountId: callerUid,
            dispatchedAtEpochMillis,
            lastAttemptAtEpochMillis: dispatchedAtEpochMillis,
            fcmStatus: "PENDING",
            attempts: 1,
          });
          return "CLAIMED";
        }
        const existing = snap.data() ?? {};
        const status = existing.fcmStatus;
        if (status === "DELIVERED") {
          return "ALREADY_DELIVERED";
        }
        const lastAttempt =
          typeof existing.lastAttemptAtEpochMillis === "number"
            ? existing.lastAttemptAtEpochMillis
            : 0;
        if (status === "FAILED" || dispatchedAtEpochMillis - lastAttempt >= STALE_PENDING_RETRY_MS) {
          const prevAttempts = typeof existing.attempts === "number" ? existing.attempts : 1;
          tx.update(ref, {
            fcmStatus: "PENDING",
            lastAttemptAtEpochMillis: dispatchedAtEpochMillis,
            attempts: prevAttempts + 1,
          });
          return "CLAIMED";
        }
        return "IN_PROGRESS";
      });
    },

    async markPushInboxDelivery(
      uid: string,
      dedupeDocId: string,
      status: PushDeliveryStatus,
      updatedAtEpochMillis: number,
    ): Promise<void> {
      const ref = db.collection("users").doc(uid).collection("push_inbox").doc(dedupeDocId);
      await ref.update({
        fcmStatus: status,
        fcmUpdatedAtEpochMillis: updatedAtEpochMillis,
      });
    },
  };
}

/**
 * Builds a live FCM Admin SDK multicast transport (free on Firebase Spark plan).
 * Sends data-only messages so Android handles VISIBILITY_PRIVATE rendering without PHI leakage.
 *
 * @returns Live [PushTransport] using firebase-admin Messaging.
 */
export function fcmPushTransport(): PushTransport {
  const messaging = getMessaging();
  return {
    async sendDataMulticast(
      tokens: string[],
      data: Record<string, string>,
    ): Promise<MulticastSendResult> {
      if (tokens.length === 0) {
        return { successCount: 0, failureCount: 0, invalidTokens: [] };
      }
      const response = await messaging.sendEachForMulticast({
        tokens,
        data,
        android: {
          priority: "high",
        },
      });
      const invalidTokens: string[] = [];
      response.responses.forEach((item, index) => {
        if (!item.success && item.error && INVALID_FCM_ERROR_CODES.has(item.error.code)) {
          invalidTokens.push(tokens[index]);
        }
      });
      return {
        successCount: response.successCount,
        failureCount: response.failureCount,
        invalidTokens,
      };
    },
  };
}

/**
 * Local Emulator transport that simulates successful data-only multicast delivery
 * without making outbound calls to Google FCM servers.
 *
 * @returns Safe dry-run [PushTransport] for Local Emulator Suite tests.
 */
export function emulatorDryRunTransport(): PushTransport {
  return {
    async sendDataMulticast(
      tokens: string[],
      _data: Record<string, string>,
    ): Promise<MulticastSendResult> {
      return {
        successCount: tokens.length,
        failureCount: 0,
        invalidTokens: [],
      };
    },
  };
}

/**
 * Selects live FCM transport in Spark/production mode, or dry-run transport in Emulator mode
 * unless GLUECK_FCM_LIVE=true is explicitly set.
 *
 * @returns Appropriate [PushTransport] for the current runtime environment.
 */
export function selectRuntimePushTransport(): PushTransport {
  const isEmulator =
    process.env.FUNCTIONS_EMULATOR === "true" || Boolean(process.env.FIRESTORE_EMULATOR_HOST);
  if (isEmulator && process.env.GLUECK_FCM_LIVE !== "true") {
    return emulatorDryRunTransport();
  }
  return fcmPushTransport();
}
