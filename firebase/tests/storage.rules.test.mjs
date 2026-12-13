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
    projectId: "glueck-app-60a0d",
    firestore: {
      rules: readFileSync(FIRESTORE_RULES_PATH, "utf8"),
      host: "127.0.0.1",
      port: 8080,
    },
    storage: {
      rules: readFileSync(STORAGE_RULES_PATH, "utf8"),
      host: "127.0.0.1",
      port: 9199,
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

    // Valid grant with PROFILE_CORE READ only
    await seedFirestoreDoc(["profile_grants", "profile-B__uid-care"], {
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

    // Expired grant
    await seedFirestoreDoc(["profile_grants", "profile-B__uid-expired"], {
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

    // Grantee with READ only cannot upload; expired & outsider cannot read
    await assertFails(
      uploadBytes(ref(careStorage, "profiles/profile-B/documents/new.pdf"), new Uint8Array([1, 2]), {
        contentType: "application/pdf",
      })
    );
    await assertFails(getMetadata(ref(expiredStorage, "profiles/profile-B/documents/lab.pdf")));
    await assertFails(getMetadata(ref(outsiderStorage, "profiles/profile-B/documents/lab.pdf")));

    // Revoke PROFILE_CORE scope -> Storage read immediately denied
    await seedFirestoreDoc(["profile_grants", "profile-B__uid-care"], {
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

  it("enforces MIME validation, private folder isolation, and household asset decoupling", async () => {
    await seedFirestoreDoc(["profiles", "profile-B"], {
      ownerAccountId: "uid-B",
      updatedAt: Timestamp.now(),
    });
    await seedFirestoreDoc(["households", "household-1"], {
      ownerAccountId: "uid-B",
      updatedAt: Timestamp.now(),
    });
    await seedStorageFile("users/uid-B/private/diary.pdf");

    const ownerStorage = testEnv.authenticatedContext("uid-B").storage();
    const otherStorage = testEnv.authenticatedContext("uid-other").storage();

    // Valid PDF upload succeeds; executable MIME rejected
    await assertSucceeds(
      uploadBytes(ref(ownerStorage, "profiles/profile-B/documents/ok.pdf"), new Uint8Array([1, 2, 3]), {
        contentType: "application/pdf",
      })
    );
    await assertFails(
      uploadBytes(ref(ownerStorage, "profiles/profile-B/documents/bad.exe"), new Uint8Array([1, 2, 3]), {
        contentType: "application/octet-stream",
      })
    );

    // C16 Private folder strictly owner-only
    await assertSucceeds(getMetadata(ref(ownerStorage, "users/uid-B/private/diary.pdf")));
    await assertFails(getMetadata(ref(otherStorage, "users/uid-B/private/diary.pdf")));

    // Household asset photo allows image/* only for household owner or SHARED_ASSETS grantee
    await assertSucceeds(
      uploadBytes(ref(ownerStorage, "households/household-1/assets/bp.jpg"), new Uint8Array([9, 8]), {
        contentType: "image/jpeg",
      })
    );
    await assertFails(
      uploadBytes(ref(otherStorage, "households/household-1/assets/bp2.jpg"), new Uint8Array([9, 8]), {
        contentType: "image/jpeg",
      })
    );
  });
});
