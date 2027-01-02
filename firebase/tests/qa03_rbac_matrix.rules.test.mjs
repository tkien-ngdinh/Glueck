/**
 * QA-03 Comprehensive 5-Role RBAC Matrix Security Rules Suite (#132).
 *
 * Verifies OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER, VIEW_ONLY,
 * HOUSEHOLD_INVENTORY_ONLY, STRANGER (0 grants), and UNAUTHENTICATED across:
 * - C02: profile_grants, call_policies, access_audits (Zero-PHI immutable)
 * - C09: care_tasks (+ revision), handoffs (+ attachedSourceIds, addendums),
 *        contact_attempts (strict schema & non-system metadata), follow_up_events (idempotent eventId)
 * - C22: households/{id}/shared_assets (+ conditionReports, activeCustodyRecordId) & device_pair_tokens
 * - C23: shift_replacements (5 roles + engagement scoping + TTL expiry)
 * - Revocation (partial & full) and TTL expiration fail-closed invariants.
 */

import * as assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { describe, it, before, after, beforeEach } from "node:test";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  deleteDoc,
  doc,
  getDoc,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
} from "firebase/firestore";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const PROJECT_ID = process.env.FIREBASE_TEST_PROJECT_ID || "glueck-app-60a0d";
const RULES_PATH = path.resolve(__dirname, "../firestore.rules");

const PROFILE_ID = "qa03-profile-01";
const HOUSEHOLD_ID = "qa03-household-01";
const ENGAGEMENT_ID = "qa03-eng-01";
const OTHER_ENGAGEMENT_ID = "qa03-eng-other";

const UID_OWNER = "uid-qa03-owner";
const UID_RECIPIENT = "uid-qa03-recipient";
const UID_FAMILY = "uid-qa03-family";
const UID_HELPER = "uid-qa03-helper";
const UID_HELPER_EXPIRED = "uid-qa03-helper-expired";
const UID_VIEW_ONLY = "uid-qa03-view-only";
const UID_HH_READER = "uid-qa03-hh-reader";
const UID_HH_WRITER = "uid-qa03-hh-writer";
const UID_STRANGER = "uid-qa03-stranger";

