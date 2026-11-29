package com.glueck.app.core.contracts

import kotlinx.coroutines.flow.StateFlow

/** T02a, owned by G2. All times are UTC epoch milliseconds; IDs are opaque to the scheduler. */
interface LocalReminderScheduler {
    /** Current registrations on this device, not evidence that a notification was delivered. */
    val scheduledReminders: StateFlow<List<ScheduledReminder>>

    suspend fun schedule(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder>

    suspend fun update(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder>

    suspend fun cancel(scheduleId: String, scheduleVersion: Long, occurrenceId: String): Result<Unit>

    /** Complete desired set for ONE schedule; omitted occurrences are cancelled. */
    suspend fun reconcile(snapshot: ReminderScheduleSnapshot): Result<ReminderReconcileResult>

    /** Capability only: does not request permission or guarantee delivery/notification access. */
    fun hasExactAlarmPermission(): Boolean
}

data class ReminderOccurrence(
    val occurrenceId: String,
    val triggerAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val sourceId: String,
)

/** scheduleId must be globally namespaced by its owner (including profile/domain as needed). */
data class ReminderScheduleSnapshot(
    val scheduleId: String,
    val scheduleVersion: Long,
    val reminders: List<ReminderOccurrence>,
)

enum class ReminderTiming { EXACT, INEXACT }

data class ScheduledReminder(
    val scheduleId: String,
    val scheduleVersion: Long,
    val reminder: ReminderOccurrence,
    val timing: ReminderTiming,
    /** True for FAKE: no Android alarm or notification has been registered. */
    val isSimulated: Boolean,
)

data class ReminderReconcileResult(
    val scheduleId: String,
    val scheduleVersion: Long,
    val scheduledCount: Int,
    val cancelledCount: Int,
    val skippedPastCount: Int,
    val isSimulated: Boolean,
)

/** Local, bounded read only. Receivers must not fetch a remote schedule or perform sync here. */
interface LocalReminderScheduleSource {
    suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>>
}
