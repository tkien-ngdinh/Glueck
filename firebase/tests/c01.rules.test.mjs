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
  runTransaction,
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

// #130: the app creates a document in a transaction that first reads the free slot.
function createInTransaction(db, collectionPath, uid, id, scope, extra = {}) {
  const [, targetId] = collectionPath;
  const at = doc(db, ...collectionPath, "documents", id);
  return runTransaction(db, async (tx) => {
    await tx.get(at);
    tx.set(at, documentData(id, scope, {
      targetId,
      createdByAccountId: uid,
      engagementId: null,
      revisions: [revision(1, { status: "UPLOADING" })],
      ...extra,
    }));
    tx.set(doc(db, "document_index", id), { targetId, scope, engagementId: null, createdByAccountId: uid });
  });
}

// A refusal has to come from a rule, not from running out of the 1000 expressions a request may evaluate.
async function assertRefused(pending) {
  const error = await assertFails(pending);
  if (/maximum of 1000 expressions/.test(error.message)) throw new Error(`expression limit: ${error.message}`);
}

const dbOf = (uid) => testEnv.authenticatedContext(uid).firestore();

describe("G1 C01 rules (#130): profile documents of a caregiver", () => {
  it("lets a caregiver with WRITE create through the app's transaction, and nobody else", async () => {
    await seedProfileAndGrants();
    const at = ["profiles", PROFILE];
    await assertSucceeds(createInTransaction(dbOf("uid-family"), at, "uid-family", "rx-tx", "MEDICATION"));
    await assertFails(createInTransaction(dbOf("uid-view"), at, "uid-view", "rx-tx2", "MEDICATION"));
    await assertFails(createInTransaction(dbOf("uid-out"), at, "uid-out", "rx-tx3", "MEDICATION"));
  });

  it("refuses a household or chat scope under a profile, even from the owner", async () => {
    await seedProfileAndGrants();
    const put = (id, scope) =>
      setDoc(doc(dbOf("uid-owner"), "profiles", PROFILE, "documents", id), documentData(id, scope));
    await assertSucceeds(put("ok-core", "PROFILE_CORE"));
    for (const scope of ["HOUSEHOLD_INVENTORY", "SHARED_ASSETS", "CARE_CHAT"]) {
      await assertFails(put(`bad-${scope}`, scope));
    }
  });
});

