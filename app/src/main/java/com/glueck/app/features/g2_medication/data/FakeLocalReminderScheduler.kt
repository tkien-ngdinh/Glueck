package com.glueck.app.features.g2_medication.data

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
    private val rules = ReminderScheduleRules(desired)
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
        reminderResult {
            val now = clock()
            commit(rules.write(scheduleId, scheduleVersion, reminder, now, updating), now)
            registrations.value.single { it.reminder.occurrenceId == reminder.occurrenceId }
        }
    }

    override suspend fun cancel(
        scheduleId: String,
        scheduleVersion: Long,
        occurrenceId: String,
    ): Result<Unit> = mutex.withLock {
        reminderResult { commit(rules.cancel(scheduleId, scheduleVersion, occurrenceId), clock()) }
    }

    override suspend fun reconcile(snapshot: ReminderScheduleSnapshot): Result<ReminderReconcileResult> = mutex.withLock {
        reminderResult {
            rules.reconcile(snapshot)
            val beforeIds = registrations.value.filter { it.scheduleId == snapshot.scheduleId }
                .map { it.reminder.occurrenceId }.toSet()
            val now = clock()
            commit(snapshot, now)
            val afterIds = registrations.value.filter { it.scheduleId == snapshot.scheduleId }
                .map { it.reminder.occurrenceId }.toSet()
            ReminderReconcileResult(
                scheduleId = snapshot.scheduleId,
                scheduleVersion = snapshot.scheduleVersion,
                scheduledCount = afterIds.size,
                cancelledCount = (beforeIds - afterIds).size,
                skippedPastCount = snapshot.reminders.count { it.triggerAtEpochMillis <= now },
                isSimulated = true,
            )
        }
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
