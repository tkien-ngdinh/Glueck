import { after, before, beforeEach, describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { Timestamp, collection, deleteDoc, doc, getDoc, getDocs, query, setDoc, updateDoc, where } from "firebase/firestore";

// C18 help requests (G1 #112): who may read, create, claim, cancel and complete.
const RULES_PATH = resolve(dirname(fileURLToPath(import.meta.url)), "../firestore.rules");
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "glueck-app-60a0d",
    firestore: { rules: readFileSync(RULES_PATH, "utf8"), host: "127.0.0.1", port: Number(process.env.FIRESTORE_PORT ?? 8080) },
  });
});
after(async () => testEnv.cleanup());

const NOW = 1_800_000_000_000;
const base = (extra = {}) => ({
  requesterAccountId: "alice",
  recipientAccountIds: ["bob", "carol"],
  participants: ["alice", "bob", "carol"],
  profileId: "profile-1",
  reason: "TRANSPORT",
  note: "Cần đi khám",
  status: "WAITING",
  claim: null,
  createdAtEpochMillis: NOW,
  respondByEpochMillis: NOW + 900_000,
  revision: 1,
  ...extra,
});
const as = (uid) => testEnv.authenticatedContext(uid).firestore();
const req = (uid, id = "h1") => doc(as(uid), "help_requests", id);

async function seed(data = base(), id = "h1") {
  await testEnv.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), "help_requests", id), data));
}

const grant = (uid, scopes) => testEnv.withSecurityRulesDisabled((ctx) =>
  setDoc(doc(ctx.firestore(), "profile_grants", `PROFILE__profile-1__${uid}`), {
    targetType: "PROFILE", profileId: "profile-1", granteeAccountId: uid, ownerAccountId: "alice",
    scopes, status: "ACTIVE", effectiveFrom: Timestamp.fromMillis(Date.now() - 60000),
  }));

beforeEach(async () => {
  await testEnv.clearFirestore();
  // profile-1 belongs to alice, who is the requester of the seeded requests.
  await testEnv.withSecurityRulesDisabled((ctx) =>
    setDoc(doc(ctx.firestore(), "profiles", "profile-1"), { ownerAccountId: "alice" }));
});

describe("C18 help_requests: read", () => {
  it("lets only the requester and the recipients read, and list their own", async () => {
    await seed();
    for (const uid of ["alice", "bob", "carol"]) await assertSucceeds(getDoc(req(uid)));
    await assertFails(getDoc(req("mallory")));
    await assertFails(getDoc(doc(testEnv.unauthenticatedContext().firestore(), "help_requests", "h1")));

    const mine = (uid) => query(collection(as(uid), "help_requests"), where("participants", "array-contains", uid));
    const found = await assertSucceeds(getDocs(mine("bob")));
    if (found.size !== 1) throw new Error(`expected 1 request, got ${found.size}`);
    await assertFails(getDocs(query(collection(as("mallory"), "help_requests"))));
  });
});

