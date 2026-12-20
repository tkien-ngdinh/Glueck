package com.glueck.app.features.g5_experience_location.ui.emergency

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.model.EmergencyCardUpdate
import com.glueck.app.features.g5_experience_location.model.EmergencyContact
import com.glueck.app.features.g5_experience_location.model.ShortEmergencyCard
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

    private val _allergiesShared = MutableStateFlow(true)
    val allergiesShared: StateFlow<Boolean> = _allergiesShared.asStateFlow()

    private val _medsShared = MutableStateFlow(true)
    val medsShared: StateFlow<Boolean> = _medsShared.asStateFlow()

    private val _minimalShare = MutableStateFlow(false)
    val minimalShare: StateFlow<Boolean> = _minimalShare.asStateFlow()

    private val _showSourceDialog = MutableStateFlow(false)
    val showSourceDialog: StateFlow<Boolean> = _showSourceDialog.asStateFlow()

    private val _showEditDialog = MutableStateFlow(false)
    val showEditDialog: StateFlow<Boolean> = _showEditDialog.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _shortCardPreview = MutableStateFlow<ShortEmergencyCard?>(null)
    val shortCardPreview: StateFlow<ShortEmergencyCard?> = _shortCardPreview.asStateFlow()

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

    fun setAllergiesShared(enabled: Boolean) {
        _allergiesShared.value = enabled
    }

    fun setMedsShared(enabled: Boolean) {
        _medsShared.value = enabled
    }

    fun setMinimalShare(enabled: Boolean) {
        _minimalShare.value = enabled
    }

    fun setLockScreenShareEnabled(enabled: Boolean) {
        if (_isSaving.value) return
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        val profileId = resolveProfileId(session.activeProfileId)
        _isSaving.value = true
        viewModelScope.launch {
            try {
                repository.setLockScreenShareEnabled(session.uid, profileId, enabled)
                    .onSuccess { updated ->
                        _state.value = UiState.Success(updated)
                    }
                    .onFailure { _message.value = g5ErrorMessageRes(it) }
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun openEditDialog() {
        _showEditDialog.value = true
    }

    fun closeEditDialog() {
        _showEditDialog.value = false
    }

    fun saveCardEdits(
        displayName: String,
        bloodType: String,
        allergiesText: String,
        conditionsText: String,
        contactName: String,
        contactPhone: String,
    ) {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _message.value = R.string.g5_error_signed_out
            return
        }
        val current = (_state.value as? UiState.Success)?.data
        val profileId = resolveProfileId(session.activeProfileId)
        val allergies = allergiesText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val conditions = conditionsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val contacts = buildList {
            if (contactName.isNotBlank() || contactPhone.isNotBlank()) {
                add(
                    EmergencyContact(
                        name = contactName.trim(),
                        relation = current?.contacts?.firstOrNull()?.relation.orEmpty(),
                        phone = contactPhone.trim(),
                    ),
                )
            }
            current?.contacts?.drop(1)?.let { addAll(it) }
        }

        _isSaving.value = true
        viewModelScope.launch {
            repository.saveEmergencyCard(
                actorId = session.uid,
                update = EmergencyCardUpdate(
                    profileId = profileId,
                    displayName = displayName.trim().ifEmpty { current?.displayName.orEmpty() },
                    bloodType = bloodType.trim(),
                    allergies = allergies,
                    conditions = conditions,
                    contacts = contacts,
                    lockScreenShareEnabled = current?.lockScreenShareEnabled ?: false,
                ),
            ).onSuccess { updated ->
                _state.value = UiState.Success(updated)
                _showEditDialog.value = false
                _message.value = R.string.g5_s12_save_success
            }.onFailure { err ->
                _message.value = g5ErrorMessageRes(err)
            }
            _isSaving.value = false
        }
    }

    fun openSource() {
        _showSourceDialog.value = true
    }

    fun closeSource() {
        _showSourceDialog.value = false
    }

    /**
     * Generates and opens a fixture short emergency card (C12) while waiting for #76's renderer.
     */
    fun exportAndOpenShortCard() {
        val snapshot = (_state.value as? UiState.Success)?.data ?: return
        val lines = buildList {
            add("Họ tên: ${snapshot.displayName}")
            add("Nhóm máu: ${snapshot.bloodType}")
            if (_allergiesShared.value && snapshot.allergies.isNotEmpty()) {
                add("Dị ứng: ${snapshot.allergies.joinToString(", ")}")
            }
            if (!_minimalShare.value && snapshot.conditions.isNotEmpty()) {
                add("Bệnh nền: ${snapshot.conditions.joinToString(", ")}")
            }
            if (_medsShared.value && snapshot.activeMedications.isNotEmpty()) {
                add("Thuốc đang dùng: ${snapshot.activeMedications.joinToString("; ")}")
            }
            if (!_minimalShare.value && !snapshot.latestVitalsSummary.isNullOrBlank()) {
                add("Chỉ số gần nhất: ${snapshot.latestVitalsSummary}")
            }
            snapshot.contacts.firstOrNull()?.let { contact ->
                add("Liên hệ khẩn cấp: ${contact.name} (${contact.phone})")
            }
        }
        _shortCardPreview.value = ShortEmergencyCard(
            profileId = snapshot.profileId,
            title = snapshot.displayName,
            subtitle = if (_minimalShare.value) "Bản chia sẻ tối thiểu (fixture C12)" else "Bản ngắn thẻ khẩn cấp (fixture C12)",
            summaryLines = lines,
            isStaleSource = snapshot.isStaleSource,
            sourceUpdatedAtEpochMillis = snapshot.sourceUpdatedAtEpochMillis,
        )
    }

    fun closeShortCardPreview() {
        _shortCardPreview.value = null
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
