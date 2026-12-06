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

/**
 * Seeds a profile owned by [ownerUid] using admin privileges (bypassing rules).
 */
async function seedProfile(profileId, ownerUid) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "profiles", profileId), {
      ownerAccountId: ownerUid,
      displayName: "Demo Profile",
      updatedAt: Timestamp.now(),
    });
  });
}

describe("C02 Firestore Security Rules", () => {
  // --- P1 #1: Block self-grant privilege escalation ---
  it("denies attacker self-grant on another user's profile and blocks reading that profile", async () => {
    await seedProfile("profile-B", "uid-B");
    const attackerDb = testEnv.authenticatedContext("uid-A").firestore();

    // Attacker tries to forge profile_grants/profile-B__uid-A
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

    // Attacker still cannot read profile-B
    await assertFails(getDoc(doc(attackerDb, "profiles", "profile-B")));
  });

  it("allows verified profile owner to create a deterministic grant and lets grantee read profile", async () => {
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
        expiresAt: null,
        scopes: { PROFILE_CORE: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    // Valid deterministic grant by verified owner succeeds
    await assertSucceeds(
      setDoc(doc(ownerDb, "profile_grants", "profile-B__uid-helper"), {
        profileId: "profile-B",
        ownerAccountId: "uid-B",
        granteeAccountId: "uid-helper",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        scopes: { PROFILE_CORE: ["READ"] },
        revision: 1,
        updatedAt: serverTimestamp(),
      })
    );

    // Grantee can now read profile-B
    await assertSucceeds(getDoc(doc(helperDb, "profiles", "profile-B")));
  });

  // --- P1 #2: Block unauthorized CallPolicy create (missing/null/unowned profileId) & takeover ---
  it("denies CallPolicy create when profileId is missing, null, or not owned by actor", async () => {
    await seedProfile("profile-B", "uid-B");
    const attackerDb = testEnv.authenticatedContext("uid-A").firestore();

    // Missing profileId -> MUST FAIL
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

    // Explicit null profileId -> MUST FAIL
    await assertFails(
      setDoc(doc(attackerDb, "call_policies", "policy-null-profile"), {
        ownerAccountId: "uid-A",
        profileId: null,
        callerAccountId: "uid-A",
        calleeAccountId: "uid-B",
        isRevoked: false,
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        updatedAt: serverTimestamp(),
      })
    );

    // profileId owned by uid-B, not uid-A -> MUST FAIL
    await assertFails(
      setDoc(doc(attackerDb, "call_policies", "policy-other-profile"), {
        ownerAccountId: "uid-A",
        profileId: "profile-B",
        callerAccountId: "uid-A",
        calleeAccountId: "uid-B",
        isRevoked: false,
        effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
        expiresAt: null,
        updatedAt: serverTimestamp(),
      })
    );
  });

  it("denies non-owner update/takeover of CallPolicy and keeps owner/participants immutable", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const attackerDb = testEnv.authenticatedContext("uid-A").firestore();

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

    // Attacker tries to hijack ownerAccountId
    await assertFails(
      updateDoc(doc(attackerDb, "call_policies", "policy-1"), {
        ownerAccountId: "uid-A",
        updatedAt: serverTimestamp(),
      })
    );

    // Owner cannot mutate immutable participant IDs
    await assertFails(
      updateDoc(doc(ownerDb, "call_policies", "policy-1"), {
        calleeAccountId: "uid-other",
        updatedAt: serverTimestamp(),
      })
    );

    // Owner can legitimately revoke policy while preserving immutable fields
    await assertSucceeds(
      updateDoc(doc(ownerDb, "call_policies", "policy-1"), {
        isRevoked: true,
        updatedAt: serverTimestamp(),
      })
    );
  });

  // --- P1 #3: Restrict Invitation accept fields & enforce one-time transition ---
  it("allows valid one-time accept, rejects tampering owner/target, and blocks re-update after accept", async () => {
    await seedProfile("profile-B", "uid-B");
    const ownerDb = testEnv.authenticatedContext("uid-B").firestore();
    const inviteeDb = testEnv.authenticatedContext("uid-invitee").firestore();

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

    // Invitee tries to tamper ownerAccountId or profileId while accepting -> MUST FAIL
    await assertFails(
      updateDoc(doc(inviteeDb, "invitations", "inv-1"), {
        status: "ACCEPTED",
        ownerAccountId: "uid-invitee",
        updatedAt: serverTimestamp(),
      })
    );
    await assertFails(
      updateDoc(doc(inviteeDb, "invitations", "inv-1"), {
        status: "ACCEPTED",
        profileId: "profile-other",
        updatedAt: serverTimestamp(),
      })
    );

    // Valid one-time accept modifying only status + updatedAt -> SUCCEEDS
    await assertSucceeds(
      updateDoc(doc(inviteeDb, "invitations", "inv-1"), {
        status: "ACCEPTED",
        updatedAt: serverTimestamp(),
      })
    );

    // Any subsequent update after ACCEPTED -> MUST FAIL
    await assertFails(
      updateDoc(doc(inviteeDb, "invitations", "inv-1"), {
        status: "DECLINED",
        updatedAt: serverTimestamp(),
      })
    );
  });
});