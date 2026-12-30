import { after, before, beforeEach, describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  limit,
  orderBy,
  query,
  setDoc,
  updateDoc,
  where,
} from "firebase/firestore";

const RULES_PATH = resolve(dirname(fileURLToPath(import.meta.url)), "../firestore.rules");
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "glueck-app-60a0d",
    firestore: { rules: readFileSync(RULES_PATH, "utf8"), host: "127.0.0.1", port: Number(process.env.FIRESTORE_PORT ?? 8080) },
  });
});
beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "calls", "c1"), {
      callId: "c1",
      participants: ["alice", "bob"],
      calleeAccountId: "bob",
      status: "RINGING",
      roomName: "call-c1",
    });
    await setDoc(doc(ctx.firestore(), "call_busy", "alice"), { callId: "c1" });
  });
});
after(async () => testEnv.cleanup());

describe("C11 calls rules", () => {
  it("lets only the two participants read the call", async () => {
    await assertSucceeds(getDoc(doc(testEnv.authenticatedContext("alice").firestore(), "calls", "c1")));
    await assertSucceeds(getDoc(doc(testEnv.authenticatedContext("bob").firestore(), "calls", "c1")));
    await assertFails(getDoc(doc(testEnv.authenticatedContext("mallory").firestore(), "calls", "c1")));
    await assertFails(getDoc(doc(testEnv.unauthenticatedContext().firestore(), "calls", "c1")));
  });

  it("allows the app's incoming-call query only for the signed-in callee", async () => {
    const incoming = (db, account) =>
      query(
        collection(db, "calls"),
        where("participants", "array-contains", account),
        where("calleeAccountId", "==", account),
        where("status", "==", "RINGING"),
      );
    const bob = testEnv.authenticatedContext("bob").firestore();
    const found = await assertSucceeds(getDocs(incoming(bob, "bob")));
    if (found.size !== 1) throw new Error(`expected 1 incoming call, got ${found.size}`);
    const mallory = testEnv.authenticatedContext("mallory").firestore();
    await assertFails(getDocs(incoming(mallory, "bob")));
    await assertFails(getDocs(query(collection(bob, "calls"), where("status", "==", "RINGING"))));
  });

  it("allows the call-history query only for the account's own calls", async () => {
    const history = (db, account) =>
      query(
        collection(db, "calls"),
        where("participants", "array-contains", account),
        orderBy("createdAtEpochMillis", "desc"),
        limit(30),
      );
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      for (const [id, at] of [["h1", 1], ["h2", 2]]) {
        await setDoc(doc(ctx.firestore(), "calls", id), {
          callId: id, participants: ["alice", "bob"], calleeAccountId: "bob", status: "ENDED", createdAtEpochMillis: at,
        });
      }
    });
    const alice = testEnv.authenticatedContext("alice").firestore();
    const found = await assertSucceeds(getDocs(history(alice, "alice")));
    if (found.docs.map((d) => d.id).join() !== "h2,h1") throw new Error("expected newest first");
    await assertFails(getDocs(history(testEnv.authenticatedContext("mallory").firestore(), "alice")));
  });

  it("never lets a client write a call, even a participant", async () => {
    const db = testEnv.authenticatedContext("alice").firestore();
    await assertFails(updateDoc(doc(db, "calls", "c1"), { status: "IN_CALL" }));
    await assertFails(setDoc(doc(db, "calls", "c2"), { participants: ["alice", "bob"] }));
    await assertFails(deleteDoc(doc(db, "calls", "c1")));
  });

  it("keeps busy pointers and request keys server-only", async () => {
    const db = testEnv.authenticatedContext("alice").firestore();
    await assertFails(getDoc(doc(db, "call_busy", "alice")));
    await assertFails(setDoc(doc(db, "call_busy", "alice"), { callId: null }));
    await assertFails(setDoc(doc(db, "call_requests", "alice__r1"), { callId: "c1" }));
  });
});
