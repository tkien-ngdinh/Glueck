package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.R
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.VisitSummary
import com.glueck.app.core.contracts.VisitSummaryProvider

internal enum class VisitStatus(val labelRes: Int) {
    PLANNED(R.string.g3_visit_status_planned),
    RESCHEDULED(R.string.g3_visit_status_rescheduled),
    CANCELLED(R.string.g3_visit_status_cancelled),
    COMPLETED(R.string.g3_visit_status_completed),
}

internal enum class VisitDataScope(
    val labelRes: Int,
    val careScope: CareScope,
    val awaitingDependency: Boolean = false,
) {
    PROFILE_CORE(R.string.g3_scope_profile_history, CareScope.PROFILE_CORE),
    MEDICATION(R.string.g3_scope_medications, CareScope.MEDICATION),
    HEALTH_TRACKING(R.string.g3_scope_health_logs, CareScope.HEALTH_TRACKING),
    CARE_TASKS_HANDOFF(R.string.g3_scope_care_handoff, CareScope.CARE_TASKS_HANDOFF, awaitingDependency = true),
}

internal data class VisitChecklistItem(
    val id: String,
    val label: String,
    val checked: Boolean = false,
)

internal data class VisitDetail(
    val profileId: String,
    val visitId: String,
    val title: String,
    val companionName: String? = null,
    val scheduledAtEpochMillis: Long,
    val recordedAtEpochMillis: Long,
    val status: VisitStatus = VisitStatus.PLANNED,
    val revision: Long = 1L,
    val checklist: List<VisitChecklistItem> = emptyList(),
    val questions: List<String> = emptyList(),
    val postVisitSummary: String? = null,
    val prescriptionChanged: Boolean = false,
    val savedReportDocIds: List<DocumentRevisionRef> = emptyList(),
    val linkedNoteDocIds: List<DocumentRevisionRef> = emptyList(),
) {
    fun toSummary(): VisitSummary = VisitSummary(
        profileId = profileId,
        visitId = visitId,
        title = title,
        scheduledAtEpochMillis = scheduledAtEpochMillis,
        recordedAtEpochMillis = recordedAtEpochMillis,
        revision = revision,
    )
}

internal data class VisitDraft(
    val visitId: String,
    val title: String,
    val companionName: String?,
    val scheduledAtEpochMillis: Long,
    val checklist: List<VisitChecklistItem> = emptyList(),
    val questions: List<String> = emptyList(),
)

internal data class VisitPreparationUpdate(
    val title: String,
    val companionName: String?,
    val scheduledAtEpochMillis: Long,
    val status: VisitStatus,
    val checklist: List<VisitChecklistItem>,
    val questions: List<String>,
)

internal data class VisitPostRecordUpdate(
    val postVisitSummary: String,
    val prescriptionChanged: Boolean,
    val linkedNoteDocRef: DocumentRevisionRef? = null,
)

internal interface VisitRepository : VisitSummaryProvider {
    suspend fun listVisits(profileId: String): Result<List<VisitDetail>>

    suspend fun getVisit(profileId: String, visitId: String): Result<VisitDetail>

    suspend fun createVisit(profileId: String, draft: VisitDraft): Result<VisitDetail>

    suspend fun updatePreparation(
        profileId: String,
        visitId: String,
        baseRevision: Long,
        update: VisitPreparationUpdate,
    ): Result<VisitDetail>

    suspend fun recordVisitOutcome(
        profileId: String,
        visitId: String,
        baseRevision: Long,
        update: VisitPostRecordUpdate,
    ): Result<VisitDetail>

    suspend fun attachReportDocument(
        profileId: String,
        visitId: String,
        docRef: DocumentRevisionRef,
    ): Result<VisitDetail>
}
