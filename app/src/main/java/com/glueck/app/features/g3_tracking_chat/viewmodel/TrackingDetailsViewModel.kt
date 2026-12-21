package com.glueck.app.features.g3_tracking_chat.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g3_tracking_chat.data.AndroidStepSensor
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.LiveTrackingRepository
import com.glueck.app.features.g3_tracking_chat.data.TrackingSources
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

internal sealed interface StepRecording {
    data object Idle : StepRecording
    data object Unavailable : StepRecording
    data object PermissionRequired : StepRecording
    data class Active(val count: Int) : StepRecording
    data class Pending(val count: Int, val saving: Boolean, val error: Throwable? = null) : StepRecording
}

@HiltViewModel
internal class TrackingDetailsViewModel @Inject constructor(
    val tracking: LiveTrackingRepository,
    val sources: TrackingSources,
    private val stepSensor: AndroidStepSensor,
    private val auth: AuthRepository,
) : ViewModel() {
    private data class StepSave(val target: G3Target, val id: UUID, val count: Int, val endedAt: Long)

    private val mutableRecording = MutableStateFlow<StepRecording>(StepRecording.Idle)
    val recording = mutableRecording.asStateFlow()
    private var collector: Job? = null
    private var recordingTarget: G3Target? = null
    private var pending: StepSave? = null
    private var savingJob: Job? = null

    init {
        viewModelScope.launch {
            auth.currentSession.collect { session ->
                val target = recordingTarget ?: pending?.target
                if (target != null && !session.matches(target)) {
                    savingJob?.cancel()
                    savingJob = null
                    clearSteps()
                }
            }
        }
    }

    private fun UserSession.matches(target: G3Target): Boolean =
        isSignedIn && uid == target.accountId && activeProfileId == target.profileId

    fun startSteps(target: G3Target) {
        if (!auth.currentSession.value.matches(target)) return
        if (collector?.isActive == true || pending != null || savingJob?.isActive == true) return
        if (!stepSensor.available) {
            mutableRecording.value = StepRecording.Unavailable
            return
        }
        if (!stepSensor.hasPermission) {
            mutableRecording.value = StepRecording.PermissionRequired
            return
        }
        recordingTarget = target
        mutableRecording.value = StepRecording.Active(0)
        collector = viewModelScope.launch {
            stepSensor.observeSession().catch {
                recordingTarget = null
                mutableRecording.value =
                    if (stepSensor.hasPermission) StepRecording.Unavailable else StepRecording.PermissionRequired
            }.collect { mutableRecording.value = StepRecording.Active(it) }
        }
    }

    fun finishSteps() {
        val state = mutableRecording.value as? StepRecording.Active ?: return
        val target = recordingTarget ?: return
        collector?.cancel()
        collector = null
        recordingTarget = null
        if (state.count == 0) {
            mutableRecording.value = StepRecording.Idle
            return
        }
        pending = StepSave(target, UUID.randomUUID(), state.count, System.currentTimeMillis())
        mutableRecording.value = StepRecording.Pending(state.count, saving = false)
    }

    fun saveSteps(target: G3Target) {
        val draft = pending ?: return
        if (savingJob?.isActive == true) return
        if (draft.target != target) {
            mutableRecording.value = StepRecording.Pending(draft.count, false, ContractError.Forbidden())
            return
        }
        mutableRecording.value = StepRecording.Pending(draft.count, saving = true)
        savingJob = viewModelScope.launch {
            tracking.recordStepSession(target, draft.id, draft.count, draft.endedAt)
                .onSuccess {
                    pending = null
                    mutableRecording.value = StepRecording.Idle
                }.onFailure {
                    mutableRecording.value = StepRecording.Pending(draft.count, saving = false, error = it)
                }
        }
    }

    fun discardSteps() {
        if (savingJob?.isActive == true) return
        clearSteps()
    }

    private fun clearSteps() {
        collector?.cancel()
        collector = null
        recordingTarget = null
        pending = null
        mutableRecording.value = StepRecording.Idle
    }
}
