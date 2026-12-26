package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C04 CorrectionEvent (#126): the command, its journal form and the FAKE store. */
class C04CorrectionTest {
    private var now = 1_800_000_000_000L
    private val auth = FakeAuthRepository(SessionCleanupRegistry())
    private val source = FakeG2MedicationReadApi(auth, demoMedicationFixtures(now)) { now }
    private val scheduler = FakeLocalReminderScheduler(clock = { now })

    @Test fun commandKeepsItsReasonAndSharesTheKeyOfTheDoseVersion() {
        val command = G2WriteCommand.Correction("dose", 3L, "Bấm nhầm người")
        assertEquals(command, G2CommandCodec.decode(G2CommandCodec.encode(command)))
        assertEquals(G2WriteCommand.Intake("dose", 3L, false).requestIdForExistingEntity(), command.requestIdForExistingEntity())
        assertEquals(G2WriteKind.CONFIRM.action, command.kind.action)
    }

    @Test fun reasonIsMandatory() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val dose = confirm()
        listOf("", "  \n", "x".repeat(MAX_CORRECTION_REASON + 1)).forEach { reason ->
            assertTrue(g2Result { correct(dose.occurrence.scheduleVersion, reason) }.exceptionOrNull() is ContractError.Conflict)
        }
        assertEquals(MedicationOccurrenceStatus.RECORDED, row().occurrence.status)
        assertEquals("kept", correctionReason("  kept "))
    }

    @Test fun correctionReopensTheDoseKeepsTheRecordAndReturnsStockOnce() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val recordedAt = now
        val version = confirm().occurrence.scheduleVersion
        assertEquals(BigDecimal(2), lot().quantity)
        now += 60_000L

        correct(version, "Bấm nhầm")
        correct(version, "Bấm nhầm") // Replay of an unacknowledged request.

        val open = row()
        assertEquals(MedicationOccurrenceStatus.SCHEDULED, open.occurrence.status)
        assertNull(open.stockDeducted)
        val entry = open.corrections.single()
        assertEquals("Bấm nhầm", entry.reason)
        assertEquals(recordedAt, entry.recordedAt)
        assertEquals(now, entry.correctedAt)
        assertEquals(StockReversal.POSTED, entry.reversal)
        assertEquals(BigDecimal(3), lot().quantity)
        assertEquals(BigDecimal(8), source.stock(DEMO_HOUSEHOLD_ID).getOrThrow().items.single().availableQuantity)
        assertNull(source.currentMedications(DEMO_PROFILE_ID).getOrThrow().items.single().lastRecordedIntake)
        val history = source.stockHistory(DEMO_HOUSEHOLD_ID, DEMO_LOT_ID).getOrThrow()
        assertEquals(listOf(true, false), history.map { it.reversal })
        assertEquals(reversalId(history.last().id), history.first().id)
        assertEquals("The reminder is back", 1, scheduler.scheduledReminders.value.size)
        assertTrue(g2Result { correct(version, "Lý do khác") }.exceptionOrNull() is ContractError.Conflict)
    }

    @Test fun aCorrectedDoseCanBeRecordedAndCorrectedAgain() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        repeat(2) { round ->
            val version = confirm().occurrence.scheduleVersion
            assertEquals(BigDecimal(2), lot().quantity)
            correct(version, "Lần ${round + 1}")
            assertEquals(BigDecimal(3), lot().quantity)
        }
        assertEquals(listOf("Lần 1", "Lần 2"), row().corrections.map { it.reason })
        assertEquals(4, source.stockHistory(DEMO_HOUSEHOLD_ID, DEMO_LOT_ID).getOrThrow().map { it.id }.toSet().size)
    }

    /** #138: 3 in the lot, one recorded by mistake, counted as 3 again, then corrected. */
    @Test fun aLotCountedAfterTheMistakenRecordKeepsTheCountedBalance() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val version = confirm().occurrence.scheduleVersion
        assertEquals(BigDecimal(2), lot().quantity)
        count(BigDecimal(3), "count-1")

        correct(version, "Bấm nhầm")
        correct(version, "Bấm nhầm") // Replay of an unacknowledged request.

        assertEquals(BigDecimal(3), lot().quantity)
        assertEquals(BigDecimal(8), source.stock(DEMO_HOUSEHOLD_ID).getOrThrow().items.single().availableQuantity)
        assertEquals(StockReversal.COUNTED, row().corrections.single().reversal)
        assertTrue(source.stockHistory(DEMO_HOUSEHOLD_ID, DEMO_LOT_ID).getOrThrow().none { it.reversal })

        // The next record is made after the count, so it takes one and gives it back.
        val again = confirm().occurrence.scheduleVersion
        assertEquals(BigDecimal(2), lot().quantity)
        correct(again, "Sai người")
        assertEquals(BigDecimal(3), lot().quantity)
        assertEquals(listOf(StockReversal.COUNTED, StockReversal.POSTED), row().corrections.map { it.reversal })
    }

    @Test fun aCountBeforeTheRecordOrOfAnotherLotStillReturnsTheStock() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        count(BigDecimal(5), "count-1")
        val version = confirm().occurrence.scheduleVersion
        count(BigDecimal(1), "count-2", "LOT-002")
        correct(version, "Bấm nhầm")
        assertEquals(StockReversal.POSTED, row().corrections.single().reversal)
        assertEquals(BigDecimal(5), lot().quantity)
    }

    @Test fun aDoseCorrectedAfterItsTimeStaysOpenAndCanBeSnoozed() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val dose = confirm().occurrence
        now = dose.dueAtEpochMillis + 60_000L
        correct(dose.scheduleVersion, "Chưa uống")
        assertTrue(scheduler.scheduledReminders.value.isEmpty())
        source.snooze(DEMO_PROFILE_ID, dose.occurrenceId, dose.scheduleVersion, scheduler)
        assertEquals(MedicationOccurrenceStatus.SNOOZED, row().occurrence.status)
        assertEquals(now + SNOOZE_MILLIS, scheduler.scheduledReminders.value.single().reminder.triggerAtEpochMillis)
    }

    @Test fun aDoseThatComesDueWhileSavingIsStillCorrected() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val dose = confirm().occurrence
        val later = FakeLocalReminderScheduler(clock = { dose.dueAtEpochMillis + 1L })
        source.correct(DEMO_PROFILE_ID, G2WriteCommand.Correction(dose.occurrenceId, dose.scheduleVersion, "Bấm nhầm"), later)
        assertTrue(later.scheduledReminders.value.isEmpty())
        assertEquals("Bấm nhầm", row().corrections.single().reason)
        assertEquals(BigDecimal(3), lot().quantity)
    }

    /** #139: the dose of the day before is offered again, corrected once and then open like any other dose. */
    @Test fun aDoseRecordedOnAnEarlierDayCanStillBeCorrected() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val dose = confirm()
        assertTrue("Today's list already has it", earlier().isEmpty())
        now += DAY

        assertTrue(source.today(DEMO_PROFILE_ID, scheduler).isEmpty())
        val old = earlier().single()
        assertEquals(dose, old)
        assertTrue("Never twice", earlier(setOf(dose.occurrence.occurrenceId)).isEmpty())
        repeat(2) { correct(old.occurrence.scheduleVersion, "Bấm nhầm hôm qua") }

        assertEquals(BigDecimal(3), lot().quantity)
        assertTrue(earlier().isEmpty())
        val open = row()
        assertEquals(MedicationOccurrenceStatus.SCHEDULED, open.occurrence.status)
        assertEquals("Bấm nhầm hôm qua", open.corrections.single().reason)
        assertEquals(1, source.stockHistory(DEMO_HOUSEHOLD_ID, DEMO_LOT_ID).getOrThrow().count { it.reversal })
        confirm()
        assertEquals(BigDecimal(2), lot().quantity)
    }

    @Test fun earlierDosesEndAfterSevenDays() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        confirm()
        now += EARLIER_DAYS * DAY
        assertEquals(1, earlier().size)
        now += DAY
        assertTrue(earlier().isEmpty())
    }

    @Test fun savedDosesAreSplitAtTheStartOfTheDay() {
        val today = demoDay(now).timeInMillis
        val first = demoDay(now, -EARLIER_DAYS).timeInMillis
        fun at(changedAt: Long, status: MedicationOccurrenceStatus = MedicationOccurrenceStatus.RECORDED) =
            saved().let { it.copy(occurrence = it.occurrence.copy(status = status), changedAt = changedAt) }
        val doses = listOf(first - 1, first, today - 1, today).map { at(it) } +
            listOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED, MedicationOccurrenceStatus.CANCELED).map { at(today - 1, it) }
        assertEquals(listOf(today - 1, first), doses.recordedBefore(today).map { it.changedAt })
    }

    @Test fun aRepeatedConfirmationNeverSharesAMovementAndReusesHeldStock() {
        val dose = saved()
        assertEquals("movement-dose", dose.nextMovementId(1L))
        val returned = dose.copy(corrections = listOf(correction(StockReversal.POSTED)))
        assertNotEquals("movement-dose", returned.nextMovementId(3L))
        assertEquals("movement-dose-v4", returned.nextMovementId(3L))
        assertNull(returned.heldMovementId)
        assertEquals("movement-dose", dose.copy(corrections = listOf(correction(StockReversal.PENDING))).heldMovementId)
    }

    /** Rules answer a stale write and a missing right with the same denial. */
    @Test fun aDeniedCorrectionLeavesTheStockOnlyWhenTheRightsAreGone() = runTest {
        class Denied : Exception()
        suspend fun run(rights: List<Boolean>, denials: Int): Pair<List<Boolean>, Throwable?> {
            val left = rights.toMutableList()
            val commits = mutableListOf<Boolean>()
            val error = g2Result {
                commitWithStock({ left.removeAt(0) }, { it is Denied }) { useStock ->
                    commits += useStock
                    if (commits.size <= denials) throw Denied()
                }
            }.exceptionOrNull()
            return commits to error
        }

        assertEquals(listOf(true) to null, run(listOf(true), denials = 0))
        assertEquals("Another device wrote first", listOf(true, true) to null, run(listOf(true, true), denials = 1))
        assertEquals("The rights were revoked", listOf(true, false) to null, run(listOf(true, false), denials = 1))
        assertEquals("No rights from the start", listOf(false) to null, run(listOf(false), denials = 0))
        val (commits, error) = run(listOf(true, true, true), denials = 2)
        assertEquals("Never saved without the stock", listOf(true, true), commits)
        assertTrue(error is ContractError.Retryable)
        assertTrue(run(listOf(false), denials = 1).second is Denied)
        assertTrue(run(listOf(true, false), denials = 2).second is Denied)
    }

    private fun correction(reversal: StockReversal) =
        IntakeCorrection(2L, "Bấm nhầm", now, "owner", now, "owner", true, StockPosting.POSTED, "movement-dose", reversal)

    private fun saved(): SavedIntake {
        val template = demoMedicationFixtures(now).profiles.getValue(DEMO_PROFILE_ID)
        val occurrence = template.occurrences.single().toContract(template.activeMedications.single()).copy(occurrenceId = "dose")
        return SavedIntake(occurrence, null, null, null, null, null, now)
    }

    private suspend fun earlier(shown: Set<String> = emptySet()) = source.earlier(DEMO_PROFILE_ID, shown)

    private suspend fun row() = source.today(DEMO_PROFILE_ID, scheduler).single()
    private fun lot() = source.lots(DEMO_HOUSEHOLD_ID).getOrThrow().single { it.lotId == DEMO_LOT_ID }

    private suspend fun count(quantity: BigDecimal, id: String, lot: String = DEMO_LOT_ID) =
        source.changeStock(DEMO_HOUSEHOLD_ID, id, StockChange(StockChangeType.STOCKTAKE, lot, quantity = quantity, reason = "Đếm lại"))

    private suspend fun confirm(): DayIntake {
        val dose = row().occurrence
        source.confirm(DEMO_PROFILE_ID, dose.occurrenceId, dose.scheduleVersion, scheduler)
        return row()
    }

    private suspend fun correct(version: Long, reason: String) =
        source.correct(DEMO_PROFILE_ID, G2WriteCommand.Correction("occurrence-demo-001", version, reason), scheduler)

    private companion object { const val DAY = 86_400_000L }
}
