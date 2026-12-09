package com.glueck.app.features.g4_care_coordination.ui.care

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.CarePlanSnapshot
import com.glueck.app.features.g4_care_coordination.model.CareTasksHandoffRepository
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

data class CareTaskFormState(
    val title: String = "",
    val dueAtLabel: String = "19:00",
    val saving: Boolean = false,
)

data class HandoffFormState(
    val summary: String = "",
    val sourceLabel: String = "Ca tối - Người thân",
    val saving: Boolean = false,
)

@HiltViewModel
class CareTasksHandoffViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: CareTasksHandoffRepository,
) : ViewModel() {

    private val requestedProfileId: String? = savedState["profileId"]
    private val reload = MutableStateFlow(0)

    private val _state = MutableStateFlow<UiState<CarePlanSnapshot>>(UiState.Loading)
    val state: StateFlow<UiState<CarePlanSnapshot>> = _state.asStateFlow()

    private val _taskForm = MutableStateFlow(CareTaskFormState())
    val taskForm: StateFlow<CareTaskFormState> = _taskForm.asStateFlow()

    private val _handoffForm = MutableStateFlow(HandoffFormState())
    val handoffForm: StateFlow<HandoffFormState> = _handoffForm.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                auth.currentSession.map { Triple(it.isSignedIn, it.uid, it.activeProfileId) }.distinctUntilChanged(),
                reload,
            ) { session, _ -> session }.collectLatest { (signedIn, uid, activeProfile) ->
                if (!signedIn || uid.isBlank()) {
                    _state.value = UiState.Error(R.string.g4_error_signed_out)
                    return@collectLatest
                }
                load(uid, activeProfile)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun updateTaskForm(
        title: String = _taskForm.value.title,
        dueAtLabel: String = _taskForm.value.dueAtLabel,
    ) {
        _taskForm.value = _taskForm.value.copy(title = title, dueAtLabel = dueAtLabel)
    }

    fun updateHandoffForm(
        summary: String = _handoffForm.value.summary,
        sourceLabel: String = _handoffForm.value.sourceLabel,
    ) {
        _handoffForm.value = _handoffForm.value.copy(summary = summary, sourceLabel = sourceLabel)
    }

    fun cycleTaskStatus(taskId: String) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val profileId = resolveProfileId(session.activeProfileId)
        viewModelScope.launch {
            repository.cycleTaskStatus(session.uid, profileId, taskId)
                .onSuccess { retry() }
                .onFailure { _message.value = g4ErrorMessageRes(it) }
        }
    }

    fun addTask() {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val current = _taskForm.value
        if (current.title.isBlank()) return
        val profileId = resolveProfileId(session.activeProfileId)
        _taskForm.value = current.copy(saving = true)

        viewModelScope.launch {
            repository.addTask(
                actorId = session.uid,
                profileId = profileId,
                title = current.title,
                assigneeId = session.uid,
                dueAtLabel = current.dueAtLabel,
            ).onSuccess {
                _taskForm.value = CareTaskFormState()
                _message.value = R.string.g4_s09_task_added
                retry()
            }.onFailure { err ->
                _taskForm.value = _taskForm.value.copy(saving = false)
                _message.value = g4ErrorMessageRes(err)
            }
        }
    }

    /** Append-only: appends a new handoff entry without modifying or deleting any existing entry. */
    fun appendHandoff() {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val current = _handoffForm.value
        if (current.summary.isBlank()) return
        val profileId = resolveProfileId(session.activeProfileId)
        _handoffForm.value = current.copy(saving = true)

        viewModelScope.launch {
            repository.appendHandoff(
                actorId = session.uid,
                profileId = profileId,
                summary = current.summary,
                sourceLabel = current.sourceLabel,
            ).onSuccess {
                _handoffForm.value = HandoffFormState(sourceLabel = current.sourceLabel)
                _message.value = R.string.g4_s09_handoff_appended
                retry()
            }.onFailure { err ->
                _handoffForm.value = _handoffForm.value.copy(saving = false)
                _message.value = g4ErrorMessageRes(err)
            }
        }
    }

    private suspend fun load(uid: String, activeProfileId: String?) {
        val profileId = resolveProfileId(activeProfileId)
        repository.loadCarePlan(uid, profileId)
            .onSuccess { snapshot ->
                _state.value = if (snapshot.tasks.isEmpty() && snapshot.handoffs.isEmpty()) {
                    UiState.Empty
                } else {
                    UiState.Success(snapshot)
                }
            }
            .onFailure { _state.value = UiState.Error(g4ErrorMessageRes(it)) }
    }

    private fun resolveProfileId(activeProfileId: String?): String {
        val requested = requestedProfileId?.takeIf { it.isNotBlank() && it != "profile-grandpa-01" }
        return requested ?: activeProfileId ?: FakeAccessChecker.DEFAULT_PROFILE_ID
    }
}
