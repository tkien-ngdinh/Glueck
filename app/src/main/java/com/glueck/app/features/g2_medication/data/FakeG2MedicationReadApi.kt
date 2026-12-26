package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CabinetStockItem
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.CabinetStockSnapshot
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DavMedicationSource
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicationIntakeSource
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationJournalIntake
import com.glueck.app.core.contracts.MedicationJournalQuery
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.contracts.RecordedMedicationIntake
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import java.math.BigDecimal
import java.util.logging.Logger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Keep the existing CabinetStockQuery unit value for other consumers.
internal const val G2_TABLET_UNIT = "viên"

@Singleton
class FakeG2MedicationReadApi internal constructor(
    private val authRepository: AuthRepository,
    fixtures: FakeG2MedicationFixtures,
    private var clock: () -> Long = System::currentTimeMillis,
) : MedicationSummaryProvider, CabinetStockQuery, MedicationJournalQuery {
    private val mutex = Mutex()
    private val reconciledSchedules = mutableSetOf<Pair<String, Long>>()
    private var visualReviewSequence = 0
    private val state = MutableStateFlow(fixtures)
    internal val changes = state.asStateFlow()
    private val fixtures get() = state.value

    /** Reset synthetic state before route captures; never used by real repositories. */
    private var reviewFrame = false
    @Volatile internal var reviewReadError = false
    @Volatile internal var reviewWriteError = false
    @Volatile internal var reviewReadDelayMillis = 0L

    internal fun resetForVisualReview(now: Long, rowCount: Int = 1) {
        clock = { now }
        reviewFrame = false
        reconciledSchedules.clear()
        reviewReadError = false
        reviewWriteError = false
        reviewReadDelayMillis = 0L
        val base = demoMedicationFixtures(now)
        val profile = base.profiles.getValue(DEMO_PROFILE_ID)
        val original = profile.occurrences.single()
        val reviewScheduleId = "review-schedule-${++visualReviewSequence}"
        val medications = (0 until rowCount).map { index ->
            profile.activeMedications.single().copy(
                medicationId = if (index == 0) original.medicationId else "review-med-$index",
                product = profile.activeMedications.single().product.copy(displayName = if (rowCount == 1) "Demo A" else "Demo ${index + 1}"),
            )
        }
        val occurrences = medications.mapIndexed { index, medication ->
            original.copy(
                occurrenceId = if (index == 0) original.occurrenceId else "review-occurrence-$index",
                scheduleId = if (index == 0) reviewScheduleId else "$reviewScheduleId-$index",
                medicationId = medication.medicationId,
                scheduledAtEpochMillis = original.scheduledAtEpochMillis + index * 60_000L,
                dueAtEpochMillis = original.dueAtEpochMillis + index * 60_000L,
                status = if (rowCount > 1 && index >= rowCount / 2) MedicationOccurrenceStatus.RECORDED else MedicationOccurrenceStatus.SCHEDULED,
            )
        }
        state.value = base.copy(
            medicationGrants = base.medicationGrants + (("fake-view_only-001" to DEMO_PROFILE_ID) to FakeG2ReadGrant()),
            profiles = base.profiles + (DEMO_PROFILE_ID to profile.copy(
                activeMedications = medications, occurrences = occurrences,
                currentScheduleVersions = occurrences.associate { it.scheduleId to it.scheduleVersion },
            )),
        )
    }

    /** Lets a review go to another day without losing what was recorded. */
    internal fun moveVisualReviewTo(now: Long) {
        clock = { now }
    }

    /** The six S04 rows printed in the frame: three to come, three from yesterday. [now] is 19:18. */
    internal fun resetForFrameReview(now: Long) {
        resetForVisualReview(now, 6)
        reviewFrame = true
        val minute = 60_000L
        val today = demoDay(now).timeInMillis
        val yesterday = demoDay(now, -1).timeInMillis
        val rows = listOf(
            FrameDose("Thuốc A", null, now + 12 * minute, MedicationOccurrenceStatus.SCHEDULED),
            FrameDose("Thuốc B", "Hồ sơ của mẹ", today + 20 * 60 * minute, MedicationOccurrenceStatus.SNOOZED),
            FrameDose("Thuốc C", "Hồ sơ của Minh Anh", today + 21 * 60 * minute, MedicationOccurrenceStatus.SCHEDULED),
            FrameDose("Thuốc A", null, yesterday + 8 * 60 * minute, MedicationOccurrenceStatus.RECORDED),
            FrameDose("Thuốc B", null, yesterday + 12 * 60 * minute, MedicationOccurrenceStatus.RECORDED),
            FrameDose("Thuốc C", null, yesterday + 20 * 60 * minute, MedicationOccurrenceStatus.CANCELED),
        )
        val profile = state.value.profiles.getValue(DEMO_PROFILE_ID)
        state.value = state.value.copy(profiles = state.value.profiles + (DEMO_PROFILE_ID to profile.copy(
            activeMedications = profile.activeMedications.mapIndexed { index, item ->
                item.copy(product = item.product.copy(displayName = rows[index].name), doseText = rows[index].note)
            },
            occurrences = profile.occurrences.mapIndexed { index, item ->
                item.copy(scheduledAtEpochMillis = rows[index].at, dueAtEpochMillis = rows[index].at, status = rows[index].status)
            },
        )))
    }

    private class FrameDose(val name: String, val note: String?, val at: Long, val status: MedicationOccurrenceStatus)

    internal fun restoreAfterVisualReview() {
        reviewFrame = false
        reviewReadError = false
        reviewWriteError = false
        reviewReadDelayMillis = 0L
        clock = System::currentTimeMillis
        reconciledSchedules.clear()
        state.value = demoMedicationFixtures(clock())
    }

    @Inject
    constructor(authRepository: AuthRepository) : this(
        authRepository,
        demoMedicationFixtures(System.currentTimeMillis()),
    )

    override suspend fun currentMedications(profileId: String): Result<MedicationSnapshot<ActiveMedication>> =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) {
            val profile = fixtures.profiles[profileId]
            MedicationSnapshot(
                profileId = profileId,
                items = profile?.activeMedications.orEmpty().sortedBy { it.medicationId },
                revision = profile?.revision,
                updatedAtEpochMillis = profile?.updatedAtEpochMillis,
            )
        }

    override suspend fun upcomingIntakes(
        profileId: String,
        untilExclusiveEpochMillis: Long,
    ): Result<MedicationSnapshot<MedicationOccurrence>> =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) { now ->
            openOccurrenceSnapshot(profileId, now, untilExclusiveEpochMillis)
        }

    override suspend fun openIntakes(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<MedicationSnapshot<MedicationOccurrence>> =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) {
            openOccurrenceSnapshot(profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis)
        }

    override suspend fun journalIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) {
            val open = openOccurrenceSnapshot(profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis).items.map {
                MedicationJournalIntake(it.occurrenceId, it.product.displayName, it.dueAtEpochMillis, false, false)
            }
            val recorded = fixtures.profiles[profileId]?.activeMedications.orEmpty().mapNotNull { item ->
                val last = item.lastRecordedIntake ?: return@mapNotNull null
                val at = last.reportedTakenAtEpochMillis ?: last.recordedAtEpochMillis
                if (at !in fromInclusiveEpochMillis until untilExclusiveEpochMillis) return@mapNotNull null
                MedicationJournalIntake(last.occurrenceId, item.product.displayName, at, true, false)
            }
            (recorded + open).distinctBy { it.occurrenceId }
                .sortedWith(compareBy(MedicationJournalIntake::atEpochMillis, MedicationJournalIntake::occurrenceId))
        }

    private fun openOccurrenceSnapshot(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): MedicationSnapshot<MedicationOccurrence> {
        val profile = fixtures.profiles[profileId]
        val medications = profile?.activeMedications.orEmpty().associateBy { it.medicationId }
        val occurrences = profile?.occurrences.orEmpty().asSequence()
            .filter { it.dueAtEpochMillis >= fromInclusiveEpochMillis && it.dueAtEpochMillis < untilExclusiveEpochMillis }
            .filter {
                it.status == MedicationOccurrenceStatus.SCHEDULED ||
                    it.status == MedicationOccurrenceStatus.SNOOZED
            }
            .filter { it.scheduleVersion == profile?.currentScheduleVersions?.get(it.scheduleId) }
            .mapNotNull { occurrence ->
                medications[occurrence.medicationId]?.let { occurrence.toContract(it) }
            }
            .sortedWith(compareBy(MedicationOccurrence::dueAtEpochMillis, MedicationOccurrence::occurrenceId))
            .toList()
        return MedicationSnapshot(profileId, occurrences, profile?.revision, profile?.updatedAtEpochMillis)
    }

    override suspend fun stock(householdId: String): Result<CabinetStockSnapshot> =
        read(householdId, fixtures.stockGrants, activeProfileRequired = false) {
            val cabinet = fixtures.cabinets[householdId] ?: return@read CabinetStockSnapshot(
                householdId = householdId,
                updatedAtEpochMillis = null,
                items = emptyList(),
            )
            cabinet.copy(items = cabinet.items.sortedBy { it.stockId })
        }

    internal fun lots(householdId: String): Result<List<StockLot>> =
        read(householdId, fixtures.stockGrants, activeProfileRequired = false) {
            fixtures.lots[householdId].orEmpty().sortedBy(StockLot::expiresAtEpochMillis)
        }

    /** C05 command on the FAKE cabinet. The mutex plays the role of the Firestore transaction. */
    internal suspend fun changeStock(householdId: String, requestId: String, change: StockChange) = mutex.withLock {
        if (!validDocumentId(requestId)) throw ContractError.Conflict()
        read(householdId, fixtures.stockGrants, activeProfileRequired = false) { now ->
            val snapshot = fixtures
            val movementId = "stock-$requestId"
            val history = snapshot.stockMovements[householdId].orEmpty()
            history.firstOrNull { it.id == movementId }?.let { saved ->
                if (!saved.sameRequest(change)) throw ContractError.Conflict()
                return@read
            }
            val lots = snapshot.lots[householdId].orEmpty()
            val lot = lots.firstOrNull { it.lotId == change.lotId } ?: throw ContractError.NotFound()
            val balance = LotBalance(lot.quantity.g2Micros() ?: throw ContractError.Conflict(), lot.unit,
                lot.expiresAtEpochMillis, lot.location, lot.minQuantity?.let { it.g2Micros() ?: throw ContractError.Conflict() })
            val plan = planStockChange(balance, change, now)
            val updated = lot.copy(quantity = plan.afterMicros.g2Quantity(), location = plan.toLocation,
                minQuantity = plan.minQuantityMicros?.g2Quantity())
            val delta = BigDecimal.valueOf(plan.afterMicros - plan.beforeMicros, 6)
            val cabinet = snapshot.cabinets[householdId]
            val record = StockMovementRecord(
                movementId, lot.lotId, plan.type, plan.amountMicros.g2Quantity(), plan.beforeMicros.g2Quantity(),
                plan.afterMicros.g2Quantity(), lot.unit, now, change.reason, plan.fromLocation, plan.toLocation,
                change.recipientProfileId, plan.minQuantityMicros?.g2Quantity(),
            )
            state.value = snapshot.copy(
                lots = snapshot.lots + (householdId to lots.map { if (it.lotId == lot.lotId) updated else it }),
                cabinets = if (cabinet == null || delta.signum() == 0) snapshot.cabinets else snapshot.cabinets + (householdId to cabinet.copy(
                    updatedAtEpochMillis = now,
                    items = cabinet.items.map { item ->
                        val available = item.availableQuantity
                        if (item.stockId != lot.stockId || item.unit != lot.unit || available == null) item
                        else item.copy(availableQuantity = (available + delta).max(BigDecimal.ZERO).stripTrailingZeros())
                    },
                )),
                stockMovements = snapshot.stockMovements + (householdId to history + record),
            )
        }.getOrThrow()
    }

    internal fun stockHistory(householdId: String, lotId: String): Result<List<StockMovementRecord>> =
        read(householdId, fixtures.stockGrants, activeProfileRequired = false) {
            // Newest first; movements of the same millisecond keep their commit order.
            fixtures.stockMovements[householdId].orEmpty().filter { it.lotId == lotId }.withIndex()
                .sortedWith(compareByDescending<IndexedValue<StockMovementRecord>> { it.value.changedAt }.thenByDescending { it.index })
                .map { it.value }
        }

    internal suspend fun today(profileId: String, scheduler: LocalReminderScheduler): List<DayIntake> = mutex.withLock {
        if (reviewReadDelayMillis > 0) kotlinx.coroutines.delay(reviewReadDelayMillis)
        if (reviewReadError) error("Synthetic visual review read failure")
        val (now, profile) = read(profileId, fixtures.medicationGrants, activeProfileRequired = true) {
            it to fixtures.profiles[profileId]
        }.getOrThrow()
        if (profile == null) return@withLock emptyList()
        val start = demoDay(now, if (reviewFrame) -1 else 0).timeInMillis
        val end = demoDay(now, 1).timeInMillis
        val medications = profile.activeMedications.associateBy(ActiveMedication::medicationId)
        val eligible = profile.occurrences.filter {
            it.medicationId in medications && (reviewFrame || it.status != MedicationOccurrenceStatus.CANCELED) &&
                (it.status == MedicationOccurrenceStatus.RECORDED || it.status == MedicationOccurrenceStatus.CANCELED ||
                    profile.currentScheduleVersions[it.scheduleId] == it.scheduleVersion)
        }
        if (scheduler is AndroidLocalReminderScheduler) {
            return@withLock todayWithLocalReminders(profileId, scheduler, eligible, medications, start, end)
        }
        eligible.filter { it.status != MedicationOccurrenceStatus.RECORDED }
            .groupBy { it.scheduleId to it.scheduleVersion }
            .forEach { (key, occurrences) ->
                if (key !in reconciledSchedules) {
                    val snapshot = ReminderScheduleSnapshot(key.first, key.second, occurrences.map { it.reminder() })
                    g2Result { scheduler.reconcile(snapshot).getOrThrow() }
                        .onSuccess { reconciledSchedules.add(key) }
                        .onFailure {
                            Logger.getLogger(FakeG2MedicationReadApi::class.java.name)
                                .warning("Demo reminder reconciliation failed")
                        }
                }
            }
        eligible.filter { it.shownBetween(start, end) }
            .sortedWith(compareBy(FakeG2MedicationOccurrence::dueAtEpochMillis, FakeG2MedicationOccurrence::occurrenceId))
            .map { it.row(medications) }
    }

    /** Doses recorded in the [EARLIER_DAYS] days before today, without those already [shown]. */
    internal suspend fun earlier(profileId: String, shown: Set<String>): List<DayIntake> = mutex.withLock {
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) { now ->
            val snapshot = fixtures
            val profile = snapshot.profiles[profileId]
            val medications = profile?.activeMedications.orEmpty().associateBy(ActiveMedication::medicationId)
            val days = demoDay(now, -EARLIER_DAYS).timeInMillis until demoDay(now).timeInMillis
            fun recordedAt(dose: FakeG2MedicationOccurrence) = snapshot.records[dose.occurrenceId]?.recordedAt ?: dose.dueAtEpochMillis
            profile?.occurrences.orEmpty().filter {
                it.status == MedicationOccurrenceStatus.RECORDED && it.medicationId in medications &&
                    it.occurrenceId !in shown && recordedAt(it) in days
            }.sortedByDescending(::recordedAt).map { it.row(medications) }
        }.getOrThrow()
    }

    /** A corrected dose of an earlier day is open again, so it stays on the list, as does one recorded today. Same as Firestore. */
    private fun FakeG2MedicationOccurrence.shownBetween(start: Long, end: Long) =
        scheduledAtEpochMillis in start until end || dueAtEpochMillis in start until end ||
            fixtures.records[occurrenceId]?.let { it.recordedAt in start until end } == true ||
            (dueAtEpochMillis < start && occurrenceId in fixtures.corrections &&
                status in setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED))

    private fun FakeG2MedicationOccurrence.row(medications: Map<String, ActiveMedication>) =
        DayIntake(toContract(medications.getValue(medicationId)), fixtures.recordedMovements[occurrenceId],
            corrections = fixtures.corrections[occurrenceId].orEmpty(), stockHouseholdId = fixtures.allocations[occurrenceId]?.householdId)

    private suspend fun todayWithLocalReminders(
        profileId: String,
        scheduler: AndroidLocalReminderScheduler,
        eligible: List<FakeG2MedicationOccurrence>,
        medications: Map<String, ActiveMedication>,
        start: Long,
        end: Long,
    ): List<DayIntake> {
        val closed = setOf(MedicationOccurrenceStatus.RECORDED, MedicationOccurrenceStatus.CANCELED)
        val recorded = eligible.filter { it.status in closed }
        val pending = eligible.filterNot { it.status in closed }
        val rows = recorded + pending.groupBy { it.scheduleId to it.scheduleVersion }.flatMap { (key, occurrences) ->
            val (baseId, version) = key
            val scope = scheduler.scope(profileId, baseId) ?: return@flatMap emptyList()
            val persisted = scheduler.snapshot(scope.scheduleId).getOrElse { return@flatMap occurrences }
            if (persisted == null) {
                // The initial demo schedule is registered only on an authorized S04 visit.
                val desired = occurrences.map { it.reminder().copy(occurrenceId = scope.occurrence(it.occurrenceId)) }
                scheduler.reconcile(ReminderScheduleSnapshot(scope.scheduleId, version, desired))
                occurrences
            } else {
                val desired = persisted.reminders.associateBy { it.occurrenceId }
                occurrences.mapNotNull { item ->
                    // Confirming removed the reminder; a corrected dose is open again even if its time has passed.
                    val stored = desired[scope.occurrence(item.occurrenceId)] ?: return@mapNotNull item.takeIf {
                        it.occurrenceId in fixtures.corrections
                    }
                    // A reminder persisted on an earlier day (the demo dose is "now + 1h") would hide
                    // today's dose until app data is cleared, so show the fixture time instead.
                    if (stored.triggerAtEpochMillis < start) {
                        return@mapNotNull item.copy(scheduleVersion = persisted.scheduleVersion)
                    }
                    item.copy(
                        scheduleVersion = persisted.scheduleVersion,
                        scheduledAtEpochMillis = if (item.status == MedicationOccurrenceStatus.SCHEDULED) {
                            stored.triggerAtEpochMillis
                        } else item.scheduledAtEpochMillis,
                        dueAtEpochMillis = stored.triggerAtEpochMillis,
                    )
                }
            }
        }
        return rows.filter { it.shownBetween(start, end) }
            .sortedWith(compareBy(FakeG2MedicationOccurrence::dueAtEpochMillis, FakeG2MedicationOccurrence::occurrenceId))
            .map { it.row(medications) }
    }

    internal suspend fun confirm(
        profileId: String,
        occurrenceId: String,
        expectedVersion: Long,
        scheduler: LocalReminderScheduler,
    ) = mutex.withLock {
        if (reviewWriteError) throw ContractError.Retryable("Synthetic visual review write failure")
        val (profile, occurrence) = findOccurrence(profileId, occurrenceId, expectedVersion)
        if (occurrence.status == MedicationOccurrenceStatus.RECORDED) return@withLock
        val now = clock()
        val source = if (authRepository.currentSession.value.defaultRole == CareRole.OWNER) {
            MedicationIntakeSource.SELF_REPORTED
        } else {
            MedicationIntakeSource.CAREGIVER_REPORTED
        }
        val intake = RecordedMedicationIntake(occurrenceId, now, null, source)
        val updatedProfile = profile.updateOccurrence(occurrence.copy(status = MedicationOccurrenceStatus.RECORDED), now)
            .copy(activeMedications = profile.activeMedications.map {
                if (it.medicationId == occurrence.medicationId) it.copy(lastRecordedIntake = intake) else it
            })
        val snapshot = fixtures
        val withDeduction = snapshot.deductStock(occurrenceId, now)
        val previous = snapshot.corrections[occurrenceId].orEmpty()
        val scope = localScope(profileId, occurrence, expectedVersion, scheduler, reminderRequired = previous.isEmpty())?.first
        scheduler.cancel(scope?.scheduleId ?: occurrence.scheduleId, expectedVersion, scope?.occurrence(occurrenceId) ?: occurrenceId).getOrThrow()
        state.value = (withDeduction ?: snapshot).copy(
            profiles = snapshot.profiles + (profileId to updatedProfile),
            recordedMovements = snapshot.recordedMovements + (occurrenceId to (withDeduction != null)),
            records = snapshot.records + (occurrenceId to FakeIntakeRecord(previous.size + 1L, now,
                authRepository.currentSession.value.uid, source == MedicationIntakeSource.SELF_REPORTED)),
        )
    }

    /** C04 CorrectionEvent on the FAKE profile. The mutex plays the role of the Firestore transaction. */
    internal suspend fun correct(
        profileId: String,
        command: G2WriteCommand.Correction,
        scheduler: LocalReminderScheduler,
    ) = mutex.withLock {
        if (reviewWriteError) throw ContractError.Retryable("Synthetic visual review write failure")
        val reason = correctionReason(command.reason)
        val id = command.occurrenceId
        val (profile, occurrence) = findOccurrence(profileId, id, command.version)
        val snapshot = fixtures
        val previous = snapshot.corrections[id].orEmpty()
        if (occurrence.status != MedicationOccurrenceStatus.RECORDED) {
            // FAKE doses keep their version, so a replay is known by the reason of the last correction.
            if (previous.lastOrNull()?.reason == reason) return@withLock
            throw ContractError.Conflict()
        }
        if (previous.size >= MAX_CORRECTIONS) throw ContractError.Conflict()
        val now = clock()
        val deducted = snapshot.recordedMovements[id] == true
        val counted = deducted && snapshot.countedSince(id)
        val restored = if (deducted && !counted) snapshot.restoreStock(id, now) ?: throw ContractError.Conflict() else snapshot
        val record = snapshot.records[id]
        val correction = IntakeCorrection(
            record?.number ?: (previous.size + 1L), reason, now, authRepository.currentSession.value.uid,
            record?.recordedAt ?: profile.updatedAtEpochMillis, record?.recordedBy, record?.selfReported,
            if (deducted) StockPosting.POSTED else StockPosting.UNLINKED,
            if (deducted) snapshot.movementId(id) else null,
            when {
                counted -> StockReversal.COUNTED
                deducted -> StockReversal.POSTED
                else -> StockReversal.NONE
            },
        )
        val open = occurrence.copy(status = MedicationOccurrenceStatus.SCHEDULED)
        if (open.dueAtEpochMillis > now) {
            val scope = localScope(profileId, open, command.version, scheduler, reminderRequired = false)?.first
            // The dose can come due meanwhile; it then needs no reminder and the correction still counts.
            scheduler.schedule(scope?.scheduleId ?: open.scheduleId, command.version,
                open.reminder().copy(occurrenceId = scope?.occurrence(id) ?: id))
                .onFailure { if (it !is ContractError.Expired) throw it }
        }
        val updated = profile.updateOccurrence(open, now)
        state.value = restored.copy(
            profiles = snapshot.profiles + (profileId to updated.copy(activeMedications = updated.activeMedications.map {
                if (it.lastRecordedIntake?.occurrenceId == id) it.copy(lastRecordedIntake = null) else it
            })),
            recordedMovements = snapshot.recordedMovements - id,
            records = snapshot.records - id,
            corrections = snapshot.corrections + (id to previous + correction),
        )
    }

    internal fun plannedUse(profileId: String): List<PlannedUse> =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) { now ->
            val snapshot = fixtures
            val today = demoDay(now).timeInMillis
            val profile = snapshot.profiles[profileId]
            val medications = profile?.activeMedications.orEmpty().associateBy(ActiveMedication::medicationId)
            profile?.occurrences.orEmpty().filter {
                it.dueAtEpochMillis >= today && it.status in setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED)
            }.mapNotNull { dose ->
                val product = medications[dose.medicationId]?.product ?: return@mapNotNull null
                val link = snapshot.allocations[dose.occurrenceId]
                val unit = link?.let { snapshot.lots[it.householdId].orEmpty().firstOrNull { lot -> lot.lotId == it.lotId }?.unit }
                PlannedUse(product, dose.dueAtEpochMillis,
                    if (link == null || unit == null) null else IntakeAllocation(link.householdId, link.lotId, link.quantity, unit))
            }
        }.getOrThrow()

    internal suspend fun snooze(
        profileId: String,
        occurrenceId: String,
        expectedVersion: Long,
        scheduler: LocalReminderScheduler,
    ) = mutex.withLock {
        val (profile, occurrence) = findOccurrence(profileId, occurrenceId, expectedVersion)
        if (occurrence.status == MedicationOccurrenceStatus.RECORDED) throw ContractError.Conflict()
        val now = clock()
        val corrected = occurrenceId in fixtures.corrections
        val local = localScope(profileId, occurrence, expectedVersion, scheduler, reminderRequired = !corrected)
        val updated = occurrence.copy(
            dueAtEpochMillis = maxOf(now, local?.second?.triggerAtEpochMillis ?: occurrence.dueAtEpochMillis) + SNOOZE_MILLIS,
            status = MedicationOccurrenceStatus.SNOOZED,
        )
        val scope = local?.first
        val reminder = updated.reminder().copy(occurrenceId = scope?.occurrence(occurrenceId) ?: occurrenceId)
        val target = scope?.scheduleId ?: occurrence.scheduleId
        val moved = scheduler.update(target, expectedVersion, reminder)
        // A dose corrected after its time has no reminder left to move.
        if (corrected && moved.exceptionOrNull() is ContractError.NotFound) {
            scheduler.schedule(target, expectedVersion, reminder).getOrThrow()
        } else moved.getOrThrow()
        state.value = fixtures.copy(profiles = fixtures.profiles + (profileId to profile.updateOccurrence(updated, now)))
    }

    private suspend fun localScope(
        profileId: String,
        occurrence: FakeG2MedicationOccurrence,
        version: Long,
        scheduler: LocalReminderScheduler,
        reminderRequired: Boolean,
    ): Pair<S04ReminderScope, ReminderOccurrence?>? {
        if (scheduler !is AndroidLocalReminderScheduler) return null
        val scope = scheduler.scope(profileId, occurrence.scheduleId) ?: throw ContractError.Forbidden()
        val snapshot = scheduler.snapshot(scope.scheduleId).getOrThrow()
        if (snapshot?.scheduleVersion != version) throw ContractError.Conflict()
        val match = snapshot.reminders.find { it.occurrenceId == scope.occurrence(occurrence.occurrenceId) }
        if (match == null && reminderRequired) throw ContractError.Conflict()
        return scope to match
    }

    private fun findOccurrence(
        profileId: String,
        occurrenceId: String,
        expectedVersion: Long,
    ): Pair<FakeG2MedicationProfile, FakeG2MedicationOccurrence> =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) {
            val profile = fixtures.profiles[profileId] ?: throw ContractError.NotFound()
            val occurrence = profile.occurrences.firstOrNull { it.occurrenceId == occurrenceId }
                ?: throw ContractError.NotFound()
            if (occurrence.scheduleVersion != expectedVersion || occurrence.status == MedicationOccurrenceStatus.CANCELED ||
                (occurrence.status != MedicationOccurrenceStatus.RECORDED &&
                    profile.currentScheduleVersions[occurrence.scheduleId] != expectedVersion)
            ) throw ContractError.Conflict()
            profile to occurrence
        }.getOrThrow()

    private fun <T> read(
        targetId: String,
        grants: Map<Pair<String, String>, FakeG2ReadGrant>,
        activeProfileRequired: Boolean,
        load: (now: Long) -> T,
    ): Result<T> {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) return Result.failure(ContractError.Unauthenticated())
        if (targetId.isBlank()) return Result.failure(ContractError.Conflict(message = "Blank G2 target ID"))
        if (activeProfileRequired && targetId != session.activeProfileId) {
            return Result.failure(ContractError.Forbidden())
        }

        val grant = grants[session.uid to targetId]
        if (grant == null || grant.revoked) return Result.failure(ContractError.Forbidden())
        val now = clock()
        if (grant.expiresAtEpochMillis?.let { it <= now } == true) {
            return Result.failure(ContractError.Expired())
        }

        val result = load(now)
        val current = authRepository.currentSession.value
        if (!current.isSignedIn || current.uid.isBlank()) return Result.failure(ContractError.Unauthenticated())
        if (current.uid != session.uid || (activeProfileRequired && current.activeProfileId != targetId)) {
            return Result.failure(ContractError.Forbidden())
        }
        return Result.success(result)
    }
}

