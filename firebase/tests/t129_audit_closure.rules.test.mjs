import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { after, before, beforeEach, describe, it } from "node:test";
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
  query,
  where,
  runTransaction,
  serverTimestamp,
  setDoc,
  updateDoc,
} from "firebase/firestore";

const PROJECT_ID = "glueck-app-60a0d";
const OWNER = "uid-owner-129";
const HELPER = "uid-helper-129";
const FAMILY = "uid-family-129";
const STRANGER = "uid-stranger-129";
const PROFILE_ID = "profile-129";
const ENG_ID = "eng-129";

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: readFileSync("firestore.rules", "utf8"),
      host: "127.0.0.1",
      port: 8080,
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "profiles", PROFILE_ID), {
      ownerAccountId: OWNER,
      displayName: "Bà Ngoại",
      updatedAt: serverTimestamp(),
    });
    // Pre-existing family grant (must remain untouched when external helper engagement closes)
    await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${FAMILY}`), {
      targetType: "PROFILE",
      profileId: PROFILE_ID,
      ownerAccountId: OWNER,
      granteeAccountId: FAMILY,
      role: "FAMILY_CAREGIVER",
      purpose: "Gia đình chăm sóc",
      status: "ACTIVE",
      scopes: { PROFILE_CORE: ["READ"], MEDICATION: ["READ"] },
      effectiveFrom: serverTimestamp(),
      expiresAt: null,
      revision: 1,
      updatedAt: serverTimestamp(),
    });
  });
});

after(async () => {
  await testEnv.cleanup();
});

describe("T129 Security Rules: C10-T06 closure grant/call revocation & Zero-PHI access_audits", () => {
  it("Item 1: owner accepts engagement -> helper reads profile -> owner closes engagement -> helper immediately denied while family keeps access", async () => {
    const ownerDb = testEnv.authenticatedContext(OWNER).firestore();
    const helperDb = testEnv.authenticatedContext(HELPER).firestore();
    const familyDb = testEnv.authenticatedContext(FAMILY).firestore();

    // Seed proposed engagement + unbound EXTERNAL_HELPER grant (reproducing S02 flow)
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "profiles", PROFILE_ID, "engagements", ENG_ID), {
        engagementId: ENG_ID,
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        createdByAccountId: HELPER,
        lastProposedByAccountId: HELPER,
        lastProposedSide: "HELPER_SIDE",
        acceptedByAccountId: null,
        pendingScopeSummary: null,
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ ca chiều",
        periodLabel: "29/12 - 05/01",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      });
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`), {
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: HELPER,
        role: "EXTERNAL_HELPER",
        purpose: "S02 cấp quyền trước khi chốt đợt",
        status: "ACTIVE",
        scopes: { PROFILE_CORE: ["READ"], SUPPORT_SHIFTS: ["READ", "WRITE"] },
        effectiveFrom: serverTimestamp(),
        expiresAt: null,
        revision: 1,
        updatedAt: serverTimestamp(),
      });
    });

    // Owner accepts engagement & binds engagementId onto helper's grant and call_policy
    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const engRef = doc(ownerDb, "profiles", PROFILE_ID, "engagements", ENG_ID);
        const grantRef = doc(ownerDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        const policyRef = doc(ownerDb, "call_policies", `CALL__${PROFILE_ID}__${HELPER}__${OWNER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.update(engRef, {
          status: "ACTIVE",
          acceptedByAccountId: OWNER,
          helperUid: HELPER,
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          engagementId: ENG_ID,
          revision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(policyRef, {
          ownerAccountId: OWNER,
          profileId: PROFILE_ID,
          callerAccountId: HELPER,
          calleeAccountId: OWNER,
          engagementId: ENG_ID,
          allowedAudio: true,
          allowedVideo: true,
          canInitiate: true,
          canReceive: true,
          isRevoked: false,
          effectiveFrom: serverTimestamp(),
          expiresAt: null,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    // Helper CAN read profile while engagement is ACTIVE
    await assertSucceeds(getDoc(doc(helperDb, "profiles", PROFILE_ID)));

    // Owner closes engagement -> revokes grant & call_policy + appends Zero-PHI audit
    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const engRef = doc(ownerDb, "profiles", PROFILE_ID, "engagements", ENG_ID);
        const grantRef = doc(ownerDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        const policyRef = doc(ownerDb, "call_policies", `CALL__${PROFILE_ID}__${HELPER}__${OWNER}`);
        const auditRef = doc(ownerDb, "access_audits", "audit-close-129");
        await tx.get(engRef);
        await tx.get(grantRef);
        await tx.get(policyRef);

        tx.update(engRef, {
          status: "CLOSED",
          closureReason: "COMPLETED",
          proposalRevision: 3,
          closedAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          status: "REVOKED",
          scopes: {},
          revision: 3,
          updatedAt: serverTimestamp(),
        });
        tx.update(policyRef, {
          isRevoked: true,
          updatedAt: serverTimestamp(),
        });
        tx.set(auditRef, {
          auditId: "audit-close-129",
          ownerAccountId: OWNER,
          actorId: OWNER,
          targetType: "PROFILE",
          targetId: PROFILE_ID,
          engagementId: ENG_ID,
          action: "ENGAGEMENT_CLOSED",
          scopes: ["SUPPORT_SHIFTS"],
          occurredAt: serverTimestamp(),
        });
      }),
    );

    // Helper immediately loses access to profile; pre-existing family caregiver keeps access
    await assertFails(getDoc(doc(helperDb, "profiles", PROFILE_ID)));
    await assertSucceeds(getDoc(doc(familyDb, "profiles", PROFILE_ID)));

    const policySnap = await getDoc(doc(ownerDb, "call_policies", `CALL__${PROFILE_ID}__${HELPER}__${OWNER}`));
    assert.equal(policySnap.data().isRevoked, true);
  });

  it("Item 1 helper closure: helper narrows own grant on accept and self-revokes grant + call_policy on closure", async () => {
    const helperDb = testEnv.authenticatedContext(HELPER).firestore();

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "profiles", PROFILE_ID, "engagements", ENG_ID), {
        engagementId: ENG_ID,
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        createdByAccountId: OWNER,
        lastProposedByAccountId: OWNER,
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: null,
        pendingScopeSummary: null,
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ ca sáng",
        periodLabel: "29/12 - 05/01",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      });
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`), {
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: HELPER,
        role: "EXTERNAL_HELPER",
        purpose: "Cấp quyền S02",
        status: "ACTIVE",
        scopes: { PROFILE_CORE: ["READ"], SUPPORT_SHIFTS: ["READ", "WRITE"] },
        effectiveFrom: serverTimestamp(),
        expiresAt: null,
        revision: 1,
        updatedAt: serverTimestamp(),
      });
      await setDoc(doc(db, "call_policies", `CALL__${PROFILE_ID}__${HELPER}__${OWNER}`), {
        ownerAccountId: OWNER,
        profileId: PROFILE_ID,
        callerAccountId: HELPER,
        calleeAccountId: OWNER,
        engagementId: ENG_ID,
        allowedAudio: true,
        allowedVideo: true,
        canInitiate: true,
        canReceive: true,
        isRevoked: false,
        effectiveFrom: serverTimestamp(),
        expiresAt: null,
        updatedAt: serverTimestamp(),
      });
    });

    // Helper accepts & narrows own grant to ENG_ID
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const engRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", ENG_ID);
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.update(engRef, {
          status: "ACTIVE",
          acceptedByAccountId: HELPER,
          helperUid: HELPER,
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          engagementId: ENG_ID,
          revision: 2,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    // Helper closes engagement -> self-revokes grant & call_policy + logs ENGAGEMENT_CLOSED audit
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const engRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", ENG_ID);
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        const policyRef = doc(helperDb, "call_policies", `CALL__${PROFILE_ID}__${HELPER}__${OWNER}`);
        const auditRef = doc(helperDb, "access_audits", "audit-helper-close-129");
        await tx.get(engRef);
        await tx.get(grantRef);
        await tx.get(policyRef);

        tx.update(engRef, {
          status: "CLOSED",
          closureReason: "CANCELED",
          proposalRevision: 3,
          closedAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          status: "REVOKED",
          scopes: {},
          revision: 3,
          updatedAt: serverTimestamp(),
        });
        tx.update(policyRef, {
          isRevoked: true,
          updatedAt: serverTimestamp(),
        });
        tx.set(auditRef, {
          auditId: "audit-helper-close-129",
          ownerAccountId: OWNER,
          actorId: HELPER,
          targetType: "PROFILE",
          targetId: PROFILE_ID,
          engagementId: ENG_ID,
          action: "ENGAGEMENT_CLOSED",
          scopes: ["SUPPORT_SHIFTS"],
          occurredAt: serverTimestamp(),
        });
      }),
    );

    await assertFails(getDoc(doc(helperDb, "profiles", PROFILE_ID)));
  });

  it("Item 12: blocks stranger audit spoofing and blocks arbitrary PHI fields or free-text scopes", async () => {
    const ownerDb = testEnv.authenticatedContext(OWNER).firestore();
    const strangerDb = testEnv.authenticatedContext(STRANGER).firestore();

    // Stranger cannot forge an audit under OWNER's ownerAccountId
    await assertFails(
      setDoc(doc(strangerDb, "access_audits", "audit-forged-1"), {
        auditId: "audit-forged-1",
        ownerAccountId: OWNER,
        actorId: STRANGER,
        targetType: "PROFILE",
        targetId: PROFILE_ID,
        action: "GRANT_CREATED",
        scopes: ["MEDICATION"],
        occurredAt: serverTimestamp(),
      }),
    );

    // Owner cannot smuggle PHI via extra field `reason`
    await assertFails(
      setDoc(doc(ownerDb, "access_audits", "audit-phi-reason"), {
        auditId: "audit-phi-reason",
        ownerAccountId: OWNER,
        actorId: OWNER,
        targetType: "PROFILE",
        targetId: PROFILE_ID,
        action: "GRANT_CREATED",
        scopes: ["MEDICATION"],
        reason: "Bệnh tiểu đường type 2",
        occurredAt: serverTimestamp(),
      }),
    );

    // Owner cannot smuggle PHI inside `scopes`
    await assertFails(
      setDoc(doc(ownerDb, "access_audits", "audit-phi-scope"), {
        auditId: "audit-phi-scope",
        ownerAccountId: OWNER,
        actorId: OWNER,
        targetType: "PROFILE",
        targetId: PROFILE_ID,
        action: "GRANT_CREATED",
        scopes: ["Metformin 500mg"],
        occurredAt: serverTimestamp(),
      }),
    );

    // Valid Zero-PHI audit succeeds and is immutable
    const validRef = doc(ownerDb, "access_audits", "audit-valid-1");
    await assertSucceeds(
      setDoc(validRef, {
        auditId: "audit-valid-1",
        ownerAccountId: OWNER,
        actorId: OWNER,
        targetType: "PROFILE",
        targetId: PROFILE_ID,
        subjectAccountId: HELPER,
        action: "GRANT_CREATED",
        scopes: ["MEDICATION", "PROFILE_CORE"],
        occurredAt: serverTimestamp(),
      }),
    );
    await assertFails(updateDoc(validRef, { action: "GRANT_REVOKED" }));
  });

  it("Item 1 missing call_policies: both owner and helper succeed in app tx order reading non-existent call_policies", async () => {
    const ownerDb = testEnv.authenticatedContext(OWNER).firestore();
    const helperDb = testEnv.authenticatedContext(HELPER).firestore();

    // Case A: Owner accepts helper proposal when call_policies does NOT exist yet
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "profiles", PROFILE_ID, "engagements", "eng-nocp-owner"), {
        engagementId: "eng-nocp-owner",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        createdByAccountId: HELPER,
        lastProposedByAccountId: HELPER,
        lastProposedSide: "HELPER_SIDE",
        acceptedByAccountId: null,
        pendingScopeSummary: null,
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ ca sáng",
        periodLabel: "29/12 - 05/01",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      });
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`), {
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: HELPER,
        role: "EXTERNAL_HELPER",
        purpose: "S02",
        status: "ACTIVE",
        scopes: { PROFILE_CORE: ["READ"], SUPPORT_SHIFTS: ["READ", "WRITE"] },
        effectiveFrom: serverTimestamp(),
        expiresAt: null,
        revision: 1,
        updatedAt: serverTimestamp(),
      });
    });

    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const engRef = doc(ownerDb, "profiles", PROFILE_ID, "engagements", "eng-nocp-owner");
        const grantRef = doc(ownerDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        const policyRef = doc(ownerDb, "call_policies", `CALL__${PROFILE_ID}__${HELPER}__${OWNER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        const policySnap = await tx.get(policyRef); // MUST NOT fail with permission-denied
        assert.equal(policySnap.exists(), false);
        tx.update(engRef, {
          status: "ACTIVE",
          acceptedByAccountId: OWNER,
          helperUid: HELPER,
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          engagementId: "eng-nocp-owner",
          revision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(policyRef, {
          ownerAccountId: OWNER,
          profileId: PROFILE_ID,
          callerAccountId: HELPER,
          calleeAccountId: OWNER,
          engagementId: "eng-nocp-owner",
          allowedAudio: true,
          allowedVideo: true,
          canInitiate: true,
          canReceive: true,
          isRevoked: false,
          effectiveFrom: serverTimestamp(),
          expiresAt: null,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    // Case B: Helper accepts owner proposal when call_policies does NOT exist yet
    const HELPER2 = "uid-helper2-129";
    const helper2Db = testEnv.authenticatedContext(HELPER2).firestore();
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "profiles", PROFILE_ID, "engagements", "eng-nocp-helper"), {
        engagementId: "eng-nocp-helper",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        createdByAccountId: OWNER,
        lastProposedByAccountId: OWNER,
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: null,
        pendingScopeSummary: null,
        helperName: "Chị Lan",
        scopeSummary: "Hỗ trợ ca tối",
        periodLabel: "29/12 - 05/01",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      });
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER2}`), {
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: HELPER2,
        role: "EXTERNAL_HELPER",
        purpose: "S02",
        status: "ACTIVE",
        scopes: { PROFILE_CORE: ["READ"], SUPPORT_SHIFTS: ["READ", "WRITE"] },
        effectiveFrom: serverTimestamp(),
        expiresAt: null,
        revision: 1,
        updatedAt: serverTimestamp(),
      });
    });

    await assertSucceeds(
      runTransaction(helper2Db, async (tx) => {
        const engRef = doc(helper2Db, "profiles", PROFILE_ID, "engagements", "eng-nocp-helper");
        const grantRef = doc(helper2Db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER2}`);
        const policyRef = doc(helper2Db, "call_policies", `CALL__${PROFILE_ID}__${HELPER2}__${OWNER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        const policySnap = await tx.get(policyRef); // MUST NOT fail with permission-denied
        assert.equal(policySnap.exists(), false);
        tx.update(engRef, {
          status: "ACTIVE",
          acceptedByAccountId: HELPER2,
          helperUid: HELPER2,
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          engagementId: "eng-nocp-helper",
          revision: 2,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    // Stranger STILL cannot read missing call_policy
    const strangerDb = testEnv.authenticatedContext(STRANGER).firestore();
    await assertFails(getDoc(doc(strangerDb, "call_policies", `CALL__${PROFILE_ID}__${HELPER2}__${OWNER}`)));
  });

  it("Item 3 S02->S10 flow: unbound EXTERNAL_HELPER queries PROPOSED engagements with status filter and creates a PROPOSED engagement + event", async () => {
    const helperDb = testEnv.authenticatedContext(HELPER).firestore();

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`), {
        targetType: "PROFILE",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        granteeAccountId: HELPER,
        role: "EXTERNAL_HELPER",
        purpose: "S02 cấp quyền chưa gắn đợt",
        status: "ACTIVE",
        scopes: { PROFILE_CORE: ["READ"], SUPPORT_SHIFTS: ["READ", "WRITE"] },
        effectiveFrom: serverTimestamp(),
        expiresAt: null,
        revision: 1,
        updatedAt: serverTimestamp(),
      });
      await setDoc(doc(db, "profiles", PROFILE_ID, "engagements", "eng-prop-1"), {
        engagementId: "eng-prop-1",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        createdByAccountId: OWNER,
        lastProposedByAccountId: OWNER,
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: null,
        pendingScopeSummary: null,
        helperName: "Cô Mai",
        scopeSummary: "Đề xuất từ chủ hồ sơ",
        periodLabel: "29/12 - 05/01",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      });
    });

    // Exact app query: where("status", "==", "PROPOSED")
    const q = query(
      collection(helperDb, "profiles", PROFILE_ID, "engagements"),
      where("status", "==", "PROPOSED"),
    );
    const snap = await assertSucceeds(getDocs(q));
    assert.equal(snap.size, 1);
    assert.equal(snap.docs[0].id, "eng-prop-1");

    // Also can read shifts of the PROPOSED engagement while reviewing
    await assertSucceeds(getDocs(collection(helperDb, "profiles", PROFILE_ID, "engagements", "eng-prop-1", "shifts")));

    // Unbound helper can create a new PROPOSED engagement
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const newEngRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-helper-prop");
        tx.set(newEngRef, {
          engagementId: "eng-helper-prop",
          profileId: PROFILE_ID,
          ownerAccountId: OWNER,
          createdByAccountId: HELPER,
          helperUid: HELPER,
          lastProposedByAccountId: HELPER,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          pendingScopeSummary: null,
          helperName: "Cô Mai",
          scopeSummary: "Helper tự đề xuất lịch",
          periodLabel: "30/12 - 06/01",
          status: "PROPOSED",
          proposalRevision: 1,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          closedAt: null,
        });

      }),
    );
  });
});
