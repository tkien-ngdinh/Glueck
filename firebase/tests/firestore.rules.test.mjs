import { after, before, beforeEach, describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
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
  });
}

describe("C02 Firestore Security Rules (#54)", () => {
  // 1. Valid grant & scope enforcement
  it("allows verified owner to create deterministic grant and lets grantee read only granted scopes", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const helperDb = testEnv.authenticatedContext("uid-helper").firestore();

    // Mismatched grantId must fail even for real owner
    await assertFails(
      setDoc(doc(ownerDb, "profile_grants", "wrong-id"), {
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

    // Valid grant succeeds
    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "profile-B__uid-helper"), {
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

    // Expired 10 seconds ago according to server time
    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "profile-B__uid-expired"), {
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

    // Effective 1 hour in the future
    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "profile-B__uid-future"), {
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

    const grantRef = doc(ownerDb, "profile_grants", "profile-B__uid-care");
    await assertSucceeds(
      setDoc(grantRef, {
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

    // Revoke ONLY MEDICATION scope (revision 1 -> 2)
    await assertSucceeds(
      updateDoc(grantRef, {
        scopes: { PROFILE_CORE: ["READ"] },
        revision: 2,
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(getDoc(doc(careDb, "profiles", "profile-B", "medications", "med-1")));
    await assertSucceeds(getDoc(doc(careDb, "profiles", "profile-B")));

    // Full revoke (revision 2 -> 3)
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

  // 4. Unauthorized access, self-grant escalation, CallPolicy & Household decoupling, PrivateNote isolation
  it("denies attacker self-grant, unauthenticated reads, and keeps CallPolicy/Household/PrivateNote strictly decoupled", async () => {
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

    // Unauthenticated denied
    await assertFails(getDoc(doc(unauthDb, "profiles", "profile-B")));

    // Self-grant escalation denied
    await assertFails(
      setDoc(doc(attackerDb, "profile_grants", "profile-B__uid-A"), {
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

    // Household grant cannot include medical scopes; valid household inventory grant reads ONLY that household
    await assertFails(
      setDoc(doc(ownerDb, "profile_grants", "household-1__uid-stock"), {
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
      setDoc(doc(ownerDb, "profile_grants", "household-1__uid-stock"), {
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

    // Private notes (C16) strictly owner-only even if another user holds a PROFILE_CORE grant
    await assertSucceeds(getDoc(doc(ownerDb, "users", "uid-B", "private_notes", "note-1")));
    await assertFails(getDoc(doc(attackerDb, "users", "uid-B", "private_notes", "note-1")));
  });

  // 5. Regression: CallPolicy ownership/immutability, Invitation one-time transition & Handoff append-only
  it("enforces CallPolicy immutability, Invitation one-time accept, and Handoff append-only", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const attackerDb = testEnv.authenticatedContext("uid-A").firestore();
    const inviteeDb = testEnv.authenticatedContext("uid-invitee").firestore();

    // Missing/null/unowned profileId on CallPolicy create denied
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

    // Owner creates CallPolicy; non-owner takeover & participant mutation denied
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

    // Invitation whitelist & one-time accept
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

    // Handoff append-only: summary immutable, delete forbidden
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
});
