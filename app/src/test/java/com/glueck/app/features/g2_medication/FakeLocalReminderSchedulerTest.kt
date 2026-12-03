package com.glueck.app.features.g2_medication

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.core.contracts.ReminderTiming
import com.glueck.app.features.g2_medication.data.FakeLocalReminderScheduler
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeLocalReminderSchedulerTest {
    private var now = 1_000L
    private var permission = true
    private val scheduler = FakeLocalReminderScheduler({ now }, { permission })
    private val first = ReminderOccurrence("dose-01", 2_000L, 3_000L, "fake-prescription-01")
    private val second = ReminderOccurrence("dose-02", 4_000L, 5_000L, "fake-prescription-01")

    @Test
    fun duplicateSchedule_registersOneOccurrenceAcrossRepeatedCoroutineCalls() = runTest {
        val results = List(10) { async { scheduler.schedule("g2:profile-01", 1L, first) } }.awaitAll()

        assertTrue(results.all { it.isSuccess })
        assertEquals(listOf(first), scheduler.scheduledReminders.value.map { it.reminder })
        assertEquals(listOf(first), scheduler.currentSchedules().getOrThrow().single().reminders)
    }

    @Test
    fun changedDuplicate_requiresUpdateAndDoesNotReplaceExistingTime() = runTest {
        scheduler.schedule("g2:profile-01", 1L, first).getOrThrow()

        val result = scheduler.schedule("g2:profile-01", 1L, first.copy(triggerAtEpochMillis = 2_500L))

        assertTrue(result.exceptionOrNull() is ContractError.Conflict)
        assertEquals(2_000L, scheduler.scheduledReminders.value.single().reminder.triggerAtEpochMillis)
    }

    @Test
    fun sameVersionScheduleDeltas_extendDesiredSetAndRejectEarlierSnapshot() = runTest {
        scheduler.schedule("g2:profile-01", 1L, first).getOrThrow()
        scheduler.schedule("g2:profile-01", 1L, second).getOrThrow()

        assertTrue(scheduler.reconcile(snapshot(1L, first)).exceptionOrNull() is ContractError.Conflict)
        val result = scheduler.reconcile(snapshot(1L, second, first)).getOrThrow()

        assertEquals(listOf(first, second), scheduler.scheduledReminders.value.map { it.reminder })
        assertEquals(snapshot(1L, second, first), scheduler.currentSchedules().getOrThrow().single())
        assertEquals(2, result.scheduledCount)
        assertEquals(0, result.cancelledCount)
    }

    @Test
    fun sameVersionUpdateAndCancelDeltas_requireLatestContentsWhenReconciling() = runTest {
        scheduler.reconcile(snapshot(1L, first, second)).getOrThrow()
        val changed = first.copy(triggerAtEpochMillis = 2_500L)

        scheduler.update("g2:profile-01", 1L, changed).getOrThrow()
        assertTrue(scheduler.reconcile(snapshot(1L, first, second)).exceptionOrNull() is ContractError.Conflict)
        scheduler.reconcile(snapshot(1L, changed, second)).getOrThrow()
        scheduler.cancel("g2:profile-01", 1L, second.occurrenceId).getOrThrow()
        scheduler.cancel("g2:profile-01", 1L, second.occurrenceId).getOrThrow()
        assertTrue(scheduler.reconcile(snapshot(1L, changed, second)).exceptionOrNull() is ContractError.Conflict)

        val result = scheduler.reconcile(snapshot(1L, changed)).getOrThrow()

        assertEquals(changed, scheduler.scheduledReminders.value.single().reminder)
        assertEquals(snapshot(1L, changed), scheduler.currentSchedules().getOrThrow().single())
        assertEquals(1, result.scheduledCount)
        assertEquals(0, result.cancelledCount)
    }

    @Test
    fun expiredUpdate_keepsPreviousRegistrationAndVersion() = runTest {
        scheduler.schedule("g2:profile-01", 1L, first).getOrThrow()
        val before = scheduler.scheduledReminders.value.single()

        val result = scheduler.update("g2:profile-01", 2L, first.copy(triggerAtEpochMillis = now))

        assertTrue(result.exceptionOrNull() is ContractError.Expired)
        assertEquals(before, scheduler.scheduledReminders.value.single())
        assertEquals(snapshot(1L, first), scheduler.currentSchedules().getOrThrow().single())
    }

    @Test
    fun update_replacesTimeAndVersionWithoutDuplicatingOccurrence() = runTest {
        scheduler.schedule("g2:profile-01", 1L, first).getOrThrow()
        val changed = first.copy(triggerAtEpochMillis = 2_500L)

        scheduler.update("g2:profile-01", 2L, changed).getOrThrow()
        scheduler.update("g2:profile-01", 2L, changed).getOrThrow()

        val registration = scheduler.scheduledReminders.value.single()
        assertEquals(changed, registration.reminder)
        assertEquals(2L, registration.scheduleVersion)
        assertEquals(listOf(changed), scheduler.currentSchedules().getOrThrow().single().reminders)
    }

    @Test
    fun cancel_isIdempotentAndSameVersionReconcileCannotResurrectIt() = runTest {
        scheduler.schedule("g2:profile-01", 1L, first).getOrThrow()
        scheduler.cancel("g2:profile-01", 2L, first.occurrenceId).getOrThrow()
        scheduler.cancel("g2:profile-01", 2L, first.occurrenceId).getOrThrow()

        assertTrue(scheduler.scheduledReminders.value.isEmpty())
        assertEquals(emptyList<ReminderOccurrence>(), scheduler.currentSchedules().getOrThrow().single().reminders)
        val staleContents = scheduler.reconcile(snapshot(2L, first))
        assertTrue(staleContents.exceptionOrNull() is ContractError.Conflict)
        assertTrue(scheduler.scheduledReminders.value.isEmpty())
    }

    @Test
    fun updateMissing_returnsNotFoundAndDoesNotInsert() = runTest {
        val result = scheduler.update("g2:profile-01", 1L, first)

        assertTrue(result.exceptionOrNull() is ContractError.NotFound)
        assertTrue(scheduler.scheduledReminders.value.isEmpty())
        assertTrue(scheduler.currentSchedules().getOrThrow().isEmpty())
    }

    @Test
    fun deniedExactAlarm_registersOnlySimulatedInexactFallback() = runTest {
        permission = false

        val result = scheduler.schedule("g2:profile-01", 1L, first).getOrThrow()

        assertFalse(scheduler.hasExactAlarmPermission())
        assertEquals(ReminderTiming.INEXACT, result.timing)
        assertTrue(result.isSimulated)
        assertEquals(listOf(first), scheduler.scheduledReminders.value.map { it.reminder })
    }

    @Test
    fun permissionRevocation_sameVersionReconcileDowngradesExistingRegistration() = runTest {
        scheduler.reconcile(snapshot(1L, first)).getOrThrow()
        assertEquals(ReminderTiming.EXACT, scheduler.scheduledReminders.value.single().timing)
        permission = false

        scheduler.reconcile(snapshot(1L, first)).getOrThrow()

        assertEquals(ReminderTiming.INEXACT, scheduler.scheduledReminders.value.single().timing)
        assertTrue(scheduler.scheduledReminders.value.single().isSimulated)
    }

    @Test
    fun securityExceptionFromPermission_isTreatedAsDeniedWithoutCrashing() = runTest {
        val deniedScheduler = FakeLocalReminderScheduler({ now }, { throw SecurityException("denied") })

        assertEquals(ReminderTiming.INEXACT, deniedScheduler.schedule("g2:profile-01", 1L, first).getOrThrow().timing)
        assertFalse(deniedScheduler.hasExactAlarmPermission())
    }

    @Test
    fun newerSnapshot_cancelsRemovedOccurrenceAndPreservesOtherSchedules() = runTest {
        scheduler.reconcile(snapshot(1L, first)).getOrThrow()
        val other = ReminderOccurrence("visit-01", 6_000L, 7_000L, "fake-visit-01")
        scheduler.schedule("g3:profile-02", 4L, other).getOrThrow()

        val result = scheduler.reconcile(snapshot(2L, second)).getOrThrow()

        assertEquals(setOf("dose-02", "visit-01"), scheduler.scheduledReminders.value.map { it.reminder.occurrenceId }.toSet())
        assertEquals(1, result.cancelledCount)
        assertEquals(1, result.scheduledCount)
        assertEquals(4L, scheduler.scheduledReminders.value.single { it.scheduleId == "g3:profile-02" }.scheduleVersion)
    }

    @Test
    fun newerSnapshot_replacesTimeForRetainedOccurrenceAndPreservesOtherSchedules() = runTest {
        scheduler.reconcile(snapshot(1L, first)).getOrThrow()
        val original = scheduler.scheduledReminders.value.single()
        assertEquals(first, original.reminder)
        assertEquals(1L, original.scheduleVersion)

        val other = ReminderOccurrence("visit-01", 6_000L, 7_000L, "fake-visit-01")
        val otherRegistration = scheduler.schedule("g3:profile-02", 4L, other).getOrThrow()
        val changed = first.copy(triggerAtEpochMillis = 2_500L)

        val result = scheduler.reconcile(snapshot(2L, changed)).getOrThrow()

        val registrations = scheduler.scheduledReminders.value
        assertEquals(2, registrations.size)
        val updated = registrations.single { it.reminder.occurrenceId == first.occurrenceId }
        assertEquals(original.copy(scheduleVersion = 2L, reminder = changed), updated)
        assertEquals(otherRegistration, registrations.single { it.scheduleId == "g3:profile-02" })
        assertEquals(2L, result.scheduleVersion)
        assertEquals(1, result.scheduledCount)
        assertEquals(0, result.cancelledCount)
        assertEquals(0, result.skippedPastCount)
    }

    @Test
    fun sameVersion_repeatsWithoutDuplicatesOrUnnecessaryCancellations() = runTest {
        scheduler.reconcile(snapshot(2L, first, second)).getOrThrow()
        val before = scheduler.scheduledReminders.value
        assertEquals(2, before.size)
        val expected = before.sortedBy { it.reminder.occurrenceId }
        assertEquals(listOf(first, second), expected.map { it.reminder })
        val replay = snapshot(2L, second, first)

        repeat(3) {
            val result = scheduler.reconcile(replay).getOrThrow()

            val registrations = scheduler.scheduledReminders.value
            assertEquals(2, registrations.size)
            assertEquals(2, registrations.map { it.reminder.occurrenceId }.toSet().size)
            assertEquals(expected, registrations.sortedBy { it.reminder.occurrenceId })
            assertEquals(2, result.scheduledCount)
            assertEquals(0, result.cancelledCount)
            assertEquals(0, result.skippedPastCount)
        }
    }

    @Test
    fun oldVersion_rejectedForAllMutationsWithoutRollingBack() = runTest {
        scheduler.reconcile(snapshot(3L, second)).getOrThrow()

        val results = listOf(
            scheduler.reconcile(snapshot(2L, first)),
            scheduler.schedule("g2:profile-01", 2L, first),
            scheduler.update("g2:profile-01", 2L, second),
            scheduler.cancel("g2:profile-01", 2L, second.occurrenceId),
        )

        results.forEach {
            val error = it.exceptionOrNull()
            assertTrue(error is ContractError.Conflict)
            assertEquals(3L, (error as ContractError.Conflict).serverRevision)
        }
        assertEquals(listOf(second), scheduler.scheduledReminders.value.map { it.reminder })
    }

    @Test
    fun sameVersionWithDifferentContents_rejectedWithoutPartialMutation() = runTest {
        scheduler.reconcile(snapshot(1L, first)).getOrThrow()

        val result = scheduler.reconcile(snapshot(1L, second))

        assertTrue(result.exceptionOrNull() is ContractError.Conflict)
        assertEquals(listOf(first), scheduler.scheduledReminders.value.map { it.reminder })
    }

    @Test
    fun reconcile_skipsPastOccurrencesAtClockBoundaryWithoutCatchUpAlarm() = runTest {
        scheduler.reconcile(snapshot(1L, first, second)).getOrThrow()
        now = 2_000L

        val result = scheduler.reconcile(snapshot(1L, first, second)).getOrThrow()

        assertEquals(listOf(second), scheduler.scheduledReminders.value.map { it.reminder })
        assertEquals(1, result.skippedPastCount)
        assertEquals(1, result.cancelledCount)
        // Retain the desired set so replaying the same version remains valid.
        assertEquals(2, scheduler.currentSchedules().getOrThrow().single().reminders.size)
    }

    @Test
    fun schedulePast_returnsExpiredWithoutRegistration() = runTest {
        now = 2_000L

        assertTrue(scheduler.schedule("g2:profile-01", 1L, first).exceptionOrNull() is ContractError.Expired)
        assertTrue(scheduler.scheduledReminders.value.isEmpty())
    }

    @Test
    fun invalidSnapshot_doesNotCancelPreviousVersion() = runTest {
        scheduler.reconcile(snapshot(1L, first)).getOrThrow()
        val invalid = second.copy(expiresAtEpochMillis = second.triggerAtEpochMillis)

        assertTrue(scheduler.reconcile(snapshot(2L, invalid)).exceptionOrNull() is ContractError.Conflict)
        assertTrue(scheduler.reconcile(snapshot(2L, second, second)).exceptionOrNull() is ContractError.Conflict)
        assertEquals(listOf(first), scheduler.scheduledReminders.value.map { it.reminder })
        assertEquals(1L, scheduler.currentSchedules().getOrThrow().single().scheduleVersion)
    }

    @Test
    fun occurrenceCollisionAcrossSchedules_rejectedWithoutChangingEitherSchedule() = runTest {
        scheduler.reconcile(snapshot(1L, first)).getOrThrow()

        val result = scheduler.reconcile(ReminderScheduleSnapshot("g4:profile-02", 1L, listOf(first)))

        assertTrue(result.exceptionOrNull() is ContractError.Conflict)
        assertEquals("g2:profile-01", scheduler.scheduledReminders.value.single().scheduleId)
        assertEquals(1, scheduler.currentSchedules().getOrThrow().size)
    }

    @Test
    fun emptySnapshot_cancelsAllAndRetainsVersionWatermark() = runTest {
        scheduler.reconcile(snapshot(1L, first, second)).getOrThrow()

        assertEquals(2, scheduler.reconcile(snapshot(2L)).getOrThrow().cancelledCount)
        assertTrue(scheduler.scheduledReminders.value.isEmpty())
        assertTrue(scheduler.reconcile(snapshot(1L, first)).exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun publishedRegistrations_cannotBeMutatedOutsideScheduler() = runTest {
        scheduler.reconcile(snapshot(1L, first, second)).getOrThrow()

        assertThrows(UnsupportedOperationException::class.java) {
            val exposed = scheduler.scheduledReminders.value as MutableList
            exposed[0] = exposed[0].copy(reminder = second)
        }

        assertEquals(listOf("dose-01", "dose-02"), scheduler.scheduledReminders.value.map { it.reminder.occurrenceId })
        assertEquals(2, scheduler.currentSchedules().getOrThrow().single().reminders.size)
    }

    private fun snapshot(version: Long, vararg reminders: ReminderOccurrence) =
        ReminderScheduleSnapshot("g2:profile-01", version, reminders.toList())
}
