package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class ReminderScheduleRules(private val desired: Map<String, ReminderScheduleSnapshot>) {
    fun write(
        scheduleId: String,
        version: Long,
        reminder: ReminderOccurrence,
        now: Long,
        updating: Boolean,
    ): ReminderScheduleSnapshot {
        val current = current(scheduleId, version)?.reminders.orEmpty()
        validateReminder(reminder)
        validateOwnership(scheduleId, reminder.occurrenceId)
        if (reminder.triggerAtEpochMillis <= now) {
            throw ContractError.Expired("Reminder trigger is not in the future")
        }
        val existing = current.find { it.occurrenceId == reminder.occurrenceId }
        if (updating && existing == null) {
            throw ContractError.NotFound("Reminder occurrence not found")
        }
        if (!updating && existing != null && existing != reminder) {
            throw ContractError.Conflict(message = "Use update to change an occurrence")
        }
        return ReminderScheduleSnapshot(
            scheduleId, version, current.filterNot { it.occurrenceId == reminder.occurrenceId } + reminder,
        )
    }

    fun emptySchedule(scheduleId: String): ReminderScheduleSnapshot =
        ReminderScheduleSnapshot(scheduleId, desired[scheduleId]?.scheduleVersion ?: 1L, emptyList())

    fun cancel(scheduleId: String, version: Long, occurrenceId: String): ReminderScheduleSnapshot {
        val current = current(scheduleId, version)?.reminders.orEmpty()
        if (occurrenceId.isBlank()) throw ContractError.Conflict(message = "Occurrence ID must not be blank")
        validateOwnership(scheduleId, occurrenceId)
        return ReminderScheduleSnapshot(scheduleId, version, current.filterNot { it.occurrenceId == occurrenceId })
    }

    suspend fun reconcile(snapshot: ReminderScheduleSnapshot): ReminderScheduleSnapshot {
        val context = currentCoroutineContext()
        context.ensureActive()
        val current = current(snapshot.scheduleId, snapshot.scheduleVersion)
        val ids = mutableSetOf<String>()
        for (reminder in snapshot.reminders) {
            context.ensureActive()
            if (!ids.add(reminder.occurrenceId)) {
                throw ContractError.Conflict(message = "Duplicate occurrence IDs in snapshot")
            }
            validateReminder(reminder)
            validateOwnership(snapshot.scheduleId, reminder.occurrenceId)
        }
        if (current?.scheduleVersion == snapshot.scheduleVersion && current.reminders.toSet() != snapshot.reminders.toSet()) {
            throw ContractError.Conflict(current.scheduleVersion, "Same version has different desired occurrences")
        }
        return snapshot
    }

    private fun current(scheduleId: String, version: Long): ReminderScheduleSnapshot? {
        if (scheduleId.isBlank() || version < 1L) {
            throw ContractError.Conflict(message = "Schedule ID and positive version are required")
        }
        val current = desired[scheduleId]
        if (current != null && version < current.scheduleVersion) {
            throw ContractError.Conflict(current.scheduleVersion, "Stale schedule version")
        }
        return current
    }

    private fun validateOwnership(scheduleId: String, occurrenceId: String) {
        if (desired.values.any { it.scheduleId != scheduleId && it.reminders.any { item -> item.occurrenceId == occurrenceId } }) {
            throw ContractError.Conflict(message = "Occurrence ID belongs to another schedule")
        }
    }

    private fun validateReminder(reminder: ReminderOccurrence) {
        if (reminder.occurrenceId.isBlank() || reminder.sourceId.isBlank() ||
            reminder.triggerAtEpochMillis <= 0L || reminder.expiresAtEpochMillis <= reminder.triggerAtEpochMillis
        ) {
            throw ContractError.Conflict(message = "Invalid reminder identity or time interval")
        }
    }
}

/** Keep cancellation cooperative and local paths and platform exceptions out of T02a results. */
internal inline fun <T> reminderResult(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: ContractError) {
    Result.failure(error)
} catch (error: Exception) {
    Result.failure(ContractError.Retryable("Local reminder operation failed").also { it.initCause(error) })
}
