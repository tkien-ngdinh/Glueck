import { after, before, beforeEach, test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { collection, deleteField, doc, getDoc, getDocs, query, runTransaction, setDoc, Timestamp, updateDoc, where, writeBatch } from "firebase/firestore";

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
    await grant(db, "issuer", "HOUSEHOLD", household[1], { HOUSEHOLD_INVENTORY: ["READ", "WRITE"] });
    await grant(db, "issuer", "PROFILE", profile[1], { MEDICATION: ["READ", "WRITE"] });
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

function confirmFromDifferentClient(uid, occurrenceId, useStock = true, movementChange = {}) {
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
        lastStocktakeId: stock.lastStocktakeId ?? null, ...movementChange,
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

// C05 issue / transfer / stocktake and C21 DuplicateReview (#108).
const stockPath = id => [...household, "inventory", "stock-" + id];
const dispensePath = id => [...profile, "medication_dispenses", "stock-" + id];
const stockPostingPath = id => [...household, "g2_stock_postings", "stock-" + id];

function stockMove(type, before, after, extra = {}) {
  const amountMicros = Math.abs(before - after);
  return {
    g2Kind: "stockMovement", type, lot: "lot-bill", unit: "unit", changedAt: Date.now(),
    quantity: String(amountMicros / 1_000_000), amountMicros, beforeMicros: before, afterMicros: after,
    reason: null, fromLocation: null, toLocation: null, minQuantityMicros: null, ...extra,
  };
}

function applyStock(uid, id, move, lotChange = {}, dispense = null, posting = dispense && { profileId: profile[1] }) {
  const db = environment.authenticatedContext(uid).firestore();
  const batch = writeBatch(db);
  batch.update(doc(db, ...lot), {
    quantity: String(move.afterMicros / 1_000_000), quantityMicros: move.afterMicros,
    changedAt: Date.now(), lastMovementId: "stock-" + id,
    ...(move.type === "STOCKTAKE" ? { lastStocktakeId: "stock-" + id } : {}), ...lotChange,
  });
  batch.set(doc(db, ...stockPath(id)), move);
  if (dispense) batch.set(doc(db, ...dispensePath(id)), dispense);
  if (posting) batch.set(doc(db, ...stockPostingPath(id)), posting);
  return batch.commit();
}

/** An issue as the app writes it: lot, movement, dispense record and posting in one commit. */
function applyIssue(uid, id, before, after, lotChange = {}) {
  return applyStock(uid, id, stockMove("ISSUE", before, after), lotChange, dispenseFor(id, uid, before - after));
}

function dispenseFor(id, uid, amountMicros = 2_000_000) {
  return {
    g2Kind: "dispense", householdId: household[1], movementId: "stock-" + id, lot: "lot-bill", product,
    quantity: String(amountMicros / 1_000_000), amountMicros, unit: "unit", issuedAt: Date.now(), issuedBy: uid,
  };
}

test("C05 issue lowers the lot by the movement amount and never below zero", async () => {
  await assertSucceeds(setDoc(access("stock", lot), newLot()));
  await assertFails(applyIssue("issuer", "over", 5_000_000, -1_000_000));
  await assertFails(applyIssue("issuer", "stale", 6_000_000, 4_000_000));
  await assertFails(applyIssue("caregiver", "no-write", 5_000_000, 3_000_000));
  await assertFails(applyIssue("issuer", "moved", 5_000_000, 3_000_000, { location: "Tủ B" }));
  // Also the widest set of rule lookups: a helper with separate household and profile grants.
  await assertSucceeds(applyIssue("issuer", "ok", 5_000_000, 3_000_000));
  assert.equal((await getDoc(access("stock", lot))).data().quantityMicros, 3_000_000);
  // The same movement ID cannot be written twice.
  await assertFails(applyIssue("issuer", "ok", 3_000_000, 1_000_000));
});

test("C05 an issue commits only with the dispense record of one recipient", async () => {
  await assertSucceeds(setDoc(access("stock", lot), newLot()));
  const move = stockMove("ISSUE", 5_000_000, 3_000_000);
  const other = ["profiles", "g2-other"];
  await environment.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), ...other), { ownerAccountId: "issuer" });
  });
  await assertFails(applyStock("owner", "bare", move));
  await assertFails(applyStock("owner", "no-dispense", move, {}, null, { profileId: profile[1] }));
  await assertFails(applyStock("owner", "no-posting", move, {}, dispenseFor("no-posting", "owner"), null));
  await assertFails(applyStock("issuer", "mismatch", move, {}, dispenseFor("mismatch", "issuer"), { profileId: other[1] }));
  await assertFails(applyStock("issuer", "extra", move, {}, dispenseFor("extra", "issuer"), { profileId: profile[1], note: "x" }));
  // Household rights alone do not reach the recipient profile, with or without a forged posting.
  await assertFails(applyStock("stock", "stock-only", move, {}, null, { profileId: profile[1] }));

  const db = environment.authenticatedContext("issuer").firestore();
  const two = writeBatch(db);
  two.update(doc(db, ...lot), { quantity: "3", quantityMicros: 3_000_000, changedAt: Date.now(), lastMovementId: "stock-two" });
  two.set(doc(db, ...stockPath("two")), move);
  two.set(doc(db, ...stockPostingPath("two")), { profileId: profile[1] });
  two.set(doc(db, ...dispensePath("two")), dispenseFor("two", "issuer"));
  two.set(doc(db, ...other, "medication_dispenses", "stock-two"), dispenseFor("two", "issuer"));
  await assertFails(two.commit());

  await assertSucceeds(applyIssue("issuer", "one", 5_000_000, 3_000_000));
  for (const uid of ["owner", "issuer", "stock"]) await assertFails(getDoc(access(uid, stockPostingPath("one"))));
  await assertFails(setDoc(access("owner", stockPostingPath("alone")), { profileId: profile[1] }));
  // Moving and counting stock has no recipient.
  await assertFails(applyStock("owner", "count", stockMove("STOCKTAKE", 3_000_000, 2_000_000, { reason: "Đếm lại" }),
    {}, null, { profileId: profile[1] }));
});

