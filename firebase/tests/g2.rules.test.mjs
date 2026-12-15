import { after, before, beforeEach, test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { collection, doc, getDoc, getDocs, query, runTransaction, setDoc, Timestamp, updateDoc, where, writeBatch } from "firebase/firestore";

const projectId = process.env.FIREBASE_TEST_PROJECT_ID ?? "glueck-app-60a0d";
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8080").split(":");
let environment;
const profile = ["profiles", "g2-profile"];
const household = ["households", "g2-household"];
const prescription = [...profile, "medications", "rx"];
const intake = [...profile, "medication_intakes", "intake"];
const vax = [...profile, "vaccinations", "appointment"];
const purchase = [...household, "inventory", "bill"];
const lot = [...household, "inventory", "lot-bill"];
const movement = [...household, "inventory", "movement-intake"];
const proofPath = id => [...household, "g2_intake_postings", "movement-" + id];
const product = { name: "Synthetic" };
const amount = 1_250_000;

before(async () => {
  environment = await initializeTestEnvironment({
    projectId,
    firestore: { host, port: Number(port), rules: readFileSync(new URL("../firestore.rules", import.meta.url), "utf8") },
  });
});
after(async () => { await environment?.cleanup(); });

beforeEach(async () => {
  await environment.clearFirestore();
  await environment.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, ...profile), { ownerAccountId: "owner" });
    await setDoc(doc(db, ...household), { ownerAccountId: "owner" });
    await setDoc(doc(db, ...prescription), { g2Kind: "prescription", product, savedAt: 1 });
    await setDoc(doc(db, ...purchase), { g2Kind: "purchaseDraft", product });
    await grant(db, "caregiver", "PROFILE", profile[1], { MEDICATION: ["READ", "CONFIRM_INTAKE"] });
    await grant(db, "helper", "PROFILE", profile[1], { MEDICATION: ["READ", "CONFIRM_INTAKE"] }, "shift");
    await grant(db, "stock", "HOUSEHOLD", household[1], { HOUSEHOLD_INVENTORY: ["READ", "WRITE"] });
    await grant(db, "vaccination", "PROFILE", profile[1], { VACCINATION: ["READ", "WRITE"] });
  });
});

function grant(db, uid, type, target, scopes, engagementId = null) {
  return setDoc(doc(db, "profile_grants", `${type}__${target}__${uid}`), {
    targetType: type, profileId: target, granteeAccountId: uid, ownerAccountId: "owner",
    scopes, status: "ACTIVE", effectiveFrom: Timestamp.fromMillis(Date.now() - 60000), engagementId,
  });
}

function access(uid, path) {
  return doc(environment.authenticatedContext(uid).firestore(), ...path);
}

function plannedIntake(allocation = null) {
  const dueAt = Date.now() + 60000;
  return {
    g2Kind: "intake", prescriptionId: "rx", sourceAt: 1, product, doseText: null, allocation,
    medicationId: "rx", scheduleId: "intake", occurrenceId: "intake",
    scheduledAt: dueAt, dueAt, version: 1, status: "SCHEDULED", changedAt: 1, savedAt: 1,
  };
}

function recordedIntake(uid, stockPosting) {
  return {
    version: 2, status: "RECORDED", stockDeducted: stockPosting === "POSTED", stockPosting,
    movementId: stockPosting === "POSTED" ? "movement-intake" : null,
    recordedAt: Date.now(), recordedBy: uid, selfReported: uid === "owner", changedAt: Date.now(),
  };
}

function newLot() {
  return {
    g2Kind: "lot", product, purchaseId: "bill",
    quantity: "5", initialQuantity: "5", quantityMicros: 5000000, initialQuantityMicros: 5000000,
    unit: "unit", expiresAt: Date.now() + 300000, changedAt: Date.now(),
  };
}

