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
  collection,
  doc,
  getDoc,
  getDocs,
  query,
  setDoc,
  Timestamp,
  updateDoc,
  where,
} from "firebase/firestore";
import { getBytes, ref, uploadBytes } from "firebase/storage";

const __dirname = dirname(fileURLToPath(import.meta.url));
const read = (name) => readFileSync(resolve(__dirname, "..", name), "utf8");

// The emulators:exec runner exports these; fall back to the ports in firebase.json.
const endpoint = (variable, fallbackPort) => {
  const [host, port] = (process.env[variable] ?? `127.0.0.1:${fallbackPort}`).split(":");
  return { host, port: Number(port) };
};

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "glueck-app-60a0d",
    firestore: { rules: read("firestore.rules"), ...endpoint("FIRESTORE_EMULATOR_HOST", 8080) },
    storage: { rules: read("storage.rules"), ...endpoint("FIREBASE_STORAGE_EMULATOR_HOST", 9199) },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.clearStorage();
});

after(async () => {
  await testEnv.cleanup();
});

const PROFILE = "profile-self-001";

async function seed(pathSegments, data) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), ...pathSegments), data);
  });
}

async function seedGrant(uid, scopes) {
  await seed(["profile_grants", `PROFILE__${PROFILE}__${uid}`], {
    targetType: "PROFILE",
    profileId: PROFILE,
    ownerAccountId: "uid-owner",
    granteeAccountId: uid,
    status: "ACTIVE",
    effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
    scopes,
    revision: 1,
    updatedAt: Timestamp.now(),
  });
}

function documentData(documentId, scope, extra = {}) {
  return {
    documentId,
    targetId: PROFILE,
    scope,
    type: scope === "MEDICATION" ? "PRESCRIPTION" : "VACCINATION_CERTIFICATE",
    title: "Tài liệu",
    createdByAccountId: "uid-owner",
    links: [],
    revisions: [{ revision: 1, mimeType: "image/jpeg", status: "AVAILABLE" }],
    ...extra,
  };
}

async function seedDocument(documentId, scope) {
  await seed(["profiles", PROFILE, "documents", documentId], documentData(documentId, scope));
  await seed(["document_index", documentId], {
    targetId: PROFILE,
    scope,
    createdByAccountId: "uid-owner",
  });
}

async function seedProfileAndGrants() {
  await seed(["profiles", PROFILE], { ownerAccountId: "uid-owner", updatedAt: Timestamp.now() });
  await seedGrant("uid-view", { MEDICATION: ["READ"] });
  await seedGrant("uid-family", { PROFILE_CORE: ["READ", "WRITE"], MEDICATION: ["READ", "WRITE"] });
  await seedGrant("uid-core", { PROFILE_CORE: ["READ"] });
}

describe("G1 C01 rules (#55): documents", () => {
  it("lets a grantee read a document only through the document's own scope", async () => {
    await seedProfileAndGrants();
    await seedDocument("rx-1", "MEDICATION");
    await seedDocument("vac-1", "VACCINATION");

    const owner = testEnv.authenticatedContext("uid-owner").firestore();
    const view = testEnv.authenticatedContext("uid-view").firestore();
    const core = testEnv.authenticatedContext("uid-core").firestore();
    const outsider = testEnv.authenticatedContext("uid-out").firestore();
    const path = (id) => doc(owner, "profiles", PROFILE, "documents", id);
    const as = (db, id) => doc(db, "profiles", PROFILE, "documents", id);

    await assertSucceeds(getDoc(path("rx-1")));
    await assertSucceeds(getDoc(path("vac-1")));
    await assertSucceeds(getDoc(as(view, "rx-1")));
    await assertFails(getDoc(as(view, "vac-1")));
    // PROFILE_CORE alone no longer opens every document.
    await assertFails(getDoc(as(core, "rx-1")));
    await assertFails(getDoc(as(outsider, "rx-1")));
  });

  it("lists documents only when the query pins a scope the caller may read", async () => {
    await seedProfileAndGrants();
    await seedDocument("rx-1", "MEDICATION");
    await seedDocument("vac-1", "VACCINATION");

    const view = testEnv.authenticatedContext("uid-view").firestore();
    const owner = testEnv.authenticatedContext("uid-owner").firestore();
    const docs = (db) => collection(db, "profiles", PROFILE, "documents");

    const snapshot = await assertSucceeds(getDocs(query(docs(view), where("scope", "==", "MEDICATION"))));
    if (snapshot.size !== 1) throw new Error(`expected 1 medication document, got ${snapshot.size}`);
    await assertFails(getDocs(query(docs(view), where("scope", "==", "VACCINATION"))));
    await assertFails(getDocs(docs(view)));
    await assertSucceeds(getDocs(docs(owner)));
  });

  it("creates and updates documents only with WRITE on the document's scope and keeps identity fields", async () => {
    await seedProfileAndGrants();
    await seedDocument("rx-1", "MEDICATION");

    const family = testEnv.authenticatedContext("uid-family").firestore();
    const view = testEnv.authenticatedContext("uid-view").firestore();
    const at = (db, id) => doc(db, "profiles", PROFILE, "documents", id);
    const mine = (id, scope) => documentData(id, scope, { createdByAccountId: "uid-family" });

    await assertSucceeds(setDoc(at(family, "rx-2"), mine("rx-2", "MEDICATION")));
    await assertFails(setDoc(at(family, "vac-2"), mine("vac-2", "VACCINATION")));
    await assertFails(setDoc(at(view, "rx-3"), { ...mine("rx-3", "MEDICATION"), createdByAccountId: "uid-view" }));
    // Identity fields must match the path and the caller.
    await assertFails(setDoc(at(family, "rx-4"), mine("other-id", "MEDICATION")));
    await assertFails(setDoc(at(family, "rx-5"), { ...mine("rx-5", "MEDICATION"), createdByAccountId: "uid-owner" }));
    await assertFails(setDoc(at(family, "rx-6"), { ...mine("rx-6", "MEDICATION"), targetId: "profile-x" }));

    await assertSucceeds(updateDoc(at(family, "rx-1"), { links: ["PRESCRIPTION|rx-9"] }));
    await assertFails(updateDoc(at(family, "rx-1"), { scope: "PROFILE_CORE" }));
    await assertFails(updateDoc(at(family, "rx-1"), { createdByAccountId: "uid-family" }));
    await assertFails(updateDoc(at(view, "rx-1"), { links: ["x|y"] }));
  });

  it("resolves a document ID by get only, and hides unknown IDs the same way as forbidden ones", async () => {
    await seedProfileAndGrants();
    await seedDocument("rx-1", "MEDICATION");
    await seedDocument("vac-1", "VACCINATION");

    const view = testEnv.authenticatedContext("uid-view").firestore();
    await assertSucceeds(getDoc(doc(view, "document_index", "rx-1")));
    await assertFails(getDoc(doc(view, "document_index", "vac-1")));
    await assertFails(getDoc(doc(view, "document_index", "does-not-exist")));
    await assertFails(getDocs(collection(view, "document_index")));
  });

  it("only lets a writer create the index entry for a document and never change it", async () => {
    await seedProfileAndGrants();
    const family = testEnv.authenticatedContext("uid-family").firestore();
    const view = testEnv.authenticatedContext("uid-view").firestore();
    const entry = (uid, scope = "MEDICATION") => ({ targetId: PROFILE, scope, createdByAccountId: uid });

    await assertSucceeds(setDoc(doc(family, "document_index", "rx-9"), entry("uid-family")));
    await assertFails(setDoc(doc(family, "document_index", "rx-9"), entry("uid-family", "PROFILE_CORE")));
    await assertFails(setDoc(doc(family, "document_index", "vac-9"), entry("uid-family", "VACCINATION")));
    await assertFails(setDoc(doc(view, "document_index", "rx-10"), entry("uid-view")));
  });
});