test("C05 an issue to a profile needs profile medication rights and stays out of household data", async () => {
  await assertSucceeds(setDoc(access("stock", lot), newLot()));
  // The household actor alone may not write the profile record.
  await assertFails(applyStock("stock", "p1", stockMove("ISSUE", 5_000_000, 3_000_000), {}, dispenseFor("p1", "stock")));
  await assertSucceeds(applyStock("owner", "p1", stockMove("ISSUE", 5_000_000, 3_000_000), {}, dispenseFor("p1", "owner")));
  await assertFails(applyStock("owner", "p2", stockMove("ISSUE", 3_000_000, 2_000_000), {}, dispenseFor("p2", "owner")));
  await assertSucceeds(getDoc(access("owner", dispensePath("p1"))));
  await assertFails(getDoc(access("stock", dispensePath("p1"))));
  await assertFails(setDoc(access("owner", dispensePath("alone")), dispenseFor("alone", "owner")));
  const movement = (await getDoc(access("stock", stockPath("p1")))).data();
  assert.equal(JSON.stringify(movement).includes(profile[1]), false);
});

test("C05 transfer and stocktake keep their own invariants", async () => {
  await assertSucceeds(setDoc(access("stock", lot), newLot()));
  const transfer = stockMove("TRANSFER", 5_000_000, 5_000_000, { toLocation: "Tủ B", minQuantityMicros: 1_000_000 });
  await assertFails(applyStock("stock", "t0", { ...transfer, toLocation: "Tủ C" }, { location: "Tủ B", minQuantityMicros: 1_000_000 }));
  await assertFails(applyStock("stock", "t0", stockMove("TRANSFER", 5_000_000, 4_000_000)));
  await assertSucceeds(applyStock("stock", "t1", transfer, { location: "Tủ B", minQuantityMicros: 1_000_000 }));
  const count = stockMove("STOCKTAKE", 5_000_000, 7_500_000, {
    reason: "Đếm lại", fromLocation: "Tủ B", toLocation: "Tủ B", minQuantityMicros: 1_000_000,
  });
  await assertFails(applyStock("stock", "c0", { ...count, reason: null }));
  await assertFails(applyStock("stock", "c0", { ...count, amountMicros: 1, quantity: "0.000001" }));
  await assertSucceeds(applyStock("stock", "c1", count));
  const counted = (await getDoc(access("stock", lot))).data();
  assert.equal(counted.quantityMicros, 7_500_000);
  assert.equal(counted.location, "Tủ B");
  assert.equal(counted.lastStocktakeId, "stock-c1");
  await assertSucceeds(applyStock("stock", "c2", stockMove("STOCKTAKE", 7_500_000, 0, {
    reason: "Hỏng", fromLocation: "Tủ B", toLocation: "Tủ B", minQuantityMicros: 1_000_000,
  })));
  const history = await getDocs(query(collection(environment.authenticatedContext("stock").firestore(), ...household, "inventory"),
    where("lot", "==", "lot-bill")));
  assert.equal(history.size, 3);
});

