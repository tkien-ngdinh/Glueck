package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.VaccinationDose
import com.glueck.app.core.contracts.VaccinationDoseSnapshot

internal data class UserThreshold(
    val metric: HealthMetric,
    val lower: Double?,
    val upper: Double?,
    val effectiveAt: Long,
    val setBy: String,
) {
    val isValid: Boolean
        get() = (lower != null || upper != null) &&
            (lower == null || validReading(metric, lower)) &&
            (upper == null || validReading(metric, upper)) &&
            (lower == null || upper == null || lower <= upper)

    fun exceededBy(reading: HealthReading): Boolean =
        reading.metric == metric && reading.at >= effectiveAt &&
            ((lower != null && reading.value < lower) || (upper != null && reading.value > upper))
}

internal enum class BabyCareKind { FEEDING, DIAPER, SLEEP, CHILD_MEASUREMENT }

internal enum class DiaperCondition { WET, SOILED, MIXED }

internal sealed interface MaternalChildPayload {
    val occurredAt: Long
}

internal data class Pregnancy(
    override val occurredAt: Long,
    val gestationalWeek: Int,
    val visitAt: Long?,
    val weightKg: Double?,
) : MaternalChildPayload

internal data class BabyCareEvent(
    override val occurredAt: Long,
    val kind: BabyCareKind,
    val durationMinutes: Int? = null,
    val measurement: GrowthMeasurement? = null,
    val note: String? = null,
    val diaperCondition: DiaperCondition? = null,
    val measurementTime: Long? = null,
) : MaternalChildPayload

internal data class MaternalChildRecord(
    val id: String,
    val revision: Long,
    val payload: MaternalChildPayload,
)

internal data class TrackingSnapshot<T>(val records: List<T>, val fromCache: Boolean)

internal data class SymptomEvent(val id: String, val description: String, val occurredAt: Long)

internal data class MaternalRecordSnapshot(val records: List<MaternalChildRecord>, val fromCache: Boolean)

internal fun MaternalChildPayload.isValid(): Boolean =
    when (this) {
        is Pregnancy -> occurredAt >= 0 && gestationalWeek in 0..45 &&
            (visitAt == null || visitAt >= 0) &&
            (weightKg == null || validReading(HealthMetric.Weight, weightKg))
        is BabyCareEvent -> (note == null || note.length <= 500) &&
            (diaperCondition == null || kind == BabyCareKind.DIAPER) &&
            (measurementTime == null || (kind == BabyCareKind.CHILD_MEASUREMENT && measurementTime >= 0)) &&
            when (kind) {
            BabyCareKind.FEEDING -> occurredAt >= 0 && measurement == null && (durationMinutes == null || durationMinutes in 1..1440)
            BabyCareKind.DIAPER -> occurredAt >= 0 && measurement == null && durationMinutes == null
            BabyCareKind.SLEEP -> occurredAt >= 0 && measurement == null &&
                durationMinutes != null && durationMinutes in 1..1440
            BabyCareKind.CHILD_MEASUREMENT -> durationMinutes == null && measurement?.isValid == true &&
                occurredAt == measurement.measuredDay * DAY_MILLIS
        }
    }

internal data class MaternalRevision(val revision: Long, val deleted: Boolean)

internal fun nextMaternalRevision(current: MaternalRevision?, expected: Long?, deleting: Boolean): Long? {
    if (current == null && expected == null && !deleting) return 1L
    if (current != null && !current.deleted && current.revision == expected) return current.revision + 1
    if (current?.deleted == true && deleting && expected == current.revision - 1) return null
    throw ContractError.Conflict(current?.revision, "Maternal record revision mismatch")
}

internal fun VaccinationDoseSnapshot.timelineDoses(): List<VaccinationDose> =
    items.distinctBy { it.doseId }.sortedWith(compareBy({ it.atEpochMillis ?: Long.MAX_VALUE }, { it.doseId }))

internal enum class JournalMarkerKind { MEDICATION_DUE, MEDICATION_RECORDED, MEDICATION_STOCK_POSTED, VISIT }

internal data class JournalMarker(
    val id: String,
    val kind: JournalMarkerKind,
    val title: String,
    val at: Long,
    val visitStatus: VisitStatus? = null,
)

internal fun List<JournalMarker>.inJournalRange(from: Long, until: Long): List<JournalMarker> =
    filter { it.at >= from && it.at < until }
        .distinctBy { it.id }
        .sortedWith(compareBy(JournalMarker::at, JournalMarker::id))
