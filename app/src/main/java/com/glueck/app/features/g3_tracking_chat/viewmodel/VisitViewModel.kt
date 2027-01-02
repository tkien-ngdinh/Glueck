package com.glueck.app.features.g3_tracking_chat.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.RenderedPdfReport
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.features.g3_tracking_chat.data.VisitStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.G3ReportFileStore
import com.glueck.app.features.g3_tracking_chat.data.UnavailableScopesException
import com.glueck.app.features.g3_tracking_chat.data.VisitDataScope
import com.glueck.app.features.g3_tracking_chat.data.VisitDetail
import com.glueck.app.features.g3_tracking_chat.data.VisitDraft
import com.glueck.app.features.g3_tracking_chat.data.VisitGroup
import com.glueck.app.features.g3_tracking_chat.data.VisitPdfLinkFailedException
import com.glueck.app.features.g3_tracking_chat.data.VisitPostRecordUpdate
import com.glueck.app.features.g3_tracking_chat.data.VisitPreparationUpdate
import com.glueck.app.features.g3_tracking_chat.data.VisitPreview
import com.glueck.app.features.g3_tracking_chat.data.VisitReportAssembler
import com.glueck.app.features.g3_tracking_chat.data.VisitReportBundle
import com.glueck.app.features.g3_tracking_chat.data.VisitRepository
import com.glueck.app.features.g3_tracking_chat.data.previewEntries
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class VisitRequest(val profileId: String, val visitId: String)

internal data class OpenedPdfPreview(
    val title: String,
    val documentId: String,
    val revision: Long,
    val pdfBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OpenedPdfPreview) return false
        return title == other.title &&
            documentId == other.documentId &&
            revision == other.revision &&
            pdfBytes.contentEquals(other.pdfBytes)
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + documentId.hashCode()
        result = 31 * result + revision.hashCode()
        result = 31 * result + pdfBytes.contentHashCode()
        return result
    }
}

internal data class PendingPdfAttachment(
    val profileId: String,
    val visitId: String,
    val visitTitle: String,
    val document: MedicalDocument,
    val report: RenderedPdfReport,
)

