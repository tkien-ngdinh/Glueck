package com.glueck.app.features.g1_profile_comms.ui.offline

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.ProfileSnapshot
import com.glueck.app.features.g1_profile_comms.data.ProfileSnapshotReporter
import com.glueck.app.features.g1_profile_comms.model.G1Simulator
import com.glueck.app.features.g1_profile_comms.model.OfflinePack
import com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository
import com.glueck.app.features.g1_profile_comms.model.PackItem
import com.glueck.app.features.g1_profile_comms.ui.common.errorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OfflinePackContent(
    val profileId: String,
    val documents: List<MedicalDocument>,
    val pack: OfflinePack?,
    /** A newer pack being built while [pack] is still in use. */
    val replacement: OfflinePack? = null,
    /** Set when the sources cannot be listed: no new pack then, but the stored one still opens. */
    @param:StringRes val sourcesError: Int? = null,
)

/** Files the next pack would hold; the summary takes one of [OfflinePackRepository.MAX_FILES]. */
internal fun packFileCount(selected: Set<String>, withSummary: Boolean): Int = selected.size + if (withSummary) 1 else 0

/** [bytes] are the verified content read from the pack; the screen renders images and PDFs from them. */
class OfflineItemView(val item: PackItem, val text: String?, val bytes: ByteArray? = null)

/** S19. Shows the pack of the T01 `activeProfileId`, only to its owner. */
@HiltViewModel
class OfflinePackViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val documents: DocumentRepository,
    private val packs: OfflinePackRepository,
    private val simulator: G1Simulator,
    private val snapshots: ProfileSnapshotReporter,
) : ViewModel() {

    /** Profile named by the route; becomes the active one once, if the account owns it. */
    private var requestedProfileId: String? = savedState["profileId"]
    private val reload = MutableStateFlow(0)

    private val _state = MutableStateFlow<UiState<OfflinePackContent>>(UiState.Loading)
    val state: StateFlow<UiState<OfflinePackContent>> = _state.asStateFlow()

    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    val selected: StateFlow<Set<String>> = _selected.asStateFlow()

    private val _includeSummary = MutableStateFlow(false)

    /** Whether the next pack also takes a PDF summary of the profile as it is now. */
    val includeSummary: StateFlow<Boolean> = _includeSummary.asStateFlow()

    private val _preparingSummary = MutableStateFlow(false)

    /** True while the summary is made and stored, before the pack itself reports progress. */
    val preparingSummary: StateFlow<Boolean> = _preparingSummary.asStateFlow()

    /** Kept until its pack exists, so a retry stores and packs the same summary instead of another one. */
    private var pendingSummary: ProfileSnapshot? = null

    private val _opened = MutableStateFlow<OfflineItemView?>(null)
    val opened: StateFlow<OfflineItemView?> = _opened.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    val canSimulate: Boolean = simulator.isAvailable

    /** Only the owner sees this screen, so the signed-in name is the profile owner's. */
    val owner: UserSession get() = auth.currentSession.value

    private var download: Job? = null

    init {
        viewModelScope.launch {
            var shownFor: Pair<String, String?>? = null
            combine(
                auth.currentSession.map { it.uid to it.activeProfileId }.distinctUntilChanged(),
                reload,
            ) { session, _ -> session }.collectLatest { session ->
                if (session != shownFor) {
                    shownFor = session
                    download?.cancel()
                    _selected.value = emptySet()
                    setIncludeSummary(false)
                    _opened.value = null
                    _message.value = null
                    _state.value = UiState.Loading
                }
                load(session.first, session.second)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun toggle(documentId: String) = _selected.update {
        if (documentId in it) it - documentId else it + documentId
    }

    fun setIncludeSummary(include: Boolean) {
        _includeSummary.value = include
        if (!include) pendingSummary = null
    }

    fun createPack() {
        val content = content() ?: return
        val ids = _selected.value
        val withSummary = _includeSummary.value
        if (ids.isEmpty() && !withSummary) {
            _message.value = R.string.g1_s19_need_selection
            return
        }
        // Checked before the summary is made: it is stored in the profile first and packed after.
        if (packFileCount(ids, withSummary) > OfflinePackRepository.MAX_FILES) {
            _message.value = R.string.g1_s19_too_many
            return
        }
        run {
            if (!withSummary) return@run packs.create(content.profileId, ids)
            createWithSummary(content.profileId, ids)
        }
    }

    private suspend fun createWithSummary(profileId: String, ids: Set<String>): Result<Unit> {
        _preparingSummary.value = true
        val stored = try {
            val summary = pendingSummary?.takeIf { it.profileId == profileId }
                ?: snapshots.render(profileId).getOrElse { return Result.failure(it) }.also { pendingSummary = it }
            snapshots.save(summary).getOrElse { return Result.failure(it) }
        } finally {
            _preparingSummary.value = false
        }
        return packs.create(profileId, ids + stored.documentId).onSuccess {
            setIncludeSummary(false)
            // The summary is a document of the profile now, so the list has one more.
            retry()
        }
    }

    fun resume() {
        val content = content() ?: return
        run { packs.resume(content.profileId) }
    }

    fun deletePack() {
        val content = content() ?: return
        download?.cancel()
        _opened.value = null
        viewModelScope.launch {
            packs.delete(content.profileId).onFailure { _message.value = errorMessageRes(it) }
        }
    }

    fun open(item: PackItem) {
        val content = content() ?: return
        viewModelScope.launch {
            packs.openItem(content.profileId, item)
                .onSuccess {
                    _opened.value = OfflineItemView(item, String(it).takeIf { item.mimeType.startsWith("text/") }, it)
                }
                .onFailure { _message.value = errorMessageRes(it) }
        }
    }

    fun close() {
        _opened.value = null
    }

    fun failNextDownload() {
        simulator.failNextDownload()
        _message.value = R.string.g1_s19_will_fail
    }

    private fun content() = (_state.value as? UiState.Success)?.data

    private fun run(action: suspend () -> Result<Unit>) {
        if (download?.isActive == true) return
        _message.value = null
        download = viewModelScope.launch {
            action().onFailure { _message.value = errorMessageRes(it) }
        }
    }

    private suspend fun load(uid: String, activeProfileId: String?) {
        if (uid.isBlank()) {
            _state.value = UiState.Error(errorMessageRes(ContractError.Unauthenticated()))
            return
        }
        val requested = requestedProfileId.also { requestedProfileId = null }
        if (requested != null && requested != activeProfileId && packs.requireOwner(requested).isSuccess) {
            auth.setActiveProfile(requested)
            return
        }
        val profileId = activeProfileId.orEmpty()
        packs.requireOwner(profileId).onFailure {
            _state.value = UiState.Error(
                if (it is ContractError.Forbidden) R.string.g1_s19_owner_only else errorMessageRes(it),
            )
            return
        }
        val listed = documents.documents(DocumentQuery(profileId))
        val sources = listed.getOrDefault(emptyList())
        val sourcesError = listed.exceptionOrNull()?.let { errorMessageRes(it) }
        // A failed freshness check (offline) must not hide the pack.
        packs.checkFreshness(profileId)
        combine(packs.observePack(profileId), packs.observeReplacement(profileId)) { pack, replacement -> pack to replacement }
            .catch { _state.value = UiState.Error(errorMessageRes(it)) }
            .collect { (pack, replacement) ->
                _state.value = when {
                    pack == null && sourcesError != null -> UiState.Error(sourcesError)
                    else -> UiState.Success(OfflinePackContent(profileId, sources, pack, replacement, sourcesError))
                }
            }
    }
}
