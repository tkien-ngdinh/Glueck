package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.MedicationJournalQuery
import com.glueck.app.core.contracts.VaccinationScheduleQuery
import com.glueck.app.core.ui.UiState
import javax.inject.Inject
import kotlinx.coroutines.flow.flow

internal class TrackingSources @Inject constructor(
    private val access: G3Access,
    private val medication: MedicationJournalQuery,
    private val visits: VisitRepository,
    private val vaccinations: VaccinationScheduleQuery,
) {
    fun medicationMarkers(target: G3Target, from: Long, until: Long) =
        access.observe(target, CareScope.MEDICATION) {
            flow {
                val entries = medication.journalIntakes(target.profileId, from, until).getOrThrow()
                emit(UiState.Success(entries.map { entry ->
                    JournalMarker(
                        "medication:${entry.occurrenceId}",
                        when {
                            entry.stockPosted -> JournalMarkerKind.MEDICATION_STOCK_POSTED
                            entry.recorded -> JournalMarkerKind.MEDICATION_RECORDED
                            else -> JournalMarkerKind.MEDICATION_DUE
                        },
                        entry.name,
                        entry.atEpochMillis,
                    )
                }.inJournalRange(from, until)))
            }
        }

    fun visitMarkers(target: G3Target, from: Long, until: Long) =
        access.observe(target, CareScope.VISITS_REPORTS) {
            flow {
                val entries = visits.listVisits(target.profileId).getOrThrow()
                emit(UiState.Success(entries.filterNot { it.status == VisitStatus.CANCELLED }.map {
                    JournalMarker("visit:${it.visitId}", JournalMarkerKind.VISIT, it.title, it.scheduledAtEpochMillis, it.status)
                }.inJournalRange(from, until)))
            }
        }

    fun vaccinationDoses(target: G3Target) = access.observe(target, CareScope.VACCINATION) {
        flow {
            val snapshot = vaccinations.doses(target.profileId).getOrThrow()
            emit(UiState.Success(snapshot.timelineDoses()))
        }
    }
}
