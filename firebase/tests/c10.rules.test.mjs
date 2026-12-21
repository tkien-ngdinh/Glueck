/**
 * C10 Firestore Rules & Atomic Shift Claim/Lock Transaction tests (#109).
 *
 * Verifies:
 * 1. Two-party engagement confirmation (PROPOSED only on create, proposer cannot self-approve,
 *    counterparty accepts without altering terms), optimistic proposalRevision (+1),
 *    C02 engagement isolation, and immutable CLOSED state.
 * 2. Atomic shift claim/lock via concurrent Firestore transactions (only one winner; loser
 *    rejected; direct overwrite denied) + private users/{uid}/shift_claims pairing.
 * 3. Shift cancellation guard (owner / claimant / atomic engagement close only).
 * 4. Append-only C10 support_events enforcing strict C02 isolation on BOTH `get` and `list`
 *    (unfiltered list and cross-engagement list are denied for EXTERNAL_HELPER; filtered own
 *    engagement list succeeds).
 */

import * as assert from "node:assert/strict";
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
  deleteDoc,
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

const __dirname = dirname(fileURLToPath(import.meta.url));
const RULES_PATH = resolve(__dirname, "../firestore.rules");

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: process.env.FIREBASE_TEST_PROJECT_ID ?? "glueck-app-60a0d",
    firestore: {
      rules: readFileSync(RULES_PATH, "utf8"),
      host: (process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080").split(":")[0],
      port: Number((process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080").split(":")[1]),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  await testEnv.cleanup();
});

async function seedC10Fixtures() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const now = Date.now();
    await setDoc(doc(db, "profiles", "profile-1"), {
      ownerAccountId: "uid-owner",
      displayName: "Bà Nội",
      updatedAt: Timestamp.now(),
    });
    // Helper A: EXTERNAL_HELPER bound strictly to eng-01
    await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-helper-a"), {
      targetType: "PROFILE",
      profileId: "profile-1",
      ownerAccountId: "uid-owner",
      granteeAccountId: "uid-helper-a",
      role: "EXTERNAL_HELPER",
      engagementId: "eng-01",
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(now - 60_000),
      expiresAt: Timestamp.fromMillis(now + 86_400_000),
      scopes: { SUPPORT_SHIFTS: ["READ", "WRITE"], CARE_TASKS_HANDOFF: ["READ", "WRITE"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });
    // Helper B: EXTERNAL_HELPER also bound to eng-01 (competing for the same shift)
    await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-helper-b"), {
      targetType: "PROFILE",
      profileId: "profile-1",
      ownerAccountId: "uid-owner",
      granteeAccountId: "uid-helper-b",
      role: "EXTERNAL_HELPER",
      engagementId: "eng-01",
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(now - 60_000),
      expiresAt: Timestamp.fromMillis(now + 86_400_000),
      scopes: { SUPPORT_SHIFTS: ["READ", "WRITE"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });
    // View-only user: unscoped READ on SUPPORT_SHIFTS & CARE_TASKS_HANDOFF
    await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-viewonly"), {
      targetType: "PROFILE",
      profileId: "profile-1",
      ownerAccountId: "uid-owner",
      granteeAccountId: "uid-viewonly",
      role: "VIEW_ONLY",
      engagementId: null,
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(now - 60_000),
      expiresAt: Timestamp.fromMillis(now + 86_400_000),
      scopes: { SUPPORT_SHIFTS: ["READ"], CARE_TASKS_HANDOFF: ["READ"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });
  });
}