test("C03 a receipt stores its C01 reference in the profile and only a draft in the household", async () => {
  const marker = [...profile, "medications", "new-bill"];
  const draft = [...household, "inventory", "new-bill"];
  await environment.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await grant(db, "med-writer", "PROFILE", profile[1], { MEDICATION: ["WRITE"] });
    await setDoc(doc(db, ...profile, "documents", "bill-proof"), {
      targetId: profile[1], type: "PURCHASE_RECEIPT", scope: "MEDICATION",
      links: ["STOCK_RECEIPT|new-bill"], revisions: [{ revision: 1, status: "AVAILABLE" }],
    });
  });
  const shared = { product, requestId: "new-bill", lineId: "line-1", savedAt: Date.now() };
  const confirmed = {
    ...shared, g2Kind: "receiptImport", householdId: household[1], certificate: { id: "bill-proof", revision: 1 },
  };
  const pending = { ...shared, g2Kind: "purchaseDraft", requestProof: "0".repeat(64) };
  const write = (uid, data = confirmed, stockData = pending) => {
    const db = environment.authenticatedContext(uid).firestore();
    const batch = writeBatch(db);
    batch.set(doc(db, ...marker), data);
    batch.set(doc(db, ...draft), stockData);
    return batch.commit();
  };
  await assertFails(setDoc(access("owner", marker), confirmed));
  await assertFails(write("med-writer"));
  await assertFails(write("stock"));
  await assertFails(write("owner", { ...confirmed, certificate: { id: "bill-proof", revision: 2 } }));
  await assertFails(write("owner", confirmed, { ...pending, certificate: confirmed.certificate }));
  await assertSucceeds(write("owner"));
  await assertFails(getDoc(access("stock", marker)));
  await assertFails(getDoc(access("med-writer", marker)));
  const savedDraft = await assertSucceeds(getDoc(access("stock", draft)));
  if ("certificate" in savedDraft.data()) throw new Error("Profile document leaked into household");
});

test("C03 photo lines have separate stable IDs and share one pinned profile revision", async () => {
  const source = "photo-" + "a".repeat(64);
  const first = source + "-line-1";
  const second = source + "-line-2";
  const evidence = { id: "same-photo", revision: 1 };
  await environment.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), ...profile, "documents", evidence.id), {
      targetId: profile[1], type: "PRESCRIPTION", scope: "MEDICATION",
      links: ["PRESCRIPTION|" + first, "PRESCRIPTION|" + second],
      revisions: [{ revision: 1, status: "AVAILABLE" }],
    });
  });
  const fields = { g2Kind: "prescription", product, certificate: evidence, savedAt: Date.now() };
  const firstRef = access("owner", [...profile, "medications", first]);
  const secondRef = access("owner", [...profile, "medications", second]);
  await assertFails(setDoc(firstRef, { ...fields, requestId: first, lineId: "line-2" }));
  await assertFails(setDoc(secondRef, { ...fields, requestId: second, lineId: "line-1" }));
  await assertFails(setDoc(secondRef, { ...fields, requestId: first, lineId: "line-2" }));
  await assertSucceeds(setDoc(firstRef, { ...fields, requestId: first, lineId: "line-1" }));
  await assertSucceeds(setDoc(secondRef, { ...fields, requestId: second, lineId: "line-2" }));
  await assertFails(updateDoc(secondRef, { product: { name: "Replacement" } }));
});

test("C04 a confirm-only grant cannot create or mutate a recorded intake", async () => {
  const fields = plannedIntake();
  await assertFails(setDoc(access("caregiver", intake), fields));
  await assertSucceeds(setDoc(access("owner", intake), fields));
  const record = recordedIntake("caregiver", "UNLINKED");
  await assertFails(updateDoc(access("helper", intake), { ...record, recordedBy: "helper" }));
  await assertFails(updateDoc(access("caregiver", intake), { ...record, selfReported: true }));
  await assertSucceeds(updateDoc(access("caregiver", intake), record));
  await assertFails(updateDoc(access("caregiver", intake), { version: 3, status: "SNOOZED", dueAt: fields.dueAt + 1 }));
});

