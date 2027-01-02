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
  arrayUnion,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  writeBatch,
  where,
} from "firebase/firestore";

const __dirname = dirname(fileURLToPath(import.meta.url));
const RULES_PATH = resolve(__dirname, "../firestore.rules");

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: process.env.FIREBASE_TEST_PROJECT_ID ?? "glueck-app-60a0d",
    firestore: {
      rules: readFileSync(RULES_PATH, "utf8"),
      host: (process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080").split(":")[0],
      port: Number((process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080").split(":")[1]),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  await testEnv.cleanup();
});

async function seedProfile(profileId, ownerUid) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "profiles", profileId), {
      ownerAccountId: ownerUid,
      displayName: "Demo Profile",
      updatedAt: Timestamp.now(),
    });
    await setDoc(doc(db, "profiles", profileId, "medications", "med-1"), {
      displayName: "Metformin 500mg",
      updatedAt: Timestamp.now(),
    });
    await setDoc(doc(db, "profiles", profileId, "health_logs", "log-1"), {
      systolic: 126,
      updatedAt: Timestamp.now(),
    });
  });
}

async function seedHousehold(householdId, ownerUid) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "households", householdId), {
      ownerAccountId: ownerUid,
      name: "Demo Household",
      updatedAt: Timestamp.now(),
    });
    await setDoc(doc(db, "households", householdId, "inventory", "stock-1"), {
      displayName: "Paracetamol",
      quantity: 10,
      updatedAt: Timestamp.now(),
    });
    await setDoc(doc(db, "households", householdId, "shared_assets", "asset-1"), {
      name: "Blood pressure cuff",
      updatedAt: Timestamp.now(),
    });
  });
}

describe("G3 goals and symptom events", () => {
  it("allows immutable authored versions and protects health records by profile", async () => {
    await seedProfile("goal-profile", "goal-owner");
    const owner = testEnv.authenticatedContext("goal-owner").firestore();
    const other = testEnv.authenticatedContext("goal-other").firestore();
    const goal = (db, id = "steps") => doc(db, "profiles", "goal-profile", "goals", id);
    const version = {
      metric: "Steps", dailyTarget: 4500, effectiveDay: Math.floor(Date.now() / 86400000),
      status: "ACTIVE", phaseChange: true, recordedByAccountId: "goal-owner", createdAt: serverTimestamp(),
    };
    await assertSucceeds(setDoc(goal(owner), version));
    await assertFails(updateDoc(goal(owner), { dailyTarget: 6000 }));
    await assertFails(setDoc(goal(owner, "invalid"), { ...version, dailyTarget: 0 }));
    await assertFails(setDoc(goal(owner, "past"), { ...version, effectiveDay: version.effectiveDay - 7 }));
    await assertFails(getDoc(goal(other)));
    const event = (db) => doc(db, "profiles", "goal-profile", "symptom_events", "event");
    await assertSucceeds(setDoc(event(owner), {
      description: "Test entry", occurredAtEpochMillis: Date.now() - 1000,
      recordedByAccountId: "goal-owner", recordedAt: serverTimestamp(),
    }));
    await assertFails(getDoc(event(other)));
    await assertSucceeds(setDoc(doc(owner, "profiles", "goal-profile", "symptom_events", "minor-skew"), {
      description: "Clock slightly ahead", occurredAtEpochMillis: Date.now() + 30_000,
      recordedByAccountId: "goal-owner", recordedAt: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(owner, "profiles", "goal-profile", "symptom_events", "far-future"), {
      description: "Clock too far ahead", occurredAtEpochMillis: Date.now() + 120_000,
      recordedByAccountId: "goal-owner", recordedAt: serverTimestamp(),
    }));
  });
});

describe("C25 channel membership", () => {
  it("bounds source history by membership and revokes access without client writes", async () => {
    const channel = (db) => doc(db, "care_chat_channels", "family");
    const member = (db) => doc(db, "care_chat_channels", "family", "members", "member");
    const source = (db) => doc(db, "care_chat_channels", "family", "published_sources", "CHAT_MESSAGE:source");
    const joinedAt = Date.now() - 1000;
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(channel(db), { type: "FAMILY" });
      await setDoc(member(db), { role: "MEMBER", joinedAtEpochMillis: joinedAt });
      await setDoc(source(db), { createdByAccountId: "sender", sentAtEpochMillis: joinedAt - 1 });
    });
    const authorized = testEnv.authenticatedContext("member").firestore();
    const outsider = testEnv.authenticatedContext("outsider").firestore();
    await assertSucceeds(getDoc(channel(authorized)));
    await assertFails(getDoc(channel(outsider)));
    await assertFails(getDoc(source(authorized)));
    await assertFails(updateDoc(member(authorized), { joinedAtEpochMillis: 1 }));
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(source(ctx.firestore()), { sentAtEpochMillis: joinedAt });
    });
    await assertSucceeds(getDoc(source(authorized)));
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(member(ctx.firestore()), { removedAtEpochMillis: Date.now() });
    });
    await assertFails(getDoc(channel(authorized)));
  });

  it("supports direct members and closes an engagement channel when the engagement closes", async () => {
    await seedProfile("chat-profile", "member");
    const db = testEnv.authenticatedContext("member").firestore();
    const outsider = testEnv.authenticatedContext("direct-outsider").firestore();
    const channel = (firestore, id) => doc(firestore, "care_chat_channels", id);
    const engagement = (firestore) => doc(firestore, "profiles", "chat-profile", "engagements", "care-slot");
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const admin = ctx.firestore();
      await setDoc(engagement(admin), { status: "ACTIVE" });
      await setDoc(channel(admin, "direct"), { type: "DIRECT_1ON1" });
      await setDoc(channel(admin, "care"), {
        type: "CARE_ENGAGEMENT", profileId: "chat-profile", engagementId: "care-slot",
        expiresAtEpochMillis: Date.now() + 60_000,
      });
      for (const id of ["direct", "care"]) {
        await setDoc(doc(admin, "care_chat_channels", id, "members", "member"), {
          role: "MEMBER", joinedAtEpochMillis: Date.now() - 10_000,
        });
      }
    });
    await assertSucceeds(getDoc(channel(db, "direct")));
    await assertFails(getDoc(channel(outsider, "direct")));
    await assertSucceeds(getDoc(channel(db, "care")));
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(engagement(ctx.firestore()), { status: "CLOSED" });
    });
    await assertFails(getDoc(channel(db, "care")));
  });
});

