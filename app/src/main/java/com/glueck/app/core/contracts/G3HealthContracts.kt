package com.glueck.app.core.contracts

/** C06 read API consumed by the G3 visit screen, G5 summaries and the C19 offline pack. */
interface VisitSummaryProvider {
    /** Requires C02 VISITS_REPORTS:READ on the active profile. Failures use [ContractError]. */
    suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary>
}

/** C07 read API for preparing C06 summaries and for G5 and C19 consumers. */
interface HealthTimelineQuery {
    /**
     * Requires C02 HEALTH_TRACKING:READ on the active profile. Returns entries in the UTC range
     * [fromInclusiveEpochMillis, untilExclusiveEpochMillis), newest first, with ties ordered by source ID.
     */
    suspend fun healthTimeline(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<HealthTimelineSnapshot>
}

data class VisitSummary(
    val profileId: String,
    val visitId: String,
    val title: String,
    val scheduledAtEpochMillis: Long,
    val recordedAtEpochMillis: Long,
    val revision: Long,
)

data class HealthTimelineSnapshot(
    val profileId: String,
    val fromInclusiveEpochMillis: Long,
    val untilExclusiveEpochMillis: Long,
    val entries: List<HealthTimelineEntry>,
    /** Revision of the profile's health timeline, independent of the requested date range. */
    val revision: Long? = null,
    /** UTC time of the last source update, or null if the source does not provide it. */
    val updatedAtEpochMillis: Long? = null,
)

data class HealthTimelineEntry(
    val source: SourceRef,
    val occurredAtEpochMillis: Long,
    val recordedAtEpochMillis: Long,
    val label: String,
    val recordedValue: String,
    val unit: String? = null,
)

/** C25 stores a source reference. Opening it requires current authorization from C01 or C24. */
sealed interface ChatThreadAttachment {
    data class Document(val docId: String) : ChatThreadAttachment {
        init {
            require(docId.isNotBlank()) { "Document ID must not be blank" }
        }
    }

    data class Location(val shareId: String) : ChatThreadAttachment {
        init {
            require(shareId.isNotBlank()) { "Location share ID must not be blank" }
        }
    }
}