internal data class FakeG2MedicationFixtures(
    val medicationGrants: Map<Pair<String, String>, FakeG2ReadGrant> = emptyMap(),
    val stockGrants: Map<Pair<String, String>, FakeG2ReadGrant> = emptyMap(),
    val profiles: Map<String, FakeG2MedicationProfile> = emptyMap(),
    val cabinets: Map<String, CabinetStockSnapshot> = emptyMap(),
    val lots: Map<String, List<StockLot>> = emptyMap(),
    val allocations: Map<String, StockAllocation> = emptyMap(),
    val recordedMovements: Map<String, Boolean> = emptyMap(),
    /** C05 movements per household, oldest first. */
    val stockMovements: Map<String, List<StockMovementRecord>> = emptyMap(),
    /** Who recorded each dose that is recorded now. */
    val records: Map<String, FakeIntakeRecord> = emptyMap(),
    /** C04 corrections per occurrence, oldest first. */
    val corrections: Map<String, List<IntakeCorrection>> = emptyMap(),
) {
    /** Same shape as [nextMovementId]: a dose confirmed again posts a new movement. */
    fun movementId(occurrenceId: String): String {
        val corrected = corrections[occurrenceId].orEmpty().size
        return "movement-" + occurrenceId + if (corrected == 0) "" else "-v" + (corrected + 1)
    }

    /** The lot was counted after [occurrenceId] took its stock; the list keeps the commit order. */
    fun countedSince(occurrenceId: String): Boolean {
        val movements = stockMovements[allocations[occurrenceId]?.householdId].orEmpty()
        val taken = movements.indexOfFirst { it.id == movementId(occurrenceId) }
        return taken >= 0 && movements.drop(taken).any { it.lotId == movements[taken].lotId && it.type == StockChangeType.STOCKTAKE }
    }

    /** Gives back what [occurrenceId] took. The lot may have expired since; the ledger still has to add up. */
    fun restoreStock(occurrenceId: String, now: Long): FakeG2MedicationFixtures? {
        val household = allocations[occurrenceId]?.householdId ?: return null
        val taken = stockMovements[household].orEmpty().firstOrNull { it.id == movementId(occurrenceId) } ?: return null
        val lot = lots[household].orEmpty().firstOrNull { it.lotId == taken.lotId } ?: return null
        return post(household, lot, taken.amount, reversalId(taken.id), now, reversal = true)
    }

    private fun post(household: String, lot: StockLot, delta: BigDecimal, id: String, now: Long, reversal: Boolean = false):
        FakeG2MedicationFixtures {
        val updated = lot.copy(quantity = lot.quantity + delta)
        val cabinet = cabinets[household]
        val record = StockMovementRecord(id, lot.lotId, null, delta.abs(), lot.quantity, updated.quantity, lot.unit, now, reversal = reversal)
        return copy(
            lots = lots + (household to lots[household].orEmpty().map { if (it.lotId == lot.lotId) updated else it }),
            cabinets = if (cabinet == null) cabinets else cabinets + (household to cabinet.copy(
                updatedAtEpochMillis = now,
                items = cabinet.items.map { item ->
                    val available = item.availableQuantity
                    if (item.stockId != lot.stockId || available == null) item else item.copy(availableQuantity = available + delta)
                },
            )),
            stockMovements = stockMovements + (household to stockMovements[household].orEmpty() + record),
        )
    }

    fun deductStock(occurrenceId: String, now: Long): FakeG2MedicationFixtures? {
        val allocation = allocations[occurrenceId] ?: return null
        val household = allocation.householdId
        val cabinet = cabinets[household] ?: return null
        val lotsForHousehold = lots[household].orEmpty()
        val lot = lotsForHousehold.firstOrNull { it.lotId == allocation.lotId } ?: return null
        val stock = cabinet.items.firstOrNull { it.stockId == lot.stockId } ?: return null
        val available = stock.availableQuantity ?: return null
        val quantity = allocation.quantity
        if (lot.expiresAtEpochMillis <= now || quantity.signum() <= 0 || lot.unit != stock.unit ||
            lot.quantity < quantity || available < quantity
        ) return null
        return post(household, lot, quantity.negate(), movementId(occurrenceId), now)
    }
}

