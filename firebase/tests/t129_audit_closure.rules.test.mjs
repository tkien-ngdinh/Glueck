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
        tx.set(doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-helper-accept-1"), {
          eventId: "ev-helper-accept-1",
          profileId: PROFILE_ID,
          engagementId: ENG_ID,
          eventType: "PROPOSAL_ACCEPTED",
          title: "Đã chấp nhận đề xuất đợt hỗ trợ",
          detail: "Kích hoạt phiên bản #2",
          actorAccountId: HELPER,
          actorName: "Cô Mai",
          createdAt: serverTimestamp(),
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
        tx.set(doc(ownerDb, "profiles", PROFILE_ID, "support_events", "ev-nocp-owner-accept"), {
          eventId: "ev-nocp-owner-accept",
          profileId: PROFILE_ID,
          engagementId: "eng-nocp-owner",
          eventType: "PROPOSAL_ACCEPTED",
          title: "Đã chấp nhận đề xuất đợt hỗ trợ",
          detail: "Kích hoạt phiên bản #2",
          actorAccountId: OWNER,
          actorName: "Chủ hồ sơ",
          createdAt: serverTimestamp(),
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
        tx.set(doc(helper2Db, "profiles", PROFILE_ID, "support_events", "ev-nocp-helper-accept"), {
          eventId: "ev-nocp-helper-accept",
          profileId: PROFILE_ID,
          engagementId: "eng-nocp-helper",
          eventType: "PROPOSAL_ACCEPTED",
          title: "Đã chấp nhận đề xuất đợt hỗ trợ",
          detail: "Kích hoạt phiên bản #2",
          actorAccountId: HELPER2,
          actorName: "Chị Lan",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // Stranger STILL cannot read missing call_policy
    const strangerDb = testEnv.authenticatedContext(STRANGER).firestore();
    await assertFails(getDoc(doc(strangerDb, "call_policies", `CALL__${PROFILE_ID}__${HELPER2}__${OWNER}`)));
  });

  it("Item 3 S02->S10 flow: unbound EXTERNAL_HELPER follows exact app tx order for create, counter-propose, accept + support_events", async () => {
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
      await setDoc(doc(db, "profiles", PROFILE_ID, "engagements", "eng-other-active"), {
        engagementId: "eng-other-active",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        createdByAccountId: OWNER,
        lastProposedByAccountId: OWNER,
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: "uid-other-helper",
        pendingScopeSummary: null,
        helperName: "Người khác",
        scopeSummary: "Đợt active của người khác",
        periodLabel: "20/12 - 28/12",
        status: "ACTIVE",
        proposalRevision: 2,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      });
    });

    // 1. Exact app list query: where("status", "==", "PROPOSED")
    const q = query(
      collection(helperDb, "profiles", PROFILE_ID, "engagements"),
      where("status", "==", "PROPOSED"),
    );
    const snap = await assertSucceeds(getDocs(q));
    assert.equal(snap.size, 1);
    assert.equal(snap.docs[0].id, "eng-prop-1");

    // 2. Default S10 load on non-existent engagement-01 & shifts succeeds; other ACTIVE engagement stays denied
    const missingSnap = await assertSucceeds(getDoc(doc(helperDb, "profiles", PROFILE_ID, "engagements", "engagement-01")));
    assert.equal(missingSnap.exists(), false);
    await assertSucceeds(getDocs(collection(helperDb, "profiles", PROFILE_ID, "engagements", "engagement-01", "shifts")));
    await assertSucceeds(getDocs(collection(helperDb, "profiles", PROFILE_ID, "engagements", "eng-prop-1", "shifts")));
    await assertFails(getDoc(doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-other-active")));
    await assertFails(getDocs(collection(helperDb, "profiles", PROFILE_ID, "engagements", "eng-other-active", "shifts")));

    // 3. Exact app createEngagement tx: tx.get(profile) -> tx.get(newEng) -> tx.get(grant) -> tx.set(newEng) -> tx.set(event)
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const profileRef = doc(helperDb, "profiles", PROFILE_ID);
        const newEngRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-helper-prop");
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        const eventRef = doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-create-1");
        const profileSnap = await tx.get(profileRef);
        assert.equal(profileSnap.exists(), true);
        const existingSnap = await tx.get(newEngRef);
        assert.equal(existingSnap.exists(), false);
        await tx.get(grantRef);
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
        tx.set(eventRef, {
          eventId: "ev-create-1",
          profileId: PROFILE_ID,
          engagementId: "eng-helper-prop",
          eventType: "ENGAGEMENT_CREATED",
          title: "Tạo đợt hỗ trợ cho Cô Mai",
          detail: "30/12 - 06/01 · Helper tự đề xuất lịch",
          actorAccountId: HELPER,
          actorName: "Cô Mai",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // 4. Exact app counterProposeEngagement tx on PROPOSED engagement + PROPOSAL_UPDATED event
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const engRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-prop-1");
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        const eventRef = doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-counter-1");
        const engSnap = await tx.get(engRef);
        assert.equal(engSnap.exists(), true);
        await tx.get(grantRef);
        tx.update(engRef, {
          scopeSummary: "Đổi sang hỗ trợ ca chiều 14:00 - 18:00",
          pendingScopeSummary: null,
          status: "PROPOSED",
          lastProposedByAccountId: HELPER,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(eventRef, {
          eventId: "ev-counter-1",
          profileId: PROFILE_ID,
          engagementId: "eng-prop-1",
          eventType: "PROPOSAL_UPDATED",
          title: "Cập nhật đề xuất phiên bản #2",
          detail: "Đổi sang hỗ trợ ca chiều 14:00 - 18:00",
          actorAccountId: HELPER,
          actorName: "Cô Mai",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // 5. Unbound helper STILL cannot forge standalone support_events outside a matching engagement tx
    await assertFails(
      setDoc(doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-forged-note"), {
        eventId: "ev-forged-note",
        profileId: PROFILE_ID,
        engagementId: "eng-prop-1",
        eventType: "COMMUNITY_NOTE",
        title: "Spam",
        detail: "Standalone event",
        actorAccountId: HELPER,
        actorName: "Cô Mai",
        createdAt: serverTimestamp(),
      }),
    );
    await assertFails(
      setDoc(doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-forged-update"), {
        eventId: "ev-forged-update",
        profileId: PROFILE_ID,
        engagementId: "eng-prop-1",
        eventType: "PROPOSAL_UPDATED",
        title: "Fake update",
        detail: "No revision increment",
        actorAccountId: HELPER,
        actorName: "Cô Mai",
        createdAt: serverTimestamp(),
      }),
    );
  });

  it("Item 1 two-helper hijack guard: h2 cannot counter-propose or accept h1's proposal while valid h1 <-> owner flow succeeds", async () => {
    const ownerDb = testEnv.authenticatedContext(OWNER).firestore();
    const helperDb = testEnv.authenticatedContext(HELPER).firestore();
    const HELPER2 = "uid-helper2-129";
    const helper2Db = testEnv.authenticatedContext(HELPER2).firestore();

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      for (const [uid, purpose] of [
        [HELPER, "S02 cấp quyền h1"],
        [HELPER2, "S02 cấp quyền h2"],
      ]) {
        await setDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${uid}`), {
          targetType: "PROFILE",
          profileId: PROFILE_ID,
          ownerAccountId: OWNER,
          granteeAccountId: uid,
          role: "EXTERNAL_HELPER",
          purpose,
          status: "ACTIVE",
          scopes: { PROFILE_CORE: ["READ"], SUPPORT_SHIFTS: ["READ", "WRITE"] },
          effectiveFrom: serverTimestamp(),
          expiresAt: null,
          revision: 1,
          updatedAt: serverTimestamp(),
        });
      }
    });

    // 1. h1 creates proposal eng-two-helpers (+ ENGAGEMENT_CREATED event)
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const profileRef = doc(helperDb, "profiles", PROFILE_ID);
        const engRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-two-helpers");
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        await tx.get(profileRef);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.set(engRef, {
          engagementId: "eng-two-helpers",
          profileId: PROFILE_ID,
          ownerAccountId: OWNER,
          createdByAccountId: HELPER,
          helperUid: HELPER,
          lastProposedByAccountId: HELPER,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          pendingScopeSummary: null,
          helperName: "Cô Mai (h1)",
          scopeSummary: "Đề xuất của h1",
          periodLabel: "30/12 - 06/01",
          status: "PROPOSED",
          proposalRevision: 1,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          closedAt: null,
        });
        tx.set(doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-2h-create"), {
          eventId: "ev-2h-create",
          profileId: PROFILE_ID,
          engagementId: "eng-two-helpers",
          eventType: "ENGAGEMENT_CREATED",
          title: "Tạo đợt hỗ trợ cho Cô Mai (h1)",
          detail: "30/12 - 06/01 · Đề xuất của h1",
          actorAccountId: HELPER,
          actorName: "Cô Mai (h1)",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // 2. h2 tries to hijack by counter-proposing on h1's proposal -> DENIED
    await assertFails(
      runTransaction(helper2Db, async (tx) => {
        const engRef = doc(helper2Db, "profiles", PROFILE_ID, "engagements", "eng-two-helpers");
        const grantRef = doc(helper2Db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER2}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.update(engRef, {
          scopeSummary: "h2 chiếm đề xuất",
          pendingScopeSummary: null,
          status: "PROPOSED",
          lastProposedByAccountId: HELPER2,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(helper2Db, "profiles", PROFILE_ID, "support_events", "ev-2h-hijack-counter"), {
          eventId: "ev-2h-hijack-counter",
          profileId: PROFILE_ID,
          engagementId: "eng-two-helpers",
          eventType: "PROPOSAL_UPDATED",
          title: "Cập nhật đề xuất phiên bản #2",
          detail: "h2 chiếm đề xuất",
          actorAccountId: HELPER2,
          actorName: "Người hỗ trợ 2",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // 3. h1 edits own proposal -> ALLOWED
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const engRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-two-helpers");
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.update(engRef, {
          scopeSummary: "h1 sửa lại ca sáng",
          pendingScopeSummary: null,
          status: "PROPOSED",
          lastProposedByAccountId: HELPER,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-2h-h1-edit"), {
          eventId: "ev-2h-h1-edit",
          profileId: PROFILE_ID,
          engagementId: "eng-two-helpers",
          eventType: "PROPOSAL_UPDATED",
          title: "Cập nhật đề xuất phiên bản #2",
          detail: "h1 sửa lại ca sáng",
          actorAccountId: HELPER,
          actorName: "Cô Mai (h1)",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // 4. Owner counter-proposes back (helperUid stays h1) -> ALLOWED
    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const engRef = doc(ownerDb, "profiles", PROFILE_ID, "engagements", "eng-two-helpers");
        await tx.get(engRef);
        tx.update(engRef, {
          scopeSummary: "Chủ hồ sơ đề nghị ca chiều",
          pendingScopeSummary: null,
          status: "PROPOSED",
          lastProposedByAccountId: OWNER,
          lastProposedSide: "OWNER_SIDE",
          acceptedByAccountId: null,
          proposalRevision: 3,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(ownerDb, "profiles", PROFILE_ID, "support_events", "ev-2h-owner-counter"), {
          eventId: "ev-2h-owner-counter",
          profileId: PROFILE_ID,
          engagementId: "eng-two-helpers",
          eventType: "PROPOSAL_UPDATED",
          title: "Cập nhật đề xuất phiên bản #3",
          detail: "Chủ hồ sơ đề nghị ca chiều",
          actorAccountId: OWNER,
          actorName: "Chủ hồ sơ",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // 5. h2 tries to accept h1's proposal after Owner responded -> DENIED
    await assertFails(
      runTransaction(helper2Db, async (tx) => {
        const engRef = doc(helper2Db, "profiles", PROFILE_ID, "engagements", "eng-two-helpers");
        const grantRef = doc(helper2Db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER2}`);
        const policyRef = doc(helper2Db, "call_policies", `CALL__${PROFILE_ID}__${HELPER2}__${OWNER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        await tx.get(policyRef);
        tx.update(engRef, {
          status: "ACTIVE",
          acceptedByAccountId: HELPER2,
          helperUid: HELPER2,
          proposalRevision: 4,
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          engagementId: "eng-two-helpers",
          revision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(helper2Db, "profiles", PROFILE_ID, "support_events", "ev-2h-hijack-accept"), {
          eventId: "ev-2h-hijack-accept",
          profileId: PROFILE_ID,
          engagementId: "eng-two-helpers",
          eventType: "PROPOSAL_ACCEPTED",
          title: "Đã chấp nhận đề xuất đợt hỗ trợ",
          detail: "Kích hoạt phiên bản #4",
          actorAccountId: HELPER2,
          actorName: "Người hỗ trợ 2",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // 6. h2 tries to counter-propose after Owner responded -> DENIED
    await assertFails(
      runTransaction(helper2Db, async (tx) => {
        const engRef = doc(helper2Db, "profiles", PROFILE_ID, "engagements", "eng-two-helpers");
        const grantRef = doc(helper2Db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER2}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.update(engRef, {
          scopeSummary: "h2 xen ngang sau chủ hồ sơ",
          pendingScopeSummary: null,
          status: "PROPOSED",
          lastProposedByAccountId: HELPER2,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          proposalRevision: 4,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(helper2Db, "profiles", PROFILE_ID, "support_events", "ev-2h-hijack-after-owner"), {
          eventId: "ev-2h-hijack-after-owner",
          profileId: PROFILE_ID,
          engagementId: "eng-two-helpers",
          eventType: "PROPOSAL_UPDATED",
          title: "Cập nhật đề xuất phiên bản #4",
          detail: "h2 xen ngang sau chủ hồ sơ",
          actorAccountId: HELPER2,
          actorName: "Người hỗ trợ 2",
          createdAt: serverTimestamp(),
        });
      }),
    );

    // 7. h1 accepts Owner's counter-proposal -> ALLOWED & binds h1 only
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const engRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-two-helpers");
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        const policyRef = doc(helperDb, "call_policies", `CALL__${PROFILE_ID}__${HELPER}__${OWNER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        await tx.get(policyRef);
        tx.update(engRef, {
          status: "ACTIVE",
          acceptedByAccountId: HELPER,
          helperUid: HELPER,
          proposalRevision: 4,
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          engagementId: "eng-two-helpers",
          revision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-2h-h1-accept"), {
          eventId: "ev-2h-h1-accept",
          profileId: PROFILE_ID,
          engagementId: "eng-two-helpers",
          eventType: "PROPOSAL_ACCEPTED",
          title: "Đã chấp nhận đề xuất đợt hỗ trợ",
          detail: "Kích hoạt phiên bản #4",
          actorAccountId: HELPER,
          actorName: "Cô Mai (h1)",
          createdAt: serverTimestamp(),
        });
      }),
    );

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      const engSnap = await getDoc(doc(db, "profiles", PROFILE_ID, "engagements", "eng-two-helpers"));
      const h1Grant = await getDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`));
      const h2Grant = await getDoc(doc(db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER2}`));
      assert.equal(engSnap.data().helperUid, HELPER);
      assert.equal(engSnap.data().acceptedByAccountId, HELPER);
      assert.equal(h1Grant.data().engagementId, "eng-two-helpers");
      assert.equal(h2Grant.data().engagementId ?? null, null);
    });

    // 8. Owner-created open proposal (helperUid == null): once h1 counter-proposes, h2 is blocked
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "profiles", PROFILE_ID, "engagements", "eng-owner-open"), {
        engagementId: "eng-owner-open",
        profileId: PROFILE_ID,
        ownerAccountId: OWNER,
        createdByAccountId: OWNER,
        helperUid: null,
        lastProposedByAccountId: OWNER,
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: null,
        pendingScopeSummary: null,
        helperName: "Người hỗ trợ",
        scopeSummary: "Đợt mở do chủ hồ sơ tạo",
        periodLabel: "02/01 - 09/01",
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
        purpose: "S02 cấp quyền h1 (đợt mở)",
        status: "ACTIVE",
        scopes: { PROFILE_CORE: ["READ"], SUPPORT_SHIFTS: ["READ", "WRITE"] },
        effectiveFrom: serverTimestamp(),
        expiresAt: null,
        revision: 1,
        updatedAt: serverTimestamp(),
      });
    });

    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const engRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-owner-open");
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.update(engRef, {
          scopeSummary: "h1 nhận đề xuất mở",
          pendingScopeSummary: null,
          status: "PROPOSED",
          lastProposedByAccountId: HELPER,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-open-h1-counter"), {
          eventId: "ev-open-h1-counter",
          profileId: PROFILE_ID,
          engagementId: "eng-owner-open",
          eventType: "PROPOSAL_UPDATED",
          title: "Cập nhật đề xuất phiên bản #2",
          detail: "h1 nhận đề xuất mở",
          actorAccountId: HELPER,
          actorName: "Cô Mai (h1)",
          createdAt: serverTimestamp(),
        });
      }),
    );

    await assertFails(
      runTransaction(helper2Db, async (tx) => {
        const engRef = doc(helper2Db, "profiles", PROFILE_ID, "engagements", "eng-owner-open");
        const grantRef = doc(helper2Db, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER2}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.update(engRef, {
          scopeSummary: "h2 xen vào đợt mở của h1",
          pendingScopeSummary: null,
          status: "PROPOSED",
          lastProposedByAccountId: HELPER2,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          proposalRevision: 3,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(helper2Db, "profiles", PROFILE_ID, "support_events", "ev-open-h2-hijack"), {
          eventId: "ev-open-h2-hijack",
          profileId: PROFILE_ID,
          engagementId: "eng-owner-open",
          eventType: "PROPOSAL_UPDATED",
          title: "Cập nhật đề xuất phiên bản #3",
          detail: "h2 xen vào đợt mở của h1",
          actorAccountId: HELPER2,
          actorName: "Người hỗ trợ 2",
          createdAt: serverTimestamp(),
        });
      }),
    );

    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const engRef = doc(helperDb, "profiles", PROFILE_ID, "engagements", "eng-owner-open");
        const grantRef = doc(helperDb, "profile_grants", `PROFILE__${PROFILE_ID}__${HELPER}`);
        await tx.get(engRef);
        await tx.get(grantRef);
        tx.update(engRef, {
          scopeSummary: "h1 tự sửa đợt mở",
          pendingScopeSummary: null,
          status: "PROPOSED",
          lastProposedByAccountId: HELPER,
          lastProposedSide: "HELPER_SIDE",
          acceptedByAccountId: null,
          proposalRevision: 3,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(helperDb, "profiles", PROFILE_ID, "support_events", "ev-open-h1-edit"), {
          eventId: "ev-open-h1-edit",
          profileId: PROFILE_ID,
          engagementId: "eng-owner-open",
          eventType: "PROPOSAL_UPDATED",
          title: "Cập nhật đề xuất phiên bản #3",
          detail: "h1 tự sửa đợt mở",
          actorAccountId: HELPER,
          actorName: "Cô Mai (h1)",
          createdAt: serverTimestamp(),
        });
      }),
    );
  });
});
