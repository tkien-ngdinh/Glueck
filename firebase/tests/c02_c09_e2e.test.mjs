import { after, before, beforeEach, describe, it } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  collection,
  doc,
  getDoc,
  getDocs,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
} from "firebase/firestore";

const __dirname = dirname(fileURLToPath(import.meta.url));
const RULES_PATH = resolve(__dirname, "../firestore.rules");

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "glueck-app-60a0d",
    firestore: {
      rules: readFileSync(RULES_PATH, "utf8"),
      host: "127.0.0.1",
      port: 8080,
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  await testEnv.cleanup();
});

describe("C02 + C09 Two-Account End-to-End Acceptance (#78)", () => {
  it("runs grant -> in-scope vs out-of-scope -> assign task -> handoff -> acknowledge -> reopen history -> revoke -> deny", async () => {
    const profileId = "profile-self-001";
    const ownerUid = "uid-demo-owner";
    const caregiverUid = "uid-demo-caregiver";
    const grantDocId = `PROFILE__${profileId}__${caregiverUid}`;

    const ownerDb = testEnv.authenticatedContext(ownerUid).firestore();
    const caregiverDb = testEnv.authenticatedContext(caregiverUid).firestore();

    // 1. Owner initializes profile + a medication doc (out-of-scope target for C09-only grant)
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId), {
        ownerAccountId: ownerUid,
        displayName: "Ông Nội",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId, "medications", "med-01"), {
        name: "Metformin 500mg",
        updatedAt: serverTimestamp(),
      })
    );

    // Before grant: Caregiver is denied by backend Rules on C09
    await assertFails(getDocs(collection(caregiverDb, "profiles", profileId, "care_tasks")));

    // 2. Owner grants ONLY CARE_TASKS_HANDOFF (READ, WRITE) via deterministic C02 grant
    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", grantDocId), {
        targetType: "PROFILE",
        profileId,
        ownerAccountId: ownerUid,
        granteeAccountId: caregiverUid,
        role: "FAMILY_CAREGIVER",
        purpose: "Giao việc & bàn giao chăm sóc C09",
        status: "ACTIVE",
        scopes: { CARE_TASKS_HANDOFF: ["READ", "WRITE"] },
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: Timestamp.fromMillis(Date.now() + 7 * 86_400_000),
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    // 3. In-scope succeeds, out-of-scope (MEDICATION & PROFILE_CORE) denied by backend
    await assertSucceeds(getDocs(collection(caregiverDb, "profiles", profileId, "care_tasks")));
    await assertFails(getDoc(doc(caregiverDb, "profiles", profileId, "medications", "med-01")));
    await assertFails(getDoc(doc(caregiverDb, "profiles", profileId)));

    // 4. Owner assigns a care task -> Caregiver claims/advances task -> Caregiver sends handoff
    const taskRef = doc(ownerDb, "profiles", profileId, "care_tasks", "task-e2e-01");
    await assertSucceeds(
      setDoc(taskRef, {
        taskId: "task-e2e-01",
        profileId,
        title: "Đo huyết áp chiều 16:00",
        assigneeName: "Demo FAMILY_CAREGIVER",
        scheduledTimeLabel: "16:00",
        sourceLabel: "C09",
        status: "PENDING",
        createdByAccountId: ownerUid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );

    await assertSucceeds(
      updateDoc(doc(caregiverDb, "profiles", profileId, "care_tasks", "task-e2e-01"), {
        status: "DONE",
        updatedAt: serverTimestamp(),
      })
    );

    const handoffRefCaregiver = doc(caregiverDb, "profiles", profileId, "handoffs", "handoff-e2e-01");
    await assertSucceeds(
      setDoc(handoffRefCaregiver, {
        handoffId: "handoff-e2e-01",
        profileId,
        authorAccountId: caregiverUid,
        authorName: "Demo FAMILY_CAREGIVER",
        summary: "Huyết áp chiều 124/78 mmHg, đã hoàn thành chăm sóc.",
        sourceReference: "C09",
        status: "SENT",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );

    // 5. Owner acknowledges handoff (only allowed fields) and appends immutable addendum
    const handoffRefOwner = doc(ownerDb, "profiles", profileId, "handoffs", "handoff-e2e-01");
    await assertSucceeds(
      updateDoc(handoffRefOwner, {
        status: "ACKNOWLEDGED",
        acknowledgedBy: "Demo OWNER",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId, "handoffs", "handoff-e2e-01", "addendums", "add-e2e-01"), {
        addendumId: "add-e2e-01",
        authorAccountId: ownerUid,
        authorName: "Demo OWNER",
        note: "Đã nhận bàn giao, cảm ơn!",
        createdAtLabel: "16:15",
        createdAt: serverTimestamp(),
      })
    );

    // 6. Reopen app simulation (fresh authenticated Firestore client reads persisted history)
    const reopenedCaregiverDb = testEnv.authenticatedContext(caregiverUid).firestore();
    const persistedTask = await assertSucceeds(
      getDoc(doc(reopenedCaregiverDb, "profiles", profileId, "care_tasks", "task-e2e-01"))
    );
    const persistedHandoff = await assertSucceeds(
      getDoc(doc(reopenedCaregiverDb, "profiles", profileId, "handoffs", "handoff-e2e-01"))
    );
    const persistedAddendums = await assertSucceeds(
      getDocs(collection(reopenedCaregiverDb, "profiles", profileId, "handoffs", "handoff-e2e-01", "addendums"))
    );

    assert.equal(persistedTask.data().status, "DONE");
    assert.equal(persistedHandoff.data().status, "ACKNOWLEDGED");
    assert.equal(persistedHandoff.data().acknowledgedBy, "Demo OWNER");
    assert.equal(persistedAddendums.size, 1);

    // 7. Owner revokes grant -> Caregiver re-access is immediately denied by backend Rules
    await assertSucceeds(
      updateDoc(doc(ownerDb, "profile_grants", grantDocId), {
        status: "REVOKED",
        scopes: {},
        revision: 2,
        updatedAt: serverTimestamp(),
      })
    );

    await assertFails(getDocs(collection(reopenedCaregiverDb, "profiles", profileId, "care_tasks")));
    await assertFails(getDoc(doc(reopenedCaregiverDb, "profiles", profileId, "handoffs", "handoff-e2e-01")));
  });

  it("preserves existing profile/household fields in create-if-absent transaction and rejects foreign owners", async () => {
    const ownerUid = "uid-owner-preserve";
    const otherUid = "uid-other-preserve";
    const ownerDb = testEnv.authenticatedContext(ownerUid).firestore();
    const otherDb = testEnv.authenticatedContext(otherUid).firestore();

    // 1. Seed rich existing profile & household documents
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const adminDb = ctx.firestore();
      await setDoc(doc(adminDb, "profiles", "profile-rich"), {
        ownerAccountId: ownerUid,
        displayName: "Ông Nội",
        revision: 7,
        bloodType: "O+",
        updatedAt: Timestamp.now(),
      });
      await setDoc(doc(adminDb, "households", "household-rich"), {
        ownerAccountId: ownerUid,
        displayName: "Tủ thuốc Q1",
        revision: 4,
        address: "123 Nguyễn Trãi",
        updatedAt: Timestamp.now(),
      });
    });

    async function ensureTargetOwnedTx(db, collectionName, targetId, uid) {
      const ref = doc(db, collectionName, targetId);
      await runTransaction(db, async (tx) => {
        const snap = await tx.get(ref);
        if (snap.exists()) {
          if (snap.data().ownerAccountId !== uid) {
            throw new Error("FORBIDDEN_OWNER_MISMATCH");
          }
          return;
        }
        tx.set(ref, {
          ownerAccountId: uid,
          displayName: targetId,
          updatedAt: serverTimestamp(),
        });
      });
    }

    // Existing rich docs remain untouched
    await assertSucceeds(ensureTargetOwnedTx(ownerDb, "profiles", "profile-rich", ownerUid));
    await assertSucceeds(ensureTargetOwnedTx(ownerDb, "households", "household-rich", ownerUid));
    const afterProfile = (await getDoc(doc(ownerDb, "profiles", "profile-rich"))).data();
    const afterHousehold = (await getDoc(doc(ownerDb, "households", "household-rich"))).data();
    assert.equal(afterProfile.displayName, "Ông Nội");
    assert.equal(afterProfile.revision, 7);
    assert.equal(afterProfile.bloodType, "O+");
    assert.equal(afterHousehold.displayName, "Tủ thuốc Q1");
    assert.equal(afterHousehold.revision, 4);
    assert.equal(afterHousehold.address, "123 Nguyễn Trãi");

    // Non-existent profile is created cleanly by owner transaction
    await assertSucceeds(ensureTargetOwnedTx(ownerDb, "profiles", "profile-brand-new", ownerUid));
    const created = (await getDoc(doc(ownerDb, "profiles", "profile-brand-new"))).data();
    assert.equal(created.ownerAccountId, ownerUid);

    // Foreign owner is denied by backend rules
    await assertFails(ensureTargetOwnedTx(otherDb, "profiles", "profile-rich", otherUid));
    await assertFails(ensureTargetOwnedTx(otherDb, "households", "household-rich", otherUid));
  });

  it("prevents stale UI scope revoke from reactivating a REVOKED grant and composes concurrent scope revocations safely", async () => {
    const ownerUid = "uid-owner-tx";
    const careUid = "uid-care-tx";
    const profileId = "profile-tx";
    const grantId = `PROFILE__${profileId}__${careUid}`;
    const ownerDb = testEnv.authenticatedContext(ownerUid).firestore();

    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId), {
        ownerAccountId: ownerUid,
        displayName: "Profile TX",
        updatedAt: serverTimestamp(),
      })
    );
    const grantRef = doc(ownerDb, "profile_grants", grantId);
    await assertSucceeds(
      setDoc(grantRef, {
        targetType: "PROFILE",
        profileId,
        ownerAccountId: ownerUid,
        granteeAccountId: careUid,
        role: "FAMILY_CAREGIVER",
        purpose: "TX revoke test",
        status: "ACTIVE",
        scopes: {
          MEDICATION: ["READ"],
          CARE_TASKS_HANDOFF: ["READ", "WRITE"],
        },
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: Timestamp.fromMillis(Date.now() + 86_400_000),
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    async function revokeSingleScopeTx(scopeToRemove) {
      for (let attempt = 0; attempt < 3; attempt++) {
        try {
          await runTransaction(ownerDb, async (tx) => {
            const snap = await tx.get(grantRef);
            const live = snap.data();
            if (live.status === "REVOKED" || live.status === "EXPIRED") {
              throw new Error("CONFLICT_ALREADY_INACTIVE");
            }
            const remaining = { ...live.scopes };
            delete remaining[scopeToRemove];
            const nextStatus = Object.keys(remaining).length === 0 ? "REVOKED" : live.status;
            tx.update(grantRef, {
              scopes: remaining,
              status: nextStatus,
              revision: live.revision + 1,
              updatedAt: serverTimestamp(),
            });
          });
          return;
        } catch (err) {
          // Firestore Emulator evaluates `revision == resource.data.revision + 1` before returning
          // ABORTED on concurrent writes, surfacing permission-denied on optimistic contention.
          const isContention = err?.code === "aborted" || err?.code === "permission-denied";
          if (!isContention || attempt === 2) throw err;
        }
      }
    }

    // Two concurrent revocations on different scopes compose to REVOKED with empty scopes
    await assertSucceeds(Promise.all([
      revokeSingleScopeTx("MEDICATION"),
      revokeSingleScopeTx("CARE_TASKS_HANDOFF"),
    ]));
    const afterConcurrent = (await getDoc(grantRef)).data();
    assert.equal(afterConcurrent.status, "REVOKED");
    assert.deepEqual(afterConcurrent.scopes, {});
    assert.equal(afterConcurrent.revision, 3);

    // Subsequent stale UI revoke on REVOKED grant fails and never reactivates it
    await assert.rejects(() => revokeSingleScopeTx("MEDICATION"), /CONFLICT_ALREADY_INACTIVE/);
    const afterStale = (await getDoc(grantRef)).data();
    assert.equal(afterStale.status, "REVOKED");
    assert.deepEqual(afterStale.scopes, {});
    assert.equal(afterStale.revision, 3);
  });

  it("creates first-time PROFILE and HOUSEHOLD grants via SDK runTransaction on non-existent grant IDs and enforces scope boundaries", async () => {
    const ownerUid = "uid-owner-first-tx";
    const careUid = "uid-care-first-tx";
    const stockUid = "uid-stock-first-tx";
    const attackerUid = "uid-attacker-first-tx";

    const profileId = "profile-first-tx";
    const householdId = "household-first-tx";
    const otherHouseholdId = "household-other-tx";

    const ownerDb = testEnv.authenticatedContext(ownerUid).firestore();
    const careDb = testEnv.authenticatedContext(careUid).firestore();
    const stockDb = testEnv.authenticatedContext(stockUid).firestore();
    const attackerDb = testEnv.authenticatedContext(attackerUid).firestore();

    // 1. Owner creates profile, out-of-scope medication, and household inventory (no grants exist yet)
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId), {
        ownerAccountId: ownerUid,
        displayName: "Hồ sơ kiểm thử cấp quyền lần đầu",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId, "medications", "med-first-1"), {
        name: "Amlodipine 5mg",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "households", householdId), {
        ownerAccountId: ownerUid,
        displayName: "Kho thuốc nhà 1",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "households", householdId, "inventory", "item-1"), {
        name: "Paracetamol 500mg",
        updatedAt: serverTimestamp(),
      })
    );
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const adminDb = ctx.firestore();
      await setDoc(doc(adminDb, "households", otherHouseholdId), {
        ownerAccountId: "uid-someone-else",
        displayName: "Kho nhà khác",
        updatedAt: Timestamp.now(),
      });
      await setDoc(doc(adminDb, "households", otherHouseholdId, "inventory", "item-other"), {
        name: "Vitamin C",
        updatedAt: Timestamp.now(),
      });
    });

    // 2. First-time PROFILE grant via real SDK runTransaction (tx.get on non-existent grantId -> tx.set create)
    const profileGrantId = `PROFILE__${profileId}__${careUid}`;
    const profileGrantRef = doc(ownerDb, "profile_grants", profileGrantId);

    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const snap = await tx.get(profileGrantRef);
        assert.equal(snap.exists(), false);
        tx.set(profileGrantRef, {
          targetType: "PROFILE",
          profileId,
          ownerAccountId: ownerUid,
          granteeAccountId: careUid,
          role: "FAMILY_CAREGIVER",
          purpose: "Cấp quyền C09 lần đầu qua transaction",
          status: "ACTIVE",
          scopes: { CARE_TASKS_HANDOFF: ["READ", "WRITE"] },
          effectiveFrom: serverTimestamp(),
          expiresAt: Timestamp.fromMillis(Date.now() + 7 * 86_400_000),
          revision: 1,
          updatedAt: serverTimestamp(),
        });
      })
    );

    // Grantee succeeds within CARE_TASKS_HANDOFF and is denied out-of-scope (MEDICATION & PROFILE_CORE)
    await assertSucceeds(getDocs(collection(careDb, "profiles", profileId, "care_tasks")));
    await assertSucceeds(
      setDoc(doc(careDb, "profiles", profileId, "care_tasks", "task-first-1"), {
        taskId: "task-first-1",
        profileId,
        title: "Kiểm tra huyết áp tối",
        status: "PENDING",
        createdByAccountId: careUid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(getDoc(doc(careDb, "profiles", profileId, "medications", "med-first-1")));
    await assertFails(getDoc(doc(careDb, "profiles", profileId)));

    // 3. First-time HOUSEHOLD grant via real SDK runTransaction (tx.get on non-existent grantId -> tx.set create)
    const householdGrantId = `HOUSEHOLD__${householdId}__${stockUid}`;
    const householdGrantRef = doc(ownerDb, "profile_grants", householdGrantId);

    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const snap = await tx.get(householdGrantRef);
        assert.equal(snap.exists(), false);
        tx.set(householdGrantRef, {
          targetType: "HOUSEHOLD",
          profileId: householdId,
          ownerAccountId: ownerUid,
          granteeAccountId: stockUid,
          role: "FAMILY_CAREGIVER",
          purpose: "Cấp quyền kho thuốc lần đầu qua transaction",
          status: "ACTIVE",
          scopes: { HOUSEHOLD_INVENTORY: ["READ"] },
          effectiveFrom: serverTimestamp(),
          expiresAt: Timestamp.fromMillis(Date.now() + 7 * 86_400_000),
          revision: 1,
          updatedAt: serverTimestamp(),
        });
      })
    );

    // Stock grantee reads granted household inventory only; denied other household & medical profile
    await assertSucceeds(getDoc(doc(stockDb, "households", householdId, "inventory", "item-1")));
    await assertFails(getDoc(doc(stockDb, "households", otherHouseholdId, "inventory", "item-other")));
    await assertFails(getDoc(doc(stockDb, "profiles", profileId)));
    await assertFails(getDoc(doc(stockDb, "profiles", profileId, "medications", "med-first-1")));

    // 4. Security guard: foreign attacker cannot probe non-existent grants for others or self-grant
    await assertFails(getDoc(doc(attackerDb, "profile_grants", `PROFILE__${profileId}__uid-stranger`)));
    await assertFails(getDoc(doc(attackerDb, "profile_grants", `HOUSEHOLD__${householdId}__uid-stranger`)));
    await assertFails(
      runTransaction(attackerDb, async (tx) => {
        const selfRef = doc(attackerDb, "profile_grants", `PROFILE__${profileId}__${attackerUid}`);
        const snap = await tx.get(selfRef);
        assert.equal(snap.exists(), false);
        tx.set(selfRef, {
          targetType: "PROFILE",
          profileId,
          ownerAccountId: attackerUid,
          granteeAccountId: attackerUid,
          role: "FAMILY_CAREGIVER",
          purpose: "Forged self-grant",
          status: "ACTIVE",
          scopes: { CARE_TASKS_HANDOFF: ["READ", "WRITE"] },
          effectiveFrom: serverTimestamp(),
          expiresAt: null,
          revision: 1,
          updatedAt: serverTimestamp(),
        });
      })
    );
  });
});
