package com.glueck.app.core.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.core.contracts.PushRouteResult
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Notification channel ID for T02b server-dispatched generic care events. */
const val PUSH_EVENTS_CHANNEL = "glueck_push_events"

/** Intent extra carrying the validated internal Glueck deep-link route. */
const val EXTRA_PUSH_DEEP_LINK = "com.glueck.app.extra.PUSH_DEEP_LINK"

/** Intent extra carrying the opaque T02b push event ID. */
const val EXTRA_PUSH_EVENT_ID = "com.glueck.app.extra.PUSH_EVENT_ID"

/**
 * Renders generic, Zero-PHI/PII Android notifications for authorized [PushRouteResult] events.
 *
 * Uses [NotificationCompat.VISIBILITY_PRIVATE] and resolves titles strictly from the fixed
 * [PushGenericTitleKey] string-resource allowlist so private medical data never appears on lock screens.
 */
@Singleton
class PushNotifications @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    /**
     * Ensures the T02b push notification channel exists on Android O+.
     */
    fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    PUSH_EVENTS_CHANNEL,
                    context.getString(R.string.push_channel_events_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
    }

    /**
     * Maps a [PushGenericTitleKey] to its localized generic string resource ID.
     *
     * @param key Allowlisted generic push title key.
     * @return Android string resource ID.
     */
    @StringRes
    fun titleResFor(key: PushGenericTitleKey): Int = when (key) {
        PushGenericTitleKey.CALL_INCOMING -> R.string.push_title_call_incoming
        PushGenericTitleKey.CALL_REVOKED -> R.string.push_title_call_revoked
        PushGenericTitleKey.CALL_MISSED -> R.string.push_title_call_missed
        PushGenericTitleKey.HELP_REQUEST -> R.string.push_title_help_request
        PushGenericTitleKey.CHAT_MESSAGE -> R.string.push_title_chat_message
        PushGenericTitleKey.ACCESS_CHANGED -> R.string.push_title_access_changed
        PushGenericTitleKey.SYNC_HINT -> R.string.push_title_sync_hint
    }

    /**
     * Displays a generic private notification for an already-authorized [PushRouteResult].
     *
     * @param routeResult Verified push routing result produced by PushEventRouter.
     * @return True if the notification was submitted to NotificationManager, false if blocked by permission/settings.
     */
    fun post(routeResult: PushRouteResult): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        createChannel()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(PUSH_EVENTS_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        ) {
            return false
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_PUSH_DEEP_LINK, routeResult.deepLinkRoute)
            putExtra(EXTRA_PUSH_EVENT_ID, routeResult.eventId)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            routeResult.eventId.hashCode(),
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(context, PUSH_EVENTS_CHANNEL)
            .setSmallIcon(R.drawable.ic_nav_meds)
            .setContentTitle(context.getString(titleResFor(routeResult.genericTitleKey)))
            .setContentText(context.getString(R.string.push_body_open_app))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()

        manager.notify(routeResult.eventId, 0, notification)
        return true
    }
}
