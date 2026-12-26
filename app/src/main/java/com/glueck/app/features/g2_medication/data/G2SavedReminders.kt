package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import javax.inject.Inject

internal const val VACCINATION_REMINDER_PREFIX = "vax-"

internal class G2SavedReminders(
    private val scheduler: LocalReminderScheduler,
    private val claim: suspend (String, String) -> S04ReminderScope?,
) {
    @Inject constructor(scheduler: AndroidLocalReminderScheduler) : this(scheduler, scheduler::scope)
    suspend fun intake(profileId: String, saved: SavedIntake) {
        val row = saved.occurrence
        val trigger = row.dueAtEpochMillis.takeIf {
            row.status == MedicationOccurrenceStatus.SCHEDULED || row.status == MedicationOccurrenceStatus.SNOOZED
        }
        reconcile(profileId, row.scheduleId, row.occurrenceId, row.scheduleVersion, trigger)
    }

    suspend fun vaccination(profileId: String, saved: SavedVaccination) {
        if (!saved.draft.planned || saved.version == 1L) return
        val id = saved.draft.id
        val scope = claim(profileId, VACCINATION_REMINDER_PREFIX + id) ?: throw ContractError.Forbidden()
        val legacy = scope.scheduleId.replace("/s21/", "/s04/")
        // Delivered registrations disappear from the flow, but their durable target still needs revoking.
        scheduler.cancel(legacy, saved.version, "$legacy/$id").getOrThrow()
        reconcile(profileId, VACCINATION_REMINDER_PREFIX + id, id, saved.version, saved.reminderAt.takeIf { saved.status == "ACTIVE" })
    }

    private suspend fun reconcile(profileId: String, scheduleId: String, id: String, version: Long, trigger: Long?) {
        val scope = claim(profileId, scheduleId) ?: throw ContractError.Forbidden()
        val reminder = trigger?.let { ReminderOccurrence(scope.occurrence(id), it, it + 3_600_000L, id) }
        // Saved state is authoritative. If another screen has already reconciled a newer version,
        // that version remains registered. Other failures remain visible for a subsequent retry.
        val result = scheduler.reconcile(ReminderScheduleSnapshot(scope.scheduleId, version, listOfNotNull(reminder)))
        val error = result.exceptionOrNull() ?: return
        if (error is ContractError.Conflict && error.serverRevision?.let { it > version } == true) return
        throw error
    }
}

data class G2ReminderTarget(
    val profileId: String,
    val occurrenceId: String,
    val vaccination: Boolean = false,
    /** The notification button that was used. It never records or snoozes by itself. */
    val action: com.glueck.app.core.notification.ReminderAction? = null,
)
