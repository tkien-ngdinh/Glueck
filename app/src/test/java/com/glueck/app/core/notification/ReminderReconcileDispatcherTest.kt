package com.glueck.app.core.notification

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.LocalReminderScheduleSource
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderReconcileResult
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.core.contracts.ReminderTiming
import com.glueck.app.features.g2_medication.data.FakeLocalReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderReconcileDispatcherTest {
    private var now = 1_000L
    private var permission = true
    private val scheduler = FakeLocalReminderScheduler({ now }, { permission })
    private val dispatcher = ReminderReconcileDispatcher(scheduler, scheduler)
    private val snapshot = ReminderScheduleSnapshot(
        "g2:profile-01", 1L,
        listOf(ReminderOccurrence("dose-01", 2_000L, 3_000L, "fake-prescription-01")),
    )

    @Test
    fun bootCompleted_reconcilesCurrentLocalScheduleAndPermission() = runTest {
        assertDispatchReconciles(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED")
    }

    @Test
    fun timeSet_reconcilesCurrentLocalScheduleAndPermission() = runTest {
        assertDispatchReconciles(ReminderReceiverKind.TIME_CHANGE, "android.intent.action.TIME_SET")
    }

    @Test
    fun timezoneChanged_reconcilesCurrentLocalScheduleAndPermission() = runTest {
        assertDispatchReconciles(ReminderReceiverKind.TIME_CHANGE, "android.intent.action.TIMEZONE_CHANGED")
    }

    @Test
    fun clockMovedForward_timeChangeRemovesPastRegistration() = runTest {
        scheduler.reconcile(snapshot).getOrThrow()
        now = 2_000L

        dispatcher.dispatch(ReminderReceiverKind.TIME_CHANGE, "android.intent.action.TIME_SET").getOrThrow()

        assertTrue(scheduler.scheduledReminders.value.isEmpty())
        assertEquals(listOf(snapshot), scheduler.currentSchedules().getOrThrow())
    }

    @Test
    fun wrongNullAndCrossReceiverActions_doNotReconcileOrReadSource() = runTest {
        scheduler.reconcile(snapshot).getOrThrow()
        permission = false
        val noReadSource = object : LocalReminderScheduleSource {
            override suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>> =
                error("Unrecognized actions must not read source")
        }
        val guardedDispatcher = ReminderReconcileDispatcher(noReadSource, scheduler)
        val rejected = listOf(
            ReminderReceiverKind.BOOT to null,
            ReminderReceiverKind.BOOT to "android.intent.action.TIME_SET",
            ReminderReceiverKind.TIME_CHANGE to "android.intent.action.BOOT_COMPLETED",
            ReminderReceiverKind.TIME_CHANGE to "android.intent.action.TIME_TICK",
            ReminderReceiverKind.TIME_CHANGE to "unknown.action",
        )

        rejected.forEach { (kind, action) -> guardedDispatcher.dispatch(kind, action).getOrThrow() }

        assertEquals(ReminderTiming.EXACT, scheduler.scheduledReminders.value.single().timing)
    }

    @Test
    fun sourceFailure_isReportedWithoutCancellingCurrentReminder() = runTest {
        scheduler.reconcile(snapshot).getOrThrow()
        val unavailable = object : LocalReminderScheduleSource {
            override suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>> =
                Result.failure(ContractError.Retryable())
        }

        val result = ReminderReconcileDispatcher(unavailable, scheduler)
            .dispatch(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED")

        assertTrue(result.exceptionOrNull() is ContractError.Retryable)
        assertEquals(listOf("dose-01"), scheduler.scheduledReminders.value.map { it.reminder.occurrenceId })
    }

    @Test
    fun staleSourceSnapshot_propagatesConflictAndKeepsNewerSchedule() = runTest {
        scheduler.reconcile(snapshot.copy(scheduleVersion = 2L)).getOrThrow()
        val staleSource = object : LocalReminderScheduleSource {
            override suspend fun currentSchedules() = Result.success(listOf(snapshot))
        }

        val result = ReminderReconcileDispatcher(staleSource, scheduler)
            .dispatch(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED")

        assertTrue(result.exceptionOrNull() is ContractError.Conflict)
        assertEquals(2L, scheduler.scheduledReminders.value.single().scheduleVersion)
    }

    @Test
    fun middleSnapshotFailure_stillRestoresSchedulesBeforeAndAfterIt() = runTest {
        val before = snapshot.copy(scheduleId = "g3:before", reminders = listOf(
            snapshot.reminders.single().copy(occurrenceId = "visit-before"),
        ))
        val after = snapshot.copy(scheduleId = "g4:after", reminders = listOf(
            snapshot.reminders.single().copy(occurrenceId = "shift-after"),
        ))
        scheduler.reconcile(snapshot.copy(scheduleVersion = 2L)).getOrThrow()
        permission = false
        val localSource = object : LocalReminderScheduleSource {
            override suspend fun currentSchedules() = Result.success(listOf(before, snapshot, after))
        }

        val result = ReminderReconcileDispatcher(localSource, scheduler)
            .dispatch(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED")

        assertTrue(result.exceptionOrNull() is ContractError.Conflict)
        val registrations = scheduler.scheduledReminders.value
        assertEquals(3, registrations.size)
        for (restored in listOf(before, after)) {
            val registration = registrations.single { it.scheduleId == restored.scheduleId }
            assertEquals(restored.reminders.single(), registration.reminder)
            assertEquals(ReminderTiming.INEXACT, registration.timing)
        }
        val unchanged = registrations.single { it.scheduleId == snapshot.scheduleId }
        assertEquals(2L, unchanged.scheduleVersion)
        assertEquals(ReminderTiming.EXACT, unchanged.timing)
    }

    @Test
    fun multipleFailures_areReportedAfterRemainingSchedulesAreRestored() = runTest {
        scheduler.reconcile(snapshot.copy(scheduleVersion = 2L)).getOrThrow()
        val invalid = snapshot.copy(scheduleId = "g3:invalid", scheduleVersion = 0L)
        val valid = snapshot.copy(scheduleId = "g4:valid", reminders = listOf(
            snapshot.reminders.single().copy(occurrenceId = "shift-valid"),
        ))
        val localSource = object : LocalReminderScheduleSource {
            override suspend fun currentSchedules() = Result.success(listOf(snapshot, invalid, valid))
        }

        val result = ReminderReconcileDispatcher(localSource, scheduler)
            .dispatch(ReminderReceiverKind.TIME_CHANGE, "android.intent.action.TIME_SET")

        val failure = result.exceptionOrNull() as ContractError.Conflict
        assertEquals(2L, failure.serverRevision)
        assertEquals(1, failure.suppressed.size)
        assertTrue(failure.suppressed.single() is ContractError.Conflict)
        assertEquals(valid.reminders.single(), scheduler.scheduledReminders.value
            .single { it.scheduleId == valid.scheduleId }.reminder)
    }

    @Test
    fun cancellationReturnedByScheduler_stopsBeforeNextSnapshot() = runTest {
        val cancelled = CancellationException("cancel reconciliation")
        val visited = mutableListOf<String>()
        val cancellableScheduler = object : LocalReminderScheduler by scheduler {
            override suspend fun reconcile(snapshot: ReminderScheduleSnapshot): Result<ReminderReconcileResult> {
                visited += snapshot.scheduleId
                return Result.failure(cancelled)
            }
        }
        val localSource = object : LocalReminderScheduleSource {
            override suspend fun currentSchedules() = Result.success(listOf(
                snapshot, snapshot.copy(scheduleId = "g3:never-visited"),
            ))
        }

        var failure: CancellationException? = null
        try {
            ReminderReconcileDispatcher(localSource, cancellableScheduler)
                .dispatch(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED")
        } catch (caught: CancellationException) {
            failure = caught
        }

        assertSame(cancelled, failure)
        assertEquals(listOf(snapshot.scheduleId), visited)
    }

    @Test
    fun cancellationReturnedBySource_isRethrownWithoutReconciliation() = runTest {
        val cancelled = CancellationException("cancel local read")
        val cancelledSource = object : LocalReminderScheduleSource {
            override suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>> = Result.failure(cancelled)
        }

        var failure: CancellationException? = null
        try {
            ReminderReconcileDispatcher(cancelledSource, scheduler)
                .dispatch(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED")
        } catch (caught: CancellationException) {
            failure = caught
        }

        assertSame(cancelled, failure)
        assertTrue(scheduler.currentSchedules().getOrThrow().isEmpty())
    }

    @Test
    fun freshFakeProcess_hasNoPersistedScheduleToRestore() = runTest {
        dispatcher.dispatch(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED").getOrThrow()

        assertTrue(scheduler.scheduledReminders.value.isEmpty())
    }

    @Test
    fun cancellationAfterSourceRead_doesNotStartReconciliation() = runTest {
        scheduler.reconcile(snapshot).getOrThrow()
        permission = false
        val cancellingSource = object : LocalReminderScheduleSource {
            override suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>> {
                currentCoroutineContext().cancel()
                return Result.success(listOf(snapshot))
            }
        }

        val dispatchJob = launch {
            ReminderReconcileDispatcher(cancellingSource, scheduler)
                .dispatch(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED")
        }
        dispatchJob.join()

        assertTrue(dispatchJob.isCancelled)
        assertEquals(ReminderTiming.EXACT, scheduler.scheduledReminders.value.single().timing)
    }

    private suspend fun assertDispatchReconciles(kind: ReminderReceiverKind, action: String) {
        scheduler.reconcile(snapshot).getOrThrow()
        permission = false

        dispatcher.dispatch(kind, action).getOrThrow()

        assertEquals(ReminderTiming.INEXACT, scheduler.scheduledReminders.value.single().timing)
        assertEquals(listOf("dose-01"), scheduler.scheduledReminders.value.map { it.reminder.occurrenceId })
    }
}
