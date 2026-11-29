package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.LocalReminderScheduleSource
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderReconcileResult
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.core.contracts.ReminderTiming
import com.glueck.app.core.contracts.ScheduledReminder
import java.util.Collections
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** In-memory simulation only. No AlarmManager, notification delivery, persistence or sync. */
class FakeLocalReminderScheduler(
    private val clock: () -> Long = System::currentTimeMillis,
    private val exactAlarmPermission: () -> Boolean = { false },
) : LocalReminderScheduler, LocalReminderScheduleSource {
    private val mutex = Mutex()
    private val desired = linkedMapOf<String, ReminderScheduleSnapshot>()
    private val registrations = MutableStateFlow<List<ScheduledReminder>>(emptyList())
    override val scheduledReminders: StateFlow<List<ScheduledReminder>> = registrations.asStateFlow()

    override suspend fun schedule(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder> = write(scheduleId, scheduleVersion, reminder, updating = false)

    override suspend fun update(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder> = write(scheduleId, scheduleVersion, reminder, updating = true)

    private suspend fun write(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
        updating: Boolean,
    ): Result<ScheduledReminder> = mutex.withLock {
        validateVersion(scheduleId, scheduleVersion)?.let { return@withLock Result.failure(it) }
        validateReminder(reminder)?.let { return@withLock Result.failure(it) }
        validateOwnership(scheduleId, reminder.occurrenceId)?.let { return@withLock Result.failure(it) }
        val now = clock()
        if (reminder.triggerAtEpochMillis <= now) {
            return@withLock Result.failure(ContractError.Expired("Reminder trigger is not in the future"))
        }
        val current = desired[scheduleId]?.reminders.orEmpty()
        val existing = current.find { it.occurrenceId == reminder.occurrenceId }
        if (updating && existing == null) {
            return@withLock Result.failure(ContractError.NotFound("Reminder occurrence not found"))
        }
        if (!updating && existing != null && existing != reminder) {
            return@withLock Result.failure(ContractError.Conflict(message = "Use update to change an occurrence"))
        }
        commit(
            ReminderScheduleSnapshot(
                scheduleId,
                scheduleVersion,
                current.filterNot { it.occurrenceId == reminder.occurrenceId } + reminder,
            ),
            now,
        )
        Result.success(registrations.value.single { it.reminder.occurrenceId == reminder.occurrenceId })
    }

    override suspend fun cancel(
        scheduleId: String,
        scheduleVersion: Long,
        occurrenceId: String,
    ): Result<Unit> = mutex.withLock {
        validateVersion(scheduleId, scheduleVersion)?.let { return@withLock Result.failure(it) }
        if (occurrenceId.isBlank()) {
            return@withLock Result.failure(ContractError.Conflict(message = "Occurrence ID must not be blank"))
        }
        validateOwnership(scheduleId, occurrenceId)?.let { return@withLock Result.failure(it) }
        // Keep an empty snapshot as a version watermark, including cancellation before first schedule.
        commit(
            ReminderScheduleSnapshot(
                scheduleId,
                scheduleVersion,
                desired[scheduleId]?.reminders.orEmpty().filterNot { it.occurrenceId == occurrenceId },
            ),
            clock(),
        )
        Result.success(Unit)
    }

    override suspend fun reconcile(snapshot: ReminderScheduleSnapshot): Result<ReminderReconcileResult> = mutex.withLock {
        val context = currentCoroutineContext()
        context.ensureActive()
        validateVersion(snapshot.scheduleId, snapshot.scheduleVersion)?.let { return@withLock Result.failure(it) }
        if (snapshot.reminders.map { it.occurrenceId }.toSet().size != snapshot.reminders.size) {
            return@withLock Result.failure(ContractError.Conflict(message = "Duplicate occurrence IDs in snapshot"))
        }
        for (reminder in snapshot.reminders) {
            context.ensureActive()
            validateReminder(reminder)?.let { return@withLock Result.failure(it) }
            validateOwnership(snapshot.scheduleId, reminder.occurrenceId)?.let { return@withLock Result.failure(it) }
        }
        val current = desired[snapshot.scheduleId]
        if (current?.scheduleVersion == snapshot.scheduleVersion && current.reminders.toSet() != snapshot.reminders.toSet()) {
            return@withLock Result.failure(
                ContractError.Conflict(current.scheduleVersion, "Same version has different desired occurrences"),
            )
        }
        val beforeIds = registrations.value.filter { it.scheduleId == snapshot.scheduleId }
            .map { it.reminder.occurrenceId }.toSet()
        val now = clock()
        commit(snapshot, now)
        val afterIds = registrations.value.filter { it.scheduleId == snapshot.scheduleId }
            .map { it.reminder.occurrenceId }.toSet()
        Result.success(
            ReminderReconcileResult(
                scheduleId = snapshot.scheduleId,
                scheduleVersion = snapshot.scheduleVersion,
                scheduledCount = afterIds.size,
                cancelledCount = (beforeIds - afterIds).size,
                skippedPastCount = snapshot.reminders.count { it.triggerAtEpochMillis <= now },
                isSimulated = true,
            ),
        )
    }

    override fun hasExactAlarmPermission(): Boolean = try {
        exactAlarmPermission()
    } catch (_: SecurityException) {
        false
    }

    override suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>> = mutex.withLock {
        val context = currentCoroutineContext()
        context.ensureActive()
        Result.success(desired.values.map {
            context.ensureActive()
            it.copy(reminders = it.reminders.toList())
        })
    }

    private fun validateVersion(scheduleId: String, version: Long): ContractError? {
        if (scheduleId.isBlank() || version < 1L) {
            return ContractError.Conflict(message = "Schedule ID and positive version are required")
        }
        val currentVersion = desired[scheduleId]?.scheduleVersion
        return if (currentVersion != null && version < currentVersion) {
            ContractError.Conflict(currentVersion, "Stale schedule version")
        } else {
            null
        }
    }

    private fun validateReminder(reminder: ReminderOccurrence): ContractError? =
        if (reminder.occurrenceId.isBlank() || reminder.sourceId.isBlank() ||
            reminder.triggerAtEpochMillis <= 0L || reminder.expiresAtEpochMillis <= reminder.triggerAtEpochMillis
        ) {
            ContractError.Conflict(message = "Invalid reminder identity or time interval")
        } else {
            null
        }

    private fun validateOwnership(scheduleId: String, occurrenceId: String): ContractError? =
        if (desired.values.any { it.scheduleId != scheduleId && it.reminders.any { item -> item.occurrenceId == occurrenceId } }) {
            ContractError.Conflict(message = "Occurrence ID belongs to another schedule")
        } else {
            null
        }

    private suspend fun commit(snapshot: ReminderScheduleSnapshot, now: Long) {
        val context = currentCoroutineContext()
        val timing = if (hasExactAlarmPermission()) ReminderTiming.EXACT else ReminderTiming.INEXACT
        val snapshotCopy = snapshot.copy(reminders = snapshot.reminders.toList())
        val updated = snapshotCopy.reminders.mapNotNull { reminder ->
            context.ensureActive()
            if (reminder.triggerAtEpochMillis > now) {
                ScheduledReminder(snapshot.scheduleId, snapshot.scheduleVersion, reminder, timing, isSimulated = true)
            } else {
                null
            }
        }
        val next = (registrations.value.filterNot { it.scheduleId == snapshot.scheduleId } + updated)
            .sortedWith(compareBy({ it.scheduleId }, { it.reminder.occurrenceId }))
        context.ensureActive()
        // No cancellation point between publishing desired state and its matching registrations.
        desired[snapshot.scheduleId] = snapshotCopy
        registrations.value = Collections.unmodifiableList(next)
    }
}
