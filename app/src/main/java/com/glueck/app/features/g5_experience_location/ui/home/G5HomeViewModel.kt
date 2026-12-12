package com.glueck.app.features.g5_experience_location.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.SyncConflictItem
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncEngine
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.data.EasyModeManager
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.data.DemoConflictSyncAdapter
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class G5HomeViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val easyModeManager: EasyModeManager,
    private val syncEngine: SyncEngine,
    private val repository: FamilyHomeRepository,
) : ViewModel() {

    private val seq = AtomicLong(0L)
    private val reload = MutableStateFlow(0)

    val session: StateFlow<UserSession> = auth.currentSession
    val easyMode: StateFlow<Boolean> = easyModeManager.easyMode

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
                    if (!signedIn || uid.isBlank()) {
                        flowOf(Triple(false, "", null as String?) to (0 to emptyList<SyncConflictItem>()))
                    } else {
                        combine(
                            syncEngine.observeOutboxForAccount(uid),
                            syncEngine.observeConflictsForAccount(uid),
                            reload,
                        ) { outbox, conflictsList, _ ->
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
                    _conflicts.value = conflictList
                    if (!signedIn) {
                        _showConflictDialog.value = false
                        _state.value = UiState.Error(R.string.g5_error_signed_out)
                        return@collectLatest
                    }
                    val profileId = activeProfile ?: "profile-self-001"
                    repository.loadHomeSnapshot(uid, profileId, pendingCount, conflictList.size)
                        .onSuccess { _state.value = UiState.Success(it) }
                        .onFailure { _state.value = UiState.Error(g5ErrorMessageRes(it)) }
                }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun signIn(role: CareRole) {
        viewModelScope.launch { auth.signInDemo(role) }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }

    fun setEasyMode(enabled: Boolean) {
        easyModeManager.setEasyMode(enabled)
    }

    fun simulateSyncConflict() {
        val current = auth.currentSession.value
        if (!current.isSignedIn || current.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        viewModelScope.launch {
            val opId = "op-demo-conflict-${seq.incrementAndGet()}"
            syncEngine.enqueue(
                SyncOperation(
                    operationId = opId,
                    accountId = current.uid,
                    profileId = current.activeProfileId ?: "profile-self-001",
                    entityType = DemoConflictSyncAdapter.entityType,
                    entityId = "ice-card-01",
                    baseRevision = 1L,
                    payloadJson = "Nhóm máu O+, Dị ứng Penicillin, Hải sản",
                    createdAtEpochMs = System.currentTimeMillis().coerceAtLeast(1L),
                ),
            )
            syncEngine.syncPending(current.uid)
            _showConflictDialog.value = true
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
                        syncEngine.syncPending(current.uid)
                    }
                    _showConflictDialog.value = false
                    _message.value = R.string.g5_s13_conflict_resolved
                }
                .onFailure { _message.value = g5ErrorMessageRes(it) }
            _resolvingAction.value = null
        }
    }
}
