package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CabinetStockItem
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.CabinetStockSnapshot
import com.glueck.app.core.contracts.MedicationIntakeSource
import com.glueck.app.core.contracts.MedicationJournalIntake
import com.glueck.app.core.contracts.MedicationJournalQuery
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.RecordedMedicationIntake
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestoreG2ReadApi @Inject internal constructor(
    private val store: FirestoreG2Store,
    private val access: G2Access,
) : MedicationSummaryProvider, CabinetStockQuery, MedicationJournalQuery {
    override suspend fun currentMedications(profileId: String) = g2Result {
        val session = access.session.value
        val intakes = store.intakes(profileId)
        val items = intakes.filter { it.occurrence.status != MedicationOccurrenceStatus.CANCELED }
            .groupBy { it.occurrence.medicationId }.map { (id, rows) ->
            val newest = rows.maxBy { it.changedAt }.occurrence
            val last = rows.filter { it.recordedAt != null }
                .maxWithOrNull(compareBy<SavedIntake> { it.recordedAt }.thenBy { it.occurrence.occurrenceId })
            ActiveMedication(
                id, newest.product, newest.doseText, newest.source,
                last?.let {
                    RecordedMedicationIntake(
                        it.occurrence.occurrenceId, requireNotNull(it.recordedAt), null,
                        if (it.selfReported == true) MedicationIntakeSource.SELF_REPORTED
                        else MedicationIntakeSource.CAREGIVER_REPORTED,
                    )
                },
            )
        }.sortedBy { it.medicationId }
        access.requireCurrentSession(session)
        val revision = intakes.sumOf { it.occurrence.scheduleVersion }.takeIf { it > 0 }
        val updatedAt = intakes.maxOfOrNull(SavedIntake::changedAt)
        MedicationSnapshot(profileId, items, revision, updatedAt)
    }

    override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) =
        openIntakes(profileId, System.currentTimeMillis(), untilExclusiveEpochMillis)

    override suspend fun openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
        g2Result {
            val session = access.session.value
            val intakes = store.intakes(profileId)
            val items = intakes.map(SavedIntake::occurrence)
                .filter {
                    it.dueAtEpochMillis in fromInclusiveEpochMillis until untilExclusiveEpochMillis &&
                        it.status in setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED)
                }.sortedWith(compareBy({ it.dueAtEpochMillis }, { it.occurrenceId }))
            access.requireCurrentSession(session)
            MedicationSnapshot(
                profileId, items, intakes.sumOf { it.occurrence.scheduleVersion }.takeIf { it > 0 },
                intakes.maxOfOrNull(SavedIntake::changedAt),
            )
        }

    override suspend fun journalIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
        g2Result {
            val session = access.session.value
            val entries = store.intakes(profileId).mapNotNull { intake ->
                val occurrence = intake.occurrence
                if (occurrence.status == MedicationOccurrenceStatus.CANCELED) return@mapNotNull null
                val recorded = occurrence.status == MedicationOccurrenceStatus.RECORDED
                val at = if (recorded) intake.recordedAt ?: return@mapNotNull null else occurrence.dueAtEpochMillis
                if (at !in fromInclusiveEpochMillis until untilExclusiveEpochMillis) return@mapNotNull null
                MedicationJournalIntake(
                    occurrence.occurrenceId,
                    occurrence.product.displayName,
                    at,
                    recorded,
                    recorded && (intake.stockDeducted == true || intake.stockPosting == StockPosting.POSTED),
                )
            }
            access.requireCurrentSession(session)
            entries.sortedWith(compareBy(MedicationJournalIntake::atEpochMillis, MedicationJournalIntake::occurrenceId))
        }

    override suspend fun stock(householdId: String) = g2Result {
        val session = access.session.value
        val (rows, updatedAt) = store.stockRows(householdId)
        val now = System.currentTimeMillis()
        val items = rows.map { it.lot() }.filter { it.expiresAtEpochMillis > now }.map {
            CabinetStockItem(it.stockId, it.product, it.quantity, it.unit, null)
        }.sortedBy { it.stockId }
        access.requireCurrentSession(session)
        CabinetStockSnapshot(householdId, updatedAt, items)
    }
}