describe("C08 child profile links", () => {
  it("requires ownership at both ends and creates no access for a third party", async () => {
    await seedProfile("parent-profile", "parent");
    await seedProfile("child-profile", "parent");
    await seedProfile("unrelated-profile", "unrelated");
    const parent = testEnv.authenticatedContext("parent").firestore();
    const outsider = testEnv.authenticatedContext("unrelated").firestore();
    const link = (db, childId) => doc(db, "profiles", "parent-profile", "child_profile_links", childId);
    const record = { birthDay: 20000, recordedByAccountId: "parent", createdAt: serverTimestamp() };
    await assertSucceeds(setDoc(link(parent, "child-profile"), record));
    await assertFails(setDoc(link(parent, "unrelated-profile"), record));
    await assertFails(getDoc(link(outsider, "child-profile")));
    await assertFails(getDoc(doc(outsider, "profiles", "child-profile")));
  });

  it("allows a new owned child and link in one commit", async () => {
    await seedProfile("new-parent-profile", "new-parent");
    const parent = testEnv.authenticatedContext("new-parent").firestore();
    const batch = writeBatch(parent);
    batch.set(doc(parent, "profiles", "new-child-profile"), {
      displayName: "Test child", birthYear: 2026, ownerAccountId: "new-parent",
      updatedAt: serverTimestamp(), updatedByAccountId: "new-parent", revision: 1,
    });
    const link = doc(parent, "profiles", "new-parent-profile", "child_profile_links", "new-child-profile");
    batch.set(link, { birthDay: 20400, recordedByAccountId: "new-parent", createdAt: serverTimestamp() });
    await assertSucceeds(batch.commit());
    await assertSucceeds(getDoc(link));
  });

  it("lets a MATERNAL_CHILD caregiver edit pregnancy settings while keeping child_profile_links owner-only", async () => {
    await seedProfile("mom-profile", "mom-owner");
    await seedProfile("baby-profile", "mom-owner");
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const admin = ctx.firestore();
      await setDoc(doc(admin, "profile_grants", "PROFILE__mom-profile__caregiver"), {
        targetType: "PROFILE",
        profileId: "mom-profile",
        ownerAccountId: "mom-owner",
        granteeAccountId: "caregiver",
        role: "FAMILY_CAREGIVER",
        status: "ACTIVE",
        scopes: { MATERNAL_CHILD: ["READ", "WRITE"] },
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        updatedAt: serverTimestamp(),
        revision: 1,
      });
    });
    const caregiver = testEnv.authenticatedContext("caregiver").firestore();
    const dueRef = doc(caregiver, "profiles", "mom-profile", "pregnancy_settings", "current");
    await assertSucceeds(setDoc(dueRef, {
      dueDay: 20_950, recordedByAccountId: "caregiver", updatedAt: serverTimestamp(),
    }));
    await assertSucceeds(getDoc(dueRef));
    await assertFails(getDocs(collection(caregiver, "profiles", "mom-profile", "child_profile_links")));
    await assertFails(setDoc(doc(caregiver, "profiles", "mom-profile", "child_profile_links", "baby-profile"), {
      birthDay: 20_400, recordedByAccountId: "caregiver", createdAt: serverTimestamp(),
    }));
  });
});

describe("C07 user thresholds", () => {
  it("keeps profile scope and rejects invalid bounds and spoofed authors", async () => {
    await seedProfile("threshold-profile", "threshold-owner");
    const owner = testEnv.authenticatedContext("threshold-owner").firestore();
    const other = testEnv.authenticatedContext("threshold-other").firestore();
    const threshold = (db) => doc(db, "profiles", "threshold-profile", "health_thresholds", "Steps");
    const fields = {
      lower: 50, upper: 100, effectiveAtEpochMillis: 1000,
      setByAccountId: "threshold-owner", recordedAt: serverTimestamp(),
    };
    await assertSucceeds(setDoc(threshold(owner), fields));
    await assertSucceeds(getDoc(threshold(owner)));
    await assertFails(getDoc(threshold(other)));
    await assertFails(setDoc(threshold(other), fields));
    await assertFails(setDoc(threshold(owner), { ...fields, lower: 101 }));
    await assertFails(setDoc(threshold(owner), { ...fields, setByAccountId: "threshold-other" }));
  });
});

