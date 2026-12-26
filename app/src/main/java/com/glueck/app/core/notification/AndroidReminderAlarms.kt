package com.glueck.app.core.notification

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

internal data class ReminderAlarm(
    val scheduleId: String,
    val occurrenceId: String,
    val triggerAtEpochMillis: Long,
    val scheduleVersion: Long,
)

/** The button used on a reminder. It only opens the dose; the person still confirms on S04. */
enum class ReminderAction { TAKEN, SNOOZE }

/** A reminder opened from the shade: [action] is null when its body was tapped. */
internal data class OpenedReminder(val alarm: ReminderAlarm, val action: ReminderAction? = null)

/** The owner of a schedule decides whether its reminders ask for an intake (a vaccination visit does not). */
internal fun interface ReminderActionPolicy {
    fun offersIntakeActions(alarm: ReminderAlarm): Boolean
}

internal interface ReminderAlarmBackend {
    fun hasExactAlarmPermission(): Boolean
    fun setExact(alarm: ReminderAlarm)
    fun setInexact(alarm: ReminderAlarm)
    fun cancel(scheduleId: String, occurrenceId: String)
}

internal interface ReminderDelivery {
    suspend fun deliver(alarm: ReminderAlarm, notify: suspend () -> Boolean): Result<Unit>
}

internal class AndroidReminderAlarms @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val permission: AndroidExactAlarmPermission,
) : ReminderAlarmBackend {
    override fun hasExactAlarmPermission(): Boolean = permission.hasExactAlarmPermission()

    @SuppressLint("ScheduleExactAlarm") // The scheduler checks capability and handles a concurrent denial.
    override fun setExact(alarm: ReminderAlarm) {
        manager().setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerAtEpochMillis, operation(alarm))
    }

    override fun setInexact(alarm: ReminderAlarm) {
        manager().setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerAtEpochMillis, operation(alarm))
    }

    override fun cancel(scheduleId: String, occurrenceId: String) {
        val operation = PendingIntent.getBroadcast(
            context, 0, reminderIntent(context, scheduleId, occurrenceId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        ) ?: return
        manager().cancel(operation)
        operation.cancel()
    }

    private fun operation(alarm: ReminderAlarm): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        reminderIntent(context, alarm.scheduleId, alarm.occurrenceId).withReminderExtras(alarm),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun manager(): AlarmManager = checkNotNull(context.getSystemService(AlarmManager::class.java))
}

private const val REMINDER_ACTION = "com.glueck.app.action.LOCAL_REMINDER"
private const val REMINDER_SCHEME = "glueck-reminder"
private const val EXTRA_TRIGGER = "triggerAtEpochMillis"
private const val EXTRA_VERSION = "scheduleVersion"
private const val OPEN_REMINDER = "com.glueck.app.action.OPEN_REMINDER"

internal fun Intent.withReminderExtras(alarm: ReminderAlarm): Intent =
    putExtra(EXTRA_TRIGGER, alarm.triggerAtEpochMillis).putExtra(EXTRA_VERSION, alarm.scheduleVersion)

/** [action] is part of the Intent action, so every button of every occurrence has its own PendingIntent. */
internal fun openReminderIntent(context: Context, alarm: ReminderAlarm, action: ReminderAction? = null): Intent =
    reminderIntent(context, alarm.scheduleId, alarm.occurrenceId)
        .setClass(context, com.glueck.app.MainActivity::class.java)
        .setAction(openAction(action))
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .withReminderExtras(alarm)

internal fun Intent.openReminder(packageName: String): OpenedReminder? =
    (listOf(null) + ReminderAction.entries).firstNotNullOfOrNull { choice ->
        decodeReminder(packageName, openAction(choice))?.let { OpenedReminder(it, choice) }
    }

private fun openAction(action: ReminderAction?) = if (action == null) OPEN_REMINDER else OPEN_REMINDER + "." + action.name

/** Tag of the posted notification. It holds the namespace and full occurrence ID, so doses at one time stay apart. */
internal fun reminderTag(context: Context, alarm: ReminderAlarm): String? =
    reminderIntent(context, alarm.scheduleId, alarm.occurrenceId).dataString

/** Separate URI segments preserve the schedule namespace and the full occurrence ID. */
internal fun reminderIntent(context: Context, scheduleId: String, occurrenceId: String): Intent =
    Intent(context, ReminderReceiver::class.java).setAction(REMINDER_ACTION).setData(
        Uri.Builder().scheme(REMINDER_SCHEME).authority(context.packageName)
            .appendPath(scheduleId).appendPath(occurrenceId).build(),
    )

internal fun Intent.reminderAlarm(packageName: String): ReminderAlarm? = decodeReminder(packageName, REMINDER_ACTION)

private fun Intent.decodeReminder(packageName: String, expectedAction: String): ReminderAlarm? {
    val uri = data ?: return null
    if (action != expectedAction || uri.scheme != REMINDER_SCHEME || uri.authority != packageName) return null
    val segments = uri.pathSegments
    val trigger = getLongExtra(EXTRA_TRIGGER, 0L)
    val version = getLongExtra(EXTRA_VERSION, 0L)
    if (segments.size != 2 || segments.any(String::isBlank) || trigger <= 0L || version < 1L) return null
    return ReminderAlarm(segments[0], segments[1], trigger, version)
}