test("C05 household access does not disclose profile or intake and lot payload excludes profile information", async () => {
  await assertSucceeds(setDoc(access("stock", lot), newLot()));
  await assertSucceeds(getDoc(access("stock", lot)));
  await assertFails(getDoc(access("stock", prescription)));
  await assertFails(getDoc(access("stock", intake)));
  await assertFails(getDoc(access("caregiver", lot)));
  await assertFails(updateDoc(access("stock", lot), { recipient: "profile-id" }));
  await assertFails(updateDoc(access("stock", lot), { quantity: "2", quantityMicros: 2000000 }));
});

test("C04/C05 a posted intake requires the same new movement and exact lot balance change", async () => {
  await assertSucceeds(setDoc(access("stock", lot), newLot()));
  const allocation = { household: household[1], lot: "lot-bill", quantity: "1.25", quantityMicros: amount, unit: "unit" };
  await assertSucceeds(setDoc(access("owner", intake), plannedIntake(allocation)));

  const fields = {
    g2Kind: "intakeMovement", lot: "lot-bill", quantity: "1.25", unit: "unit", changedAt: Date.now(),
    amountMicros: amount, beforeMicros: 5000000, afterMicros: 3750000,
  };
  await assertFails(setDoc(access("stock", movement), fields));
  await assertFails(updateDoc(access("caregiver", intake), recordedIntake("caregiver", "POSTED")));

  const apply = (uid, delta = fields, includeIntake = true) => {
    const db = environment.authenticatedContext(uid).firestore();
    const batch = writeBatch(db);
    batch.update(doc(db, ...lot), { quantity: "3.75", quantityMicros: 3750000, lastMovementId: "movement-intake" });
    batch.set(doc(db, ...movement), delta);
    batch.set(doc(db, ...proofPath("intake")), { profileId: profile[1], occurrenceId: "intake" });
    if (includeIntake) batch.update(doc(db, ...intake), recordedIntake(uid, "POSTED"));
    return batch.commit();
  };
  await assertFails(apply("stock"));
  await assertFails(apply("owner", fields, false));
  await assertFails(apply("caregiver"));
  await assertFails(apply("owner", { ...fields, beforeMicros: 6000000 }));
  await assertSucceeds(apply("owner"));
  await assertFails(apply("owner"));
  await assertSucceeds(getDoc(access("stock", movement)));
  await assertFails(getDoc(access("stock", proofPath("intake"))));
  await assertFails(getDoc(access("owner", proofPath("intake"))));
});

test("C04 confirmation without household rights records the intake with stock pending", async () => {
  await assertSucceeds(setDoc(access("owner", intake), plannedIntake({
    household: household[1], lot: "lot-bill", quantity: "1.25", quantityMicros: amount, unit: "unit",
  })));
  await assertSucceeds(updateDoc(access("caregiver", intake), recordedIntake("caregiver", "PENDING")));
});