test("C05 two clients issuing the last units in transactions cannot leave a negative lot", async () => {
  await assertSucceeds(setDoc(access("stock", lot), newLot()));
  const issue = async (uid, id) => {
    const db = environment.authenticatedContext(uid).firestore();
    try {
      await runTransaction(db, async txn => {
        const current = (await txn.get(doc(db, ...lot))).data().quantityMicros;
        const after = current - 4_000_000;
        if (after < 0) throw new Error("insufficient");
        txn.update(doc(db, ...lot), { quantity: String(after / 1_000_000), quantityMicros: after, changedAt: Date.now(), lastMovementId: "stock-" + id });
        txn.set(doc(db, ...stockPath(id)), stockMove("ISSUE", current, after));
        txn.set(doc(db, ...dispensePath(id)), dispenseFor(id, uid, current - after));
        txn.set(doc(db, ...stockPostingPath(id)), { profileId: profile[1] });
      });
      return "ok";
    } catch { return "rejected"; }
  };
  const results = await Promise.all([issue("issuer", "a"), issue("owner", "b")]);
  assert.deepEqual(results.sort(), ["ok", "rejected"]);
  assert.equal((await getDoc(access("stock", lot))).data().quantityMicros, 1_000_000);
});

test("C21 DuplicateReview merges into a same-name entry or keeps both, with history", async () => {
  const now = Date.now();
  const first = access("vaccination", [...profile, "vaccinations", "first"]);
  const second = access("vaccination", [...profile, "vaccinations", "second"]);
  const other = access("vaccination", [...profile, "vaccinations", "other"]);
  const record = { g2Kind: "vaccination", name: "Synthetic", date: now - 60_000, planned: false, version: 1 };
  await assertSucceeds(setDoc(first, record));
  await assertSucceeds(setDoc(second, { ...record, name: "synthetic" }));
  await assertSucceeds(setDoc(other, { ...record, name: "Different" }));
  const history = [{ version: 1, appointmentAt: record.date, reminderAt: null, changedAt: now }];
  const keep = { version: 2, distinctFrom: ["first"], history };
  await assertFails(updateDoc(access("stock", [...profile, "vaccinations", "second"]), keep));
  await assertFails(updateDoc(second, { ...keep, history: [] }));
  await assertSucceeds(updateDoc(second, keep));
  const merge = {
    version: 3, status: "MERGED", mergedInto: "first",
    history: [...history, { version: 2, appointmentAt: record.date, reminderAt: null, changedAt: now }],
  };
  await assertFails(updateDoc(second, { ...merge, mergedInto: "other" }));
  await assertFails(updateDoc(second, { ...merge, mergedInto: "second" }));
  await assertSucceeds(updateDoc(second, merge));
  // A merged entry is final.
  await assertFails(updateDoc(second, {
    version: 4, distinctFrom: ["first", "other"],
    history: [...merge.history, { version: 3, appointmentAt: record.date, reminderAt: null, changedAt: now }],
  }));
  await assertFails(updateDoc(first, {
    version: 2, status: "MERGED", mergedInto: "second", history,
  }));
});

