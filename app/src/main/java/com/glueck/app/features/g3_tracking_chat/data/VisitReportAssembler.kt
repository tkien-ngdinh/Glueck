package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ActiveMedication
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
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.MedicationSnapshot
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
import com.glueck.app.core.contracts.VaccinationDoseSnapshot
import com.glueck.app.core.contracts.VaccinationScheduleQuery
import java.util.UUID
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

internal data class VisitSourceSnapshot(
    val visitRevision: Long,
    val profileFingerprint: String? = null,
    val medicationFingerprint: String? = null,
    val healthTimelineFingerprint: String? = null,
    val careHandoffFingerprint: String? = null,
    val vaccinationFingerprint: String? = null,
)

internal class VisitPdfLinkFailedException(
    val document: MedicalDocument,
    val report: RenderedPdfReport,
    override val cause: Throwable,
) : Exception(cause.message ?: "Saved PDF to C01 (${document.documentId}) but failed to link or attach to visit", cause)

internal class UnavailableScopesException(
    val unavailableScopes: List<VisitDataScope>,
) : Exception("Unavailable scopes: ${unavailableScopes.joinToString { it.name }}")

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
    val profileLoadFailed: Boolean = false,
    val selectedHealthGroups: Set<VisitGroup> = VisitGroup.entries.toSet(),
    val scopeStates: List<VisitScopeState>,
    val healthTimelineEntries: List<HealthTimelineEntry>,
    val savedDocuments: List<MedicalDocument>,
    val canExportPdf: Boolean,
    val sourceSnapshot: VisitSourceSnapshot = VisitSourceSnapshot(visit.revision),
) {
    val includedScopes: Set<VisitDataScope>
        get() = scopeStates
            .filter { it.selected && (it.status == ScopeLoadStatus.LOADED || it.status == ScopeLoadStatus.EMPTY) }
            .map { it.scope }
            .toSet()

    val unavailableScopes: List<VisitDataScope>
        get() = scopeStates
            .filter { it.selected && it.status == ScopeLoadStatus.UNAVAILABLE }
            .map { it.scope }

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
    private val vaccinationQuery: VaccinationScheduleQuery,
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
        if (periodDays !in ALLOWED_PERIOD_DAYS) {
            throw ContractError.Conflict(message = "Unsupported periodDays: $periodDays (allowed: 7, 14, 30)")
        }

        accessChecker.checkAccess(session.uid, profileId, CareScope.VISITS_REPORTS, CareAction.READ).getOrThrow()

        val until = (visit.scheduledAtEpochMillis / DAY_MILLIS + 1) * DAY_MILLIS
        val from = until - periodDays * DAY_MILLIS
        val canExport = accessChecker.checkAccess(
            session.uid, profileId, CareScope.VISITS_REPORTS, CareAction.EXPORT_REPORT,
        ).isSuccess

        var loadedProfile: Profile? = null
        var profileLoadFailed = false
        var profileFingerprint: String? = null
        var medFingerprint: String? = null
        var healthFingerprint: String? = null
        var careFingerprint: String? = null
        var vaccinationFingerprint: String? = null
        val scopeStates = mutableListOf<VisitScopeState>()
        var timelineEntries: List<HealthTimelineEntry> = emptyList()

        // 1. PROFILE_CORE (C01 profile & declared health history — never PrivateNote)
        if (VisitDataScope.PROFILE_CORE in selectedScopes) {
            val perm = accessChecker.checkAccess(session.uid, profileId, CareScope.PROFILE_CORE, CareAction.READ)
            if (perm.isFailure) {
                scopeStates += VisitScopeState(VisitDataScope.PROFILE_CORE, selected = true, status = ScopeLoadStatus.DENIED, items = emptyList())
            } else {
                val profResult = profileRepository.profile(profileId)
                val historyResult = profileRepository.healthHistory(profileId)
                val prof = profResult.getOrNull()
                val historyList = historyResult.getOrNull()
                loadedProfile = prof
                profileLoadFailed = profResult.isFailure
                val activeHistory = historyList.orEmpty().filter { it.draft.isActive }
                if (profResult.isSuccess && historyResult.isSuccess && prof != null) {
                    profileFingerprint = computeProfileFingerprint(prof, activeHistory)
                }
                val items = buildProfileItems(prof, activeHistory, excludedItemIds)
                val status = when {
                    profResult.isFailure || historyResult.isFailure -> ScopeLoadStatus.UNAVAILABLE
                    items.isEmpty() -> ScopeLoadStatus.EMPTY
                    else -> ScopeLoadStatus.LOADED
                }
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
                val medsResult = medicationProvider.currentMedications(profileId)
                val meds = medsResult.getOrNull()
                medFingerprint = meds?.let(::computeMedicationFingerprint)
                val items = meds?.items.orEmpty().map { med ->
                    val strength = med.product.strengthText?.let { " $it" }.orEmpty()
                    val isEnglish = java.util.Locale.getDefault().language.equals("en", ignoreCase = true)
                    val dose = med.doseText ?: if (isEnglish) "Dose instructions not recorded" else "Chưa ghi hướng dẫn liều"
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
                val status = when {
                    medsResult.isFailure || meds == null -> ScopeLoadStatus.UNAVAILABLE
                    items.isEmpty() -> ScopeLoadStatus.EMPTY
                    else -> ScopeLoadStatus.LOADED
                }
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
                val snapshotResult = healthTimelineQuery.healthTimeline(profileId, from, until)
                val snapshot = snapshotResult.getOrNull()
                val preview = snapshot?.previewEntries(profileId, from, until, selectedHealthGroups).orEmpty()
                healthFingerprint = snapshot?.let { computeHealthFingerprint(it, preview) }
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
                val status = when {
                    snapshotResult.isFailure || snapshot == null -> ScopeLoadStatus.UNAVAILABLE
                    items.isEmpty() -> ScopeLoadStatus.EMPTY
                    else -> ScopeLoadStatus.LOADED
                }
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
                careFingerprint = careList?.let(::computeCareHandoffFingerprint)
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
                val status = when {
                    careResult.isFailure || careList == null -> ScopeLoadStatus.UNAVAILABLE
                    items.isEmpty() -> ScopeLoadStatus.EMPTY
                    else -> ScopeLoadStatus.LOADED
                }
                scopeStates += VisitScopeState(VisitDataScope.CARE_TASKS_HANDOFF, selected = true, status = status, items = items)
            }
        } else {
            scopeStates += VisitScopeState(VisitDataScope.CARE_TASKS_HANDOFF, selected = false, status = ScopeLoadStatus.EMPTY, items = emptyList())
        }

        // 5. VACCINATION (C21 doses via VaccinationScheduleQuery)
        if (VisitDataScope.VACCINATION in selectedScopes) {
            val perm = accessChecker.checkAccess(session.uid, profileId, CareScope.VACCINATION, CareAction.READ)
            if (perm.isFailure) {
                scopeStates += VisitScopeState(VisitDataScope.VACCINATION, selected = true, status = ScopeLoadStatus.DENIED, items = emptyList())
            } else {
                val vacResult = vaccinationQuery.doses(profileId)
                val vacSnapshot = vacResult.getOrNull()
                vaccinationFingerprint = vacSnapshot?.let(::computeVaccinationFingerprint)
                val isEnglish = java.util.Locale.getDefault().language.equals("en", ignoreCase = true)
                val items = vacSnapshot?.items.orEmpty()
                    .filter { dose ->
                        val ts = dose.atEpochMillis
                        ts == null || ts in from..until
                    }
                    .map { dose ->
                        val id = "vac:${dose.doseId}"
                        val dayPart = dose.atEpochMillis?.let(::formatUtcDate)
                            ?: if (isEnglish) "Date TBD" else "Chưa chốt ngày"
                        val dupPart = if (dose.duplicateReviewPending) {
                            if (isEnglish) " · Duplicate review pending" else " · Chờ rà trùng"
                        } else ""
                        val certPart = if (dose.hasCertificate) {
                            if (isEnglish) " · Certificate attached" else " · Có chứng từ"
                        } else ""
                        ScopedReportItem(
                            itemId = id,
                            scope = VisitDataScope.VACCINATION,
                            label = dose.name,
                            value = "${dose.status.name} · $dayPart$dupPart$certPart",
                            sourceNote = "C21 · ${dose.lotText ?: dose.doseId}",
                            excluded = id in excludedItemIds,
                        )
                    }
                val status = when {
                    vacResult.isFailure || vacSnapshot == null -> ScopeLoadStatus.UNAVAILABLE
                    items.isEmpty() -> ScopeLoadStatus.EMPTY
                    else -> ScopeLoadStatus.LOADED
                }
                scopeStates += VisitScopeState(VisitDataScope.VACCINATION, selected = true, status = status, items = items)
            }
        } else {
            scopeStates += VisitScopeState(VisitDataScope.VACCINATION, selected = false, status = ScopeLoadStatus.EMPTY, items = emptyList())
        }

        // Existing saved PDF & visit note documents linked to this visit (fail loudly on real repo error)
        val savedDocs = documentRepository.documents(
            DocumentQuery(
                targetId = profileId,
                types = setOf(DocumentType.VISIT_REPORT_PDF, DocumentType.VISIT_NOTE),
                linkedTo = SourceRef(SourceType.VISIT, visit.visitId),
            ),
        ).getOrThrow()
            .sortedByDescending { it.recordedAtEpochMillis }

        VisitReportBundle(
            visit = visit,
            fromEpochMillis = from,
            untilEpochMillis = until,
            profileSummary = loadedProfile,
            profileLoadFailed = profileLoadFailed,
            selectedHealthGroups = selectedHealthGroups,
            scopeStates = scopeStates,
            healthTimelineEntries = timelineEntries,
            savedDocuments = savedDocs,
            canExportPdf = canExport,
            sourceSnapshot = VisitSourceSnapshot(
                visitRevision = visit.revision,
                profileFingerprint = profileFingerprint,
                medicationFingerprint = medFingerprint,
                healthTimelineFingerprint = healthFingerprint,
                careHandoffFingerprint = careFingerprint,
                vaccinationFingerprint = vaccinationFingerprint,
            ),
        )
    }

    fun toShortReportRequest(bundle: VisitReportBundle, generatedAtEpochMillis: Long): ShortReportRequest {
        val visit = bundle.visit
        val sections = mutableListOf<ShortReportSection>()

        val isEnglish = java.util.Locale.getDefault().language.equals("en", ignoreCase = true)

        // Always include visit header/preparation/questions under VISITS_REPORTS scope
        val visitLines = buildList {
            add(ShortReportLine(if (isEnglish) "Visit" else "Lần khám", visit.title, "C06 · ${visit.visitId}", CareScope.VISITS_REPORTS))
            add(ShortReportLine(if (isEnglish) "Date" else "Ngày hẹn", formatUtcDate(visit.scheduledAtEpochMillis), sourceScope = CareScope.VISITS_REPORTS))
            visit.companionName?.let {
                add(ShortReportLine(if (isEnglish) "Companion" else "Người đi cùng", it, sourceScope = CareScope.VISITS_REPORTS))
            }
            add(
                ShortReportLine(
                    if (isEnglish) "Data range" else "Khoảng dữ liệu",
                    if (isEnglish) {
                        "${formatUtcDate(bundle.fromEpochMillis)} to ${formatUtcDate(bundle.untilEpochMillis - DAY_MILLIS)}"
                    } else {
                        "${formatUtcDate(bundle.fromEpochMillis)} đến ${formatUtcDate(bundle.untilEpochMillis - DAY_MILLIS)}"
                    },
                    sourceScope = CareScope.VISITS_REPORTS,
                ),
            )
            val checkedItems = visit.checklist.filter { it.checked }.map { it.label }
            val pendingItems = visit.checklist.filterNot { it.checked }.map { it.label }
            if (checkedItems.isNotEmpty()) {
                add(ShortReportLine(if (isEnglish) "Prepared" else "Đã chuẩn bị", checkedItems.joinToString("; "), sourceScope = CareScope.VISITS_REPORTS))
            }
            if (pendingItems.isNotEmpty()) {
                add(ShortReportLine(if (isEnglish) "Pending" else "Cần hoàn tất (chưa xong)", pendingItems.joinToString("; "), sourceScope = CareScope.VISITS_REPORTS))
            }
            visit.questions.forEachIndexed { index, q ->
                add(ShortReportLine(if (isEnglish) "Question ${index + 1}" else "Câu hỏi ${index + 1}", q, sourceScope = CareScope.VISITS_REPORTS))
            }
            visit.postVisitSummary?.takeIf { it.isNotBlank() }?.let {
                add(ShortReportLine(if (isEnglish) "Post-visit note" else "Ghi nhận sau khám", it, sourceScope = CareScope.VISITS_REPORTS))
            }
        }
        sections += ShortReportSection(
            heading = if (isEnglish) "1. Visit Details & Preparation" else "1. Thông tin lần khám & Chuẩn bị",
            lines = visitLines,
            scope = CareScope.VISITS_REPORTS,
        )

        // Add ONLY authorized, selected, and non-excluded scopes
        bundle.scopeStates.filter { it.selected && it.status in setOf(ScopeLoadStatus.LOADED, ScopeLoadStatus.EMPTY) }
            .forEach { scopeState ->
                val activeItems = scopeState.items.filterNot { it.excluded }
                val heading = when (scopeState.scope) {
                    VisitDataScope.PROFILE_CORE -> if (isEnglish) "2. Profile & Declared History (C01)" else "2. Hồ sơ & Tiền sử khai báo (C01)"
                    VisitDataScope.MEDICATION -> if (isEnglish) "3. Active Medications (C04/G2)" else "3. Thuốc đang sử dụng (C04/G2)"
                    VisitDataScope.HEALTH_TRACKING -> if (isEnglish) "4. Health Metrics Log (C07)" else "4. Nhật ký chỉ số sức khỏe (C07)"
                    VisitDataScope.CARE_TASKS_HANDOFF -> if (isEnglish) "5. Care Handoffs (C09)" else "5. Bàn giao chăm sóc (C09)"
                    VisitDataScope.VACCINATION -> if (isEnglish) "6. Vaccination Log (C21)" else "6. Sổ tiêm chủng (C21)"
                }
                sections += ShortReportSection(
                    heading = heading,
                    lines = activeItems.map {
                        ShortReportLine(it.label, it.value, it.sourceNote, scopeState.scope.careScope)
                    },
                    scope = scopeState.scope.careScope,
                    emptyPlaceholder = if (isEnglish) "No data or excluded by user." else "Không có dữ liệu hoặc mục đã được người dùng bỏ chọn.",
                )
            }

        val subtitle = when {
            bundle.profileSummary != null -> {
                val p = bundle.profileSummary
                val birth = p.birthYear?.let { if (isEnglish) " (Birth year: $it)" else " (Năm sinh: $it)" }.orEmpty()
                if (isEnglish) "Profile: ${p.displayName}$birth" else "Hồ sơ: ${p.displayName}$birth"
            }
            bundle.profileLoadFailed -> if (isEnglish) {
                "Profile ID: ${visit.profileId} (Warning: failed to load profile C01)"
            } else {
                "Hồ sơ ID: ${visit.profileId} (Cảnh báo: không tải được thông tin hồ sơ C01)"
            }
            else -> if (isEnglish) {
                "Profile ID: ${visit.profileId} (Without profile details)"
            } else {
                "Hồ sơ ID: ${visit.profileId} (Không kèm thông tin hồ sơ)"
            }
        }

        val unavailableScopes = bundle.unavailableScopes
        val sourceRefs = buildList {
            add("C06:${visit.visitId}:rev${visit.revision}")
            bundle.includedScopes.forEach { add("Scope:${it.careScope.name}") }
            if (unavailableScopes.isNotEmpty()) {
                add("UnavailableScopes:${unavailableScopes.joinToString(",") { it.careScope.name }}")
            }
            add("C16:PrivateNote=EXCLUDED")
        }

        return ShortReportRequest(
            profileId = visit.profileId,
            purpose = ShortReportPurpose.VISIT_SUMMARY,
            title = if (isEnglish) "Visit Preparation Report · ${visit.title}" else "Báo cáo chuẩn bị khám · ${visit.title}",
            subtitle = subtitle,
            generatedAtEpochMillis = generatedAtEpochMillis,
            reviewedAtEpochMillis = visit.recordedAtEpochMillis,
            isStaleSource = unavailableScopes.isNotEmpty(),
            staleWarningText = if (unavailableScopes.isNotEmpty()) {
                if (isEnglish) {
                    "Warning: Unavailable sources (${unavailableScopes.joinToString { it.careScope.name }}) were skipped as confirmed."
                } else {
                    "Cảnh báo: Nguồn chưa tải được (${unavailableScopes.joinToString { it.careScope.name }}) đã bị bỏ qua theo xác nhận."
                }
            } else {
                null
            },
            disclaimerText = if (isEnglish) {
                "Contains only selected scopes; Private Notes (C16) are completely excluded."
            } else {
                "Chỉ chứa dữ liệu thuộc phạm vi đã chọn; Ghi chú riêng (C16) được loại trừ hoàn toàn."
            },
            sections = sections,
            sourceRefs = sourceRefs,
        )
    }

    suspend fun exportAndSavePdf(
        bundle: VisitReportBundle,
        generatedAtEpochMillis: Long = System.currentTimeMillis(),
        allowPartialOnUnavailable: Boolean = false,
    ): Result<ExportedVisitPdfResult> = g3Result {
        if (!allowPartialOnUnavailable && bundle.unavailableScopes.isNotEmpty()) {
            throw UnavailableScopesException(bundle.unavailableScopes)
        }

        val request = toShortReportRequest(bundle, generatedAtEpochMillis)
        val rendered = shortReportRenderer.renderCompactPdf(request).getOrThrow()

        verifyPreSaveAuthorizationAndSnapshot(bundle)

        val safeVisit = bundle.visit.visitId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val docId = "c06-visit-$safeVisit-${generatedAtEpochMillis / 1000L}".take(100)
        val cleanTitle = bundle.visit.title.trim()
        val dateLabel = formatUtcDate(generatedAtEpochMillis)
        val isEnglish = java.util.Locale.getDefault().language.equals("en", ignoreCase = true)
        val title = if (isEnglish) {
            when {
                cleanTitle.startsWith("Visit report", ignoreCase = true) -> "$cleanTitle ($dateLabel)"
                else -> "Visit Report · $cleanTitle ($dateLabel)"
            }
        } else {
            when {
                cleanTitle.startsWith("Báo cáo", ignoreCase = true) -> "$cleanTitle ($dateLabel)"
                cleanTitle.startsWith("Khám", ignoreCase = true) -> "Báo cáo $cleanTitle ($dateLabel)"
                else -> "Báo cáo khám $cleanTitle ($dateLabel)"
            }
        }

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

        completeVisitPdfAttachmentSync(
            profileId = bundle.visit.profileId,
            visitId = bundle.visit.visitId,
            savedDoc = savedDoc,
            rendered = rendered,
            generatedAtEpochMillis = generatedAtEpochMillis,
            visitTitle = bundle.visit.title,
        )
    }

    suspend fun completeVisitPdfAttachment(
        profileId: String,
        visitId: String,
        visitTitle: String,
        savedDoc: MedicalDocument,
        rendered: RenderedPdfReport,
        generatedAtEpochMillis: Long = System.currentTimeMillis(),
    ): Result<ExportedVisitPdfResult> = g3Result {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        if (session.activeProfileId != profileId) throw ContractError.Forbidden()
        accessChecker.checkAccess(session.uid, profileId, CareScope.VISITS_REPORTS, CareAction.WRITE).getOrThrow()
        completeVisitPdfAttachmentSync(profileId, visitId, savedDoc, rendered, generatedAtEpochMillis, visitTitle)
    }

    private suspend fun completeVisitPdfAttachmentSync(
        profileId: String,
        visitId: String,
        savedDoc: MedicalDocument,
        rendered: RenderedPdfReport,
        generatedAtEpochMillis: Long,
        visitTitle: String,
    ): ExportedVisitPdfResult {
        val visitSource = SourceRef(SourceType.VISIT, visitId)
        val linkedDoc = documentRepository.link(savedDoc.documentId, visitSource)
            .getOrElse { error -> throw VisitPdfLinkFailedException(savedDoc, rendered, error) }
        val updatedVisit = visitRepository.attachReportDocument(
            profileId,
            visitId,
            DocumentRevisionRef(linkedDoc.documentId, linkedDoc.revision),
        ).getOrElse { error -> throw VisitPdfLinkFailedException(linkedDoc, rendered, error) }

        // Best-effort timeline event (FAKE has TimelineAdapter; live C01 intentionally leaves timeline unimplemented and returns NotFound)
        timelineAdapter.publish(
            TimelineEvent(
                targetId = profileId,
                scope = CareScope.VISITS_REPORTS,
                source = visitSource,
                sourceRevision = updatedVisit.revision,
                timestampUtcEpochMillis = generatedAtEpochMillis,
                summary = "Xuất báo cáo PDF lần khám: $visitTitle",
            ),
        )

        return ExportedVisitPdfResult(linkedDoc, rendered, updatedVisit)
    }

    /**
     * Optimistic pre-save verification executed immediately before [DocumentRepository.addDocument]:
     * re-checks active T01 session, C02 permissions, and full rendered-field fingerprints across
     * C01 profile + health history, G2 medications, C07 health timeline, and C09 care handoffs.
     * Note: this is a pre-save freshness guard, not a cross-repository atomic transaction.
     */
    private suspend fun verifyPreSaveAuthorizationAndSnapshot(bundle: VisitReportBundle) {
        val profileId = bundle.visit.profileId
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        if (session.activeProfileId != profileId) throw ContractError.Forbidden()

        accessChecker.checkAccess(session.uid, profileId, CareScope.VISITS_REPORTS, CareAction.EXPORT_REPORT).getOrThrow()
        accessChecker.checkAccess(session.uid, profileId, CareScope.VISITS_REPORTS, CareAction.WRITE).getOrThrow()
        for (scope in bundle.includedScopes) {
            accessChecker.checkAccess(session.uid, profileId, scope.careScope, CareAction.READ).getOrThrow()
        }

        val latestVisit = visitRepository.getVisit(profileId, bundle.visit.visitId).getOrThrow()
        if (latestVisit.revision != bundle.sourceSnapshot.visitRevision) {
            throw ContractError.Conflict(
                serverRevision = latestVisit.revision,
                message = "Visit revision changed during export (${bundle.sourceSnapshot.visitRevision} -> ${latestVisit.revision})",
            )
        }

        if (VisitDataScope.PROFILE_CORE in bundle.includedScopes) {
            val latestProfile = profileRepository.profile(profileId).getOrThrow()
            val latestHistory = profileRepository.healthHistory(profileId).getOrThrow().filter { it.draft.isActive }
            val currentFingerprint = computeProfileFingerprint(latestProfile, latestHistory)
            if (currentFingerprint != bundle.sourceSnapshot.profileFingerprint) {
                throw ContractError.Conflict(latestProfile.revision, "Profile or health history snapshot changed during export")
            }
        }
        if (VisitDataScope.MEDICATION in bundle.includedScopes) {
            val latestMeds = medicationProvider.currentMedications(profileId).getOrThrow()
            val currentFingerprint = computeMedicationFingerprint(latestMeds)
            if (currentFingerprint != bundle.sourceSnapshot.medicationFingerprint) {
                throw ContractError.Conflict(message = "Medication snapshot changed during export")
            }
        }
        if (VisitDataScope.HEALTH_TRACKING in bundle.includedScopes) {
            val latestHealth = healthTimelineQuery.healthTimeline(
                profileId,
                bundle.fromEpochMillis,
                bundle.untilEpochMillis,
            ).getOrThrow()
            val latestPreview = latestHealth.previewEntries(
                profileId,
                bundle.fromEpochMillis,
                bundle.untilEpochMillis,
                bundle.selectedHealthGroups,
            )
            val currentFingerprint = computeHealthFingerprint(latestHealth, latestPreview)
            if (currentFingerprint != bundle.sourceSnapshot.healthTimelineFingerprint) {
                throw ContractError.Conflict(latestHealth.revision, "Health timeline snapshot changed during export")
            }
        }
        if (VisitDataScope.CARE_TASKS_HANDOFF in bundle.includedScopes) {
            val latestCare = careHandoffProvider.listCareSummaries(profileId).getOrThrow()
            val currentFingerprint = computeCareHandoffFingerprint(latestCare)
            if (currentFingerprint != bundle.sourceSnapshot.careHandoffFingerprint) {
                throw ContractError.Conflict(message = "Care handoff snapshot changed during export")
            }
        }
        if (VisitDataScope.VACCINATION in bundle.includedScopes) {
            val latestVac = vaccinationQuery.doses(profileId).getOrThrow()
            val currentFingerprint = computeVaccinationFingerprint(latestVac)
            if (currentFingerprint != bundle.sourceSnapshot.vaccinationFingerprint) {
                throw ContractError.Conflict(message = "Vaccination snapshot changed during export")
            }
        }

        val currentAfterChecks = authRepository.currentSession.value
        if (!currentAfterChecks.isSignedIn || currentAfterChecks.uid != session.uid ||
            currentAfterChecks.activeProfileId != profileId
        ) {
            throw ContractError.Forbidden()
        }
    }

    private fun computeProfileFingerprint(
        profile: Profile,
        activeHistory: List<HealthHistoryEntry>,
    ): String {
        val historyPart = activeHistory
            .sortedWith(compareBy({ it.draft.entryId }, { it.revision }))
            .joinToString(";") { entry ->
                "${entry.draft.entryId}:${entry.revision}:${entry.draft.kind.name}:" +
                    "${entry.draft.text}:${entry.draft.sourceKind.name}:${entry.draft.isActive}"
            }
        return "${profile.profileId}:${profile.revision}:${profile.displayName}:${profile.birthYear}|$historyPart"
    }

    private fun computeMedicationFingerprint(snapshot: MedicationSnapshot<ActiveMedication>): String =
        snapshot.items.joinToString("|") { med ->
            "${med.medicationId}:${med.product.displayName}:${med.product.strengthText.orEmpty()}:" +
                "${med.doseText.orEmpty()}:${med.source.kind.name}"
        }

    private fun computeHealthFingerprint(
        snapshot: HealthTimelineSnapshot,
        preview: List<HealthTimelineEntry>,
    ): String {
        val itemsPart = preview.joinToString("|") { entry ->
            "${entry.source.sourceType.name}:${entry.source.sourceId}:${entry.occurredAtEpochMillis}:" +
                "${entry.recordedAtEpochMillis}:${entry.label}:${entry.recordedValue}:${entry.unit.orEmpty()}"
        }
        return "${snapshot.revision}|$itemsPart"
    }

    private fun computeCareHandoffFingerprint(items: List<CareHandoffSummaryItem>): String =
        items.joinToString("|") { item ->
            "${item.itemId}:${item.label}:${item.value}:${item.sourceNote}"
        }

    private fun computeVaccinationFingerprint(snapshot: VaccinationDoseSnapshot): String =
        snapshot.items.joinToString("|") { dose ->
            "${dose.doseId}:${dose.name}:${dose.status.name}:${dose.atEpochMillis}:" +
                "${dose.duplicateReviewPending}:${dose.hasCertificate}:${dose.version}"
        }

    suspend fun savePostVisitAttachment(
        profileId: String,
        visitId: String,
        title: String,
        mimeType: String,
        bytes: ByteArray,
    ): Result<MedicalDocument> = g3Result {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        accessChecker.checkAccess(session.uid, profileId, CareScope.VISITS_REPORTS, CareAction.WRITE).getOrThrow()
        if (bytes.isEmpty() || bytes.size > 10 * 1024 * 1024) {
            throw ContractError.Conflict(message = "Attachment must be between 1 byte and 10 MB")
        }
        val docId = "vnote-${UUID.randomUUID().toString().take(12)}"
        val defaultTitle = if (java.util.Locale.getDefault().language.equals("en", ignoreCase = true)) {
            "Post-visit note $visitId"
        } else {
            "Kết quả sau khám $visitId"
        }
        val saved = documentRepository.addDocument(
            NewDocument(
                documentId = docId,
                targetId = profileId,
                scope = CareScope.VISITS_REPORTS,
                type = DocumentType.VISIT_NOTE,
                title = title.ifBlank { defaultTitle },
                mimeType = mimeType,
            ),
            content = { ByteArrayInputStream(bytes) },
        ).getOrThrow()
        documentRepository.link(saved.documentId, SourceRef(SourceType.VISIT, visitId)).getOrThrow()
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
            val isEnglish = java.util.Locale.getDefault().language.equals("en", ignoreCase = true)
            val id = "profile:${profile.profileId}"
            val birth = profile.birthYear?.let { if (isEnglish) " · Birth year $it" else " · Năm sinh $it" }.orEmpty()
            items += ScopedReportItem(
                itemId = id,
                scope = VisitDataScope.PROFILE_CORE,
                label = if (isEnglish) "Profile name" else "Họ tên hồ sơ",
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

    private companion object {
        val ALLOWED_PERIOD_DAYS = setOf(7, 14, 30)
    }
}
