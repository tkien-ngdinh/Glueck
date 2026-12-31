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

/**
 * Purpose of a compact PDF summary rendered via [ShortReportRenderer].
 * Determines the required C02 [CareScope] for [CareAction.EXPORT_REPORT] verification.
 */
enum class ShortReportPurpose(
    val requiredScope: CareScope,
    val allowedSectionScopes: Set<CareScope>,
) {
    /** C06 visit summary / pre-visit or post-visit packet. */
    VISIT_SUMMARY(
        requiredScope = CareScope.VISITS_REPORTS,
        allowedSectionScopes = setOf(
            CareScope.VISITS_REPORTS,
            CareScope.PROFILE_CORE,
            CareScope.MEDICATION,
            CareScope.HEALTH_TRACKING,
            CareScope.CARE_TASKS_HANDOFF,
            CareScope.VACCINATION,
        ),
    ),

    /** C12 emergency card (ICE) minimal sharable summary. */
    EMERGENCY_CARD(
        requiredScope = CareScope.EMERGENCY_CARD,
        allowedSectionScopes = setOf(
            CareScope.EMERGENCY_CARD,
            CareScope.PROFILE_CORE,
            CareScope.MEDICATION,
            CareScope.HEALTH_TRACKING,
        ),
    ),
}

/**
 * One line inside a [ShortReportSection], keeping explicit provenance text when available.
 * Every line MUST declare [sourceScope] matching its parent [ShortReportSection.scope];
 * [ShortReportRenderer] rejects null or contradictory scopes before encoding.
 */
data class ShortReportLine(
    val label: String,
    val value: String,
    val sourceNote: String? = null,
    val sourceScope: CareScope? = null,
)

/**
 * One scoped section in a compact PDF summary.
 * Callers supply only already-authorized DTO fields; non-null [scope] identifies the domain boundary
 * allowed by [ShortReportPurpose.allowedSectionScopes] and is verified by [ShortReportRenderer] before
 * and after encoding.
 */
data class ShortReportSection(
    val heading: String,
    val lines: List<ShortReportLine>,
    val scope: CareScope? = null,
    val emptyPlaceholder: String? = null,
)

/**
 * Input for [ShortReportRenderer.renderCompactPdf].
 * Private notes (C16) are never part of this contract and must not be placed in [sections].
 */
data class ShortReportRequest(
    val profileId: String,
    val purpose: ShortReportPurpose,
    val title: String,
    val subtitle: String? = null,
    val generatedAtEpochMillis: Long,
    val reviewedAtEpochMillis: Long? = null,
    val isStaleSource: Boolean = false,
    val staleWarningText: String? = null,
    val disclaimerText: String? = null,
    val sections: List<ShortReportSection>,
    val sourceRefs: List<String> = emptyList(),
)

/** Output PDF artifact produced in-memory by [ShortReportRenderer]. */
data class RenderedPdfReport(
    val fileName: String,
    val mimeType: String,
    val pdfBytes: ByteArray,
    val pageCount: Int,
    val checksumSha256: String,
    val generatedAtEpochMillis: Long,
    val includedScopes: Set<CareScope>,
    val excludedPrivateNotes: Boolean = true,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderedPdfReport) return false
        return fileName == other.fileName &&
            mimeType == other.mimeType &&
            pdfBytes.contentEquals(other.pdfBytes) &&
            pageCount == other.pageCount &&
            checksumSha256 == other.checksumSha256 &&
            generatedAtEpochMillis == other.generatedAtEpochMillis &&
            includedScopes == other.includedScopes &&
            excludedPrivateNotes == other.excludedPrivateNotes
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + pdfBytes.contentHashCode()
        result = 31 * result + pageCount
        result = 31 * result + checksumSha256.hashCode()
        result = 31 * result + generatedAtEpochMillis.hashCode()
        result = 31 * result + includedScopes.hashCode()
        result = 31 * result + excludedPrivateNotes.hashCode()
        return result
    }
}

/**
 * Shared C06 compact PDF renderer consumed by C06 (S06) and C12 Emergency Card (S12 / #80).
 * Trust boundary: callers are responsible for sourcing DTO fields only from authorized domain APIs
 * (C01, C04/G2, C07, C09, C12); this renderer enforces active T01 session, C02 [CareAction.EXPORT_REPORT]
 * on [ShortReportRequest.purpose], C02 [CareAction.READ] on every section scope both before and after
 * encoding, mandatory non-null [ShortReportSection.scope] and [ShortReportLine.sourceScope] parity,
 * and never reads PrivateNote (C16).
 */
interface ShortReportRenderer {
    suspend fun renderCompactPdf(request: ShortReportRequest): Result<RenderedPdfReport>
}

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