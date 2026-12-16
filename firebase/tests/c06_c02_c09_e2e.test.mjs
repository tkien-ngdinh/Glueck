import { after, before, beforeEach, describe, it } from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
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
import { getBytes, ref, uploadBytes } from "firebase/storage";

const __dirname = dirname(fileURLToPath(import.meta.url));
const FIRESTORE_RULES_PATH = resolve(__dirname, "../firestore.rules");
const STORAGE_RULES_PATH = resolve(__dirname, "../storage.rules");

const endpoint = (variable, fallbackPort) => {
  const [host, port] = (process.env[variable] ?? `127.0.0.1:${fallbackPort}`).split(":");
  return { host, port: Number(port) };
};

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: process.env.FIREBASE_TEST_PROJECT_ID ?? "glueck-app-60a0d",
    firestore: {
      rules: readFileSync(FIRESTORE_RULES_PATH, "utf8"),
      ...endpoint("FIRESTORE_EMULATOR_HOST", 8080),
    },
    storage: {
      rules: readFileSync(STORAGE_RULES_PATH, "utf8"),
      ...endpoint("FIREBASE_STORAGE_EMULATOR_HOST", 9199),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.clearStorage();
});

after(async () => {
  await testEnv.cleanup();
});

describe("C06 + C01 + C02 + C09 Firestore & Storage Rules E2E (#76)", () => {
  it("runs real C01 metadata/Storage upload, checksum read-back, C09 read, C07 exclusion, and post-revoke Firestore + Storage denial", async () => {
    const profileId = "profile-self-001";
    const ownerUid = "uid-demo-owner";
    const caregiverUid = "uid-demo-caregiver";
    const grantDocId = `PROFILE__${profileId}__${caregiverUid}`;
    const docId = "c06-visit-visit-e2e-01-1";
    const blobPath = `profiles/${profileId}/document_files/${docId}@1`;

    const ownerDb = testEnv.authenticatedContext(ownerUid).firestore();
    const caregiverCtx = testEnv.authenticatedContext(caregiverUid);
    const caregiverDb = caregiverCtx.firestore();
    const caregiverStorage = caregiverCtx.storage();

    // 1. Owner seeds profile, C06 visit, out-of-scope C07 health log, and C09 task + handoff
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

    // 2. Owner grants VISITS_REPORTS (READ, WRITE) + CARE_TASKS_HANDOFF (READ only)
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

    // 3. Caregiver reads C06 visit + C09 tasks/handoffs; out-of-scope C07 & C09 WRITE denied
    assert.equal((await assertSucceeds(getDocs(collection(caregiverDb, "profiles", profileId, "visits")))).size, 1);
    assert.equal((await assertSucceeds(getDocs(collection(caregiverDb, "profiles", profileId, "care_tasks")))).size, 1);
    assert.equal((await assertSucceeds(getDocs(collection(caregiverDb, "profiles", profileId, "handoffs")))).size, 1);
    await assertFails(getDocs(collection(caregiverDb, "profiles", profileId, "health_logs")));
    await assertFails(
      updateDoc(doc(caregiverDb, "profiles", profileId, "care_tasks", "task-e2e-01"), { status: "PENDING" })
    );

    // 4. Real C01 PDF upload flow:
    //    4a) Create Firestore metadata (VISIT_REPORT_PDF + UPLOADING) + document_index
    const pdfPayload = Buffer.from("%PDF-1.4\nGlueck C06 E2E Real C01 Blob\n%%EOF\n", "utf8");
    const expectedSha256 = createHash("sha256").update(pdfPayload).digest("hex");
    const docMetaRef = doc(caregiverDb, "profiles", profileId, "documents", docId);
    const indexRef = doc(caregiverDb, "document_index", docId);
    const baseRev = {
      revision: 1,
      mimeType: "application/pdf",
      sizeBytes: pdfPayload.byteLength,
      checksumSha256: expectedSha256,
      recordedByAccountId: caregiverUid,
      recordedAtEpochMillis: Date.now(),
      status: "UPLOADING",
    };

    await assertSucceeds(
      runTransaction(caregiverDb, async (tx) => {
        tx.set(docMetaRef, {
          documentId: docId,
          targetId: profileId,
          scope: "VISITS_REPORTS",
          type: "VISIT_REPORT_PDF",
          title: "Báo cáo khám Tái khám Tim mạch",
          engagementId: null,
          createdByAccountId: caregiverUid,
          ownerAccountId: ownerUid,
          links: [],
          revisions: [baseRev],
        });
        tx.set(indexRef, {
          targetId: profileId,
          scope: "VISITS_REPORTS",
          engagementId: null,
          createdByAccountId: caregiverUid,
        });
      })
    );

    //    4b) Upload real PDF bytes to Storage Emulator matching C01 path + mark AVAILABLE + link to visit
    const blobRef = ref(caregiverStorage, blobPath);
    await assertSucceeds(uploadBytes(blobRef, pdfPayload, { contentType: "application/pdf" }));
    await assertSucceeds(
      updateDoc(docMetaRef, {
        links: ["VISIT|visit-e2e-01"],
        revisions: [{ ...baseRev, status: "AVAILABLE" }],
      })
    );
    await assertSucceeds(
      updateDoc(doc(caregiverDb, "profiles", profileId, "visits", "visit-e2e-01"), {
        status: "COMPLETED",
        savedReportDocIds: [{ documentId: docId, revision: 1 }],
        revision: 2,
      })
    );

    //    4c) Read back Storage bytes, verify exact SHA-256 & revision metadata from Firestore
    const metaSnap = await assertSucceeds(getDoc(docMetaRef));
    assert.equal(metaSnap.data().type, "VISIT_REPORT_PDF");
    assert.equal(metaSnap.data().revisions[0].status, "AVAILABLE");
    assert.equal(metaSnap.data().revisions[0].checksumSha256, expectedSha256);

    const downloaded = Buffer.from(await assertSucceeds(getBytes(blobRef)));
    assert.equal(createHash("sha256").update(downloaded).digest("hex"), expectedSha256);
    assert.equal(downloaded.toString("utf8"), pdfPayload.toString("utf8"));

    // 5. Revoke grant -> immediate backend Rules denial on BOTH Firestore AND Storage!
    await assertSucceeds(
      updateDoc(doc(ownerDb, "profile_grants", grantDocId), {
        status: "REVOKED",
        scopes: {},
        revision: 2,
        updatedAt: serverTimestamp(),
      })
    );

    await assertFails(getDoc(doc(caregiverDb, "profiles", profileId, "visits", "visit-e2e-01")));
    await assertFails(getDoc(docMetaRef));
    await assertFails(getDoc(indexRef));
    await assertFails(getDocs(collection(caregiverDb, "profiles", profileId, "care_tasks")));
    await assertFails(getBytes(ref(caregiverCtx.storage(), blobPath)));
  });
});