test("C21 DuplicateReview accepts only a suspected pair", async () => {
  const day = 86_400_000;
  const start = Date.UTC(2026, 5, 9, 17); // 00:00 on 10 June 2026 in Asia/Ho_Chi_Minh
  const entries = {
    base: { name: "Synthetic", lot: "AB-1", date: start },
    sameDay: { name: " synthetic ", lot: " ab-1 ", date: start + day - 1 },
    noLot: { name: "Synthetic", date: start + 1 },
    nextDay: { name: "Synthetic", lot: "AB-1", date: start + day },
    dayBefore: { name: "Synthetic", lot: "AB-1", date: start - 1 },
    otherLot: { name: "Synthetic", lot: "AB-2", date: start },
    otherName: { name: "Different", lot: "AB-1", date: start },
    plan: { name: "Synthetic", lot: "AB-1", date: start, planned: true },
    canceled: { name: "Synthetic", lot: "AB-1", date: start, status: "CANCELED" },
    // Planned for another day but given on this one.
    donePlan: { name: "Synthetic", date: start - 5 * day, planned: true, status: "COMPLETED", appointmentAt: start - 5 * day, performedAt: start + 5 },
  };
  const path = id => [...profile, "vaccinations", id];
  const seed = () => environment.withSecurityRulesDisabled(async (context) => {
    for (const [id, data] of Object.entries(entries)) {
      await setDoc(doc(context.firestore(), ...path(id)), { g2Kind: "vaccination", planned: false, version: 1, ...data });
    }
  });
  await seed();
  const history = [{ version: 1, appointmentAt: start, reminderAt: null, changedAt: Date.now() }];
  const review = change => updateDoc(access("vaccination", path("base")), { version: 2, history, ...change });
  const keep = id => review({ distinctFrom: [id] });
  const merge = id => review({ status: "MERGED", mergedInto: id });

  for (const id of ["nextDay", "dayBefore", "otherLot", "otherName", "plan", "canceled", "base", "missing", "", "a/b", 7, null, { id: "sameDay" }]) {
    await assertFails(keep(id));
    await assertFails(merge(id));
  }
  await assertFails(review({ distinctFrom: [] }));
  await assertFails(review({ distinctFrom: ["sameDay", "noLot"] }));
  for (const id of ["sameDay", "noLot", "donePlan"]) {
    await assertSucceeds(keep(id));
    await seed();
    await assertSucceeds(merge(id));
    await seed();
  }

  // The app stores the list sorted, so the new ID may come before the ones already kept.
  await assertSucceeds(keep("sameDay"));
  const second = [...history, { version: 2, appointmentAt: start, reminderAt: null, changedAt: Date.now() }];
  const again = distinctFrom => updateDoc(access("vaccination", path("base")), { version: 3, history: second, distinctFrom });
  await assertFails(again(["sameDay", "sameDay"]));
  await assertFails(again(["noLot", "donePlan"]));
  await assertSucceeds(again(["noLot", "sameDay"]));
});

const changeSetId = "cs-" + "a".repeat(64);
const transitionPath = [...profile, "medication_transitions", changeSetId];

function transitionRecord(uid, lines = 1) {
  return {
    g2Kind: "transition", digest: "b".repeat(64), sourceIds: ["rx"], prescribedAt: 1, appliedAt: Date.now(), appliedBy: uid,
    lines: Array.from({ length: lines }, () => ({ kind: "STOP", old: product, oldAt: 1, new: null, newAt: null, doseText: null,
      canceledIds: ["intake"], createdIds: [] })),
  };
}

async function seedDoses(ids, sources = ["rx"]) {
  await environment.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    for (const id of sources) await setDoc(doc(db, ...profile, "medications", id), { g2Kind: "prescription", product, savedAt: 1 });
    for (const id of ids) {
      await setDoc(doc(db, ...profile, "medication_intakes", id), { ...plannedIntake(), scheduleId: id, occurrenceId: id });
    }
  });
}

function applyChangeSet(uid, old, created, record = transitionRecord(uid)) {
  const db = environment.authenticatedContext(uid).firestore();
  return runTransaction(db, async (txn) => {
    const path = id => doc(db, ...profile, "medication_intakes", id);
    if ((await txn.get(doc(db, ...transitionPath))).exists()) return;
    for (const id of old) await txn.get(path(id));
    for (const id of old) txn.update(path(id), { status: "CANCELED", version: 2, changedAt: Date.now() });
    for (const [id, source] of created) {
      txn.set(path(id), { ...plannedIntake(), scheduleId: id, occurrenceId: id, medicationId: source, prescriptionId: source });
    }
    txn.set(doc(db, ...transitionPath), record);
  });
}

test("C17 a full ChangeSet commits for the owner and a MEDICATION writer, with its record", async () => {
  const sources = Array.from({ length: 10 }, (_, i) => `rx-${i}`);
  const old = Array.from({ length: 40 }, (_, i) => `old-${i}`);
  for (const uid of ["owner", "issuer"]) {
    await environment.clearFirestore();
    await seedDoses(old, sources);
    await environment.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await setDoc(doc(db, ...profile), { ownerAccountId: "owner" });
      await grant(db, "issuer", "PROFILE", profile[1], { MEDICATION: ["READ", "WRITE"] });
    });
    const created = old.map((_, i) => [`new-${i}`, sources[i % 10]]);
    await assertSucceeds(applyChangeSet(uid, old, created, { ...transitionRecord(uid, 10), sourceIds: sources }));
    assert.equal((await getDoc(access(uid, [...profile, "medication_intakes", "old-39"]))).data().status, "CANCELED");
    assert.equal((await getDoc(access(uid, transitionPath))).data().lines.length, 10);
  }
});

