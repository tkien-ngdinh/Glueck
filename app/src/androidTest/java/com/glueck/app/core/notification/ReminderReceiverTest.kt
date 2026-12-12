package com.glueck.app.core.notification

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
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
                while (!delivered() || (granted && notifyCount() != 1)) delay(50L)
            }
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
