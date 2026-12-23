/**
 * C10 Firestore Rules & Atomic Per-User/Per-Day Shift Lock Transaction tests (#109, C10-T07).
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

const __dirname = dirname(fileURLToPath(import.meta.url));
const RULES_PATH = resolve(__dirname, "../firestore.rules");

let testEnv;

function epochDayUtc(isoDate) {
  const [y, m, d] = isoDate.split("-").map(Number);
  return Math.floor(Date.UTC(y, m - 1, d) / 86_400_000);
}

function daySlicesForShift(dayLabel, startHour, endHour) {
  const d0 = epochDayUtc(dayLabel);
  const overnight = endHour <= startHour;
  const d0End = overnight ? 24 : endHour;
  const h0 = [];
  for (let h = startHour; h < d0End; h += 1) h0.push(`h${h}`);
  const slices = [{ epochDay: d0, keys: h0 }];
  if (overnight && endHour > 0) {
    const h1 = [];
    for (let h = 0; h < endHour; h += 1) h1.push(`h${h}`);
    slices.push({ epochDay: d0 + 1, keys: h1 });
  }
  return slices;
}

async function atomicClaimShift(db, uid, helperName, profileId, engagementId, shiftId) {
  const shiftRef = doc(db, "profiles", profileId, "engagements", engagementId, "shifts", shiftId);
  const tok = `${profileId}/${engagementId}/${shiftId}`;
  await runTransaction(db, async (tx) => {
    const shiftSnap = await tx.get(shiftRef);
    if (!shiftSnap.exists() || shiftSnap.data().status !== "OPEN") {
      throw new Error("SHIFT_ALREADY_CLAIMED");
    }
    const { dayLabel, startHour, endHour, lockVersion } = shiftSnap.data();
    const slices = daySlicesForShift(dayLabel, startHour, endHour);

    // Read all needed per-day lock docs INSIDE the transaction before any write
    const lockEntries = [];
    for (const slice of slices) {
      const lockRef = doc(db, "users", uid, "shift_day_locks", String(slice.epochDay));
      const lockSnap = await tx.get(lockRef);
      if (lockSnap.exists()) {
        const data = lockSnap.data();
        for (const k of slice.keys) {
          if (data[k]) {
            throw new Error("SHIFT_TIME_OVERLAP");
          }
        }
      }
      lockEntries.push({ slice, lockRef, exists: lockSnap.exists() });
    }

    tx.update(shiftRef, {
      status: "CLAIMED",
      assignedHelperUid: uid,
      assignedHelperName: helperName,
      claimedAt: serverTimestamp(),
      lockVersion: lockVersion + 1,
      updatedAt: serverTimestamp(),
    });

    for (const { slice, lockRef, exists } of lockEntries) {
      const hourFields = Object.fromEntries(slice.keys.map((k) => [k, tok]));
      if (!exists) {
        tx.set(lockRef, {
          uid,
          epochDay: slice.epochDay,
          lastClaimToken: tok,
          updatedAt: serverTimestamp(),
          ...hourFields,
        });
      } else {
        tx.update(lockRef, {
          lastClaimToken: tok,
          updatedAt: serverTimestamp(),
          ...hourFields,
        });
      }
    }
  });
}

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
    await setDoc(doc(db, "profiles", "profile-2"), {
      ownerAccountId: "uid-owner-2",
      displayName: "Ông Ngoại (Gia đình B)",
      updatedAt: Timestamp.now(),
    });
    // Helper A: EXTERNAL_HELPER bound to eng-01 on profile-1, AND eng-B1 on profile-2 (cross-family!)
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
    await setDoc(doc(db, "profile_grants", "PROFILE__profile-2__uid-helper-a"), {
      targetType: "PROFILE",
      profileId: "profile-2",
      ownerAccountId: "uid-owner-2",
      granteeAccountId: "uid-helper-a",
      role: "EXTERNAL_HELPER",
      engagementId: "eng-B1",
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(now - 60_000),
      expiresAt: Timestamp.fromMillis(now + 86_400_000),
      scopes: { SUPPORT_SHIFTS: ["READ", "WRITE"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });
    // Helper B: competing EXTERNAL_HELPER on eng-01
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
    // Family Caregiver (OWNER_SIDE, unscoped grant on profile-1)
    await setDoc(doc(db, "profile_grants", "PROFILE__profile-1__uid-family"), {
      targetType: "PROFILE",
      profileId: "profile-1",
      ownerAccountId: "uid-owner",
      granteeAccountId: "uid-family",
      role: "FAMILY_CAREGIVER",
      engagementId: null,
      status: "ACTIVE",
      effectiveFrom: Timestamp.fromMillis(now - 60_000),
      expiresAt: Timestamp.fromMillis(now + 86_400_000),
      scopes: { SUPPORT_SHIFTS: ["READ", "WRITE"], CARE_TASKS_HANDOFF: ["READ", "WRITE"] },
      revision: 1,
      updatedAt: Timestamp.now(),
    });
    // View-only user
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

describe("C10 Support Engagements, Per-Day Shift Locks (C10-T07) & Community Events (#109)", () => {
  it("enforces OWNER_SIDE vs HELPER_SIDE confirmation, blocks FAMILY_CAREGIVER approving OWNER, and keeps ACTIVE scope intact on re-proposal", async () => {
    await seedC10Fixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const familyDb = testEnv.authenticatedContext("uid-family").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();

    const engOwnerRef = doc(ownerDb, "profiles", "profile-1", "engagements", "eng-01");
    const engFamilyRef = doc(familyDb, "profiles", "profile-1", "engagements", "eng-01");
    const engHelperRef = doc(helperADb, "profiles", "profile-1", "engagements", "eng-01");

    // Owner creates PROPOSED engagement (OWNER_SIDE)
    await assertSucceeds(
      setDoc(engOwnerRef, {
        engagementId: "eng-01",
        profileId: "profile-1",
        ownerAccountId: "uid-owner",
        createdByAccountId: "uid-owner",
        lastProposedByAccountId: "uid-owner",
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: null,
        pendingScopeSummary: null,
        helperName: "Cô Mai",
        scopeSummary: "Hỗ trợ ca chiều",
        periodLabel: "20/12 - 27/12/2026",
        status: "PROPOSED",
        proposalRevision: 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
        closedAt: null,
      }),
    );

    // Owner cannot self-approve; FAMILY_CAREGIVER (same OWNER_SIDE) ALSO cannot approve Owner's proposal!
    await assertFails(
      updateDoc(engOwnerRef, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-owner",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(
      updateDoc(engFamilyRef, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-family",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // EXTERNAL_HELPER (HELPER_SIDE) approves -> ACTIVE (rev 2)
    await assertSucceeds(
      updateDoc(engHelperRef, {
        status: "ACTIVE",
        acceptedByAccountId: "uid-helper-a",
        proposalRevision: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // Re-proposal on ACTIVE engagement MUST NOT overwrite active scopeSummary directly
    await assertFails(
      updateDoc(engOwnerRef, {
        status: "PROPOSED",
        scopeSummary: "Overwrite active scope directly",
        lastProposedByAccountId: "uid-owner",
        lastProposedSide: "OWNER_SIDE",
        acceptedByAccountId: null,
        proposalRevision: 3,
        updatedAt: serverTimestamp(),
      }),
    );

    // Valid re-proposal on ACTIVE keeps status=ACTIVE & scopeSummary intact, stores pendingScopeSummary
    await assertSucceeds(
      updateDoc(engOwnerRef, {
        status: "ACTIVE",
        pendingScopeSummary: "Bổ sung thêm ca sáng T2-T6",
        lastProposedByAccountId: "uid-owner",
        lastProposedSide: "OWNER_SIDE",
        proposalRevision: 3,
        updatedAt: serverTimestamp(),
      }),
    );
    const midSnap = await getDoc(engOwnerRef);
    assert.equal(midSnap.data().status, "ACTIVE");
    assert.equal(midSnap.data().scopeSummary, "Hỗ trợ ca chiều");
    assert.equal(midSnap.data().pendingScopeSummary, "Bổ sung thêm ca sáng T2-T6");

    // FAMILY_CAREGIVER still cannot approve Owner's pending amendment
    await assertFails(
      updateDoc(engFamilyRef, {
        status: "ACTIVE",
        scopeSummary: "Bổ sung thêm ca sáng T2-T6",
        pendingScopeSummary: null,
        acceptedByAccountId: "uid-family",
        proposalRevision: 4,
        updatedAt: serverTimestamp(),
      }),
    );

    // Helper accepts pending amendment -> scopeSummary swaps atomically, pendingScopeSummary cleared
    await assertSucceeds(
      updateDoc(engHelperRef, {
        status: "ACTIVE",
        scopeSummary: "Bổ sung thêm ca sáng T2-T6",
        pendingScopeSummary: null,
        acceptedByAccountId: "uid-helper-a",
        proposalRevision: 4,
        updatedAt: serverTimestamp(),
      }),
    );
    const finalSnap = await getDoc(engOwnerRef);
    assert.equal(finalSnap.data().scopeSummary, "Bổ sung thêm ca sáng T2-T6");
    assert.equal(finalSnap.data().pendingScopeSummary, null);
  });

  it("enforces C10-T07 per-day lock: blocks concurrent cross-engagement & cross-family overnight double-claims, bypasses, and self-clears", async () => {
    await seedC10Fixtures();
    const owner1Db = testEnv.authenticatedContext("uid-owner").firestore();
    const owner2Db = testEnv.authenticatedContext("uid-owner-2").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();

    // Create ACTIVE eng-01 (profile-1) and ACTIVE eng-B1 (profile-2)
    for (const [oDb, oUid, pId, eId] of [
      [owner1Db, "uid-owner", "profile-1", "eng-01"],
      [owner2Db, "uid-owner-2", "profile-2", "eng-B1"],
    ]) {
      await assertSucceeds(
        setDoc(doc(oDb, "profiles", pId, "engagements", eId), {
          engagementId: eId,
          profileId: pId,
          ownerAccountId: oUid,
          createdByAccountId: oUid,
          lastProposedByAccountId: oUid,
          lastProposedSide: "OWNER_SIDE",
          acceptedByAccountId: null,
          pendingScopeSummary: null,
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
      await assertSucceeds(
        updateDoc(doc(helperADb, "profiles", pId, "engagements", eId), {
          status: "ACTIVE",
          acceptedByAccountId: "uid-helper-a",
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        }),
      );
    }

    // Seed overlapping shifts across TWO DIFFERENT FAMILIES/ENGAGEMENTS:
    // Same-day overlap: 14-18 (profile-1/eng-01) vs 15-19 (profile-2/eng-B1) on 2026-12-20
    await assertSucceeds(
      setDoc(doc(owner1Db, "profiles", "profile-1", "engagements", "eng-01", "shifts", "s-14-18"), {
        shiftId: "s-14-18",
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
    await assertSucceeds(
      setDoc(doc(owner2Db, "profiles", "profile-2", "engagements", "eng-B1", "shifts", "s-15-19"), {
        shiftId: "s-15-19",
        engagementId: "eng-B1",
        profileId: "profile-2",
        dayLabel: "2026-12-20",
        startHour: 15,
        endHour: 19,
        status: "OPEN",
        assignedHelperUid: null,
        assignedHelperName: null,
        claimedAt: null,
        lockVersion: 1,
        createdByAccountId: "uid-owner-2",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );

    // 1. Bypass attempt: direct updateDoc on shift WITHOUT writing shift_day_locks -> MUST FAIL
    await assertFails(
      updateDoc(doc(helperADb, "profiles", "profile-1", "engagements", "eng-01", "shifts", "s-14-18"), {
        status: "CLAIMED",
        assignedHelperUid: "uid-helper-a",
        assignedHelperName: "Cô Mai",
        claimedAt: serverTimestamp(),
        lockVersion: 2,
        updatedAt: serverTimestamp(),
      }),
    );

    // 2. Concurrent two-device race by SAME helper claiming 14-18 (Family A) & 15-19 (Family B) simultaneously
    const [r1, r2] = await Promise.all([
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-1", "eng-01", "s-14-18")
        .then(() => ({ ok: true, id: "s-14-18" }))
        .catch((e) => ({ ok: false, id: "s-14-18", err: e.message })),
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-15-19")
        .then(() => ({ ok: true, id: "s-15-19" }))
        .catch((e) => ({ ok: false, id: "s-15-19", err: e.message })),
    ]);
    assert.equal([r1, r2].filter((r) => r.ok).length, 1, "Only ONE overlapping cross-engagement shift may succeed");
    assert.equal([r1, r2].filter((r) => !r.ok).length, 1, "Second concurrent overlapping shift must fail");

    // 3. Helper CANNOT self-clear active day-lock hours to escape overlap check
    const day20 = String(epochDayUtc("2026-12-20"));
    const winner = r1.ok ? { p: "profile-1", e: "eng-01", s: "s-14-18", k: "h15" } : { p: "profile-2", e: "eng-B1", s: "s-15-19", k: "h15" };
    await assertFails(
      updateDoc(doc(helperADb, "users", "uid-helper-a", "shift_day_locks", day20), {
        [winner.k]: deleteField(),
        releaseProfileId: winner.p,
        releaseEngagementId: winner.e,
        releaseShiftId: winner.s,
        updatedAt: serverTimestamp(),
      }),
    );
    await assertFails(deleteDoc(doc(helperADb, "users", "uid-helper-a", "shift_day_locks", day20)));

    // 4. Privacy check: neither Family A owner nor Family B owner can read helper's day lock
    await assertFails(getDoc(doc(owner1Db, "users", "uid-helper-a", "shift_day_locks", day20)));
    await assertFails(getDoc(doc(owner2Db, "users", "uid-helper-a", "shift_day_locks", day20)));

    // 5. Concurrent overnight cross-family overlap: 22-06 on Dec 20 (Family A) vs 02-06 on Dec 21 (Family B)
    await assertSucceeds(
      setDoc(doc(owner1Db, "profiles", "profile-1", "engagements", "eng-01", "shifts", "s-night-20"), {
        shiftId: "s-night-20",
        engagementId: "eng-01",
        profileId: "profile-1",
        dayLabel: "2026-12-20",
        startHour: 22,
        endHour: 6,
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
    await assertSucceeds(
      setDoc(doc(owner2Db, "profiles", "profile-2", "engagements", "eng-B1", "shifts", "s-early-21"), {
        shiftId: "s-early-21",
        engagementId: "eng-B1",
        profileId: "profile-2",
        dayLabel: "2026-12-21",
        startHour: 2,
        endHour: 6,
        status: "OPEN",
        assignedHelperUid: null,
        assignedHelperName: null,
        claimedAt: null,
        lockVersion: 1,
        createdByAccountId: "uid-owner-2",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );

    const [n1, n2] = await Promise.all([
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-1", "eng-01", "s-night-20")
        .then(() => ({ ok: true }))
        .catch(() => ({ ok: false })),
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-early-21")
        .then(() => ({ ok: true }))
        .catch(() => ({ ok: false })),
    ]);
    assert.equal([n1, n2].filter((r) => r.ok).length, 1, "Overnight cross-day cross-family race must allow only 1 winner");
  });

  it("releases helper's day-locks when owner closes engagement (including 40 shifts) without exposing or touching Family B locks", async () => {
    await seedC10Fixtures();
    const owner1Db = testEnv.authenticatedContext("uid-owner").firestore();
    const owner2Db = testEnv.authenticatedContext("uid-owner-2").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();

    for (const [oDb, oUid, pId, eId] of [
      [owner1Db, "uid-owner", "profile-1", "eng-01"],
      [owner2Db, "uid-owner-2", "profile-2", "eng-B1"],
    ]) {
      await assertSucceeds(
        setDoc(doc(oDb, "profiles", pId, "engagements", eId), {
          engagementId: eId,
          profileId: pId,
          ownerAccountId: oUid,
          createdByAccountId: oUid,
          lastProposedByAccountId: oUid,
          lastProposedSide: "OWNER_SIDE",
          acceptedByAccountId: null,
          pendingScopeSummary: null,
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
      await assertSucceeds(
        updateDoc(doc(helperADb, "profiles", pId, "engagements", eId), {
          status: "ACTIVE",
          acceptedByAccountId: "uid-helper-a",
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        }),
      );
    }

    // Helper A claims 08-10 in Family B (must survive Family A close!)
    await assertSucceeds(
      setDoc(doc(owner2Db, "profiles", "profile-2", "engagements", "eng-B1", "shifts", "s-b-morning"), {
        shiftId: "s-b-morning",
        engagementId: "eng-B1",
        profileId: "profile-2",
        dayLabel: "2026-12-20",
        startHour: 8,
        endHour: 10,
        status: "OPEN",
        assignedHelperUid: null,
        assignedHelperName: null,
        claimedAt: null,
        lockVersion: 1,
        createdByAccountId: "uid-owner-2",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );
    await atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-b-morning");

    // Helper A claims 14-18 in Family A (plus 39 additional OPEN shifts to test 40-shift closure!)
    const familyAShifts = [];
    for (let i = 0; i < 40; i += 1) {
      const sId = `s-a-${i}`;
      familyAShifts.push(sId);
      await assertSucceeds(
        setDoc(doc(owner1Db, "profiles", "profile-1", "engagements", "eng-01", "shifts", sId), {
          shiftId: sId,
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
    }
    await atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-1", "eng-01", "s-a-0");

    // Family B also has an OPEN 14-18 shift that Helper A is currently blocked from claiming
    await assertSucceeds(
      setDoc(doc(owner2Db, "profiles", "profile-2", "engagements", "eng-B1", "shifts", "s-b-afternoon"), {
        shiftId: "s-b-afternoon",
        engagementId: "eng-B1",
        profileId: "profile-2",
        dayLabel: "2026-12-20",
        startHour: 14,
        endHour: 18,
        status: "OPEN",
        assignedHelperUid: null,
        assignedHelperName: null,
        claimedAt: null,
        lockVersion: 1,
        createdByAccountId: "uid-owner-2",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      }),
    );
    await assert.rejects(() =>
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-b-afternoon"),
    );

    const day20 = String(epochDayUtc("2026-12-20"));

    // Owner A CANNOT delete Family B's morning hour h8 while closing Family A's engagement
    const badBatch = writeBatch(owner1Db);
    badBatch.update(doc(owner1Db, "profiles", "profile-1", "engagements", "eng-01"), {
      status: "CLOSED",
      proposalRevision: 3,
      updatedAt: serverTimestamp(),
      closedAt: serverTimestamp(),
    });
    badBatch.update(doc(owner1Db, "users", "uid-helper-a", "shift_day_locks", day20), {
      h8: deleteField(),
      h14: deleteField(),
      releaseProfileId: "profile-1",
      releaseEngagementId: "eng-01",
      releaseShiftId: null,
      updatedAt: serverTimestamp(),
    });
    await assertFails(badBatch.commit());

    // Owner A validly closes eng-01 (all 40 shifts) AND cleans ONLY Family A's h14..h17 locks
    const closeBatch = writeBatch(owner1Db);
    closeBatch.update(doc(owner1Db, "profiles", "profile-1", "engagements", "eng-01"), {
      status: "CLOSED",
      proposalRevision: 3,
      updatedAt: serverTimestamp(),
      closedAt: serverTimestamp(),
    });
    for (let i = 0; i < 40; i += 1) {
      closeBatch.update(doc(owner1Db, "profiles", "profile-1", "engagements", "eng-01", "shifts", `s-a-${i}`), {
        status: "CANCELED",
        lockVersion: i === 0 ? 3 : 2,
        updatedAt: serverTimestamp(),
      });
    }
    closeBatch.update(doc(owner1Db, "users", "uid-helper-a", "shift_day_locks", day20), {
      h14: deleteField(),
      h15: deleteField(),
      h16: deleteField(),
      h17: deleteField(),
      releaseProfileId: "profile-1",
      releaseEngagementId: "eng-01",
      releaseShiftId: null,
      updatedAt: serverTimestamp(),
    });
    await assertSucceeds(closeBatch.commit());

    // Helper A's Family B morning lock (h8, h9) is still intact, AND Helper A can NOW claim Family B's 14-18 shift!
    const lockAfterClose = await getDoc(doc(helperADb, "users", "uid-helper-a", "shift_day_locks", day20));
    assert.equal(lockAfterClose.data().h8, "profile-2/eng-B1/s-b-morning");
    assert.equal(lockAfterClose.data().h14, undefined);
    await assertSucceeds(
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-b-afternoon"),
    );
  });

  it("enforces append-only C10 support_events on BOTH get and list (blocks unfiltered & cross-engagement list for helper)", async () => {
    await seedC10Fixtures();
    const ownerDb = testEnv.authenticatedContext("uid-owner").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();
    const viewOnlyDb = testEnv.authenticatedContext("uid-viewonly").firestore();
    const outsiderDb = testEnv.authenticatedContext("uid-outsider").firestore();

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

    const helperCol = collection(helperADb, "profiles", "profile-1", "support_events");
    await assertFails(getDocs(helperCol));
    await assertFails(getDocs(query(helperCol, where("engagementId", "==", "eng-02"))));
    const e1Snap = await assertSucceeds(getDocs(query(helperCol, where("engagementId", "==", "eng-01"))));
    assert.deepEqual(e1Snap.docs.map((d) => d.id), ["ev-e1"]);

    const viewOnlyAll = await assertSucceeds(getDocs(collection(viewOnlyDb, "profiles", "profile-1", "support_events")));
    assert.equal(viewOnlyAll.docs.length, 2);
    await assertFails(getDocs(collection(outsiderDb, "profiles", "profile-1", "support_events")));
  });

  it("allows standalone overnight shifts (22-6, 23-1, 20-4, 22-2, 0-24), enforces both overlap orders, and cleans 2-day locks on close", async () => {
    await seedC10Fixtures();
    const owner1Db = testEnv.authenticatedContext("uid-owner").firestore();
    const owner2Db = testEnv.authenticatedContext("uid-owner-2").firestore();
    const helperADb = testEnv.authenticatedContext("uid-helper-a").firestore();
    const helperBDb = testEnv.authenticatedContext("uid-helper-b").firestore();

    for (const [oDb, oUid, pId, eId] of [
      [owner1Db, "uid-owner", "profile-1", "eng-01"],
      [owner2Db, "uid-owner-2", "profile-2", "eng-B1"],
    ]) {
      await assertSucceeds(
        setDoc(doc(oDb, "profiles", pId, "engagements", eId), {
          engagementId: eId,
          profileId: pId,
          ownerAccountId: oUid,
          createdByAccountId: oUid,
          lastProposedByAccountId: oUid,
          lastProposedSide: "OWNER_SIDE",
          acceptedByAccountId: null,
          pendingScopeSummary: null,
          helperName: "Cô Mai",
          scopeSummary: "Hỗ trợ ca đêm",
          periodLabel: "20/12 - 27/12/2026",
          status: "PROPOSED",
          proposalRevision: 1,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
          closedAt: null,
        }),
      );
      await assertSucceeds(
        updateDoc(doc(helperADb, "profiles", pId, "engagements", eId), {
          status: "ACTIVE",
          acceptedByAccountId: "uid-helper-a",
          proposalRevision: 2,
          updatedAt: serverTimestamp(),
        }),
      );
    }

    const seedShift = async (oDb, oUid, pId, eId, shiftId, dayLabel, startHour, endHour) => {
      await assertSucceeds(
        setDoc(doc(oDb, "profiles", pId, "engagements", eId, "shifts", shiftId), {
          shiftId,
          engagementId: eId,
          profileId: pId,
          dayLabel,
          startHour,
          endHour,
          status: "OPEN",
          assignedHelperUid: null,
          assignedHelperName: null,
          claimedAt: null,
          lockVersion: 1,
          createdByAccountId: oUid,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        }),
      );
    };

    // 1. Standalone overnight shifts on separate non-overlapping days MUST ALL SUCCEED
    const standaloneCases = [
      ["s-22-6", "2026-12-10", 22, 6],
      ["s-23-1", "2026-12-12", 23, 1],
      ["s-20-4", "2026-12-14", 20, 4],
      ["s-22-2", "2026-12-16", 22, 2],
      ["s-0-24", "2026-12-18", 0, 24],
    ];
    for (const [id, day, startH, endH] of standaloneCases) {
      await seedShift(owner1Db, "uid-owner", "profile-1", "eng-01", id, day, startH, endH);
      await assertSucceeds(
        atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-1", "eng-01", id),
      );
    }

    // Skipping day1 lock on an overnight shift MUST still fail
    await seedShift(owner1Db, "uid-owner", "profile-1", "eng-01", "s-skip-day1", "2026-12-25", 22, 6);
    const badSkipDay1 = writeBatch(helperBDb);
    const skipTok = "profile-1/eng-01/s-skip-day1";
    const day25 = epochDayUtc("2026-12-25");
    badSkipDay1.update(doc(helperBDb, "profiles", "profile-1", "engagements", "eng-01", "shifts", "s-skip-day1"), {
      status: "CLAIMED",
      assignedHelperUid: "uid-helper-b",
      assignedHelperName: "Chị Hoa",
      claimedAt: serverTimestamp(),
      lockVersion: 2,
      updatedAt: serverTimestamp(),
    });
    badSkipDay1.set(doc(helperBDb, "users", "uid-helper-b", "shift_day_locks", String(day25)), {
      uid: "uid-helper-b",
      epochDay: day25,
      lastClaimToken: skipTok,
      updatedAt: serverTimestamp(),
      h22: skipTok,
      h23: skipTok,
    });
    await assertFails(badSkipDay1.commit());

    // 2. Order A: Night shift (22-06 Dec 20, Family A) wins FIRST -> Early shift (02-06 Dec 21, Family B) fails, adjacent (06-10 Dec 21) succeeds
    await seedShift(owner1Db, "uid-owner", "profile-1", "eng-01", "s-night-a", "2026-12-20", 22, 6);
    await seedShift(owner2Db, "uid-owner-2", "profile-2", "eng-B1", "s-early-b", "2026-12-21", 2, 6);
    await seedShift(owner2Db, "uid-owner-2", "profile-2", "eng-B1", "s-adj-morning-b", "2026-12-21", 6, 10);

    await assertSucceeds(
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-1", "eng-01", "s-night-a"),
    );
    await assert.rejects(
      () => atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-early-b"),
      /SHIFT_TIME_OVERLAP/,
    );
    await assertSucceeds(
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-adj-morning-b"),
    );

    // 3. Order B: Early shift (02-06 Dec 23, Family B) wins FIRST -> Night shift (22-06 Dec 22, Family A) fails, adjacent (18-22 Dec 22) succeeds
    await seedShift(owner2Db, "uid-owner-2", "profile-2", "eng-B1", "s-early-first", "2026-12-23", 2, 6);
    await seedShift(owner1Db, "uid-owner", "profile-1", "eng-01", "s-night-second", "2026-12-22", 22, 6);
    await seedShift(owner1Db, "uid-owner", "profile-1", "eng-01", "s-adj-eve-a", "2026-12-22", 18, 22);

    await assertSucceeds(
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-early-first"),
    );
    await assert.rejects(
      () => atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-1", "eng-01", "s-night-second"),
      /SHIFT_TIME_OVERLAP/,
    );
    await assertSucceeds(
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-1", "eng-01", "s-adj-eve-a"),
    );

    // 4. Owner A closes eng-01 -> releases BOTH Dec 20 (h22,h23) & Dec 21 (h0..h5) locks for s-night-a;
    //    Family B's Dec 21 06-10 stays intact AND Helper A can NOW claim s-early-b (02-06 Dec 21)!
    const day20 = String(epochDayUtc("2026-12-20"));
    const day21 = String(epochDayUtc("2026-12-21"));
    const closeBatch = writeBatch(owner1Db);
    closeBatch.update(doc(owner1Db, "profiles", "profile-1", "engagements", "eng-01"), {
      status: "CLOSED",
      proposalRevision: 3,
      updatedAt: serverTimestamp(),
      closedAt: serverTimestamp(),
    });
    closeBatch.update(doc(owner1Db, "profiles", "profile-1", "engagements", "eng-01", "shifts", "s-night-a"), {
      status: "CANCELED",
      lockVersion: 3,
      updatedAt: serverTimestamp(),
    });
    closeBatch.update(doc(owner1Db, "users", "uid-helper-a", "shift_day_locks", day20), {
      h22: deleteField(),
      h23: deleteField(),
      releaseProfileId: "profile-1",
      releaseEngagementId: "eng-01",
      releaseShiftId: null,
      updatedAt: serverTimestamp(),
    });
    closeBatch.update(doc(owner1Db, "users", "uid-helper-a", "shift_day_locks", day21), {
      h0: deleteField(),
      h1: deleteField(),
      h2: deleteField(),
      h3: deleteField(),
      h4: deleteField(),
      h5: deleteField(),
      releaseProfileId: "profile-1",
      releaseEngagementId: "eng-01",
      releaseShiftId: null,
      updatedAt: serverTimestamp(),
    });
    await assertSucceeds(closeBatch.commit());

    const day21After = await getDoc(doc(helperADb, "users", "uid-helper-a", "shift_day_locks", day21));
    assert.equal(day21After.data().h6, "profile-2/eng-B1/s-adj-morning-b");
    assert.equal(day21After.data().h2, undefined);
    await assertSucceeds(
      atomicClaimShift(helperADb, "uid-helper-a", "Cô Mai", "profile-2", "eng-B1", "s-early-b"),
    );
  });
});
