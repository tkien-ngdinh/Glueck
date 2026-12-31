package com.glueck.app.features.g5_experience_location.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.SyncConflictItem
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncEngine
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.data.EasyModeManager
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.data.FirestoreEmergencyCardSyncAdapter
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
import com.glueck.app.features.g5_experience_location.widget.GlueckWidgetCoordinator
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class G5HomeViewModel internal constructor(
    private val auth: AuthRepository,
    overrideEasyMode: StateFlow<Boolean>,
    private val onSetEasyMode: (Boolean) -> Unit,
    private val syncEngine: SyncEngine,
    private val repository: FamilyHomeRepository,
    private val accessChecker: AccessChecker,
    private val widgetCoordinator: GlueckWidgetCoordinator? = null,
) : ViewModel() {

    @Inject
    constructor(
        auth: AuthRepository,
        easyModeManager: EasyModeManager,
        syncEngine: SyncEngine,
        repository: FamilyHomeRepository,
        accessChecker: AccessChecker,
        widgetCoordinator: GlueckWidgetCoordinator,
    ) : this(
        auth = auth,
        overrideEasyMode = easyModeManager.easyMode,
        onSetEasyMode = { easyModeManager.setEasyMode(it) },
        syncEngine = syncEngine,
        repository = repository,
        accessChecker = accessChecker,
        widgetCoordinator = widgetCoordinator,
    )

    private val seq = AtomicLong(0L)
    private val reload = MutableStateFlow(0)
    private var lastObservedSessionKey: Pair<String, String?>? = null
    private var lastFailedProfileSyncKey: Pair<String, String>? = null

    val session: StateFlow<UserSession> = auth.currentSession
    val easyMode: StateFlow<Boolean> = overrideEasyMode

    private val _state = MutableStateFlow<UiState<FamilyHomeSnapshot>>(UiState.Loading)
    val state: StateFlow<UiState<FamilyHomeSnapshot>> = _state.asStateFlow()

    private val _conflicts = MutableStateFlow<List<SyncConflictItem>>(emptyList())
    val conflicts: StateFlow<List<SyncConflictItem>> = _conflicts.asStateFlow()

    private val _showConflictDialog = MutableStateFlow(false)
    val showConflictDialog: StateFlow<Boolean> = _showConflictDialog.asStateFlow()

    private val _resolvingAction = MutableStateFlow<SyncConflictResolution?>(null)
    val resolvingAction: StateFlow<SyncConflictResolution?> = _resolvingAction.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            auth.currentSession
                .map { Triple(it.isSignedIn, it.uid, it.activeProfileId) }
                .distinctUntilChanged()
                .flatMapLatest { (signedIn, uid, activeProfile) ->
                    val nextKey = if (signedIn && uid.isNotBlank()) uid to activeProfile else null
                    if (nextKey != lastObservedSessionKey) {
                        lastObservedSessionKey = nextKey
                        _showConflictDialog.value = false
                        _message.value = null
                        _state.value = if (signedIn && uid.isNotBlank()) {
                            UiState.Loading
                        } else {
                            _conflicts.value = emptyList()
                            UiState.Error(R.string.g5_error_signed_out)
                        }
                    }
                    if (!signedIn || uid.isBlank()) {
                        flowOf(Triple(false, "", null as String?) to (0 to emptyList<SyncConflictItem>()))
                    } else {
                        val accessChanges = accessChecker.observeAccessChanged(uid)
                            .map { Unit }
                            .onStart { emit(Unit) }
                        combine(
                            syncEngine.observeOutboxForAccount(uid),
                            syncEngine.observeConflictsForAccount(uid),
                            accessChanges,
                            reload,
                        ) { outbox, conflictsList, _, _ ->
                            val activePendingCount = outbox.count {
                                it.status == SyncOutboxStatus.PENDING || it.status == SyncOutboxStatus.IN_FLIGHT
                            }
                            Triple(true, uid, activeProfile) to (activePendingCount to conflictsList)
                        }
                    }
                }
                .collectLatest { (sessionTriple, syncInfo) ->
                    val (signedIn, uid, activeProfile) = sessionTriple
                    val (pendingCount, conflictList) = syncInfo
                    if (!signedIn) {
                        _showConflictDialog.value = false
                        _conflicts.value = emptyList()
                        _state.value = UiState.Error(R.string.g5_error_signed_out)
                        return@collectLatest
                    }
                    _conflicts.value = conflictList
                    val profileId = activeProfile.orEmpty()
                    repository.loadHomeSnapshot(uid, profileId, pendingCount, conflictList.size)
                        .onSuccess { snapshot ->
                            val resolvedId = snapshot.profileId
                            val shouldSyncActiveProfile = resolvedId.isNotBlank() &&
                                resolvedId != activeProfile &&
                                lastFailedProfileSyncKey != (uid to resolvedId)
                            if (shouldSyncActiveProfile && snapshot.availableProfiles.any { it.profileId == resolvedId }) {
                                val syncRes = auth.setActiveProfileFor(uid, resolvedId)
                                if (syncRes.isSuccess) {
                                    lastFailedProfileSyncKey = null
                                    return@onSuccess
                                }
                                lastFailedProfileSyncKey = uid to resolvedId
                            }
                            _state.value = UiState.Success(snapshot)
                            runCatching { widgetCoordinator?.refreshAllWidgets() }
                        }
                        .onFailure { _state.value = UiState.Error(g5ErrorMessageRes(it)) }
                }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun selectProfile(profileId: String) {
        val current = auth.currentSession.value
        if (!current.isSignedIn || current.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        if (profileId.isBlank() || profileId == current.activeProfileId) return
        _showConflictDialog.value = false
        _state.value = UiState.Loading
        viewModelScope.launch {
            auth.setActiveProfileFor(current.uid, profileId)
                .onFailure { _message.value = g5ErrorMessageRes(it) }
        }
    }

    fun signIn(role: CareRole) {
        viewModelScope.launch { auth.signInDemo(role) }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }

    fun setEasyMode(enabled: Boolean) {
        onSetEasyMode(enabled)
    }

    fun syncNow() {
        val current = auth.currentSession.value
        if (!current.isSignedIn || current.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        viewModelScope.launch {
            syncEngine.syncPending(current.uid)
                .onSuccess { batch ->
                    when {
                        batch.conflictCount > 0 || _conflicts.value.isNotEmpty() -> {
                            _showConflictDialog.value = true
                        }
                        batch.forbiddenCount > 0 -> {
                            _message.value = R.string.g5_error_forbidden
                        }
                        batch.retryableCount > 0 -> {
                            _message.value = R.string.g5_s13_conflict_queued_retry
                        }
                        else -> {
                            _message.value = R.string.g5_s13_sync_card_synced
                            runCatching { widgetCoordinator?.refreshAllWidgets() }
                        }
                    }
                }
                .onFailure { err ->
                    _message.value = g5ErrorMessageRes(err)
                }
        }
    }

    fun simulateSyncConflict() {
        val current = auth.currentSession.value
        if (!current.isSignedIn || current.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        viewModelScope.launch {
            val opId = "op-ice-conflict-${System.currentTimeMillis()}-${seq.incrementAndGet()}"
            val profileId = current.activeProfileId ?: "profile-self-001"
            syncEngine.enqueue(
                SyncOperation(
                    operationId = opId,
                    accountId = current.uid,
                    profileId = profileId,
                    entityType = FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE,
                    entityId = SYNC_CONFLICT_ENTITY_ID,
                    baseRevision = 0L,
                    payloadJson = "Nhóm máu O+, Dị ứng Penicillin, Hải sản",
                    createdAtEpochMs = System.currentTimeMillis().coerceAtLeast(1L),
                ),
            )
            val batch = syncEngine.syncPending(current.uid).getOrNull()
            if ((batch?.conflictCount ?: 0) > 0 || _conflicts.value.isNotEmpty()) {
                _showConflictDialog.value = true
            }
        }
    }

    fun openConflictDialog() {
        if (_conflicts.value.isNotEmpty()) {
            _showConflictDialog.value = true
        }
    }

    fun dismissConflictDialog() {
        _showConflictDialog.value = false
    }

    fun resolveConflict(operationId: String, resolution: SyncConflictResolution) {
        val current = auth.currentSession.value
        if (!current.isSignedIn) return
        _resolvingAction.value = resolution
        viewModelScope.launch {
            syncEngine.resolveConflict(operationId, resolution)
                .onSuccess {
                    if (resolution == SyncConflictResolution.KEEP_LOCAL) {
                        val batchResult = syncEngine.syncPending(current.uid)
                        batchResult.onSuccess { batch ->
                            when {
                                batch.conflictCount > 0 -> {
                                    _showConflictDialog.value = true
                                    _message.value = R.string.g5_s13_conflict_still_open
                                }
                                batch.forbiddenCount > 0 -> {
                                    _showConflictDialog.value = false
                                    _message.value = R.string.g5_error_forbidden
                                }
                                batch.retryableCount > 0 -> {
                                    _showConflictDialog.value = false
                                    _message.value = R.string.g5_s13_conflict_queued_retry
                                }
                                else -> {
                                    _showConflictDialog.value = false
                                    _message.value = R.string.g5_s13_conflict_resolved
                                }
                            }
                        }.onFailure { err ->
                            _showConflictDialog.value = false
                            _message.value = g5ErrorMessageRes(err)
                        }
                    } else {
                        _showConflictDialog.value = false
                        _message.value = R.string.g5_s13_conflict_resolved
                    }
                }
                .onFailure { _message.value = g5ErrorMessageRes(it) }
            _resolvingAction.value = null
        }
    }

    companion object {
        const val SYNC_CONFLICT_ENTITY_ID = "ice-card-sync"
    }
}
