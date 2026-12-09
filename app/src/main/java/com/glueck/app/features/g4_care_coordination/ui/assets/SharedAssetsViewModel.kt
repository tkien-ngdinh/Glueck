package com.glueck.app.features.g4_care_coordination.ui.assets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.model.AssetCondition
import com.glueck.app.features.g4_care_coordination.model.SharedAsset
import com.glueck.app.features.g4_care_coordination.model.SharedAssetRepository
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

data class QrHandoverFormState(
    val qrCode: String = "GLUECK-ASSET-02",
    val condition: AssetCondition = AssetCondition.GOOD,
    val note: String = "",
    val submitting: Boolean = false,
)

@HiltViewModel
class SharedAssetsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: SharedAssetRepository,
) : ViewModel() {

    private val householdId: String = savedState["householdId"] ?: "household-01"
    private val reload = MutableStateFlow(0)

    private val _state = MutableStateFlow<UiState<List<SharedAsset>>>(UiState.Loading)
    val state: StateFlow<UiState<List<SharedAsset>>> = _state.asStateFlow()

    private val _form = MutableStateFlow(QrHandoverFormState())
    val form: StateFlow<QrHandoverFormState> = _form.asStateFlow()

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
        qrCode: String = _form.value.qrCode,
        condition: AssetCondition = _form.value.condition,
        note: String = _form.value.note,
    ) {
        _form.value = _form.value.copy(qrCode = qrCode, condition = condition, note = note)
    }

    fun reserveAsset(assetId: String) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        viewModelScope.launch {
            repository.reserveAsset(session.uid, householdId, assetId)
                .onSuccess {
                    _message.value = R.string.g4_s22_reserve_ok
                    retry()
                }
                .onFailure { _message.value = g4ErrorMessageRes(it) }
        }
    }

    fun submitQrHandover() {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _message.value = R.string.g4_error_signed_out
            return
        }
        val current = _form.value
        if (current.qrCode.isBlank()) return
        _form.value = current.copy(submitting = true)

        viewModelScope.launch {
            repository.simulateQrHandover(
                actorId = session.uid,
                householdId = householdId,
                qrCode = current.qrCode,
                condition = current.condition,
                note = current.note,
            ).onSuccess {
                _form.value = current.copy(note = "", submitting = false)
                _message.value = R.string.g4_s22_handover_ok
                retry()
            }.onFailure { err ->
                _form.value = current.copy(submitting = false)
                _message.value = g4ErrorMessageRes(err)
            }
        }
    }

    private suspend fun load(uid: String) {
        repository.loadAssets(uid, householdId)
            .onSuccess { list ->
                _state.value = if (list.isEmpty()) UiState.Empty else UiState.Success(list)
            }
            .onFailure { _state.value = UiState.Error(g4ErrorMessageRes(it)) }
    }
}
