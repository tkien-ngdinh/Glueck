import { after, before, beforeEach, describe, it } from "node:test";
import { readFileSync } from "node:fs";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import { doc, setDoc, Timestamp } from "firebase/firestore";
import { getMetadata, ref, uploadBytes } from "firebase/storage";

const __dirname = dirname(fileURLToPath(import.meta.url));
const FIRESTORE_RULES_PATH = resolve(__dirname, "../firestore.rules");
const STORAGE_RULES_PATH = resolve(__dirname, "../storage.rules");

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: process.env.FIREBASE_TEST_PROJECT_ID ?? "glueck-app-60a0d",
    firestore: {
      rules: readFileSync(FIRESTORE_RULES_PATH, "utf8"),
      host: (process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080").split(":")[0],
      port: Number((process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080").split(":")[1]),
    },
    storage: {
      rules: readFileSync(STORAGE_RULES_PATH, "utf8"),
      host: (process.env.FIREBASE_STORAGE_EMULATOR_HOST ?? "127.0.0.1:9199").split(":")[0],
      port: Number((process.env.FIREBASE_STORAGE_EMULATOR_HOST ?? "127.0.0.1:9199").split(":")[1]),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.clearStorage();
});

after(async () => {
  await testEnv.cleanup();
});

async function seedFirestoreDoc(pathSegments, data) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), ...pathSegments), data);
  });
}

async function seedStorageFile(storagePath, contentType = "application/pdf") {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await uploadBytes(ref(ctx.storage(), storagePath), new Uint8Array([1, 2, 3, 4]), {
      contentType,
    });
  });
}

describe("C02 Firebase Storage Security Rules (#54)", () => {
  it("allows profile owner and valid PROFILE_CORE grantee to read documents and blocks ungranted/expired/revoked access", async () => {
    await seedFirestoreDoc(["profiles", "profile-B"], {
      ownerAccountId: "uid-B",
      updatedAt: Timestamp.now(),
    });
    await seedStorageFile("profiles/profile-B/documents/lab.pdf");

    await seedFirestoreDoc(["profile_grants", "PROFILE__profile-B__uid-care"], {
      targetType: "PROFILE",
      profileId: "profile-B",
      ownerAccountId: "uid-B",
      granteeAccountId: "uid-care",
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
      expiresAt: Timestamp.fromMillis(Date.now() + 3_600_000),
      scopes: { PROFILE_CORE: ["READ"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });

    await seedFirestoreDoc(["profile_grants", "PROFILE__profile-B__uid-expired"], {
      targetType: "PROFILE",
      profileId: "profile-B",
      ownerAccountId: "uid-B",
      granteeAccountId: "uid-expired",
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(Date.now() - 3_600_000),
      expiresAt: Timestamp.fromMillis(Date.now() - 10_000),
      scopes: { PROFILE_CORE: ["READ", "WRITE"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });

    const ownerStorage = testEnv.authenticatedContext("uid-B").storage();
    const careStorage = testEnv.authenticatedContext("uid-care").storage();
    const expiredStorage = testEnv.authenticatedContext("uid-expired").storage();
    const outsiderStorage = testEnv.authenticatedContext("uid-outsider").storage();

    await assertSucceeds(getMetadata(ref(ownerStorage, "profiles/profile-B/documents/lab.pdf")));
    await assertSucceeds(getMetadata(ref(careStorage, "profiles/profile-B/documents/lab.pdf")));

    await assertFails(
      uploadBytes(ref(careStorage, "profiles/profile-B/documents/new.pdf"), new Uint8Array([1, 2]), {
        contentType: "application/pdf",
      })
    );
    await assertFails(getMetadata(ref(expiredStorage, "profiles/profile-B/documents/lab.pdf")));
    await assertFails(getMetadata(ref(outsiderStorage, "profiles/profile-B/documents/lab.pdf")));

    await seedFirestoreDoc(["profile_grants", "PROFILE__profile-B__uid-care"], {
      targetType: "PROFILE",
      profileId: "profile-B",
      ownerAccountId: "uid-B",
      granteeAccountId: "uid-care",
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
      expiresAt: null,
      scopes: { MEDICATION: ["READ"] },
      revision: 2,
      updatedAt: Timestamp.now(),
    });
    await assertFails(getMetadata(ref(careStorage, "profiles/profile-B/documents/lab.pdf")));
  });

  it("enforces MIME validation, private folder isolation, and colliding profile/household ID isolation", async () => {
    await seedFirestoreDoc(["profiles", "H"], {
      ownerAccountId: "uid-A",
      updatedAt: Timestamp.now(),
    });
    await seedFirestoreDoc(["households", "H"], {
      ownerAccountId: "uid-B",
      updatedAt: Timestamp.now(),
    });
    await seedStorageFile("users/uid-B/private/diary.pdf");
    await seedStorageFile("households/H/assets/bp.jpg", "image/jpeg");
    await seedStorageFile("profiles/H/documents/doc.pdf", "application/pdf");

    // Profile owner A has a PROFILE grant on colliding ID "H"
    await seedFirestoreDoc(["profile_grants", "PROFILE__H__uid-A"], {
      targetType: "PROFILE",
      profileId: "H",
      ownerAccountId: "uid-A",
      granteeAccountId: "uid-A",
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
      expiresAt: null,
      scopes: { PROFILE_CORE: ["READ", "WRITE"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });

    // Household owner B grants SHARED_ASSETS on HOUSEHOLD__H__uid-helper
    await seedFirestoreDoc(["profile_grants", "HOUSEHOLD__H__uid-helper"], {
      targetType: "HOUSEHOLD",
      profileId: "H",
      ownerAccountId: "uid-B",
      granteeAccountId: "uid-helper",
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(Date.now() - 60_000),
      expiresAt: null,
      scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });

    const ownerAStorage = testEnv.authenticatedContext("uid-A").storage();
    const ownerBStorage = testEnv.authenticatedContext("uid-B").storage();
    const helperStorage = testEnv.authenticatedContext("uid-helper").storage();

    // Valid PDF upload succeeds; executable MIME rejected
    await assertSucceeds(
      uploadBytes(ref(ownerAStorage, "profiles/H/documents/ok.pdf"), new Uint8Array([1, 2, 3]), {
        contentType: "application/pdf",
      })
    );
    await assertFails(
      uploadBytes(ref(ownerAStorage, "profiles/H/documents/bad.exe"), new Uint8Array([1, 2, 3]), {
        contentType: "application/octet-stream",
      })
    );

    // Private folder strictly owner-only
    await assertSucceeds(getMetadata(ref(ownerBStorage, "users/uid-B/private/diary.pdf")));
    await assertFails(getMetadata(ref(ownerAStorage, "users/uid-B/private/diary.pdf")));

    // Profile owner A with colliding ID "H" CANNOT read or upload to B's households/H/assets
    await assertFails(getMetadata(ref(ownerAStorage, "households/H/assets/bp.jpg")));
    await assertFails(
      uploadBytes(ref(ownerAStorage, "households/H/assets/hijack.jpg"), new Uint8Array([9, 8]), {
        contentType: "image/jpeg",
      })
    );

    // Household grantee uid-helper CAN read/upload households/H/assets, CANNOT read profiles/H/documents
    await assertSucceeds(getMetadata(ref(helperStorage, "households/H/assets/bp.jpg")));
    await assertSucceeds(
      uploadBytes(ref(helperStorage, "households/H/assets/cuff2.jpg"), new Uint8Array([9, 8]), {
        contentType: "image/jpeg",
      })
    );
    await assertFails(getMetadata(ref(helperStorage, "profiles/H/documents/doc.pdf")));
  });
});