internal data class FakeIntakeRecord(val number: Long, val recordedAt: Long, val recordedBy: String, val selfReported: Boolean)

internal data class FakeG2ReadGrant(val expiresAtEpochMillis: Long? = null, val revoked: Boolean = false)

internal data class FakeG2MedicationProfile(
    val revision: Long,
    val updatedAtEpochMillis: Long,
    val activeMedications: List<ActiveMedication>,
    val currentScheduleVersions: Map<String, Long> = emptyMap(),
    val occurrences: List<FakeG2MedicationOccurrence> = emptyList(),
) {
    fun updateOccurrence(updated: FakeG2MedicationOccurrence, now: Long) = copy(
        revision = revision + 1,
        updatedAtEpochMillis = now,
        occurrences = occurrences.map { if (it.occurrenceId == updated.occurrenceId) updated else it },
    )
}

internal data class FakeG2MedicationOccurrence(
    val occurrenceId: String,
    val scheduleId: String,
    val scheduleVersion: Long,
    val medicationId: String,
    val scheduledAtEpochMillis: Long,
    val dueAtEpochMillis: Long,
    val scheduleZoneId: String,
    val status: MedicationOccurrenceStatus,
) {
    fun reminder() = ReminderOccurrence(
        occurrenceId, dueAtEpochMillis, dueAtEpochMillis + 3_600_000L, medicationId,
    )

    fun toContract(medication: ActiveMedication) = MedicationOccurrence(
        occurrenceId = occurrenceId,
        scheduleId = scheduleId,
        scheduleVersion = scheduleVersion,
        medicationId = medicationId,
        product = medication.product,
        doseText = medication.doseText,
        scheduledAtEpochMillis = scheduledAtEpochMillis,
        dueAtEpochMillis = dueAtEpochMillis,
        scheduleZoneId = scheduleZoneId,
        status = status,
        source = medication.source,
    )
}

