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

describe("C06 + C02 + C09 Two-Account Rules E2E (#76)", () => {
  it("enforces scoped VISITS_REPORTS + CARE_TASKS_HANDOFF access across C06 visits, C01 PDF reports, C07 exclusion, and grant revocation", async () => {
    const profileId = "profile-self-001";
    const ownerUid = "uid-demo-owner";
    const caregiverUid = "uid-demo-caregiver";
    const grantDocId = `PROFILE__${profileId}__${caregiverUid}`;

    const ownerDb = testEnv.authenticatedContext(ownerUid).firestore();
    const caregiverDb = testEnv.authenticatedContext(caregiverUid).firestore();

    // 1. Owner seeds profile, C06 visit, C07 health log, and C09 care task + handoff
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId), {
        ownerAccountId: ownerUid,
        displayName: "Ông Nội",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId, "visits", "visit-e2e-01"), {
        profileId,
        visitId: "visit-e2e-01",
        title: "Tái khám Tim mạch",
        status: "PLANNED",
        revision: 1,
        scheduledAtEpochMillis: Date.now() + 86_400_000,
        recordedByAccountId: ownerUid,
        recordedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId, "health_logs", "log-e2e-01"), {
        profileId,
        type: "BLOOD_PRESSURE",
        recordedValue: "128/80",
        unit: "mmHg",
        recordedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId, "care_tasks", "task-e2e-01"), {
        taskId: "task-e2e-01",
        profileId,
        title: "Nhắc đo huyết áp buổi sáng",
        assigneeName: "Chị Mai",
        scheduledTimeLabel: "07:30",
        sourceLabel: "C09",
        status: "DONE",
        createdByAccountId: ownerUid,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", profileId, "handoffs", "handoff-e2e-01"), {
        handoffId: "handoff-e2e-01",
        profileId,
        authorAccountId: ownerUid,
        authorName: "Demo OWNER",
        summary: "Đã uống thuốc sáng đầy đủ trước khi tái khám.",
        sourceReference: "C09",
        status: "SENT",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );

    // Before grant: Caregiver cannot read C06 or C09
    await assertFails(getDocs(collection(caregiverDb, "profiles", profileId, "visits")));
    await assertFails(getDocs(collection(caregiverDb, "profiles", profileId, "care_tasks")));
    await assertFails(getDocs(collection(caregiverDb, "profiles", profileId, "handoffs")));

    // 2. Owner grants VISITS_REPORTS (READ, WRITE) and CARE_TASKS_HANDOFF (READ only)
    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", grantDocId), {
        targetType: "PROFILE",
        profileId,
        ownerAccountId: ownerUid,
        granteeAccountId: caregiverUid,
        role: "FAMILY_CAREGIVER",
        purpose: "Xuất PDF lần khám C06 và đọc bàn giao C09",
        status: "ACTIVE",
        scopes: {
          VISITS_REPORTS: ["READ", "WRITE"],
          CARE_TASKS_HANDOFF: ["READ"],
        },
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: Timestamp.fromMillis(Date.now() + 7 * 86_400_000),
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    // 3. Caregiver reads C06 visit + C09 tasks/handoffs, writes C01 visit PDF metadata
    const visitsSnap = await assertSucceeds(
      getDocs(collection(caregiverDb, "profiles", profileId, "visits"))
    );
    const tasksSnap = await assertSucceeds(
      getDocs(collection(caregiverDb, "profiles", profileId, "care_tasks"))
    );
    const handoffsSnap = await assertSucceeds(
      getDocs(collection(caregiverDb, "profiles", profileId, "handoffs"))
    );
    assert.equal(visitsSnap.size, 1);
    assert.equal(tasksSnap.size, 1);
    assert.equal(handoffsSnap.size, 1);

    await assertSucceeds(
      setDoc(doc(caregiverDb, "profiles", profileId, "documents", "doc-c06-pdf-01"), {
        documentId: "doc-c06-pdf-01",
        targetId: profileId,
        ownerAccountId: ownerUid,
        createdByAccountId: caregiverUid,
        scope: "VISITS_REPORTS",
        type: "VISIT_SUMMARY",
        revisions: [
          {
            revision: 1,
            mimeType: "application/pdf",
            sizeBytes: 4096,
            checksumSha256: "abc123",
            recordedByAccountId: caregiverUid,
            recordedAtEpochMillis: Date.now(),
            status: "AVAILABLE",
          },
        ],
      })
    );

    await assertSucceeds(
      updateDoc(doc(caregiverDb, "profiles", profileId, "visits", "visit-e2e-01"), {
        status: "COMPLETED",
        savedReportDocIds: [{ documentId: "doc-c06-pdf-01", revision: 1 }],
        revision: 2,
      })
    );

    // 4. Out-of-scope C07 health logs & write to C09 remain denied
    await assertFails(getDocs(collection(caregiverDb, "profiles", profileId, "health_logs")));
    await assertFails(
      updateDoc(doc(caregiverDb, "profiles", profileId, "care_tasks", "task-e2e-01"), {
        status: "PENDING",
      })
    );

    // 5. Revoke grant -> immediate backend Rules denial on C06, C01 report doc, and C09
    await assertSucceeds(
      updateDoc(doc(ownerDb, "profile_grants", grantDocId), {
        status: "REVOKED",
        scopes: {},
        revision: 2,
        updatedAt: serverTimestamp(),
      })
    );

    await assertFails(getDoc(doc(caregiverDb, "profiles", profileId, "visits", "visit-e2e-01")));
    await assertFails(getDoc(doc(caregiverDb, "profiles", profileId, "documents", "doc-c06-pdf-01")));
    await assertFails(getDocs(collection(caregiverDb, "profiles", profileId, "care_tasks")));
  });
});
