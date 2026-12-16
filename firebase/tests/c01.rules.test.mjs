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
  writeBatch,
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
    projectId: process.env.FIREBASE_TEST_PROJECT_ID ?? "glueck-app-60a0d",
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

async function seedGrant(uid, scopes, extra = {}) {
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
    ...extra,
  });
}

function revision(n, extra = {}) {
  return {
    revision: n,
    mimeType: "image/jpeg",
    sizeBytes: 3,
    checksumSha256: `sum-${n}`,
    status: "AVAILABLE",
    recordedByAccountId: "uid-owner",
    recordedAtEpochMillis: 1000 + n,
    ...extra,
  };
}

function documentData(documentId, scope, extra = {}) {
  return {
    documentId,
    targetId: PROFILE,
    scope,
    type: scope === "MEDICATION" ? "PRESCRIPTION" : "VACCINATION_CERTIFICATE",
    title: "Tài liệu",
    createdByAccountId: "uid-owner",
    ownerAccountId: "uid-owner",
    links: [],
    revisions: [revision(1)],
    ...extra,
  };
}

async function seedDocument(documentId, scope, engagementId = null) {
  await seed(["profiles", PROFILE, "documents", documentId], documentData(documentId, scope, { engagementId }));
  await seed(["document_index", documentId], {
    targetId: PROFILE,
    scope,
    engagementId,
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

  it("only lets a writer create the index entry together with its document, and never change it", async () => {
    await seedProfileAndGrants();
    const family = testEnv.authenticatedContext("uid-family").firestore();
    const view = testEnv.authenticatedContext("uid-view").firestore();
    const create = (db, uid, id, scope = "MEDICATION") => {
      const batch = writeBatch(db);
      batch.set(doc(db, "profiles", PROFILE, "documents", id), documentData(id, scope, { createdByAccountId: uid }));
      batch.set(doc(db, "document_index", id), { targetId: PROFILE, scope, engagementId: null, createdByAccountId: uid });
      return batch.commit();
    };

    await assertSucceeds(create(family, "uid-family", "rx-9"));
    await assertFails(create(family, "uid-family", "vac-9", "VACCINATION"));
    await assertFails(create(view, "uid-view", "rx-10"));
    await assertFails(updateDoc(doc(family, "document_index", "rx-9"), { scope: "PROFILE_CORE" }));
  });
});

describe("G1 C01 rules (#55): revisions and engagements", () => {
  it("finishes the first upload without changing its content metadata", async () => {
    const owner = testEnv.authenticatedContext("uid-owner").firestore();
    const at = doc(owner, "profiles", PROFILE, "documents", "first-upload");
    const uploading = revision(1, { status: "UPLOADING" });
    await seed(["profiles", PROFILE], { ownerAccountId: "uid-owner" });
    await assertSucceeds(setDoc(at, documentData("first-upload", "VACCINATION", { revisions: [uploading] })));
    await assertFails(updateDoc(at, { revisions: [revision(1, { checksumSha256: "different" })] }));
    await assertSucceeds(updateDoc(at, { revisions: [revision(1)] }));
  });
  it("keeps every older revision unchanged and limits upload status steps", async () => {
    await seedProfileAndGrants();
    await seedDocument("rx-1", "MEDICATION");
    const family = testEnv.authenticatedContext("uid-family").firestore();
    const at = doc(family, "profiles", PROFILE, "documents", "rx-1");

    // Append revision 2 as UPLOADING, then finish it.
    await assertSucceeds(updateDoc(at, { revisions: [revision(1), revision(2, { status: "UPLOADING" })] }));
    await assertSucceeds(updateDoc(at, { revisions: [revision(1), revision(2)] }));
    // Older revisions cannot be rewritten, nor the new one started as AVAILABLE or skipped ahead.
    await assertFails(updateDoc(at, { revisions: [revision(1, { checksumSha256: "evil" }), revision(2)] }));
    await assertFails(updateDoc(at, { revisions: [revision(1, { recordedByAccountId: "uid-family" }), revision(2)] }));
    await assertFails(updateDoc(at, { revisions: [revision(1), revision(2), revision(3)] }));
    await assertFails(updateDoc(at, { revisions: [revision(1), revision(2), revision(4, { status: "UPLOADING" })] }));
    // A finished revision cannot go back to UPLOADING, and content cannot change under a status step.
    await assertFails(updateDoc(at, { revisions: [revision(1), revision(2, { status: "UPLOADING" })] }));
    await assertFails(updateDoc(at, { revisions: [revision(1), revision(2, { sizeBytes: 99 })] }));
  });

  it("applies the engagement matrix to metadata, the index and the bytes", async () => {
    await seed(["profiles", PROFILE], { ownerAccountId: "uid-owner", updatedAt: Timestamp.now() });
    const med = { MEDICATION: ["READ", "WRITE"] };
    await seedGrant("uid-a", med, { engagementId: "eng-A", role: "FAMILY_CAREGIVER" });
    await seedGrant("uid-b", med, { engagementId: "eng-B", role: "FAMILY_CAREGIVER" });
    await seedGrant("uid-free", med, { role: "FAMILY_CAREGIVER" });
    await seedGrant("uid-helper", med, { role: "EXTERNAL_HELPER" });
    await seedDocument("doc-a", "MEDICATION", "eng-A");
    await seedDocument("shared", "MEDICATION", null);
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      for (const id of ["doc-a", "shared"]) {
        await uploadBytes(ref(ctx.storage(), `profiles/${PROFILE}/document_files/${id}@1`), new Uint8Array([1]), {
          contentType: "image/jpeg",
        });
      }
    });

    const db = (uid) => testEnv.authenticatedContext(uid).firestore();
    const storage = (uid) => testEnv.authenticatedContext(uid).storage();
    const meta = (uid, id) => getDoc(doc(db(uid), "profiles", PROFILE, "documents", id));
    const index = (uid, id) => getDoc(doc(db(uid), "document_index", id));
    const bytesOf = (uid, id) => getBytes(ref(storage(uid), `profiles/${PROFILE}/document_files/${id}@1`));

    // A document of engagement A: only grant A and an unscoped, non-helper grant.
    for (const read of [meta, index, bytesOf]) {
      await assertSucceeds(read("uid-a", "doc-a"));
      await assertSucceeds(read("uid-free", "doc-a"));
      await assertFails(read("uid-b", "doc-a"));
      await assertFails(read("uid-helper", "doc-a"));
    }
    // A shared document: any valid grant reads it, even an engagement or helper one.
    for (const read of [meta, index, bytesOf]) {
      for (const uid of ["uid-a", "uid-b", "uid-free", "uid-helper"]) await assertSucceeds(read(uid, "shared"));
    }
    // ...but only an unscoped, non-helper grant writes it.
    const touch = (uid, id) => updateDoc(doc(db(uid), "profiles", PROFILE, "documents", id), { links: ["VISIT|v"] });
    await assertSucceeds(touch("uid-free", "shared"));
    await assertFails(touch("uid-a", "shared"));
    await assertFails(touch("uid-helper", "shared"));
    await assertSucceeds(touch("uid-a", "doc-a"));
    await assertFails(touch("uid-b", "doc-a"));
    // engagementId never changes.
    await assertFails(updateDoc(doc(db("uid-free"), "profiles", PROFILE, "documents", "doc-a"), { engagementId: "eng-B" }));
    await assertFails(updateDoc(doc(db("uid-free"), "profiles", PROFILE, "documents", "shared"), { engagementId: "eng-A" }));

    const put = (uid, id) =>
      uploadBytes(ref(storage(uid), `profiles/${PROFILE}/document_files/${id}@2`), new Uint8Array([2]), {
        contentType: "image/jpeg",
      });
    await assertSucceeds(put("uid-a", "doc-a"));
    await assertFails(put("uid-b", "doc-a"));
    await assertFails(put("uid-a", "shared"));
    await assertSucceeds(put("uid-free", "shared"));
  });
});

