package com.glueck.app.features.g4_care_coordination.ui.shifts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.EngagementStatus
import com.glueck.app.features.g4_care_coordination.model.SupportEngagement
import com.glueck.app.features.g4_care_coordination.model.SupportEngagementRepository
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

enum class ShiftSlotOption {
    MORNING_OVERLAP,
    EVENING_VALID,
}

data class AddShiftFormState(
    val title: String = "Ca tối - Kiểm tra thuốc",
    val slot: ShiftSlotOption = ShiftSlotOption.EVENING_VALID,
    val saving: Boolean = false,
)

@HiltViewModel
class SupportShiftsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: SupportEngagementRepository,
) : ViewModel() {

    private val engagementId: String = savedState["engagementId"] ?: "eng-01"
    private val reload = MutableStateFlow(0)

    private val _state = MutableStateFlow<UiState<SupportEngagement>>(UiState.Loading)
    val state: StateFlow<UiState<SupportEngagement>> = _state.asStateFlow()

    private val _form = MutableStateFlow(AddShiftFormState())
    val form: StateFlow<AddShiftFormState> = _form.asStateFlow()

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

    fun updateForm(
        title: String = _form.value.title,
        slot: ShiftSlotOption = _form.value.slot,
    ) {
        _form.value = _form.value.copy(title = title, slot = slot)
    }

    fun updateEngagementStatus(status: EngagementStatus) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        viewModelScope.launch {
            repository.updateEngagementStatus(session.uid, engagementId, status)
                .onSuccess {
                    _message.value = R.string.g4_s10_status_updated
                    retry()
                }
                .onFailure { _message.value = g4ErrorMessageRes(it) }
        }
    }

    fun addShift() {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val current = _form.value
        val engagement = (_state.value as? UiState.Success)?.data ?: return
        val baseStart = engagement.shifts.firstOrNull()?.startEpochMillis ?: System.currentTimeMillis()
        val (startMillis, endMillis, startLabel, endLabel) = when (current.slot) {
            ShiftSlotOption.MORNING_OVERLAP -> {
                ShiftWindow(baseStart + 30 * 60_000L, baseStart + 120 * 60_000L, "08:30", "10:00")
            }
            ShiftSlotOption.EVENING_VALID -> {
                val maxEnd = engagement.shifts.maxOfOrNull { it.endEpochMillis } ?: baseStart
                ShiftWindow(maxEnd + 3_600_000L, maxEnd + 3 * 3_600_000L, "19:00", "21:00")
            }
        }
        _form.value = current.copy(saving = true)

        viewModelScope.launch {
            repository.addShift(
                actorId = session.uid,
                engagementId = engagement.engagementId,
                title = current.title,
                startEpochMillis = startMillis,
                endEpochMillis = endMillis,
                startLabel = startLabel,
                endLabel = endLabel,
                assignedToAccountId = engagement.helperId.ifBlank { FakeAccessChecker.ACTOR_EXTERNAL_HELPER },
            ).onSuccess {
                _form.value = current.copy(saving = false)
                _message.value = R.string.g4_s10_shift_added
                retry()
            }.onFailure { err ->
                _form.value = current.copy(saving = false)
                _message.value = g4ErrorMessageRes(err)
            }
        }
    }

    private suspend fun load(uid: String) {
        repository.loadEngagement(uid, engagementId)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(g4ErrorMessageRes(it)) }
    }

    private data class ShiftWindow(
        val startMillis: Long,
        val endMillis: Long,
        val startLabel: String,
        val endLabel: String,
    )
}
