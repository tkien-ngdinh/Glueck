package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import javax.inject.Inject

internal interface G2Repository {
    val changes: Flow<Unit>

    suspend fun saveImport(entry: MedicationImport)
    suspend fun today(profileId: String): G2Today
    suspend fun createIntake(profileId: String, input: ScheduleInput): Unit = unavailable()
    suspend fun reviseIntake(profileId: String, command: G2WriteCommand.ScheduleChange): Unit = unavailable()

    /** C17 comparison of [changeSetId], or of the newest saved prescription. Null when there is nothing to compare. */
    suspend fun transition(profileId: String, changeSetId: String): TransitionReview? = unavailable()
    suspend fun applyTransition(profileId: String, command: G2WriteCommand.Transition): Unit = unavailable()
    suspend fun confirm(profileId: String, occurrenceId: String, version: Long)
    suspend fun snooze(profileId: String, occurrenceId: String, version: Long)

    /** C04 CorrectionEvent: opens a recorded dose again, keeps the withdrawn record and gives its stock back once. */
    suspend fun correct(profileId: String, command: G2WriteCommand.Correction): Unit = unavailable()

    /** Open doses of [profileId] from today on, for the C05 estimate. */
    suspend fun plannedUse(profileId: String): List<PlannedUse> = unavailable()
    suspend fun lots(householdId: String): List<StockLot>
    suspend fun purchaseDrafts(householdId: String): List<PurchaseDraft>
    suspend fun postPurchase(
        householdId: String, id: String, quantity: BigDecimal, unit: String, expiresAt: Long, batchCode: String? = null,
    ): Unit = unavailable()

    suspend fun vaccinations(profileId: String): G2Vaccinations
    suspend fun attachDemoCertificate(profileId: String, recordId: String, requestId: String, input: EvidenceInput): Unit =
        unavailable()

    suspend fun saveVaccination(profileId: String, draft: VaccinationDraft, certificate: DocumentRevisionRef?): Unit =
        unavailable()

    suspend fun changeVaccination(profileId: String, command: G2WriteCommand.VaccinationChange): Unit = unavailable()

    suspend fun updateVaccinationReminder(profileId: String, id: String, version: Long, dueAt: Long?): Unit =
        unavailable()

    /** C05 issue, transfer or stocktake, idempotent per [requestId]. */
    suspend fun changeStock(householdId: String, requestId: String, change: StockChange): Unit = unavailable()

    suspend fun stockHistory(householdId: String, lotId: String): List<StockMovementRecord> = unavailable()

    /** C21 DuplicateReview: merge or keep separate. */
    suspend fun reviewVaccination(profileId: String, command: G2WriteCommand.VaccinationReview): Unit = unavailable()

    /** Saved vaccinations without reconciling reminders, for read-only consumers such as C08. */
    suspend fun vaccinationRecords(profileId: String): G2Vaccinations = vaccinations(profileId)
}

internal data class G2Today(
    val rows: List<DayIntake>,
    val prescriptions: List<SavedPrescription> = emptyList(),
    val reminderError: Boolean = false,
    /** Doses recorded in the [EARLIER_DAYS] days before today, newest record first. None of them is in [rows]. */
    val earlier: List<DayIntake> = emptyList(),
)

/** How far back S04 offers a recorded dose for correction (#139). The command and the rules have no limit. */
internal const val EARLIER_DAYS = 7

internal data class G2Vaccinations(
    val demoLog: VaccinationLog = VaccinationLog(emptyList(), emptyList()),
    val certificates: Map<String, List<MedicalDocument>> = emptyMap(),
    val records: List<SavedVaccination> = emptyList(),
    val reminderError: Boolean = false,
)