for (const transport of ["batch", "transaction"]) {
  test(`C04/C05 READ-only household grant cannot post inventory via ${transport}`, async () => {
    const uid = "caregiver"; // Neither profile nor household owner; profile READ + CONFIRM_INTAKE.
    const allocation = { household: household[1], lot: "lot-bill", quantity: "1.25", quantityMicros: amount, unit: "unit" };
    const pendingPath = [...profile, "medication_intakes", "pending-control"];
    await environment.withSecurityRulesDisabled(async context => {
      const db = context.firestore();
      await grant(db, uid, "HOUSEHOLD", household[1], { HOUSEHOLD_INVENTORY: ["READ"] });
      assert.notEqual((await getDoc(doc(db, ...household))).data().ownerAccountId, uid);
    });
    await assertSucceeds(setDoc(access("stock", lot), newLot()));
    await assertSucceeds(setDoc(access("owner", intake), plannedIntake(allocation)));
    await assertSucceeds(setDoc(access("owner", pendingPath), {
      ...plannedIntake(allocation), scheduleId: "pending-control", occurrenceId: "pending-control",
    }));
    const db = environment.authenticatedContext(uid).firestore();
    const rowRef = doc(db, ...intake), lotRef = doc(db, ...lot);
    assert.equal((await assertSucceeds(getDoc(lotRef))).data().quantityMicros, 5000000);
    assert.equal((await assertSucceeds(getDoc(rowRef))).data().version, 1);
    const movementRef = doc(db, ...movement), postingRef = doc(db, ...proofPath("intake"));
    const movementData = {
      g2Kind: "intakeMovement", lot: "lot-bill", quantity: "1.25", unit: "unit", changedAt: Date.now(),
      amountMicros: amount, beforeMicros: 5000000, afterMicros: 3750000,
    };
    const postingData = { profileId: profile[1], occurrenceId: "intake" };
    const recorded = recordedIntake(uid, "POSTED");
    const writes = target => {
      target.update(lotRef, { quantity: "3.75", quantityMicros: 3750000, lastMovementId: movementRef.id });
      target.set(movementRef, movementData);
      target.set(postingRef, postingData);
      target.update(rowRef, recorded);
    };
    const apply = () => transport === "batch" ? (() => {
      const batch = writeBatch(db); writes(batch); return batch.commit();
    })() : runTransaction(db, async transaction => {
      // Both reads must succeed under the READ-only grants; no denied posting read masks the test.
      await transaction.get(rowRef);
      await transaction.get(lotRef);
      writes(transaction);
    });
    const denied = async promise => {
      const error = await assertFails(promise);
      assert.equal(error.code, "permission-denied");
    };
    const assertUntouched = () => environment.withSecurityRulesDisabled(async context => {
      const admin = context.firestore();
      assert.equal((await getDoc(doc(admin, ...intake))).data().version, 1);
      assert.equal((await getDoc(doc(admin, ...lot))).data().quantityMicros, 5000000);
      assert.equal((await getDoc(doc(admin, ...movement))).exists(), false);
      assert.equal((await getDoc(doc(admin, ...proofPath("intake")))).exists(), false);
    });
    await denied(apply());
    await assertUntouched();
    await denied(setDoc(movementRef, movementData));
    await denied(setDoc(postingRef, postingData));
    const incomplete = writeBatch(db);
    incomplete.set(movementRef, movementData);
    incomplete.set(postingRef, postingData);
    await denied(incomplete.commit());
    await assertUntouched();

    await assertSucceeds(updateDoc(doc(db, ...pendingPath), recordedIntake(uid, "PENDING")));
    assert.equal((await getDoc(doc(db, ...pendingPath))).data().stockPosting, "PENDING");
    await assertUntouched();

    // Same actor, same documents and byte-for-byte same write payload. Only add household WRITE.
    await environment.withSecurityRulesDisabled(context => grant(
      context.firestore(), uid, "HOUSEHOLD", household[1], { HOUSEHOLD_INVENTORY: ["READ", "WRITE"] },
    ));
    await assertSucceeds(apply());
    await denied(apply()); // Raw replay cannot create a second posting/decrement.
    assert.equal((await getDoc(lotRef)).data().quantityMicros, 3750000);
    assert.equal((await getDoc(rowRef)).data().version, 2);
    assert.equal((await inventoryMovements()).size, 1);
  });
}

