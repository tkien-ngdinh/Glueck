package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.R
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.VisitSummary

internal enum class VisitGroup(val label: Int) {
    Measurements(R.string.g3_measurements),
    Routines(R.string.g3_routines),
}

internal data class VisitPreview(
    val summary: VisitSummary,
    val from: Long,
    val until: Long,
    val entries: List<HealthTimelineEntry>,
)

internal fun HealthTimelineEntry.visitGroup(): VisitGroup? = when {
    source.sourceType != SourceType.HEALTH_LOG -> null
    unit == "kg" || unit == "mmHg" -> VisitGroup.Measurements
    unit == "min" || unit == "h" -> VisitGroup.Routines
    else -> null
}

internal fun HealthTimelineSnapshot.previewEntries(
    profileId: String,
    from: Long,
    until: Long,
    groups: Set<VisitGroup>,
): List<HealthTimelineEntry> {
    if (this.profileId != profileId) return emptyList()
    return entries.filter { it.occurredAtEpochMillis in from until until && it.visitGroup() in groups }
        .distinctBy { it.source }
        .sortedByDescending { it.occurredAtEpochMillis }
}