describe("G1 C01 rules (#130): household documents", () => {
  const HOUSE = "household-001";
  const at = ["households", HOUSE];

  async function seedHouseholdGrant(uid, scopes, extra = {}) {
    await seed(["profile_grants", `HOUSEHOLD__${HOUSE}__${uid}`], {
      targetType: "HOUSEHOLD",
      profileId: HOUSE,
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

  async function seedHousehold() {
    await seed(at, { ownerAccountId: "uid-owner", updatedAt: Timestamp.now() });
    await seedHouseholdGrant("uid-stock", { HOUSEHOLD_INVENTORY: ["READ", "WRITE"] });
    await seedHouseholdGrant("uid-look", { HOUSEHOLD_INVENTORY: ["READ"], SHARED_ASSETS: ["READ"] });
  }

  it("saves, lists and reopens a receipt within its own scope", async () => {
    await seedHousehold();
    const stock = dbOf("uid-stock");
    await assertSucceeds(createInTransaction(stock, at, "uid-stock", "bill-1", "HOUSEHOLD_INVENTORY"));
    const ref1 = doc(stock, ...at, "documents", "bill-1");
    await assertSucceeds(updateDoc(ref1, { revisions: [revision(1)] }));
    await assertFails(updateDoc(ref1, { scope: "SHARED_ASSETS" }));

    const look = dbOf("uid-look");
    await assertSucceeds(getDoc(doc(look, "document_index", "bill-1")));
    await assertSucceeds(getDoc(doc(look, ...at, "documents", "bill-1")));
    const list = (db, scope) => getDocs(query(collection(db, ...at, "documents"), where("scope", "==", scope)));
    const found = await assertSucceeds(list(look, "HOUSEHOLD_INVENTORY"));
    if (found.size !== 1) throw new Error(`expected 1 receipt, got ${found.size}`);
    await assertFails(list(stock, "SHARED_ASSETS"));
    await assertFails(updateDoc(doc(look, ...at, "documents", "bill-1"), { links: ["STOCK_RECEIPT|x"] }));
  });

  it("refuses other scopes, outsiders, a profile grant and a revoked grant", async () => {
    await seedHousehold();
    await seedProfileAndGrants();
    await assertSucceeds(createInTransaction(dbOf("uid-owner"), at, "uid-owner", "photo-1", "SHARED_ASSETS"));

    await assertFails(createInTransaction(dbOf("uid-stock"), at, "uid-stock", "photo-2", "SHARED_ASSETS"));
    await assertFails(createInTransaction(dbOf("uid-look"), at, "uid-look", "photo-3", "SHARED_ASSETS"));
    // Even the owner cannot file a medical document under the household.
    await assertFails(createInTransaction(dbOf("uid-owner"), at, "uid-owner", "rx-h", "MEDICATION"));
    for (const uid of ["uid-stock", "uid-family", "uid-out"]) {
      await assertFails(getDoc(doc(dbOf(uid), ...at, "documents", "photo-1")));
      await assertFails(getDoc(doc(dbOf(uid), "document_index", "photo-1")));
    }
    await assertSucceeds(getDoc(doc(dbOf("uid-look"), "document_index", "photo-1")));
    await seedHouseholdGrant("uid-look", { SHARED_ASSETS: ["READ"] }, { status: "REVOKED" });
    await assertFails(getDoc(doc(dbOf("uid-look"), ...at, "documents", "photo-1")));
  });
});

describe("G1 C01 rules (#130): chat attachments", () => {
  const CHANNEL = "channel-001";
  const at = ["care_chat_channels", CHANNEL];
  const T0 = Date.now() - 100_000;

  const member = (uid, role, joinedAtEpochMillis = T0, extra = {}) =>
    seed([...at, "members", uid], { role, joinedAtEpochMillis, ...extra });
  const send = (id, by, sentAtEpochMillis) =>
    seed([...at, "published_sources", `DOCUMENT:${id}`], { createdByAccountId: by, sentAtEpochMillis });

  async function seedChannel() {
    await seed(at, { type: "FAMILY" });
    await member("uid-a", "MEMBER");
    await member("uid-b", "MEMBER");
    await member("uid-admin", "ADMIN");
    await member("uid-reader", "READER");
    await member("uid-late", "MEMBER", T0 + 50_000);
    await member("uid-left", "MEMBER", T0, { removedAtEpochMillis: T0 + 1 });
  }
  const mine = { ownerAccountId: "uid-a", type: "CHAT_MEDIA" };
  const create = (uid, id) =>
    createInTransaction(dbOf(uid), at, uid, id, "CARE_CHAT", { ownerAccountId: uid, type: "CHAT_MEDIA" });
  const open = (uid, id) => getDoc(doc(dbOf(uid), ...at, "documents", id));
  const index = (uid, id) => getDoc(doc(dbOf(uid), "document_index", id));

  it("keeps an unsent attachment to its creator, then opens it to members who had joined", async () => {
    await seedChannel();
    await assertSucceeds(create("uid-a", "img-1"));
    for (const read of [open, index]) {
      await assertSucceeds(read("uid-a", "img-1"));
      await assertFails(read("uid-b", "img-1"));
    }
    await send("img-1", "uid-a", T0 + 10_000);
    for (const read of [open, index]) {
      await assertSucceeds(read("uid-b", "img-1"));
      for (const uid of ["uid-late", "uid-left", "uid-out"]) await assertFails(read(uid, "img-1"));
    }
  });

  it("does not trust a publication that names another creator", async () => {
    await seedChannel();
    await assertSucceeds(create("uid-a", "img-2"));
    await send("img-2", "uid-b", T0 + 10_000);
    await assertFails(open("uid-b", "img-2"));
  });

  it("lets writers add, only the creator or an admin change, and a member list only their own", async () => {
    await seedChannel();
    await assertSucceeds(create("uid-a", "img-3"));
    for (const uid of ["uid-reader", "uid-left", "uid-out"]) await assertFails(create(uid, `x-${uid}`));
    // Somebody else's name cannot be put on an attachment.
    await assertFails(createInTransaction(dbOf("uid-b"), at, "uid-b", "img-4", "CARE_CHAT", mine));
    const finish = (uid) =>
      updateDoc(doc(dbOf(uid), ...at, "documents", "img-3"), { revisions: [revision(1)] });
    await assertRefused(finish("uid-b"));
    await assertSucceeds(finish("uid-a"));
    await assertSucceeds(updateDoc(doc(dbOf("uid-admin"), ...at, "documents", "img-3"), { links: ["DOCUMENT|z"] }));

    const list = (uid, by) =>
      getDocs(query(collection(dbOf(uid), ...at, "documents"),
        where("scope", "==", "CARE_CHAT"), where("createdByAccountId", "==", by)));
    const own = await assertSucceeds(list("uid-a", "uid-a"));
    if (own.size !== 1) throw new Error(`expected 1 own attachment, got ${own.size}`);
    await assertFails(list("uid-b", "uid-a"));
    await assertFails(getDocs(collection(dbOf("uid-b"), ...at, "documents")));
  });

  it("follows the engagement behind a CARE_ENGAGEMENT channel", async () => {
    await seed(["profiles", PROFILE], { ownerAccountId: "uid-owner", updatedAt: Timestamp.now() });
    await seed(["profiles", PROFILE, "engagements", "eng-A"], { status: "ACTIVE" });
    await seed(at, {
      type: "CARE_ENGAGEMENT", profileId: PROFILE, engagementId: "eng-A", expiresAtEpochMillis: Date.now() + 600_000,
    });
    await member("uid-helper", "MEMBER");
    await member("uid-mute", "MEMBER");
    const grant = (uid, actions) =>
      seedGrant(uid, { CARE_CHAT: actions }, { engagementId: "eng-A", role: "EXTERNAL_HELPER" });
    await grant("uid-helper", ["READ", "WRITE"]);
    await grant("uid-mute", ["READ"]);
    await assertSucceeds(create("uid-helper", "img-5"));
    await assertFails(create("uid-mute", "img-6"));
    // Writing takes READ and WRITE in the grant.
    await member("uid-writeonly", "MEMBER");
    await grant("uid-writeonly", ["WRITE"]);
    await assertFails(create("uid-writeonly", "img-7"));

    // The heaviest updates: a creator, a caregiver who is the channel's admin, and the profile owner.
    await member("uid-caregiver", "ADMIN");
    await grant("uid-caregiver", ["READ", "WRITE"]);
    await member("uid-owner", "ADMIN");
    await member("uid-other", "MEMBER");
    await grant("uid-other", ["READ", "WRITE"]);
    const change = (uid, data) => updateDoc(doc(dbOf(uid), ...at, "documents", "img-5"), data);
    await assertRefused(change("uid-other", { revisions: [revision(1)] }));
    await assertSucceeds(change("uid-helper", { revisions: [revision(1)] }));
    await assertSucceeds(change("uid-caregiver", { revisions: [revision(1), revision(2, { status: "UPLOADING" })] }));
    await assertSucceeds(change("uid-owner", { revisions: [revision(1), revision(2)] }));
    await seed(["profiles", PROFILE, "engagements", "eng-A"], { status: "ENDED" });
    await assertFails(open("uid-helper", "img-5"));
  });
});