test("C04 schedule changes require WRITE while snooze and confirmation retain CONFIRM_INTAKE", async () => {
  await environment.withSecurityRulesDisabled(async (context) => {
    await grant(context.firestore(), "writer", "PROFILE", profile[1], { MEDICATION: ["READ", "WRITE"] });
  });
  const initial = { ...plannedIntake(), scheduleZoneId: "Asia/Ho_Chi_Minh" };
  await assertSucceeds(setDoc(access("writer", intake), initial));
  const nextAt = initial.dueAt + 120000;
  const edit = {
    version: 2, status: "SCHEDULED", scheduledAt: nextAt, dueAt: nextAt, doseText: "Reviewed",
    scheduleOrigin: { scheduledAt: initial.scheduledAt, doseText: null }, changedAt: Date.now(),
  };
  await assertFails(updateDoc(access("caregiver", intake), edit));
  await assertFails(updateDoc(access("writer", intake), { ...edit, scheduleZoneId: "UTC" }));
  await assertFails(updateDoc(access("writer", intake), { ...edit, scheduleOrigin: { scheduledAt: 1, doseText: null } }));
  await assertFails(updateDoc(access("writer", intake), recordedIntake("writer", "UNLINKED")));
  await assertSucceeds(updateDoc(access("writer", intake), edit));
  await assertFails(updateDoc(access("caregiver", intake), recordedIntake("caregiver", "UNLINKED")));
  const snoozed = { version: 3, status: "SNOOZED", dueAt: nextAt + 600000, changedAt: Date.now() };
  await assertFails(updateDoc(access("writer", intake), snoozed));
  await assertSucceeds(updateDoc(access("caregiver", intake), snoozed));
  const cancel = { version: 4, status: "CANCELED", changedAt: Date.now() };
  await assertFails(updateDoc(access("caregiver", intake), cancel));
  await assertSucceeds(updateDoc(access("writer", intake), cancel));
  await assertFails(updateDoc(access("owner", intake), { ...recordedIntake("owner", "UNLINKED"), version: 5 }));
  const row = (await getDoc(access("writer", intake))).data();
  assert.equal(row.scheduledAt, nextAt);
  assert.equal(row.dueAt, snoozed.dueAt);
  assert.equal(row.scheduleZoneId, "Asia/Ho_Chi_Minh");
});

const linkToLot = { household: household[1], lot: "lot-bill", quantity: "1.25", quantityMicros: amount, unit: "unit" };
const intakePath = id => [...profile, "medication_intakes", id];
const movementPath = id => [...household, "inventory", "movement-" + id];

async function seedLastStock(ids, stock = {}) {
  await environment.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    for (const uid of ["caregiver", "second"]) {
      await grant(db, uid, "PROFILE", profile[1], { MEDICATION: ["READ", "CONFIRM_INTAKE"] });
      await grant(db, uid, "HOUSEHOLD", household[1], { HOUSEHOLD_INVENTORY: ["READ", "WRITE"] });
    }
    await setDoc(doc(db, ...lot), {
      ...newLot(), quantity: "1.25", initialQuantity: "1.25", quantityMicros: amount,
      initialQuantityMicros: amount, batchCode: "SYNTHETIC-BATCH", ...stock,
    });
    for (const id of ids) {
      await setDoc(doc(db, ...intakePath(id)), { ...plannedIntake(linkToLot), scheduleId: id, occurrenceId: id });
    }
  });
}

function confirmFromDifferentClient(uid, occurrenceId, useStock = true) {
  const db = environment.authenticatedContext(uid).firestore();
  return runTransaction(db, async txn => {
    const rowRef = doc(db, ...intakePath(occurrenceId));
    const row = (await txn.get(rowRef)).data();
    if (row.status === "RECORDED" && row.version === 2) return "REPLAY";
    assert.equal(row.version, 1);
    const lotRef = doc(db, ...lot);
    const movementRef = doc(db, ...movementPath(occurrenceId));
    const stock = useStock ? (await txn.get(lotRef)).data() : undefined;
    const canPost = stock?.quantityMicros >= amount;
    if (canPost) {
      assert.equal((await txn.get(movementRef)).exists(), false);
      const next = stock.quantityMicros - amount;
      txn.update(lotRef, { quantity: String(next / 1_000_000), quantityMicros: next, lastMovementId: movementRef.id });
      txn.set(doc(db, ...proofPath(occurrenceId)), { profileId: profile[1], occurrenceId });
      txn.set(movementRef, {
        g2Kind: "intakeMovement", lot: lotRef.id, quantity: "1.25", unit: "unit", changedAt: Date.now(),
        beforeMicros: stock.quantityMicros, afterMicros: next, amountMicros: amount,
      });
    }
    const posting = canPost ? "POSTED" : "PENDING";
    txn.update(rowRef, { ...recordedIntake(uid, posting), movementId: canPost ? movementRef.id : null });
    return posting;
  });
}

