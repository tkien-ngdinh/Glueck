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
    suspend fun confirm(profileId: String, occurrenceId: String, version: Long)
    suspend fun snooze(profileId: String, occurrenceId: String, version: Long)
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
)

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
        G2Today(medications.today(profileId, scheduler))

    override suspend fun confirm(profileId: String, occurrenceId: String, version: Long) {
        access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE)
        medications.confirm(profileId, occurrenceId, version, scheduler)
    }

    override suspend fun snooze(profileId: String, occurrenceId: String, version: Long) {
        access.require(profileId, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE)
        medications.snooze(profileId, occurrenceId, version, scheduler)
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
) : G2Repository {
    override val changes = store.changes.map { Unit }
    override suspend fun saveImport(entry: MedicationImport) = store.saveImport(entry)
    override suspend fun createIntake(profileId: String, input: ScheduleInput) =
        persistIntake(profileId, input.id) { store.createIntake(profileId, input) }

    override suspend fun reviseIntake(profileId: String, command: G2WriteCommand.ScheduleChange) =
        persistIntake(profileId, command.occurrenceId) { store.reviseIntake(profileId, command) }

    override suspend fun confirm(profileId: String, occurrenceId: String, version: Long) =
        persistIntake(profileId, occurrenceId) { store.confirm(profileId, occurrenceId, version) }

    override suspend fun snooze(profileId: String, occurrenceId: String, version: Long) =
        persistIntake(profileId, occurrenceId) { store.snooze(profileId, occurrenceId, version) }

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
    override suspend fun purchaseDrafts(householdId: String) = store.purchaseDrafts(householdId)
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
        val today = demoDay(clock.now()).timeInMillis
        val rows = intakes.filter {
            it.occurrence.status in setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED) ||
                it.changedAt >= today
        }.sortedBy { it.occurrence.dueAtEpochMillis }.map { intake ->
            DayIntake(intake.occurrence, intake.stockDeducted, intake.stockPosting)
        }
        return G2Today(rows, prescriptions, reminderError)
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
        return G2Vaccinations(records = records, reminderError = reminderError)
    }

    override suspend fun saveVaccination(profileId: String, draft: VaccinationDraft, certificate: DocumentRevisionRef?) =
        store.saveVaccination(profileId, draft, certificate)

    override suspend fun changeVaccination(profileId: String, command: G2WriteCommand.VaccinationChange) {
        store.changeVaccination(profileId, command)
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