describe("G1 C01 rules (#55): list queries, index and revision order", () => {
  async function seedEngagementDocs() {
    await seed(["profiles", PROFILE], { ownerAccountId: "uid-owner", updatedAt: Timestamp.now() });
    const med = { MEDICATION: ["READ", "WRITE"] };
    await seedGrant("uid-a", med, { engagementId: "eng-A", role: "FAMILY_CAREGIVER" });
    await seedGrant("uid-free", med, { role: "FAMILY_CAREGIVER" });
    await seedGrant("uid-helper", med, { role: "EXTERNAL_HELPER" });
    await seedDocument("doc-a", "MEDICATION", "eng-A");
    await seedDocument("doc-b", "MEDICATION", "eng-B");
    await seedDocument("shared", "MEDICATION", null);
  }
  const docs = (uid) => collection(testEnv.authenticatedContext(uid).firestore(), "profiles", PROFILE, "documents");
  const ids = (snapshot) => snapshot.docs.map((d) => d.id).sort().join(",");

  it("lists only what the grant's engagement allows, with queries that pin scope and engagement", async () => {
    await seedEngagementDocs();

    // The app never sends a scope-only query for an engagement grant: in production the rules cannot
    // prove it excludes engagement B's documents. (The emulator is more lenient, so it is not asserted.)
    const a = docs("uid-a");
    const own = await assertSucceeds(
      getDocs(query(a, where("scope", "==", "MEDICATION"), where("engagementId", "==", "eng-A"))),
    );
    if (ids(own) !== "doc-a") throw new Error(`engagement A list: ${ids(own)}`);
    const shared = await assertSucceeds(
      getDocs(query(a, where("scope", "==", "MEDICATION"), where("engagementId", "==", null))),
    );
    if (ids(shared) !== "shared") throw new Error(`shared list: ${ids(shared)}`);
    await assertFails(getDocs(query(a, where("scope", "==", "MEDICATION"), where("engagementId", "==", "eng-B"))));

    // An unscoped grant reads every engagement with the scope-only query.
    const all = await assertSucceeds(getDocs(query(docs("uid-free"), where("scope", "==", "MEDICATION"))));
    if (ids(all) !== "doc-a,doc-b,shared") throw new Error(`unscoped list: ${ids(all)}`);

    // An external helper without an engagement sees only the shared documents.
    const helper = await assertSucceeds(
      getDocs(query(docs("uid-helper"), where("scope", "==", "MEDICATION"), where("engagementId", "==", null))),
    );
    if (ids(helper) !== "shared") throw new Error(`helper list: ${ids(helper)}`);
  });

  it("accepts an index only when it matches the document created in the same batch", async () => {
    await seedProfileAndGrants();
    const family = testEnv.authenticatedContext("uid-family").firestore();
    const meta = (id, engagementId) =>
      documentData(id, "MEDICATION", { createdByAccountId: "uid-family", engagementId });
    const index = (engagementId, scope = "MEDICATION") => ({
      targetId: PROFILE,
      scope,
      engagementId,
      createdByAccountId: "uid-family",
    });
    const commit = (id, metaEngagement, indexEngagement, scope) => {
      const batch = writeBatch(family);
      batch.set(doc(family, "profiles", PROFILE, "documents", id), meta(id, metaEngagement));
      batch.set(doc(family, "document_index", id), index(indexEngagement, scope));
      return batch.commit();
    };

    await assertSucceeds(commit("ok-1", null, null));
    await assertFails(commit("bad-1", null, "eng-A")); // index claims an engagement the document does not have
    await assertFails(commit("bad-2", null, null, "PROFILE_CORE")); // index claims another scope
    // An index with no metadata at all is refused.
    await assertFails(setDoc(doc(family, "document_index", "orphan"), index(null)));
  });

  it("does not let a revision be added while the previous one is still uploading", async () => {
    await seedProfileAndGrants();
    await seedDocument("rx-1", "MEDICATION");
    const family = testEnv.authenticatedContext("uid-family").firestore();
    const at = doc(family, "profiles", PROFILE, "documents", "rx-1");

    await assertSucceeds(updateDoc(at, { revisions: [revision(1), revision(2, { status: "UPLOADING" })] }));
    await assertFails(
      updateDoc(at, { revisions: [revision(1), revision(2, { status: "UPLOADING" }), revision(3, { status: "UPLOADING" })] }),
    );
    // Once the stale upload is marked FAILED, the next revision may follow.
    await assertSucceeds(updateDoc(at, { revisions: [revision(1), revision(2, { status: "FAILED" })] }));
    await assertSucceeds(
      updateDoc(at, { revisions: [revision(1), revision(2, { status: "FAILED" }), revision(3, { status: "UPLOADING" })] }),
    );
  });

  it("stores the owner in a document only if it is the profile's owner", async () => {
    await seedProfileAndGrants();
    const family = testEnv.authenticatedContext("uid-family").firestore();
    const at = (id) => doc(family, "profiles", PROFILE, "documents", id);
    const mine = (id, extra) => documentData(id, "MEDICATION", { createdByAccountId: "uid-family", ...extra });

    await assertSucceeds(setDoc(at("rx-7"), mine("rx-7")));
    await assertFails(setDoc(at("rx-8"), mine("rx-8", { ownerAccountId: "uid-family" })));
    await assertFails(updateDoc(at("rx-7"), { ownerAccountId: "uid-family" }));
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
    // An appended revision must keep the earlier ones.
    await assertFails(
      setDoc(at(family), {
        ...entry(3),
        revisions: [{ revision: 1, text: "rewritten" }, { revision: 2, text: "v2" }, { revision: 3, text: "v3" }],
      }),
    );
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
