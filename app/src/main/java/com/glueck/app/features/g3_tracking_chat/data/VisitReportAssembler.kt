package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.RenderedPdfReport
import com.glueck.app.core.contracts.ShortReportLine
import com.glueck.app.core.contracts.ShortReportPurpose
import com.glueck.app.core.contracts.ShortReportRenderer
import com.glueck.app.core.contracts.ShortReportRequest
import com.glueck.app.core.contracts.ShortReportSection
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineDispatcher

internal enum class ScopeLoadStatus {
    LOADED,
    EMPTY,
    DENIED,
    AWAITING_DEPENDENCY,
    UNAVAILABLE,
}

internal data class ScopedReportItem(
    val itemId: String,
    val scope: VisitDataScope,
    val label: String,
    val value: String,
    val sourceNote: String?,
    val excluded: Boolean,
)

internal data class VisitScopeState(
    val scope: VisitDataScope,
    val selected: Boolean,
    val status: ScopeLoadStatus,
    val items: List<ScopedReportItem>,
)

internal data class VisitReportBundle(
    val visit: VisitDetail,
    val fromEpochMillis: Long,
    val untilEpochMillis: Long,
    val profileSummary: Profile?,
    val scopeStates: List<VisitScopeState>,
    val healthTimelineEntries: List<HealthTimelineEntry>,
    val savedDocuments: List<MedicalDocument>,
    val canExportPdf: Boolean,
) {
    val includedScopes: Set<VisitDataScope>
        get() = scopeStates
            .filter { it.selected && (it.status == ScopeLoadStatus.LOADED || it.status == ScopeLoadStatus.EMPTY) }
            .map { it.scope }
            .toSet()

    val includedItems: List<ScopedReportItem>
        get() = scopeStates
            .filter { it.selected && it.status == ScopeLoadStatus.LOADED }
            .flatMap { it.items }
            .filterNot { it.excluded }
}

internal data class ExportedVisitPdfResult(
    val document: MedicalDocument,
    val report: RenderedPdfReport,
    val updatedVisit: VisitDetail,
)