describe("C08 maternal records", () => {
  it("allows a profile owner to create, edit and tombstone records within that profile", async () => {
    await seedProfile("maternal-profile", "maternal-owner");
    const owner = testEnv.authenticatedContext("maternal-owner").firestore();
    const other = testEnv.authenticatedContext("maternal-other").firestore();
    const record = (db, id) => doc(db, "profiles", "maternal-profile", "maternal_child", id);
    const pregnancy = { type: "PREGNANCY", revision: 1, occurredAtEpochMillis: 1000, gestationalWeek: 16 };
    const feeding = { type: "FEEDING", revision: 1, occurredAtEpochMillis: 1500, durationMinutes: 20 };
    await assertSucceeds(setDoc(record(owner, "pregnancy"), pregnancy));
    await assertSucceeds(setDoc(record(owner, "feeding"), feeding));
    await assertFails(getDoc(record(other, "pregnancy")));
    await assertFails(updateDoc(record(other, "feeding"), { durationMinutes: 30, revision: 2 }));
    await assertSucceeds(updateDoc(record(owner, "feeding"), { durationMinutes: 25, revision: 2 }));
    assert.equal((await getDoc(record(owner, "feeding"))).data().durationMinutes, 25);
    await assertSucceeds(updateDoc(record(owner, "pregnancy"), { deleted: true, revision: 2 }));
    assert.equal((await getDoc(record(owner, "pregnancy"))).data().deleted, true);
    await assertFails(deleteDoc(record(owner, "pregnancy")));
  });
});

describe("C01 Firestore timeline (#107)", () => {
  it("checks source scope, preserves revisions and blocks a revoked timeline reader", async () => {
    await seedProfile("p107", "owner107");
    const owner = testEnv.authenticatedContext("owner107").firestore();
    const reader = testEnv.authenticatedContext("reader107").firestore();
    const grant = doc(owner, "profile_grants", "PROFILE__p107__reader107");
    await assertSucceeds(setDoc(grant, {
      targetType: "PROFILE", profileId: "p107", ownerAccountId: "owner107",
      granteeAccountId: "reader107", role: "VIEW_ONLY", status: "ACTIVE",
      scopes: { HEALTH_TRACKING: ["READ"] }, revision: 1,
      effectiveFrom: Timestamp.fromMillis(1), updatedAt: serverTimestamp(),
    }));
    const item = {
      scope: "HEALTH_TRACKING", sourceType: "HEALTH_LOG", sourceId: "health1",
      sourceRevision: 1, engagementId: null,
      createdByAccountId: "owner107", publishedByAccountId: "owner107",
      timestampUtcEpochMillis: 10, summary: "Activity logged", withdrawn: false,
    };
    const path = ["profiles", "p107", "timeline", "health1"];
    const ref = doc(owner, ...path);
    const missing = doc(reader, "profiles", "p107", "timeline", "next-health-log");
    await assertSucceeds(getDoc(ref));
    assert.equal((await assertSucceeds(getDoc(missing))).exists(), false);
    await assertFails(setDoc(ref, { ...item, scope: "PROFILE_CORE" }));
    await assertSucceeds(setDoc(ref, item));
    const scoped = query(collection(reader, "profiles", "p107", "timeline"),
      where("scope", "==", "HEALTH_TRACKING"));
    await assertSucceeds(getDocs(scoped));
    await assertFails(getDocs(collection(reader, "profiles", "p107", "timeline")));
    await assertFails(setDoc(ref, { ...item, summary: "Same revision conflict" }));
    await assertSucceeds(setDoc(ref, { ...item, sourceRevision: 2 }));
    await assertSucceeds(setDoc(ref, {
      ...item, sourceRevision: 2, withdrawn: true, summary: null, timestampUtcEpochMillis: null,
    }));
    await assertFails(setDoc(ref, { ...item, sourceRevision: 2 }));
    await assertSucceeds(setDoc(ref, { ...item, sourceRevision: 3 }));
    await assertSucceeds(updateDoc(grant, { status: "REVOKED", revision: 2, updatedAt: serverTimestamp() }));
    await assertFails(getDoc(doc(reader, ...path)));
    await assertFails(getDoc(missing));
    await assertFails(getDocs(scoped));
  });

  it("allows household timeline publishing only within the effective grant scope", async () => {
    await seedHousehold("h107", "owner107");
    const owner = testEnv.authenticatedContext("owner107").firestore();
    const caregiver = testEnv.authenticatedContext("caregiver107").firestore();
    const outsider = testEnv.authenticatedContext("outsider107").firestore();
    const grant = doc(owner, "profile_grants", "HOUSEHOLD__h107__caregiver107");
    const grantData = {
      targetType: "HOUSEHOLD", profileId: "h107", ownerAccountId: "owner107",
      granteeAccountId: "caregiver107", role: "FAMILY_CAREGIVER", status: "ACTIVE",
      scopes: { HOUSEHOLD_INVENTORY: ["READ", "WRITE"] }, revision: 1,
      effectiveFrom: Timestamp.fromMillis(1), updatedAt: serverTimestamp(),
    };
    const next = (db, id) => doc(db, "households", "h107", "timeline", id);
    const missing = next(caregiver, "future-receipt");
    const receipt = {
      scope: "HOUSEHOLD_INVENTORY", sourceType: "STOCK_RECEIPT", sourceId: "receipt",
      sourceRevision: 1, engagementId: null,
      createdByAccountId: "caregiver107", publishedByAccountId: "caregiver107",
      timestampUtcEpochMillis: 10, summary: "Stock received", withdrawn: false,
    };
    const handover = {
      ...receipt, scope: "SHARED_ASSETS", sourceType: "ASSET_HANDOVER", sourceId: "handover",
    };

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const fixture = doc(ctx.firestore(), "profile_grants", grant.id);
      await setDoc(fixture, { ...grantData, expiresAt: Timestamp.fromMillis(2) });
    });
    await assertFails(getDoc(missing));
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const fixture = doc(ctx.firestore(), "profile_grants", grant.id);
      await setDoc(fixture, { ...grantData, effectiveFrom: Timestamp.fromMillis(Date.now() + 600_000) });
    });
    await assertFails(getDoc(missing));
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await deleteDoc(doc(ctx.firestore(), "profile_grants", grant.id));
    });

    await assertSucceeds(setDoc(grant, grantData));
    assert.equal((await assertSucceeds(getDoc(next(owner, "future-receipt")))).exists(), false);
    assert.equal((await assertSucceeds(getDoc(missing))).exists(), false);
    await assertFails(getDoc(next(outsider, "future-receipt")));
    const caregiverReceipt = next(caregiver, "receipt");
    await assertSucceeds(runTransaction(caregiver, async (tx) => {
      assert.equal((await tx.get(caregiverReceipt)).exists(), false);
      tx.set(caregiverReceipt, receipt);
    }));
    await assertSucceeds(getDoc(next(owner, "receipt")));
    await assertSucceeds(getDoc(caregiverReceipt));
    await assertFails(setDoc(next(caregiver, "handover"), handover));
    await assertSucceeds(setDoc(next(owner, "handover"), {
      ...handover, createdByAccountId: "owner107", publishedByAccountId: "owner107",
    }));
    await assertFails(getDoc(next(caregiver, "handover")));
    await assertFails(deleteDoc(caregiverReceipt));
    await assertFails(deleteDoc(next(owner, "receipt")));

    await assertSucceeds(updateDoc(grant, { status: "REVOKED", revision: 2, updatedAt: serverTimestamp() }));
    await assertFails(getDoc(caregiverReceipt));
    await assertFails(getDoc(missing));
  });
});

