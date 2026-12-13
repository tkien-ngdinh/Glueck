package com.glueck.app.features.g5_experience_location.ui.emergency

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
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

@HiltViewModel
class EmergencyCardViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: EmergencyCardRepository,
) : ViewModel() {

    private val requestedProfileId: String? = savedState["profileId"]
    private val reload = MutableStateFlow(0)

    private val _simulateStale = MutableStateFlow(false)
    val simulateStale: StateFlow<Boolean> = _simulateStale.asStateFlow()

    private val _state = MutableStateFlow<UiState<EmergencyCardSnapshot>>(UiState.Loading)
    val state: StateFlow<UiState<EmergencyCardSnapshot>> = _state.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                auth.currentSession.map { Triple(it.isSignedIn, it.uid, it.activeProfileId) }.distinctUntilChanged(),
                _simulateStale,
                reload,
            ) { session, stale, _ -> session to stale }.collectLatest { (session, stale) ->
                val (signedIn, uid, activeProfile) = session
                if (!signedIn || uid.isBlank()) {
                    _state.value = UiState.Error(R.string.g5_error_signed_out)
                    return@collectLatest
                }
                load(uid, activeProfile, stale)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun toggleSimulateStale() {
        _simulateStale.update { !it }
    }

    fun triggerEmergencyCall115() {
        _message.value = R.string.g5_s12_call_115_triggered
    }

    private suspend fun load(uid: String, activeProfileId: String?, simulateStale: Boolean) {
        val profileId = resolveProfileId(activeProfileId)
        repository.loadEmergencyCard(uid, profileId, simulateStale)
            .onSuccess { _state.value = UiState.Success(it) }
            .onFailure { _state.value = UiState.Error(g5ErrorMessageRes(it)) }
    }

    private fun resolveProfileId(activeProfileId: String?): String {
        val requested = requestedProfileId?.takeIf { it.isNotBlank() && it != "profile-grandpa-01" }
        return requested ?: activeProfileId ?: "profile-self-001"
    }
}