test("C17 one rejected dose rolls the whole ChangeSet back", async () => {
  await seedDoses(["keep-1", "keep-2"]);
  await assertFails(applyChangeSet("owner", ["keep-1", "keep-2"], [["new-1", "rx"], ["new-2", "missing-rx"]]));
  for (const id of ["keep-1", "keep-2"]) {
    assert.equal((await getDoc(access("owner", [...profile, "medication_intakes", id]))).data().status, "SCHEDULED");
  }
  assert.equal((await getDoc(access("owner", [...profile, "medication_intakes", "new-1"]))).exists(), false);
  assert.equal((await getDoc(access("owner", transitionPath))).exists(), false);
});

test("C17 the record is immutable, well formed and needs MEDICATION WRITE", async () => {
  const record = transitionRecord("owner");
  await assertFails(setDoc(access("caregiver", transitionPath), transitionRecord("caregiver")));
  await assertFails(getDoc(access("stock", transitionPath)));
  await assertFails(setDoc(access("owner", [...profile, "medication_transitions", "latest"]), record));
  for (const change of [{ appliedBy: "issuer" }, { digest: "x" }, { lines: [] }, { sourceIds: [] }, { extra: true },
    { lines: transitionRecord("owner", 11).lines }]) {
    await assertFails(setDoc(access("owner", transitionPath), { ...record, ...change }));
  }
  await assertSucceeds(setDoc(access("owner", transitionPath), record));
  await assertSucceeds(getDoc(access("caregiver", transitionPath)));
  await assertFails(updateDoc(access("owner", transitionPath), { digest: "c".repeat(64) }));
  await assertFails(setDoc(access("owner", transitionPath), record));
});

// C04 CorrectionEvent (#126)
const RECORD_FIELDS = ["recordedAt", "recordedBy", "selfReported", "stockDeducted", "stockPosting", "movementId"];

function correctDose(uid, id, { useStock = true, returnCounted = false, reason = "Bấm nhầm", entry = {}, row = {}, reversal = {}, stock = {}, skip = [] } = {}) {
  const db = environment.authenticatedContext(uid).firestore();
  return runTransaction(db, async txn => {
    const rowRef = doc(db, ...intakePath(id));
    const old = (await txn.get(rowRef)).data();
    let posted = old.movementId != null && useStock;
    let counted = false;
    if (posted) {
      const source = (await txn.get(doc(db, ...household, "inventory", old.movementId))).data();
      const lotRef = doc(db, ...household, "inventory", source.lot);
      const current = (await txn.get(lotRef)).data();
      counted = !returnCounted && (source.lastStocktakeId ?? null) !== (current.lastStocktakeId ?? null);
      posted = !counted;
      if (counted) skip = [...skip, "lot", "reversal"];
      const before = current.quantityMicros;
      const after = before + source.amountMicros;
      const reversalId = "correction-" + old.movementId;
      if (!skip.includes("lot")) {
        txn.update(lotRef, {
          quantity: String(after / 1_000_000), quantityMicros: after, changedAt: Date.now(), lastMovementId: reversalId, ...stock,
        });
      }
      if (!skip.includes("reversal")) {
        txn.set(doc(db, ...household, "inventory", reversalId), {
          g2Kind: "intakeReversal", reverses: old.movementId, lot: source.lot, quantity: source.quantity, unit: source.unit,
          changedAt: Date.now(), amountMicros: source.amountMicros, beforeMicros: before, afterMicros: after, ...reversal,
        });
      }
    }
    if (skip.includes("intake")) return;
    txn.update(rowRef, {
      status: "SCHEDULED", version: old.version + 1, changedAt: Date.now(),
      ...Object.fromEntries(RECORD_FIELDS.map(field => [field, deleteField()])),
      corrections: [...(old.corrections ?? []), {
        version: old.version, reason, correctedAt: Date.now(), correctedBy: uid, recordedAt: old.recordedAt ?? null,
        recordedBy: old.recordedBy ?? null, selfReported: old.selfReported ?? null, stockPosting: old.stockPosting ?? null,
        movementId: old.movementId ?? null, reversal: old.movementId == null ? "NONE"
          : counted ? "COUNTED" : posted ? "POSTED" : "PENDING", ...entry,
      }],
      ...row,
    });
  });
}

