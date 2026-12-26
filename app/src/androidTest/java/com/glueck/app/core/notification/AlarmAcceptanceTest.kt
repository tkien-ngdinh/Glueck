package com.glueck.app.core.notification

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.core.contracts.ReminderTiming
import com.glueck.app.features.g2_medication.data.AndroidLocalReminderScheduler
import com.glueck.app.features.g2_medication.di.G2ReminderDiModule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith

/** Opt-in stages run separately so ADB can kill/reboot/idle the device between preparation and observation. */
@RunWith(AndroidJUnit4::class)
class AlarmAcceptanceTest {
    @Before
    fun requireAcceptanceOptIn() {
        assumeTrue("Run explicit ADB acceptance stages with -e alarmAcceptance true",
            InstrumentationRegistry.getArguments().getString("alarmAcceptance") == "true")
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val store get() = G2ReminderDiModule.provideLocalReminderStore(context)
    private val scheduler get() = AndroidLocalReminderScheduler(
        store, AndroidReminderAlarms(context, AndroidExactAlarmPermission(context)),
    )
    private val record get() = context.getSharedPreferences("alarm_acceptance", Context.MODE_PRIVATE)

    @Test
    fun duplicateUpdateCancelAndVersions() = runBlocking<Unit> {
        val scheduler = scheduler
        val id = "acceptance/" + System.currentTimeMillis()
        val other = "$id/independent"
        val first = ReminderOccurrence("Aa", System.currentTimeMillis() + 600_000L, System.currentTimeMillis() + 900_000L, "demo")
        val second = first.copy(occurrenceId = "BB")
        assertEquals(first.occurrenceId.hashCode(), second.occurrenceId.hashCode())
        try {
            repeat(3) { scheduler.schedule(id, 1L, first).getOrThrow() }
            scheduler.schedule(id, 1L, second).getOrThrow()
            scheduler.schedule(other, 1L, first.copy(occurrenceId = "independent")).getOrThrow()
            assertEquals(3, scheduler.scheduledReminders.value.size)
            val moved = first.copy(triggerAtEpochMillis = first.triggerAtEpochMillis + 10_000L)
            scheduler.update(id, 2L, moved).getOrThrow()
            val pi = operation(id, first.occurrenceId)
            assertNotNull(pi)
            val snapshot = ReminderScheduleSnapshot(id, 3L, listOf(moved))
            scheduler.reconcile(snapshot).getOrThrow()
            repeat(3) { scheduler.reconcile(snapshot).getOrThrow() }
            assertNull(operation(id, second.occurrenceId))
            val bytes = context.noBackupFilesDir.resolve("t02a_reminders").readBytes()
            assertTrue(scheduler.reconcile(snapshot.copy(scheduleVersion = 2L)).exceptionOrNull() is ContractError.Conflict)
            assertArrayEquals(bytes, context.noBackupFilesDir.resolve("t02a_reminders").readBytes())
            scheduler.cancel(id, 4L, moved.occurrenceId).getOrThrow()
            scheduler.cancel(id, 4L, moved.occurrenceId).getOrThrow()
            assertNull(operation(id, moved.occurrenceId))
            assertTrue(scheduler.reconcile(snapshot).exceptionOrNull() is ContractError.Conflict)
            assertEquals(1, scheduler.scheduledReminders.value.size)
            assertEquals(4L, store.currentSchedules().getOrThrow().single { it.scheduleId == id }.scheduleVersion)
            Log.i(TAG, "A1/A2 real AlarmManager duplicate/update/cancel/version/independent schedule assertions passed")
        } finally {
            store.currentSchedules().getOrThrow().filter { it.scheduleId.startsWith(id) }.forEach {
                scheduler.reconcile(it.copy(scheduleVersion = it.scheduleVersion + 1, reminders = emptyList())).getOrThrow()
            }
        }
    }

    @Test
    fun prepareNearFromS04() = runBlocking<Unit> {
        val args = InstrumentationRegistry.getArguments()
        val delayMs = args.getString("delayMs", "30000").toLong()
        val phase = args.getString("phase", "normal")
        val snapshot = store.currentSchedules().getOrThrow().single {
            it.scheduleId.startsWith("g2/s04/") && it.reminders.isNotEmpty()
        }
        val original = snapshot.reminders.first()
        val due = System.currentTimeMillis() + delayMs
        val desired = original.copy(triggerAtEpochMillis = due, expiresAtEpochMillis = due + 900_000L)
        val scheduler = scheduler
        val moved = scheduler.update(snapshot.scheduleId, snapshot.scheduleVersion, desired).getOrThrow()
        val cancelled = desired.copy(occurrenceId = snapshot.scheduleId + "/acceptance-cancelled")
        scheduler.schedule(snapshot.scheduleId, snapshot.scheduleVersion, cancelled).getOrThrow()
        scheduler.cancel(snapshot.scheduleId, snapshot.scheduleVersion, cancelled.occurrenceId).getOrThrow()
        scheduler.cancel(snapshot.scheduleId, snapshot.scheduleVersion, cancelled.occurrenceId).getOrThrow()
        context.getSystemService(NotificationManager::class.java)!!.cancelAll()
        assertTrue(record.edit().putString("schedule", snapshot.scheduleId).putString("occurrence", original.occurrenceId)
            .putLong("version", snapshot.scheduleVersion).putLong("trigger", due).putString("phase", phase).commit())
        Log.i(TAG, "PREPARED phase=$phase triggerEpochMs=$due timing=${moved.timing} isSimulated=${moved.isSimulated}")
        assertFalse(moved.isSimulated)
    }

    @Test
    fun observeNotification() = runBlocking<Unit> {
        val id = record.getString("schedule", null)!!
        val occurrence = record.getString("occurrence", null)!!
        val due = record.getLong("trigger", 0)
        val expected = InstrumentationRegistry.getArguments().getString("notification", "present") == "present"
        val tag = reminderIntent(context, id, occurrence).dataString
        val matches = context.getSystemService(NotificationManager::class.java)!!.activeNotifications.filter { it.tag == tag }
        assertEquals(if (expected) 1 else 0, matches.size)
        val stored = store.access { it.getValue(id) }.getOrThrow()
        assertTrue("The OS receiver must have processed the occurrence", occurrence in stored.processed)
        assertFalse(stored.snapshot.reminders.any { it.occurrenceId.endsWith("/acceptance-cancelled") })
        assertEquals(expected, occurrence in stored.delivered)
        if (expected) {
            val notification = matches.single()
            assertEquals(REMINDER_CHANNEL, notification.notification.channelId)
            assertNotNull(notification.notification.contentIntent)
            assertTrue(notification.postTime >= due)
            Log.i(TAG, "OBSERVED phase=${record.getString("phase", "")} expectedEpochMs=$due receivedEpochMs=${notification.postTime} delayMs=${notification.postTime - due} count=${matches.size}")
        } else Log.i(TAG, "OBSERVED permission-denied phase=${record.getString("phase", "")} notifications=0 receiverProcessed=true")
    }

    @Test
    fun staleVersionRejectedAfterProcessRestart() = runBlocking<Unit> {
        val id = record.getString("schedule", null)!!
        val snapshot = store.currentSchedules().getOrThrow().single { it.scheduleId == id }
        val alarm = ReminderAlarm(id, snapshot.reminders.first().occurrenceId,
            snapshot.reminders.first().triggerAtEpochMillis, snapshot.scheduleVersion)
        val tag = reminderIntent(context, id, alarm.occurrenceId).dataString
        val manager = context.getSystemService(NotificationManager::class.java)!!
        manager.cancel(tag, 0)
        scheduler.reconcile(snapshot.copy(scheduleVersion = snapshot.scheduleVersion + 1L)).getOrThrow()
        context.sendBroadcast(reminderIntent(context, id, alarm.occurrenceId).withReminderExtras(alarm))
        kotlinx.coroutines.delay(500L)
        assertTrue(manager.activeNotifications.none { it.tag == tag })
        Log.i(TAG, "A8 stale-version broadcast after process restart produced no notification")
    }


    @Test
    fun updatedDeadlineReplacesOldAndCancelPreventsDelivery() = runBlocking<Unit> {
        val manager = context.getSystemService(NotificationManager::class.java)!!
        assertTrue(context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED)
        assertTrue(context.getSystemService(android.app.AlarmManager::class.java)!!.canScheduleExactAlarms())
        val id = "acceptance/timed/" + System.currentTimeMillis()
        val occurrenceId = "updated"
        val tag = reminderIntent(context, id, occurrenceId).dataString
        val cancelledTag = reminderIntent(context, id, "cancelled").dataString
        val scheduler = scheduler
        val now = System.currentTimeMillis()
        val oldDue = now + 9_000L
        val newDue = now + 20_000L
        val occurrence = ReminderOccurrence(occurrenceId, oldDue, now + 90_000L, "demo")
        try {
            scheduler.schedule(id, 1L, occurrence).getOrThrow()
            scheduler.update(id, 2L, occurrence.copy(triggerAtEpochMillis = newDue)).getOrThrow()
            kotlinx.coroutines.delay((oldDue + 2_000L - System.currentTimeMillis()).coerceAtLeast(0L))
            assertTrue("The replaced deadline must not notify", manager.activeNotifications.none { it.tag == tag })
            kotlinx.coroutines.withTimeout(18_000L) {
                while (manager.activeNotifications.none { it.tag == tag }) kotlinx.coroutines.delay(100L)
            }
            val notification = manager.activeNotifications.single { it.tag == tag }
            assertTrue(notification.postTime >= newDue)
            val cancelled = occurrence.copy(occurrenceId = "cancelled",
                triggerAtEpochMillis = System.currentTimeMillis() + 5_000L)
            scheduler.schedule(id, 2L, cancelled).getOrThrow()
            repeat(2) { scheduler.cancel(id, 2L, cancelled.occurrenceId).getOrThrow() }
            kotlinx.coroutines.delay(7_000L)
            assertTrue("Repeated cancellation must prevent real delivery",
                manager.activeNotifications.none { it.tag == cancelledTag })
            assertEquals(1, manager.activeNotifications.count { it.tag == tag })
            Log.i(TAG, "A1 TIMED oldDue=$oldDue newDue=$newDue received=" + notification.postTime +
                " oldDeadlineNotifications=0 updatedNotifications=1 cancelledNotifications=0")
        } finally {
            manager.cancel(tag, 0)
            manager.cancel(cancelledTag, 0)
            store.currentSchedules().getOrThrow().singleOrNull { it.scheduleId == id }?.let {
                scheduler.reconcile(it.copy(scheduleVersion = it.scheduleVersion + 1L, reminders = emptyList())).getOrThrow()
            }
        }
    }

    @Test fun prepareInterruptedDelivery() = runBlocking<Unit> {
        val snapshot = store.currentSchedules().getOrThrow().single {
            it.scheduleId.startsWith("g2/s04/") && it.reminders.isNotEmpty()
        }
        snapshot.reminders.forEach {
            operation(snapshot.scheduleId, it.occurrenceId)?.let { pi ->
                context.getSystemService(android.app.AlarmManager::class.java)!!.cancel(pi)
                pi.cancel()
            }
        }
        val due = System.currentTimeMillis() - 100L
        val item = snapshot.reminders.first().copy(triggerAtEpochMillis = due, expiresAtEpochMillis = due + 900_000L)
        val desired = snapshot.copy(scheduleVersion = snapshot.scheduleVersion + 1L, reminders = listOf(item))
        store.access { schedules -> store.write(schedules + (snapshot.scheduleId to
            com.glueck.app.features.g2_medication.data.StoredReminderSchedule(desired))) }.getOrThrow()
        var writes = 0
        val failingStore = com.glueck.app.features.g2_medication.data.LocalReminderStore(
            context.noBackupFilesDir.resolve("t02a_reminders"),
        ) { staged, target ->
            if (++writes == 2) throw java.io.IOException("injected post acknowledgement failure")
            android.system.Os.rename(staged.path, target.path)
        }
        val notifications = ReminderNotifications(context) { false }
        notifications.createChannel()
        val alarm = ReminderAlarm(desired.scheduleId, item.occurrenceId, due, desired.scheduleVersion)
        val result = AndroidLocalReminderScheduler(failingStore, AndroidReminderAlarms(context, AndroidExactAlarmPermission(context)))
            .deliver(alarm) { notifications.post(alarm) }
        assertTrue(result.isFailure)
        val persisted = store.access { it.getValue(desired.scheduleId) }.getOrThrow()
        assertTrue(persisted.delivered.isEmpty())
        assertEquals(setOf(item.occurrenceId), persisted.deliveryPending)
        assertTrue(record.edit().putString("schedule", desired.scheduleId).putString("occurrence", item.occurrenceId)
            .putLong("version", desired.scheduleVersion).putLong("trigger", due).putString("phase", "interrupted-post-recovery").commit())
        Log.i(TAG, "POST_ACK_FAILED pending=1 posted=1 delivered=0; kill process then open app to replay")
    }

    private fun operation(scheduleId: String, occurrenceId: String): PendingIntent? = PendingIntent.getBroadcast(
        context, 0, reminderIntent(context, scheduleId, occurrenceId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
    )

    private companion object { const val TAG = "AlarmAcceptance" }
}
