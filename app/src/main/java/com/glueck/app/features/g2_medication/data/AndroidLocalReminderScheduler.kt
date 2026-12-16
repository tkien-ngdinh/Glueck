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
    private val owner: ReminderOwnership? = null,
    private val post: (suspend (ReminderAlarm) -> Boolean)? = null,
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
        if (!allowed(requested.scheduleId)) {
            // Revoke this namespace before replaying any registrations from it.
            return change({
                reconcile(requested)
                emptySchedule(requested.scheduleId)
            }) { _, _, previousIds ->
                ReminderReconcileResult(requested.scheduleId, requested.scheduleVersion, 0, previousIds.size, 0, false)
            }
        }
        val applied = change({ reconcile(requested) }) { now, active, previousIds ->
            ReminderReconcileResult(
                requested.scheduleId, requested.scheduleVersion, active.size,
                (previousIds - active.keys).size,
                requested.reminders.count { it.triggerAtEpochMillis <= now },
                isSimulated = false,
            )
        }
        if (applied.isFailure) return applied
        recoverPending(requested.scheduleId).exceptionOrNull()?.let { return Result.failure(it) }
        return applied
    }

    private suspend fun recoverPending(scheduleId: String): Result<Unit> = reminderResult {
        val notify = post ?: return@reminderResult
        val pending = store.access { it[scheduleId] }.getOrThrow() ?: return@reminderResult
        for (item in pending.snapshot.reminders.filter { it.occurrenceId in pending.deliveryPending }) {
            val alarm = ReminderAlarm(scheduleId, item.occurrenceId, item.triggerAtEpochMillis, pending.snapshot.scheduleVersion)
            deliver(alarm) { notify(alarm) }.getOrThrow()
        }
    }

    override fun hasExactAlarmPermission(): Boolean = try {
        alarms.hasExactAlarmPermission()
    } catch (_: SecurityException) {
        false
    }

    suspend fun revokeDisallowed() {
        val snapshots = store.currentSchedules().getOrThrow()
        var failure: Throwable? = null
        for (snapshot in snapshots) {
            if (!allowed(snapshot.scheduleId)) revoke(snapshot).exceptionOrNull()?.let {
                if (failure == null) failure = it else failure!!.addSuppressed(it)
            }
        }
        failure?.let { throw it }
    }

    private suspend fun revoke(snapshot: ReminderScheduleSnapshot): Result<Unit> {
        // Cancel deltas preserve the watermark even when the last item is removed.
        return change({
            emptySchedule(snapshot.scheduleId)
        }) { _, _, _ -> }
    }

    suspend fun revokeSharing(scheduleId: String) {
        store.access { schedules ->
            val current = schedules[scheduleId] ?: return@access
            val ids = current.snapshot.reminders.map { it.occurrenceId }.toSet() + current.pendingCancellations
            store.write(schedules + (scheduleId to StoredReminderSchedule(
                current.snapshot.copy(reminders = emptyList()), pendingCancellations = ids,
            )))
            for (id in ids) alarms.cancel(scheduleId, id)
            store.write(schedules - scheduleId)
            registrations.value = Collections.unmodifiableList(registrations.value.filterNot {
                it.scheduleId == scheduleId
            })
        }.getOrThrow()
    }

    suspend fun snapshot(scheduleId: String): Result<ReminderScheduleSnapshot?> =
        store.access { it[scheduleId]?.snapshot }

    suspend fun scope(profileId: String, baseScheduleId: String): S04ReminderScope? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { owner?.claim(profileId, baseScheduleId) }

    suspend fun isOpenable(alarm: ReminderAlarm): Boolean = store.access { schedules ->
        val stored = schedules[alarm.scheduleId]
        stored?.matches(alarm) == true && alarm.occurrenceId in stored.delivered &&
            allowed(alarm.scheduleId)
    }.getOrDefault(false)

    private fun allowed(id: String) = owner?.let { !it.owns(id) || it.allows(id) } ?: true

    override suspend fun deliver(alarm: ReminderAlarm, notify: suspend () -> Boolean): Result<Unit> = store.access { schedules ->
        currentCoroutineContext().ensureActive()
        val stored = schedules[alarm.scheduleId] ?: return@access
        if (!stored.matches(alarm) || alarm.occurrenceId in stored.processed ||
            !allowed(alarm.scheduleId) || clock() < alarm.triggerAtEpochMillis
        ) return@access

        // Durable intent precedes the side effect. A failed/timeout acknowledgement is replayable.
        val pending = stored.copy(deliveryPending = stored.deliveryPending + alarm.occurrenceId)
        store.write(schedules + (alarm.scheduleId to pending))
        currentCoroutineContext().ensureActive()
        if (!allowed(alarm.scheduleId)) return@access
        val posted = notify()
        currentCoroutineContext().ensureActive()
        store.write(schedules + (alarm.scheduleId to pending.copy(
            deliveryPending = pending.deliveryPending - alarm.occurrenceId,
            processed = pending.processed + alarm.occurrenceId,
            delivered = if (posted) pending.delivered + alarm.occurrenceId else pending.delivered,
        )))
        registrations.value = Collections.unmodifiableList(registrations.value.filterNot {
            it.scheduleId == alarm.scheduleId && it.reminder.occurrenceId == alarm.occurrenceId
        })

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
        if (snapshot.reminders.isNotEmpty() && !allowed(scheduleId)) {
            throw com.glueck.app.core.contracts.ContractError.Forbidden()
        }
        val desiredIds = snapshot.reminders.mapTo(mutableSetOf(), ReminderOccurrence::occurrenceId)
        val removedIds = previous?.snapshot?.reminders.orEmpty().map { it.occurrenceId } - desiredIds
        val pending = (previous?.pendingCancellations.orEmpty() + removedIds) - desiredIds
        val delivered = previous?.snapshot?.reminders.orEmpty().filter {
            it.occurrenceId in previous?.delivered.orEmpty() && it in snapshot.reminders
        }.mapTo(mutableSetOf(), ReminderOccurrence::occurrenceId)
        val unchanged = previous?.snapshot?.reminders.orEmpty().filter { it in snapshot.reminders }.map { it.occurrenceId }.toSet()
        val deliveryPending = previous?.deliveryPending.orEmpty().intersect(unchanged)
        val processed = previous?.processed.orEmpty().intersect(unchanged)
        val accepted = StoredReminderSchedule(snapshot, pending, delivered, deliveryPending, processed)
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
