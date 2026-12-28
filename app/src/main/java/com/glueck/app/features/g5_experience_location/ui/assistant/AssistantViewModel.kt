package com.glueck.app.features.g5_experience_location.ui.assistant

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AiDataCleanupRegistry
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
class AssistantViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: VietnameseAssistantRepository,
    private val aiData: AiDataCleanupRegistry,
) : ViewModel() {

    private val requestedProfileId: String? = savedState["profileId"]
    private val msgSeq = AtomicLong(0L)
    private val inFlightConfirmIds = mutableSetOf<String>()

    // Temporary until #133 gives C14 a history store: the transcript only lives here, so this
    // holder is what S16 erases.
    private val cleanerName = "c14-transcript-${UUID.randomUUID()}"

    /** Raised by every erase, so a reply to an erased question does not bring the chat back. */
    private var erased = 0

    private val _state = MutableStateFlow<UiState<List<AssistantMessage>>>(UiState.Loading)
    val state: StateFlow<UiState<List<AssistantMessage>>> = _state.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    private val _lastFeedback = MutableStateFlow<String?>(null)
    val lastFeedback: StateFlow<String?> = _lastFeedback.asStateFlow()

    private val _errorRes = MutableStateFlow<Int?>(null)
    val errorRes: StateFlow<Int?> = _errorRes.asStateFlow()

    init {
        aiData.register(cleanerName) { accountId -> eraseTranscript(accountId) }
        viewModelScope.launch {
            auth.currentSession
                .map { it.isSignedIn to it.uid }
                .distinctUntilChanged()
                .collectLatest { (signedIn, uid) ->
                    if (!signedIn || uid.isBlank()) {
                        _state.value = UiState.Error(R.string.g5_error_signed_out)
                    } else {
                        _state.value = UiState.Success(emptyList())
                    }
                }
        }
    }

    fun retry() {
        val current = auth.currentSession.value
        if (current.isSignedIn && current.uid.isNotBlank()) {
            if (_state.value !is UiState.Success) {
                _state.value = UiState.Success(emptyList())
            }
        }
    }

    private fun eraseTranscript(accountId: String): Int {
        if (auth.currentSession.value.uid != accountId) return 0
        val messages = (_state.value as? UiState.Success)?.data.orEmpty()
        erased++
        if (_state.value is UiState.Success) _state.value = UiState.Success(emptyList())
        _inputText.value = ""
        _lastFeedback.value = null
        _errorRes.value = null
        return messages.size
    }

    override fun onCleared() = aiData.unregister(cleanerName)

    fun updateInput(text: String) {
        _inputText.value = text
    }

    fun sendQuery(customQuery: String = _inputText.value) {
        if (_sending.value) return
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            _errorRes.value = R.string.g5_error_signed_out
            return
        }
        val trimmed = customQuery.trim()
        if (trimmed.isEmpty()) return

        val profileId = resolveProfileId(session.activeProfileId)
        val userMsg = AssistantMessage(
            messageId = "msg-user-${msgSeq.incrementAndGet()}",
            isFromUser = true,
            text = trimmed,
            timestampEpochMillis = System.currentTimeMillis(),
        )
        val currentList = (_state.value as? UiState.Success)?.data.orEmpty()
        _state.value = UiState.Success(currentList + userMsg)
        _inputText.value = ""
        _sending.value = true
        _errorRes.value = null

        val asked = erased
        viewModelScope.launch {
            repository.ask(session.uid, profileId, trimmed)
                .onSuccess { reply ->
                    if (asked != erased) return@onSuccess
                    val updated = (_state.value as? UiState.Success)?.data.orEmpty() + reply
                    _state.value = UiState.Success(updated)
                }
                .onFailure { err ->
                    _errorRes.value = g5ErrorMessageRes(err)
                }
            _sending.value = false
        }
    }

    /** Executes the proposed action ONLY after explicit user confirmation on the confirmation card. */
    fun confirmAction(messageId: String) {
        val session = auth.currentSession.value
        if (!session.isSignedIn) {
            _errorRes.value = R.string.g5_error_signed_out
            return
        }
        val list = (_state.value as? UiState.Success)?.data.orEmpty()
        val target = list.firstOrNull { it.messageId == messageId } ?: return
        val action = target.pendingAction ?: return
        if (target.actionConfirmed != null || !inFlightConfirmIds.add(messageId)) return

        val profileId = resolveProfileId(session.activeProfileId)
        viewModelScope.launch {
            try {
                repository.confirmAction(session.uid, profileId, action)
                    .onSuccess { resultText ->
                        _lastFeedback.value = resultText
                        val latestList = (_state.value as? UiState.Success)?.data.orEmpty()
                        val updated = latestList.map { msg ->
                            if (msg.messageId == messageId) msg.copy(actionConfirmed = true) else msg
                        }
                        _state.value = UiState.Success(updated)
                    }
                    .onFailure { _errorRes.value = g5ErrorMessageRes(it) }
            } finally {
                inFlightConfirmIds.remove(messageId)
            }
        }
    }

    fun cancelAction(messageId: String) {
        val list = (_state.value as? UiState.Success)?.data.orEmpty()
        val updated = list.map { msg ->
            if (msg.messageId == messageId && msg.actionConfirmed == null) {
                msg.copy(actionConfirmed = false)
            } else {
                msg
            }
        }
        _state.value = UiState.Success(updated)
    }

    private fun resolveProfileId(activeProfileId: String?): String {
        val requested = requestedProfileId?.takeIf { it.isNotBlank() && it != "profile-grandpa-01" }
        return requested ?: activeProfileId ?: "profile-self-001"
    }
}
