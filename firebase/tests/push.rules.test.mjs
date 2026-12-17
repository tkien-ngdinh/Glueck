/**
 * Firestore Security Rules tests for T02b FCM tokens & push_inbox (#81).
 */

import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { after, before, beforeEach, describe, it } from "node:test";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import { deleteDoc, doc, getDoc, serverTimestamp, setDoc } from "firebase/firestore";

const __dirname = dirname(fileURLToPath(import.meta.url));
const FIRESTORE_RULES_PATH = resolve(__dirname, "../firestore.rules");

function endpoint(envName, fallbackPort) {
  const raw = process.env[envName];
  if (!raw) return { host: "127.0.0.1", port: fallbackPort };
  const idx = raw.lastIndexOf(":");
  return { host: raw.slice(0, idx), port: Number(raw.slice(idx + 1)) };
}

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: process.env.FIREBASE_TEST_PROJECT_ID ?? "glueck-app-60a0d",
    firestore: {
      rules: readFileSync(FIRESTORE_RULES_PATH, "utf8"),
      ...endpoint("FIRESTORE_EMULATOR_HOST", 8080),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  await testEnv.cleanup();
});

describe("T02b Push Rules (#81): fcm_tokens and push_inbox", () => {
  it("allows only the signed-in owner to register, read, and delete valid Android FCM tokens", async () => {
    const aliceDb = testEnv.authenticatedContext("uid-alice").firestore();
    const bobDb = testEnv.authenticatedContext("uid-bob").firestore();
    const unauthDb = testEnv.unauthenticatedContext().firestore();

    const aliceTokenRef = doc(aliceDb, "users", "uid-alice", "fcm_tokens", "tok-hash-01");
    await assertSucceeds(
      setDoc(aliceTokenRef, {
        token: "fcm_valid_android_device_token_1234567890",
        platform: "android",
        updatedAt: serverTimestamp(),
      }),
    );
    await assertSucceeds(getDoc(aliceTokenRef));

    // Reject short/invalid token or extra fields or non-android platform.
    await assertFails(
      setDoc(doc(aliceDb, "users", "uid-alice", "fcm_tokens", "tok-short"), {
        token: "short",
        platform: "android",
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(
      setDoc(doc(aliceDb, "users", "uid-alice", "fcm_tokens", "tok-extra"), {
        token: "fcm_valid_android_device_token_1234567890",
        platform: "android",
        updatedAt: serverTimestamp(),
        medicationName: "secret",
      }),
    );

    // Other users and unauthenticated clients cannot read, overwrite, or delete Alice's token.
    await assertFails(getDoc(doc(bobDb, "users", "uid-alice", "fcm_tokens", "tok-hash-01")));
    await assertFails(deleteDoc(doc(bobDb, "users", "uid-alice", "fcm_tokens", "tok-hash-01")));
    await assertFails(
      setDoc(doc(bobDb, "users", "uid-alice", "fcm_tokens", "tok-forged"), {
        token: "fcm_forged_token_by_bob_1234567890",
        platform: "android",
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(getDoc(doc(unauthDb, "users", "uid-alice", "fcm_tokens", "tok-hash-01")));

    // Owner can clean up token on sign-out / account switch.
    await assertSucceeds(deleteDoc(aliceTokenRef));
  });

  it("allows only the recipient owner to read server-written push_inbox and blocks all client writes", async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), "users", "uid-alice", "push_inbox", "evt-01"), {
        eventId: "evt-01",
        eventType: "CHAT_MESSAGE_NEW",
        targetRouteId: "channel-family-01",
        genericTitleKey: "push_title_chat_message",
        occurredAtEpochMillis: "1766000000000",
        profileId: "profile-self-001",
        dispatchedAtEpochMillis: 1766000000000,
      });
    });

    const aliceDb = testEnv.authenticatedContext("uid-alice").firestore();
    const bobDb = testEnv.authenticatedContext("uid-bob").firestore();

    await assertSucceeds(getDoc(doc(aliceDb, "users", "uid-alice", "push_inbox", "evt-01")));
    await assertFails(getDoc(doc(bobDb, "users", "uid-alice", "push_inbox", "evt-01")));

    // Clients (even owner) cannot forge or delete push_inbox entries.
    await assertFails(
      setDoc(doc(aliceDb, "users", "uid-alice", "push_inbox", "evt-forged"), {
        eventId: "evt-forged",
        eventType: "SYNC_HINT",
      }),
    );
    await assertFails(deleteDoc(doc(aliceDb, "users", "uid-alice", "push_inbox", "evt-01")));
  });
});