async function confirmWithStockFallback(uid, occurrenceId) {
  try {
    return await confirmFromDifferentClient(uid, occurrenceId);
  } catch (error) {
    // If Rules evaluate stale balances before the SDK sees the transaction conflict,
    // the repository rechecks the intake and records it without modifying inventory.
    if (error.code !== "permission-denied") throw error;
    return confirmFromDifferentClient(uid, occurrenceId, false);
  }
}

async function inventoryMovements() {
  const db = environment.authenticatedContext("stock").firestore();
  return getDocs(query(collection(db, ...household, "inventory"), where("g2Kind", "==", "intakeMovement")));
}

test("C04/C05 distinct authenticated clients can confirm one occurrence only once", async () => {
  await seedLastStock(["same"]);
  const results = await Promise.all([
    confirmWithStockFallback("caregiver", "same"), confirmWithStockFallback("second", "same"),
  ]);
  assert.deepEqual(results.sort(), ["POSTED", "REPLAY"]);
  assert.equal(await confirmFromDifferentClient("second", "same"), "REPLAY");
  const recorded = (await getDoc(access("caregiver", intakePath("same")))).data();
  assert.ok(["caregiver", "second"].includes(recorded.recordedBy));
  assert.equal(recorded.version, 2);
  assert.equal((await inventoryMovements()).size, 1);
  assert.equal((await getDoc(access("stock", lot))).data().quantityMicros, 0);
  await assertFails(getDoc(access("stock", intakePath("same"))));
});

test("C04/C05 two occurrences competing for the last units cannot leave a negative lot", async () => {
  await seedLastStock(["first", "second"]);
  const results = await Promise.all([
    confirmWithStockFallback("caregiver", "first"), confirmWithStockFallback("second", "second"),
  ]);
  assert.deepEqual(results.sort(), ["PENDING", "POSTED"]);
  const rows = await Promise.all(["first", "second"].map(id => getDoc(access("caregiver", intakePath(id)))));
  assert.equal(rows.filter(row => row.data().status === "RECORDED").length, 2);
  assert.equal((await inventoryMovements()).size, 1);
  assert.equal((await getDoc(access("stock", lot))).data().quantityMicros, 0);
});

test("C04/C05 loss of inventory rights leaves confirmation available and movements forbidden", async () => {
  await seedLastStock(["revoked"]);
  await environment.withSecurityRulesDisabled(context => updateDoc(
    doc(context.firestore(), "profile_grants", "HOUSEHOLD__" + household[1] + "__caregiver"), { status: "REVOKED" },
  ));
  await assertFails(confirmFromDifferentClient("caregiver", "revoked"));
  assert.equal(await confirmFromDifferentClient("caregiver", "revoked", false), "PENDING");
  assert.equal((await inventoryMovements()).size, 0);
  assert.equal((await getDoc(access("stock", lot))).data().quantityMicros, amount);
});

test("C05 posting rejects missing units and expired or mismatched lots", async () => {
  const missing = newLot();
  delete missing.unit;
  await assertFails(setDoc(access("stock", lot), missing));
  await assertFails(setDoc(access("stock", lot), { ...newLot(), expiresAt: Date.now() - 1 }));
  await seedLastStock(["wrong-product"], { product: { name: "Different synthetic item" } });
  await assertFails(confirmFromDifferentClient("caregiver", "wrong-product"));
  await environment.withSecurityRulesDisabled(context => updateDoc(doc(context.firestore(), ...lot), {
    product, expiresAt: Date.now() - 1,
  }));
  await assertFails(confirmFromDifferentClient("caregiver", "wrong-product"));
  assert.equal(await confirmFromDifferentClient("caregiver", "wrong-product", false), "PENDING");
  assert.equal((await inventoryMovements()).size, 0);
});

