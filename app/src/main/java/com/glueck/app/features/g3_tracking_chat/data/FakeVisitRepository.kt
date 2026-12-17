package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.VisitSummary
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
internal class FakeVisitRepository internal constructor(
    private val authRepository: AuthRepository,
    private val accessChecker: AccessChecker,
    private val clock: () -> Long,
) : VisitRepository {

    @Inject
    constructor(
        authRepository: AuthRepository,
        accessChecker: AccessChecker,
    ) : this(authRepository, accessChecker, System::currentTimeMillis)

    private val mutex = Mutex()
    private val visitsByProfile = linkedMapOf<String, LinkedHashMap<String, VisitDetail>>()

    init {
        seedDemoVisits(clock())
    }

    override suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary> =
        getVisit(profileId, visitId).map { it.toSummary() }

    override suspend fun listVisits(profileId: String): Result<List<VisitDetail>> =
        guarded(profileId, CareAction.READ) {
            visitsByProfile[profileId]?.values
                ?.sortedByDescending { it.scheduledAtEpochMillis }
                .orEmpty()
        }

    override suspend fun getVisit(profileId: String, visitId: String): Result<VisitDetail> =
        guarded(profileId, CareAction.READ) {
            if (visitId.isBlank()) throw ContractError.Conflict(message = "Blank visit ID")
            visitsByProfile[profileId]?.get(visitId)
                ?: throw ContractError.NotFound("Visit not found on this profile")
        }

    override suspend fun createVisit(profileId: String, draft: VisitDraft): Result<VisitDetail> =
        guarded(profileId, CareAction.WRITE) {
            if (draft.visitId.isBlank() || draft.title.isBlank()) {
                throw ContractError.Conflict(message = "Visit ID and title are required")
            }
            val map = visitsByProfile.getOrPut(profileId) { linkedMapOf() }
            val existing = map[draft.visitId]
            if (existing != null) {
                if (existing.title == draft.title.trim() && existing.scheduledAtEpochMillis == draft.scheduledAtEpochMillis) {
                    return@guarded existing
                }
                throw ContractError.Conflict(existing.revision, "Visit already exists with different content")
            }
            val now = clock()
            val created = VisitDetail(
                profileId = profileId,
                visitId = draft.visitId.trim(),
                title = draft.title.trim(),
                companionName = draft.companionName?.trim()?.takeIf { it.isNotEmpty() },
                scheduledAtEpochMillis = draft.scheduledAtEpochMillis,
                recordedAtEpochMillis = now,
                status = VisitStatus.PLANNED,
                revision = 1L,
                checklist = draft.checklist,
                questions = draft.questions.filter { it.isNotBlank() },
            )
            map[created.visitId] = created
            created
        }

    override suspend fun updatePreparation(
        profileId: String,
        visitId: String,
        baseRevision: Long,
        update: VisitPreparationUpdate,
    ): Result<VisitDetail> = guarded(profileId, CareAction.WRITE) {
        if (visitId.isBlank() || update.title.isBlank()) {
            throw ContractError.Conflict(message = "Blank visit preparation input")
        }
        val map = visitsByProfile[profileId] ?: throw ContractError.NotFound("Visit not found")
        val existing = map[visitId] ?: throw ContractError.NotFound("Visit not found")
        if (existing.revision != baseRevision) {
            throw ContractError.Conflict(existing.revision, "Visit revision mismatch")
        }
        val updated = existing.copy(
            title = update.title.trim(),
            companionName = update.companionName?.trim()?.takeIf { it.isNotEmpty() },
            scheduledAtEpochMillis = update.scheduledAtEpochMillis,
            recordedAtEpochMillis = clock(),
            status = update.status,
            revision = existing.revision + 1L,
            checklist = update.checklist,
            questions = update.questions.filter { it.isNotBlank() },
        )
        map[visitId] = updated
        updated
    }

    override suspend fun recordVisitOutcome(
        profileId: String,
        visitId: String,
        baseRevision: Long,
        update: VisitPostRecordUpdate,
    ): Result<VisitDetail> = guarded(profileId, CareAction.WRITE) {
        if (visitId.isBlank() || update.postVisitSummary.isBlank()) {
            throw ContractError.Conflict(message = "Visit outcome summary is required")
        }
        val map = visitsByProfile[profileId] ?: throw ContractError.NotFound("Visit not found")
        val existing = map[visitId] ?: throw ContractError.NotFound("Visit not found")
        if (existing.revision != baseRevision) {
            throw ContractError.Conflict(existing.revision, "Visit revision mismatch")
        }
        val updatedNotes = if (update.linkedNoteDocRef != null && update.linkedNoteDocRef !in existing.linkedNoteDocIds) {
            existing.linkedNoteDocIds + update.linkedNoteDocRef
        } else {
            existing.linkedNoteDocIds
        }
        val updated = existing.copy(
            recordedAtEpochMillis = clock(),
            status = VisitStatus.COMPLETED,
            revision = existing.revision + 1L,
            postVisitSummary = update.postVisitSummary.trim(),
            prescriptionChanged = update.prescriptionChanged,
            linkedNoteDocIds = updatedNotes,
        )
        map[visitId] = updated
        updated
    }

    override suspend fun attachReportDocument(
        profileId: String,
        visitId: String,
        docRef: DocumentRevisionRef,
    ): Result<VisitDetail> = guarded(profileId, CareAction.WRITE) {
        val map = visitsByProfile[profileId] ?: throw ContractError.NotFound("Visit not found")
        val existing = map[visitId] ?: throw ContractError.NotFound("Visit not found")
        if (docRef in existing.savedReportDocIds) return@guarded existing
        val updated = existing.copy(
            recordedAtEpochMillis = clock(),
            revision = existing.revision + 1L,
            savedReportDocIds = existing.savedReportDocIds + docRef,
        )
        map[visitId] = updated
        updated
    }

    private suspend fun <T> guarded(
        profileId: String,
        action: CareAction,
        block: () -> T,
    ): Result<T> = g3Result {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        if (profileId.isBlank()) throw ContractError.Conflict(message = "Blank profile ID")
        if (session.activeProfileId != profileId) throw ContractError.Forbidden()

        accessChecker.checkAccess(session.uid, profileId, CareScope.VISITS_REPORTS, action).getOrThrow()

        val current = authRepository.currentSession.value
        if (!current.isSignedIn || current.uid.isBlank()) throw ContractError.Unauthenticated()
        if (current.uid != session.uid || current.activeProfileId != profileId) {
            throw ContractError.Forbidden()
        }
        mutex.withLock { block() }
    }

    private fun seedDemoVisits(now: Long) {
        val tomorrowAt1530 = java.util.Calendar.getInstance().apply {
            timeInMillis = now + DAY_MILLIS
            set(java.util.Calendar.HOUR_OF_DAY, 15)
            set(java.util.Calendar.MINUTE, 30)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val demoVisits = linkedMapOf(
            "visit-01" to VisitDetail(
                profileId = G3_DEMO_PROFILE,
                visitId = "visit-01",
                title = "Tái khám định kỳ (mẫu)",
                companionName = "Chị Mai (Con gái)",
                scheduledAtEpochMillis = tomorrowAt1530,
                recordedAtEpochMillis = now,
                status = VisitStatus.PLANNED,
                revision = 1L,
                checklist = listOf(
                    VisitChecklistItem("chk-01", "Mang theo sổ theo dõi huyết áp & cân nặng 14 ngày", checked = true),
                    VisitChecklistItem("chk-02", "Mang vỏ hộp thuốc đang dùng và giấy hẹn tái khám", checked = false),
                    VisitChecklistItem("chk-03", "Nhịn ăn sáng nếu làm xét nghiệm đường huyết", checked = false),
                ),
                questions = listOf(
                    "Có cần điều chỉnh giờ uống thuốc buổi tối nếu hay quên lúc 20:00 không?",
                    "Mức vận động đi bộ 25 phút/ngày hiện tại có phù hợp không?",
                ),
                linkedNoteDocIds = listOf(DocumentRevisionRef("doc-demo-002", 1L)),
            ),
            "visit-02" to VisitDetail(
                profileId = G3_DEMO_PROFILE,
                visitId = "visit-02",
                title = "Khám nội tổng quát tháng trước (mẫu)",
                companionName = "Anh Hùng (Con trai)",
                scheduledAtEpochMillis = now - 21 * DAY_MILLIS,
                recordedAtEpochMillis = now - 21 * DAY_MILLIS,
                status = VisitStatus.COMPLETED,
                revision = 2L,
                checklist = listOf(
                    VisitChecklistItem("chk-21", "Kết quả xét nghiệm máu quý trước", checked = true),
                ),
                questions = listOf("Theo dõi cân nặng định kỳ mỗi tuần 1 lần."),
                postVisitSummary = "Bác sĩ ghi nhận huyết áp ổn định, dặn tiếp tục theo dõi cân nặng và đối chiếu đơn thuốc mới.",
                prescriptionChanged = true,
                linkedNoteDocIds = listOf(DocumentRevisionRef("doc-demo-002", 1L)),
            ),
        )
        visitsByProfile[G3_DEMO_PROFILE] = demoVisits
    }
}