internal class FakeG2Repository @Inject constructor(
    private val imports: FakeG2DataSource,
    private val medications: FakeG2MedicationReadApi,
    private val evidence: G2Evidence,
    private val scheduler: LocalReminderScheduler,
    private val access: G2Access,
    private val clock: G2Clock,
) : G2Repository {
    private val vaccinationLog by lazy { demoVaccinations(clock.now()) }
    override val changes: Flow<Unit> = medications.changes.map { Unit }

    override suspend fun saveImport(entry: MedicationImport) {
        access.require(entry.profileId, CareScope.MEDICATION, CareAction.WRITE)
        imports.saveImport(entry)
    }

    override suspend fun today(profileId: String): G2Today =
        medications.today(profileId, scheduler).let { rows ->
            G2Today(rows, earlier = medications.earlier(profileId, rows.map { it.occurrence.occurrenceId }.toSet()))
        }

    override suspend fun confirm(profileId: String, occurrenceId: String, version: Long) {
        access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE)
        medications.confirm(profileId, occurrenceId, version, scheduler)
    }

    override suspend fun snooze(profileId: String, occurrenceId: String, version: Long) {
        access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE)
        medications.snooze(profileId, occurrenceId, version, scheduler)
    }

    override suspend fun correct(profileId: String, command: G2WriteCommand.Correction) {
        access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE)
        medications.correct(profileId, command, scheduler)
    }

    override suspend fun plannedUse(profileId: String): List<PlannedUse> {
        access.require(profileId, CareScope.MEDICATION, CareAction.READ)
        return medications.plannedUse(profileId)
    }

    override suspend fun lots(householdId: String) = medications.lots(householdId).getOrThrow()

    override suspend fun changeStock(householdId: String, requestId: String, change: StockChange) {
        val session = access.session.value
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE)
        change.recipientProfileId?.let { access.require(it, CareScope.MEDICATION, CareAction.WRITE) }
        access.requireCurrentSession(session)
        medications.changeStock(householdId, requestId, change)
        access.requireCurrentSession(session)
    }

    override suspend fun stockHistory(householdId: String, lotId: String): List<StockMovementRecord> {
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        return medications.stockHistory(householdId, lotId).getOrThrow()
    }

    override suspend fun purchaseDrafts(householdId: String): List<PurchaseDraft> {
        access.require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        return emptyList()
    }

    override suspend fun vaccinations(profileId: String): G2Vaccinations {
        access.requireFake()
        val session = access.session.value
        access.require(profileId, CareScope.VACCINATION, CareAction.READ)
        if (profileId != DEMO_PROFILE_ID) return G2Vaccinations()
        val links = vaccinationLog.records.associate { entry ->
            entry.id to evidence.linked(profileId, com.glueck.app.core.contracts.DocumentType.VACCINATION_CERTIFICATE,
                vaccinationSource(entry.id))
        }
        access.requireCurrentSession(session)
        return G2Vaccinations(vaccinationLog, links)
    }
    override suspend fun attachDemoCertificate(profileId: String, recordId: String, requestId: String, input: EvidenceInput) {
        val session = access.session.value
        access.require(profileId, CareScope.VACCINATION, CareAction.WRITE)
        if (profileId != DEMO_PROFILE_ID || vaccinationLog.records.none { it.id == recordId }) {
            throw ContractError.NotFound()
        }
        evidence.attach(profileId, "g2-evidence-$requestId", vaccinationSource(recordId), CareScope.VACCINATION,
            com.glueck.app.core.contracts.DocumentType.VACCINATION_CERTIFICATE, input)
        access.requireCurrentSession(session)
    }
}