/** Confirms a dose that was corrected before. */
function confirmAgain(uid, id, { movementId, held = false } = {}) {
  const db = environment.authenticatedContext(uid).firestore();
  return runTransaction(db, async txn => {
    const rowRef = doc(db, ...intakePath(id));
    const old = (await txn.get(rowRef)).data();
    const next = movementId ?? `movement-${id}-v${old.version + 1}`;
    if (!held) {
      const lotRef = doc(db, ...lot);
      const stock = (await txn.get(lotRef)).data();
      const before = stock.quantityMicros;
      const after = before - amount;
      txn.update(lotRef, { quantity: String(after / 1_000_000), quantityMicros: after, lastMovementId: next });
      txn.set(doc(db, ...household, "g2_intake_postings", next), { profileId: profile[1], occurrenceId: id });
      txn.set(doc(db, ...household, "inventory", next), {
        g2Kind: "intakeMovement", lot: lotRef.id, quantity: "1.25", unit: "unit", changedAt: Date.now(),
        beforeMicros: before, afterMicros: after, amountMicros: amount, lastStocktakeId: stock.lastStocktakeId ?? null,
      });
    }
    txn.update(rowRef, { ...recordedIntake(uid, "POSTED"), version: old.version + 1, movementId: next });
  });
}

const stockMicros = async () => (await getDoc(access("stock", lot))).data().quantityMicros;
const doseRow = async id => (await getDoc(access("caregiver", intakePath(id)))).data();

test("C04 a correction needs a reason, keeps the withdrawn record and gives the stock back once", async () => {
  await seedLastStock(["dose"]);
  assert.equal(await confirmFromDifferentClient("caregiver", "dose"), "POSTED");
  assert.equal(await stockMicros(), 0);
  const recorded = await doseRow("dose");

  for (const reason of ["", "   ", " Bấm nhầm", "x".repeat(201), 5]) await assertFails(correctDose("second", "dose", { reason }));
  await assertFails(correctDose("helper", "dose"));
  await assertFails(correctDose("second", "dose", { entry: { recordedBy: "second" } }));
  await assertFails(correctDose("second", "dose", { entry: { recordedAt: 1 } }));
  await assertFails(correctDose("second", "dose", { entry: { correctedBy: "caregiver" } }));
  await assertFails(correctDose("second", "dose", { entry: { reversal: "NONE" } }));
  await assertFails(correctDose("second", "dose", { row: { dueAt: recorded.dueAt + 1 } }));
  await assertFails(correctDose("second", "dose", { row: { recordedBy: "caregiver" } }));
  await assertFails(correctDose("second", "dose", { row: { status: "CANCELED" } }));
  assert.equal(await stockMicros(), 0);
  assert.deepEqual(await doseRow("dose"), recorded);

  await assertSucceeds(correctDose("second", "dose"));
  assert.equal(await stockMicros(), amount);
  const open = await doseRow("dose");
  assert.equal(open.status, "SCHEDULED");
  assert.equal(open.version, 3);
  assert.ok(RECORD_FIELDS.every(field => !(field in open)));
  assert.equal(open.corrections.length, 1);
  assert.equal(open.corrections[0].recordedBy, "caregiver");
  assert.equal(open.corrections[0].movementId, "movement-dose");
  // The household sees the amount but not the reason or the profile.
  const reversal = (await getDoc(access("stock", [...household, "inventory", "correction-movement-dose"]))).data();
  assert.ok(!("reason" in reversal) && !("profileId" in reversal));

  await assertFails(correctDose("second", "dose"));
  await assertFails(updateDoc(access("caregiver", intakePath("dose")), { corrections: [] }));
  assert.equal(await stockMicros(), amount);
});

test("C05 a reversal commits only with its correction and the exact amount", async () => {
  await seedLastStock(["dose"]);
  await confirmFromDifferentClient("caregiver", "dose");
  await assertFails(correctDose("second", "dose", { skip: ["intake"] }));
  await assertFails(correctDose("second", "dose", { skip: ["reversal"] }));
  await assertFails(correctDose("second", "dose", { skip: ["lot"] }));
  await assertFails(correctDose("second", "dose", { skip: ["lot", "reversal"] }));
  await assertFails(correctDose("second", "dose", { entry: { reversal: "PENDING" } }));
  await assertFails(correctDose("second", "dose", { reversal: { amountMicros: 2 * amount, quantity: "2.5", afterMicros: 2 * amount }, stock: { quantity: "2.5", quantityMicros: 2 * amount } }));
  await assertFails(correctDose("second", "dose", { reversal: { reason: "Bấm nhầm" } }));
  await assertFails(correctDose("second", "dose", { stock: { location: "Elsewhere" } }));
  assert.equal(await stockMicros(), 0);
  // The lot may expire after the dose: the ledger still has to add up.
  await environment.withSecurityRulesDisabled(context => updateDoc(doc(context.firestore(), ...lot), { expiresAt: Date.now() - 1 }));
  await assertSucceeds(correctDose("second", "dose"));
  assert.equal(await stockMicros(), amount);
});

