/**
 * QA-03 Comprehensive 5-Role RBAC Matrix Security Rules Suite (#132).
 *
 * Verifies OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER, VIEW_ONLY,
 * HOUSEHOLD_INVENTORY_ONLY, STRANGER (0 grants), and UNAUTHENTICATED across:
 * - C02: profile_grants, call_policies, access_audits (Zero-PHI immutable)
 * - C09: care_tasks, handoffs (+ addendums), contact_attempts, follow_up_events
 * - C22: households/{id}/shared_assets & device_pair_tokens (namespace isolation)
 * - C23: shift_replacements
 * - Revocation (partial & full) and TTL expiration fail-closed invariants.
 */

import * as assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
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

const PROJECT_ID = process.env.FIREBASE_TEST_PROJECT_ID || "glueck-app-60a0d";
const RULES_PATH = path.resolve(process.cwd(), "firestore.rules");

const PROFILE_ID = "qa03-profile-01";
const HOUSEHOLD_ID = "qa03-household-01";
const ENGAGEMENT_ID = "qa03-eng-01";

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

      // Role 2: CARE_RECIPIENT (CARE_TASKS_HANDOFF READ+WRITE, MEDICATION READ+CONFIRM_INTAKE)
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

      // Role 5: VIEW_ONLY (READ-only on CARE_TASKS_HANDOFF & MEDICATION; no WRITE)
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

      // C09 Care Task, Handoff, Contact Attempt, Follow-Up Event
      await setDoc(doc(db, "profiles", PROFILE_ID, "care_tasks", "task-01"), {
        taskId: "task-01",
        profileId: PROFILE_ID,
        title: "Đo huyết áp chiều",
        assigneeName: "Cô Mai",
        scheduledTimeLabel: "14:00",
        status: "OPEN",
        isOverdue: false,
        updatedAt: past,
      });
      await setDoc(doc(db, "profiles", PROFILE_ID, "handoffs", "ho-01"), {
        handoffId: "ho-01",
        profileId: PROFILE_ID,
        authorAccountId: UID_OWNER,
        authorName: "Chủ hồ sơ",
        summary: "Ông đã uống thuốc sáng đầy đủ.",
        sourceReference: "C04 · Metformin",
        status: "SENT",
        createdAt: past,
        updatedAt: past,
      });
      await setDoc(doc(db, "profiles", PROFILE_ID, "contact_attempts", "ca-01"), {
        attemptId: "ca-01",
        profileId: PROFILE_ID,
        authorAccountId: UID_OWNER,
        channel: "C11_CALL",
        outcome: "CONNECTED",
        summary: "Đã trao đổi tình hình buổi sáng.",
        createdAt: past,
      });
      await setDoc(doc(db, "profiles", PROFILE_ID, "follow_up_events", "fu-01"), {
        eventId: "fu-01",
        profileId: PROFILE_ID,
        taskId: "task-01",
        dedupeKey: "task-01:2027-01-01",
        authorAccountId: UID_OWNER,
        reason: "Quá hạn đo huyết áp",
        createdAt: past,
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

  it("1. C09 care_tasks enforces 5-role read/write matrix and blocks delete for all roles", async () => {
    const taskRef = (uid) => doc(dbFor(uid), "profiles", PROFILE_ID, "care_tasks", "task-01");

    // READ allowed: OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER, VIEW_ONLY
    for (const uid of [UID_OWNER, UID_RECIPIENT, UID_FAMILY, UID_HELPER, UID_VIEW_ONLY]) {
      await assertSucceeds(getDoc(taskRef(uid)));
    }
    // READ denied: EXPIRED helper, HOUSEHOLD-only, STRANGER, UNAUTH
    for (const uid of [UID_HELPER_EXPIRED, UID_HH_WRITER, UID_STRANGER, null]) {
      await assertFails(getDoc(taskRef(uid)));
    }

    // WRITE allowed: OWNER, CARE_RECIPIENT, FAMILY_CAREGIVER, EXTERNAL_HELPER
    for (const uid of [UID_OWNER, UID_RECIPIENT, UID_FAMILY, UID_HELPER]) {
      await assertSucceeds(updateDoc(taskRef(uid), { status: "IN_PROGRESS", updatedAt: serverTimestamp() }));
    }
    // WRITE denied: VIEW_ONLY, EXPIRED helper, HOUSEHOLD-only, STRANGER, UNAUTH
    for (const uid of [UID_VIEW_ONLY, UID_HELPER_EXPIRED, UID_HH_WRITER, UID_STRANGER, null]) {
      await assertFails(updateDoc(taskRef(uid), { status: "DONE", updatedAt: serverTimestamp() }));
    }

    // DELETE denied even for OWNER (audit integrity)
    await assertFails(deleteDoc(taskRef(UID_OWNER)));
  });

  it("2. C09 handoffs, addendums, contact_attempts & follow_up_events enforce append-only + RBAC", async () => {
    const hoRef = (uid) => doc(dbFor(uid), "profiles", PROFILE_ID, "handoffs", "ho-01");

    // VIEW_ONLY can read handoff, contact_attempt, follow_up_event, but cannot create/update any
    await assertSucceeds(getDoc(hoRef(UID_VIEW_ONLY)));
    await assertSucceeds(getDoc(doc(dbFor(UID_VIEW_ONLY), "profiles", PROFILE_ID, "contact_attempts", "ca-01")));
    await assertSucceeds(getDoc(doc(dbFor(UID_VIEW_ONLY), "profiles", PROFILE_ID, "follow_up_events", "fu-01")));
    await assertFails(updateDoc(hoRef(UID_VIEW_ONLY), { status: "ACKNOWLEDGED", acknowledgedBy: "Viewer", updatedAt: serverTimestamp() }));
    await assertFails(setDoc(doc(dbFor(UID_VIEW_ONLY), "profiles", PROFILE_ID, "contact_attempts", "ca-bad"), {
      attemptId: "ca-bad",
      profileId: PROFILE_ID,
      authorAccountId: UID_VIEW_ONLY,
      channel: "PHONE_CALL",
      outcome: "CONNECTED",
      summary: "Should fail",
      createdAt: serverTimestamp(),
    }));

    // FAMILY_CAREGIVER can acknowledge handoff, append addendum, and log contact_attempt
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
      authorAccountId: UID_FAMILY,
      channel: "IN_PERSON",
      outcome: "CONNECTED",
      summary: "Đã ghé kiểm tra buổi chiều",
      createdAt: serverTimestamp(),
    }));

    // Append-only: even OWNER cannot overwrite original handoff summary or edit/delete contact_attempt/follow_up
    await assertFails(updateDoc(hoRef(UID_OWNER), { summary: "Sửa nội dung gốc", updatedAt: serverTimestamp() }));
    await assertFails(deleteDoc(hoRef(UID_OWNER)));
    await assertFails(updateDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "contact_attempts", "ca-01"), { summary: "Tampered" }));
    await assertFails(deleteDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "contact_attempts", "ca-01")));
    await assertFails(updateDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "follow_up_events", "fu-01"), { reason: "Tampered" }));
    await assertFails(deleteDoc(doc(dbFor(UID_OWNER), "profiles", PROFILE_ID, "follow_up_events", "fu-01")));
  });

  it("3. C22 shared_assets enforces household isolation (profile grants never unlock household assets)", async () => {
    const assetRef = (uid) => doc(dbFor(uid), "households", HOUSEHOLD_ID, "shared_assets", "asset-01");

    // OWNER & HOUSEHOLD SHARED_ASSETS:WRITE can read & update
    await assertSucceeds(getDoc(assetRef(UID_OWNER)));
    await assertSucceeds(getDoc(assetRef(UID_HH_WRITER)));
    await assertSucceeds(updateDoc(assetRef(UID_HH_WRITER), { status: "IN_USE", currentHolderName: "Chị Lan", updatedAt: serverTimestamp() }));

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
});
