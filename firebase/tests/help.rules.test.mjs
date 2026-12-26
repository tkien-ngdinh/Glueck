import { after, before, beforeEach, describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { collection, deleteDoc, doc, getDoc, getDocs, query, setDoc, updateDoc, where } from "firebase/firestore";

// C18 help requests (G1 #112): participants read, only the server writes.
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

beforeEach(async () => testEnv.clearFirestore());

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

describe("C18 help_requests: writes belong to the server", () => {
  it("refuses every client write, even a well-formed one by a participant", async () => {
    await assertFails(setDoc(req("alice"), base()));
    await seed();
    await assertFails(updateDoc(req("bob"), { status: "CLAIMED", claim: { accountId: "bob", claimedAtEpochMillis: NOW }, revision: 2 }));
    await assertFails(updateDoc(req("alice"), { status: "CANCELLED", revision: 2 }));
    await assertFails(deleteDoc(req("alice")));
  });

  it("keeps the owed pushes private", async () => {
    await assertFails(getDoc(doc(as("alice"), "help_events", "help-created-h1")));
    await assertFails(setDoc(doc(as("alice"), "help_events", "forged"), { pending: true }));
  });
});