describe("QA-03 · 5-Role RBAC Matrix & Isolation Rules (#132)", () => {
  let testEnv;

  before(async () => {
    const [host, portStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8080").split(":");
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host,
        port: Number(portStr),
        rules: fs.readFileSync(RULES_PATH, "utf8"),
      },
    });
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
    await seedQa03MatrixFixtures();
  });

  after(async () => {
    if (testEnv) await testEnv.cleanup();
  });

  function dbFor(uid) {
    return uid ? testEnv.authenticatedContext(uid).firestore() : testEnv.unauthenticatedContext().firestore();
  }

  async function seedQa03MatrixFixtures() {
    const now = Date.now();
    const past = Timestamp.fromMillis(now - 3_600_000);
    const future = Timestamp.fromMillis(now + 86_400_000);
    const expiredAt = Timestamp.fromMillis(now - 60_000);

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();

      // Core Profile & Household owned by UID_OWNER
      await setDoc(doc(db, "profiles", PROFILE_ID), {
        profileId: PROFILE_ID,
        householdId: HOUSEHOLD_ID,
        ownerAccountId: UID_OWNER,
        displayName: "Ông Nội QA-03",
        revision: 1,
        createdAt: past,
        updatedAt: past,
      });
      await setDoc(doc(db, "households", HOUSEHOLD_ID), {
        householdId: HOUSEHOLD_ID,
        ownerAccountId: UID_OWNER,
        name: "Hộ gia đình QA-03",
        createdAt: past,
        updatedAt: past,
      });

      // Role 2: CARE_RECIPIENT (CARE_TASKS_HANDOFF READ+WRITE, MEDICATION READ+CONFIRM_INTAKE; no SUPPORT_SHIFTS)
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${UID_RECIPIENT}`), {
        grantId: `PROFILE__${PROFILE_ID}__${UID_RECIPIENT}`,
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: UID_OWNER,
        granteeAccountId: UID_RECIPIENT,
        role: "CARE_RECIPIENT",
        status: "ACTIVE",
        scopes: {
          PROFILE_CORE: ["READ", "WRITE"],
          MEDICATION: ["READ", "CONFIRM_INTAKE"],
          CARE_TASKS_HANDOFF: ["READ", "WRITE"],
        },
        effectiveFrom: past,
        expiresAt: null,
        revision: 1,
        updatedAt: past,
      });

      // Role 3: FAMILY_CAREGIVER (CARE_TASKS_HANDOFF READ+WRITE, SUPPORT_SHIFTS READ+WRITE)
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${UID_FAMILY}`), {
        grantId: `PROFILE__${PROFILE_ID}__${UID_FAMILY}`,
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: UID_OWNER,
        granteeAccountId: UID_FAMILY,
        role: "FAMILY_CAREGIVER",
        status: "ACTIVE",
        scopes: {
          PROFILE_CORE: ["READ"],
          MEDICATION: ["READ", "CONFIRM_INTAKE"],
          CARE_TASKS_HANDOFF: ["READ", "WRITE"],
          SUPPORT_SHIFTS: ["READ", "WRITE"],
        },
        effectiveFrom: past,
        expiresAt: null,
        revision: 1,
        updatedAt: past,
      });

      // Role 4: EXTERNAL_HELPER (ACTIVE, time-bounded & engagement-scoped)
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${UID_HELPER}`), {
        grantId: `PROFILE__${PROFILE_ID}__${UID_HELPER}`,
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: UID_OWNER,
        granteeAccountId: UID_HELPER,
        role: "EXTERNAL_HELPER",
        status: "ACTIVE",
        engagementId: ENGAGEMENT_ID,
        scopes: {
          MEDICATION: ["READ", "CONFIRM_INTAKE"],
          CARE_TASKS_HANDOFF: ["READ", "WRITE"],
          SUPPORT_SHIFTS: ["READ", "WRITE"],
        },
        effectiveFrom: past,
        expiresAt: future,
        revision: 1,
        updatedAt: past,
      });

      // Role 4b: EXTERNAL_HELPER with EXPIRED TTL (must fail closed even though status == ACTIVE)
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${UID_HELPER_EXPIRED}`), {
        grantId: `PROFILE__${PROFILE_ID}__${UID_HELPER_EXPIRED}`,
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: UID_OWNER,
        granteeAccountId: UID_HELPER_EXPIRED,
        role: "EXTERNAL_HELPER",
        status: "ACTIVE",
        engagementId: ENGAGEMENT_ID,
        scopes: {
          CARE_TASKS_HANDOFF: ["READ", "WRITE"],
          SUPPORT_SHIFTS: ["READ", "WRITE"],
        },
        effectiveFrom: past,
        expiresAt: expiredAt,
        revision: 1,
        updatedAt: past,
      });

      // Role 5: VIEW_ONLY (READ-only on CARE_TASKS_HANDOFF, MEDICATION & SUPPORT_SHIFTS; no WRITE)
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${UID_VIEW_ONLY}`), {
        grantId: `PROFILE__${PROFILE_ID}__${UID_VIEW_ONLY}`,
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: UID_OWNER,
        granteeAccountId: UID_VIEW_ONLY,
        role: "VIEW_ONLY",
        status: "ACTIVE",
        scopes: {
          MEDICATION: ["READ"],
          CARE_TASKS_HANDOFF: ["READ"],
          SUPPORT_SHIFTS: ["READ"],
        },
        effectiveFrom: past,
        expiresAt: null,
        revision: 1,
        updatedAt: past,
      });

      // Household-scoped grants (decoupled from medical profile)
      await setDoc(doc(db, "profile_grants", `HOUSEHOLD__${HOUSEHOLD_ID}__${UID_HH_READER}`), {
        grantId: `HOUSEHOLD__${HOUSEHOLD_ID}__${UID_HH_READER}`,
        targetType: "HOUSEHOLD",
        profileId: HOUSEHOLD_ID,
        ownerAccountId: UID_OWNER,
        granteeAccountId: UID_HH_READER,
        role: "VIEW_ONLY",
        status: "ACTIVE",
        scopes: { SHARED_ASSETS: ["READ"] },
        effectiveFrom: past,
        expiresAt: null,
        revision: 1,
        updatedAt: past,
      });
      await setDoc(doc(db, "profile_grants", `HOUSEHOLD__${HOUSEHOLD_ID}__${UID_HH_WRITER}`), {
        grantId: `HOUSEHOLD__${HOUSEHOLD_ID}__${UID_HH_WRITER}`,
        targetType: "HOUSEHOLD",
        profileId: HOUSEHOLD_ID,
        ownerAccountId: UID_OWNER,
        granteeAccountId: UID_HH_WRITER,
        role: "FAMILY_CAREGIVER",
        status: "ACTIVE",
        scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
        effectiveFrom: past,
        expiresAt: null,
        revision: 1,
        updatedAt: past,
      });

      // Decoupled CallPolicy & Zero-PHI Access Audit
      await setDoc(doc(db, "call_policies", `CALL__${PROFILE_ID}__${UID_FAMILY}`), {
        policyId: `CALL__${PROFILE_ID}__${UID_FAMILY}`,
        profileId: PROFILE_ID,
        ownerAccountId: UID_OWNER,
        callerAccountId: UID_FAMILY,
        calleeAccountId: UID_OWNER,
        allowedAudio: true,
        allowedVideo: true,
        canInitiate: true,
        canReceive: true,
        isRevoked: false,
        effectiveFrom: past,
        expiresAt: null,
        updatedAt: past,
      });
      await setDoc(doc(db, "access_audits", "audit-qa03-01"), {
        auditId: "audit-qa03-01",
        ownerAccountId: UID_OWNER,
        actorId: UID_OWNER,
        targetType: "PROFILE",
        targetId: PROFILE_ID,
        subjectAccountId: UID_FAMILY,
        action: "GRANT_CREATED",
        scopes: ["CARE_TASKS_HANDOFF"],
        occurredAt: past,
      });

      // C09 Care Task (status = PENDING matching CareTaskStatus enum), Handoff, Contact Attempt, Follow-Up Event
      await setDoc(doc(db, "profiles", PROFILE_ID, "care_tasks", "task-01"), {
        taskId: "task-01",
        profileId: PROFILE_ID,
        title: "Đo huyết áp chiều",
        assigneeName: "Cô Mai",
        scheduledTimeLabel: "14:00",
        status: "PENDING",
        revision: 1,
        updatedAt: past,
      });
      await setDoc(doc(db, "profiles", PROFILE_ID, "handoffs", "ho-01"), {
        handoffId: "ho-01",
        profileId: PROFILE_ID,
        authorAccountId: UID_OWNER,
        authorName: "Chủ hồ sơ",
        summary: "Ông đã uống thuốc sáng đầy đủ.",
        sourceReference: "C04 · Metformin",
        attachedSourceIds: ["c04:med-1"],
        status: "SENT",
        createdAt: past,
        updatedAt: past,
      });
      await setDoc(doc(db, "profiles", PROFILE_ID, "contact_attempts", "ca-01"), {
        attemptId: "ca-01",
        profileId: PROFILE_ID,
        channel: "C11_CALL",
        outcome: "CONNECTED",
        contactedName: "Cô Mai",
        summary: "Đã trao đổi tình hình buổi sáng.",
        authorAccountId: UID_OWNER,
        actorName: "Chủ hồ sơ",
        recordedAtLabel: "08:30",
        isSystemMetadata: false,
        createdAt: past,
      });
      await setDoc(doc(db, "profiles", PROFILE_ID, "follow_up_events", "c09-fu-task-01-2027-01-01"), {
        eventId: "c09-fu-task-01-2027-01-01",
        profileId: PROFILE_ID,
        taskId: "task-01",
        taskTitle: "Đo huyết áp chiều",
        assigneeName: "Cô Mai",
        overdueMinutes: 45,
        triggeredByAccountId: UID_OWNER,
        createdAt: past,
      });

      // C23 Shift Replacements (in-engagement vs cross-engagement)
      await setDoc(doc(db, "profiles", PROFILE_ID, "shift_replacements", "req-qa03-01"), {
        requestId: "req-qa03-01",
        profileId: PROFILE_ID,
        engagementId: ENGAGEMENT_ID,
        shiftId: "shift-01",
        shiftTimeLabel: "2027-01-02 · 14:00 - 18:00",
        originalHelperName: "Cô Mai",
        originalHelperUid: UID_HELPER,
        reason: "Bận việc gia đình",
        handoffNote: "Nhớ đo huyết áp lúc 15:30",
        scopePreview: "CARE_TASKS_HANDOFF",
        pendingTasksCount: 1,
        status: "OPEN",
        revision: 1,
        candidates: [{ candidateId: "cand-1", displayName: "Chị Lan", accountId: UID_FAMILY, offered: false, hasOverlapConflict: false }],
        candidateAccountIds: [UID_FAMILY],
        offeredCandidateId: null,
        offeredCandidateUid: null,
        offeredCandidateName: null,
        confirmedReplacementUid: null,
        confirmedReplacementName: null,
        createdByAccountId: UID_OWNER,
        createdAt: past,
        updatedAt: past,
      });
      await setDoc(doc(db, "profiles", PROFILE_ID, "shift_replacements", "req-qa03-other"), {
        requestId: "req-qa03-other",
        profileId: PROFILE_ID,
        engagementId: OTHER_ENGAGEMENT_ID,
        shiftId: "shift-other-01",
        shiftTimeLabel: "2027-01-03 · 08:00 - 12:00",
        originalHelperName: "Anh Hùng",
        originalHelperUid: "uid-other-helper",
        reason: "Đổi lịch",
        handoffNote: "",
        scopePreview: "CARE_TASKS_HANDOFF",
        pendingTasksCount: 0,
        status: "OPEN",
        revision: 1,
        candidates: [{ candidateId: "cand-2", displayName: "Chị Lan", accountId: UID_FAMILY, offered: false, hasOverlapConflict: false }],
        candidateAccountIds: [UID_FAMILY],
        offeredCandidateId: null,
        offeredCandidateUid: null,
        offeredCandidateName: null,
        confirmedReplacementUid: null,
        confirmedReplacementName: null,
        createdByAccountId: UID_OWNER,
        createdAt: past,
        updatedAt: past,
      });

      // C22 Shared Asset
      await setDoc(doc(db, "households", HOUSEHOLD_ID, "shared_assets", "asset-01"), {
        assetId: "asset-01",
        householdId: HOUSEHOLD_ID,
        name: "Omron HEM-7120",
        qrCode: "GLUECK-ASSET-BP01",
        status: "AVAILABLE",
        conditionNote: "Hoạt động tốt",
        updatedAt: past,
      });
    });
  }

  it("1. C09 care_tasks enforces 5-role matrix, supports revision updates, and blocks delete", async () => {
    const taskRef = (uid) => doc(dbFor(uid), "profiles", PROFILE_ID, "care_tasks", "task-01");

    // READ allowed: OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER, VIEW_ONLY
    for (const uid of [UID_OWNER, UID_RECIPIENT, UID_FAMILY, UID_HELPER, UID_VIEW_ONLY]) {
      await assertSucceeds(getDoc(taskRef(uid)));
    }
    // READ denied: EXPIRED helper, HOUSEHOLD-only, STRANGER, UNAUTH
    for (const uid of [UID_HELPER_EXPIRED, UID_HH_WRITER, UID_STRANGER, null]) {
      await assertFails(getDoc(taskRef(uid)));
    }

    // WRITE allowed (including new field `revision`): OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER
    let rev = 2;
    for (const uid of [UID_OWNER, UID_RECIPIENT, UID_FAMILY, UID_HELPER]) {
      await assertSucceeds(updateDoc(taskRef(uid), {
        status: "IN_PROGRESS",
        revision: rev++,
        updatedAt: serverTimestamp(),
      }));
    }
    // WRITE denied: VIEW_ONLY, EXPIRED helper, HOUSEHOLD-only, STRANGER, UNAUTH
    for (const uid of [UID_VIEW_ONLY, UID_HELPER_EXPIRED, UID_HH_WRITER, UID_STRANGER, null]) {
      await assertFails(updateDoc(taskRef(uid), { status: "DONE", revision: 99, updatedAt: serverTimestamp() }));
    }

    // DELETE denied even for OWNER (audit integrity)
    await assertFails(deleteDoc(taskRef(UID_OWNER)));
  });

  it("2. C09 handoffs (attachedSourceIds), contact_attempts & follow_up_events enforce strict schema, idempotency & append-only", async () => {
    const hoRef = (uid) => doc(dbFor(uid), "profiles", PROFILE_ID, "handoffs", "ho-01");
    const existingFuId = "c09-fu-task-01-2027-01-01";

    // VIEW_ONLY can read handoff, contact_attempt, follow_up_event, but cannot create/update any
    await assertSucceeds(getDoc(hoRef(UID_VIEW_ONLY)));
    await assertSucceeds(getDoc(doc(dbFor(UID_VIEW_ONLY), "profiles", PROFILE_ID, "contact_attempts", "ca-01")));
    await assertSucceeds(getDoc(doc(dbFor(UID_VIEW_ONLY), "profiles", PROFILE_ID, "follow_up_events", existingFuId)));
    await assertFails(updateDoc(hoRef(UID_VIEW_ONLY), { status: "ACKNOWLEDGED", acknowledgedBy: "Viewer", updatedAt: serverTimestamp() }));
    await assertFails(setDoc(doc(dbFor(UID_VIEW_ONLY), "profiles", PROFILE_ID, "contact_attempts", "ca-bad"), {
      attemptId: "ca-bad",
      profileId: PROFILE_ID,
      channel: "PHONE_CALL",
      outcome: "CONNECTED",
      contactedName: "Cô Mai",
      summary: "Should fail",
      authorAccountId: UID_VIEW_ONLY,
      actorName: "Viewer",
      recordedAtLabel: "09:00",
      isSystemMetadata: false,
      createdAt: serverTimestamp(),
    }));

    // Create handoff with new `attachedSourceIds` field succeeds for FAMILY_CAREGIVER
    await assertSucceeds(setDoc(doc(dbFor(UID_FAMILY), "profiles", PROFILE_ID, "handoffs", "ho-02"), {
      handoffId: "ho-02",
      profileId: PROFILE_ID,
      authorAccountId: UID_FAMILY,
      authorName: "Con gái",
      summary: "Bàn giao ca chiều kèm nguồn C04 & C07",
      sourceReference: "C04 · C07",
      attachedSourceIds: ["c04:med-1", "c07:vital-1"],
      status: "SENT",
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    }));

    // FAMILY_CAREGIVER can acknowledge handoff, append addendum, and log valid contact_attempt
    await assertSucceeds(updateDoc(hoRef(UID_FAMILY), {
      status: "ACKNOWLEDGED",
      acknowledgedBy: "Con gái",
      updatedAt: serverTimestamp(),
    }));
    await assertSucceeds(setDoc(doc(dbFor(UID_FAMILY), "profiles", PROFILE_ID, "handoffs", "ho-01", "addendums", "add-01"), {
      addendumId: "add-01",
      authorAccountId: UID_FAMILY,
      note: "Bổ sung đo lại sau 30 phút",
      createdAt: serverTimestamp(),
    }));
    await assertSucceeds(setDoc(doc(dbFor(UID_FAMILY), "profiles", PROFILE_ID, "contact_attempts", "ca-02"), {
      attemptId: "ca-02",
      profileId: PROFILE_ID,
      channel: "IN_PERSON",
      outcome: "CONNECTED",
      contactedName: "Ông Nội",
      summary: "Đã ghé kiểm tra buổi chiều",
      authorAccountId: UID_FAMILY,
      actorName: "Con gái",
      recordedAtLabel: "15:10",
      isSystemMetadata: false,
      createdAt: serverTimestamp(),
    }));

    // contact_attempts fail-closed: blocks forged isSystemMetadata == true, extra fields, and overlong contactedName
    await assertFails(setDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "contact_attempts", "ca-forged-sys"), {
      attemptId: "ca-forged-sys",
      profileId: PROFILE_ID,
      channel: "C11_CALL",
      outcome: "CONNECTED",
      contactedName: "Cô Mai",
      summary: "Giả mạo log hệ thống",
      authorAccountId: UID_OWNER,
      actorName: "Owner",
      recordedAtLabel: "15:15",
      isSystemMetadata: true,
      createdAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "contact_attempts", "ca-extra-field"), {
      attemptId: "ca-extra-field",
      profileId: PROFILE_ID,
      channel: "MESSAGE",
      outcome: "LEFT_NOTE",
      contactedName: "Cô Mai",
      summary: "Thừa trường lạ",
      authorAccountId: UID_OWNER,
      actorName: "Owner",
      recordedAtLabel: "15:20",
      isSystemMetadata: false,
      unexpectedField: "blocked",
      createdAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "contact_attempts", "ca-long-name"), {
      attemptId: "ca-long-name",
      profileId: PROFILE_ID,
      channel: "MESSAGE",
      outcome: "LEFT_NOTE",
      contactedName: "A".repeat(121),
      summary: "Tên quá dài",
      authorAccountId: UID_OWNER,
      actorName: "Owner",
      recordedAtLabel: "15:21",
      isSystemMetadata: false,
      createdAt: serverTimestamp(),
    }));

    // follow_up_events: valid create succeeds; duplicate/overwrite on existing eventId is denied; extra field & long title denied
    const newFuId = "c09-fu-task-01-2027-01-02";
    await assertSucceeds(setDoc(doc(dbFor(UID_FAMILY), "profiles", PROFILE_ID, "follow_up_events", newFuId), {
      eventId: newFuId,
      profileId: PROFILE_ID,
      taskId: "task-01",
      taskTitle: "Đo huyết áp chiều",
      assigneeName: "Cô Mai",
      overdueMinutes: 30,
      triggeredByAccountId: UID_FAMILY,
      createdAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "follow_up_events", existingFuId), {
      eventId: existingFuId,
      profileId: PROFILE_ID,
      taskId: "task-01",
      taskTitle: "Đo huyết áp chiều",
      assigneeName: "Cô Mai",
      overdueMinutes: 60,
      triggeredByAccountId: UID_OWNER,
      createdAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "follow_up_events", "c09-fu-bad-extra"), {
      eventId: "c09-fu-bad-extra",
      profileId: PROFILE_ID,
      taskId: "task-01",
      taskTitle: "T".repeat(161),
      assigneeName: "Cô Mai",
      overdueMinutes: 15,
      triggeredByAccountId: UID_OWNER,
      createdAt: serverTimestamp(),
    }));

    // Append-only: even OWNER cannot overwrite original handoff summary or edit/delete contact_attempt/follow_up
    await assertFails(updateDoc(hoRef(UID_OWNER), { summary: "Sửa nội dung gốc", updatedAt: serverTimestamp() }));
    await assertFails(deleteDoc(hoRef(UID_OWNER)));
    await assertFails(updateDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "contact_attempts", "ca-01"), { summary: "Tampered" }));
    await assertFails(deleteDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "contact_attempts", "ca-01")));
    await assertFails(updateDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "follow_up_events", existingFuId), { overdueMinutes: 999 }));
    await assertFails(deleteDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "follow_up_events", existingFuId)));
  });

  it("3. C22 shared_assets enforces household isolation and supports conditionReports + activeCustodyRecordId", async () => {
    const assetRef = (uid) => doc(dbFor(uid), "households", HOUSEHOLD_ID, "shared_assets", "asset-01");

    // OWNER & HOUSEHOLD SHARED_ASSETS:WRITE can read & update with new C22 fields
    await assertSucceeds(getDoc(assetRef(UID_OWNER)));
    await assertSucceeds(getDoc(assetRef(UID_HH_WRITER)));
    await assertSucceeds(updateDoc(assetRef(UID_HH_WRITER), {
      status: "IN_USE",
      currentHolderName: "Chị Lan",
      activeCustodyRecordId: "M-QA03-01",
      conditionReports: [
        {
          reportId: "cr-qa03-1",
          assetId: "asset-01",
          phase: "CHECK_IN",
          conditionNote: "Pin 95%, màn hình rõ",
          photoDocumentId: "c22-asset-01-in-1",
          photoChecksumSha256: "abc123",
          actorName: "Chị Lan",
          actorAccountId: UID_HH_WRITER,
          recordedAtLabel: "09:15",
          recordedAtEpochMillis: Date.now(),
        },
      ],
      updatedAt: serverTimestamp(),
    }));

    // HOUSEHOLD SHARED_ASSETS:READ (VIEW_ONLY) can read, cannot write
    await assertSucceeds(getDoc(assetRef(UID_HH_READER)));
    await assertFails(updateDoc(assetRef(UID_HH_READER), { status: "OUT_OF_SERVICE", updatedAt: serverTimestamp() }));

    // PROFILE-only roles (CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER, VIEW_ONLY, STRANGER) cannot touch household shared_assets
    for (const uid of [UID_RECIPIENT, UID_FAMILY, UID_HELPER, UID_VIEW_ONLY, UID_STRANGER, null]) {
      await assertFails(getDoc(assetRef(uid)));
      await assertFails(updateDoc(assetRef(uid), { status: "IN_USE", updatedAt: serverTimestamp() }));
    }

    // Only household owner can mint device_pair_tokens
    const tokenPayload = {
      tokenId: "tok-qa03",
      householdId: HOUSEHOLD_ID,
      ownerAccountId: UID_OWNER,
      createdByAccountId: UID_HH_WRITER,
      pairCode: "GLK-PAIR-1234",
      status: "ACTIVE",
      expiresAt: Timestamp.fromMillis(Date.now() + 15 * 60_000),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
      consumedByAccountId: null,
      consumedDeviceId: null,
    };
    await assertFails(setDoc(doc(dbFor(UID_HH_WRITER), "households", HOUSEHOLD_ID, "device_pair_tokens", "tok-qa03"), tokenPayload));
    await assertSucceeds(setDoc(doc(dbFor(UID_OWNER), "households", HOUSEHOLD_ID, "device_pair_tokens", "tok-qa03"), {
      ...tokenPayload,
      createdByAccountId: UID_OWNER,
    }));
  });

  it("4. C02 profile_grants, call_policies & Zero-PHI access_audits enforce owner control & immutability", async () => {
    // Non-owner cannot read another user's grant or mint grants
    await assertSucceeds(getDoc(doc(dbFor(UID_FAMILY), "profile_grants", `PROFILE__${PROFILE_ID}__${UID_FAMILY}`)));
    await assertFails(getDoc(doc(dbFor(UID_FAMILY), "profile_grants", `PROFILE__${PROFILE_ID}__${UID_HELPER}`)));
    await assertFails(getDoc(doc(dbFor(UID_VIEW_ONLY), "profile_grants", `PROFILE__${PROFILE_ID}__${UID_FAMILY}`)));
    await assertFails(setDoc(doc(dbFor(UID_FAMILY), "profile_grants", `PROFILE__${PROFILE_ID}__${UID_STRANGER}`), {
      grantId: `PROFILE__${PROFILE_ID}__${UID_STRANGER}`,
      targetType: "PROFILE",
      profileId: PROFILE_ID,
      ownerAccountId: UID_OWNER,
      granteeAccountId: UID_STRANGER,
      role: "VIEW_ONLY",
      status: "ACTIVE",
      scopes: { MEDICATION: ["READ"] },
      effectiveFrom: serverTimestamp(),
      expiresAt: null,
      revision: 1,
      updatedAt: serverTimestamp(),
    }));

    // CallPolicy visible only to owner/participants, never to VIEW_ONLY or STRANGER
    await assertSucceeds(getDoc(doc(dbFor(UID_OWNER), "call_policies", `CALL__${PROFILE_ID}__${UID_FAMILY}`)));
    await assertSucceeds(getDoc(doc(dbFor(UID_FAMILY), "call_policies", `CALL__${PROFILE_ID}__${UID_FAMILY}`)));
    await assertFails(getDoc(doc(dbFor(UID_VIEW_ONLY), "call_policies", `CALL__${PROFILE_ID}__${UID_FAMILY}`)));
    await assertFails(getDoc(doc(dbFor(UID_STRANGER), "call_policies", `CALL__${PROFILE_ID}__${UID_FAMILY}`)));

    // Access audits: owner reads, non-owner denied, update/delete denied even for owner
    const auditRef = (uid) => doc(dbFor(uid), "access_audits", "audit-qa03-01");
    await assertSucceeds(getDoc(auditRef(UID_OWNER)));
    for (const uid of [UID_RECIPIENT, UID_FAMILY, UID_HELPER, UID_VIEW_ONLY, UID_STRANGER, null]) {
      await assertFails(getDoc(auditRef(uid)));
    }
    await assertFails(updateDoc(auditRef(UID_OWNER), { action: "TAMPERED" }));
    await assertFails(deleteDoc(auditRef(UID_OWNER)));
  });

  it("5. Partial scope revocation and full grant revocation take effect immediately on Firestore", async () => {
    const familyGrantId = `PROFILE__${PROFILE_ID}__${UID_FAMILY}`;
    const taskRef = doc(dbFor(UID_FAMILY), "profiles", PROFILE_ID, "care_tasks", "task-01");

    // Before revocation: FAMILY_CAREGIVER can read & write care_tasks
    await assertSucceeds(getDoc(taskRef));
    await assertSucceeds(updateDoc(taskRef, { status: "IN_PROGRESS", updatedAt: serverTimestamp() }));

    // Partial revocation: owner removes CARE_TASKS_HANDOFF while leaving MEDICATION active
    await assertSucceeds(updateDoc(doc(dbFor(UID_OWNER), "profile_grants", familyGrantId), {
      scopes: { MEDICATION: ["READ", "CONFIRM_INTAKE"] },
      revision: 2,
      updatedAt: serverTimestamp(),
    }));
    await assertFails(getDoc(taskRef));
    await assertFails(updateDoc(taskRef, { status: "DONE", updatedAt: serverTimestamp() }));

    // Full revocation of EXTERNAL_HELPER immediately denies access
    const helperGrantId = `PROFILE__${PROFILE_ID}__${UID_HELPER}`;
    const helperTaskRef = doc(dbFor(UID_HELPER), "profiles", PROFILE_ID, "care_tasks", "task-01");
    await assertSucceeds(getDoc(helperTaskRef));
    await assertSucceeds(updateDoc(doc(dbFor(UID_OWNER), "profile_grants", helperGrantId), {
      status: "REVOKED",
      scopes: {},
      revision: 2,
      updatedAt: serverTimestamp(),
    }));
    await assertFails(getDoc(helperTaskRef));
  });

  it("6. C23 shift_replacements enforces 5-role RBAC, engagement scoping, TTL expiry, and blocks delete", async () => {
    const reqRef = (uid, reqId = "req-qa03-01") =>
      doc(dbFor(uid), "profiles", PROFILE_ID, "shift_replacements", reqId);

    // READ allowed on in-engagement request: OWNER, FAMILY_CAREGIVER, EXTERNAL_HELPER (matching engagement), VIEW_ONLY
    for (const uid of [UID_OWNER, UID_FAMILY, UID_HELPER, UID_VIEW_ONLY]) {
      await assertSucceeds(getDoc(reqRef(uid, "req-qa03-01")));
    }
    // Engagement isolation: EXTERNAL_HELPER bound to ENGAGEMENT_ID cannot read another engagement's replacement
    await assertFails(getDoc(reqRef(UID_HELPER, "req-qa03-other")));
    await assertSucceeds(getDoc(reqRef(UID_OWNER, "req-qa03-other")));

    // READ denied: CARE_RECIPIENT (no SUPPORT_SHIFTS), EXPIRED helper, HOUSEHOLD-only, STRANGER, UNAUTH
    for (const uid of [UID_RECIPIENT, UID_HELPER_EXPIRED, UID_HH_WRITER, UID_STRANGER, null]) {
      await assertFails(getDoc(reqRef(uid, "req-qa03-01")));
    }

    // WRITE denied: VIEW_ONLY, CARE_RECIPIENT, EXPIRED helper, STRANGER, UNAUTH cannot cancel/update
    const cancelPatch = { status: "CANCELED", revision: 2, updatedAt: serverTimestamp() };
    for (const uid of [UID_VIEW_ONLY, UID_RECIPIENT, UID_HELPER_EXPIRED, UID_STRANGER, null]) {
      await assertFails(updateDoc(reqRef(uid, "req-qa03-01"), cancelPatch));
    }

    // OWNER can cancel OPEN -> CANCELED with monotonic revision, and DELETE is denied even for OWNER
    await assertSucceeds(updateDoc(reqRef(UID_OWNER, "req-qa03-01"), cancelPatch));
    await assertFails(deleteDoc(reqRef(UID_OWNER, "req-qa03-01")));
  });
});
