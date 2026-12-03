package com.glueck.app.core.contracts

import kotlinx.coroutines.flow.StateFlow

/**
 * T02a, owned by G2. All times are UTC epoch milliseconds; IDs are opaque to the scheduler.
 * Versions are per-schedule monotonic watermarks, not immutable content identifiers.
 * Serialized schedule/update/cancel deltas may change desired state at the current version.
 * Same-version reconcile must match that latest desired state; stale contents return Conflict.
 * C17 should submit a complete snapshot with a newer version for each business change.
 */
interface LocalReminderScheduler {
    /** Current registrations on this device, not evidence that a notification was delivered. */
    val scheduledReminders: StateFlow<List<ScheduledReminder>>

    suspend fun schedule(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder>

    /** Replaces an existing occurrence. Invalid/expired input leaves the old registration intact. */
    suspend fun update(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder>

    suspend fun cancel(scheduleId: String, scheduleVersion: Long, occurrenceId: String): Result<Unit>

    /**
     * Complete desired set for ONE schedule; omitted occurrences are cancelled at a newer version.
     * At the current version the contents must match the latest accepted desired set (order ignored).
     * Call again after exact-alarm permission changes to refresh registration timing.
     */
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
    /** Total active registrations for this schedule after reconciliation, not newly added alarms. */
    val scheduledCount: Int,
    val cancelledCount: Int,
    val skippedPastCount: Int,
    val isSimulated: Boolean,
)

/** Local, bounded read only. Receivers must not fetch a remote schedule or perform sync here. */
interface LocalReminderScheduleSource {
    suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>>
}
