/**
 * Firebase Admin SDK (Firestore + Auth) persistence adapter for C22 [DeviceRevokeStore].
 * Compatible with zero-Blaze Render Free Tier and Firebase Local Emulator Suite.
 */

import { randomUUID } from "crypto";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import type { DeviceRevokeStore, PairedDeviceSnapshot } from "./deviceRevokeCore";

/**
 * Builds the production/emulator [DeviceRevokeStore] backed by Firebase Admin Firestore & Auth.
 *
 * @returns Configured [DeviceRevokeStore] instance.
 */
export function firestoreDeviceRevokeStore(): DeviceRevokeStore {
  const db = getFirestore();

  return {
    async getHouseholdOwner(householdId: string): Promise<string | null> {
      const snap = await db.collection("households").doc(householdId).get();
      if (!snap.exists) return null;
      const owner = snap.get("ownerAccountId");
      return typeof owner === "string" && owner.length > 0 ? owner : null;
    },

    async getPairedDevice(
      householdId: string,
      deviceId: string,
    ): Promise<PairedDeviceSnapshot | null> {
      const snap = await db
        .collection("households")
        .doc(householdId)
        .collection("devices")
        .doc(deviceId)
        .get();
      if (!snap.exists) return null;
      const data = snap.data() ?? {};
      const pairedAccountId = typeof data.pairedAccountId === "string" ? data.pairedAccountId : "";
      if (!pairedAccountId) return null;
      return {
        deviceId: typeof data.deviceId === "string" ? data.deviceId : snap.id,
        householdId: typeof data.householdId === "string" ? data.householdId : householdId,
        ownerAccountId: typeof data.ownerAccountId === "string" ? data.ownerAccountId : "",
        pairedAccountId,
        status: typeof data.status === "string" ? data.status : "ACTIVE",
        fcmTokenId: typeof data.fcmTokenId === "string" ? data.fcmTokenId : null,
      };
    },

    async markDeviceRevoked(
      householdId: string,
      deviceId: string,
      revokedByUid: string,
      reason: string | null,
    ): Promise<{ alreadyRevoked: boolean }> {
      const ref = db
        .collection("households")
        .doc(householdId)
        .collection("devices")
        .doc(deviceId);

      return db.runTransaction(async (tx) => {
        const snap = await tx.get(ref);
        if (!snap.exists) {
          throw new Error("DEVICE_NOT_FOUND");
        }
        if (snap.get("status") === "REVOKED") {
          return { alreadyRevoked: true };
        }
        tx.update(ref, {
          status: "REVOKED",
          revokedAt: FieldValue.serverTimestamp(),
          revokedByAccountId: revokedByUid,
          revocationReason: reason,
          updatedAt: FieldValue.serverTimestamp(),
        });
        return { alreadyRevoked: false };
      });
    },

    async revokeHouseholdGrantIfActive(
      householdId: string,
      granteeUid: string,
    ): Promise<boolean> {
      const grantId = `HOUSEHOLD__${householdId}__${granteeUid}`;
      const grantRef = db.collection("profile_grants").doc(grantId);
      return db.runTransaction(async (tx) => {
        const snap = await tx.get(grantRef);
        if (!snap.exists) return false;
        const status = snap.get("status");
        if (status === "REVOKED" || status === "EXPIRED") return false;
        const prevRev = typeof snap.get("revision") === "number" ? (snap.get("revision") as number) : 1;
        tx.update(grantRef, {
          status: "REVOKED",
          revision: prevRev + 1,
          updatedAt: FieldValue.serverTimestamp(),
        });
        return true;
      });
    },

    async deleteDeviceFcmToken(uid: string, fcmTokenId: string): Promise<void> {
      await db.collection("users").doc(uid).collection("fcm_tokens").doc(fcmTokenId).delete();
    },

    async revokeUserRefreshTokens(uid: string): Promise<boolean> {
      await getAuth().revokeRefreshTokens(uid);
      return true;
    },

    async appendRevocationAudit(
      ownerAccountId: string,
      actorUid: string,
      householdId: string,
      deviceId: string,
      pairedAccountId: string,
    ): Promise<void> {
      const auditId = `audit-dev-revoke-${randomUUID()}`;
      await db.collection("access_audits").doc(auditId).set({
        auditId,
        action: "DEVICE_REVOKED",
        ownerAccountId,
        actorId: actorUid,
        targetType: "HOUSEHOLD",
        targetId: householdId,
        deviceId,
        pairedAccountId,
        occurredAt: FieldValue.serverTimestamp(),
      });
    },
  };
}
