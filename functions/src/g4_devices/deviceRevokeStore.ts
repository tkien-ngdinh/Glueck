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

    async revokeDeviceAndGrantAtomically(
      householdId: string,
      deviceId: string,
      revokedByUid: string,
      pairedAccountId: string,
      shouldRevokeGrant: boolean,
      reason: string | null,
    ): Promise<{ alreadyRevoked: boolean; grantRevoked: boolean }> {
      const deviceRef = db
        .collection("households")
        .doc(householdId)
        .collection("devices")
        .doc(deviceId);
      const grantId = `HOUSEHOLD__${householdId}__${pairedAccountId}`;
      const grantRef = db.collection("profile_grants").doc(grantId);

      return db.runTransaction(async (tx) => {
        // Read BOTH documents before any write to keep device + grant revocation strictly atomic.
        const deviceSnap = await tx.get(deviceRef);
        if (!deviceSnap.exists) {
          throw new Error("DEVICE_NOT_FOUND");
        }
        const grantSnap = shouldRevokeGrant ? await tx.get(grantRef) : null;

        const alreadyRevoked = deviceSnap.get("status") === "REVOKED";
        if (!alreadyRevoked) {
          tx.update(deviceRef, {
            status: "REVOKED",
            revokedAt: FieldValue.serverTimestamp(),
            revokedByAccountId: revokedByUid,
            revocationReason: reason,
            updatedAt: FieldValue.serverTimestamp(),
          });
        }

        let grantRevoked = false;
        if (grantSnap && grantSnap.exists) {
          const grantData = grantSnap.data() ?? {};
          const status = grantData.status;
          const pairedDevId = grantData.pairedDeviceId;
          const tiedToThisDevice = typeof pairedDevId === "string" && pairedDevId === deviceId;
          if (tiedToThisDevice && status !== "REVOKED" && status !== "EXPIRED") {
            const prevRev = typeof grantData.revision === "number" ? (grantData.revision as number) : 1;
            const currentScopes: Record<string, string[]> =
              typeof grantData.scopes === "object" && grantData.scopes !== null
                ? { ...(grantData.scopes as Record<string, string[]>) }
                : {};
            const priorShared = Array.isArray(grantData.pairedPreviousSharedAssetsActions)
              ? (grantData.pairedPreviousSharedAssetsActions as string[]).filter((a) => typeof a === "string")
              : [];

            if (priorShared.length > 0) {
              currentScopes["SHARED_ASSETS"] = priorShared;
            } else {
              delete currentScopes["SHARED_ASSETS"];
            }

            if (Object.keys(currentScopes).length > 0) {
              // Preserve pre-existing household permissions (e.g. HOUSEHOLD_INVENTORY or prior SHARED_ASSETS READ)
              tx.update(grantRef, {
                scopes: currentScopes,
                pairedDeviceId: null,
                pairedPreviousSharedAssetsActions: null,
                revision: prevRev + 1,
                updatedAt: FieldValue.serverTimestamp(),
              });
            } else {
              tx.update(grantRef, {
                status: "REVOKED",
                revision: prevRev + 1,
                updatedAt: FieldValue.serverTimestamp(),
              });
            }
            grantRevoked = true;
          }
        }

        return { alreadyRevoked, grantRevoked };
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
