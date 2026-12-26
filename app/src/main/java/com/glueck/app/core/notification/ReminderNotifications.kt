package com.glueck.app.core.notification

import android.Manifest
import android.app.*
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.util.Log
import androidx.core.app.LocaleManagerCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.os.ConfigurationCompat
import com.glueck.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

internal const val REMINDER_CHANNEL = "local_reminders"

/** Never log exception messages/stack traces: platform errors can contain private IDs/paths. */
internal fun logReminderFailure(error: Throwable?) {
    Log.w("LocalReminders", "Local operation incomplete: " + (error?.javaClass?.simpleName ?: "timeout"))
}

@Singleton
internal class ReminderNotifications @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val actions: ReminderActionPolicy,
) {
    fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(REMINDER_CHANNEL, inAppLanguage().getString(R.string.local_reminder_title),
                    NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
    }

    /** True means notify returned successfully with permission/channel enabled, not that a person saw it. */
    suspend fun post(alarm: ReminderAlarm): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(REMINDER_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        ) return false
        val language = inAppLanguage()
        val notification = NotificationCompat.Builder(context, REMINDER_CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_meds)
            .setContentTitle(language.getString(R.string.local_reminder_title))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(open(alarm))
            .setAutoCancel(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .apply {
                if (actions.offersIntakeActions(alarm)) {
                    addAction(0, language.getString(R.string.g2_reminder_action_taken), open(alarm, ReminderAction.TAKEN))
                    addAction(0, language.getString(R.string.g2_reminder_action_snooze), open(alarm, ReminderAction.SNOOZE))
                }
            }.build()
        val tag = reminderTag(context, alarm)
        manager.notify(tag, 0, notification)
        // notify() may silently decline after a permission/channel race; require OS-visible post proof.
        repeat(10) {
            if (manager.activeNotifications.any { it.tag == tag && it.id == 0 }) return true
            kotlinx.coroutines.delay(25L)
        }
        return false
    }

    /** setAutoCancel only covers the body of a notification, not its action buttons. */
    fun dismiss(alarm: ReminderAlarm) {
        context.getSystemService(NotificationManager::class.java)?.cancel(reminderTag(context, alarm), 0)
    }

    /** Once its last activity is closed, the application context falls back from the app language to the device language. */
    private fun inAppLanguage(): Context {
        val chosen = LocaleManagerCompat.getApplicationLocales(context)
        if (chosen.isEmpty) return context
        val configuration = Configuration(context.resources.configuration)
        ConfigurationCompat.setLocales(configuration, chosen)
        return context.createConfigurationContext(configuration)
    }

    private fun open(alarm: ReminderAlarm, action: ReminderAction? = null): PendingIntent = PendingIntent.getActivity(
        context, 0, openReminderIntent(context, alarm, action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