describe("C10 Support Engagements, Atomic Shift Lock & Community Events (#109)", () => {
  it("enforces two-party confirmation (blocks create-ACTIVE & self-approve), C02 isolation, revisioning, and immutable CLOSED state", async () => {
    await seedC10Fixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();
    const viewOnlyDb = testEnv.authenticatedContext("uid-viewonly").firestore();
    const outsiderDb = testEnv.authenticatedContext("uid-outsider").firestore();

    const eng1OwnerRef = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01");
    const eng1HelperRef = doc(helperADb, "profiles", "profile-1", "engagements", "eng-01");
    const eng2OwnerRef = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-02");

    // VIEW_ONLY cannot create engagement
    await assertFails(
      setDoc(doc(viewOnlyDb, "profiles", "profile-1", "engagements", "eng-01"), {
        engagementId: "eng-01",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-viewonly",
        lastProposedByAccountId: "uid-viewonly",
        acceptedByAccountId: null,
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ theo ca",
        periodLabel: "20/12 - 27/12/2026",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      }),
    );

    // Helper A CANNOT create engagement directly in ACTIVE state
    await assertFails(
      setDoc(eng1HelperRef, {
        engagementId: "eng-01",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-helper-a",
        lastProposedByAccountId: "uid-helper-a",
        acceptedByAccountId: "uid-helper-a",
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ theo ca",
        periodLabel: "20/12 - 27/12/2026",
        status: "ACTIVE",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      }),
    );

    // Helper A creates eng-01 in PROPOSED state -> succeeds
    await assertSucceeds(
      setDoc(eng1HelperRef, {
        engagementId: "eng-01",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-helper-a",
        lastProposedByAccountId: "uid-helper-a",
        acceptedByAccountId: null,
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ theo ca chiều",
        periodLabel: "20/12 - 27/12/2026",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      }),
    );

    // Helper A CANNOT self-approve their own PROPOSED engagement
    await assertFails(
      updateDoc(eng1HelperRef, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-helper-a",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // Owner creates eng-02 (PROPOSED) for isolation check
    await assertSucceeds(
      setDoc(eng2OwnerRef, {
        engagementId: "eng-02",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        lastProposedByAccountId: "uid-owner",
        acceptedByAccountId: null,
        helperName: "Chị Lan",
        scopeSummary: "Hỗ trợ sáng",
        periodLabel: "20/12 - 27/12/2026",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      }),
    );

    // C02 isolation: Helper A reads eng-01, denied on eng-02; outsider denied on both
    await assertSucceeds(getDoc(eng1HelperRef));
    await assertFails(getDoc(doc(helperADb, "profiles", "profile-1", "engagements", "eng-02")));
    await assertFails(getDoc(doc(outsiderDb, "profiles", "profile-1", "engagements", "eng-01")));
    await assertSucceeds(getDoc(doc(viewOnlyDb, "profiles", "profile-1", "engagements", "eng-01")));

    // Owner cannot silently change scopeSummary while accepting Helper A's proposal
    await assertFails(
      updateDoc(eng1OwnerRef, {
        status: "ACTIVE",
        scopeSummary: "Tampered scope during accept",
        acceptedByAccountId: "uid-owner",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // Skipping proposalRevision (1 -> 3) must fail
    await assertFails(
      updateDoc(eng1OwnerRef, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-owner",
        proposalRevision: 3,
        updatedAt: serverTimestamp(),
      }),
    );

    // Counterparty (Owner) accepts Helper A's proposal (rev 1 -> 2) -> succeeds
    await assertSucceeds(
      updateDoc(eng1OwnerRef, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-owner",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // Owner counter-proposes (rev 2 -> 3) -> Owner cannot self-approve -> Helper A accepts (rev 3 -> 4)
    await assertSucceeds(
      updateDoc(eng1OwnerRef, {
        status: "PROPOSED",
        scopeSummary: "Hỗ trợ theo ca chiều và bàn giao",
        lastProposedByAccountId: "uid-owner",
        acceptedByAccountId: null,
        proposalRevision: 3,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(
      updateDoc(eng1OwnerRef, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-owner",
        proposalRevision: 4,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertSucceeds(
      updateDoc(eng1HelperRef, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-helper-a",
        proposalRevision: 4,
        updatedAt: serverTimestamp(),
      }),
    );

    // Closing without closedAt == request.time fails; valid close (rev 4 -> 5) succeeds
    await assertFails(
      updateDoc(eng1OwnerRef, {
        status: "CLOSED",
        proposalRevision: 5,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertSucceeds(
      updateDoc(eng1OwnerRef, {
        status: "CLOSED",
        proposalRevision: 5,
        updatedAt: serverTimestamp(),
        closedAt: serverTimestamp(),
      }),
    );

    // Once CLOSED, engagement cannot be reopened or deleted, and new shifts cannot be created
    await assertFails(
      updateDoc(eng1OwnerRef, {
        status: "PROPOSED",
        lastProposedByAccountId: "uid-owner",
        acceptedByAccountId: null,
        proposalRevision: 6,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(deleteDoc(eng1OwnerRef));
    await assertFails(
      setDoc(doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-late"), {
        shiftId: "shift-late",
        engagementId: "eng-01",
        profileId: "profile-1",
        dayLabel: "2026-12-21",
        startHour: 8,
        endHour: 12,
        status: "OPEN",
        assignedHelperUid: null,
        assignedHelperName: null,
        claimedAt: null,
        lockVersion: 1,
        createdByAccountId: "uid-owner",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );
  });

  it("enforces atomic shift claim/lock with paired personal shift_claims index and blocks hijacking", async () => {
    await seedC10Fixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();
    const helperBDb = testEnv.authenticatedContext("uid-helper-b").firestore();

    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01"), {
        engagementId: "eng-01",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        lastProposedByAccountId: "uid-owner",
        acceptedByAccountId: null,
        helperName: "Nhóm hỗ trợ",
        scopeSummary: "Hỗ trợ theo ca",
        periodLabel: "20/12 - 27/12/2026",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      }),
    );
    await assertSucceeds(
      updateDoc(doc(helperADb, "profiles", "profile-1", "engagements", "eng-01"), {
        status: "ACTIVE",
        acceptedByAccountId: "uid-helper-a",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    const shiftPath = ["profiles", "profile-1", "engagements", "eng-01", "shifts", "shift-01"];
    await assertSucceeds(
      setDoc(doc(ownerDb, ...shiftPath), {
        shiftId: "shift-01",
        engagementId: "eng-01",
        profileId: "profile-1",
        dayLabel: "2026-12-20",
        startHour: 14,
        endHour: 18,
        status: "OPEN",
        assignedHelperUid: null,
        assignedHelperName: null,
        claimedAt: null,
        lockVersion: 1,
        createdByAccountId: "uid-owner",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );

    // Creating a fake users/{uid}/shift_claims without claiming the shift in the same commit must fail
    await assertFails(
      setDoc(doc(helperADb, "users", "uid-helper-a", "shift_claims", "profile-1__eng-01__shift-01"), {
        claimId: "profile-1__eng-01__shift-01",
        profileId: "profile-1",
        engagementId: "eng-01",
        shiftId: "shift-01",
        dayLabel: "2026-12-20",
        startHour: 14,
        endHour: 18,
        startEpochHour: 499382,
        endEpochHour: 499386,
        status: "ACTIVE",
        updatedAt: serverTimestamp(),
      }),
    );

    // Two helpers race to claim the exact same shift simultaneously via Firestore transactions
    // writing BOTH the shift lock AND their private users/{uid}/shift_claims index atomically.
    const attemptClaim = async (db, uid, name) => {
      try {
        await runTransaction(db, async (tx) => {
          const ref = doc(db, ...shiftPath);
          const snap = await tx.get(ref);
          if (!snap.exists() || snap.data().status !== "OPEN") {
            throw new Error("SHIFT_ALREADY_CLAIMED");
          }
          tx.update(ref, {
            status: "CLAIMED",
            assignedHelperUid: uid,
            assignedHelperName: name,
            claimedAt: serverTimestamp(),
            lockVersion: snap.data().lockVersion + 1,
            updatedAt: serverTimestamp(),
          });
          const claimId = "profile-1__eng-01__shift-01";
          tx.set(doc(db, "users", uid, "shift_claims", claimId), {
            claimId,
            profileId: "profile-1",
            engagementId: "eng-01",
            shiftId: "shift-01",
            dayLabel: "2026-12-20",
            startHour: 14,
            endHour: 18,
            startEpochHour: 499382,
            endEpochHour: 499386,
            status: "ACTIVE",
            updatedAt: serverTimestamp(),
          });
        });
        return { ok: true, uid };
      } catch (err) {
        return { ok: false, uid, reason: err.message };
      }
    };

    const [resA, resB] = await Promise.all([
      attemptClaim(helperADb, "uid-helper-a", "Cô Mai"),
      attemptClaim(helperBDb, "uid-helper-b", "Chị Hoa"),
    ]);

    const winners = [resA, resB].filter((r) => r.ok);
    const losers = [resA, resB].filter((r) => !r.ok);
    assert.equal(winners.length, 1, "Exactly one helper must win the atomic shift lock");
    assert.equal(losers.length, 1, "Second helper must be rejected cleanly");

    const finalSnap = await getDoc(doc(ownerDb, ...shiftPath));
    assert.equal(finalSnap.data().status, "CLAIMED");
    assert.equal(finalSnap.data().assignedHelperUid, winners[0].uid);
    assert.equal(finalSnap.data().lockVersion, 2);

    // Winner's shift_claims is strictly private (owner & loser cannot read it)
    const winnerClaimPath = ["users", winners[0].uid, "shift_claims", "profile-1__eng-01__shift-01"];
    const winnerDb = winners[0].uid === "uid-helper-a" ? helperADb : helperBDb;
    const loserDb = losers[0].uid === "uid-helper-a" ? helperADb : helperBDb;
    await assertSucceeds(getDoc(doc(winnerDb, ...winnerClaimPath)));
    await assertFails(getDoc(doc(ownerDb, ...winnerClaimPath)));
    await assertFails(getDoc(doc(loserDb, ...winnerClaimPath)));

    // Loser cannot hijack or cancel the winner's claimed shift directly
    await assertFails(
      updateDoc(doc(loserDb, ...shiftPath), {
        status: "CLAIMED",
        assignedHelperUid: losers[0].uid,
        assignedHelperName: "Hijacker",
        claimedAt: serverTimestamp(),
        lockVersion: 3,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(
      updateDoc(doc(loserDb, ...shiftPath), {
        status: "CANCELED",
        lockVersion: 3,
        updatedAt: serverTimestamp(),
      }),
    );

    // Atomic batch close engagement + cancel shift succeeds for owner
    const batch = writeBatch(ownerDb);
    batch.update(doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01"), {
      status: "CLOSED",
      proposalRevision: 3,
      updatedAt: serverTimestamp(),
      closedAt: serverTimestamp(),
    });
    batch.update(doc(ownerDb, ...shiftPath), {
      status: "CANCELED",
      lockVersion: 3,
      updatedAt: serverTimestamp(),
    });
    await assertSucceeds(batch.commit());
  });

  it("enforces append-only C10 support_events on BOTH get and list (blocks unfiltered & cross-engagement list for helper)", async () => {
    await seedC10Fixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();
    const viewOnlyDb = testEnv.authenticatedContext("uid-viewonly").firestore();
    const outsiderDb = testEnv.authenticatedContext("uid-outsider").firestore();

    // Seed events in eng-01, eng-02, and shared (engagementId: null)
    await assertSucceeds(
      setDoc(doc(helperADb, "profiles", "profile-1", "support_events", "ev-e1"), {
        eventId: "ev-e1",
        profileId: "profile-1",
        engagementId: "eng-01",
        eventType: "SHIFT_CLAIMED",
        title: "Cô Mai đã nhận ca chiều 14:00 - 18:00",
        detail: "Khóa ca thành công.",
        actorAccountId: "uid-helper-a",
        actorName: "Cô Mai",
        createdAt: serverTimestamp(),
      }),
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", "profile-1", "support_events", "ev-e2"), {
        eventId: "ev-e2",
        profileId: "profile-1",
        engagementId: "eng-02",
        eventType: "COMMUNITY_NOTE",
        title: "Sự kiện riêng đợt 2",
        detail: "Không được lộ sang helper đợt 1.",
        actorAccountId: "uid-owner",
        actorName: "Chủ hồ sơ",
        createdAt: serverTimestamp(),
      }),
    );
    await assertSucceeds(
      setDoc(doc(ownerDb, "profiles", "profile-1", "support_events", "ev-shared"), {
        eventId: "ev-shared",
        profileId: "profile-1",
        engagementId: null,
        eventType: "COMMUNITY_NOTE",
        title: "Thông báo chung gia đình",
        detail: "Ghi chú không gắn đợt cụ thể.",
        actorAccountId: "uid-owner",
        actorName: "Chủ hồ sơ",
        createdAt: serverTimestamp(),
      }),
    );

    // Helper A cannot create events in eng-02, unscoped (null), or missing engagementId key
    await assertFails(
      setDoc(doc(helperADb, "profiles", "profile-1", "support_events", "ev-wrong-eng"), {
        eventId: "ev-wrong-eng",
        profileId: "profile-1",
        engagementId: "eng-02",
        eventType: "COMMUNITY_NOTE",
        title: "Cross-engagement write",
        detail: "Blocked",
        actorAccountId: "uid-helper-a",
        actorName: "Cô Mai",
        createdAt: serverTimestamp(),
      }),
    );
    await assertFails(
      setDoc(doc(helperADb, "profiles", "profile-1", "support_events", "ev-unscoped"), {
        eventId: "ev-unscoped",
        profileId: "profile-1",
        engagementId: null,
        eventType: "COMMUNITY_NOTE",
        title: "Helper unscoped write",
        detail: "Blocked",
        actorAccountId: "uid-helper-a",
        actorName: "Cô Mai",
        createdAt: serverTimestamp(),
      }),
    );

    // Direct get checks
    await assertSucceeds(getDoc(doc(helperADb, "profiles", "profile-1", "support_events", "ev-e1")));
    await assertFails(getDoc(doc(helperADb, "profiles", "profile-1", "support_events", "ev-e2")));
    await assertFails(getDoc(doc(outsiderDb, "profiles", "profile-1", "support_events", "ev-e1")));

    // CRITICAL LIST CHECKS (Review #1):
    const helperCol = collection(helperADb, "profiles", "profile-1", "support_events");
    // 1. Unfiltered list by Helper A MUST FAIL (cannot read eng-02)
    await assertFails(getDocs(helperCol));
    // 2. Filtered list for eng-02 by Helper A MUST FAIL
    await assertFails(getDocs(query(helperCol, where("engagementId", "==", "eng-02"))));
    // 3. Filtered list for own eng-01 by Helper A SUCCEEDS and returns ONLY eng-01
    const e1Snap = await assertSucceeds(getDocs(query(helperCol, where("engagementId", "==", "eng-01"))));
    assert.deepEqual(
      e1Snap.docs.map((d) => d.id),
      ["ev-e1"],
    );
    // 4. Owner and unscoped VIEW_ONLY can list all events
    const ownerAll = await assertSucceeds(
      getDocs(collection(ownerDb, "profiles", "profile-1", "support_events")),
    );
    assert.equal(ownerAll.docs.length, 3);
    const viewOnlyAll = await assertSucceeds(
      getDocs(collection(viewOnlyDb, "profiles", "profile-1", "support_events")),
    );
    assert.equal(viewOnlyAll.docs.length, 3);
    // 5. Outsider list fails
    await assertFails(getDocs(collection(outsiderDb, "profiles", "profile-1", "support_events")));

    // Append-only: nobody can mutate or delete an event
    await assertFails(
      updateDoc(doc(ownerDb, "profiles", "profile-1", "support_events", "ev-e1"), {
        title: "Tampered event",
      }),
    );
    await assertFails(deleteDoc(doc(ownerDb, "profiles", "profile-1", "support_events", "ev-e1")));
  });
});
