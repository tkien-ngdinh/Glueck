package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.VaccinationDose
import com.glueck.app.core.contracts.VaccinationDoseSnapshot
import com.glueck.app.core.contracts.VaccinationDoseStatus
import com.glueck.app.core.contracts.VaccinationScheduleQuery
import javax.inject.Inject

/*
 * C21 DuplicateReview (#108). Two saved entries look like the same dose when they have the same name, fall on
 * the same day in the schedule zone, have compatible lots and are either both given or both still planned.
 * The user then merges one into the other or keeps both; neither choice deletes an entry.
 */

internal const val MERGED = "MERGED"
internal const val CANCELED = "CANCELED"
internal const val COMPLETED = "COMPLETED"

/** A suspected pair: [duplicate] is the entry DuplicateReview proposes to merge into [primary]. */
internal data class VaccinationDuplicate(val primary: SavedVaccination, val duplicate: SavedVaccination)

internal val SavedVaccination.given get() = status == COMPLETED || !draft.planned

private val SavedVaccination.reviewable get() = status != CANCELED && status != MERGED

/** The day the entry stands for: when it was given, otherwise the appointment. */
private val SavedVaccination.day get() = demoDay(performedAt ?: if (draft.planned) appointmentAt else draft.date).timeInMillis

internal fun vaccinationsLookDuplicate(first: SavedVaccination, second: SavedVaccination): Boolean {
    if (first.draft.id == second.draft.id || !first.reviewable || !second.reviewable) return false
    if (second.draft.id in first.distinctFrom || first.draft.id in second.distinctFrom) return false
    val lots = listOf(first.draft.lot, second.draft.lot).map { it?.trim()?.takeIf(String::isNotEmpty) }
    return first.given == second.given &&
        first.draft.name.trim().equals(second.draft.name.trim(), ignoreCase = true) &&
        first.day == second.day &&
        (lots[0] == null || lots[1] == null || lots[0].equals(lots[1], ignoreCase = true))
}

/**
 * Suspected pairs among [records]. The entry kept is the one with a certificate, then a recorded dose over a
 * completed plan, then the smaller ID, so the proposal stays the same on every device.
 */
internal fun vaccinationDuplicates(records: List<SavedVaccination>): List<VaccinationDuplicate> {
    val keep = compareBy<SavedVaccination>({ it.certificate == null }, { it.draft.planned }, { it.draft.id })
    val sorted = records.sortedWith(keep)
    val paired = mutableSetOf<String>()
    return sorted.flatMapIndexed { index, primary ->
        if (primary.draft.id in paired) return@flatMapIndexed emptyList()
        sorted.drop(index + 1).filter { it.draft.id !in paired && vaccinationsLookDuplicate(primary, it) }.map {
            paired += it.draft.id
            VaccinationDuplicate(primary, it)
        }
    }
}

/** C08 view of saved entries: merged entries are left out, the rest keep their status and version. */
internal fun savedDoses(profileId: String, records: List<SavedVaccination>): VaccinationDoseSnapshot {
    val pending = vaccinationDuplicates(records).flatMap { listOf(it.primary.draft.id, it.duplicate.draft.id) }.toSet()
    val doses = records.filter { it.status != MERGED }.map { item ->
        val status = when {
            item.status == CANCELED -> VaccinationDoseStatus.CANCELED
            item.given -> VaccinationDoseStatus.COMPLETED
            else -> VaccinationDoseStatus.PLANNED
        }
        VaccinationDose(
            doseId = item.draft.id, name = item.draft.name, status = status,
            appointmentAtEpochMillis = item.appointmentAt.takeIf { item.draft.planned },
            performedAtEpochMillis = if (status == VaccinationDoseStatus.COMPLETED) item.performedAt ?: item.draft.date else null,
            lotText = item.draft.lot, hasCertificate = item.certificate != null,
            duplicateReviewPending = item.draft.id in pending, version = item.version,
        )
    }
    return VaccinationDoseSnapshot(profileId, doses.sortedForC08())
}

/** C08 view of the FAKE log of the demo profile. */
internal fun demoDoses(profileId: String, log: VaccinationLog, certified: Set<String>): VaccinationDoseSnapshot {
    val given = log.records.map {
        VaccinationDose(it.id, it.name, VaccinationDoseStatus.COMPLETED, null, it.date, it.lot,
            it.evidence == true || it.id in certified, duplicateReviewPending = false, version = null)
    }
    val planned = log.planned.map {
        VaccinationDose(it.id, it.name, VaccinationDoseStatus.PLANNED, it.date, null, it.lot,
            hasCertificate = false, duplicateReviewPending = false, version = null)
    }
    return VaccinationDoseSnapshot(profileId, (given + planned).sortedForC08())
}

private fun List<VaccinationDose>.sortedForC08() =
    sortedWith(compareBy<VaccinationDose> { it.atEpochMillis ?: Long.MAX_VALUE }.thenBy { it.doseId })

/** [VaccinationScheduleQuery] for every mode; reading never registers reminders. */
internal class G2VaccinationQuery @Inject constructor(
    private val repository: G2Repository,
    private val access: G2Access,
) : VaccinationScheduleQuery {
    override suspend fun doses(profileId: String): Result<VaccinationDoseSnapshot> = g2Result {
        val session = access.session.value
        access.require(profileId, CareScope.VACCINATION, CareAction.READ)
        val data = repository.vaccinationRecords(profileId)
        access.requireCurrentSession(session)
        access.require(profileId, CareScope.VACCINATION, CareAction.READ)
        if (access.demo) {
            demoDoses(profileId, data.demoLog, data.certificates.filterValues { it.isNotEmpty() }.keys)
        } else {
            savedDoses(profileId, data.records)
        }
    }
}