test("C04/C05 a corrected dose can be confirmed and corrected again with its own movements", async () => {
  await seedLastStock(["dose"]);
  await confirmFromDifferentClient("caregiver", "dose");
  await assertSucceeds(correctDose("caregiver", "dose"));
  await assertFails(confirmAgain("caregiver", "dose", { movementId: "movement-dose-v9" }));
  await assertSucceeds(confirmAgain("caregiver", "dose"));
  assert.equal(await stockMicros(), 0);
  await assertSucceeds(correctDose("second", "dose", { reason: "Sai người" }));
  assert.equal(await stockMicros(), amount);
  const { corrections } = await doseRow("dose");
  assert.deepEqual(corrections.map(entry => [entry.version, entry.reason, entry.movementId]),
    [[2, "Bấm nhầm", "movement-dose"], [4, "Sai người", "movement-dose-v4"]]);
});

test("C04 a correction without household rights leaves the stock to reconcile and cannot take it twice", async () => {
  await seedLastStock(["dose"], { quantity: "2.5", initialQuantity: "2.5", quantityMicros: 2 * amount, initialQuantityMicros: 2 * amount });
  await confirmFromDifferentClient("caregiver", "dose");
  await environment.withSecurityRulesDisabled(context => updateDoc(
    doc(context.firestore(), "profile_grants", "HOUSEHOLD__" + household[1] + "__second"), { status: "REVOKED" },
  ));
  await assertFails(correctDose("second", "dose"));
  await assertSucceeds(correctDose("second", "dose", { useStock: false }));
  assert.equal((await doseRow("dose")).corrections[0].reversal, "PENDING");
  assert.equal(await stockMicros(), amount);
  // Canceled, the dose could never return its stock.
  const cancel = version => updateDoc(access("owner", intakePath("dose")), { status: "CANCELED", version, changedAt: Date.now() });
  await assertFails(cancel(4));
  await assertFails(confirmAgain("caregiver", "dose"));
  await assertSucceeds(confirmAgain("second", "dose", { held: true, movementId: "movement-dose" }));
  assert.equal(await stockMicros(), amount);
  // The record holds the first movement again, so someone with household rights can now give it back.
  await assertSucceeds(correctDose("caregiver", "dose"));
  assert.equal(await stockMicros(), 2 * amount);
  await assertSucceeds(cancel(6));
});

test("C05 a stale correction is denied like a missing right, and works on fresh data", async () => {
  await seedLastStock(["dose", "other"], { quantity: "2.5", initialQuantity: "2.5", quantityMicros: 2 * amount, initialQuantityMicros: 2 * amount });
  await confirmFromDifferentClient("caregiver", "dose");
  await confirmFromDifferentClient("caregiver", "other");
  // The balance another device has just changed: this is what the app has to tell apart from revoked rights.
  await assertFails(correctDose("second", "dose", {
    reversal: { beforeMicros: amount, afterMicros: 2 * amount }, stock: { quantity: "2.5", quantityMicros: 2 * amount },
  }));
  await assertSucceeds(correctDose("caregiver", "other"));
  await assertSucceeds(correctDose("second", "dose"));
  assert.equal(await stockMicros(), 2 * amount);
});

test("C04 correcting a record that took no stock changes nothing in the household", async () => {
  await seedLastStock(["dose"]);
  assert.equal(await confirmFromDifferentClient("caregiver", "dose", false), "PENDING");
  await assertFails(correctDose("second", "dose", { entry: { reversal: "POSTED" } }));
  await assertSucceeds(correctDose("second", "dose"));
  assert.equal((await doseRow("dose")).corrections[0].reversal, "NONE");
  assert.equal(await stockMicros(), amount);
});

test("C04 two clients correcting one record give the stock back once", async () => {
  await seedLastStock(["dose"]);
  await confirmFromDifferentClient("caregiver", "dose");
  const results = await Promise.allSettled([correctDose("caregiver", "dose"), correctDose("second", "dose")]);
  assert.equal(results.filter(result => result.status === "fulfilled").length, 1);
  assert.equal((await doseRow("dose")).corrections.length, 1);
  assert.equal(await stockMicros(), amount);
});