test("C21 only a vaccination grant can write and a reminder cannot turn an appointment into a record", async () => {
  const data = { g2Kind: "vaccination", name: "Synthetic", date: Date.now(), planned: true, version: 1 };
  await assertFails(setDoc(access("caregiver", vax), data));
  await assertSucceeds(setDoc(access("vaccination", vax), data));
  await assertFails(getDoc(access("stock", vax)));
  await assertFails(updateDoc(access("vaccination", vax), { planned: false, version: 2, reminderAt: Date.now() + 60_000 }));
  await assertSucceeds(updateDoc(access("vaccination", vax), { version: 2, reminderAt: Date.now() + 60_000 }));
  await assertSucceeds(updateDoc(access("vaccination", vax), { version: 3, reminderAt: null }));
});

test("C21 lifecycle preserves appointment history and requires vaccination rights", async () => {
  const target = access("vaccination", vax);
  const original = { g2Kind: "vaccination", name: "Synthetic", date: Date.now() + 600_000, planned: true, version: 1 };
  await assertSucceeds(setDoc(target, original));
  const edit = {
    version: 2, status: "ACTIVE", appointmentAt: original.date + 600_000, performedAt: null, reminderAt: null,
    history: [{ version: 1, appointmentAt: original.date, reminderAt: null, changedAt: Date.now() }],
  };
  await assertFails(updateDoc(access("stock", vax), edit));
  await assertFails(updateDoc(target, { ...edit, history: [] }));
  await assertSucceeds(updateDoc(target, edit));
  const completed = {
    ...edit, version: 3, status: "COMPLETED", performedAt: Date.now(),
    history: [...edit.history, { version: 2, appointmentAt: edit.appointmentAt, reminderAt: null, changedAt: Date.now() }],
  };
  await assertFails(updateDoc(target, { ...completed, performedAt: Date.now() + 600_000 }));
  await assertSucceeds(updateDoc(target, completed));
  await assertFails(updateDoc(target, { version: 4, reminderAt: Date.now() + 600_000 }));
  await assertFails(updateDoc(target, { ...completed, version: 4, status: "ACTIVE" }));
  const noProof = access("vaccination", [...profile, "vaccinations", "self-report"]);
  await assertSucceeds(setDoc(noProof, { ...original, date: Date.now(), planned: false, certificate: null }));
  await environment.withSecurityRulesDisabled(async context => {
    await updateDoc(doc(context.firestore(), "profile_grants", "PROFILE__g2-profile__vaccination"), { status: "REVOKED" });
  });
  await assertFails(getDoc(target));
  await assertFails(setDoc(access("vaccination", [...profile, "vaccinations", "after-revocation"]), original));
});

test("C21 a performed record pins an available C01 revision linked to the same record", async () => {
  await environment.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), ...profile, "documents", "proof"), {
      targetId: profile[1], type: "VACCINATION_CERTIFICATE", scope: "VACCINATION",
      links: ["VACCINATION|performed"], revisions: [{ revision: 1, status: "AVAILABLE" }],
    });
  });

  const data = { g2Kind: "vaccination", name: "Synthetic", date: Date.now(), planned: false, version: 1 };
  const actual = access("vaccination", [...profile, "vaccinations", "performed"]);
  const wrong = access("vaccination", [...profile, "vaccinations", "other"]);
  await assertFails(setDoc(actual, { ...data, certificate: { id: "proof", revision: 2 } }));
  await assertFails(setDoc(wrong, { ...data, certificate: { id: "proof", revision: 1 } }));
  await assertSucceeds(setDoc(actual, { ...data, certificate: { id: "proof", revision: 1 } }));
});
