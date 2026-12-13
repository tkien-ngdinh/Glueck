package com.glueck.app.core.notification

import android.app.PendingIntent
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderPendingIntentTest {
    @Test
    fun identityUsesNamespaceAndFullOccurrenceIdWithoutExtras() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val namespace = "t02a/test/" + UUID.randomUUID()
        val first = operation(context, namespace, "Aa", 1000L)
        val same = operation(context, namespace, "Aa", 2000L)
        val hashCollision = operation(context, namespace, "BB", 1000L)
        val otherNamespace = operation(context, "$namespace/other", "Aa", 1000L)
        try {
            assertEquals("Aa".hashCode(), "BB".hashCode())
            assertEquals(first, same)
            assertNotEquals(first, hashCollision)
            assertNotEquals(first, otherNamespace)
        } finally {
            listOf(first, hashCollision, otherNamespace).forEach(PendingIntent::cancel)
        }
    }

    private fun operation(context: Context, scheduleId: String, occurrenceId: String, trigger: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0, reminderIntent(context, scheduleId, occurrenceId).putExtra("triggerAtEpochMillis", trigger),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