describe("G1 C01 rules (#55): health history", () => {
  it("appends exactly one revision per update and never deletes", async () => {
    await seedProfileAndGrants();
    const family = testEnv.authenticatedContext("uid-family").firestore();
    const core = testEnv.authenticatedContext("uid-core").firestore();
    const view = testEnv.authenticatedContext("uid-view").firestore();
    const at = (db) => doc(db, "profiles", PROFILE, "health_history", "h-1");
    const entry = (n) => ({
      profileId: PROFILE,
      entryId: "h-1",
      revisions: Array.from({ length: n }, (_, i) => ({ revision: i + 1, text: `v${i + 1}` })),
    });

    await assertSucceeds(setDoc(at(family), entry(1)));
    await assertFails(setDoc(at(family), entry(3)));
    await assertSucceeds(setDoc(at(family), entry(2)));
    await assertFails(setDoc(at(family), entry(1)));
    await assertSucceeds(getDoc(at(core)));
    await assertFails(setDoc(at(core), entry(3)));
    await assertFails(getDoc(at(view)));
  });
});

describe("G1 C01 rules (#55): document bytes in Storage", () => {
  const bytes = new Uint8Array([1, 2, 3]);
  const file = (id, revision = 1) => `profiles/${PROFILE}/document_files/${id}@${revision}`;

  async function seedFile(id) {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await uploadBytes(ref(ctx.storage(), file(id)), bytes, { contentType: "image/jpeg" });
    });
  }

  it("reads bytes only through the document's own scope", async () => {
    await seedProfileAndGrants();
    await seedDocument("rx-1", "MEDICATION");
    await seedDocument("vac-1", "VACCINATION");
    await seedFile("rx-1");
    await seedFile("vac-1");

    const owner = testEnv.authenticatedContext("uid-owner").storage();
    const view = testEnv.authenticatedContext("uid-view").storage();
    const core = testEnv.authenticatedContext("uid-core").storage();

    await assertSucceeds(getBytes(ref(owner, file("rx-1"))));
    await assertSucceeds(getBytes(ref(owner, file("vac-1"))));
    await assertSucceeds(getBytes(ref(view, file("rx-1"))));
    await assertFails(getBytes(ref(view, file("vac-1"))));
    await assertFails(getBytes(ref(core, file("rx-1"))));
  });

  it("uploads only for a writer of the document's scope, within the MIME limits", async () => {
    await seedProfileAndGrants();
    await seedDocument("rx-1", "MEDICATION");
    await seedDocument("vac-1", "VACCINATION");

    const family = testEnv.authenticatedContext("uid-family").storage();
    const view = testEnv.authenticatedContext("uid-view").storage();
    const put = (storage, path, type) => uploadBytes(ref(storage, path), bytes, { contentType: type });

    await assertSucceeds(put(family, file("rx-1"), "image/jpeg"));
    await assertSucceeds(put(family, file("rx-1", 2), "text/plain"));
    await assertFails(put(family, file("vac-1"), "image/jpeg"));
    await assertFails(put(view, file("rx-1", 3), "image/jpeg"));
    await assertFails(put(family, file("rx-1", 4), "application/zip"));
    // No metadata yet means no upload.
    await assertFails(put(family, file("unknown-doc"), "image/jpeg"));
  });
});