internal class FirestoreG2Repository @Inject constructor(
    private val store: FirestoreG2Store,
    private val reminders: G2SavedReminders,
    private val access: G2Access,
    private val clock: G2Clock,
    private val timeline: G2Timeline,
    private val receiptCopies: G2ReceiptCopies,
) : G2Repository {
    override val changes = store.changes.map { Unit }
    override suspend fun saveImport(entry: MedicationImport) {
        store.saveImport(entry)
        if (entry.kind == ImportKind.PRESCRIPTION) timeline.committed(entry.profileId, TimelineRecord.PRESCRIPTION, entry.id)
        else entry.householdId?.let {
            receiptCopies.committed(entry)
            timeline.committed(it, TimelineRecord.RECEIPT, entry.id)
        }
    }
    override suspend fun createIntake(profileId: String, input: ScheduleInput) =
        persistIntake(profileId, input.id) { store.createIntake(profileId, input) }

    override suspend fun reviseIntake(profileId: String, command: G2WriteCommand.ScheduleChange) =
        persistIntake(profileId, command.occurrenceId) { store.reviseIntake(profileId, command) }

    override suspend fun confirm(profileId: String, occurrenceId: String, version: Long) {
        persistIntake(profileId, occurrenceId) { store.confirm(profileId, occurrenceId, version) }
        timeline.committed(profileId, TimelineRecord.INTAKE, occurrenceId)
    }

    override suspend fun snooze(profileId: String, occurrenceId: String, version: Long) =
        persistIntake(profileId, occurrenceId) { store.snooze(profileId, occurrenceId, version) }

    override suspend fun correct(profileId: String, command: G2WriteCommand.Correction) {
        persistIntake(profileId, command.occurrenceId) { store.correct(profileId, command) }
        timeline.committed(profileId, TimelineRecord.INTAKE, command.occurrenceId)
    }

    override suspend fun plannedUse(profileId: String): List<PlannedUse> {
        val today = demoDay(clock.now()).timeInMillis
        return store.intakes(profileId).mapNotNull { saved ->
            val dose = saved.occurrence
            if (dose.status !in setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED) ||
                dose.dueAtEpochMillis < today
            ) null
            // Stock still held by a corrected record is already out of the lot.
            else PlannedUse(dose.product, dose.dueAtEpochMillis, saved.allocation, alreadyTaken = saved.heldMovementId != null)
        }
    }

    private suspend fun persistIntake(profileId: String, occurrenceId: String, commit: suspend () -> Unit) {
        val session = access.session.value
        commit()
        access.requireCurrentSession(session)
        // A device registration can be retried from saved data even if the journal has acknowledged the write.
        g2Result {
            val saved = store.intake(profileId, occurrenceId)
            access.requireCurrentSession(session)
            reminders.intake(profileId, saved)
        }
    }
    override suspend fun lots(householdId: String) = store.lots(householdId)

    override suspend fun transition(profileId: String, changeSetId: String): TransitionReview? {
        val session = access.session.value
        val transitions = store.transitions(profileId)
        val followUp = followUpPrescription(changeSetId, store.prescriptions(profileId))
        val id = followUp?.let { rows -> transitionId(rows.map(SavedPrescription::id)) } ?: changeSetId
        val applied = transitions.find { it.id == id }
        if (applied == null && followUp == null) return null
        val intakes = store.intakes(profileId)
        val (name, household) = g2Result { store.profileHeader(profileId) }.getOrDefault(null to null)
        access.requireCurrentSession(session)
        val review = if (applied != null) {
            TransitionReview(id, profileId, followUp.orEmpty(), emptyList(), name, applied,
                reminderError = !reconcile(profileId, applied.doseIds, intakes))
        } else {
            val now = clock.now()
            val regimen = currentRegimen(intakes, now)
            val lots = cabinets(regimen, household)
            val lines = diffTransition(regimen, followUp.orEmpty())
                .map { it.copy(stock = checkTransitionStock(it.product, it.doses, lots, now)) }
            TransitionReview(id, profileId, followUp.orEmpty(), lines, name)
        }
        access.requireCurrentSession(session)
        return review
    }

    /** Lots of every household this profile draws from that the caller may read, null when there is none. */
    private suspend fun cabinets(doses: List<SavedIntake>, profileHousehold: String?): List<StockLot>? =
        (doses.mapNotNull { it.allocation?.householdId } + listOfNotNull(profileHousehold)).distinct()
            .mapNotNull { id -> g2Result { store.lots(id) }.getOrNull() }
            .takeIf { it.isNotEmpty() }?.flatten()

    override suspend fun applyTransition(profileId: String, command: G2WriteCommand.Transition) {
        val session = access.session.value
        store.applyTransition(profileId, command)
        access.requireCurrentSession(session)
        // The commit stands on its own. S17 reads the saved doses again and shows alarms that still wait.
        g2Result {
            val applied = store.transitions(profileId).first { it.id == command.changeSetId }
            reconcile(profileId, applied.doseIds, store.intakes(profileId))
        }
        timeline.committed(profileId, TimelineRecord.TRANSITION, command.changeSetId)
    }

    /** T02a follows the saved doses: canceled ones drop their alarm, new ones get theirs. False when any still waits. */
    private suspend fun reconcile(profileId: String, ids: Collection<String>, intakes: List<SavedIntake>): Boolean {
        val session = access.session.value
        val byId = intakes.associateBy { it.occurrence.occurrenceId }
        return ids.count { id ->
            access.requireCurrentSession(session)
            val dose = byId[id]
            dose == null || g2Result { reminders.intake(profileId, dose) }.isFailure
        } == 0
    }
    override suspend fun purchaseDrafts(householdId: String) =
        store.purchaseDrafts(householdId).also {
            timeline.retry(householdId)
            receiptCopies.retry(householdId)
        }

    override suspend fun postPurchase(
        householdId: String, id: String, quantity: BigDecimal, unit: String, expiresAt: Long, batchCode: String?,
    ) = store.postPurchase(householdId, id, quantity, unit, expiresAt, batchCode)

    override suspend fun today(profileId: String): G2Today {
        val session = access.session.value
        val intakes = store.intakes(profileId)
        val prescriptions = store.prescriptions(profileId)
        var reminderError = false
        for (intake in intakes) {
            access.requireCurrentSession(session)
            if (g2Result { reminders.intake(profileId, intake) }.isFailure) reminderError = true
        }
        access.requireCurrentSession(session)
        access.require(profileId, CareScope.MEDICATION, CareAction.READ)
        access.requireCurrentSession(session)
        timeline.retry(profileId)
        val today = demoDay(clock.now()).timeInMillis
        val rows = intakes.filter {
            it.occurrence.status in setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED) ||
                it.changedAt >= today
        }.sortedBy { it.occurrence.dueAtEpochMillis }.map(SavedIntake::row)
        return G2Today(rows, prescriptions, reminderError, intakes.recordedBefore(today).map(SavedIntake::row))
    }

    override suspend fun vaccinations(profileId: String): G2Vaccinations {
        val session = access.session.value
        val records = store.vaccinations(profileId)
        var reminderError = false
        for (item in records) {
            access.requireCurrentSession(session)
            if (g2Result { reminders.vaccination(profileId, item) }.isFailure) reminderError = true
        }
        access.requireCurrentSession(session)
        access.require(profileId, CareScope.VACCINATION, CareAction.READ)
        access.requireCurrentSession(session)
        timeline.retry(profileId)
        return G2Vaccinations(records = records, reminderError = reminderError)
    }

    override suspend fun saveVaccination(profileId: String, draft: VaccinationDraft, certificate: DocumentRevisionRef?) {
        store.saveVaccination(profileId, draft, certificate)
        timeline.committed(profileId, TimelineRecord.VACCINATION, draft.id)
    }

    override suspend fun changeVaccination(profileId: String, command: G2WriteCommand.VaccinationChange) {
        store.changeVaccination(profileId, command)
        timeline.committed(profileId, TimelineRecord.VACCINATION, command.planId)
        vaccinations(profileId)
    }

    override suspend fun updateVaccinationReminder(profileId: String, id: String, version: Long, dueAt: Long?) {
        store.updateVaccinationReminder(profileId, id, version, dueAt)
        vaccinations(profileId)
    }

    override suspend fun changeStock(householdId: String, requestId: String, change: StockChange) =
        store.changeStock(householdId, requestId, change)

    override suspend fun stockHistory(householdId: String, lotId: String) = store.stockHistory(householdId, lotId)

    override suspend fun reviewVaccination(profileId: String, command: G2WriteCommand.VaccinationReview) {
        store.reviewVaccination(profileId, command)
        timeline.committed(profileId, TimelineRecord.VACCINATION, command.recordId)
        // A merged plan drops its reminder: reconcile from the saved state.
        vaccinations(profileId)
    }

    override suspend fun vaccinationRecords(profileId: String) = G2Vaccinations(records = store.vaccinations(profileId))
}

internal class G2Clock(private val read: () -> Long) {
    @Inject constructor() : this(System::currentTimeMillis)
    fun now() = read()
}

internal fun vaccinationSource(id: String) = com.glueck.app.core.contracts.SourceRef(
    com.glueck.app.core.contracts.SourceType.VACCINATION, id,
)

private fun unavailable(): Nothing = throw ContractError.NotFound("This G2 command is unavailable in this mode")
