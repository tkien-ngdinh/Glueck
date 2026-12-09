package com.glueck.app.features.g4_care_coordination.ui.replacement

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRepository
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRequest
import com.glueck.app.features.g4_care_coordination.ui.common.g4ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReplacementFormState(
    val reason: String = "",
    val candidateHelperId: String = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
    val submitting: Boolean = false,
)

@HiltViewModel
class ShiftReplacementViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: ShiftReplacementRepository,
) : ViewModel() {

    private val requestId: String? = savedState["requestId"]
    private val reload = MutableStateFlow(0)

    private val _state = MutableStateFlow<UiState<List<ShiftReplacementRequest>>>(UiState.Loading)
    val state: StateFlow<UiState<List<ShiftReplacementRequest>>> = _state.asStateFlow()

    private val _form = MutableStateFlow(ReplacementFormState())
    val form: StateFlow<ReplacementFormState> = _form.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                auth.currentSession.map { it.isSignedIn to it.uid }.distinctUntilChanged(),
                reload,
            ) { session, _ -> session }.collectLatest { (signedIn, uid) ->
                if (!signedIn || uid.isBlank()) {
                    _state.value = UiState.Error(R.string.g4_error_signed_out)
                    return@collectLatest
                }
                load(uid)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun updateReason(reason: String) {
        _form.value = _form.value.copy(reason = reason)
    }

    fun updateCandidate(candidateHelperId: String) {
        _form.value = _form.value.copy(candidateHelperId = candidateHelperId)
    }

    fun submitReplacementRequest() {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val current = _form.value
        if (current.reason.isBlank()) return
        _form.value = current.copy(submitting = true)

        viewModelScope.launch {
            repository.createReplacementRequest(
                actorId = session.uid,
                engagementId = "eng-01",
                shiftId = "shift-01",
                shiftTitle = "Ca sáng - Hỗ trợ sinh hoạt",
                shiftTimeLabel = "08:00 - 12:00",
                candidateHelperId = current.candidateHelperId,
                reason = current.reason,
            ).onSuccess {
                _form.value = ReplacementFormState(candidateHelperId = current.candidateHelperId)
                _message.value = R.string.g4_s23_created_ok
                retry()
            }.onFailure { err ->
                _form.value = current.copy(submitting = false)
                _message.value = g4ErrorMessageRes(err)
            }
        }
    }

    fun respond(requestId: String, accept: Boolean) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        viewModelScope.launch {
            repository.respondToReplacement(session.uid, requestId, accept)
                .onSuccess {
                    _message.value = R.string.g4_s23_updated_ok
                    retry()
                }
                .onFailure { _message.value = g4ErrorMessageRes(it) }
        }
    }

    fun cancel(requestId: String) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        viewModelScope.launch {
            repository.cancelReplacement(session.uid, requestId)
                .onSuccess {
                    _message.value = R.string.g4_s23_updated_ok
                    retry()
                }
                .onFailure { _message.value = g4ErrorMessageRes(it) }
        }
    }

    private suspend fun load(uid: String) {
        repository.loadReplacements(uid, requestId)
            .onSuccess { list ->
                _state.value = if (list.isEmpty()) UiState.Empty else UiState.Success(list)
            }
            .onFailure { _state.value = UiState.Error(g4ErrorMessageRes(it)) }
    }
}
