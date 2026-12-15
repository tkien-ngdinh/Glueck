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
});