package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineSnapshot

internal suspend fun readLiveHealthTimeline(
    access: G3Access,
    profileId: String,
    fromInclusiveEpochMillis: Long,
    untilExclusiveEpochMillis: Long,
    loadEntries: suspend (G3Target) -> List<HealthTimelineEntry>,
): Result<HealthTimelineSnapshot> = g3Result {
    val target = access.currentTarget(profileId)
    access.require(target, CareScope.HEALTH_TRACKING, CareAction.READ)
    if (fromInclusiveEpochMillis > untilExclusiveEpochMillis) {
        throw ContractError.Conflict(message = "Inverted timeline date range")
    }

    val entries = loadEntries(target)
    access.assertCurrent(target)
    HealthTimelineSnapshot(
        profileId = profileId,
        fromInclusiveEpochMillis = fromInclusiveEpochMillis,
        untilExclusiveEpochMillis = untilExclusiveEpochMillis,
        entries = entries.filter { it.occurredAtEpochMillis in fromInclusiveEpochMillis until untilExclusiveEpochMillis }
            .sortedWith(compareByDescending<HealthTimelineEntry> { it.occurredAtEpochMillis }.thenBy { it.source.sourceId }),
        updatedAtEpochMillis = entries.maxOfOrNull { it.recordedAtEpochMillis },
    )
}
