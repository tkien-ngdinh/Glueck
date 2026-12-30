package com.glueck.app.features.g1_profile_comms.ui.profile

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.PendingTimeline
import com.glueck.app.features.g1_profile_comms.data.PendingTimelineStore
import com.glueck.app.features.g1_profile_comms.di.G1IoDispatcher
import com.glueck.app.features.g1_profile_comms.ui.common.errorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.security.MessageDigest
import java.util.Calendar
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProfileContent(
    val profiles: List<Profile>,
    val profile: Profile,
    val history: List<HealthHistoryEntry>,
    val documents: List<MedicalDocument>,
    val timeline: List<TimelineItem>,
    /** False when the timeline source failed; the profile and its documents stay usable. */
    val timelineAvailable: Boolean = true,
    /** Saved records that are still missing from the timeline. */
    val pendingTimeline: Int = 0,
)

data class HistoryForm(
    val kind: HealthHistoryKind = HealthHistoryKind.ALLERGY,
    val text: String = "",
    val saving: Boolean = false,
    /** Kept until the entry is saved, so a retry cannot create a second one. */
    val entryId: String? = null,
    /** The evidence the fact was taken from; null when the user simply declares it. */
    val source: DocumentRevisionRef? = null,
)

/** The open "edit profile" form. [baseRevision] is the revision the user started from. */
data class ProfileEdit(
    val profileId: String,
    val name: String,
    val birthYear: String,
    val baseRevision: Long,
    val saving: Boolean = false,
    @StringRes val error: Int? = null,
)

/** A photo or file picked from the device, held in memory only. */
class PickedFile(val name: String, val mimeType: String, val bytes: ByteArray)

data class UploadForm(
    /** Kept until the upload and its timeline entry are done, so a retry cannot store a second copy. */
    val documentId: String,
    val profileId: String,
    val file: PickedFile,
    val title: String,
    val type: DocumentType,
    val saving: Boolean = false,
    @StringRes val error: Int? = null,
    /** The picked file finishes an upload that stopped halfway, so its details are fixed. */
    val resuming: Boolean = false,
) {
    val types: List<DocumentType> = listOfNotNull(
        DocumentType.PRESCRIPTION,
        DocumentType.VISIT_NOTE,
        DocumentType.VISIT_REPORT_PDF.takeIf { file.mimeType == PDF },
        DocumentType.VACCINATION_CERTIFICATE,
        DocumentType.PURCHASE_RECEIPT,
        DocumentType.OTHER,
    )
}

/** Null fields mean "any". */
data class TimelineFilter(
    val sourceType: SourceType? = null,
    val fromInclusiveEpochMillis: Long? = null,
    val untilExclusiveEpochMillis: Long? = null,
) {
    val isActive: Boolean get() = this != TimelineFilter()
}

data class EvidenceView(
    val document: MedicalDocument,
    /** Null when the content is not text. */
    val text: String?,
    /** For images and PDFs, previewed from memory. */
    val bytes: ByteArray? = null,
)

private const val PDF = "application/pdf"

/** What the byte store keeps (#130); other image formats are refused before anything is recorded. */
private val UPLOAD_TYPES = setOf(PDF, "image/jpeg", "image/png", "image/webp", "image/heic")

private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** The C01 limit for one document. */
internal const val MAX_UPLOAD_BYTES = 10 * 1024 * 1024
private const val MAX_TITLE = 120
private const val MAX_SUMMARY = 200
private const val ACCESS_WATCH_RETRY_MILLIS = 30_000L

