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

/** Intent action used when a user taps a T02b push notification. */
const val ACTION_OPEN_PUSH_EVENT = "com.glueck.app.action.OPEN_PUSH_EVENT"

/** Intent extra carrying the validated internal Glueck deep-link route. */
const val EXTRA_PUSH_DEEP_LINK = "com.glueck.app.extra.PUSH_DEEP_LINK"

/** Intent extra carrying the opaque T02b push event ID. */
const val EXTRA_PUSH_EVENT_ID = "com.glueck.app.extra.PUSH_EVENT_ID"

private const val EXTRA_PUSH_DATA_PREFIX = "com.glueck.app.extra.push."

/**
 * Decoded tap target extracted from a T02b push notification [Intent].
 * Carries only allowlisted Zero-PHI fields so [MainActivity] can re-verify C02 access at tap time.
 */
data class PendingPushOpen(
    val eventId: String,
    val deepLinkRoute: String,
    val rawData: Map<String, String>,
)

/**
 * Builds the [Intent] opened when a user taps a T02b notification.
 * Only copies keys present in [PushPayloadSanitizer.ALLOWED_KEYS].
 *
 * @param context Android application context.
 * @param routeResult Verified push routing result.
 * @param rawData Sanitized allowlisted FCM data map for tap-time C02 re-verification.
 * @return Explicit [Intent] targeting [MainActivity].
 */
fun openPushEventIntent(
    context: Context,
    routeResult: PushRouteResult,
    rawData: Map<String, String> = emptyMap(),
): Intent = Intent(context, MainActivity::class.java).apply {
    action = ACTION_OPEN_PUSH_EVENT
    `package` = context.packageName
    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    putExtra(EXTRA_PUSH_DEEP_LINK, routeResult.deepLinkRoute)
    putExtra(EXTRA_PUSH_EVENT_ID, routeResult.eventId)
    for ((key, value) in rawData) {
        if (key in PushPayloadSanitizer.ALLOWED_KEYS) {
            putExtra(EXTRA_PUSH_DATA_PREFIX + key, value)
        }
    }
}

/**
 * Extracts a [PendingPushOpen] from an incoming [MainActivity] [Intent], or `null` if unrelated.
 *
 * @param expectedPackage Expected application package name.
 * @return Decoded [PendingPushOpen] or null.
 */
fun Intent.openPushEvent(expectedPackage: String): PendingPushOpen? {
    if (action != ACTION_OPEN_PUSH_EVENT) return null
    if (`package` != null && `package` != expectedPackage) return null
    val eventId = getStringExtra(EXTRA_PUSH_EVENT_ID)?.takeIf { it.isNotBlank() } ?: return null
    val deepLink = getStringExtra(EXTRA_PUSH_DEEP_LINK)?.takeIf { it.isNotBlank() } ?: return null
    val rawData = buildMap {
        for (key in PushPayloadSanitizer.ALLOWED_KEYS) {
            getStringExtra(EXTRA_PUSH_DATA_PREFIX + key)?.let { put(key, it) }
        }
    }
    return PendingPushOpen(eventId = eventId, deepLinkRoute = deepLink, rawData = rawData)
}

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
        PushGenericTitleKey.HEALTH_THRESHOLD -> R.string.push_title_health_threshold
        PushGenericTitleKey.ACCESS_CHANGED -> R.string.push_title_access_changed
        PushGenericTitleKey.SYNC_HINT -> R.string.push_title_sync_hint
    }

    /**
     * Displays a generic private notification for an already-authorized [PushRouteResult].
     *
     * @param routeResult Verified push routing result produced by PushEventRouter.
     * @param rawData Allowlisted FCM data map attached for tap-time C02 re-verification.
     * @return True if submitted to NotificationManager, false if blocked by permission/settings.
     */
    fun post(
        routeResult: PushRouteResult,
        rawData: Map<String, String> = emptyMap(),
    ): Boolean {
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

        val launchIntent = openPushEventIntent(context, routeResult, rawData)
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
