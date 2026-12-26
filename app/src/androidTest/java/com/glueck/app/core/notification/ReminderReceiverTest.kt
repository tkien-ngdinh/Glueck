package com.glueck.app.core.notification

import android.Manifest
import android.app.LocaleManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.LocaleList
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.features.g2_medication.data.StoredReminderSchedule
import com.glueck.app.features.g2_medication.di.G2ReminderDiModule
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class ReminderReceiverTest {
    @Test fun channelBlockedDoesNotAcknowledgePosted() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("channelBlocked") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)!!
        val store = G2ReminderDiModule.provideLocalReminderStore(context)
        val id = "channel-test/" + UUID.randomUUID()
        val now = System.currentTimeMillis()
        manager.deleteNotificationChannel(REMINDER_CHANNEL)
        manager.createNotificationChannel(android.app.NotificationChannel(REMINDER_CHANNEL, "Reminder", NotificationManager.IMPORTANCE_NONE))
        try {
            val snapshot = ReminderScheduleSnapshot(id, 1, listOf(ReminderOccurrence(id, now - 100, now + 60_000, "demo")))
            store.access { store.write(it + (id to StoredReminderSchedule(snapshot))) }.getOrThrow()
            val alarm = ReminderAlarm(id, id, now - 100, 1)
            context.sendBroadcast(reminderIntent(context, id, id).withReminderExtras(alarm))
            withTimeout(8_000) {
                while (!store.access { id in it[id]?.processed.orEmpty() }.getOrThrow()) delay(50)
            }
            assertTrue(store.access { it.getValue(id).delivered.isEmpty() }.getOrThrow())
            assertTrue(manager.activeNotifications.none { it.tag == reminderIntent(context, id, id).dataString })
        } finally {
            store.access { store.write(it - id) }.getOrThrow()
            manager.deleteNotificationChannel(REMINDER_CHANNEL)
            ReminderNotifications(context) { false }.createChannel()
        }
    }

    /** Two medicines due at one minute: each notification keeps its own buttons and target (#126). */
    @Test
    fun intakeButtonsOfTwoDosesAtOneTimeOpenTheirOwnDose() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("reminderPermission") == "granted")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)!!
        val trigger = System.currentTimeMillis()
        // "Aa" and "BB" share a hash code, so a requestCode built from it would collide.
        val doses = listOf("Aa", "BB").map { ReminderAlarm("g2/s04/generation/profile/$it", "g2/s04/generation/profile/$it/$it", trigger, 1L) }
        val visit = ReminderAlarm("g2/s21/generation/profile/vax-plan", "g2/s21/generation/profile/vax-plan/plan", trigger, 1L)
        val notifications = ReminderNotifications(context, G2ReminderDiModule.provideReminderActionPolicy())
        notifications.createChannel()
        fun posted(alarm: ReminderAlarm) = manager.activeNotifications.single { it.tag == reminderTag(context, alarm) }.notification
        try {
            (doses + visit).forEach { assertTrue(notifications.post(it)) }
            val intents = doses.flatMap { dose ->
                val notification = posted(dose)
                assertEquals(
                    listOf(R.string.g2_reminder_action_taken, R.string.g2_reminder_action_snooze).map(context::getString),
                    notification.actions.map { it.title.toString() },
                )
                assertTrue(notification.actions.all { it.actionIntent.isImmutable })
                listOf(notification.contentIntent) + notification.actions.map { it.actionIntent }
            }
            assertEquals("Every button of every dose needs its own PendingIntent", 6, intents.toSet().size)
            assertTrue("A vaccination visit is not an intake", posted(visit).actions.isNullOrEmpty())
            notifications.dismiss(doses.first())
            withTimeout(2_000L) {
                while (manager.activeNotifications.any { it.tag == reminderTag(context, doses.first()) }) delay(25L)
            }
            assertNotNull(posted(doses.last()))
        } finally {
            (doses + visit).forEach(notifications::dismiss)
        }
    }

    /** The app stays alive after its last activity closes, but its context then reads the device language (#126). */
    @Test
    fun aReminderKeepsTheAppLanguageAfterTheAppIsClosed() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("reminderPermission") == "granted")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)!!
        val locales = context.getSystemService(LocaleManager::class.java)!!
        val before = locales.applicationLocales
        val device = locales.systemLocales[0].language
        val chosen = if (device == "vi") "en" else "vi"
        val expected = if (chosen == "vi") listOf("Nhắc lịch", "Đã uống", "Hoãn") else listOf("Reminder", "Taken", "Snooze")
        val alarm = ReminderAlarm("language", "dose", System.currentTimeMillis(), 1L)
        val notifications = ReminderNotifications(context) { true }
        try {
            locales.applicationLocales = LocaleList.forLanguageTags(chosen)
            ActivityScenario.launch(MainActivity::class.java).close()
            withTimeout(15_000L) { while (context.resources.configuration.locales[0].language != device) delay(100L) }
            notifications.createChannel()
            assertTrue(notifications.post(alarm))
            val posted = manager.activeNotifications.single { it.tag == reminderTag(context, alarm) }.notification
            assertEquals(expected, listOf(posted.extras.getString(Notification.EXTRA_TITLE)) + posted.actions.map { it.title.toString() })
            assertEquals(expected.first(), manager.getNotificationChannel(REMINDER_CHANNEL).name.toString())
        } finally {
            notifications.dismiss(alarm)
            locales.applicationLocales = before
        }
    }

    @Test
    fun manifestReceiverChecksActionVersionAndNotificationPermission() = runBlocking {
        val expected = InstrumentationRegistry.getArguments().getString("reminderPermission")
        assumeTrue("Set reminderPermission to granted or denied", expected in setOf("granted", "denied"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val granted = expected == "granted"
        assertEquals(granted, context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        val manager = context.getSystemService(NotificationManager::class.java)!!
        val store = G2ReminderDiModule.provideLocalReminderStore(context)
        val id = "instrumentation/" + UUID.randomUUID()
        val now = System.currentTimeMillis()
        val occurrence = ReminderOccurrence(id, now - 1_000L, now + 60_000L, "test")
        // Past desired occurrences remain available for delayed delivery, but create no OS alarm.
        store.access { schedules ->
            store.write(schedules + (id to StoredReminderSchedule(ReminderScheduleSnapshot(id, 2L, listOf(occurrence)))))
        }.getOrThrow()
        suspend fun delivered() = store.access { id in it[id]?.delivered.orEmpty() }.getOrThrow()
        suspend fun processed() = store.access { id in it[id]?.processed.orEmpty() }.getOrThrow()
        val current = ReminderAlarm(id, id, occurrence.triggerAtEpochMillis, 2L)
        val intent = reminderIntent(context, id, id).withReminderExtras(current)
        val tag = checkNotNull(intent.dataString)
        fun notifyCount() = manager.activeNotifications.count { it.tag == tag }
        try {
            context.sendBroadcast(reminderIntent(context, id, id).withReminderExtras(current).setAction("test.invalid"))
            context.sendBroadcast(reminderIntent(context, id, id).withReminderExtras(current.copy(scheduleVersion = 1L)))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            delay(200L)
            assertFalse(delivered())
            assertEquals(0, notifyCount())

            context.sendBroadcast(intent)
            withTimeout(8_000L) {
                while (!processed() || (granted && notifyCount() != 1)) delay(50L)
            }
            assertEquals(granted, delivered())
            assertEquals(if (granted) 1 else 0, notifyCount())
            if (granted) {
                val notification = manager.activeNotifications.single { it.tag == tag }.notification
                assertEquals(REMINDER_CHANNEL, notification.channelId)
                assertNotNull(notification.contentIntent)
                assertTrue(notification.contentIntent.isImmutable)
            }
        } finally {
            manager.cancel(tag, 0)
            store.access { store.write(it - id) }.getOrThrow()
        }
    }
}
