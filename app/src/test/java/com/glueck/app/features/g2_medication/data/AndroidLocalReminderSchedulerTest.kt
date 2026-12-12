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
        reopened.scheduler.deliver(queued) { deliveries++; true }.getOrThrow()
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
        rig.scheduler.deliver(old) { deliveries++; true }.getOrThrow()
        rig.scheduler.deliver(current) { deliveries++; true }.getOrThrow()
        assertEquals(0, deliveries)
        now = updated.triggerAtEpochMillis
        rig.scheduler.deliver(current) { deliveries++; true }.getOrThrow()
        assertEquals(1, deliveries)
        assertTrue(rig.scheduler.scheduledReminders.value.isEmpty())
        now = updated.expiresAtEpochMillis
        rig.scheduler.deliver(current) { deliveries++; true }.getOrThrow()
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
        rig.scheduler.deliver(stale) { deliveries++; true }.getOrThrow()
        rig.scheduler.deliver(current) { deliveries++; true }.getOrThrow()
        val reopened = open(file, clock = { now })
        reopened.scheduler.deliver(current) { deliveries++; true }.getOrThrow()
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


    @Test fun deliveryFailureBeforeJournalNeverPostsAndKeepsCause() = runTest {
        val file = temporary.root.resolve("delivery")
        val first = reminder("a")
        open(file).scheduler.schedule(SCHEDULE, 1, first).getOrThrow()
        val failing = open(file, clock = { 2_000L }, beforeReplace = { throw IOException("private path") })
        var calls = 0
        val result = failing.scheduler.deliver(ReminderAlarm(SCHEDULE, "a", 2_000, 1)) { calls++; true }
        assertEquals(0, calls)
        assertTrue(result.exceptionOrNull()?.cause is IOException)
        assertTrue(open(file).store.access { it.getValue(SCHEDULE).deliveryPending.isEmpty() }.getOrThrow())
    }

    @Test fun notifyFailureRecoversOnlyJournalledAttemptWithFreshInstances() = runTest {
        val file = temporary.root.resolve("delivery")
        val first = reminder("a")
        open(file).scheduler.schedule(SCHEDULE, 1, first).getOrThrow()
        val due = open(file, clock = { 2_000L })
        val alarm = ReminderAlarm(SCHEDULE, "a", 2_000, 1)
        assertTrue(due.scheduler.deliver(alarm) { throw IOException("notify failed") }.isFailure)
        assertTrue(due.store.access { it.getValue(SCHEDULE).delivered.isEmpty() }.getOrThrow())
        var calls = 0
        val recovered = open(file, clock = { 2_500L }, post = { calls++; true })
        boot(recovered).getOrThrow()
        recovered.scheduler.deliver(alarm) { calls++; true }.getOrThrow()
        assertEquals(1, calls)
        assertEquals(setOf("a"), recovered.store.access { it.getValue(SCHEDULE).delivered }.getOrThrow())
    }

    @Test fun failedPostAcknowledgementRetriesSameIdentityWithoutMultipleNotifications() = runTest {
        val file = temporary.root.resolve("delivery")
        open(file).scheduler.schedule(SCHEDULE, 1, reminder("a")).getOrThrow()
        var writes = 0
        val activeNotifications = mutableSetOf<Pair<String, String>>()
        val due = open(file, clock = { 2_000L }, beforeReplace = { if (++writes == 2) throw IOException("ack") })
        val alarm = ReminderAlarm(SCHEDULE, "a", 2_000, 1)
        assertTrue(due.scheduler.deliver(alarm) { activeNotifications.add(alarm.scheduleId to alarm.occurrenceId); true }.isFailure)
        assertTrue(due.store.access { it.getValue(SCHEDULE).delivered.isEmpty() }.getOrThrow())
        val reopened = open(file, clock = { 2_100L }, post = { activeNotifications.add(it.scheduleId to it.occurrenceId); true })
        boot(reopened).getOrThrow()
        assertEquals(1, activeNotifications.size)
        assertTrue(reopened.store.access { it.getValue(SCHEDULE).deliveryPending.isEmpty() }.getOrThrow())
    }

    @Test fun timeoutsBeforeAndAfterNotifyRemainRecoverable() = runTest {
        for (postFirst in listOf(false, true)) {
            val file = temporary.root.resolve("timeout$postFirst")
            open(file).scheduler.schedule(SCHEDULE, 1, reminder("a")).getOrThrow()
            val due = open(file, clock = { 2_000L })
            var calls = 0
            val result = kotlinx.coroutines.withTimeoutOrNull(100) {
                due.scheduler.deliver(ReminderAlarm(SCHEDULE, "a", 2_000, 1)) {
                    if (postFirst) calls++
                    kotlinx.coroutines.delay(200)
                    true
                }
            }
            assertEquals(null, result)
            assertTrue(due.store.access { it.getValue(SCHEDULE).delivered.isEmpty() }.getOrThrow())
            assertEquals(setOf("a"), due.store.access { it.getValue(SCHEDULE).deliveryPending }.getOrThrow())
            val fresh = open(file, clock = { 2_200L }, post = { calls++; true })
            boot(fresh).getOrThrow()
            assertEquals(if (postFirst) 2 else 1, calls)
        }
    }

    @Test fun lateBootAndDeniedNotificationDoNotBecomeCatchUpOrIntake() = runTest {
        val file = temporary.root.resolve("missed")
        open(file).scheduler.schedule(SCHEDULE, 1, reminder("a")).getOrThrow()
        var calls = 0
        val late = open(file, clock = { 2_500L }, post = { calls++; true })
        boot(late).getOrThrow() // Past, still within expiration, no delivery intent.
        assertEquals(0, calls)
        val alarm = ReminderAlarm(SCHEDULE, "a", 2_000, 1)
        late.scheduler.deliver(alarm) { false }.getOrThrow()
        val state = late.store.access { it.getValue(SCHEDULE) }.getOrThrow()
        assertEquals(setOf("a"), state.processed)
        assertTrue(state.delivered.isEmpty())
        boot(late).getOrThrow()
        late.scheduler.deliver(alarm) { calls++; true }.getOrThrow()
        assertEquals(0, calls) // Granting notifications does not replay a blocked, processed occurrence.
    }

    @Test fun expiredPendingDeliveryIsNeverPosted() = runTest {
        val file = temporary.root.resolve("expired")
        open(file).scheduler.schedule(SCHEDULE, 1, reminder("a")).getOrThrow()
        open(file, clock = { 2_000L }).scheduler.deliver(ReminderAlarm(SCHEDULE, "a", 2_000, 1)) {
            throw IOException("interrupted")
        }
        var calls = 0
        boot(open(file, clock = { 5_000L }, post = { calls++; true })).getOrThrow()
        assertEquals(0, calls)
    }

    @Test fun failedRevocationIsVisibleBlocksDeliveryAndRetriesWithoutAffectingOtherDomains() = runTest {
        val file = temporary.root.resolve("revoke")
        var allow = true
        val policy = object : ReminderOwnership {
            override fun owns(scheduleId: String) = scheduleId == SCHEDULE
            override fun allows(scheduleId: String) = allow
        }
        val rig = open(file, owner = policy)
        rig.scheduler.schedule(SCHEDULE, 1, reminder("a")).getOrThrow()
        rig.scheduler.schedule(OTHER, 1, reminder("other")).getOrThrow()
        allow = false
        val failing = open(file, rig.alarms, clock = { 2_000L }, owner = policy, beforeReplace = { throw IOException("disk") })
        var failed = false
        try { failing.scheduler.revokeDisallowed() } catch (_: ContractError.Retryable) { failed = true }
        assertTrue(failed)
        var notifications = 0
        failing.scheduler.deliver(ReminderAlarm(SCHEDULE, "a", 2_000, 1)) { notifications++; true }.getOrThrow()
        assertEquals(0, notifications)
        val fresh = open(file, rig.alarms, owner = policy)
        fresh.scheduler.revokeDisallowed()
        assertTrue(fresh.scheduler.snapshot(SCHEDULE).getOrThrow()!!.reminders.isEmpty())
        assertEquals(setOf(OTHER to "other"), rig.alarms.active.keys)
    }

    @Test fun legacyProcessedFlagIsNotMigratedAsProofOfNotificationPost() = runTest {
        val file = temporary.root.resolve("legacy")
        java.io.DataOutputStream(file.outputStream()).use { out ->
            fun id(value: String) { out.writeInt(value.length); out.writeChars(value) }
            out.writeInt(0x54303202)
            out.writeInt(1)
            id(SCHEDULE); out.writeLong(1); out.writeInt(1)
            id("a"); out.writeLong(2_000); out.writeLong(5_000); id("source")
            out.writeInt(0)
            out.writeInt(1); id("a")
        }
        val stored = open(file).store.access { it.getValue(SCHEDULE) }.getOrThrow()
        assertEquals(setOf("a"), stored.processed)
        assertTrue(stored.delivered.isEmpty())
        assertTrue(stored.deliveryPending.isEmpty())
    }

    private fun TestScope.open(
        file: File,
        alarms: RecordingAlarms = RecordingAlarms(),
        clock: () -> Long = { 1_000L },
        beforeReplace: () -> Unit = {},
        owner: ReminderOwnership? = null,
        post: (suspend (ReminderAlarm) -> Boolean)? = null,
    ): Rig {
        val store = LocalReminderStore(file, StandardTestDispatcher(testScheduler)) { staged, target ->
            beforeReplace()
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
        return Rig(store, alarms, AndroidLocalReminderScheduler(store, alarms, clock, owner, post))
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