@Singleton
internal class VisitReportAssembler @Inject constructor(
    private val authRepository: AuthRepository,
    private val accessChecker: AccessChecker,
    private val profileRepository: ProfileRepository,
    private val medicationProvider: MedicationSummaryProvider,
    private val healthTimelineQuery: HealthTimelineQuery,
    private val careHandoffProvider: CareHandoffSummaryProvider,
    private val documentRepository: DocumentRepository,
    private val timelineAdapter: TimelineAdapter,
    private val shortReportRenderer: ShortReportRenderer,
    private val visitRepository: VisitRepository,
    @G3IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun buildBundle(
        profileId: String,
        visit: VisitDetail,
        periodDays: Int,
        selectedScopes: Set<VisitDataScope>,
        selectedHealthGroups: Set<VisitGroup>,
        excludedItemIds: Set<String>,
    ): Result<VisitReportBundle> = g3Result {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        if (profileId.isBlank()) throw ContractError.Conflict(message = "Blank profile ID")
        if (session.activeProfileId != profileId) throw ContractError.Forbidden()

        accessChecker.checkAccess(session.uid, profileId, CareScope.VISITS_REPORTS, CareAction.READ).getOrThrow()

        val until = (visit.scheduledAtEpochMillis / DAY_MILLIS + 1) * DAY_MILLIS
        val from = until - periodDays * DAY_MILLIS
        val canExport = accessChecker.checkAccess(
            session.uid, profileId, CareScope.VISITS_REPORTS, CareAction.EXPORT_REPORT,
        ).isSuccess

        var loadedProfile: Profile? = null
        val scopeStates = mutableListOf<VisitScopeState>()
        var timelineEntries: List<HealthTimelineEntry> = emptyList()

        // 1. PROFILE_CORE (C01 profile & declared health history — never PrivateNote)
        if (VisitDataScope.PROFILE_CORE in selectedScopes) {
            val perm = accessChecker.checkAccess(session.uid, profileId, CareScope.PROFILE_CORE, CareAction.READ)
            if (perm.isFailure) {
                scopeStates += VisitScopeState(VisitDataScope.PROFILE_CORE, selected = true, status = ScopeLoadStatus.DENIED, items = emptyList())
            } else {
                val prof = profileRepository.profile(profileId).getOrNull()
                loadedProfile = prof
                val history = profileRepository.healthHistory(profileId).getOrNull().orEmpty().filter { it.draft.isActive }
                val items = buildProfileItems(prof, history, excludedItemIds)
                val status = if (items.isEmpty()) ScopeLoadStatus.EMPTY else ScopeLoadStatus.LOADED
                scopeStates += VisitScopeState(VisitDataScope.PROFILE_CORE, selected = true, status = status, items = items)
            }
        } else {
            scopeStates += VisitScopeState(VisitDataScope.PROFILE_CORE, selected = false, status = ScopeLoadStatus.EMPTY, items = emptyList())
        }

        // 2. MEDICATION (C04/G2 current active medications)
        if (VisitDataScope.MEDICATION in selectedScopes) {
            val perm = accessChecker.checkAccess(session.uid, profileId, CareScope.MEDICATION, CareAction.READ)
            if (perm.isFailure) {
                scopeStates += VisitScopeState(VisitDataScope.MEDICATION, selected = true, status = ScopeLoadStatus.DENIED, items = emptyList())
            } else {
                val meds = medicationProvider.currentMedications(profileId).getOrNull()
                val items = meds?.items.orEmpty().map { med ->
                    val strength = med.product.strengthText?.let { " $it" }.orEmpty()
                    val dose = med.doseText ?: "Chưa ghi hướng dẫn liều"
                    val id = "med:${med.medicationId}"
                    ScopedReportItem(
                        itemId = id,
                        scope = VisitDataScope.MEDICATION,
                        label = "${med.product.displayName}$strength".trim(),
                        value = dose,
                        sourceNote = "G2 · ${med.source.kind.name}",
                        excluded = id in excludedItemIds,
                    )
                }
                val status = if (meds == null) ScopeLoadStatus.UNAVAILABLE else if (items.isEmpty()) ScopeLoadStatus.EMPTY else ScopeLoadStatus.LOADED
                scopeStates += VisitScopeState(VisitDataScope.MEDICATION, selected = true, status = status, items = items)
            }
        } else {
            scopeStates += VisitScopeState(VisitDataScope.MEDICATION, selected = false, status = ScopeLoadStatus.EMPTY, items = emptyList())
        }

        // 3. HEALTH_TRACKING (C07 health timeline entries)
        if (VisitDataScope.HEALTH_TRACKING in selectedScopes) {
            val perm = accessChecker.checkAccess(session.uid, profileId, CareScope.HEALTH_TRACKING, CareAction.READ)
            if (perm.isFailure) {
                scopeStates += VisitScopeState(VisitDataScope.HEALTH_TRACKING, selected = true, status = ScopeLoadStatus.DENIED, items = emptyList())
            } else {
                val snapshot = healthTimelineQuery.healthTimeline(profileId, from, until).getOrNull()
                val preview = snapshot?.previewEntries(profileId, from, until, selectedHealthGroups).orEmpty()
                timelineEntries = preview
                val items = preview.map { entry ->
                    val id = "log:${entry.source.sourceId}"
                    val unitText = entry.unit?.let { " $it" }.orEmpty()
                    ScopedReportItem(
                        itemId = id,
                        scope = VisitDataScope.HEALTH_TRACKING,
                        label = entry.label,
                        value = "${entry.recordedValue}$unitText",
                        sourceNote = "C07 · ${formatUtcDate(entry.occurredAtEpochMillis)}",
                        excluded = id in excludedItemIds,
                    )
                }
                val status = if (snapshot == null) ScopeLoadStatus.UNAVAILABLE else if (items.isEmpty()) ScopeLoadStatus.EMPTY else ScopeLoadStatus.LOADED
                scopeStates += VisitScopeState(VisitDataScope.HEALTH_TRACKING, selected = true, status = status, items = items)
            }
        } else {
            scopeStates += VisitScopeState(VisitDataScope.HEALTH_TRACKING, selected = false, status = ScopeLoadStatus.EMPTY, items = emptyList())
        }

        // 4. CARE_TASKS_HANDOFF (C09 care tasks & append-only handoffs from #78)
        if (VisitDataScope.CARE_TASKS_HANDOFF in selectedScopes) {
            val perm = accessChecker.checkAccess(session.uid, profileId, CareScope.CARE_TASKS_HANDOFF, CareAction.READ)
            if (perm.isFailure) {
                scopeStates += VisitScopeState(VisitDataScope.CARE_TASKS_HANDOFF, selected = true, status = ScopeLoadStatus.DENIED, items = emptyList())
            } else {
                val careResult = careHandoffProvider.listCareSummaries(profileId)
                val careList = careResult.getOrNull()
                val items = careList.orEmpty().map { care ->
                    ScopedReportItem(
                        itemId = care.itemId,
                        scope = VisitDataScope.CARE_TASKS_HANDOFF,
                        label = care.label,
                        value = care.value,
                        sourceNote = care.sourceNote,
                        excluded = care.itemId in excludedItemIds,
                    )
                }
                val status = if (careList == null) ScopeLoadStatus.UNAVAILABLE else if (items.isEmpty()) ScopeLoadStatus.EMPTY else ScopeLoadStatus.LOADED
                scopeStates += VisitScopeState(VisitDataScope.CARE_TASKS_HANDOFF, selected = true, status = status, items = items)
            }
        } else {
            scopeStates += VisitScopeState(VisitDataScope.CARE_TASKS_HANDOFF, selected = false, status = ScopeLoadStatus.EMPTY, items = emptyList())
        }

        // Existing saved PDF & visit note documents linked to this visit
        val savedDocs = documentRepository.documents(
            DocumentQuery(
                targetId = profileId,
                types = setOf(DocumentType.VISIT_REPORT_PDF, DocumentType.VISIT_NOTE),
                linkedTo = SourceRef(SourceType.VISIT, visit.visitId),
            ),
        ).getOrElse { emptyList() }
            .sortedByDescending { it.recordedAtEpochMillis }

        VisitReportBundle(
            visit = visit,
            fromEpochMillis = from,
            untilEpochMillis = until,
            profileSummary = loadedProfile,
            scopeStates = scopeStates,
            healthTimelineEntries = timelineEntries,
            savedDocuments = savedDocs,
            canExportPdf = canExport,
        )
    }

    fun toShortReportRequest(bundle: VisitReportBundle, generatedAtEpochMillis: Long): ShortReportRequest {
        val visit = bundle.visit
        val sections = mutableListOf<ShortReportSection>()

        // Always include visit header/preparation/questions under VISITS_REPORTS scope
        val visitLines = buildList {
            add(ShortReportLine("Lần khám", visit.title, "C06 · ${visit.visitId}"))
            add(ShortReportLine("Ngày hẹn", formatUtcDate(visit.scheduledAtEpochMillis)))
            visit.companionName?.let { add(ShortReportLine("Người đi cùng", it)) }
            add(
                ShortReportLine(
                    "Khoảng dữ liệu",
                    "${formatUtcDate(bundle.fromEpochMillis)} đến ${formatUtcDate(bundle.untilEpochMillis - DAY_MILLIS)}",
                ),
            )
            val checkedItems = visit.checklist.filter { it.checked }.map { it.label }
            if (checkedItems.isNotEmpty()) {
                add(ShortReportLine("Đã chuẩn bị", checkedItems.joinToString("; ")))
            }
            visit.questions.forEachIndexed { index, q ->
                add(ShortReportLine("Câu hỏi ${index + 1}", q))
            }
            visit.postVisitSummary?.takeIf { it.isNotBlank() }?.let {
                add(ShortReportLine("Ghi nhận sau khám", it))
            }
        }
        sections += ShortReportSection(
            heading = "1. Thông tin lần khám & Chuẩn bị",
            lines = visitLines,
            scope = CareScope.VISITS_REPORTS,
        )

        // Add ONLY authorized, selected, and non-excluded scopes
        bundle.scopeStates.filter { it.selected && it.status in setOf(ScopeLoadStatus.LOADED, ScopeLoadStatus.EMPTY) }
            .forEach { scopeState ->
                val activeItems = scopeState.items.filterNot { it.excluded }
                val heading = when (scopeState.scope) {
                    VisitDataScope.PROFILE_CORE -> "2. Hồ sơ & Tiền sử khai báo (C01)"
                    VisitDataScope.MEDICATION -> "3. Thuốc đang sử dụng (C04/G2)"
                    VisitDataScope.HEALTH_TRACKING -> "4. Nhật ký chỉ số sức khỏe (C07)"
                    VisitDataScope.CARE_TASKS_HANDOFF -> "5. Bàn giao chăm sóc (C09)"
                }
                sections += ShortReportSection(
                    heading = heading,
                    lines = activeItems.map { ShortReportLine(it.label, it.value, it.sourceNote) },
                    scope = scopeState.scope.careScope,
                    emptyPlaceholder = "Không có dữ liệu hoặc mục đã được người dùng bỏ chọn.",
                )
            }

        val subtitle = bundle.profileSummary?.let { p ->
            val birth = p.birthYear?.let { " (Năm sinh: $it)" }.orEmpty()
            "Hồ sơ: ${p.displayName}$birth"
        } ?: "Hồ sơ: ${visit.profileId}"

        val sourceRefs = buildList {
            add("C06:${visit.visitId}:rev${visit.revision}")
            bundle.includedScopes.forEach { add("Scope:${it.careScope.name}") }
            add("C16:PrivateNote=EXCLUDED")
        }

        return ShortReportRequest(
            profileId = visit.profileId,
            purpose = ShortReportPurpose.VISIT_SUMMARY,
            title = "Báo cáo chuẩn bị khám · ${visit.title}",
            subtitle = subtitle,
            generatedAtEpochMillis = generatedAtEpochMillis,
            reviewedAtEpochMillis = visit.recordedAtEpochMillis,
            isStaleSource = false,
            disclaimerText = "Chỉ chứa dữ liệu thuộc phạm vi đã chọn; Ghi chú riêng (C16) được loại trừ hoàn toàn.",
            sections = sections,
            sourceRefs = sourceRefs,
        )
    }

    suspend fun exportAndSavePdf(
        bundle: VisitReportBundle,
        generatedAtEpochMillis: Long = System.currentTimeMillis(),
    ): Result<ExportedVisitPdfResult> = g3Result {
        val request = toShortReportRequest(bundle, generatedAtEpochMillis)
        val rendered = shortReportRenderer.renderCompactPdf(request).getOrThrow()

        val safeVisit = bundle.visit.visitId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val docId = "c06-visit-$safeVisit-${generatedAtEpochMillis / 1000L}".take(100)
        val title = "Báo cáo khám ${bundle.visit.title} (${formatUtcDate(generatedAtEpochMillis)})"

        val savedDoc = documentRepository.addDocument(
            NewDocument(
                documentId = docId,
                targetId = bundle.visit.profileId,
                scope = CareScope.VISITS_REPORTS,
                type = DocumentType.VISIT_REPORT_PDF,
                title = title,
                mimeType = "application/pdf",
            ),
        ) { ByteArrayInputStream(rendered.pdfBytes) }.getOrThrow()

        val visitSource = SourceRef(SourceType.VISIT, bundle.visit.visitId)
        val linkedDoc = documentRepository.link(savedDoc.documentId, visitSource).getOrElse { savedDoc }
        val updatedVisit = visitRepository.attachReportDocument(
            bundle.visit.profileId,
            bundle.visit.visitId,
            DocumentRevisionRef(linkedDoc.documentId, linkedDoc.revision),
        ).getOrElse { bundle.visit }

        // Best-effort timeline event (FAKE has TimelineAdapter; live modes return NotFound which we ignore safely)
        timelineAdapter.publish(
            TimelineEvent(
                targetId = bundle.visit.profileId,
                scope = CareScope.VISITS_REPORTS,
                source = visitSource,
                sourceRevision = updatedVisit.revision,
                timestampUtcEpochMillis = generatedAtEpochMillis,
                summary = "Xuất báo cáo PDF lần khám: ${bundle.visit.title}",
            ),
        )

        ExportedVisitPdfResult(linkedDoc, rendered, updatedVisit)
    }

    suspend fun readSavedDocumentBytes(documentId: String, revision: Long?): Result<ByteArray> =
        g3Result {
            withContext(ioDispatcher) {
                documentRepository.openContent(documentId, revision).getOrThrow().use { it.readBytes() }
            }
        }

    private fun buildProfileItems(
        profile: Profile?,
        history: List<HealthHistoryEntry>,
        excludedItemIds: Set<String>,
    ): List<ScopedReportItem> {
        val items = mutableListOf<ScopedReportItem>()
        if (profile != null) {
            val id = "profile:${profile.profileId}"
            val birth = profile.birthYear?.let { " · Năm sinh $it" }.orEmpty()
            items += ScopedReportItem(
                itemId = id,
                scope = VisitDataScope.PROFILE_CORE,
                label = "Họ tên hồ sơ",
                value = "${profile.displayName}$birth",
                sourceNote = "C01 · rev ${profile.revision}",
                excluded = id in excludedItemIds,
            )
        }
        history.forEach { entry ->
            val id = "history:${entry.draft.entryId}"
            items += ScopedReportItem(
                itemId = id,
                scope = VisitDataScope.PROFILE_CORE,
                label = entry.draft.kind.name,
                value = entry.draft.text,
                sourceNote = "C01 · ${entry.draft.sourceKind.name}",
                excluded = id in excludedItemIds,
            )
        }
        return items
    }

    private fun formatUtcDate(epochMillis: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(epochMillis))
}
