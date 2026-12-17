package com.glueck.app.features.g2_medication.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.glueck.app.R
import com.glueck.app.core.notification.AndroidExactAlarmPermission
import com.glueck.app.core.notification.REMINDER_CHANNEL

/**
 * Reminder permission/precision state. [expanded] false hides the panel (the S04 bell shows a dot instead);
 * [onDegraded] reports whether notifications are off or alarms are inexact.
 */
@Composable
internal fun S04ReminderPermissions(
    inexact: Boolean,
    expanded: Boolean = true,
    onDegraded: (Boolean) -> Unit = {},
    showReady: Boolean = false,
) {
    val context = LocalContext.current
    var notifications by remember(context) { mutableStateOf(context.reminderNotificationsEnabled()) }
    var exact by remember(context) { mutableStateOf(AndroidExactAlarmPermission(context).hasExactAlarmPermission()) }
    var requested by rememberSaveable { mutableStateOf(false) }
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = context.reminderNotificationsEnabled()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifications = context.reminderNotificationsEnabled()
        exact = AndroidExactAlarmPermission(context).hasExactAlarmPermission()
    }

    val degraded = !notifications || !exact || inexact
    LaunchedEffect(degraded) { onDegraded(degraded) }
    if (expanded && !degraded && showReady) G2Card { G2Feedback(R.string.g2_s04_reminders_ready) }
    if (expanded && degraded) {
        G2Card {
            if (!notifications) {
                G2Feedback(R.string.g2_reminder_notifications_off)
                G2SecondaryButton(R.string.g2_reminder_enable_notifications, {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !requested &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        requested = true
                        permissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    } else {
                        context.openSettings(context.appDetailsIntent())
                    }
                })
            }
            if (!exact || inexact) G2Feedback(R.string.g2_reminder_inexact)
            if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                G2SecondaryButton(R.string.g2_reminder_enable_exact, {
                    context.openSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null)))
                })
            }
        }
    }
}

private fun Context.reminderNotificationsEnabled(): Boolean {
    val manager = getSystemService(NotificationManager::class.java) ?: return false
    return manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
        manager.getNotificationChannel(REMINDER_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)
}

private fun Context.appDetailsIntent() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

private fun Context.openSettings(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(appDetailsIntent())
    }
}
