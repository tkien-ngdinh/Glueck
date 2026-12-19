/**
 * C10 Firestore Rules & Atomic Shift Claim/Lock Transaction tests (#109).
 *
 * Verifies:
 * 1. Support engagement creation, optimistic proposalRevision (+1), C02 engagement isolation,
 *    and immutable CLOSED state.
 * 2. Atomic shift claim/lock via concurrent Firestore transactions (only one winner; loser
 *    rejected; direct overwrite of CLAIMED shift denied by rules).
 * 3. Shift cancellation guard (owner / claimant / atomic engagement close only).
 * 4. Append-only community & coordination support_events board enforcing C02 permissions.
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
  deleteDoc,
  doc,
  getDoc,
  runTransaction,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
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
    // View-only user: READ only on SUPPORT_SHIFTS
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
  it("enforces C02 engagement isolation, optimistic proposalRevision, and immutable CLOSED state", async () => {
    await seedC10Fixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();
    const viewOnlyDb = testEnv.authenticatedContext("uid-viewonly").firestore();
    const outsiderDb = testEnv.authenticatedContext("uid-outsider").firestore();

    const eng1Ref = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01");
    const eng2Ref = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-02");

    // VIEW_ONLY cannot create engagement
    await assertFails(
      setDoc(doc(viewOnlyDb, "profiles", "profile-1", "engagements", "eng-01"), {
        engagementId: "eng-01",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-viewonly",
        helperName: "Cô Mai",
        scopeSummary: "SUPPORT_SHIFTS",
        periodLabel: "20/12 - 27/12/2026",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );

    // Owner creates eng-01 and eng-02
    for (const [id, ref] of [
      ["eng-01", eng1Ref],
      ["eng-02", eng2Ref],
    ]) {
      await assertSucceeds(
        setDoc(ref, {
          engagementId: id,
          profileId: "profile-1",
          ownerAccountId: "uid-owner",
          createdByAccountId: "uid-owner",
          helperName: "Cô Mai",
          scopeSummary: "MEDICATION · CARE_TASKS_HANDOFF",
          periodLabel: "20/12 - 27/12/2026",
          status: "PROPOSED",
          proposalRevision: 1,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          closedAt: null,
        }),
      );
    }

    // C02 isolation: Helper A reads eng-01, denied on eng-02; outsider denied on both
    await assertSucceeds(getDoc(doc(helperADb, "profiles", "profile-1", "engagements", "eng-01")));
    await assertFails(getDoc(doc(helperADb, "profiles", "profile-1", "engagements", "eng-02")));
    await assertFails(getDoc(doc(outsiderDb, "profiles", "profile-1", "engagements", "eng-01")));
    await assertSucceeds(getDoc(doc(viewOnlyDb, "profiles", "profile-1", "engagements", "eng-01")));

    // Skipping proposalRevision (1 -> 3) must fail
    await assertFails(
      updateDoc(eng1Ref, {
        status: "ACTIVE",
        proposalRevision: 3,
        updatedAt: serverTimestamp(),
      }),
    );

    // Valid optimistic update (1 -> 2) succeeds
    await assertSucceeds(
      updateDoc(eng1Ref, {
        status: "ACTIVE",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // Closing without closedAt == request.time fails; valid close (2 -> 3) succeeds
    await assertFails(
      updateDoc(eng1Ref, {
        status: "CLOSED",
        proposalRevision: 3,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertSucceeds(
      updateDoc(eng1Ref, {
        status: "CLOSED",
        proposalRevision: 3,
        updatedAt: serverTimestamp(),
        closedAt: serverTimestamp(),
      }),
    );

    // Once CLOSED, engagement cannot be reopened or deleted, and new shifts cannot be created
    await assertFails(
      updateDoc(eng1Ref, {
        status: "ACTIVE",
        proposalRevision: 4,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(deleteDoc(eng1Ref));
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

  it("enforces atomic shift claim/lock: concurrent transactions allow only one winner and block hijacking", async () => {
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
        helperName: "Nhóm hỗ trợ",
        scopeSummary: "SUPPORT_SHIFTS",
        periodLabel: "20/12 - 27/12/2026",
        status: "ACTIVE",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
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

    // Spoofing another UID during claim must fail
    await assertFails(
      updateDoc(doc(helperADb, ...shiftPath), {
        status: "CLAIMED",
        assignedHelperUid: "uid-helper-b",
        assignedHelperName: "Spoofed",
        claimedAt: serverTimestamp(),
        lockVersion: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // Two helpers race to claim the exact same shift simultaneously via Firestore transactions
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

    // Loser cannot hijack or cancel the winner's claimed shift directly
    const loserDb = losers[0].uid === "uid-helper-a" ? helperADb : helperBDb;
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
      proposalRevision: 2,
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

  it("enforces append-only C10 support_events with C02 scope and engagement isolation", async () => {
    await seedC10Fixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();
    const viewOnlyDb = testEnv.authenticatedContext("uid-viewonly").firestore();
    const outsiderDb = testEnv.authenticatedContext("uid-outsider").firestore();

    // Helper A can post an event for eng-01, NOT for eng-02 and NOT unscoped (engagementId: null)
    const ev1Ref = doc(helperADb, "profiles", "profile-1", "support_events", "ev-01");
    await assertSucceeds(
      setDoc(ev1Ref, {
        eventId: "ev-01",
        profileId: "profile-1",
        engagementId: "eng-01",
        eventType: "SHIFT_CLAIMED",
        title: "Cô Mai đã nhận ca chiều 14:00 - 18:00",
        detail: "Khóa ca thành công trên lịch ngày 2026-12-20.",
        actorAccountId: "uid-helper-a",
        actorName: "Cô Mai",
        createdAt: serverTimestamp(),
      }),
    );
    await assertFails(
      setDoc(doc(helperADb, "profiles", "profile-1", "support_events", "ev-wrong-eng"), {
        eventId: "ev-wrong-eng",
        profileId: "profile-1",
        engagementId: "eng-02",
        eventType: "COMMUNITY_NOTE",
        title: "Cross-engagement write",
        detail: "Should be blocked",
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
        detail: "Should be blocked",
        actorAccountId: "uid-helper-a",
        actorName: "Cô Mai",
        createdAt: serverTimestamp(),
      }),
    );

    // Owner, Helper A, and VIEW_ONLY can read ev-01; outsider denied
    await assertSucceeds(getDoc(doc(ownerDb, "profiles", "profile-1", "support_events", "ev-01")));
    await assertSucceeds(getDoc(doc(viewOnlyDb, "profiles", "profile-1", "support_events", "ev-01")));
    await assertFails(getDoc(doc(outsiderDb, "profiles", "profile-1", "support_events", "ev-01")));

    // Append-only: nobody (not even owner) can mutate or delete an event
    await assertFails(
      updateDoc(doc(ownerDb, "profiles", "profile-1", "support_events", "ev-01"), {
        title: "Tampered event",
      }),
    );
    await assertFails(deleteDoc(doc(ownerDb, "profiles", "profile-1", "support_events", "ev-01")));
  });
});
