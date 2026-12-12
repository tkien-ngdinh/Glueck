package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderReconcileResult
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.core.contracts.ReminderTiming
import com.glueck.app.core.contracts.ScheduledReminder
import com.glueck.app.core.notification.ReminderAlarm
import com.glueck.app.core.notification.ReminderAlarmBackend
import com.glueck.app.core.notification.ReminderDelivery
import java.util.Collections
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class AndroidLocalReminderScheduler(
    private val store: LocalReminderStore,
    private val alarms: ReminderAlarmBackend,
    private val clock: () -> Long = System::currentTimeMillis,
    private val owner: G2ReminderOwner? = null,
) : LocalReminderScheduler, ReminderDelivery {
    private val registrations = MutableStateFlow<List<ScheduledReminder>>(emptyList())
    override val scheduledReminders = registrations.asStateFlow()

    override suspend fun schedule(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder> = change({ now ->
        write(scheduleId, scheduleVersion, reminder, now, updating = false)
    }) { _, active, _ -> active.getValue(reminder.occurrenceId) }

    override suspend fun update(
        scheduleId: String,
        scheduleVersion: Long,
        reminder: ReminderOccurrence,
    ): Result<ScheduledReminder> = change({ now ->
        write(scheduleId, scheduleVersion, reminder, now, updating = true)
    }) { _, active, _ -> active.getValue(reminder.occurrenceId) }

    override suspend fun cancel(scheduleId: String, scheduleVersion: Long, occurrenceId: String): Result<Unit> =
        change({ cancel(scheduleId, scheduleVersion, occurrenceId) }) { _, _, _ -> }

    override suspend fun reconcile(snapshot: ReminderScheduleSnapshot): Result<ReminderReconcileResult> {
        val requested = snapshot.copy(reminders = snapshot.reminders.toList())
        if (owner?.allows(requested.scheduleId) == false) {
            // Revoke this namespace before replaying any registrations from it.
            return change({
                reconcile(requested)
                emptySchedule(requested.scheduleId)
            }) { _, _, previousIds ->
                ReminderReconcileResult(requested.scheduleId, requested.scheduleVersion, 0, previousIds.size, 0, false)
            }
        }
        return change({ reconcile(requested) }) { now, active, previousIds ->
            ReminderReconcileResult(
                requested.scheduleId, requested.scheduleVersion, active.size,
                (previousIds - active.keys).size,
                requested.reminders.count { it.triggerAtEpochMillis <= now },
                isSimulated = false,
            )
        }
    }

    override fun hasExactAlarmPermission(): Boolean = try {
        alarms.hasExactAlarmPermission()
    } catch (_: SecurityException) {
        false
    }

    suspend fun revokeDisallowed() {
        val snapshots = store.currentSchedules().getOrThrow()
        for (snapshot in snapshots) {
            if (owner?.allows(snapshot.scheduleId) == false) revoke(snapshot)
        }
    }

    private suspend fun revoke(snapshot: ReminderScheduleSnapshot): Result<Unit> {
        // Cancel deltas preserve the watermark even when the last item is removed.
        return change({
            emptySchedule(snapshot.scheduleId)
        }) { _, _, _ -> }
    }

    suspend fun snapshot(scheduleId: String): Result<ReminderScheduleSnapshot?> =
        store.access { it[scheduleId]?.snapshot }

    suspend fun scope(profileId: String, baseScheduleId: String): S04ReminderScope? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { owner?.claim(profileId, baseScheduleId) }

    suspend fun isOpenable(alarm: ReminderAlarm): Boolean = store.access { schedules ->
        val stored = schedules[alarm.scheduleId]
        stored?.matches(alarm) == true && alarm.occurrenceId in stored.delivered &&
            owner?.allows(alarm.scheduleId) != false
    }.getOrDefault(false)

    override suspend fun deliver(alarm: ReminderAlarm, notify: () -> Unit): Result<Unit> = store.access { schedules ->
        currentCoroutineContext().ensureActive()
        val stored = schedules[alarm.scheduleId] ?: return@access
        if (!stored.matches(alarm) || alarm.occurrenceId in stored.delivered ||
            owner?.allows(alarm.scheduleId) == false || clock() < alarm.triggerAtEpochMillis
        ) return@access

        store.write(schedules + (alarm.scheduleId to stored.copy(delivered = stored.delivered + alarm.occurrenceId)))
        registrations.value = Collections.unmodifiableList(registrations.value.filterNot {
            it.scheduleId == alarm.scheduleId && it.reminder.occurrenceId == alarm.occurrenceId
        })
        if (owner?.allows(alarm.scheduleId) != false) notify()
    }

    private fun StoredReminderSchedule.matches(alarm: ReminderAlarm): Boolean =
        snapshot.scheduleVersion == alarm.scheduleVersion && snapshot.reminders.any {
            it.occurrenceId == alarm.occurrenceId && it.triggerAtEpochMillis == alarm.triggerAtEpochMillis &&
                clock() < it.expiresAtEpochMillis
        }

    private suspend fun <T> change(
        next: suspend ReminderScheduleRules.(Long) -> ReminderScheduleSnapshot,
        result: (Long, Map<String, ScheduledReminder>, Set<String>) -> T,
    ): Result<T> = store.access { schedules ->
        val now = clock()
        val rules = ReminderScheduleRules(schedules.mapValues { it.value.snapshot })
        val snapshot = rules.next(now).let { it.copy(reminders = it.reminders.sortedBy(ReminderOccurrence::occurrenceId)) }
        val scheduleId = snapshot.scheduleId
        val previous = schedules[scheduleId]
        if (snapshot.reminders.isNotEmpty() && owner?.allows(scheduleId) == false) {
            throw com.glueck.app.core.contracts.ContractError.Forbidden()
        }
        val desiredIds = snapshot.reminders.mapTo(mutableSetOf(), ReminderOccurrence::occurrenceId)
        val removedIds = previous?.snapshot?.reminders.orEmpty().map { it.occurrenceId } - desiredIds
        val pending = (previous?.pendingCancellations.orEmpty() + removedIds) - desiredIds
        val delivered = previous?.snapshot?.reminders.orEmpty().filter {
            it.occurrenceId in previous?.delivered.orEmpty() && it in snapshot.reminders
        }.mapTo(mutableSetOf(), ReminderOccurrence::occurrenceId)
        val accepted = StoredReminderSchedule(snapshot, pending, delivered)
        val committed = schedules + (scheduleId to accepted)
        val context = currentCoroutineContext()

        // Persist desired state and removals before touching the system. A retry can safely replay
        // both cancellations and future registrations after any partial application.
        context.ensureActive()
        if (accepted != previous) store.write(committed)

        val active = registrations.value.filter { it.scheduleId == scheduleId }
            .associateByTo(linkedMapOf()) { it.reminder.occurrenceId }
        val previousIds = active.keys.toSet()
        val (future, past) = snapshot.reminders.partition { it.triggerAtEpochMillis > now && it.occurrenceId !in delivered }
        try {
            for (id in pending + past.map { it.occurrenceId }) {
                context.ensureActive()
                active.remove(id)
                alarms.cancel(scheduleId, id)
            }
            for (reminder in future) {
                context.ensureActive()
                active.remove(reminder.occurrenceId)
                val timing = register(ReminderAlarm(scheduleId, reminder.occurrenceId, reminder.triggerAtEpochMillis, snapshot.scheduleVersion))
                active[reminder.occurrenceId] = ScheduledReminder(
                    scheduleId, snapshot.scheduleVersion, reminder, timing, isSimulated = false,
                )
            }
            if (pending.isNotEmpty()) {
                context.ensureActive()
                store.write(committed + (scheduleId to accepted.copy(pendingCancellations = emptySet())))
            }
            result(now, active, previousIds)
        } finally {
            val otherSchedules = registrations.value.filter { it.scheduleId != scheduleId }
            val knownRegistrations = (otherSchedules + active.values)
                .sortedWith(compareBy({ it.scheduleId }, { it.reminder.occurrenceId }))
            registrations.value = Collections.unmodifiableList(knownRegistrations)
        }
    }

    private fun register(alarm: ReminderAlarm): ReminderTiming {
        if (hasExactAlarmPermission()) {
            try {
                alarms.setExact(alarm)
                return ReminderTiming.EXACT
            } catch (_: SecurityException) {
                // Capability can change between the check and registration.
            }
        }
        alarms.setInexact(alarm)
        return ReminderTiming.INEXACT
    }
}
