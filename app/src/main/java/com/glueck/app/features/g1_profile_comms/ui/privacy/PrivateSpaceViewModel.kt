package com.glueck.app.features.g1_profile_comms.ui.privacy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.AiCleanupReport
import com.glueck.app.core.contracts.AiDataCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.model.Mood
import com.glueck.app.features.g1_profile_comms.model.PrivateNote
import com.glueck.app.features.g1_profile_comms.model.PrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.ui.common.errorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed interface PrivateSpaceContent {
    data object Locked : PrivateSpaceContent

    data class Unlocked(val notes: List<PrivateNote>, val aiConsent: Boolean) : PrivateSpaceContent
}

data class NoteForm(
    /** Non-null while editing an existing note, or while a failed save is being retried. */
    val noteId: String? = null,
    val text: String = "",
    val mood: Mood = Mood.OKAY,
)

/** S16. Plain text exists only while unlocked; locking drops it from the state. */
@HiltViewModel
class PrivateSpaceViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val repository: PrivateSpaceRepository,
    private val aiData: AiDataCleanupRegistry,
) : ViewModel() {

    private val _state = MutableStateFlow<UiState<PrivateSpaceContent>>(UiState.Loading)
    val state: StateFlow<UiState<PrivateSpaceContent>> = _state.asStateFlow()

    private val _form = MutableStateFlow(NoteForm())
    val form: StateFlow<NoteForm> = _form.asStateFlow()

    private val _authPrompt = MutableStateFlow(false)
    val authPrompt: StateFlow<Boolean> = _authPrompt.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    /** Result of the last "erase AI data", until the space locks. */
    private val _aiCleanup = MutableStateFlow<AiCleanupReport?>(null)
    val aiCleanup: StateFlow<AiCleanupReport?> = _aiCleanup.asStateFlow()

    private var clearingAiData = false

    /** Whether the screen must ask the device (BiometricPrompt) instead of the demo dialog. */
    val deviceAuth: Boolean = repository.requiresDeviceAuth

    /** Named under the title; the notes belong to the signed-in account. */
    val owner: UserSession get() = auth.currentSession.value

    private var loading: Job? = null

    /** Bumped by every lock, so a read that was already running cannot reopen the notes. */
    private var lockGeneration = 0

    init {
        viewModelScope.launch {
            auth.currentSession.map { it.uid }.distinctUntilChanged().collectLatest { uid ->
                lock()
                _message.value = null
                if (uid.isBlank()) {
                    _state.value = UiState.Error(errorMessageRes(ContractError.Unauthenticated()))
                }
            }
        }
    }

    fun retry() = lock()

    fun requestUnlock() {
        if (!auth.currentSession.value.isSignedIn) return
        _message.value = null
        _authPrompt.value = true
    }

    /** Cancelling or failing authentication keeps the space locked. */
    fun onAuthResult(success: Boolean) {
        if (!_authPrompt.value) return
        _authPrompt.value = false
        if (success) refresh() else _message.value = R.string.g1_s16_auth_cancelled
    }

    /** The device has no biometric or screen lock to ask: the notes stay locked. */
    fun onAuthUnavailable() {
        if (!_authPrompt.value) return
        _authPrompt.value = false
        _message.value = R.string.g1_s16_auth_unavailable
    }

    fun lock() {
        lockGeneration++
        loading?.cancel()
        _authPrompt.value = false
        _form.value = NoteForm()
        _aiCleanup.value = null
        _state.value = if (auth.currentSession.value.isSignedIn) {
            UiState.Success(PrivateSpaceContent.Locked)
        } else {
            UiState.Error(errorMessageRes(ContractError.Unauthenticated()))
        }
    }

    fun editForm(text: String = _form.value.text, mood: Mood = _form.value.mood) {
        _form.value = _form.value.copy(text = text, mood = mood)
    }

    fun newNote() {
        _form.value = NoteForm()
    }

    fun editNote(note: PrivateNote) {
        _form.value = NoteForm(note.noteId, note.text, note.mood)
    }

    fun saveNote() {
        val current = _form.value
        if (unlocked() == null || current.text.isBlank()) return
        val noteId = current.noteId ?: "note-${UUID.randomUUID()}"
        _form.value = current.copy(noteId = noteId)
        change(R.string.g1_s16_saved) {
            repository.save(noteId, current.text.trim(), current.mood).map { _form.value = NoteForm() }
        }
    }

    fun deleteNote(noteId: String) {
        if (unlocked() == null) return
        change(R.string.g1_s16_deleted) {
            repository.delete(noteId).map { if (_form.value.noteId == noteId) _form.value = NoteForm() }
        }
    }

    fun deleteAll() {
        if (unlocked() == null) return
        change(R.string.g1_s16_deleted) { repository.deleteAll().map { _form.value = NoteForm() } }
    }

    fun setAiConsent(granted: Boolean) {
        if (unlocked() == null) return
        change(null) { repository.setAiConsent(granted) }
    }

    fun clearAiData() {
        if (unlocked() == null || clearingAiData) return
        clearingAiData = true
        _aiCleanup.value = null
        val generation = lockGeneration
        viewModelScope.launch {
            try {
                val report = aiData.clearAll(auth.currentSession.value.uid)
                if (generation == lockGeneration) _aiCleanup.value = report
            } finally {
                clearingAiData = false
            }
        }
    }

    private fun unlocked() = (_state.value as? UiState.Success)?.data as? PrivateSpaceContent.Unlocked

    private fun change(successMessage: Int?, action: suspend () -> Result<Unit>) {
        val generation = lockGeneration
        viewModelScope.launch {
            action()
                .onSuccess {
                    _message.value = successMessage
                    if (generation == lockGeneration) refresh()
                }
                .onFailure { _message.value = errorMessageRes(it) }
        }
    }

    private fun refresh() {
        val generation = lockGeneration
        loading?.cancel()
        loading = viewModelScope.launch {
            val result = repository.notes().mapCatching {
                PrivateSpaceContent.Unlocked(it, repository.aiConsent().getOrThrow())
            }
            if (generation != lockGeneration) return@launch
            _state.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(errorMessageRes(it)) },
            )
        }
    }
}
