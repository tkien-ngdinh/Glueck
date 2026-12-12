package com.glueck.app.core.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.glueck.app.R
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal const val REMINDER_CHANNEL = "local_reminders"

@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {
    @Inject internal lateinit var delivery: ReminderDelivery

    override fun onReceive(context: Context, intent: Intent) {
        val alarm = intent.reminderAlarm(context.packageName) ?: return
        val notificationTag = intent.dataString ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val result = withTimeoutOrNull(8_000L) {
                    delivery.deliver(alarm) { postNotification(context, notificationTag, alarm) }
                }
                if (result?.isSuccess != true) Log.w(TAG, "Local reminder delivery did not complete")
            } finally {
                pending.finish()
            }
        }
    }

    private fun postNotification(context: Context, tag: String, alarm: ReminderAlarm) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        val title = context.getString(R.string.local_reminder_title)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(REMINDER_CHANNEL, title, NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_meds)
            .setContentTitle(title)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(
                context, 0, openReminderIntent(context, alarm), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOnlyAlertOnce(true)
            .build()
        manager.notify(tag, 0, notification)
    }

    private companion object {
        const val TAG = "ReminderReceiver"
    }
}
