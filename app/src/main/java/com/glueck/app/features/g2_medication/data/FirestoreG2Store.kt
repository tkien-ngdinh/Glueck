package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await

@Singleton
internal class FirestoreG2Store @Inject constructor(
    private val db: FirebaseFirestore,
    private val access: G2Access,
) {
    val changes = MutableStateFlow(0L)

    suspend fun saveImport(entry: MedicationImport) {
        if (!validDocumentId(entry.id)) throw ContractError.Conflict()
        val caller = access.session.value
        access.require(entry.profileId, CareScope.MEDICATION, CareAction.WRITE)
        val receipt = entry.kind == ImportKind.RECEIPT
        val scope = if (receipt) CareScope.HOUSEHOLD_INVENTORY else CareScope.MEDICATION
        val target = if (receipt) entry.householdId ?: throw ContractError.Conflict() else entry.profileId
        authorized(target, scope, CareAction.WRITE) { session, _ ->
            access.requireCurrentSession(caller)
            val ref = prescriptionCollection(entry.profileId).document(entry.id)
            val fields = mapOf(
                G2_KIND to if (receipt) RECEIPT_IMPORT else PRESCRIPTION,
                "product" to entry.product.fields(),
                "requestId" to entry.id, "lineId" to entry.lineId,
                "certificate" to entry.evidence?.fields(),
            )
            if (receipt) saveReceiptImport(ref, target, entry, fields, session)
            else create(ref, fields, session, legacyMissing = setOf("requestId", "lineId"))
        }
    }

    private suspend fun saveReceiptImport(
        ref: DocumentReference,
        householdId: String,
        entry: MedicationImport,
        fields: Map<String, Any?>,
        session: UserSession,
    ) {
        val draft = inventory(householdId).document(entry.id)
        val draftFields = mapOf(
            G2_KIND to PURCHASE, "product" to entry.product.fields(),
            "requestId" to entry.id, "lineId" to entry.lineId, "requestProof" to receiptProof(entry),
        )
        val confirmedFields = fields + ("householdId" to householdId)
        val job = currentCoroutineContext()[Job]
        db.runTransaction { txn ->
            val confirmed = txn.get(ref)
            val purchase = txn.get(draft)
            if (confirmed.exists() && !confirmed.matches(confirmedFields)) throw ContractError.Conflict()
            if (purchase.exists() && !purchase.matches(draftFields, setOf("requestId", "lineId", "requestProof"))) {
                throw ContractError.Conflict()
            }
            job?.ensureActive()
            access.requireCurrentSession(session)
            val savedAt = System.currentTimeMillis()
            if (!confirmed.exists()) txn.set(ref, confirmedFields + ("savedAt" to savedAt))
            if (!purchase.exists()) txn.set(draft, draftFields + ("savedAt" to savedAt))
        }.await()
    }

    suspend fun prescriptions(profileId: String): List<SavedPrescription> =
        authorized(profileId, CareScope.MEDICATION, CareAction.READ) { _, _ ->
            prescriptionCollection(profileId).typed(PRESCRIPTION).map(DocumentSnapshot::prescription)
        }

    suspend fun prescription(profileId: String, id: String): SavedPrescription =
        saved(profileId, CareScope.MEDICATION, PRESCRIPTION, id, ::prescriptionCollection).prescription()

    suspend fun receipt(householdId: String, id: String): SavedReceipt =
        saved(householdId, CareScope.HOUSEHOLD_INVENTORY, PURCHASE, id, ::inventory)
            .let { SavedReceipt(it.id, it.product(), it.number("savedAt")) }

    suspend fun appliedTransition(profileId: String, id: String): AppliedTransition =
        saved(profileId, CareScope.MEDICATION, TRANSITION, id, ::transitionCollection).transition()

    suspend fun vaccination(profileId: String, id: String): SavedVaccination =
        saved(profileId, CareScope.VACCINATION, VACCINATION, id, ::vaccinationsFor).vaccination()

    private suspend fun saved(
        targetId: String, scope: CareScope, kind: String, id: String, collection: (String) -> CollectionReference,
    ): DocumentSnapshot = authorized(targetId, scope, CareAction.READ) { _, _ ->
        if (!validDocumentId(id)) throw ContractError.Conflict()
        collection(targetId).document(id).get(Source.SERVER).await()
            .takeIf { it.getString(G2_KIND) == kind } ?: throw ContractError.NotFound()
    }

    suspend fun intakes(profileId: String): List<SavedIntake> =
        authorized(profileId, CareScope.MEDICATION, CareAction.READ) { _, _ ->
            intakeCollection(profileId).typed(INTAKE).map(DocumentSnapshot::intake)
        }

    suspend fun intake(profileId: String, id: String): SavedIntake =
        authorized(profileId, CareScope.MEDICATION, CareAction.READ) { _, _ ->
            if (!validDocumentId(id)) throw ContractError.Conflict()
            intakeCollection(profileId).document(id).get(Source.SERVER).await().requiredIntake()
        }

    suspend fun createIntake(profileId: String, input: ScheduleInput) {
        if (!validDocumentId(input.id) || !validDocumentId(input.prescriptionId)) throw ContractError.Conflict()
        authorized(profileId, CareScope.MEDICATION, CareAction.WRITE) { session, _ ->
            val ref = intakeCollection(profileId).document(input.id)
            val identity = mapOf(
                G2_KIND to INTAKE, "prescriptionId" to input.prescriptionId, "doseText" to input.doseText,
                "allocation" to input.allocation?.fields(), "scheduledAt" to input.dueAt,
            )
            val allocation = input.allocation
            if (allocation != null && (allocation.quantity.g2Micros()?.let { it > 0 } != true ||
                    allocation.unit.isBlank() || !validDocumentId(allocation.lotId))
            ) throw ContractError.Conflict()
            if (allocation != null) {
                // C02 is suspend work: resolve it before the retryable SDK callback.
                access.require(allocation.householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
            }
            val prescriptionRef = prescriptionCollection(profileId).document(input.prescriptionId)
            val lotRef = allocation?.let { inventory(it.householdId).document(it.lotId) }
            val job = currentCoroutineContext()[Job]
            access.requireCurrentSession(session)
            db.runTransaction { txn ->
                job?.ensureActive()
                access.requireCurrentSession(session)
                val current = txn.get(ref)
                job?.ensureActive()
                access.requireCurrentSession(session)
                if (current.exists()) {
                    if (!current.matches(identity, scheduleIdentity = true)) throw ContractError.Conflict()
                    // Replay must remain valid after a schedule edit or the linked lot expires.
                    return@runTransaction
                }
                val prescription = txn.get(prescriptionRef)
                val stock = lotRef?.let(txn::get)
                job?.ensureActive()
                access.requireCurrentSession(session)
                if (prescription.getString(G2_KIND) != PRESCRIPTION) throw ContractError.NotFound()
                val source = prescription.prescription()
                val now = System.currentTimeMillis()
                requireFutureTime(input.dueAt, now)
                if (allocation != null) {
                    if (stock?.getString(G2_KIND) != LOT) throw ContractError.Conflict()
                    val lot = stock.lot()
                    if (lot.expiresAtEpochMillis <= now || lot.unit != allocation.unit ||
                        !sameProduct(source.product, lot.product)
                    ) throw ContractError.Conflict()
                }
                job?.ensureActive()
                access.requireCurrentSession(session)
                txn.set(ref, identity + newIntakeFields(source, input.id, input.dueAt, now))
            }.await()
        }
    }

    private fun newIntakeFields(source: SavedPrescription, id: String, dueAt: Long, now: Long) = mapOf(
        "sourceAt" to source.savedAt, "product" to source.product.fields(), "medicationId" to source.id,
        "scheduleId" to id, "occurrenceId" to id, "scheduleZoneId" to SCHEDULE_ZONE, "dueAt" to dueAt, "version" to 1L,
        "status" to MedicationOccurrenceStatus.SCHEDULED.name, "changedAt" to now, "savedAt" to now,
    )

    suspend fun transitions(profileId: String): List<AppliedTransition> =
        authorized(profileId, CareScope.MEDICATION, CareAction.READ) { _, _ ->
            transitionCollection(profileId).typed(TRANSITION).map(DocumentSnapshot::transition)
        }

    /** Display name and household of the profile. Reading them needs PROFILE_CORE, which a MEDICATION grant may lack. */
    suspend fun profileHeader(profileId: String): Pair<String?, String?> =
        authorized(profileId, CareScope.MEDICATION, CareAction.READ) { _, _ ->
            val saved = profile(profileId).get(Source.SERVER).await()
            saved.getString("displayName") to saved.getString("householdId")
        }

    /** C17: cancels, creates and records one ChangeSet in a single transaction, at most once per ChangeSet ID. */
    suspend fun applyTransition(profileId: String, command: G2WriteCommand.Transition) {
        authorized(profileId, CareScope.MEDICATION, CareAction.WRITE) { session, _ ->
            if (!validDocumentId(command.changeSetId)) throw ContractError.Conflict()
            val record = transitionCollection(profileId).document(command.changeSetId)
            // A transaction cannot query, so a dose added since the review is looked up right before it.
            if (!record.get(Source.SERVER).await().exists() &&
                !command.covers(intakeCollection(profileId).typed(INTAKE).map(DocumentSnapshot::intake), System.currentTimeMillis())
            ) throw ContractError.Conflict()
            val job = currentCoroutineContext()[Job]
            access.requireCurrentSession(session)
            try {
                db.runTransaction { txn ->
                    runTransition(FirestoreTransition(profileId, txn), command, session.uid, System.currentTimeMillis()) {
                        job?.ensureActive()
                        access.requireCurrentSession(session)
                    }
                }.await()
            } catch (error: FirebaseFirestoreException) {
                // When another device commits first, the rules deny these stale writes before Firestore reports a conflict.
                if (error.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw error
                val saved = record.get(Source.SERVER).await().takeIf(DocumentSnapshot::exists)?.transition() ?: throw error
                if (saved.digest != command.digest()) throw ContractError.Conflict()
            }
        }
    }

    private inner class FirestoreTransition(private val profileId: String, private val txn: Transaction) : TransitionTransaction {
        override fun applied(id: String) = txn.get(transitionCollection(profileId).document(id))
            .takeIf(DocumentSnapshot::exists)?.transition()

        override fun source(id: String) = txn.get(prescriptionCollection(profileId).document(id))
            .takeIf { it.getString(G2_KIND) == PRESCRIPTION }?.prescription()

        override fun dose(id: String) = txn.get(intakeCollection(profileId).document(id))
            .takeIf { it.getString(G2_KIND) == INTAKE }?.intake()

        override fun cancel(dose: SavedIntake, now: Long) {
            txn.update(intakeCollection(profileId).document(dose.occurrence.occurrenceId), mapOf(
                "status" to MedicationOccurrenceStatus.CANCELED.name, "version" to dose.occurrence.scheduleVersion + 1,
                "changedAt" to now,
            ))
        }

        override fun create(dose: NewDose, now: Long) {
            txn.set(intakeCollection(profileId).document(dose.id), mapOf(
                G2_KIND to INTAKE, "prescriptionId" to dose.source.id, "doseText" to dose.doseText,
                "allocation" to dose.allocation?.fields(), "scheduledAt" to dose.dueAt,
            ) + newIntakeFields(dose.source, dose.id, dose.dueAt, now))
        }

        override fun record(transition: AppliedTransition) {
            txn.set(transitionCollection(profileId).document(transition.id), transition.fields())
        }
    }

    suspend fun reviseIntake(profileId: String, command: G2WriteCommand.ScheduleChange) {
        authorized(profileId, CareScope.MEDICATION, CareAction.WRITE) { session, _ ->
            if (!validDocumentId(command.occurrenceId) || !validG2Version(command.version)) {
                throw ContractError.Conflict()
            }
            val ref = intakeCollection(profileId).document(command.occurrenceId)
            val job = currentCoroutineContext()[Job]
            db.runTransaction { txn ->
                val snapshot = txn.get(ref)
                val current = snapshot.requiredIntake()
                val row = current.occurrence
                val chosenTime = command.scheduledAt
                val targetStatus = if (chosenTime == null) MedicationOccurrenceStatus.CANCELED
                    else MedicationOccurrenceStatus.SCHEDULED
                job?.ensureActive()
                access.requireCurrentSession(session)
                if (row.scheduleVersion == command.version + 1 && row.status == targetStatus &&
                    (chosenTime == null || (row.scheduledAtEpochMillis == chosenTime &&
                        row.dueAtEpochMillis == chosenTime && row.doseText == command.dose))
                ) return@runTransaction
                requireOpen(current, command.version)
                // A canceled dose can no longer give its stock back, so the lot has to be settled first.
                if (chosenTime == null && current.heldMovementId != null) throw ContractError.Conflict()
                val now = System.currentTimeMillis()
                val change = mutableMapOf<String, Any?>(
                    "status" to targetStatus.name, "version" to command.version + 1, "changedAt" to now,
                )
                if (chosenTime != null) {
                    requireFutureTime(chosenTime, now)
                    change.putAll(mapOf("scheduledAt" to chosenTime, "dueAt" to chosenTime, "doseText" to command.dose))
                    if (!snapshot.contains("scheduleOrigin")) {
                        change["scheduleOrigin"] = mapOf("scheduledAt" to row.scheduledAtEpochMillis, "doseText" to row.doseText)
                    }
                }
                job?.ensureActive()
                access.requireCurrentSession(session)
                txn.update(ref, change)
            }.await()
        }
    }

    suspend fun confirm(profileId: String, id: String, version: Long) {
        authorized(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE) { session, decision ->
            if (!validDocumentId(id) || !validG2Version(version)) throw ContractError.Conflict()
            val ref = intakeCollection(profileId).document(id)
            val current = ref.get(Source.SERVER).await().requiredIntake()
            if (current.wasConfirmedAt(version)) return@authorized
            requireOpen(current, version)
            val allocation = current.allocation
            val useStock = allocation != null && g2Result {
                access.require(allocation.householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
                access.require(allocation.householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE)
            }.isSuccess
            try {
                commitIntake(profileId, ref, session, decision.role, version, allocation.takeIf { useStock })
            } catch (error: FirebaseFirestoreException) {
                // Revocation of the household grant must not discard a valid intake.
                if (!useStock || error.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw error
                val refreshed = access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE)
                commitIntake(profileId, ref, session, refreshed.role, version, null)
            }
        }
    }

    private suspend fun commitIntake(
        profileId: String,
        ref: DocumentReference,
        session: UserSession,
        role: CareRole,
        version: Long,
        permittedAllocation: IntakeAllocation?,
    ) {
        val job = currentCoroutineContext()[Job]
        db.runTransaction { txn ->
            val current = txn.get(ref).requiredIntake()
            val occurrence = current.occurrence
            job?.ensureActive()
            access.requireCurrentSession(session)
            if (current.wasConfirmedAt(version)) return@runTransaction
            requireOpen(current, version)
            val now = System.currentTimeMillis()
            val allocation = permittedAllocation?.takeIf { it == current.allocation }
            // The lot still counts this dose when a correction could not give the stock back, unless it was counted since.
            val held = current.heldMovementId?.takeUnless { id ->
                allocation != null && inventory(allocation.householdId).let { items ->
                    countedSince(txn.get(items.document(id)), txn.get(items.document(allocation.lotId)))
                }
            }
            val lotRef = allocation?.takeIf { held == null }?.let { inventory(it.householdId).document(it.lotId) }
            val lotSnapshot = lotRef?.let { txn.get(it) }?.takeIf { it.getString(G2_KIND) == LOT }
            val lot = lotSnapshot?.let { snapshot -> runCatching { snapshot.lot() }.getOrNull() }
            val before = lot?.quantity?.g2Micros()
            val amount = allocation?.quantity?.g2Micros()
            val deduct = allocation != null && lot != null && before != null && amount != null &&
                eligibleDeduction(lot, allocation, occurrence.product, now)
            val movementId = if (deduct) current.nextMovementId(version) else null
            val movementRef = if (movementId != null) inventory(requireNotNull(allocation).householdId).document(movementId) else null
            if (movementRef != null && txn.get(movementRef).exists()) throw ContractError.Conflict()

            job?.ensureActive()
            access.requireCurrentSession(session)
            if (deduct) {
                val remaining = before - amount
                txn.update(lotRef, "quantity", remaining.g2Quantity().toPlainString(),
                    "quantityMicros", remaining, "changedAt", now, "lastMovementId", movementId)
                val postingRef = db.collection("households").document(allocation.householdId)
                    .collection("g2_intake_postings").document(requireNotNull(movementId))
                txn.set(postingRef, mapOf("profileId" to profileId, "occurrenceId" to occurrence.occurrenceId))
                txn.set(
                    requireNotNull(movementRef),
                    mapOf(
                        G2_KIND to MOVEMENT, "lot" to lot.lotId, "quantity" to amount.g2Quantity().toPlainString(),
                        "amountMicros" to amount, "beforeMicros" to before, "afterMicros" to remaining,
                        "unit" to allocation.unit, "changedAt" to now,
                        LAST_STOCKTAKE to lotSnapshot.getString(LAST_STOCKTAKE),
                    ),
                )
            }
            val posting = when {
                deduct || held != null -> StockPosting.POSTED
                !current.allocationPresent -> StockPosting.UNLINKED
                else -> StockPosting.PENDING
            }
            txn.update(
                ref, "status", MedicationOccurrenceStatus.RECORDED.name, "version", version + 1,
                "recordedAt", now, "changedAt", now, "recordedBy", session.uid,
                "selfReported", role == CareRole.OWNER, "stockDeducted", posting == StockPosting.POSTED,
                "stockPosting", posting.name, "movementId", movementId ?: held,
            )
        }.await()
    }

    /** C04 CorrectionEvent (#126). Without household rights the correction is saved and the stock stays to reconcile. */
    suspend fun correct(profileId: String, command: G2WriteCommand.Correction) {
        val reason = correctionReason(command.reason)
        authorized(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE) { session, _ ->
            if (!validDocumentId(command.occurrenceId) || !validG2Version(command.version)) throw ContractError.Conflict()
            val ref = intakeCollection(profileId).document(command.occurrenceId)
            val current = ref.get(Source.SERVER).await().requiredIntake()
            if (current.wasCorrected(command.version, reason)) return@authorized
            val household = current.allocation?.householdId?.takeIf { current.movementId != null }
            commitWithStock(
                mayUseStock = {
                    access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE)
                    household != null && access.mayWriteStock(household)
                },
                denied = { (it as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED },
            ) { useStock -> commitCorrection(ref, session, command.version, reason, useStock) }
        }
    }

    private suspend fun commitCorrection(
        ref: DocumentReference, session: UserSession, version: Long, reason: String, useStock: Boolean,
    ) {
        val job = currentCoroutineContext()[Job]
        db.runTransaction { txn ->
            val current = txn.get(ref).requiredIntake()
            job?.ensureActive()
            access.requireCurrentSession(session)
            if (current.wasCorrected(version, reason)) return@runTransaction
            if (current.occurrence.status != MedicationOccurrenceStatus.RECORDED ||
                current.occurrence.scheduleVersion != version || current.corrections.size >= MAX_CORRECTIONS
            ) throw ContractError.Conflict()
            val now = System.currentTimeMillis()
            val movementId = current.movementId
            val items = current.allocation?.takeIf { useStock && movementId != null }?.let { inventory(it.householdId) }
            val movementSnapshot = if (items != null && movementId != null) txn.get(items.document(movementId)) else null
            val lotSnapshot = movementSnapshot?.let { txn.get(items!!.document(it.text("lot"))) }
            val counted = movementSnapshot != null && lotSnapshot != null && countedSince(movementSnapshot, lotSnapshot)
            if (items != null && movementId != null && movementSnapshot != null && lotSnapshot != null && !counted) {
                val movement = movementSnapshot.stockMovement()
                val lotRef = lotSnapshot.reference
                val reversalRef = items.document(reversalId(movementId))
                val lot = lotSnapshot.lotBalance()
                if (txn.get(reversalRef).exists() || movement.unit != lot.unit) throw ContractError.Conflict()
                val amount = movement.amount.g2Micros() ?: throw ContractError.Conflict()
                val after = (lot.quantityMicros + amount).also { it.g2Quantity().g2Micros() ?: throw ContractError.Conflict() }
                job?.ensureActive()
                access.requireCurrentSession(session)
                txn.update(lotRef, "quantity", after.g2Quantity().toPlainString(), "quantityMicros", after,
                    "changedAt", now, "lastMovementId", reversalRef.id)
                // The reason is health information: it stays on the profile side.
                txn.set(reversalRef, mapOf(
                    G2_KIND to INTAKE_REVERSAL, "reverses" to movementId, "lot" to movement.lotId,
                    "quantity" to movement.amount.toPlainString(), "amountMicros" to amount,
                    "beforeMicros" to lot.quantityMicros, "afterMicros" to after, "unit" to lot.unit, "changedAt" to now,
                ))
            }
            val correction = IntakeCorrection(
                version, reason, now, session.uid, current.recordedAt ?: throw ContractError.Conflict(), current.recordedBy,
                current.selfReported, current.stockPosting, movementId,
                when {
                    movementId == null -> StockReversal.NONE
                    counted -> StockReversal.COUNTED
                    items != null -> StockReversal.POSTED
                    else -> StockReversal.PENDING
                },
            )
            job?.ensureActive()
            access.requireCurrentSession(session)
            val change = mutableMapOf<String, Any?>(
                "status" to MedicationOccurrenceStatus.SCHEDULED.name, "version" to version + 1, "changedAt" to now,
                "corrections" to (current.corrections + correction).map(IntakeCorrection::fields),
            )
            // The withdrawn result lives in the correction, so no reader can take the dose for a recorded one.
            RECORD_FIELDS.forEach { change[it] = com.google.firebase.firestore.FieldValue.delete() }
            txn.update(ref, change)
        }.await()
    }

    private fun SavedIntake.wasCorrected(version: Long, reason: String) =
        corrections.any { it.version == version && it.reason == reason }

    suspend fun snooze(profileId: String, id: String, version: Long) {
        authorized(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE) { session, _ ->
            if (!validDocumentId(id) || !validG2Version(version)) throw ContractError.Conflict()
            val ref = intakeCollection(profileId).document(id)
            val job = currentCoroutineContext()[Job]
            db.runTransaction { txn ->
                val current = txn.get(ref).requiredIntake()
                job?.ensureActive()
                access.requireCurrentSession(session)
                if (current.occurrence.status == MedicationOccurrenceStatus.SNOOZED &&
                    current.occurrence.scheduleVersion == version + 1
                ) return@runTransaction
                requireOpen(current, version)
                val now = System.currentTimeMillis()
                val base = maxOf(now, current.occurrence.dueAtEpochMillis)
                if (base > Long.MAX_VALUE - SNOOZE_MILLIS - 3_600_000L) throw ContractError.Conflict()
                access.requireCurrentSession(session)
                txn.update(
                    ref, "dueAt", base + SNOOZE_MILLIS,
                    "status", MedicationOccurrenceStatus.SNOOZED.name, "version", version + 1, "changedAt", now,
                )
            }.await()
        }
    }

    suspend fun lots(householdId: String): List<StockLot> =
        authorized(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ) { _, _ ->
            inventory(householdId).typed(LOT).map(DocumentSnapshot::lot).sortedBy(StockLot::expiresAtEpochMillis)
        }

    suspend fun purchaseDrafts(householdId: String): List<PurchaseDraft> =
        authorized(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ) { _, _ ->
            val items = inventory(householdId)
            val posted = items.typed(LOT).mapNotNullTo(hashSetOf()) { it.getString("purchaseId") }
            items.typed(PURCHASE).filterNot { it.id in posted }.map { PurchaseDraft(it.id, it.product()) }
        }

    suspend fun postPurchase(
        householdId: String, id: String, quantity: BigDecimal, unit: String, expiresAt: Long, batchCode: String? = null,
    ) {
        val units = quantity.g2Micros()?.takeIf { it > 0 } ?: throw ContractError.Conflict()
        if (unit.isBlank() || expiresAt <= 0L || !validDocumentId(id) ||
            (batchCode != null && (batchCode.isBlank() || batchCode.length > 80))
        ) throw ContractError.Conflict()
        authorized(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE) { session, _ ->
            val items = inventory(householdId)
            val purchase = items.document(id).get(Source.SERVER).await()
            if (purchase.getString(G2_KIND) != PURCHASE) throw ContractError.NotFound()
            create(
                items.document("$LOT_ID_PREFIX$id"),
                mapOf(
                    G2_KIND to LOT, "purchaseId" to id, "product" to purchase.product().fields(),
                    "quantity" to quantity.stripTrailingZeros().toPlainString(),
                    "initialQuantity" to quantity.stripTrailingZeros().toPlainString(), "unit" to unit,
                    "quantityMicros" to units, "initialQuantityMicros" to units,
                    "expiresAt" to expiresAt, "changedAt" to System.currentTimeMillis(),
                ) + if (batchCode == null) emptyMap() else mapOf("batchCode" to batchCode),
                session, legacyMissing = setOf("initialQuantityMicros"),
            )
        }
    }

    /**
     * C05 issue, transfer or stocktake. The lot, its movement and (for an issue) the dispense record of the
     * recipient profile are written in one transaction, so concurrent commands cannot leave a negative balance.
     */
    suspend fun changeStock(householdId: String, requestId: String, change: StockChange) {
        if (!validDocumentId(requestId) || !validDocumentId(change.lotId)) throw ContractError.Conflict()
        val recipient = change.recipientProfileId
        if ((change.type == StockChangeType.ISSUE) != (recipient != null)) throw ContractError.Conflict()
        authorized(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE) { session, _ ->
            // C02 is suspend work: resolve the recipient right before the retryable SDK callback.
            if (recipient != null) access.require(recipient, CareScope.MEDICATION, CareAction.WRITE)
            val items = inventory(householdId)
            val lotRef = items.document(change.lotId)
            val movementId = "stock-$requestId"
            val movementRef = items.document(movementId)
            val dispenseRef = recipient?.let { dispenses(it).document(movementId) }
            val job = currentCoroutineContext()[Job]
            access.requireCurrentSession(session)
            db.runTransaction { txn ->
                val movement = txn.get(movementRef)
                val lotSnapshot = txn.get(lotRef)
                val dispense = dispenseRef?.let(txn::get)
                job?.ensureActive()
                access.requireCurrentSession(session)
                if (movement.exists()) {
                    val replay = movement.getString(G2_KIND) == STOCK_MOVEMENT &&
                        movement.stockMovement().copy(recipientProfileId = recipient).sameRequest(change) &&
                        (dispense == null || dispense.exists())
                    if (!replay) throw ContractError.Conflict()
                    return@runTransaction
                }
                if (lotSnapshot.getString(G2_KIND) != LOT) throw ContractError.NotFound()
                if (dispense?.exists() == true) throw ContractError.Conflict()
                val lot = lotSnapshot.lotBalance()
                val now = System.currentTimeMillis()
                val plan = planStockChange(lot, change, now)
                val lotChange = mutableMapOf<String, Any?>(
                    "quantity" to plan.afterMicros.g2Quantity().toPlainString(), "quantityMicros" to plan.afterMicros,
                    "changedAt" to now, "lastMovementId" to movementId,
                )
                if (plan.type == StockChangeType.STOCKTAKE) lotChange[LAST_STOCKTAKE] = movementId
                if (plan.toLocation != lot.location) lotChange["location"] = plan.toLocation
                if (plan.minQuantityMicros != lot.minQuantityMicros) lotChange["minQuantityMicros"] = plan.minQuantityMicros
                job?.ensureActive()
                access.requireCurrentSession(session)
                txn.update(lotRef, lotChange)
                txn.set(movementRef, mapOf(
                    G2_KIND to STOCK_MOVEMENT, "type" to plan.type.name, "lot" to change.lotId, "unit" to lot.unit,
                    "quantity" to plan.amountMicros.g2Quantity().toPlainString(), "amountMicros" to plan.amountMicros,
                    "beforeMicros" to plan.beforeMicros, "afterMicros" to plan.afterMicros, "changedAt" to now,
                    "reason" to change.reason, "fromLocation" to plan.fromLocation, "toLocation" to plan.toLocation,
                    "minQuantityMicros" to plan.minQuantityMicros,
                ))
                // Rules accept an issue only with both records; the posting links them and no client can read it.
                if (recipient != null) txn.set(
                    db.collection("households").document(householdId).collection("g2_stock_postings").document(movementId),
                    mapOf("profileId" to recipient),
                )
                if (dispenseRef != null) txn.set(dispenseRef, mapOf(
                    G2_KIND to DISPENSE, "householdId" to householdId, "movementId" to movementId,
                    "lot" to change.lotId, "product" to lotSnapshot.product().fields(),
                    "quantity" to plan.amountMicros.g2Quantity().toPlainString(), "amountMicros" to plan.amountMicros,
                    "unit" to lot.unit, "issuedAt" to now, "issuedBy" to session.uid,
                ))
            }.await()
        }
    }

    /** Stock and intake movements of one lot, newest first. */
    suspend fun stockHistory(householdId: String, lotId: String): List<StockMovementRecord> =
        authorized(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ) { _, _ ->
            if (!validDocumentId(lotId)) throw ContractError.Conflict()
            inventory(householdId).whereEqualTo("lot", lotId).get(Source.SERVER).await().documents
                .filter { it.getString(G2_KIND) in setOf(MOVEMENT, STOCK_MOVEMENT, INTAKE_REVERSAL) }
                .map(DocumentSnapshot::stockMovement)
                .sortedWith(compareByDescending<StockMovementRecord> { it.changedAt }.thenBy { it.id })
        }

    /** C21 DuplicateReview: merge [command] record into its pair, or keep both as separate doses. */
    suspend fun reviewVaccination(profileId: String, command: G2WriteCommand.VaccinationReview) {
        authorized(profileId, CareScope.VACCINATION, CareAction.WRITE) { session, _ ->
            if (!validDocumentId(command.recordId) || !validDocumentId(command.otherId) ||
                command.recordId == command.otherId || !validG2Version(command.version)
            ) throw ContractError.Conflict()
            val ref = vaccinationsFor(profileId).document(command.recordId)
            val otherRef = vaccinationsFor(profileId).document(command.otherId)
            val job = currentCoroutineContext()[Job]
            db.runTransaction { txn ->
                val snapshot = txn.get(ref)
                val otherSnapshot = txn.get(otherRef)
                job?.ensureActive()
                access.requireCurrentSession(session)
                if (snapshot.getString(G2_KIND) != VACCINATION || otherSnapshot.getString(G2_KIND) != VACCINATION) {
                    throw ContractError.NotFound()
                }
                val saved = snapshot.vaccination()
                val other = otherSnapshot.vaccination()
                if (saved.version == command.version + 1 && reviewApplied(saved, command)) return@runTransaction
                if (saved.version != command.version || !vaccinationsLookDuplicate(saved, other)) {
                    throw ContractError.Conflict()
                }
                val now = System.currentTimeMillis()
                val history = (snapshot.get("history") as? List<*>)?.toList().orEmpty() + mapOf(
                    "version" to saved.version, "appointmentAt" to saved.appointmentAt,
                    "reminderAt" to saved.reminderAt, "changedAt" to now,
                )
                val change = if (command.merge) {
                    mapOf("status" to MERGED, "mergedInto" to command.otherId, "reminderAt" to null)
                } else {
                    mapOf("distinctFrom" to (saved.distinctFrom + command.otherId).sorted())
                }
                job?.ensureActive()
                access.requireCurrentSession(session)
                txn.update(ref, change + mapOf("version" to command.version + 1, "history" to history))
            }.await()
        }
    }

    private fun reviewApplied(saved: SavedVaccination, command: G2WriteCommand.VaccinationReview) =
        if (command.merge) saved.status == MERGED && saved.mergedInto == command.otherId
        else command.otherId in saved.distinctFrom

    suspend fun vaccinations(profileId: String): List<SavedVaccination> =
        authorized(profileId, CareScope.VACCINATION, CareAction.READ) { _, _ ->
            vaccinationsFor(profileId).typed(VACCINATION).map(DocumentSnapshot::vaccination)
        }

    suspend fun saveVaccination(profileId: String, draft: VaccinationDraft, certificate: DocumentRevisionRef?) {
        authorized(profileId, CareScope.VACCINATION, CareAction.WRITE) { session, _ ->
            if (draft.name.isBlank() || !validDocumentId(draft.id) || (!draft.planned && draft.date > System.currentTimeMillis())) {
                throw ContractError.Conflict()
            }
            create(
                vaccinationsFor(profileId).document(draft.id),
                mapOf(
                    G2_KIND to VACCINATION, "name" to draft.name, "date" to draft.date,
                    "planned" to draft.planned, "lot" to draft.lot, "certificate" to certificate?.fields(),
                    "version" to 1L,
                ),
                session,
            )
        }
    }

    suspend fun updateVaccinationReminder(profileId: String, id: String, version: Long, dueAt: Long?) {
        authorized(profileId, CareScope.VACCINATION, CareAction.WRITE) { session, _ ->
            if (!validDocumentId(id)) throw ContractError.Conflict()
            val ref = vaccinationsFor(profileId).document(id)
            val job = currentCoroutineContext()[Job]
            db.runTransaction { txn ->
                val doc = txn.get(ref)
                if (doc.getString(G2_KIND) != VACCINATION) throw ContractError.NotFound()
                val item = doc.vaccination()
                job?.ensureActive()
                access.requireCurrentSession(session)
                if (!item.draft.planned || item.status != "ACTIVE") throw ContractError.Conflict()
                if (item.version == version + 1 && item.reminderAt == dueAt) return@runTransaction
                if (item.version != version || (dueAt != null &&
                        (dueAt <= System.currentTimeMillis() || dueAt > Long.MAX_VALUE - 3_600_000L))
                ) throw ContractError.Conflict()
                val history = (doc.get("history") as? List<*>)?.toList().orEmpty() + mapOf(
                    "version" to version, "appointmentAt" to item.appointmentAt,
                    "reminderAt" to item.reminderAt, "changedAt" to System.currentTimeMillis(),
                )
                txn.update(ref, "version", version + 1, "reminderAt", dueAt, "history", history)
            }.await()
        }
    }

    suspend fun changeVaccination(profileId: String, command: G2WriteCommand.VaccinationChange) {
        authorized(profileId, CareScope.VACCINATION, CareAction.WRITE) { session, _ ->
            if (!validDocumentId(command.planId) || !validG2Version(command.version)) throw ContractError.Conflict()
            val choices = listOf(command.appointmentAt != null, command.performedAt != null, command.cancel).count { it }
            if (choices != 1) throw ContractError.Conflict()
            val ref = vaccinationsFor(profileId).document(command.planId)
            val job = currentCoroutineContext()[Job]
            db.runTransaction { txn ->
                val snapshot = txn.get(ref)
                val saved = snapshot.vaccination()
                val status = when {
                    command.cancel -> "CANCELED"
                    command.performedAt != null -> "COMPLETED"
                    else -> "ACTIVE"
                }
                val appointment = command.appointmentAt ?: saved.appointmentAt
                val performed = command.performedAt
                job?.ensureActive()
                access.requireCurrentSession(session)
                if (saved.version == command.version + 1 && saved.status == status &&
                    saved.appointmentAt == appointment && saved.performedAt == performed) return@runTransaction
                if (!saved.draft.planned || saved.status != "ACTIVE" || saved.version != command.version) {
                    throw ContractError.Conflict()
                }
                val now = System.currentTimeMillis()
                command.appointmentAt?.let { requireFutureTime(it, now) }
                if (performed != null && (performed <= 0 || performed > now)) throw ContractError.Conflict()
                val history = (snapshot.get("history") as? List<*>)?.toList().orEmpty() + mapOf(
                    "version" to command.version, "appointmentAt" to saved.appointmentAt,
                    "reminderAt" to saved.reminderAt, "changedAt" to now,
                )
                txn.update(ref, mapOf(
                    "version" to command.version + 1, "status" to status, "appointmentAt" to appointment,
                    "performedAt" to performed, "reminderAt" to null, "history" to history,
                ))
            }.await()
        }
    }

    suspend fun stockRows(householdId: String): Pair<List<DocumentSnapshot>, Long?> =
        authorized(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ) { _, _ ->
            val rows = inventory(householdId).typed(LOT)
            rows to rows.mapNotNull { it.getLong("changedAt") }.maxOrNull()
        }

    private suspend fun create(
        ref: DocumentReference, fields: Map<String, Any?>, session: UserSession, legacyMissing: Set<String> = emptySet(),
    ) {
        val mutableFields = when (fields[G2_KIND]) {
            LOT -> setOf("quantity", "quantityMicros", "changedAt")
            INTAKE -> setOf("dueAt", "status", "version", "changedAt")
            VACCINATION -> setOf("version")
            else -> emptySet()
        }
        val stableFields = fields - mutableFields
        val job = currentCoroutineContext()[Job]
        db.runTransaction { txn ->
            val current = txn.get(ref)
            job?.ensureActive()
            access.requireCurrentSession(session)
            if (current.exists()) {
                if (!current.matches(stableFields, legacyMissing, fields[G2_KIND] == INTAKE)) {
                    throw ContractError.Conflict()
                }
            } else {
                val now = System.currentTimeMillis()
                if (fields[G2_KIND] == LOT && (fields["expiresAt"] as Long) <= now) throw ContractError.Conflict()
                txn.set(ref, fields + ("savedAt" to now))
            }
        }.await()
    }

    private suspend fun <T> authorized(
        targetId: String, scope: CareScope, action: CareAction, work: suspend (UserSession, AccessDecision) -> T,
    ): T {
        val session = access.session.value
        val decision = access.require(targetId, scope, action)
        if (!validDocumentId(targetId)) throw ContractError.Conflict()
        access.requireCurrentSession(session)
        val result = firestoreResult { work(session, decision) }
        access.requireCurrentSession(session)
        access.require(targetId, scope, action)
        access.requireCurrentSession(session)
        if (action != CareAction.READ) changes.update { it + 1 }
        return result
    }

    private suspend fun CollectionReference.typed(kind: String) =
        whereEqualTo(G2_KIND, kind).get(Source.SERVER).await().documents

    private fun receiptProof(entry: MedicationImport): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest("${entry.profileId}\u0000${entry.evidence?.documentId.orEmpty()}\u0000${entry.evidence?.revision ?: 0}".toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun DocumentSnapshot.matches(
        expected: Map<String, Any?>,
        legacyMissing: Set<String> = emptySet(),
        scheduleIdentity: Boolean = false,
    ): Boolean = expected.all { (key, value) ->
        if (key in legacyMissing && !contains(key)) true
        else if (scheduleIdentity && contains("scheduleOrigin") && key in setOf("scheduledAt", "doseText")) {
            get("scheduleOrigin.$key") == value
        } else if (key == "allocation" && scheduleIdentity && value is Map<*, *> && get("allocation.quantityMicros") == null) {
            get(key) == value.filterKeys { it != "quantityMicros" }
        } else get(key) == value
    }

    private fun profile(id: String) = db.collection("profiles").document(id)
    private fun prescriptionCollection(id: String) = profile(id).collection("medications")
    private fun intakeCollection(id: String) = profile(id).collection("medication_intakes")
    private fun transitionCollection(id: String) = profile(id).collection("medication_transitions")
    private fun vaccinationsFor(id: String) = profile(id).collection("vaccinations")
    private fun inventory(id: String) = db.collection("households").document(id).collection("inventory")
    private fun dispenses(id: String) = profile(id).collection("medication_dispenses")

    private fun DocumentSnapshot.requiredIntake(): SavedIntake {
        if (getString(G2_KIND) != INTAKE) throw ContractError.NotFound()
        return intake()
    }

    private fun SavedIntake.wasConfirmedAt(version: Long) =
        occurrence.status == MedicationOccurrenceStatus.RECORDED && occurrence.scheduleVersion == version + 1

    private fun validG2Version(version: Long) = version in 1L until Long.MAX_VALUE

    private fun requireFutureTime(dueAt: Long, now: Long) {
        if (dueAt <= now || dueAt > Long.MAX_VALUE - 3_600_000L) throw ContractError.Conflict()
    }

    private fun requireOpen(current: SavedIntake, version: Long) {
        if (current.occurrence.scheduleVersion != version ||
            current.occurrence.status !in setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED)
        ) throw ContractError.Conflict()
    }
}

/**
 * Runs [commit] with the stock while the caller holds household rights. The rules deny a stale write just like a
 * missing right, so a denial is checked again: the commit runs once more on fresh data and then asks for a retry.
 * Only a caller who really has no rights saves without the stock.
 */
internal suspend fun commitWithStock(
    mayUseStock: suspend () -> Boolean, denied: (Exception) -> Boolean, commit: suspend (useStock: Boolean) -> Unit,
) {
    var useStock = mayUseStock()
    var again = false
    while (true) {
        try {
            return commit(useStock)
        } catch (error: Exception) {
            if (!useStock || !denied(error)) throw error
        }
        useStock = mayUseStock()
        if (useStock && again) throw ContractError.Retryable()
        again = true
    }
}

/** ID of the last stocktake of a lot. An intake movement keeps the one it was posted after. */
private const val LAST_STOCKTAKE = "lastStocktakeId"

/** The lot was counted after [movement] took its stock. IDs are compared, because device clocks can differ. */
private fun countedSince(movement: DocumentSnapshot, lot: DocumentSnapshot) =
    movement.getString(LAST_STOCKTAKE) != lot.getString(LAST_STOCKTAKE)

private val RECORD_FIELDS = listOf("recordedAt", "recordedBy", "selfReported", "stockDeducted", "stockPosting", "movementId")

internal fun sameProduct(first: com.glueck.app.core.contracts.MedicationProduct, second: com.glueck.app.core.contracts.MedicationProduct) =
    if (first.dav != null || second.dav != null) first.dav?.sourceId == second.dav?.sourceId
    else first == second

internal fun eligibleDeduction(
    lot: StockLot, allocation: IntakeAllocation, product: com.glueck.app.core.contracts.MedicationProduct, now: Long,
) = lot.expiresAtEpochMillis > now && allocation.quantity.signum() > 0 && lot.quantity >= allocation.quantity &&
    lot.unit == allocation.unit && sameProduct(lot.product, product)

private suspend fun <T> firestoreResult(block: suspend () -> T): T {
    try {
        return block()
    } catch (error: FirebaseFirestoreException) {
        generateSequence(error.cause) { it.cause }.filterIsInstance<ContractError>().firstOrNull()?.let { throw it }
        throw when (error.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> ContractError.Forbidden()
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> ContractError.Unauthenticated()
            FirebaseFirestoreException.Code.ABORTED -> ContractError.Retryable()
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> ContractError.Network()
            else -> ContractError.Retryable()
        }
    }
}