describe("C18 help_requests: create", () => {
  it("lets the requester create a WAITING request for 1-10 other people", async () => {
    await assertSucceeds(setDoc(req("alice"), base()));
    await assertSucceeds(setDoc(req("alice", "h2"), base({ profileId: null })));
  });

  it("lets a helper with WRITE on the profile send one, and refuses forged or read-only profiles", async () => {
    const asHelper = (extra) => base({ requesterAccountId: "dave", participants: ["dave", "bob", "carol"], ...extra });
    await assertFails(setDoc(req("dave"), asHelper()));
    await grant("dave", { CARE_TASKS_HANDOFF: ["READ"] });
    await assertFails(setDoc(req("dave"), asHelper()));
    await grant("dave", { CARE_TASKS_HANDOFF: ["READ", "WRITE"] });
    await assertSucceeds(setDoc(req("dave"), asHelper()));
    // Naming a profile nobody works on, or someone else's, cannot route a push there.
    await assertFails(setDoc(req("dave", "h2"), asHelper({ profileId: "profile-2" })));
    await assertFails(setDoc(req("mallory", "h3"), base({ requesterAccountId: "mallory", participants: ["mallory", "bob", "carol"] })));
    await assertSucceeds(setDoc(req("mallory", "h4"), base({ requesterAccountId: "mallory", participants: ["mallory", "bob", "carol"], profileId: null })));
  });

  it("refuses a request made for someone else, to oneself, or with a forged state", async () => {
    await assertFails(setDoc(req("mallory"), base()));
    await assertFails(setDoc(req("alice"), base({ recipientAccountIds: ["alice", "bob"], participants: ["alice", "bob"] })));
    await assertFails(setDoc(req("alice"), base({ recipientAccountIds: [], participants: ["alice"] })));
    await assertFails(setDoc(req("alice"), base({ participants: ["alice", "bob"] })), "participants must be everyone");
    await assertFails(setDoc(req("alice"), base({ status: "CLAIMED", claim: { accountId: "bob", claimedAtEpochMillis: NOW } })));
    await assertFails(setDoc(req("alice"), base({ revision: 5 })));
    await assertFails(setDoc(req("alice"), base({ reason: "SOMETHING_ELSE" })));
    await assertFails(setDoc(req("alice"), base({ note: "x".repeat(501) })));
    await assertFails(setDoc(req("alice"), base({ respondByEpochMillis: NOW })));
    await assertFails(setDoc(req("alice"), { ...base(), extra: true }));
    const eleven = Array.from({ length: 11 }, (_, i) => `r${i}`);
    await assertFails(setDoc(req("alice"), base({ recipientAccountIds: eleven, participants: ["alice", ...eleven] })));
  });
});

describe("C18 help_requests: claim", () => {
  const claim = (uid, extra = {}) => ({
    status: "CLAIMED", claim: { accountId: uid, claimedAtEpochMillis: NOW + 1000 }, revision: 2, ...extra,
  });

  it("lets one recipient claim a waiting request in their own name", async () => {
    await seed();
    await assertSucceeds(updateDoc(req("bob"), claim("bob")));
  });

  it("refuses the requester, outsiders, a claim in someone else's name and a second claim", async () => {
    await seed();
    await assertFails(updateDoc(req("alice"), claim("alice")));
    await assertFails(updateDoc(req("mallory"), claim("mallory")));
    await assertFails(updateDoc(req("bob"), claim("carol")));
    await assertFails(updateDoc(req("bob"), claim("bob", { revision: 3 })));
    await assertFails(updateDoc(req("bob"), claim("bob", { note: "changed" })));

    await seed(base({ status: "CLAIMED", claim: { accountId: "bob", claimedAtEpochMillis: NOW }, revision: 2 }));
    await assertFails(updateDoc(req("carol"), claim("carol", { revision: 3 })));
  });
});

describe("C18 help_requests: cancel and complete", () => {
  const claimed = () => base({ status: "CLAIMED", claim: { accountId: "bob", claimedAtEpochMillis: NOW }, revision: 2 });

  it("lets only the requester cancel", async () => {
    await seed(claimed());
    await assertFails(updateDoc(req("bob"), { status: "CANCELLED", revision: 3 }));
    await assertFails(updateDoc(req("mallory"), { status: "CANCELLED", revision: 3 }));
    await assertSucceeds(updateDoc(req("alice"), { status: "CANCELLED", revision: 3 }));
  });

  it("lets the requester or the claimer complete, nobody else", async () => {
    await seed(claimed());
    await assertFails(updateDoc(req("carol"), { status: "COMPLETED", revision: 3 }));
    await assertSucceeds(updateDoc(req("bob"), { status: "COMPLETED", revision: 3 }));
    await seed(claimed());
    await assertSucceeds(updateDoc(req("alice"), { status: "COMPLETED", revision: 3 }));
  });

  it("keeps finished requests final and never deletes", async () => {
    await seed(base({ status: "COMPLETED", revision: 3 }));
    await assertFails(updateDoc(req("alice"), { status: "CANCELLED", revision: 4 }));
    await assertFails(updateDoc(req("alice"), { status: "WAITING", revision: 4 }));
    await seed();
    await assertFails(deleteDoc(req("alice")));
  });

  it("refuses to rewrite the claim while cancelling", async () => {
    await seed(claimed());
    await assertFails(updateDoc(req("alice"), { status: "CANCELLED", revision: 3, claim: null }));
  });
});
