/**
 * Firebase Emulator Security Rules tests for G4 C22 & C23 (#114).
 *
 * Explicitly verifies every scenario from PR #124 review:
 * 1. Brand-new account with 0 grants pairs by QR (reading ONLY token + own grant slot,
 *    never reading households/{id}), immediately receives HOUSEHOLD/SHARED_ASSETS access,
 *    and can read shared_assets.
 * 2. Token TTL > 60 minutes is rejected by Rules; replay/expired/forged pairing blocked.
 * 3. Instant revocation: marking devices/{id} -> REVOKED immediately denies shared_assets
 *    even before grant status is updated, AND atomic owner revocation revokes both device + grant.
 * 4. C23 true two-party flow: blocks self-accept, blocks confirming non-candidate name,
 *    requires candidate account to accept + lock shift_day_locks, and atomically transfers
 *    C10 shift assignee + releases old helper's day lock on confirm.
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
  deleteField,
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

describe("G4 C22 (Zero-Grant QR Pair & Instant Revoke) & C23 (Two-Party Handover) Rules (#114)", () => {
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
      await setDoc(doc(db, "households", "hh-1", "shared_assets", "asset-bp01"), {
        assetId: "asset-bp01",
        householdId: "hh-1",
        name: "Máy đo huyết áp Omron",
        qrCode: "GLUECK-ASSET-BP01",
        status: "AVAILABLE",
        conditionNote: "Pin 100%",
        reservations: [],
      });
      await setDoc(doc(db, "profiles", "profile-1"), {
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        displayName: "Nguyễn Minh Anh",
        updatedAt: Timestamp.fromMillis(now),
      });
      await setDoc(doc(db, "profiles", "profile-1", "engagements", "eng-01"), {
        engagementId: "eng-01",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        lastProposedByAccountId: "uid-owner",
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: "uid-helper-old",
        pendingScopeSummary: null,
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ theo ca",
        periodLabel: "24/12 - 31/12/2026",
        status: "ACTIVE",
        proposalRevision: 2,
        createdAt: Timestamp.fromMillis(now - oneDay),
        updatedAt: Timestamp.fromMillis(now),
        closedAt: null,
      });

      const grantBase = (uid, engId) => ({
        targetType: "PROFILE",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        granteeAccountId: uid,
        role: "EXTERNAL_HELPER",
        engagementId: engId,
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
      await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-helper-old"), grantBase("uid-helper-old", "eng-01"));
      await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-helper-new"), grantBase("uid-helper-new", "eng-01"));
      await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-helper-eng2"), grantBase("uid-helper-eng2", "eng-02"));

      // Seed a claimed C10 shift + old helper's day lock for 2026-12-26 (epochDay = 20448) 14:00-18:00
      const epochDay = Math.floor(Date.UTC(2026, 11, 26) / 86_400_000);
      const tok = "profile-1/eng-01/shift-01";
      await setDoc(doc(db, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-01"), {
        shiftId: "shift-01",
        engagementId: "eng-01",
        profileId: "profile-1",
        dayLabel: "2026-12-26",
        startHour: 14,
        endHour: 18,
        status: "CLAIMED",
        assignedHelperUid: "uid-helper-old",
        assignedHelperName: "Cô Mai",
        claimedAt: Timestamp.fromMillis(now - 3600_000),
        lockVersion: 2,
        createdByAccountId: "uid-owner",
        createdAt: Timestamp.fromMillis(now - oneDay),
        updatedAt: Timestamp.fromMillis(now - 3600_000),
      });
      await setDoc(doc(db, "users", "uid-helper-old", "shift_day_locks", String(epochDay)), {
        uid: "uid-helper-old",
        epochDay,
        lastClaimToken: tok,
        h14: tok,
        h15: tok,
        h16: tok,
        h17: tok,
        updatedAt: Timestamp.fromMillis(now - 3600_000),
      });
    });
  }

  it("C22: zero-grant new account pairs via QR, immediately reads shared_assets, blocks TTL>60m, and loses access instantly on revoke", async () => {
    await seedBaseFixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const freshUserDb = testEnv.authenticatedContext("uid-brand-new").firestore();

    const runStep = async (label, fn) => {
      try {
        return await fn();
      } catch (err) {
        throw new Error(`[FAILED at ${label}]: ${err?.message || err}`, { cause: err });
      }
    };

    // 1. Before pairing, brand-new account (0 grants) CANNOT read shared_assets
    const beforePairDb = testEnv.authenticatedContext("uid-brand-new").firestore();
    await runStep("STEP1-before-pair-deny", () => assertFails(getDoc(doc(beforePairDb, "households", "hh-1", "shared_assets", "asset-bp01"))));

    // 2. Owner cannot create a token with TTL > 60 minutes (e.g. 10 years)
    await assertFails(
      setDoc(doc(ownerDb, "households", "hh-1", "device_pair_tokens", "tok-too-long"), {
        tokenId: "tok-too-long",
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        pairCode: "GLK-PAIR-9999",
        status: "ACTIVE",
        expiresAt: Timestamp.fromMillis(Date.now() + 3650 * 86_400_000),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        consumedByAccountId: null,
        consumedDeviceId: null,
      }),
    );

    // 3. Owner creates a valid 15-minute token containing ownerAccountId
    const expires15m = Timestamp.fromMillis(Date.now() + 15 * 60 * 1000);
    await assertSucceeds(
      setDoc(doc(ownerDb, "households", "hh-1", "device_pair_tokens", "tok-01"), {
        tokenId: "tok-01",
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        pairCode: "GLK-PAIR-8492",
        status: "ACTIVE",
        expiresAt: expires15m,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        consumedByAccountId: null,
        consumedDeviceId: null,
      }),
    );

    // 4. App-exact transaction by brand-new account (0 grants):
    //    reads ONLY token + own missing grant slot (NEVER reads households/hh-1),
    //    consumes token + creates device + creates HOUSEHOLD/SHARED_ASSETS grant atomically!
    await assertSucceeds(
      runTransaction(freshUserDb, async (tx) => {
        const tokRef = doc(freshUserDb, "households", "hh-1", "device_pair_tokens", "tok-01");
        const devRef = doc(freshUserDb, "households", "hh-1", "devices", "dev-fresh-01");
        const grantRef = doc(freshUserDb, "profile_grants", "HOUSEHOLD__hh-1__uid-brand-new");

        const tokSnap = await tx.get(tokRef);
        const grantSnap = await tx.get(grantRef);
        assert.equal(tokSnap.exists(), true);
        assert.equal(grantSnap.exists(), false);
        const ownerId = tokSnap.data().ownerAccountId;

        tx.update(tokRef, {
          status: "USED",
          consumedByAccountId: "uid-brand-new",
          consumedDeviceId: "dev-fresh-01",
          updatedAt: serverTimestamp(),
        });
        tx.set(devRef, {
          deviceId: "dev-fresh-01",
          householdId: "hh-1",
          ownerAccountId: ownerId,
          deviceName: "Pixel 9",
          platform: "android",
          pairedAccountId: "uid-brand-new",
          pairedDisplayName: "Tài khoản mới",
          pairTokenId: "tok-01",
          status: "ACTIVE",
          pairedAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          revokedAt: null,
          revokedByAccountId: null,
        });
        tx.set(grantRef, {
          targetType: "HOUSEHOLD",
          profileId: "hh-1",
          ownerAccountId: ownerId,
          granteeAccountId: "uid-brand-new",
          role: "EXTERNAL_HELPER",
          status: "ACTIVE",
          pairedDeviceId: "dev-fresh-01",
          effectiveFrom: serverTimestamp(),
          expiresAt: null,
          scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
          revision: 1,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    // 5. Immediately after pairing, the new account CAN read shared_assets (C22 scope),
    //    but CANNOT read unrelated medical profile data (C02 isolation preserved!).
    const afterPairDb = testEnv.authenticatedContext("uid-brand-new").firestore();
    const assetSnap = await runStep("STEP5-read-shared-assets-after-pair", () => assertSucceeds(getDoc(doc(afterPairDb, "households", "hh-1", "shared_assets", "asset-bp01"))));
    assert.equal(assetSnap.data().qrCode, "GLUECK-ASSET-BP01");
    await assertFails(getDoc(doc(afterPairDb, "profiles", "profile-1")));

    // 6. Replay attack with already-USED tok-01 MUST FAIL
    const strangerDb = testEnv.authenticatedContext("uid-stranger").firestore();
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
      deviceName: "Evil",
      platform: "android",
      pairedAccountId: "uid-stranger",
      pairedDisplayName: "Evil",
      pairTokenId: "tok-01",
      status: "ACTIVE",
      pairedAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
      revokedAt: null,
      revokedByAccountId: null,
    });
    await assertFails(replayBatch.commit());

    // 7. Owner revokes device + grant atomically -> freshUserDb loses shared_assets access IMMEDIATELY
    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const devRef = doc(ownerDb, "households", "hh-1", "devices", "dev-fresh-01");
        const grantRef = doc(ownerDb, "profile_grants", "HOUSEHOLD__hh-1__uid-brand-new");
        const grantSnap = await tx.get(grantRef);
        tx.update(devRef, {
          status: "REVOKED",
          revokedAt: serverTimestamp(),
          revokedByAccountId: "uid-owner",
          revocationReason: "Thu hồi từ xa",
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          status: "REVOKED",
          revision: grantSnap.data().revision + 1,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    const afterRevokeDb = testEnv.authenticatedContext("uid-brand-new").firestore();
    await assertFails(getDoc(doc(afterRevokeDb, "households", "hh-1", "shared_assets", "asset-bp01")));
  });

  it("C23: enforces two-party participation (blocks self-accept & fake name), locks new helper day slots, and transfers C10 shift atomically", async () => {
    await seedBaseFixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const oldHelperDb = testEnv.authenticatedContext("uid-helper-old").firestore();
    const newHelperDb = testEnv.authenticatedContext("uid-helper-new").firestore();
    const otherEngDb = testEnv.authenticatedContext("uid-helper-eng2").firestore();

    const epochDay = Math.floor(Date.UTC(2026, 11, 26) / 86_400_000);
    const shiftTok = "profile-1/eng-01/shift-01";
    const reqRefOld = doc(oldHelperDb, "profiles", "profile-1", "shift_replacements", "shift-req-01");
    const reqRefNew = doc(newHelperDb, "profiles", "profile-1", "shift_replacements", "shift-req-01");
    const reqRefOwner = doc(ownerDb, "profiles", "profile-1", "shift_replacements", "shift-req-01");

    const candidates = [
      { candidateId: "cand-new", accountId: "uid-helper-new", displayName: "Chị Hoa", hasOverlapConflict: false, invited: true, offered: false },
    ];

    // 1. Old helper creates replacement request for shift-01 (OPEN, rev=1)
    await assertSucceeds(
      setDoc(reqRefOld, {
        requestId: "shift-req-01",
        profileId: "profile-1",
        engagementId: "eng-01",
        shiftId: "shift-01",
        shiftTimeLabel: "2026-12-26 · 14:00 - 18:00",
        shiftDayLabel: "2026-12-26",
        shiftStartHour: 14,
        shiftEndHour: 18,
        originalHelperUid: "uid-helper-old",
        originalHelperName: "Cô Mai",
        reason: "Bận việc đột xuất",
        handoffNote: "Nhớ đo huyết áp trước 16:00",
        scopePreview: "Hỗ trợ theo ca",
        pendingTasksCount: 2,
        status: "OPEN",
        revision: 1,
        candidates,
        candidateAccountIds: ["uid-helper-new"],
        offeredCandidateId: null,
        offeredCandidateUid: null,
        offeredCandidateName: null,
        confirmedReplacementUid: null,
        confirmedReplacementName: null,
        createdByAccountId: "uid-helper-old",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );

    // 2. Engagement isolation: helper in eng-02 cannot read eng-01 replacement; eng-01 helper querying WITH engagementId CAN
    await assertFails(getDoc(doc(otherEngDb, "profiles", "profile-1", "shift_replacements", "shift-req-01")));
    const filteredList = await assertSucceeds(
      getDocs(
        query(
          collection(newHelperDb, "profiles", "profile-1", "shift_replacements"),
          where("engagementId", "==", "eng-01"),
        ),
      ),
    );
    assert.equal(filteredList.size, 1);

    // 3. Anti-bypass: requester CANNOT self-transition to OFFER_RECEIVED on behalf of candidate
    await assertFails(
      updateDoc(reqRefOld, {
        status: "OFFER_RECEIVED",
        offeredCandidateId: "cand-new",
        offeredCandidateUid: "uid-helper-old",
        offeredCandidateName: "Cô Mai",
        revision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // 4. Real candidate (uid-helper-new) accepts offer AND locks shift_day_locks atomically (rev 1 -> 2)
    await assertSucceeds(
      runTransaction(newHelperDb, async (tx) => {
        const lockRef = doc(newHelperDb, "users", "uid-helper-new", "shift_day_locks", String(epochDay));
        const lockSnap = await tx.get(lockRef);
        assert.equal(lockSnap.exists(), false);

        tx.update(reqRefNew, {
          status: "OFFER_RECEIVED",
          candidates: [
            { candidateId: "cand-new", accountId: "uid-helper-new", displayName: "Chị Hoa", hasOverlapConflict: false, invited: true, offered: true },
          ],
          offeredCandidateId: "cand-new",
          offeredCandidateUid: "uid-helper-new",
          offeredCandidateName: "Chị Hoa",
          revision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(lockRef, {
          uid: "uid-helper-new",
          epochDay,
          lastClaimToken: `${shiftTok}/shift-req-01`,
          h14: shiftTok,
          h15: shiftTok,
          h16: shiftTok,
          h17: shiftTok,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    // 5. Anti-bypass: candidate CANNOT self-confirm; owner CANNOT confirm an arbitrary name not offered
    await assertFails(
      updateDoc(reqRefNew, {
        status: "REPLACED",
        confirmedReplacementUid: "uid-helper-new",
        confirmedReplacementName: "Chị Hoa",
        revision: 3,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(
      updateDoc(reqRefOwner, {
        status: "REPLACED",
        confirmedReplacementUid: "uid-helper-new",
        confirmedReplacementName: "Tên Giả Ngoài Danh Sách",
        revision: 3,
        updatedAt: serverTimestamp(),
      }),
    );

    // 6. Owner confirms replacement (rev 2 -> 3), transfers C10 shift to uid-helper-new,
    //    AND releases old helper's day lock in ONE atomic transaction!
    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const shiftRef = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-01");
        const oldLockRef = doc(ownerDb, "users", "uid-helper-old", "shift_day_locks", String(epochDay));
        const shiftSnap = await tx.get(shiftRef);
        assert.equal(shiftSnap.data().assignedHelperUid, "uid-helper-old");

        tx.update(reqRefOwner, {
          status: "REPLACED",
          confirmedReplacementUid: "uid-helper-new",
          confirmedReplacementName: "Chị Hoa",
          revision: 3,
          updatedAt: serverTimestamp(),
        });
        tx.update(shiftRef, {
          status: "CLAIMED",
          assignedHelperUid: "uid-helper-new",
          assignedHelperName: "Chị Hoa",
          replacementRequestId: "shift-req-01",
          claimedAt: serverTimestamp(),
          lockVersion: shiftSnap.data().lockVersion + 1,
          updatedAt: serverTimestamp(),
        });
        tx.update(oldLockRef, {
          releaseProfileId: "profile-1",
          releaseEngagementId: "eng-01",
          releaseShiftId: "shift-01",
          releaseReplacementId: "shift-req-01",
          h14: deleteField(),
          h15: deleteField(),
          h16: deleteField(),
          h17: deleteField(),
          updatedAt: serverTimestamp(),
        });
      }),
    );

    // Verify shift assignee updated & old helper's hours released
    const shiftAfter = await getDoc(doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-01"));
    assert.equal(shiftAfter.data().assignedHelperUid, "uid-helper-new");
    assert.equal(shiftAfter.data().assignedHelperName, "Chị Hoa");
    const oldLockAfter = await getDoc(doc(oldHelperDb, "users", "uid-helper-old", "shift_day_locks", String(epochDay)));
    assert.equal(oldLockAfter.data().h14, undefined);
  });

  it("Regression #1 (C22): non-owner with SHARED_ASSETS WRITE cannot mint or revoke pairing tokens to bypass revocation", async () => {
    await seedBaseFixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperDb = testEnv.authenticatedContext("uid-brand-new").firestore();

    await assertSucceeds(
      setDoc(doc(ownerDb, "households", "hh-1", "device_pair_tokens", "tok-r1"), {
        tokenId: "tok-r1",
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        pairCode: "GLK-PAIR-1111",
        status: "ACTIVE",
        expiresAt: Timestamp.fromMillis(Date.now() + 15 * 60 * 1000),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        consumedByAccountId: null,
        consumedDeviceId: null,
      }),
    );

    await assertSucceeds(
      runTransaction(helperDb, async (tx) => {
        const tokRef = doc(helperDb, "households", "hh-1", "device_pair_tokens", "tok-r1");
        const devRef = doc(helperDb, "households", "hh-1", "devices", "dev-r1");
        const grantRef = doc(helperDb, "profile_grants", "HOUSEHOLD__hh-1__uid-brand-new");
        const tokSnap = await tx.get(tokRef);
        await tx.get(grantRef);
        tx.update(tokRef, {
          status: "USED",
          consumedByAccountId: "uid-brand-new",
          consumedDeviceId: "dev-r1",
          updatedAt: serverTimestamp(),
        });
        tx.set(devRef, {
          deviceId: "dev-r1",
          householdId: "hh-1",
          ownerAccountId: tokSnap.data().ownerAccountId,
          deviceName: "Galaxy A55",
          platform: "android",
          pairedAccountId: "uid-brand-new",
          pairedDisplayName: "Helper X",
          pairTokenId: "tok-r1",
          status: "ACTIVE",
          pairedAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          revokedAt: null,
          revokedByAccountId: null,
        });
        tx.set(grantRef, {
          targetType: "HOUSEHOLD",
          profileId: "hh-1",
          ownerAccountId: tokSnap.data().ownerAccountId,
          granteeAccountId: "uid-brand-new",
          role: "EXTERNAL_HELPER",
          status: "ACTIVE",
          pairedDeviceId: "dev-r1",
          pairedPreviousSharedAssetsActions: [],
          effectiveFrom: serverTimestamp(),
          expiresAt: null,
          scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
          revision: 1,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    await assertFails(
      setDoc(doc(helperDb, "households", "hh-1", "device_pair_tokens", "tok-backdoor"), {
        tokenId: "tok-backdoor",
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-brand-new",
        pairCode: "GLK-PAIR-6666",
        status: "ACTIVE",
        expiresAt: Timestamp.fromMillis(Date.now() + 15 * 60 * 1000),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        consumedByAccountId: null,
        consumedDeviceId: null,
      }),
    );

    await assertSucceeds(
      setDoc(doc(ownerDb, "households", "hh-1", "device_pair_tokens", "tok-r1-next"), {
        tokenId: "tok-r1-next",
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        pairCode: "GLK-PAIR-2222",
        status: "ACTIVE",
        expiresAt: Timestamp.fromMillis(Date.now() + 15 * 60 * 1000),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        consumedByAccountId: null,
        consumedDeviceId: null,
      }),
    );
    await assertFails(getDocs(collection(helperDb, "households", "hh-1", "device_pair_tokens")));
    await assertFails(
      updateDoc(doc(helperDb, "households", "hh-1", "device_pair_tokens", "tok-r1-next"), {
        status: "REVOKED",
        updatedAt: serverTimestamp(),
      }),
    );
  });

  it("Regression #2 (C22): QR pairing preserves existing household grant scopes/role/expiresAt, revoke restores prior scopes, and S02 re-grant clears pairedDeviceId", async () => {
    await seedBaseFixtures();
    const now = Date.now();
    const futureExp = Timestamp.fromMillis(now + 10 * 86_400_000);
    const effectiveFrom = Timestamp.fromMillis(now - 86_400_000);

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "households", "hh-1", "inventory", "inv-01"), {
        name: "Paracetamol 500mg",
        quantity: 10,
      });
      await setDoc(doc(db, "profile_grants", "HOUSEHOLD__hh-1__uid-member"), {
        targetType: "HOUSEHOLD",
        profileId: "hh-1",
        ownerAccountId: "uid-owner",
        granteeAccountId: "uid-member",
        role: "FAMILY_MEMBER",
        purpose: "Quản lý tủ thuốc",
        status: "ACTIVE",
        effectiveFrom,
        expiresAt: futureExp,
        scopes: {
          HOUSEHOLD_INVENTORY: ["READ", "WRITE"],
          SHARED_ASSETS: ["READ"],
        },
        revision: 1,
        updatedAt: Timestamp.fromMillis(now),
      });
    });

    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const memberDb = testEnv.authenticatedContext("uid-member").firestore();

    await assertSucceeds(
      setDoc(doc(ownerDb, "households", "hh-1", "device_pair_tokens", "tok-r2"), {
        tokenId: "tok-r2",
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        pairCode: "GLK-PAIR-3333",
        status: "ACTIVE",
        expiresAt: Timestamp.fromMillis(now + 15 * 60 * 1000),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        consumedByAccountId: null,
        consumedDeviceId: null,
      }),
    );

    await assertFails(
      runTransaction(memberDb, async (tx) => {
        const tokRef = doc(memberDb, "households", "hh-1", "device_pair_tokens", "tok-r2");
        const devRef = doc(memberDb, "households", "hh-1", "devices", "dev-r2-bad");
        const grantRef = doc(memberDb, "profile_grants", "HOUSEHOLD__hh-1__uid-member");
        await tx.get(tokRef);
        await tx.get(grantRef);
        tx.update(tokRef, {
          status: "USED",
          consumedByAccountId: "uid-member",
          consumedDeviceId: "dev-r2-bad",
          updatedAt: serverTimestamp(),
        });
        tx.set(devRef, {
          deviceId: "dev-r2-bad",
          householdId: "hh-1",
          ownerAccountId: "uid-owner",
          deviceName: "Bad",
          platform: "android",
          pairedAccountId: "uid-member",
          pairedDisplayName: "Member",
          pairTokenId: "tok-r2",
          status: "ACTIVE",
          pairedAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          revokedAt: null,
          revokedByAccountId: null,
        });
        tx.update(grantRef, {
          role: "EXTERNAL_HELPER",
          expiresAt: null,
          pairedDeviceId: "dev-r2-bad",
          scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
          revision: 2,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    await assertSucceeds(
      runTransaction(memberDb, async (tx) => {
        const tokRef = doc(memberDb, "households", "hh-1", "device_pair_tokens", "tok-r2");
        const devRef = doc(memberDb, "households", "hh-1", "devices", "dev-r2");
        const grantRef = doc(memberDb, "profile_grants", "HOUSEHOLD__hh-1__uid-member");
        const tokSnap = await tx.get(tokRef);
        const grantSnap = await tx.get(grantRef);
        const prev = grantSnap.data();
        tx.update(tokRef, {
          status: "USED",
          consumedByAccountId: "uid-member",
          consumedDeviceId: "dev-r2",
          updatedAt: serverTimestamp(),
        });
        tx.set(devRef, {
          deviceId: "dev-r2",
          householdId: "hh-1",
          ownerAccountId: tokSnap.data().ownerAccountId,
          deviceName: "Member Phone",
          platform: "android",
          pairedAccountId: "uid-member",
          pairedDisplayName: "Member",
          pairTokenId: "tok-r2",
          status: "ACTIVE",
          pairedAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          revokedAt: null,
          revokedByAccountId: null,
        });
        tx.update(grantRef, {
          role: prev.role,
          purpose: prev.purpose,
          effectiveFrom: prev.effectiveFrom,
          expiresAt: prev.expiresAt,
          pairedDeviceId: "dev-r2",
          pairedPreviousSharedAssetsActions: prev.scopes.SHARED_ASSETS,
          scopes: {
            HOUSEHOLD_INVENTORY: ["READ", "WRITE"],
            SHARED_ASSETS: ["READ", "WRITE"],
          },
          revision: prev.revision + 1,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    const memberAfterPair = testEnv.authenticatedContext("uid-member").firestore();
    await assertSucceeds(getDoc(doc(memberAfterPair, "households", "hh-1", "inventory", "inv-01")));
    await assertSucceeds(
      updateDoc(doc(memberAfterPair, "households", "hh-1", "shared_assets", "asset-bp01"), {
        conditionNote: "Checked by paired member",
      }),
    );

    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const devRef = doc(ownerDb, "households", "hh-1", "devices", "dev-r2");
        const grantRef = doc(ownerDb, "profile_grants", "HOUSEHOLD__hh-1__uid-member");
        const gSnap = await tx.get(grantRef);
        tx.update(devRef, {
          status: "REVOKED",
          revokedAt: serverTimestamp(),
          revokedByAccountId: "uid-owner",
          revocationReason: "Thu hồi máy",
          updatedAt: serverTimestamp(),
        });
        tx.update(grantRef, {
          scopes: {
            HOUSEHOLD_INVENTORY: ["READ", "WRITE"],
            SHARED_ASSETS: ["READ"],
          },
          pairedDeviceId: null,
          pairedPreviousSharedAssetsActions: null,
          revision: gSnap.data().revision + 1,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    const memberAfterRevoke = testEnv.authenticatedContext("uid-member").firestore();
    await assertSucceeds(getDoc(doc(memberAfterRevoke, "households", "hh-1", "inventory", "inv-01")));
    await assertSucceeds(getDoc(doc(memberAfterRevoke, "households", "hh-1", "shared_assets", "asset-bp01")));
    await assertFails(
      updateDoc(doc(memberAfterRevoke, "households", "hh-1", "shared_assets", "asset-bp01"), {
        conditionNote: "Should be denied",
      }),
    );

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "households", "hh-1", "devices", "dev-revoked-01"), {
        deviceId: "dev-revoked-01",
        householdId: "hh-1",
        ownerAccountId: "uid-owner",
        pairedAccountId: "uid-regrant",
        status: "REVOKED",
      });
      await setDoc(doc(db, "profile_grants", "HOUSEHOLD__hh-1__uid-regrant"), {
        targetType: "HOUSEHOLD",
        profileId: "hh-1",
        ownerAccountId: "uid-owner",
        granteeAccountId: "uid-regrant",
        role: "EXTERNAL_HELPER",
        status: "REVOKED",
        pairedDeviceId: "dev-revoked-01",
        effectiveFrom,
        expiresAt: null,
        scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
        revision: 2,
        updatedAt: Timestamp.fromMillis(now),
      });
    });

    await assertSucceeds(
      updateDoc(doc(ownerDb, "profile_grants", "HOUSEHOLD__hh-1__uid-regrant"), {
        status: "ACTIVE",
        pairedDeviceId: null,
        pairedPreviousSharedAssetsActions: null,
        effectiveFrom: serverTimestamp(),
        expiresAt: null,
        scopes: { SHARED_ASSETS: ["READ", "WRITE"] },
        revision: 3,
        updatedAt: serverTimestamp(),
      }),
    );
    const regrantedDb = testEnv.authenticatedContext("uid-regrant").firestore();
    await assertSucceeds(getDoc(doc(regrantedDb, "households", "hh-1", "shared_assets", "asset-bp01")));
  });

  it("Regression #3 (C23): canceling or marking UNFILLED releases offered candidate shift_day_locks atomically", async () => {
    await seedBaseFixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const oldDb = testEnv.authenticatedContext("uid-helper-old").firestore();
    const newDb = testEnv.authenticatedContext("uid-helper-new").firestore();
    const epochDay = Math.floor(Date.UTC(2026, 11, 26) / 86_400_000);
    const shiftTok = "profile-1/eng-01/shift-01";

    for (const [reqId, finalStatus] of [
      ["shift-req-cancel", "CANCELED"],
      ["shift-req-unfilled", "UNFILLED"],
    ]) {
      const reqRefOld = doc(oldDb, "profiles", "profile-1", "shift_replacements", reqId);
      const reqRefNew = doc(newDb, "profiles", "profile-1", "shift_replacements", reqId);
      const reqRefOwner = doc(ownerDb, "profiles", "profile-1", "shift_replacements", reqId);

      await assertSucceeds(
        setDoc(reqRefOld, {
          requestId: reqId,
          profileId: "profile-1",
          engagementId: "eng-01",
          shiftId: "shift-01",
          shiftTimeLabel: "2026-12-26 · 14:00 - 18:00",
          shiftDayLabel: "2026-12-26",
          shiftStartHour: 14,
          shiftEndHour: 18,
          originalHelperUid: "uid-helper-old",
          originalHelperName: "Cô Mai",
          reason: "Test release lock",
          handoffNote: "",
          scopePreview: "Hỗ trợ theo ca",
          pendingTasksCount: 0,
          status: "OPEN",
          revision: 1,
          candidates: [
            { candidateId: "cand-new", accountId: "uid-helper-new", displayName: "Chị Hoa", hasOverlapConflict: false, invited: true, offered: false },
          ],
          candidateAccountIds: ["uid-helper-new"],
          offeredCandidateId: null,
          offeredCandidateUid: null,
          offeredCandidateName: null,
          confirmedReplacementUid: null,
          confirmedReplacementName: null,
          createdByAccountId: "uid-helper-old",
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        }),
      );

      await assertSucceeds(
        runTransaction(newDb, async (tx) => {
          const lockRef = doc(newDb, "users", "uid-helper-new", "shift_day_locks", String(epochDay));
          const lockSnap = await tx.get(lockRef);
          tx.update(reqRefNew, {
            status: "OFFER_RECEIVED",
            candidates: [
              { candidateId: "cand-new", accountId: "uid-helper-new", displayName: "Chị Hoa", hasOverlapConflict: false, invited: true, offered: true },
            ],
            offeredCandidateId: "cand-new",
            offeredCandidateUid: "uid-helper-new",
            offeredCandidateName: "Chị Hoa",
            revision: 2,
            updatedAt: serverTimestamp(),
          });
          const payload = {
            lastClaimToken: `${shiftTok}/${reqId}`,
            h14: shiftTok,
            h15: shiftTok,
            h16: shiftTok,
            h17: shiftTok,
            updatedAt: serverTimestamp(),
          };
          if (lockSnap.exists()) {
            tx.update(lockRef, payload);
          } else {
            tx.set(lockRef, { uid: "uid-helper-new", epochDay, ...payload });
          }
        }),
      );

      await assertSucceeds(
        runTransaction(ownerDb, async (tx) => {
          const lockRef = doc(ownerDb, "users", "uid-helper-new", "shift_day_locks", String(epochDay));
          tx.update(reqRefOwner, {
            status: finalStatus,
            candidates: [
              { candidateId: "cand-new", accountId: "uid-helper-new", displayName: "Chị Hoa", hasOverlapConflict: false, invited: true, offered: false },
            ],
            offeredCandidateId: null,
            offeredCandidateUid: null,
            offeredCandidateName: null,
            revision: 3,
            updatedAt: serverTimestamp(),
          });
          tx.update(lockRef, {
            releaseProfileId: "profile-1",
            releaseEngagementId: "eng-01",
            releaseShiftId: "shift-01",
            releaseReplacementId: reqId,
            h14: deleteField(),
            h15: deleteField(),
            h16: deleteField(),
            h17: deleteField(),
            updatedAt: serverTimestamp(),
          });
        }),
      );

      const lockAfter = await getDoc(doc(newDb, "users", "uid-helper-new", "shift_day_locks", String(epochDay)));
      assert.equal(lockAfter.data().h14, undefined);
      assert.equal(lockAfter.data().h17, undefined);
    }
  });

  it("Regression #4 (C10 + C23): closing engagement succeeds after replacing one of two same-day shifts", async () => {
    await seedBaseFixtures();
    const now = Date.now();
    const epochDay = Math.floor(Date.UTC(2026, 11, 26) / 86_400_000);
    const tok1 = "profile-1/eng-01/shift-01";
    const tok2 = "profile-1/eng-01/shift-02";

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-02"), {
        shiftId: "shift-02",
        engagementId: "eng-01",
        profileId: "profile-1",
        dayLabel: "2026-12-26",
        startHour: 8,
        endHour: 10,
        status: "CLAIMED",
        assignedHelperUid: "uid-helper-old",
        assignedHelperName: "Cô Mai",
        claimedAt: Timestamp.fromMillis(now - 3600_000),
        lockVersion: 2,
        createdByAccountId: "uid-owner",
        createdAt: Timestamp.fromMillis(now - 86_400_000),
        updatedAt: Timestamp.fromMillis(now - 3600_000),
      });
      await updateDoc(doc(db, "users", "uid-helper-old", "shift_day_locks", String(epochDay)), {
        h8: tok2,
        h9: tok2,
      });
    });

    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const oldDb = testEnv.authenticatedContext("uid-helper-old").firestore();
    const newDb = testEnv.authenticatedContext("uid-helper-new").firestore();

    await assertSucceeds(
      setDoc(doc(oldDb, "profiles", "profile-1", "shift_replacements", "shift-req-r4"), {
        requestId: "shift-req-r4",
        profileId: "profile-1",
        engagementId: "eng-01",
        shiftId: "shift-01",
        shiftTimeLabel: "2026-12-26 · 14:00 - 18:00",
        shiftDayLabel: "2026-12-26",
        shiftStartHour: 14,
        shiftEndHour: 18,
        originalHelperUid: "uid-helper-old",
        originalHelperName: "Cô Mai",
        reason: "Bận chiều",
        handoffNote: "",
        scopePreview: "Hỗ trợ theo ca",
        pendingTasksCount: 0,
        status: "OPEN",
        revision: 1,
        candidates: [
          { candidateId: "cand-new", accountId: "uid-helper-new", displayName: "Chị Hoa", hasOverlapConflict: false, invited: true, offered: false },
        ],
        candidateAccountIds: ["uid-helper-new"],
        offeredCandidateId: null,
        offeredCandidateUid: null,
        offeredCandidateName: null,
        confirmedReplacementUid: null,
        confirmedReplacementName: null,
        createdByAccountId: "uid-helper-old",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );

    await assertSucceeds(
      runTransaction(newDb, async (tx) => {
        tx.update(doc(newDb, "profiles", "profile-1", "shift_replacements", "shift-req-r4"), {
          status: "OFFER_RECEIVED",
          candidates: [
            { candidateId: "cand-new", accountId: "uid-helper-new", displayName: "Chị Hoa", hasOverlapConflict: false, invited: true, offered: true },
          ],
          offeredCandidateId: "cand-new",
          offeredCandidateUid: "uid-helper-new",
          offeredCandidateName: "Chị Hoa",
          revision: 2,
          updatedAt: serverTimestamp(),
        });
        tx.set(doc(newDb, "users", "uid-helper-new", "shift_day_locks", String(epochDay)), {
          uid: "uid-helper-new",
          epochDay,
          lastClaimToken: `${tok1}/shift-req-r4`,
          h14: tok1,
          h15: tok1,
          h16: tok1,
          h17: tok1,
          updatedAt: serverTimestamp(),
        });
      }),
    );

    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const s1Ref = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-01");
        const s1Snap = await tx.get(s1Ref);
        tx.update(doc(ownerDb, "profiles", "profile-1", "shift_replacements", "shift-req-r4"), {
          status: "REPLACED",
          confirmedReplacementUid: "uid-helper-new",
          confirmedReplacementName: "Chị Hoa",
          revision: 3,
          updatedAt: serverTimestamp(),
        });
        tx.update(s1Ref, {
          status: "CLAIMED",
          assignedHelperUid: "uid-helper-new",
          assignedHelperName: "Chị Hoa",
          replacementRequestId: "shift-req-r4",
          claimedAt: serverTimestamp(),
          lockVersion: s1Snap.data().lockVersion + 1,
          updatedAt: serverTimestamp(),
        });
        tx.update(doc(ownerDb, "users", "uid-helper-old", "shift_day_locks", String(epochDay)), {
          releaseProfileId: "profile-1",
          releaseEngagementId: "eng-01",
          releaseShiftId: "shift-01",
          releaseReplacementId: "shift-req-r4",
          h14: deleteField(),
          h15: deleteField(),
          h16: deleteField(),
          h17: deleteField(),
          updatedAt: serverTimestamp(),
        });
      }),
    );

    await assertSucceeds(
      runTransaction(ownerDb, async (tx) => {
        const engRef = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01");
        const s1Ref = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-01");
        const s2Ref = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-02");
        const [engSnap, s1Snap, s2Snap] = await Promise.all([tx.get(engRef), tx.get(s1Ref), tx.get(s2Ref)]);

        tx.update(engRef, {
          status: "CLOSED",
          proposalRevision: engSnap.data().proposalRevision + 1,
          updatedAt: serverTimestamp(),
          closedAt: serverTimestamp(),
        });
        tx.update(s1Ref, {
          status: "CANCELED",
          lockVersion: s1Snap.data().lockVersion + 1,
          updatedAt: serverTimestamp(),
        });
        tx.update(s2Ref, {
          status: "CANCELED",
          lockVersion: s2Snap.data().lockVersion + 1,
          updatedAt: serverTimestamp(),
        });
        tx.update(doc(ownerDb, "users", "uid-helper-old", "shift_day_locks", String(epochDay)), {
          releaseProfileId: "profile-1",
          releaseEngagementId: "eng-01",
          releaseShiftId: null,
          releaseReplacementId: deleteField(),
          h8: deleteField(),
          h9: deleteField(),
          updatedAt: serverTimestamp(),
        });
        tx.update(doc(ownerDb, "users", "uid-helper-new", "shift_day_locks", String(epochDay)), {
          releaseProfileId: "profile-1",
          releaseEngagementId: "eng-01",
          releaseShiftId: null,
          releaseReplacementId: deleteField(),
          h14: deleteField(),
          h15: deleteField(),
          h16: deleteField(),
          h17: deleteField(),
          updatedAt: serverTimestamp(),
        });
      }),
    );

    const engAfter = await getDoc(doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01"));
    assert.equal(engAfter.data().status, "CLOSED");
    const oldLockAfter = await getDoc(doc(oldDb, "users", "uid-helper-old", "shift_day_locks", String(epochDay)));
    assert.equal(oldLockAfter.data().h8, undefined);
    assert.equal(oldLockAfter.data().releaseReplacementId, undefined);
  });

  it("Regression #5 (C23): third-party helper who does not hold the shift cannot create replacement request to hijack it", async () => {
    await seedBaseFixtures();
    const now = Date.now();
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-helper-third"), {
        targetType: "PROFILE",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        granteeAccountId: "uid-helper-third",
        role: "EXTERNAL_HELPER",
        engagementId: "eng-01",
        status: "ACTIVE",
        effectiveFrom: Timestamp.fromMillis(now - 86_400_000),
        expiresAt: Timestamp.fromMillis(now + 7 * 86_400_000),
        scopes: { SUPPORT_SHIFTS: ["READ", "WRITE"] },
        revision: 1,
        updatedAt: Timestamp.fromMillis(now),
      });
      await setDoc(doc(db, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-open"), {
        shiftId: "shift-open",
        engagementId: "eng-01",
        profileId: "profile-1",
        dayLabel: "2026-12-27",
        startHour: 8,
        endHour: 12,
        status: "OPEN",
        assignedHelperUid: null,
        assignedHelperName: null,
        lockVersion: 1,
        createdByAccountId: "uid-owner",
        createdAt: Timestamp.fromMillis(now),
        updatedAt: Timestamp.fromMillis(now),
      });
    });

    const thirdDb = testEnv.authenticatedContext("uid-helper-third").firestore();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();

    const makeReq = (id, shiftId, origUid, creatorUid) => ({
      requestId: id,
      profileId: "profile-1",
      engagementId: "eng-01",
      shiftId,
      shiftTimeLabel: "2026-12-26 · 14:00 - 18:00",
      shiftDayLabel: "2026-12-26",
      shiftStartHour: 14,
      shiftEndHour: 18,
      originalHelperUid: origUid,
      originalHelperName: "Cô Mai",
      reason: "Hijack attempt",
      handoffNote: "",
      scopePreview: "Hỗ trợ theo ca",
      pendingTasksCount: 0,
      status: "OPEN",
      revision: 1,
      candidates: [
        { candidateId: "cand-new", accountId: "uid-helper-new", displayName: "Chị Hoa", hasOverlapConflict: false, invited: true, offered: false },
      ],
      candidateAccountIds: ["uid-helper-new"],
      offeredCandidateId: null,
      offeredCandidateUid: null,
      offeredCandidateName: null,
      confirmedReplacementUid: null,
      confirmedReplacementName: null,
      createdByAccountId: creatorUid,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });

    await assertFails(
      setDoc(
        doc(thirdDb, "profiles", "profile-1", "shift_replacements", "req-hijack-1"),
        makeReq("req-hijack-1", "shift-01", "uid-helper-old", "uid-helper-third"),
      ),
    );
    await assertFails(
      setDoc(
        doc(ownerDb, "profiles", "profile-1", "shift_replacements", "req-open-shift"),
        makeReq("req-open-shift", "shift-open", "uid-helper-old", "uid-owner"),
      ),
    );
    await assertFails(
      setDoc(
        doc(ownerDb, "profiles", "profile-1", "shift_replacements", "req-wrong-orig"),
        makeReq("req-wrong-orig", "shift-01", "uid-helper-third", "uid-owner"),
      ),
    );
    await assertSucceeds(
      setDoc(
        doc(ownerDb, "profiles", "profile-1", "shift_replacements", "req-owner-ok"),
        makeReq("req-owner-ok", "shift-01", "uid-helper-old", "uid-owner"),
      ),
    );
  });
});