internal fun DavCatalogDrug.toMedicationProduct() = MedicationProduct(
    displayName = medicineName,
    strengthText = strengthText,
    dosageForm = dosageForm,
    dav = DavMedicationSource(sourceId, sourceUrl, retrievedAtUtc),
    activeIngredientText = activeIngredientText,
)

internal fun demoMedicationFixtures(now: Long): FakeG2MedicationFixtures {
    val owner = "fake-owner-001"
    val profileId = DEMO_PROFILE_ID
    val householdId = DEMO_HOUSEHOLD_ID
    val product = DavCatalogSample.entries.first().toMedicationProduct()
    val medication = ActiveMedication(
        medicationId = "medication-demo-001",
        product = product,
        doseText = null,
        source = MedicationUseSource(MedicationUseSourceKind.USER_DECLARED, "declaration-demo-001", now),
        lastRecordedIntake = null,
    )
    val due = minOf(now + 3_600_000L, demoDay(now, 1).timeInMillis - 1)
    val occurrence = FakeG2MedicationOccurrence(
        occurrenceId = "occurrence-demo-001",
        scheduleId = "schedule-demo-001",
        scheduleVersion = 1L,
        medicationId = medication.medicationId,
        scheduledAtEpochMillis = due,
        dueAtEpochMillis = due,
        scheduleZoneId = SCHEDULE_ZONE,
        status = MedicationOccurrenceStatus.SCHEDULED,
    )
    val firstLot = StockLot(
        DEMO_LOT_ID, DEMO_STOCK_ID, product, BigDecimal(3), G2_TABLET_UNIT, demoDay(now, 60).timeInMillis,
    )
    val secondLot = firstLot.copy(
        lotId = "LOT-002", quantity = BigDecimal(5), expiresAtEpochMillis = demoDay(now, 181).timeInMillis,
    )
    return FakeG2MedicationFixtures(
        medicationGrants = mapOf(
            (owner to profileId) to FakeG2ReadGrant(),
            ("fake-family_caregiver-001" to profileId) to FakeG2ReadGrant(),
        ),
        stockGrants = mapOf(
            (owner to householdId) to FakeG2ReadGrant(),
            ("fake-view_only-001" to householdId) to FakeG2ReadGrant(),
        ),
        profiles = mapOf(
            profileId to FakeG2MedicationProfile(
                revision = 1L,
                updatedAtEpochMillis = now,
                activeMedications = listOf(medication),
                currentScheduleVersions = mapOf(occurrence.scheduleId to occurrence.scheduleVersion),
                occurrences = listOf(occurrence),
            ),
        ),
        cabinets = mapOf(
            householdId to CabinetStockSnapshot(
                householdId = householdId,
                updatedAtEpochMillis = now,
                items = listOf(CabinetStockItem(DEMO_STOCK_ID, product, BigDecimal(8), firstLot.unit, BigDecimal(8))),
            ),
        ),
        lots = mapOf(householdId to listOf(firstLot, secondLot) + demoFrameLots(now)),
        allocations = mapOf(occurrence.occurrenceId to StockAllocation(householdId, firstLot.lotId, BigDecimal.ONE)),
    )
}