describe("C02 Firestore Security Rules (#54)", () => {
  // 1. Valid grant & scope enforcement
  it("allows verified owner to create namespaced grant and lets grantee read only granted scopes", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const helperDb = testEnv.authenticatedContext("uid-helper").firestore();

    // Unnamespaced or mismatched grantId must fail even for real owner
    await assertFails(
      setDoc(doc(ownerDb, "profile_grants", "profile-B__uid-helper"), {
        targetType: "PROFILE",
        profileId: "profile-B",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-helper",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: Timestamp.fromMillis(Date.now() + 3_600_000),
        scopes: { PROFILE_CORE: ["READ"], MEDICATION: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    // Valid PROFILE grant succeeds
    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "PROFILE__profile-B__uid-helper"), {
        targetType: "PROFILE",
        profileId: "profile-B",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-helper",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: Timestamp.fromMillis(Date.now() + 3_600_000),
        scopes: { PROFILE_CORE: ["READ"], MEDICATION: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    // Granted scopes succeed; ungranted scope (HEALTH_TRACKING) & ungranted WRITE fail
    await assertSucceeds(getDoc(doc(helperDb, "profiles", "profile-B")));
    await assertSucceeds(getDoc(doc(helperDb, "profiles", "profile-B", "medications", "med-1")));
    await assertFails(getDoc(doc(helperDb, "profiles", "profile-B", "health_logs", "log-1")));
    await assertFails(
      updateDoc(doc(helperDb, "profiles", "profile-B", "medications", "med-1"), {
        displayName: "Tampered",
      })
    );
  });

  // 2. Expired TTL & not-yet-effective grant (server request.time)
  it("denies access when grant TTL has expired or effectiveFrom is in the future", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const expiredDb = testEnv.authenticatedContext("uid-expired").firestore();
    const futureDb = testEnv.authenticatedContext("uid-future").firestore();

    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "PROFILE__profile-B__uid-expired"), {
        targetType: "PROFILE",
        profileId: "profile-B",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-expired",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 3_600_000),
        expiresAt: Timestamp.fromMillis(Date.now() - 10_000),
        scopes: { PROFILE_CORE: ["READ"], MEDICATION: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(getDoc(doc(expiredDb, "profiles", "profile-B")));
    await assertFails(getDoc(doc(expiredDb, "profiles", "profile-B", "medications", "med-1")));

    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "PROFILE__profile-B__uid-future"), {
        targetType: "PROFILE",
        profileId: "profile-B",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-future",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() + 3_600_000),
        expiresAt: null,
        scopes: { PROFILE_CORE: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(getDoc(doc(futureDb, "profiles", "profile-B")));
  });

  // 3. Partial scope revocation & full grant revocation
  it("enforces partial scope revocation immediately while preserving remaining scopes, then full revoke blocks all", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const careDb = testEnv.authenticatedContext("uid-care").firestore();

    const grantRef = doc(ownerDb, "profile_grants", "PROFILE__profile-B__uid-care");
    await assertSucceeds(
      setDoc(grantRef, {
        targetType: "PROFILE",
        profileId: "profile-B",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-care",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { PROFILE_CORE: ["READ"], MEDICATION: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(getDoc(doc(careDb, "profiles", "profile-B", "medications", "med-1")));

    await assertSucceeds(
      updateDoc(grantRef, {
        scopes: { PROFILE_CORE: ["READ"] },
        revision: 2,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(getDoc(doc(careDb, "profiles", "profile-B", "medications", "med-1")));
    await assertSucceeds(getDoc(doc(careDb, "profiles", "profile-B")));

    await assertSucceeds(
      updateDoc(grantRef, {
        status: "REVOKED",
        scopes: {},
        revision: 3,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(getDoc(doc(careDb, "profiles", "profile-B")));
  });

  // 4. Cross-namespace collision protection (profiles/H owned by A vs households/H owned by B)
  it("blocks profile owner from escalating into colliding household ID via profile or household grants", async () => {
    await seedProfile("H", "uid-A");
    await seedHousehold("H", "uid-B");

    const ownerADb = testEnv.authenticatedContext("uid-A").firestore();

    // A cannot attach HOUSEHOLD_INVENTORY or SHARED_ASSETS to PROFILE__H__uid-A
    await assertFails(
      setDoc(doc(ownerADb, "profile_grants", "PROFILE__H__uid-A"), {
        targetType: "PROFILE",
        profileId: "H",
        ownerAccountId: "uid-A",
        granteeAccountId: "uid-A",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { HOUSEHOLD_INVENTORY: ["READ", "WRITE"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(
      setDoc(doc(ownerADb, "profile_grants", "PROFILE__H__uid-A"), {
        targetType: "PROFILE",
        profileId: "H",
        ownerAccountId: "uid-A",
        granteeAccountId: "uid-A",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    // A cannot write HOUSEHOLD__H__uid-A because B owns households/H
    await assertFails(
      setDoc(doc(ownerADb, "profile_grants", "HOUSEHOLD__H__uid-A"), {
        targetType: "HOUSEHOLD",
        profileId: "H",
        ownerAccountId: "uid-A",
        granteeAccountId: "uid-A",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { HOUSEHOLD_INVENTORY: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    // Even with a valid PROFILE__H__uid-A grant, A cannot read/write B's households/H
    await assertSucceeds(
      setDoc(doc(ownerADb, "profile_grants", "PROFILE__H__uid-A"), {
        targetType: "PROFILE",
        profileId: "H",
        ownerAccountId: "uid-A",
        granteeAccountId: "uid-A",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { PROFILE_CORE: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(getDoc(doc(ownerADb, "households", "H", "inventory", "stock-1")));
    await assertFails(getDoc(doc(ownerADb, "households", "H", "shared_assets", "asset-1")));
  });

  // 5. Unauthorized access, self-grant escalation, CallPolicy & Household decoupling, PrivateNote & clock_probe
  it("denies attacker self-grant, unauthenticated reads, enforces decoupling, and protects clock_probe", async () => {
    await seedProfile("profile-B", "uid-B");
    await seedHousehold("household-1", "uid-B");
    await seedHousehold("household-2", "uid-other");
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), "users", "uid-B", "private_notes", "note-1"), {
        body: "Personal diary",
      });
    });

    const unauthDb = testEnv.unauthenticatedContext().firestore();
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const attackerDb = testEnv.authenticatedContext("uid-A").firestore();
    const callerOnlyDb = testEnv.authenticatedContext("uid-caller").firestore();
    const stockReaderDb = testEnv.authenticatedContext("uid-stock").firestore();

    await assertFails(getDoc(doc(unauthDb, "profiles", "profile-B")));

    await assertFails(
      setDoc(doc(attackerDb, "profile_grants", "PROFILE__profile-B__uid-A"), {
        targetType: "PROFILE",
        profileId: "profile-B",
        ownerAccountId: "uid-A",
        granteeAccountId: "uid-A",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { PROFILE_CORE: ["READ", "WRITE"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(getDoc(doc(attackerDb, "profiles", "profile-B")));

    // Active CallPolicy NEVER grants profile or medication read
    await assertSucceeds(
      setDoc(doc(ownerDb, "call_policies", "policy-call-only"), {
        ownerAccountId: "uid-B",
        profileId: "profile-B",
        callerAccountId: "uid-caller",
        calleeAccountId: "uid-B",
        allowedAudio: true,
        allowedVideo: true,
        canInitiate: true,
        canReceive: true,
        isRevoked: false,
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(getDoc(doc(callerOnlyDb, "call_policies", "policy-call-only")));
    await assertFails(getDoc(doc(callerOnlyDb, "profiles", "profile-B")));
    await assertFails(getDoc(doc(callerOnlyDb, "profiles", "profile-B", "medications", "med-1")));

    // Household grant cannot include medical scopes; valid household grant reads ONLY that household
    await assertFails(
      setDoc(doc(ownerDb, "profile_grants", "HOUSEHOLD__household-1__uid-stock"), {
        targetType: "HOUSEHOLD",
        profileId: "household-1",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-stock",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { HOUSEHOLD_INVENTORY: ["READ"], PROFILE_CORE: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "HOUSEHOLD__household-1__uid-stock"), {
        targetType: "HOUSEHOLD",
        profileId: "household-1",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-stock",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { HOUSEHOLD_INVENTORY: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(getDoc(doc(stockReaderDb, "households", "household-1", "inventory", "stock-1")));
    await assertFails(getDoc(doc(stockReaderDb, "households", "household-2", "inventory", "stock-1")));
    await assertFails(getDoc(doc(stockReaderDb, "profiles", "profile-B")));
    await assertFails(getDoc(doc(stockReaderDb, "profiles", "profile-B", "medications", "med-1")));

    // Private notes strictly owner-only
    await assertSucceeds(getDoc(doc(ownerDb, "users", "uid-B", "private_notes", "note-1")));
    await assertFails(getDoc(doc(attackerDb, "users", "uid-B", "private_notes", "note-1")));

    // clock_probe: owner can write serverTimestamp() & read back; spoofed client timestamp or cross-user fails
    const probeRef = doc(ownerDb, "users", "uid-B", "_meta", "clock_probe");
    await assertFails(setDoc(probeRef, { serverTime: Timestamp.fromMillis(Date.now() - 86_400_000) }));
    await assertSucceeds(setDoc(probeRef, { serverTime: serverTimestamp() }));
    await assertSucceeds(getDoc(probeRef));
    await assertFails(getDoc(doc(attackerDb, "users", "uid-B", "_meta", "clock_probe")));
  });

  // 6. Regression: CallPolicy ownership/immutability, Invitation one-time transition & Handoff append-only
  it("enforces CallPolicy immutability, Invitation one-time accept, and Handoff append-only", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const attackerDb = testEnv.authenticatedContext("uid-A").firestore();
    const inviteeDb = testEnv.authenticatedContext("uid-invitee").firestore();

    await assertFails(
      setDoc(doc(attackerDb, "call_policies", "policy-no-profile"), {
        ownerAccountId: "uid-A",
        callerAccountId: "uid-A",
        calleeAccountId: "uid-B",
        isRevoked: false,
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        updatedAt: serverTimestamp(),
      })
    );

    await assertSucceeds(
      setDoc(doc(ownerDb, "call_policies", "policy-1"), {
        ownerAccountId: "uid-B",
        profileId: "profile-B",
        callerAccountId: "uid-B",
        calleeAccountId: "uid-helper",
        isRevoked: false,
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(
      updateDoc(doc(attackerDb, "call_policies", "policy-1"), {
        ownerAccountId: "uid-A",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      updateDoc(doc(ownerDb, "call_policies", "policy-1"), {
        isRevoked: true,
        updatedAt: serverTimestamp(),
      })
    );

    await assertSucceeds(
      setDoc(doc(ownerDb, "invitations", "inv-1"), {
        ownerAccountId: "uid-B",
        inviteeAccountId: "uid-invitee",
        profileId: "profile-B",
        status: "PENDING",
        scopes: { MEDICATION: ["READ"] },
        expiresAt: Timestamp.fromMillis(Date.now() + 3_600_000),
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(
      updateDoc(doc(inviteeDb, "invitations", "inv-1"), {
        status: "ACCEPTED",
        ownerAccountId: "uid-invitee",
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      updateDoc(doc(inviteeDb, "invitations", "inv-1"), {
        status: "ACCEPTED",
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(
      updateDoc(doc(inviteeDb, "invitations", "inv-1"), {
        status: "DECLINED",
        updatedAt: serverTimestamp(),
      })
    );

    const handoffRef = doc(ownerDb, "profiles", "profile-B", "handoffs", "h-1");
    await assertSucceeds(
      setDoc(handoffRef, {
        authorAccountId: "uid-B",
        summary: "Morning BP 126/80",
        status: "SENT",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(
      updateDoc(handoffRef, { summary: "Edited summary", updatedAt: serverTimestamp() })
    );
    await assertSucceeds(
      updateDoc(handoffRef, {
        status: "ACKNOWLEDGED",
        acknowledgedBy: "uid-B",
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(deleteDoc(handoffRef));
  });

  // 7. C10 (#109): Atomic shift claim/lock & append-only support_events
  it("C10 atomic shift lock and append-only support_events enforce single claim and immutability", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const helperDb = testEnv.authenticatedContext("uid-helper").firestore();

    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "PROFILE__profile-B__uid-helper"), {
        targetType: "PROFILE",
        profileId: "profile-B",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-helper",
        role: "EXTERNAL_HELPER",
        engagementId: "eng-01",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: Timestamp.fromMillis(Date.now() + 3_600_000),
        scopes: { SUPPORT_SHIFTS: ["READ", "WRITE"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    const engRef = doc(ownerDb, "profiles", "profile-B", "engagements", "eng-01");
    const engRefHelper = doc(helperDb, "profiles", "profile-B", "engagements", "eng-01");
    await assertSucceeds(
      setDoc(engRef, {
        engagementId: "eng-01",
        profileId: "profile-B",
        ownerAccountId: "uid-B",
        createdByAccountId: "uid-B",
        lastProposedByAccountId: "uid-B",
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: null,
        pendingScopeSummary: null,
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ theo ca",
        periodLabel: "20/12 - 27/12/2026",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      })
    );
    // Two-party acceptance: helper (HELPER_SIDE) accepts owner's (OWNER_SIDE) proposal
    await assertSucceeds(
      updateDoc(engRefHelper, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-helper",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      })
    );

    const shiftRefOwner = doc(ownerDb, "profiles", "profile-B", "engagements", "eng-01", "shifts", "shift-01");
    const shiftRefHelper = doc(helperDb, "profiles", "profile-B", "engagements", "eng-01", "shifts", "shift-01");
    await assertSucceeds(
      setDoc(shiftRefOwner, {
        shiftId: "shift-01",
        engagementId: "eng-01",
        profileId: "profile-B",
        dayLabel: "2026-12-20",
        startHour: 14,
        endHour: 18,
        status: "OPEN",
        assignedHelperUid: null,
        assignedHelperName: null,
        claimedAt: null,
        lockVersion: 1,
        createdByAccountId: "uid-B",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );

    // Direct claim without writing users/{uid}/shift_day_locks -> denied by rules
    await assertFails(
      updateDoc(shiftRefHelper, {
        status: "CLAIMED",
        assignedHelperUid: "uid-helper",
        assignedHelperName: "Cô Mai",
        claimedAt: serverTimestamp(),
        lockVersion: 2,
        updatedAt: serverTimestamp(),
      })
    );

    // Helper claims OPEN shift paired atomically with per-day lock -> succeeds
    const epochDay = Math.floor(Date.UTC(2026, 11, 20) / 86_400_000);
    const tok = "profile-B/eng-01/shift-01";
    const claimBatch = writeBatch(helperDb);
    claimBatch.update(shiftRefHelper, {
      status: "CLAIMED",
      assignedHelperUid: "uid-helper",
      assignedHelperName: "Cô Mai",
      claimedAt: serverTimestamp(),
      lockVersion: 2,
      updatedAt: serverTimestamp(),
    });
    claimBatch.set(doc(helperDb, "users", "uid-helper", "shift_day_locks", String(epochDay)), {
      uid: "uid-helper",
      epochDay,
      lastClaimToken: tok,
      updatedAt: serverTimestamp(),
      h14: tok,
      h15: tok,
      h16: tok,
      h17: tok,
    });
    await assertSucceeds(claimBatch.commit());

    // Second claim attempt by owner on already-CLAIMED shift -> denied by rules
    await assertFails(
      updateDoc(shiftRefOwner, {
        status: "CLAIMED",
        assignedHelperUid: "uid-B",
        assignedHelperName: "Owner",
        claimedAt: serverTimestamp(),
        lockVersion: 3,
        updatedAt: serverTimestamp(),
      })
    );

    // Append-only support_event: create succeeds, update/delete fail
    const evRef = doc(helperDb, "profiles", "profile-B", "support_events", "ev-1");
    await assertSucceeds(
      setDoc(evRef, {
        eventId: "ev-1",
        profileId: "profile-B",
        engagementId: "eng-01",
        eventType: "SHIFT_CLAIMED",
        title: "Đã nhận ca 14:00 - 18:00",
        detail: "Khóa ca thành công.",
        actorAccountId: "uid-helper",
        actorName: "Cô Mai",
        createdAt: serverTimestamp(),
      })
    );
    await assertFails(updateDoc(evRef, { title: "Edited" }));
    await assertFails(deleteDoc(evRef));
  });
});

describe("G5 C12 Emergency Card & C15 Care Articles (#106)", () => {
  it("enforces EMERGENCY_CARD scope on profiles/{profileId}/emergency_card/{cardId}", async () => {
    await seedProfile("profile-ice", "uid-owner");
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const granteeDb = testEnv.authenticatedContext("uid-grantee").firestore();
    const strangerDb = testEnv.authenticatedContext("uid-stranger").firestore();

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), "profile_grants", "PROFILE__profile-ice__uid-grantee"), {
        targetType: "PROFILE",
        profileId: "profile-ice",
        ownerAccountId: "uid-owner",
        granteeAccountId: "uid-grantee",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: Timestamp.fromMillis(Date.now() + 3_600_000),
        scopes: { EMERGENCY_CARD: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      });
    });

    const cardRefOwner = doc(ownerDb, "profiles", "profile-ice", "emergency_card", "default");
    await assertSucceeds(
      setDoc(cardRefOwner, {
        displayName: "Nguyễn Minh Anh",
        bloodType: "O+",
        allergies: ["Penicillin"],
        lockScreenShareEnabled: true,
      })
    );

    // Grantee with READ can read, cannot write; stranger cannot read
    await assertSucceeds(getDoc(doc(granteeDb, "profiles", "profile-ice", "emergency_card", "default")));
    await assertFails(
      setDoc(doc(granteeDb, "profiles", "profile-ice", "emergency_card", "default"), {
        bloodType: "A+",
      })
    );
    await assertFails(getDoc(doc(strangerDb, "profiles", "profile-ice", "emergency_card", "default")));
  });

  it("allows signed-in users to read moderated care_articles and denies client writes", async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "care_articles", "art-moderated"), {
        title: "Chăm sóc người cao tuổi",
        sourceOrganization: "Bộ Y tế",
        sourceUrl: "https://moh.gov.vn/",
        isModerated: true,
      });
      await setDoc(doc(db, "care_articles", "art-draft"), {
        title: "Bài nháp chưa duyệt",
        sourceOrganization: "Draft",
        sourceUrl: "https://example.com/",
        isModerated: false,
      });
      await setDoc(doc(db, "care_articles", "art-missing-flag"), {
        title: "Bài quên gắn cờ isModerated",
        sourceOrganization: "Draft",
        sourceUrl: "https://example.com/",
      });
    });

    const signedInDb = testEnv.authenticatedContext("uid-reader").firestore();
    const anonDb = testEnv.unauthenticatedContext().firestore();

    await assertSucceeds(getDoc(doc(signedInDb, "care_articles", "art-moderated")));
    await assertFails(getDoc(doc(signedInDb, "care_articles", "art-draft")));
    await assertFails(getDoc(doc(signedInDb, "care_articles", "art-missing-flag")));
    await assertSucceeds(
      getDocs(query(collection(signedInDb, "care_articles"), where("isModerated", "==", true)))
    );
    await assertFails(getDoc(doc(anonDb, "care_articles", "art-moderated")));
    await assertFails(
      setDoc(doc(signedInDb, "care_articles", "art-client"), {
        title: "Client write",
        isModerated: true,
      })
    );
  });

  it("enforces C24 location_sessions TTL, immutability, stop clearing, and viewer arrayUnion (#110)", async () => {
    await seedProfile("profile-loc", "uid-owner");
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const viewer1Db = testEnv.authenticatedContext("uid-v1").firestore();
    const viewer2Db = testEnv.authenticatedContext("uid-v2").firestore();
    const viewer3Db = testEnv.authenticatedContext("uid-v3").firestore();
    const viewer4Db = testEnv.authenticatedContext("uid-v4").firestore();
    const strangerDb = testEnv.authenticatedContext("uid-stranger").firestore();

    // Grant READ on LOCATION_SHARING to viewers 1..4
    for (const v of ["uid-v1", "uid-v2", "uid-v3", "uid-v4"]) {
      await assertSucceeds(
        setDoc(doc(ownerDb, "profile_grants", `PROFILE__profile-loc__${v}`), {
          targetType: "PROFILE",
          profileId: "profile-loc",
          ownerAccountId: "uid-owner",
          granteeAccountId: v,
          role: "VIEW_ONLY",
          status: "ACTIVE",
          scopes: { LOCATION_SHARING: ["READ"] },
          revision: 1,
          effectiveFrom: Timestamp.fromMillis(1),
          updatedAt: serverTimestamp(),
        })
      );
    }

    const sessionRef = (db) => doc(db, "profiles", "profile-loc", "location_sessions", "loc-1");
    const nowMs = Date.now();
    const baseSession = {
      shareId: "loc-1",
      profileId: "profile-loc",
      ownerAccountId: "uid-owner",
      deviceId: "dev-1",
      mode: "LIVE",
      status: "ACTIVE",
      isEmergencySos: false,
      expiresAt: Timestamp.fromMillis(nowMs + 30 * 60 * 1000),
      latestPoint: { latitude: 10.76, longitude: 106.66, accuracyMeters: 10, sequence: 1 },
      viewerAccountIds: [],
      updatedAt: serverTimestamp(),
    };

    // TTL > 65m must fail
    await assertFails(
      setDoc(sessionRef(ownerDb), {
        ...baseSession,
        expiresAt: Timestamp.fromMillis(nowMs + 70 * 60 * 1000),
      })
    );

    // Valid create succeeds
    await assertSucceeds(setDoc(sessionRef(ownerDb), baseSession));

    // Stranger cannot read or update
    await assertFails(getDoc(sessionRef(strangerDb)));
    await assertFails(
      updateDoc(sessionRef(strangerDb), {
        viewerAccountIds: arrayUnion("uid-stranger"),
        updatedAt: serverTimestamp(),
      })
    );

    // Owner cannot mutate immutable fields (mode, expiresAt, deviceId, isEmergencySos)
    await assertFails(updateDoc(sessionRef(ownerDb), { mode: "SNAPSHOT" }));
    await assertFails(updateDoc(sessionRef(ownerDb), { isEmergencySos: true }));
    await assertFails(updateDoc(sessionRef(ownerDb), { deviceId: "dev-2" }));
    await assertFails(
      updateDoc(sessionRef(ownerDb), { expiresAt: Timestamp.fromMillis(nowMs + 60 * 60 * 1000) })
    );

    // Viewer cannot update coordinates or status
    await assertFails(
      updateDoc(sessionRef(viewer1Db), {
        status: "STOPPED",
        latestPoint: null,
        updatedAt: serverTimestamp(),
      })
    );

    // Viewers 1..3 can register via arrayUnion; viewer 4 fails (max 3)
    await assertSucceeds(
      updateDoc(sessionRef(viewer1Db), {
        viewerAccountIds: arrayUnion("uid-v1"),
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      updateDoc(sessionRef(viewer2Db), {
        viewerAccountIds: arrayUnion("uid-v2"),
        updatedAt: serverTimestamp(),
      })
    );
    // Viewer cannot drop an existing viewer
    await assertFails(
      updateDoc(sessionRef(viewer3Db), {
        viewerAccountIds: ["uid-v3"],
        updatedAt: serverTimestamp(),
      })
    );
    await assertSucceeds(
      updateDoc(sessionRef(viewer3Db), {
        viewerAccountIds: arrayUnion("uid-v3"),
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(
      updateDoc(sessionRef(viewer4Db), {
        viewerAccountIds: arrayUnion("uid-v4"),
        updatedAt: serverTimestamp(),
      })
    );

    // Owner cannot stop without clearing latestPoint
    await assertFails(
      updateDoc(sessionRef(ownerDb), {
        status: "STOPPED",
        updatedAt: serverTimestamp(),
      })
    );

    // Owner stop with latestPoint: null succeeds
    await assertSucceeds(
      updateDoc(sessionRef(ownerDb), {
        status: "STOPPED",
        latestPoint: null,
        updatedAt: serverTimestamp(),
      })
    );

    // Cannot reactivate a STOPPED session
    await assertFails(
      updateDoc(sessionRef(ownerDb), {
        status: "ACTIVE",
        updatedAt: serverTimestamp(),
      })
    );
    // Delete is forbidden
    await assertFails(deleteDoc(sessionRef(ownerDb)));

    // Restricted viewer session blocks unselected readers from self-registering even if count < 3
    const restrictedRef = (db) => doc(db, "profiles", "profile-loc", "location_sessions", "loc-restricted-1");
    await assertSucceeds(
      setDoc(restrictedRef(ownerDb), {
        ...baseSession,
        shareId: "loc-restricted-1",
        viewerAccountIds: ["uid-v1"],
        restrictViewers: true,
      })
    );
    await assertFails(
      updateDoc(restrictedRef(viewer3Db), {
        viewerAccountIds: arrayUnion("uid-v3"),
        updatedAt: serverTimestamp(),
      })
    );
  });
});
