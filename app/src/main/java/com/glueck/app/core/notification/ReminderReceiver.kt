package com.glueck.app.core.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.*

@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject internal lateinit var delivery: ReminderDelivery
    @Inject internal lateinit var notifications: ReminderNotifications

    override fun onReceive(context: Context, intent: Intent) {
        val alarm = intent.reminderAlarm(context.packageName) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val result = withTimeoutOrNull(8_000L) {
                    delivery.deliver(alarm) { notifications.post(alarm) }
                }
                if (result == null) logReminderFailure(null)
                else result.onFailure(::logReminderFailure)
            } finally {
                pending.finish()
            }
        }
    }
}