@HiltViewModel
class VisitViewModel @Inject internal constructor(
    private val visits: VisitSummaryProvider,
    private val timeline: HealthTimelineQuery,
    private val visitRepository: VisitRepository?,
    private val assembler: VisitReportAssembler?,
    private val fileStore: G3ReportFileStore?,
    private val reminderScheduler: LocalReminderScheduler?,
    @ApplicationContext private val appContext: Context?,
) : ViewModel() {

    constructor(
        visits: VisitSummaryProvider,
        timeline: HealthTimelineQuery,
    ) : this(visits, timeline, null, null, null, null, null)

    internal constructor(
        visits: VisitSummaryProvider,
        timeline: HealthTimelineQuery,
        visitRepository: VisitRepository?,
        assembler: VisitReportAssembler?,
        fileStore: G3ReportFileStore?,
    ) : this(visits, timeline, visitRepository, assembler, fileStore, null, null)

    private val _state = MutableStateFlow<UiState<VisitPreview>>(UiState.Loading)
    internal val state = _state.asStateFlow()

    private val _visitsList = MutableStateFlow<List<VisitDetail>>(emptyList())
    internal val visitsList = _visitsList.asStateFlow()

    private val _bundle = MutableStateFlow<VisitReportBundle?>(null)
    internal val bundle = _bundle.asStateFlow()

    private val _period = MutableStateFlow(14)
    internal val period = _period.asStateFlow()

    private val _groups = MutableStateFlow(VisitGroup.entries.toSet())
    internal val groups = _groups.asStateFlow()

    private val _scopes = MutableStateFlow(VisitDataScope.entries.toSet())
    internal val scopes = _scopes.asStateFlow()

    private val _excludedItems = MutableStateFlow<Set<String>>(emptySet())
    internal val excludedItems = _excludedItems.asStateFlow()

    private val _busy = MutableStateFlow(false)
    internal val busy = _busy.asStateFlow()

    private val _statusMessage = MutableStateFlow<Int?>(null)
    internal val statusMessage = _statusMessage.asStateFlow()

    private val _openedPdf = MutableStateFlow<OpenedPdfPreview?>(null)
    internal val openedPdf = _openedPdf.asStateFlow()

    private val _shareRequest = MutableStateFlow<Uri?>(null)
    internal val shareRequest = _shareRequest.asStateFlow()

    private val _questionDraft = MutableStateFlow("")
    internal val questionDraft = _questionDraft.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<PendingPdfAttachment?>(null)
    internal val pendingAttachment = _pendingAttachment.asStateFlow()

    private val _unavailableConfirmScopes = MutableStateFlow<List<VisitDataScope>?>(null)
    internal val unavailableConfirmScopes = _unavailableConfirmScopes.asStateFlow()

    private val _reminderScheduled = MutableStateFlow<Boolean?>(null)
    internal val reminderScheduled = _reminderScheduled.asStateFlow()

    private var request: VisitRequest? = null
    private var loadJob: Job? = null

    fun open(profileId: String, visitId: String) {
        request = VisitRequest(profileId, visitId)
        _questionDraft.value = ""
        _pendingAttachment.value = null
        _unavailableConfirmScopes.value = null
        reload()
    }

    internal fun selectVisit(visitId: String) {
        val current = request ?: return
        request = current.copy(visitId = visitId)
        _excludedItems.value = emptySet()
        _statusMessage.value = null
        _questionDraft.value = ""
        _pendingAttachment.value = null
        _unavailableConfirmScopes.value = null
        reload()
    }

    internal fun setPeriod(days: Int) {
        if (days !in setOf(7, 14, 30)) return
        _period.value = days
        reload()
    }

    internal fun onQuestionDraftChanged(value: String) {
        _questionDraft.value = value
    }

    internal fun toggle(group: VisitGroup) {
        val current = _groups.value
        _groups.value = if (group in current) current - group else current + group
        reload()
    }

    internal fun toggleScope(scope: VisitDataScope) {
        val current = _scopes.value
        _scopes.value = if (scope in current) current - scope else current + scope
        reload()
    }

    internal fun toggleExcludeItem(itemId: String) {
        val current = _excludedItems.value
        _excludedItems.value = if (itemId in current) current - itemId else current + itemId
        reload()
    }

    internal fun createVisit(title: String, companionName: String?, daysAhead: Int) {
        val req = request ?: return
        val repo = visitRepository ?: return
        if (title.isBlank() || _busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _statusMessage.value = null
            val scheduledAt = System.currentTimeMillis() + daysAhead.coerceIn(0, 365) * DAY_MILLIS
            val newId = "visit-${UUID.randomUUID().toString().take(8)}"
            val res = repo.createVisit(
                req.profileId,
                VisitDraft(
                    visitId = newId,
                    title = title,
                    companionName = companionName,
                    scheduledAtEpochMillis = scheduledAt,
                ),
            )
            _busy.value = false
            res.onSuccess { created ->
                syncVisitReminder(created)
                request = req.copy(visitId = created.visitId)
                _excludedItems.value = emptySet()
                reload()
            }.onFailure { error ->
                _statusMessage.value = g3ErrorMessage(error)
            }
        }
    }

    internal fun toggleChecklistItem(itemId: String) {
        val req = request ?: return
        val repo = visitRepository ?: return
        val visit = _bundle.value?.visit ?: return
        if (_busy.value) return
        val updatedChecklist = visit.checklist.map {
            if (it.id == itemId) it.copy(checked = !it.checked) else it
        }
        viewModelScope.launch {
            _busy.value = true
            val res = repo.updatePreparation(
                req.profileId,
                visit.visitId,
                visit.revision,
                VisitPreparationUpdate(
                    title = visit.title,
                    companionName = visit.companionName,
                    scheduledAtEpochMillis = visit.scheduledAtEpochMillis,
                    status = visit.status,
                    checklist = updatedChecklist,
                    questions = visit.questions,
                ),
            )
            _busy.value = false
            res.onSuccess { updated ->
                syncVisitReminder(updated)
                reload()
            }.onFailure { error ->
                _statusMessage.value = g3ErrorMessage(error)
            }
        }
    }

    internal fun addQuestion(question: String = _questionDraft.value) {
        val clean = question.trim()
        val req = request ?: return
        val repo = visitRepository ?: return
        val visit = _bundle.value?.visit ?: return
        if (clean.isEmpty() || _busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _statusMessage.value = null
            val res = repo.updatePreparation(
                req.profileId,
                visit.visitId,
                visit.revision,
                VisitPreparationUpdate(
                    title = visit.title,
                    companionName = visit.companionName,
                    scheduledAtEpochMillis = visit.scheduledAtEpochMillis,
                    status = visit.status,
                    checklist = visit.checklist,
                    questions = visit.questions + clean,
                ),
            )
            _busy.value = false
            res.onSuccess {
                _questionDraft.value = ""
                reload()
            }.onFailure { error ->
                _statusMessage.value = g3ErrorMessage(error)
            }
        }
    }

    internal fun generateAndSavePdf(allowPartialOnUnavailable: Boolean = false) {
        val currentBundle = _bundle.value ?: return
        val reportAssembler = assembler ?: return
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _statusMessage.value = null
            _unavailableConfirmScopes.value = null
            val res = reportAssembler.exportAndSavePdf(currentBundle, allowPartialOnUnavailable = allowPartialOnUnavailable)
            _busy.value = false
            res.onSuccess {
                _pendingAttachment.value = null
                _statusMessage.value = R.string.g3_visit_pdf_saved
                reload()
            }.onFailure { error ->
                when (error) {
                    is UnavailableScopesException -> {
                        _unavailableConfirmScopes.value = error.unavailableScopes
                    }
                    is VisitPdfLinkFailedException -> {
                        _pendingAttachment.value = PendingPdfAttachment(
                            profileId = currentBundle.visit.profileId,
                            visitId = currentBundle.visit.visitId,
                            visitTitle = currentBundle.visit.title,
                            document = error.document,
                            report = error.report,
                        )
                        _statusMessage.value = R.string.g3_visit_pdf_link_failed
                        reload()
                    }
                    else -> _statusMessage.value = g3ErrorMessage(error)
                }
            }
        }
    }

    internal fun dismissPartialExportPrompt() {
        _unavailableConfirmScopes.value = null
    }

    internal fun confirmPartialPdfExport() {
        generateAndSavePdf(allowPartialOnUnavailable = true)
    }

    internal fun retryPendingAttachment() {
        val pending = _pendingAttachment.value ?: return
        val reportAssembler = assembler ?: return
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _statusMessage.value = null
            val res = reportAssembler.completeVisitPdfAttachment(
                profileId = pending.profileId,
                visitId = pending.visitId,
                visitTitle = pending.visitTitle,
                savedDoc = pending.document,
                rendered = pending.report,
            )
            _busy.value = false
            res.onSuccess {
                _pendingAttachment.value = null
                _statusMessage.value = R.string.g3_visit_pdf_saved
                reload()
            }.onFailure { error ->
                _statusMessage.value = if (error is VisitPdfLinkFailedException) {
                    R.string.g3_visit_pdf_link_failed
                } else {
                    g3ErrorMessage(error)
                }
            }
        }
    }

    internal fun openSavedPdf(doc: MedicalDocument) {
        val reportAssembler = assembler ?: return
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _statusMessage.value = null
            val res = reportAssembler.readSavedDocumentBytes(doc.documentId, doc.revision)
            _busy.value = false
            res.onSuccess { bytes ->
                _openedPdf.value = OpenedPdfPreview(doc.title, doc.documentId, doc.revision, bytes)
            }.onFailure { error ->
                _statusMessage.value = g3ErrorMessage(error)
            }
        }
    }

    internal fun closeOpenedPdf() {
        _openedPdf.value = null
    }

    internal fun prepareSharePdf(doc: MedicalDocument) {
        val reportAssembler = assembler ?: return
        val store = fileStore ?: return
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _statusMessage.value = null
            val res = reportAssembler.readSavedDocumentBytes(doc.documentId, doc.revision)
                .mapCatching { bytes ->
                    store.writeShareFile("${doc.documentId}-v${doc.revision}.pdf", bytes)
                }
            _busy.value = false
            res.onSuccess { uri ->
                _shareRequest.value = uri
            }.onFailure { error ->
                _statusMessage.value = g3ErrorMessage(error)
            }
        }
    }

    internal fun consumeShareRequest() {
        _shareRequest.value = null
    }

    internal fun savePostVisitRecord(summary: String, prescriptionChanged: Boolean) {
        val req = request ?: return
        val repo = visitRepository ?: return
        val visit = _bundle.value?.visit ?: return
        if (summary.isBlank() || _busy.value) return
        viewModelScope.launch {
            _busy.value = true
            val res = repo.recordVisitOutcome(
                req.profileId,
                visit.visitId,
                visit.revision,
                VisitPostRecordUpdate(
                    postVisitSummary = summary,
                    prescriptionChanged = prescriptionChanged,
                ),
            )
            _busy.value = false
            res.onSuccess { updated ->
                syncVisitReminder(updated)
                reload()
            }.onFailure { error ->
                _statusMessage.value = g3ErrorMessage(error)
            }
        }
    }

    internal fun attachPostVisitNote(uri: Uri) {
        val req = request ?: return
        val repo = visitRepository ?: return
        val reportAssembler = assembler ?: return
        val visit = _bundle.value?.visit ?: return
        val ctx = appContext ?: return
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _statusMessage.value = null
            val mime = ctx.contentResolver.getType(uri)?.lowercase().orEmpty().ifBlank { "image/jpeg" }
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Cannot read attachment")
                }
            }.getOrElse {
                _busy.value = false
                _statusMessage.value = R.string.g3_visit_attach_error
                return@launch
            }
            val noteTitle = ctx.getString(R.string.g3_visit_note_default_title, visit.title)
            val defaultSummary = ctx.getString(R.string.g3_visit_note_default_summary)
            val res = reportAssembler.savePostVisitAttachment(
                profileId = req.profileId,
                visitId = visit.visitId,
                title = noteTitle,
                mimeType = mime,
                bytes = bytes,
            ).mapCatching { doc ->
                repo.recordVisitOutcome(
                    profileId = req.profileId,
                    visitId = visit.visitId,
                    baseRevision = visit.revision,
                    update = VisitPostRecordUpdate(
                        postVisitSummary = visit.postVisitSummary?.takeIf { it.isNotBlank() } ?: defaultSummary,
                        prescriptionChanged = visit.prescriptionChanged,
                        linkedNoteDocRef = DocumentRevisionRef(doc.documentId, doc.revision),
                    ),
                ).getOrThrow()
            }
            _busy.value = false
            res.onSuccess {
                _statusMessage.value = R.string.g3_visit_attach_saved
                reload()
            }.onFailure { error ->
                _statusMessage.value = g3ErrorMessage(error)
            }
        }
    }

    private suspend fun syncVisitReminder(visit: VisitDetail) {
        val scheduler = reminderScheduler ?: return
        val scheduleId = "visit:${visit.profileId}:${visit.visitId}"
        val occurrenceId = "visit-occ:${visit.visitId}"
        // Always cancel stale reminders when a visit is cancelled, completed, or moved into the past.
        if (visit.status == VisitStatus.CANCELLED ||
            visit.status == VisitStatus.COMPLETED ||
            visit.scheduledAtEpochMillis <= System.currentTimeMillis()
        ) {
            scheduler.cancel(scheduleId, visit.revision, occurrenceId)
            _reminderScheduled.value = false
            return
        }
        val triggerAt = (visit.scheduledAtEpochMillis - 2L * 60L * 60L * 1000L)
            .coerceAtLeast(System.currentTimeMillis() + 60_000L)
        val occurrence = ReminderOccurrence(
            occurrenceId = occurrenceId,
            triggerAtEpochMillis = triggerAt,
            expiresAtEpochMillis = visit.scheduledAtEpochMillis + 24L * 60L * 60L * 1000L,
            sourceId = visit.visitId,
        )
        val result = if (visit.revision <= 1L) {
            scheduler.schedule(scheduleId, visit.revision, occurrence)
        } else {
            scheduler.update(scheduleId, visit.revision, occurrence)
        }
        _reminderScheduled.value = result.isSuccess
    }

    internal fun reload() {
        val (profileId, visitId) = request ?: return
        val days = _period.value
        val includedGroups = _groups.value
        val selectedScopes = _scopes.value
        val excluded = _excludedItems.value
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = UiState.Loading
            if (assembler != null && visitRepository != null) {
                loadFullVisit(profileId, visitId, days, includedGroups, selectedScopes, excluded)
            } else {
                loadLegacyPreview(profileId, visitId, days, includedGroups)
            }
        }
    }

    private suspend fun loadFullVisit(
        profileId: String,
        visitId: String,
        days: Int,
        includedGroups: Set<VisitGroup>,
        selectedScopes: Set<VisitDataScope>,
        excluded: Set<String>,
    ) {
        val repo = visitRepository ?: return
        val reportAssembler = assembler ?: return
        val allVisitsResult = repo.listVisits(profileId)
        val allVisits = allVisitsResult.getOrElse { error ->
            if (error is CancellationException) throw error
            _visitsList.value = emptyList()
            _bundle.value = null
            _state.value = when (error) {
                is ContractError.NotFound -> UiState.Empty
                else -> UiState.Error(g3ErrorMessage(error))
            }
            return
        }
        _visitsList.value = allVisits

        val targetVisit = allVisits.firstOrNull { it.visitId == visitId }
            ?: repo.getVisit(profileId, visitId).getOrElse { error ->
                if (error is CancellationException) throw error
                if (allVisits.isNotEmpty() && visitId == "visit-01") {
                    allVisits.first()
                } else {
                    _bundle.value = null
                    _state.value = when (error) {
                        is ContractError.NotFound -> UiState.Empty
                        else -> UiState.Error(g3ErrorMessage(error))
                    }
                    return
                }
            }

        request = VisitRequest(profileId, targetVisit.visitId)
        val scheduleId = "visit:${targetVisit.profileId}:${targetVisit.visitId}"
        val occurrenceId = "visit-occ:${targetVisit.visitId}"
        val scheduler = reminderScheduler
        _reminderScheduled.value = if (scheduler != null) {
            scheduler.scheduledReminders.value.any {
                it.scheduleId == scheduleId && it.reminder.occurrenceId == occurrenceId
            }
        } else {
            false
        }
        val bundleResult = reportAssembler.buildBundle(
            profileId = profileId,
            visit = targetVisit,
            periodDays = days,
            selectedScopes = selectedScopes,
            selectedHealthGroups = includedGroups,
            excludedItemIds = excluded,
        )
        _state.value = bundleResult.fold(
            onSuccess = { loaded ->
                _bundle.value = loaded
                UiState.Success(
                    VisitPreview(
                        summary = loaded.visit.toSummary(),
                        from = loaded.fromEpochMillis,
                        until = loaded.untilEpochMillis,
                        entries = loaded.healthTimelineEntries,
                    ),
                )
            },
            onFailure = { error ->
                if (error is CancellationException) throw error
                _bundle.value = null
                when (error) {
                    is ContractError.NotFound -> UiState.Empty
                    else -> UiState.Error(g3ErrorMessage(error))
                }
            },
        )
    }

    private suspend fun loadLegacyPreview(
        profileId: String,
        visitId: String,
        days: Int,
        includedGroups: Set<VisitGroup>,
    ) {
        val result = visits.visitSummary(profileId, visitId).mapCatching { visit ->
            check(visit.profileId == profileId && visit.visitId == visitId)
            val until = (visit.scheduledAtEpochMillis / DAY_MILLIS + 1) * DAY_MILLIS
            val from = until - days * DAY_MILLIS
            val snapshot = timeline.healthTimeline(profileId, from, until).getOrThrow()
            VisitPreview(visit, from, until, snapshot.previewEntries(profileId, from, until, includedGroups))
        }
        _state.value = result.fold(
            onSuccess = { UiState.Success(it) },
            onFailure = { error ->
                if (error is CancellationException) throw error
                when (error) {
                    is ContractError.NotFound -> UiState.Empty
                    else -> UiState.Error(g3ErrorMessage(error))
                }
            },
        )
    }
}

internal fun g3ErrorMessage(error: Throwable): Int = when (error) {
    is ContractError.Forbidden, is ContractError.Unauthenticated -> R.string.g3_permission
    is ContractError.Expired -> R.string.g3_expired
    is ContractError.Conflict -> R.string.g3_visit_export_stale
    is ContractError.Busy -> R.string.g3_busy
    is VisitPdfLinkFailedException -> R.string.g3_visit_pdf_link_failed
    else -> R.string.state_error_generic
}
