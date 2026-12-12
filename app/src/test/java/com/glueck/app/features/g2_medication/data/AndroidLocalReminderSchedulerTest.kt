package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.core.contracts.ReminderTiming
import com.glueck.app.core.notification.ReminderAlarm
import com.glueck.app.core.notification.ReminderAlarmBackend
import com.glueck.app.core.notification.ReminderReceiverKind
import com.glueck.app.core.notification.ReminderReconcileDispatcher
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AndroidLocalReminderSchedulerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun duplicateAndSameVersionDeltaReplaceOneAlarmAndKeepOtherSchedules() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        val first = reminder("Aa")
        val second = reminder("BB", 2_100L)
        val other = reminder("other")
        val repeated = List(8) { async { rig.scheduler.schedule(SCHEDULE, 1L, first).getOrThrow() } }.awaitAll()
        assertTrue(repeated.all { it.timing == ReminderTiming.EXACT && !it.isSimulated })
        assertEquals(1, rig.alarms.active.size)
        rig.scheduler.schedule(SCHEDULE, 1L, second).getOrThrow()
        rig.scheduler.schedule(OTHER, 7L, other).getOrThrow()
        val moved = first.copy(triggerAtEpochMillis = 2_500L)
        assertTrue(rig.scheduler.schedule(SCHEDULE, 1L, moved).exceptionOrNull() is ContractError.Conflict)
        rig.scheduler.update(SCHEDULE, 2L, moved).getOrThrow()
        assertEquals(2_500L, rig.alarms.active.getValue(SCHEDULE to first.occurrenceId).triggerAtEpochMillis)
        assertEquals(listOf(2L, 2L, 7L), rig.scheduler.scheduledReminders.value.map { it.scheduleVersion })

        val stale = rig.scheduler.reconcile(snapshot(1L, first, second)).exceptionOrNull() as ContractError.Conflict
        assertEquals(2L, stale.serverRevision)
        assertTrue(rig.scheduler.reconcile(snapshot(2L, first, second)).exceptionOrNull() is ContractError.Conflict)
        assertTrue(rig.scheduler.schedule(OTHER, 8L, second).exceptionOrNull() is ContractError.Conflict)
        val same = rig.scheduler.reconcile(snapshot(2L, second, moved)).getOrThrow()
        assertEquals(2, same.scheduledCount)
        assertEquals(0, same.cancelledCount)
        assertFalse(same.isSimulated)

        val replaced = rig.scheduler.reconcile(snapshot(3L, second)).getOrThrow()
        assertEquals(1, replaced.cancelledCount)
        assertEquals(setOf(SCHEDULE to second.occurrenceId, OTHER to other.occurrenceId), rig.alarms.active.keys)
    }

    @Test
    fun cancelIsIdempotentAndWatermarkSurvivesReopeningTheStore() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        val first = reminder("profile/thuốc tháng 1")
        rig.scheduler.schedule(SCHEDULE, 1L, first).getOrThrow()
        rig.scheduler.cancel(SCHEDULE, 2L, first.occurrenceId).getOrThrow()
        rig.scheduler.cancel(SCHEDULE, 2L, first.occurrenceId).getOrThrow()
        val reopened = open(file)
        assertEquals(listOf(snapshot(2L)), reopened.store.currentSchedules().getOrThrow())
        assertTrue(reopened.scheduler.reconcile(snapshot(2L, first)).exceptionOrNull() is ContractError.Conflict)
        assertTrue(reopened.scheduler.schedule(SCHEDULE, 1L, first).exceptionOrNull() is ContractError.Conflict)
        boot(reopened).getOrThrow()
        assertTrue(reopened.alarms.active.isEmpty())
        assertTrue(rig.alarms.active.isEmpty())
    }

    @Test
    fun freshSourceRecoversOriginalTriggerAndSkipsPastOccurrence() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        val past = reminder("past", 1_001L)
        val future = reminder("mũi/2%", 2_000L)
        rig.scheduler.reconcile(snapshot(8L, past, future)).getOrThrow()
        val reopened = open(file, clock = { 1_500L })
        assertEquals(setOf(past, future), reopened.store.currentSchedules().getOrThrow().single().reminders.toSet())
        boot(reopened).getOrThrow()
        assertEquals(listOf(future.triggerAtEpochMillis), reopened.alarms.active.values.map { it.triggerAtEpochMillis })
        val applied = reopened.scheduler.reconcile(snapshot(8L, future, past)).getOrThrow()
        assertEquals(1, applied.skippedPastCount)
        assertEquals(1, applied.scheduledCount)
        assertEquals(8L, reopened.scheduler.scheduledReminders.value.single().scheduleVersion)
    }

    @Test
    fun corruptSourceFailsBootWithoutChangingExistingAlarms() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        rig.scheduler.schedule(SCHEDULE, 1L, reminder("first")).getOrThrow()
        val before = rig.alarms.active.toMap()
        file.writeBytes(file.readBytes().dropLast(1).toByteArray())
        val reopened = open(file, rig.alarms)
        assertTrue(reopened.store.currentSchedules().exceptionOrNull() is ContractError.Retryable)
        assertTrue(boot(reopened).exceptionOrNull() is ContractError.Retryable)
        assertEquals(before, rig.alarms.active)
    }

    @Test
    fun failedCommitKeepsPreviousDurableAndSystemState() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        val first = reminder("first")
        rig.scheduler.schedule(SCHEDULE, 1L, first).getOrThrow()
        val before = rig.alarms.active.toMap()
        val failing = open(file, rig.alarms, beforeReplace = { throw IOException("injected disk error") })
        assertTrue(failing.scheduler.cancel(SCHEDULE, 2L, first.occurrenceId).exceptionOrNull() is ContractError.Retryable)
        assertEquals(before, rig.alarms.active)
        assertEquals(listOf(snapshot(1L, first)), open(file).store.currentSchedules().getOrThrow())
    }

    @Test
    fun failedRegistrationRecoversOnSameVersionWithFreshInstances() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        val first = reminder("a")
        val second = reminder("b")
        rig.alarms.failSetting = second.occurrenceId
        assertTrue(rig.scheduler.reconcile(snapshot(3L, first, second)).exceptionOrNull() is ContractError.Retryable)
        assertEquals(setOf(SCHEDULE to first.occurrenceId), rig.alarms.active.keys)
        assertEquals(listOf(first), rig.scheduler.scheduledReminders.value.map { it.reminder })

        rig.alarms.failSetting = null
        val reopened = open(file, rig.alarms)
        boot(reopened).getOrThrow()
        assertEquals(setOf(SCHEDULE to first.occurrenceId, SCHEDULE to second.occurrenceId), rig.alarms.active.keys)
        assertEquals(listOf(snapshot(3L, first, second)), reopened.store.currentSchedules().getOrThrow())
    }

    @Test
    fun failedCancellationSuppressesStaleDeliveryAndIsReplayedAfterRestart() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        val first = reminder("first")
        rig.scheduler.schedule(SCHEDULE, 1L, first).getOrThrow()
        val queued = rig.alarms.active.getValue(SCHEDULE to first.occurrenceId)
        rig.alarms.failCancelling = first.occurrenceId
        assertTrue(rig.scheduler.cancel(SCHEDULE, 2L, first.occurrenceId).exceptionOrNull() is ContractError.Retryable)
        assertEquals(1, rig.alarms.active.size)

        val reopened = open(file, rig.alarms, clock = { first.triggerAtEpochMillis })
        var deliveries = 0
        reopened.scheduler.deliver(queued) { deliveries++ }.getOrThrow()
        assertEquals(0, deliveries)
        assertEquals(listOf(snapshot(2L)), reopened.store.currentSchedules().getOrThrow())
        rig.alarms.failCancelling = null
        boot(reopened).getOrThrow()
        assertTrue(rig.alarms.active.isEmpty())
        assertTrue(reopened.scheduler.reconcile(snapshot(1L, first)).exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun failedAcknowledgementRepeatsCancellationSafelyAndThenClearsIt() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        val first = reminder("first")
        rig.scheduler.schedule(SCHEDULE, 1L, first).getOrThrow()
        var writes = 0
        val failing = open(file, rig.alarms, beforeReplace = {
            if (++writes == 2) throw IOException("injected failure after AlarmManager cancel")
        })
        assertTrue(failing.scheduler.cancel(SCHEDULE, 2L, first.occurrenceId).exceptionOrNull() is ContractError.Retryable)
        assertTrue(rig.alarms.active.isEmpty())
        assertEquals(1, rig.alarms.cancelCalls)

        val reopened = open(file, rig.alarms)
        boot(reopened).getOrThrow()
        boot(reopened).getOrThrow()
        assertEquals(2, rig.alarms.cancelCalls)
        assertEquals(listOf(snapshot(2L)), reopened.store.currentSchedules().getOrThrow())
    }

    @Test
    fun permissionDenialAndSetExactRaceRegisterRealInexactFallback() = runTest {
        val rig = open(temporary.root.resolve("t02a"))
        val first = reminder("first")
        rig.alarms.exactAllowed = false
        assertEquals(ReminderTiming.INEXACT, rig.scheduler.schedule(SCHEDULE, 1L, first).getOrThrow().timing)
        assertEquals(0, rig.alarms.exactCalls)

        rig.alarms.exactAllowed = true
        rig.alarms.denyExactAtSet = true
        rig.scheduler.reconcile(snapshot(1L, first)).getOrThrow()
        assertEquals(1, rig.alarms.exactCalls)
        assertEquals(2, rig.alarms.inexactCalls)
        assertEquals(ReminderTiming.INEXACT, rig.scheduler.scheduledReminders.value.single().timing)
        assertFalse(rig.scheduler.scheduledReminders.value.single().isSimulated)
        assertEquals(1, rig.alarms.active.size)

        rig.alarms.denyExactAtSet = false
        rig.scheduler.reconcile(snapshot(1L, first)).getOrThrow()
        assertEquals(ReminderTiming.EXACT, rig.scheduler.scheduledReminders.value.single().timing)
    }

    @Test
    fun deliveryChecksLatestTriggerAndExpirationAgainstDurableState() = runTest {
        var now = 1_000L
        val rig = open(temporary.root.resolve("t02a"), clock = { now })
        val first = reminder("first")
        rig.scheduler.schedule(SCHEDULE, 1L, first).getOrThrow()
        val old = rig.alarms.active.getValue(SCHEDULE to first.occurrenceId)
        val updated = first.copy(triggerAtEpochMillis = 2_500L)
        rig.scheduler.update(SCHEDULE, 1L, updated).getOrThrow()
        val current = rig.alarms.active.getValue(SCHEDULE to first.occurrenceId)
        var deliveries = 0
        now = first.triggerAtEpochMillis
        rig.scheduler.deliver(old) { deliveries++ }.getOrThrow()
        rig.scheduler.deliver(current) { deliveries++ }.getOrThrow()
        assertEquals(0, deliveries)
        now = updated.triggerAtEpochMillis
        rig.scheduler.deliver(current) { deliveries++ }.getOrThrow()
        assertEquals(1, deliveries)
        assertTrue(rig.scheduler.scheduledReminders.value.isEmpty())
        now = updated.expiresAtEpochMillis
        rig.scheduler.deliver(current) { deliveries++ }.getOrThrow()
        assertEquals(1, deliveries)
    }

    @Test
    fun staleVersionAndDuplicateBroadcastDoNotDeliverAcrossStoreReopen() = runTest {
        var now = 1_000L
        val file = temporary.root.resolve("t02a")
        val rig = open(file, clock = { now })
        val first = reminder("first")
        rig.scheduler.schedule(SCHEDULE, 1L, first).getOrThrow()
        val stale = rig.alarms.active.getValue(SCHEDULE to first.occurrenceId)
        rig.scheduler.reconcile(snapshot(2L, first)).getOrThrow()
        val current = rig.alarms.active.getValue(SCHEDULE to first.occurrenceId)
        now = first.triggerAtEpochMillis
        var deliveries = 0
        rig.scheduler.deliver(stale) { deliveries++ }.getOrThrow()
        rig.scheduler.deliver(current) { deliveries++ }.getOrThrow()
        val reopened = open(file, clock = { now })
        reopened.scheduler.deliver(current) { deliveries++ }.getOrThrow()
        assertEquals(1, deliveries)
        assertTrue(reopened.scheduler.isOpenable(current))
        assertFalse(reopened.scheduler.isOpenable(stale))
    }

    @Test
    fun exactGrantBroadcastChecksCurrentCapabilityAndRestoresStoredSchedule() = runTest {
        val file = temporary.root.resolve("t02a")
        val rig = open(file)
        rig.alarms.exactAllowed = false
        rig.scheduler.schedule(SCHEDULE, 1L, reminder("first")).getOrThrow()
        val fresh = open(file, rig.alarms)
        val dispatcher = ReminderReconcileDispatcher(fresh.store, fresh.scheduler)
        val action = "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        dispatcher.dispatch(ReminderReceiverKind.TIME_CHANGE, action).getOrThrow()
        dispatcher.dispatch(ReminderReceiverKind.EXACT_GRANTED, action).getOrThrow()
        assertTrue(fresh.scheduler.scheduledReminders.value.isEmpty())
        rig.alarms.exactAllowed = true
        dispatcher.dispatch(ReminderReceiverKind.EXACT_GRANTED, action).getOrThrow()
        assertEquals(ReminderTiming.EXACT, fresh.scheduler.scheduledReminders.value.single().timing)
    }

    private fun TestScope.open(
        file: File,
        alarms: RecordingAlarms = RecordingAlarms(),
        clock: () -> Long = { 1_000L },
        beforeReplace: () -> Unit = {},
    ): Rig {
        val store = LocalReminderStore(file, StandardTestDispatcher(testScheduler)) { staged, target ->
            beforeReplace()
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
        return Rig(store, alarms, AndroidLocalReminderScheduler(store, alarms, clock))
    }

    private suspend fun boot(rig: Rig): Result<Unit> =
        ReminderReconcileDispatcher(rig.store, rig.scheduler)
            .dispatch(ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED")

    private fun reminder(id: String, at: Long = 2_000L) = ReminderOccurrence(id, at, 5_000L, "source")
    private fun snapshot(version: Long, vararg items: ReminderOccurrence) =
        ReminderScheduleSnapshot(SCHEDULE, version, items.toList())

    private data class Rig(
        val store: LocalReminderStore,
        val alarms: RecordingAlarms,
        val scheduler: AndroidLocalReminderScheduler,
    )

    private class RecordingAlarms : ReminderAlarmBackend {
        val active = linkedMapOf<Pair<String, String>, ReminderAlarm>()
        var exactAllowed = true
        var denyExactAtSet = false
        var failSetting: String? = null
        var failCancelling: String? = null
        var exactCalls = 0
        var inexactCalls = 0
        var cancelCalls = 0

        override fun hasExactAlarmPermission() = exactAllowed

        override fun setExact(alarm: ReminderAlarm) {
            exactCalls++
            if (denyExactAtSet) throw SecurityException("injected denial")
            set(alarm)
        }

        override fun setInexact(alarm: ReminderAlarm) {
            inexactCalls++
            set(alarm)
        }

        override fun cancel(scheduleId: String, occurrenceId: String) {
            cancelCalls++
            if (occurrenceId == failCancelling) throw IllegalStateException("injected cancellation failure")
            active.remove(scheduleId to occurrenceId)
        }

        private fun set(alarm: ReminderAlarm) {
            if (alarm.occurrenceId == failSetting) throw IllegalStateException("injected registration failure")
            active[alarm.scheduleId to alarm.occurrenceId] = alarm
        }
    }

    private companion object {
        const val SCHEDULE = "g2/thuốc/schedule"
        const val OTHER = "g4/profile/schedule"
    }
}
