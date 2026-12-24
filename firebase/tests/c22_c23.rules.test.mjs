/**
 * Firebase Emulator Security Rules tests for G4 C22 (QR Device Pairing & Remote Revocation)
 * and C23 (Shift Replacement with Optimistic Revisioning & C02 Engagement Isolation) (#114).
 */

import * as assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { describe, it, before, after, beforeEach } from "node:test";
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
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
  writeBatch,
} from "firebase/firestore";

const PROJECT_ID = process.env.FIREBASE_TEST_PROJECT_ID || "glueck-app-60a0d";
const RULES_PATH = path.resolve(process.cwd(), "firestore.rules");

describe("G4 C22 (QR Device Pairing & Revoke) & C23 (Shift Replacement) Rules (#114)", () => {
  let testEnv;

  before(async () => {
    const [host, portStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8080").split(":");
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host,
        port: Number(portStr),
        rules: fs.readFileSync(RULES_PATH, "utf8"),
      },
    });
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  after(async () => {
    if (testEnv) await testEnv.cleanup();
  });

  async function seedBaseFixtures() {
    const now = Date.now();
    const oneDay = 86_400_000;
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "households", "hh-1"), {
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        name: "Gia đình Ông Nội",
        updatedAt: Timestamp.fromMillis(now),
      });
      await setDoc(doc(db, "profiles", "profile-1"), {
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        displayName: "Nguyễn Minh Anh",
        updatedAt: Timestamp.fromMillis(now),
      });
      await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-helper-eng1"), {
        targetType: "PROFILE",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        granteeAccountId: "uid-helper-eng1",
        role: "EXTERNAL_HELPER",
        engagementId: "eng-01",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(now - oneDay),
        expiresAt: Timestamp.fromMillis(now + 7 * oneDay),
        scopes: {
          SUPPORT_SHIFTS: ["READ", "WRITE"],
          CARE_TASKS_HANDOFF: ["READ", "WRITE"],
        },
        revision: 1,
        updatedAt: Timestamp.fromMillis(now),
      });
      await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-helper-eng2"), {
        targetType: "PROFILE",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        granteeAccountId: "uid-helper-eng2",
        role: "EXTERNAL_HELPER",
        engagementId: "eng-02",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(now - oneDay),
        expiresAt: Timestamp.fromMillis(now + 7 * oneDay),
        scopes: {
          SUPPORT_SHIFTS: ["READ", "WRITE"],
        },
        revision: 1,
        updatedAt: Timestamp.fromMillis(now),
      });
      await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-viewonly"), {
        targetType: "PROFILE",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        granteeAccountId: "uid-viewonly",
        role: "VIEW_ONLY",
        engagementId: null,
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(now - oneDay),
        expiresAt: Timestamp.fromMillis(now + 7 * oneDay),
        scopes: {
          PROFILE_CORE: ["READ"],
        },
        revision: 1,
        updatedAt: Timestamp.fromMillis(now),
      });
    });
  }

  it("C22: allows atomic QR token pairing, blocks token replay/expiry/forgery, and enforces one-way revocation", async () => {
    await seedBaseFixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperDb = testEnv.authenticatedContext("uid-helper-eng1").firestore();
    const strangerDb = testEnv.authenticatedContext("uid-stranger").firestore();

    const expiresFuture = Timestamp.fromMillis(Date.now() + 15 * 60 * 1000);
    const tokenRefOwner = doc(ownerDb, "households", "hh-1", "device_pair_tokens", "tok-01");

    // 1. Stranger cannot create or list pairing tokens
    await assertFails(
      setDoc(doc(strangerDb, "households", "hh-1", "device_pair_tokens", "tok-evil"), {
        tokenId: "tok-evil",
        householdId: "hh-1",
        createdByAccountId: "uid-stranger",
        pairCode: "GLK-PAIR-9999",
        status: "ACTIVE",
        expiresAt: expiresFuture,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        consumedByAccountId: null,
        consumedDeviceId: null,
      }),
    );
    await assertFails(getDocs(collection(strangerDb, "households", "hh-1", "device_pair_tokens")));

    // 2. Owner creates a valid single-use QR pairing token (15-min TTL)
    await assertSucceeds(
      setDoc(tokenRefOwner, {
        tokenId: "tok-01",
        householdId: "hh-1",
        createdByAccountId: "uid-owner",
        pairCode: "GLK-PAIR-8492",
        status: "ACTIVE",
        expiresAt: expiresFuture,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        consumedByAccountId: null,
        consumedDeviceId: null,
      }),
    );

    // 3. Bypass attempt: creating a device WITHOUT consuming the token MUST FAIL
    await assertFails(
      setDoc(doc(helperDb, "households", "hh-1", "devices", "dev-forged"), {
        deviceId: "dev-forged",
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        deviceName: "Forged Phone",
        platform: "android",
        pairedAccountId: "uid-helper-eng1",
        pairedDisplayName: "Cô Mai",
        pairTokenId: "tok-01",
        status: "ACTIVE",
        pairedAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        revokedAt: null,
        revokedByAccountId: null,
      }),
    );

    // 4. Happy path: Helper atomically consumes tok-01 AND registers dev-01 inside a transaction
    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const tokRef = doc(helperDb, "households", "hh-1", "device_pair_tokens", "tok-01");
        const devRef = doc(helperDb, "households", "hh-1", "devices", "dev-01");
        const snap = await tx.get(tokRef);
        assert.equal(snap.exists(), true);
        tx.update(tokRef, {
          status: "USED",
          consumedByAccountId: "uid-helper-eng1",
          consumedDeviceId: "dev-01",
          updatedAt: serverTimestamp(),
        });
        tx.set(devRef, {
          deviceId: "dev-01",
          householdId: "hh-1",
          ownerAccountId: "uid-owner",
          deviceName: "Pixel 8",
          platform: "android",
          pairedAccountId: "uid-helper-eng1",
          pairedDisplayName: "Cô Mai",
          pairTokenId: "tok-01",
          status: "ACTIVE",
          pairedAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          revokedAt: null,
          revokedByAccountId: null,
        });
      }),
    );

    // 5. Replay attack: trying to reuse USED tok-01 for a second device MUST FAIL
    const replayBatch = writeBatch(strangerDb);
    replayBatch.update(doc(strangerDb, "households", "hh-1", "device_pair_tokens", "tok-01"), {
      status: "USED",
      consumedByAccountId: "uid-stranger",
      consumedDeviceId: "dev-replay",
      updatedAt: serverTimestamp(),
    });
    replayBatch.set(doc(strangerDb, "households", "hh-1", "devices", "dev-replay"), {
      deviceId: "dev-replay",
      householdId: "hh-1",
      ownerAccountId: "uid-owner",
      deviceName: "Replay Phone",
      platform: "android",
      pairedAccountId: "uid-stranger",
      pairedDisplayName: "Attacker",
      pairTokenId: "tok-01",
      status: "ACTIVE",
      pairedAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
      revokedAt: null,
      revokedByAccountId: null,
    });
    await assertFails(replayBatch.commit());

    // 6. Expired token MUST FAIL even inside an atomic pairing batch
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), "households", "hh-1", "device_pair_tokens", "tok-expired"), {
        tokenId: "tok-expired",
        householdId: "hh-1",
        createdByAccountId: "uid-owner",
        pairCode: "GLK-PAIR-0000",
        status: "ACTIVE",
        expiresAt: Timestamp.fromMillis(Date.now() - 60_000),
        createdAt: Timestamp.fromMillis(Date.now() - 120_000),
        updatedAt: Timestamp.fromMillis(Date.now() - 120_000),
        consumedByAccountId: null,
        consumedDeviceId: null,
      });
    });
    const expiredBatch = writeBatch(helperDb);
    expiredBatch.update(doc(helperDb, "households", "hh-1", "device_pair_tokens", "tok-expired"), {
      status: "USED",
      consumedByAccountId: "uid-helper-eng1",
      consumedDeviceId: "dev-exp",
      updatedAt: serverTimestamp(),
    });
    expiredBatch.set(doc(helperDb, "households", "hh-1", "devices", "dev-exp"), {
      deviceId: "dev-exp",
      householdId: "hh-1",
      ownerAccountId: "uid-owner",
      deviceName: "Late Phone",
      platform: "android",
      pairedAccountId: "uid-helper-eng1",
      pairedDisplayName: "Cô Mai",
      pairTokenId: "tok-expired",
      status: "ACTIVE",
      pairedAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
      revokedAt: null,
      revokedByAccountId: null,
    });
    await assertFails(expiredBatch.commit());

    // 7. Stranger cannot read or revoke dev-01
    await assertFails(getDoc(doc(strangerDb, "households", "hh-1", "devices", "dev-01")));
    await assertFails(
      updateDoc(doc(strangerDb, "households", "hh-1", "devices", "dev-01"), {
        status: "REVOKED",
        revokedAt: serverTimestamp(),
        revokedByAccountId: "uid-stranger",
        revocationReason: "hijack",
        updatedAt: serverTimestamp(),
      }),
    );

    // 8. Owner revokes dev-01 -> helper immediately reads REVOKED, and reactivation MUST FAIL
    await assertSucceeds(
      updateDoc(doc(ownerDb, "households", "hh-1", "devices", "dev-01"), {
        status: "REVOKED",
        revokedAt: serverTimestamp(),
        revokedByAccountId: "uid-owner",
        revocationReason: "Thu hồi từ xa",
        updatedAt: serverTimestamp(),
      }),
    );
    const devAfter = await assertSucceeds(getDoc(doc(helperDb, "households", "hh-1", "devices", "dev-01")));
    assert.equal(devAfter.data().status, "REVOKED");

    await assertFails(
      updateDoc(doc(helperDb, "households", "hh-1", "devices", "dev-01"), {
        status: "ACTIVE",
        updatedAt: serverTimestamp(),
      }),
    );
  });

  it("C23: enforces shift replacement lifecycle, optimistic revisioning, terminal immutability & C02 engagement isolation", async () => {
    await seedBaseFixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperEng1Db = testEnv.authenticatedContext("uid-helper-eng1").firestore();
    const helperEng2Db = testEnv.authenticatedContext("uid-helper-eng2").firestore();
    const viewOnlyDb = testEnv.authenticatedContext("uid-viewonly").firestore();

    const reqRefOwner = doc(ownerDb, "profiles", "profile-1", "shift_replacements", "shift-req-01");
    const reqRefEng1 = doc(helperEng1Db, "profiles", "profile-1", "shift_replacements", "shift-req-01");
    const reqRefEng2 = doc(helperEng2Db, "profiles", "profile-1", "shift_replacements", "shift-req-01");

    const initialCandidates = [
      { candidateId: "cand-01", displayName: "Chị Hoa", hasOverlapConflict: false, offered: false },
      { candidateId: "cand-02", displayName: "Anh Tuấn", hasOverlapConflict: true, offered: false },
    ];

    // 1. VIEW_ONLY & wrong engagement cannot create replacement request for eng-01
    await assertFails(
      setDoc(doc(viewOnlyDb, "profiles", "profile-1", "shift_replacements", "shift-req-01"), {
        requestId: "shift-req-01",
        profileId: "profile-1",
        engagementId: "eng-01",
        shiftId: "shift-01",
        shiftTimeLabel: "2026-12-24 · 14:00 - 18:00",
        originalHelperName: "Cô Mai",
        reason: "Bận việc gia đình",
        handoffNote: "",
        scopePreview: "Hỗ trợ theo ca",
        pendingTasksCount: 2,
        revision: 1,
        status: "OPEN",
        candidates: initialCandidates,
        confirmedReplacementName: null,
        createdByAccountId: "uid-viewonly",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );

    // 2. Owner creates replacement request tied to eng-01 (OPEN, rev=1)
    await assertSucceeds(
      setDoc(reqRefOwner, {
        requestId: "shift-req-01",
        profileId: "profile-1",
        engagementId: "eng-01",
        shiftId: "shift-01",
        shiftTimeLabel: "2026-12-24 · 14:00 - 18:00",
        originalHelperName: "Cô Mai",
        reason: "Bận việc gia đình",
        handoffNote: "",
        scopePreview: "Hỗ trợ theo ca",
        pendingTasksCount: 2,
        revision: 1,
        status: "OPEN",
        candidates: initialCandidates,
        confirmedReplacementName: null,
        createdByAccountId: "uid-owner",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );

    // 3. C02 engagement isolation: helper in eng-02 CANNOT read or list eng-01 replacements; helper in eng-01 CAN
    await assertFails(getDoc(reqRefEng2));
    await assertFails(getDocs(collection(helperEng1Db, "profiles", "profile-1", "shift_replacements")));
    const eng1List = await assertSucceeds(
      getDocs(
        query(
          collection(helperEng1Db, "profiles", "profile-1", "shift_replacements"),
          where("engagementId", "==", "eng-01"),
        ),
      ),
    );
    assert.equal(eng1List.size, 1);

    // 4. Bypass attempt: direct OPEN -> REPLACED without OFFER_RECEIVED MUST FAIL
    await assertFails(
      updateDoc(reqRefOwner, {
        status: "REPLACED",
        confirmedReplacementName: "Chị Hoa",
        revision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // 5. Record offer (OPEN -> OFFER_RECEIVED, rev 1 -> 2) succeeds
    await assertSucceeds(
      updateDoc(reqRefEng1, {
        status: "OFFER_RECEIVED",
        handoffNote: "Nhớ đo huyết áp trước 16:00",
        candidates: [
          { candidateId: "cand-01", displayName: "Chị Hoa", hasOverlapConflict: false, offered: true },
          { candidateId: "cand-02", displayName: "Anh Tuấn", hasOverlapConflict: true, offered: false },
        ],
        revision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // 6. Stale revision update (rev stays 2 instead of 3) MUST FAIL
    await assertFails(
      updateDoc(reqRefOwner, {
        status: "REPLACED",
        confirmedReplacementName: "Chị Hoa",
        revision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // 7. Confirm replacement (OFFER_RECEIVED -> REPLACED, rev 2 -> 3) succeeds
    await assertSucceeds(
      updateDoc(reqRefOwner, {
        status: "REPLACED",
        confirmedReplacementName: "Chị Hoa",
        revision: 3,
        updatedAt: serverTimestamp(),
      }),
    );

    // 8. Terminal immutability: modifying REPLACED request MUST FAIL
    await assertFails(
      updateDoc(reqRefOwner, {
        status: "CANCELED",
        confirmedReplacementName: null,
        revision: 4,
        updatedAt: serverTimestamp(),
      }),
    );
  });
});