/** S01: everything shown belongs to the T01 `activeProfileId`. */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val documents: DocumentRepository,
    private val timeline: TimelineAdapter,
    @param:G1IoDispatcher private val io: CoroutineDispatcher,
    private val access: AccessChecker,
    private val pendingTimeline: PendingTimelineStore,
) : ViewModel() {

    /** Profile named by the route; becomes the active one once, if the account may read it. */
    private var requestedProfileId: String? = savedState["profileId"]

    private val reload = MutableStateFlow(0)
    private val _state = MutableStateFlow<UiState<ProfileContent>>(UiState.Loading)
    val state: StateFlow<UiState<ProfileContent>> = _state.asStateFlow()

    private val _form = MutableStateFlow(HistoryForm())
    val form: StateFlow<HistoryForm> = _form.asStateFlow()

    private val _evidence = MutableStateFlow<EvidenceView?>(null)
    val evidence: StateFlow<EvidenceView?> = _evidence.asStateFlow()

    /** A health-history entry opened from the timeline, at the revision the event names. */
    private val _historyView = MutableStateFlow<HealthHistoryEntry?>(null)
    val historyView: StateFlow<HealthHistoryEntry?> = _historyView.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    private val _edit = MutableStateFlow<ProfileEdit?>(null)
    val edit: StateFlow<ProfileEdit?> = _edit.asStateFlow()

    /** The document whose bytes are being fetched and checked, so its button can show it. */
    private val _evidenceLoading = MutableStateFlow<String?>(null)
    val evidenceLoading: StateFlow<String?> = _evidenceLoading.asStateFlow()

    private val _upload = MutableStateFlow<UploadForm?>(null)
    val upload: StateFlow<UploadForm?> = _upload.asStateFlow()

    private val _filter = MutableStateFlow(TimelineFilter())
    val filter: StateFlow<TimelineFilter> = _filter.asStateFlow()

    private var evidenceRead: Job? = null
    /** The document and revision being read or shown. */
    private var evidenceTarget: Pair<String, Long?>? = null
    /** Changes with every open and close, so a late answer about an earlier one is ignored. */
    private var evidenceOpening = 0
    private var historyRead: Job? = null
    private var filePick: Job? = null

    init {
        viewModelScope.launch {
            var shownFor: Pair<String, String?>? = null
            combine(
                auth.currentSession.map { it.uid to it.activeProfileId }.distinctUntilChanged(),
                reload,
            ) { session, _ -> session }.collectLatest { session ->
                if (session != shownFor) {
                    // Drafts and open evidence must not follow another account or profile.
                    shownFor = session
                    _form.value = HistoryForm()
                    closeEvidence()
                    closeHistory()
                    _edit.value = null
                    dismissUpload()
                    _filter.value = TimelineFilter()
                    _message.value = null
                    _state.value = UiState.Loading
                }
                load(session.second)
            }
        }
    }

    init {
        viewModelScope.launch {
            auth.currentSession.map { it.uid }.distinctUntilChanged().collectLatest { uid ->
                if (uid.isBlank()) return@collectLatest
                access.observeAccessChanged(uid)
                    // Without the events an open record could outlive its permission: drop it and
                    // start watching again.
                    .retryWhen { _, _ ->
                        closeEvidence()
                        closeHistory()
                        delay(ACCESS_WATCH_RETRY_MILLIS)
                        true
                    }
                    .collect { recheckOpenRecords() }
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }

    fun selectProfile(profileId: String) {
        viewModelScope.launch { auth.setActiveProfile(profileId) }
    }

    fun editForm(
        kind: HealthHistoryKind = _form.value.kind,
        text: String = _form.value.text,
        source: DocumentRevisionRef? = _form.value.source,
    ) {
        val current = _form.value
        if (current.saving) return
        val changed = kind != current.kind || text != current.text || source != current.source
        _form.value = current.copy(
            kind = kind,
            text = text,
            source = source,
            entryId = current.entryId.takeUnless { changed },
        )
    }

    fun addHistory() {
        val profileId = content()?.profile?.profileId ?: return
        val current = _form.value
        if (current.saving || current.text.isBlank()) return
        val entryId = current.entryId ?: "history-${UUID.randomUUID()}"
        val pending = current.copy(saving = true, entryId = entryId)
        _form.value = pending
        // Noted before the write, so a killed process still knows what to publish.
        val owed = PendingTimeline(auth.currentSession.value.uid, profileId, SourceType.HEALTH_HISTORY, entryId, 1)
        pendingTimeline.add(owed)
        viewModelScope.launch {
            val draft = HealthHistoryDraft(
                entryId,
                current.kind,
                current.text.trim(),
                if (current.source == null) RecordSourceKind.USER_DECLARED else RecordSourceKind.FROM_DOCUMENT,
                current.source,
            )
            profiles.saveHealthHistory(profileId, draft, null)
                .onSuccess { entry ->
                    val published = publish(owed, historyEvent(entry))
                    // The account or profile may have changed meanwhile; its form is not ours.
                    if (_form.value != pending) return@onSuccess
                    _form.value = HistoryForm(kind = current.kind)
                    _message.value =
                        if (published) R.string.g1_s01_history_saved else R.string.g1_s01_timeline_pending
                    retry()
                }
                .onFailure {
                    forgetIfRefused(owed, it)
                    if (_form.value != pending) return@onFailure
                    _form.value = pending.copy(saving = false)
                    _message.value = errorMessageRes(it)
                }
        }
    }

    /** Publishes what an earlier save could not. The records themselves are not written again. */
    fun retryTimeline() = retry()

    private fun historyEvent(entry: HealthHistoryEntry) = TimelineEvent(
        targetId = entry.profileId,
        scope = CareScope.PROFILE_CORE,
        source = SourceRef(SourceType.HEALTH_HISTORY, entry.draft.entryId),
        sourceRevision = entry.revision,
        timestampUtcEpochMillis = entry.recordedAtEpochMillis,
        summary = entry.draft.text.take(MAX_SUMMARY),
    )

    private fun documentEvent(document: MedicalDocument) = TimelineEvent(
        targetId = document.targetId,
        scope = document.scope,
        source = SourceRef(SourceType.DOCUMENT, document.documentId),
        sourceRevision = document.revision,
        timestampUtcEpochMillis = document.recordedAtEpochMillis,
        summary = document.title,
    )

    private suspend fun publish(owed: PendingTimeline, event: TimelineEvent): Boolean {
        val failure = timeline.publish(event).exceptionOrNull()
        // A Conflict means the timeline already holds this revision or a newer one.
        val done = failure == null || failure is ContractError.Conflict
        if (done) pendingTimeline.remove(owed)
        return done
    }

    /** No answer leaves the record possibly saved, so only a clear refusal drops the note. */
    private fun forgetIfRefused(owed: PendingTimeline, error: Throwable) {
        if (error !is ContractError.Network && error !is ContractError.Retryable) pendingTimeline.remove(owed)
    }

    /** Returns how many saved records of [profileId] are still not on the timeline. */
    private suspend fun publishPending(profileId: String): Int {
        val account = auth.currentSession.value.uid
        return pendingTimeline.all(account).filter { it.profileId == profileId }.count { owed ->
            // A record that cannot be read now (not saved yet, or access lost) stays noted.
            val event = when (owed.sourceType) {
                // Not before its bytes are stored: a half-done upload cannot be opened.
                SourceType.DOCUMENT -> documents.revisions(owed.sourceId).getOrNull()
                    ?.firstOrNull { it.revision == owed.revision && it.status == DocumentStatus.AVAILABLE }
                    ?.let(::documentEvent)
                SourceType.HEALTH_HISTORY -> profiles.healthHistoryRevisions(profileId, owed.sourceId).getOrNull()
                    ?.firstOrNull { it.revision == owed.revision }?.let(::historyEvent)
                else -> null
            }
            event != null && !publish(owed, event)
        }
    }

    fun openProfileEdit() {
        val profile = content()?.profile ?: return
        _edit.value = ProfileEdit(
            profile.profileId,
            profile.displayName,
            profile.birthYear?.toString().orEmpty(),
            profile.revision,
        )
    }

    fun editProfile(name: String = _edit.value?.name.orEmpty(), birthYear: String = _edit.value?.birthYear.orEmpty()) {
        val current = _edit.value ?: return
        if (current.saving) return
        _edit.value = current.copy(name = name, birthYear = birthYear.filter(Char::isDigit).take(4), error = null)
    }

    fun closeProfileEdit() {
        if (_edit.value?.saving != true) _edit.value = null
    }

    fun saveProfile() {
        val current = _edit.value ?: return
        if (current.saving) return
        val birthYear = current.birthYear.toIntOrNull()
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        val invalid = when {
            current.name.isBlank() -> R.string.g1_s01_name_required
            current.birthYear.isNotEmpty() && birthYear !in 1900..thisYear -> R.string.g1_s01_birth_year_invalid
            else -> null
        }
        if (invalid != null) {
            _edit.value = current.copy(error = invalid)
            return
        }
        val pending = current.copy(saving = true, error = null)
        _edit.value = pending
        viewModelScope.launch {
            val result = profiles.updateProfile(
                current.profileId,
                current.baseRevision,
                ProfileUpdate(current.name.trim(), birthYear),
            )
            if (_edit.value != pending) return@launch
            result
                .onSuccess {
                    _edit.value = null
                    _message.value = R.string.g1_s01_profile_saved
                    retry()
                }
                .onFailure {
                    if (it is ContractError.Conflict) {
                        // Someone else changed it: keeping the form would overwrite their change.
                        _edit.value = null
                        _message.value = R.string.g1_s01_profile_changed
                        retry()
                    } else {
                        _edit.value = pending.copy(saving = false, error = errorMessageRes(it))
                    }
                }
        }
    }

    /** [load] reads the picked photo or file; it runs off the main thread. */
    fun pickFile(load: () -> PickedFile) {
        val profileId = content()?.profile?.profileId ?: return
        val openedFor = auth.currentSession.value.run { uid to activeProfileId }
        filePick?.cancel()
        filePick = viewModelScope.launch {
            var checksum = ""
            val file = try {
                withContext(io) { load().also { checksum = sha256(it.bytes) } }
            } catch (e: IOException) {
                null
            } catch (e: SecurityException) {
                null
            }
            ensureActive()
            if (auth.currentSession.value.run { uid to activeProfileId } != openedFor) return@launch
            _message.value = when {
                file == null || file.bytes.isEmpty() -> R.string.g1_s01_file_unreadable
                file.bytes.size > MAX_UPLOAD_BYTES -> R.string.g1_s01_file_too_large
                file.mimeType !in UPLOAD_TYPES -> R.string.g1_s01_file_unsupported
                else -> null
            }
            if (_message.value != null || file == null) return@launch
            // The same file picked again finishes the unfinished document instead of adding one.
            val unfinished = content()?.documents?.firstOrNull {
                it.status != DocumentStatus.AVAILABLE && it.revision == 1L &&
                    it.mimeType == file.mimeType && it.checksumSha256 == checksum
            }
            _upload.value = UploadForm(
                documentId = unfinished?.documentId ?: "doc-${UUID.randomUUID()}",
                profileId = profileId,
                file = file,
                title = unfinished?.title ?: file.name.substringBeforeLast('.').take(MAX_TITLE),
                type = unfinished?.type
                    ?: if (file.mimeType == PDF) DocumentType.VISIT_REPORT_PDF else DocumentType.PRESCRIPTION,
                resuming = unfinished != null,
            )
        }
    }

    fun editUpload(title: String = _upload.value?.title.orEmpty(), type: DocumentType? = _upload.value?.type) {
        val current = _upload.value ?: return
        if (current.saving || current.resuming || type == null) return
        val changed = title != current.title || type != current.type
        _upload.value = current.copy(
            title = title.take(MAX_TITLE),
            type = type,
            // Different metadata is a different document to C01.
            documentId = if (changed) "doc-${UUID.randomUUID()}" else current.documentId,
            error = null,
        )
    }

    fun dismissUpload() {
        filePick?.cancel()
        _upload.value = null
    }

    fun saveUpload() {
        val current = _upload.value ?: return
        if (current.saving || current.title.isBlank()) return
        val pending = current.copy(saving = true, error = null)
        _upload.value = pending
        viewModelScope.launch {
            val bytes = current.file.bytes
            val request = NewDocument(
                documentId = current.documentId,
                targetId = current.profileId,
                scope = current.type.allowedScopes.first(),
                type = current.type,
                title = current.title.trim(),
                mimeType = current.file.mimeType,
            )
            val owed = PendingTimeline(
                auth.currentSession.value.uid,
                current.profileId,
                SourceType.DOCUMENT,
                current.documentId,
                1,
            )
            pendingTimeline.add(owed)
            val result = documents.addDocument(request, DocumentContentSource { bytes.inputStream() })
                .onFailure { forgetIfRefused(owed, it) }
                .mapCatching { publish(owed, documentEvent(it)) }
            // Dismissed, or the account moved on: the form on screen is no longer this upload.
            if (_upload.value != pending) {
                retry()
                return@launch
            }
            result
                .onSuccess { published ->
                    _upload.value = null
                    _message.value =
                        if (published) R.string.g1_s01_document_saved else R.string.g1_s01_timeline_pending
                    retry()
                }
                .onFailure { _upload.value = pending.copy(saving = false, error = errorMessageRes(it)) }
        }
    }

    fun setTimelineFilter(filter: TimelineFilter) {
        if (filter == _filter.value) return
        _filter.value = filter
        retry()
    }

    /**
     * Access is checked again by C01 on every open. A given [revision] is the one a record was
     * taken from, so no other revision may stand in for it; null means the current one.
     */
    fun openEvidence(documentId: String, revision: Long? = null) {
        evidenceTarget = documentId to revision
        val opening = ++evidenceOpening
        val openedFor = auth.currentSession.value.run { uid to activeProfileId }
        evidenceRead?.cancel()
        _evidenceLoading.value = documentId
        evidenceRead = viewModelScope.launch {
            val result = documents.revisions(documentId).mapCatching { all ->
                val document = (if (revision == null) all.lastOrNull() else all.firstOrNull { it.revision == revision })
                    ?: throw ContractError.NotFound()
                val stream = documents.openContent(documentId, document.revision).getOrThrow()
                val bytes = withContext(io) { stream.use { it.readBytes() } }
                // The permission may have been withdrawn while the bytes were on their way.
                documents.document(documentId).getOrThrow()
                val isText = document.mimeType.startsWith("text/")
                EvidenceView(document, String(bytes).takeIf { isText }, bytes.takeUnless { isText })
            }
            // mapCatching also swallows cancellation, and the session may have moved on while reading.
            ensureActive()
            if (auth.currentSession.value.run { uid to activeProfileId } != openedFor) return@launch
            result
                .onSuccess { _evidence.value = it }
                .onFailure {
                    evidenceTarget = null
                    _message.value = errorMessageRes(it)
                }
        }.also { read ->
            read.invokeOnCompletion { if (opening == evidenceOpening) _evidenceLoading.value = null }
        }
    }

    fun closeEvidence() {
        evidenceRead?.cancel()
        evidenceOpening++
        evidenceTarget = null
        _evidenceLoading.value = null
        _evidence.value = null
    }

    /** Opens the history entry a timeline event points to; C01 checks access. */
    fun openHistory(entryId: String, revision: Long) {
        val profileId = content()?.profile?.profileId ?: return
        historyRead?.cancel()
        historyRead = viewModelScope.launch {
            profiles.healthHistoryRevisions(profileId, entryId)
                .mapCatching { all -> all.firstOrNull { it.revision == revision } ?: throw ContractError.NotFound() }
                .also { ensureActive() }
                .onSuccess { _historyView.value = it }
                .onFailure { _message.value = errorMessageRes(it) }
        }
    }

    fun closeHistory() {
        historyRead?.cancel()
        _historyView.value = null
    }

    /** C02 changed: anything open must still be allowed, otherwise it is dropped from memory. */
    private suspend fun recheckOpenRecords() {
        evidenceTarget?.let { (documentId, revision) ->
            val opening = evidenceOpening
            val session = auth.currentSession.value.run { uid to activeProfileId }
            val result = documents.document(documentId)
            // Closed, replaced or another profile meanwhile: this answer is about something else.
            val current = opening == evidenceOpening &&
                session == auth.currentSession.value.run { uid to activeProfileId }
            if (!current) return@let
            result
                .onSuccess { if (_evidence.value == null) openEvidence(documentId, revision) }
                .onFailure {
                    closeEvidence()
                    _message.value = errorMessageRes(it)
                }
        }
        _historyView.value?.let { open ->
            val result = profiles.healthHistoryRevisions(open.profileId, open.draft.entryId)
            if (_historyView.value !== open) return@let
            result.onFailure {
                closeHistory()
                _message.value = errorMessageRes(it)
            }
        }
        retry()
    }

    private suspend fun load(activeProfileId: String?) {
        val result = runCatchingContract {
            val visible = profiles.visibleProfiles().getOrThrow()
            if (visible.isEmpty()) return@runCatchingContract null

            val requested = requestedProfileId.also { requestedProfileId = null }
            val wanted = visible.firstOrNull { it.profileId == requested }
                ?: visible.firstOrNull { it.profileId == activeProfileId }
                ?: visible.first()
            if (wanted.profileId != activeProfileId) {
                // T01 emits the new active profile, which loads it.
                auth.setActiveProfile(wanted.profileId).getOrThrow()
                return
            }
            val waiting = publishPending(wanted.profileId)
            // The timeline has its own state: a source that is down must not hide the profile or its files.
            val filter = _filter.value
            val timelineResult = timeline.timeline(
                TimelineQuery(
                    targetId = wanted.profileId,
                    fromInclusiveEpochMillis = filter.fromInclusiveEpochMillis,
                    untilExclusiveEpochMillis = filter.untilExclusiveEpochMillis,
                    sourceTypes = setOfNotNull(filter.sourceType),
                ),
            )
            ProfileContent(
                profiles = visible,
                profile = wanted,
                history = profiles.healthHistory(wanted.profileId).getOrThrow(),
                documents = documents.documents(DocumentQuery(wanted.profileId)).getOrThrow(),
                timeline = timelineResult.getOrNull()?.items.orEmpty(),
                timelineAvailable = timelineResult.isSuccess,
                pendingTimeline = waiting,
            )
        }
        _state.value = result.fold(
            onSuccess = { content -> content?.let { UiState.Success(it) } ?: UiState.Empty },
            onFailure = { UiState.Error(errorMessageRes(it)) },
        )
    }

    private fun content() = (_state.value as? UiState.Success)?.data

    private inline fun <T> runCatchingContract(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: ContractError) {
            Result.failure(e)
        }
}
