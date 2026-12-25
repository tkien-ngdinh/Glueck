import { after, before, beforeEach, describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { collection, deleteDoc, doc, getDoc, getDocs, serverTimestamp, setDoc } from "firebase/firestore";

// T01 user_directory (#112): signed-in accounts read one name by ID; only the owner writes it.
const RULES_PATH = resolve(dirname(fileURLToPath(import.meta.url)), "../firestore.rules");
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "glueck-app-60a0d",
    firestore: { rules: readFileSync(RULES_PATH, "utf8"), host: "127.0.0.1", port: Number(process.env.FIRESTORE_PORT ?? 8080) },
  });
});
after(async () => testEnv.cleanup());
beforeEach(async () => testEnv.clearFirestore());

const as = (uid) => testEnv.authenticatedContext(uid).firestore();
const entry = (uid, id = uid) => doc(as(uid), "user_directory", id);
const named = (extra = {}) => ({ displayName: "Nguyễn Thu Hà", updatedAt: serverTimestamp(), ...extra });

describe("T01 user_directory", () => {
  it("lets the owner write a name that other signed-in accounts read one at a time", async () => {
    await assertSucceeds(setDoc(entry("alice"), named()));
    await assertSucceeds(setDoc(entry("alice"), named({ displayName: "Hà" })));
    await assertSucceeds(getDoc(entry("bob", "alice")));
    await assertFails(getDoc(doc(testEnv.unauthenticatedContext().firestore(), "user_directory", "alice")));
    await assertFails(getDocs(collection(as("bob"), "user_directory")));
  });

  it("refuses other accounts, extra fields, bad names and client times", async () => {
    await assertFails(setDoc(entry("mallory", "alice"), named()));
    await assertFails(setDoc(entry("alice"), named({ email: "alice@example.test" })));
    await assertFails(setDoc(entry("alice"), named({ displayName: "" })));
    await assertFails(setDoc(entry("alice"), named({ displayName: "x".repeat(81) })));
    await assertFails(setDoc(entry("alice"), named({ updatedAt: 1 })));
    await assertSucceeds(setDoc(entry("alice"), named()));
    await assertFails(deleteDoc(entry("alice")));
  });
});
