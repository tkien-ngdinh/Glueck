package com.glueck.app.features.g1_profile_comms.ui.profile

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.di.G1IoDispatcher
import com.glueck.app.features.g1_profile_comms.ui.common.errorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
)

data class HistoryForm(
    val kind: HealthHistoryKind = HealthHistoryKind.ALLERGY,
    val text: String = "",
    val saving: Boolean = false,
    /** Kept until the entry is saved, so a retry cannot create a second one. */
    val entryId: String? = null,
)

data class EvidenceView(
    val document: MedicalDocument,
    /** Null when the content is not text. */
    val text: String?,
)

/** S01: everything shown belongs to the T01 `activeProfileId`. */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val documents: DocumentRepository,
    private val timeline: TimelineAdapter,
    @param:G1IoDispatcher private val io: CoroutineDispatcher,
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

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    private var evidenceRead: Job? = null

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
                    _message.value = null
                    _state.value = UiState.Loading
                }
                load(session.second)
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

    fun editForm(kind: HealthHistoryKind = _form.value.kind, text: String = _form.value.text) {
        val current = _form.value
        if (current.saving) return
        val changed = kind != current.kind || text != current.text
        _form.value = current.copy(kind = kind, text = text, entryId = current.entryId.takeUnless { changed })
    }

    fun addHistory() {
        val profileId = (_state.value as? UiState.Success)?.data?.profile?.profileId ?: return
        val current = _form.value
        if (current.saving || current.text.isBlank()) return
        val entryId = current.entryId ?: "history-${UUID.randomUUID()}"
        _form.value = current.copy(saving = true, entryId = entryId)
        viewModelScope.launch {
            val draft = HealthHistoryDraft(entryId, current.kind, current.text.trim(), RecordSourceKind.USER_DECLARED)
            profiles.saveHealthHistory(profileId, draft, null)
                .onSuccess {
                    _form.value = HistoryForm(kind = current.kind)
                    _message.value = R.string.g1_s01_history_saved
                    retry()
                }
                .onFailure {
                    _form.value = current.copy(saving = false, entryId = entryId)
                    _message.value = errorMessageRes(it)
                }
        }
    }

    /**
     * Access is checked again by C01 on every open. A given [revision] is the one a record was
     * taken from, so no other revision may stand in for it; null means the current one.
     */
    fun openEvidence(documentId: String, revision: Long? = null) {
        val openedFor = auth.currentSession.value.run { uid to activeProfileId }
        evidenceRead?.cancel()
        evidenceRead = viewModelScope.launch {
            val result = documents.revisions(documentId).mapCatching { all ->
                val document = (if (revision == null) all.lastOrNull() else all.firstOrNull { it.revision == revision })
                    ?: throw ContractError.NotFound()
                val stream = documents.openContent(documentId, document.revision).getOrThrow()
                val bytes = withContext(io) { stream.use { it.readBytes() } }
                val text = String(bytes).takeIf { document.mimeType.startsWith("text/") }
                EvidenceView(document, text)
            }
            // mapCatching also swallows cancellation, and the session may have moved on while reading.
            ensureActive()
            if (auth.currentSession.value.run { uid to activeProfileId } != openedFor) return@launch
            result
                .onSuccess { _evidence.value = it }
                .onFailure { _message.value = errorMessageRes(it) }
        }
    }

    fun closeEvidence() {
        evidenceRead?.cancel()
        _evidence.value = null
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
            // The timeline has its own state: a source that is down must not hide the profile or its files.
            val timelineResult = timeline.timeline(TimelineQuery(wanted.profileId))
            ProfileContent(
                profiles = visible,
                profile = wanted,
                history = profiles.healthHistory(wanted.profileId).getOrThrow(),
                documents = documents.documents(DocumentQuery(wanted.profileId)).getOrThrow(),
                timeline = timelineResult.getOrNull()?.items.orEmpty(),
                timelineAvailable = timelineResult.isSuccess,
            )
        }
        _state.value = result.fold(
            onSuccess = { content -> content?.let { UiState.Success(it) } ?: UiState.Empty },
            onFailure = { UiState.Error(errorMessageRes(it)) },
        )
    }

    private inline fun <T> runCatchingContract(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: ContractError) {
            Result.failure(e)
        }
}