// Stocktake between a mistaken record and its correction (#138)
const countLot = (uid, id, before, after) => applyStock(uid, id, stockMove("STOCKTAKE", before, after, { reason: "Đếm lại" }));

test("C04/C05 a lot counted after the mistaken record keeps the counted balance", async () => {
  await seedLastStock(["dose", "later"], { quantity: "10", quantityMicros: 10_000_000 });
  await confirmFromDifferentClient("caregiver", "dose");
  assert.equal(await stockMicros(), 10_000_000 - amount);
  // Not counted yet: nobody can claim it, or the stock would never come back.
  await assertFails(correctDose("second", "dose", { skip: ["lot", "reversal"], entry: { reversal: "COUNTED" } }));
  await assertSucceeds(countLot("stock", "count", 10_000_000 - amount, 10_000_000));

  await assertFails(correctDose("second", "dose", { returnCounted: true }));
  await assertFails(correctDose("second", "dose", { entry: { reversal: "POSTED" } }));
  await assertFails(correctDose("second", "dose", { entry: { reversal: "NONE" } }));
  await assertSucceeds(correctDose("second", "dose"));
  assert.equal(await stockMicros(), 10_000_000);
  assert.equal((await doseRow("dose")).corrections[0].reversal, "COUNTED");
  assert.equal((await getDoc(access("stock", [...household, "inventory", "correction-movement-dose"]))).exists(), false);

  // Records made after the count give their stock back as before.
  await assertSucceeds(confirmAgain("caregiver", "dose"));
  assert.equal(await stockMicros(), 10_000_000 - amount);
  await assertSucceeds(correctDose("second", "dose", { reason: "Sai người" }));
  await confirmFromDifferentClient("caregiver", "later");
  await assertSucceeds(correctDose("second", "later"));
  assert.equal(await stockMicros(), 10_000_000);
  assert.deepEqual((await doseRow("dose")).corrections.map(entry => entry.reversal), ["COUNTED", "POSTED"]);
});

test("C04 COUNTED needs household WRITE; without it the stock still waits", async () => {
  await seedLastStock(["dose"], { quantity: "10", quantityMicros: 10_000_000 });
  await confirmFromDifferentClient("caregiver", "dose");
  await assertSucceeds(countLot("stock", "count", 10_000_000 - amount, 10_000_000));
  await environment.withSecurityRulesDisabled(context => updateDoc(
    doc(context.firestore(), "profile_grants", "HOUSEHOLD__" + household[1] + "__second"), { status: "REVOKED" },
  ));
  await assertFails(correctDose("second", "dose", { useStock: false, entry: { reversal: "COUNTED" } }));
  await assertSucceeds(correctDose("second", "dose", { useStock: false }));
  assert.equal(await stockMicros(), 10_000_000);
  // The count already put the held dose back, so taking it now leaves the lot once more, with its own movement.
  await assertSucceeds(confirmAgain("caregiver", "dose"));
  assert.equal(await stockMicros(), 10_000_000 - amount);
  assert.equal((await doseRow("dose")).movementId, "movement-dose-v4");
});

test("C05 only a stocktake sets the count mark and a movement cannot fake it", async () => {
  await seedLastStock(["dose"], { quantity: "10", quantityMicros: 10_000_000 });
  await assertFails(applyStock("stock", "t1", stockMove("TRANSFER", 10_000_000, 10_000_000, { toLocation: "Tủ B" }),
    { location: "Tủ B", lastStocktakeId: "stock-t1" }));
  const count = stockMove("STOCKTAKE", 10_000_000, 9_000_000, { reason: "Đếm lại" });
  await assertFails(applyStock("stock", "c1", count, { lastStocktakeId: "stock-other" }));
  await assertFails(applyStock("stock", "c1", count, { lastStocktakeId: null }));
  await assertSucceeds(applyStock("stock", "c1", count));
  await assertFails(applyIssue("issuer", "i1", 9_000_000, 8_000_000, { lastStocktakeId: null }));
  await assertSucceeds(applyIssue("issuer", "i1", 9_000_000, 8_000_000));
  assert.equal((await getDoc(access("stock", lot))).data().lastStocktakeId, "stock-c1");
  // A record made after the count has to say so.
  await assertFails(confirmFromDifferentClient("caregiver", "dose", true, { lastStocktakeId: null }));
  await assertSucceeds(confirmFromDifferentClient("caregiver", "dose"));
  const saved = (await getDoc(access("stock", movementPath("dose")))).data();
  assert.equal(saved.lastStocktakeId, "stock-c1");
});
