package com.glueck.app.features.g5_experience_location.ui.assistant

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.data.AssistantChatKey
import com.glueck.app.features.g5_experience_location.data.AssistantSessionStore
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class AssistantViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: VietnameseAssistantRepository,
    private val chats: AssistantSessionStore,
) : ViewModel() {

    private val requestedProfileId: String? = savedState["profileId"]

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
        viewModelScope.launch {
            auth.currentSession
                .map { chatKey(it) }
                .distinctUntilChanged()
                .collectLatest { key ->
                    if (key == null) {
                        _state.value = UiState.Error(R.string.g5_error_signed_out)
                    } else {
                        chats.observe(key).collect { _state.value = UiState.Success(it) }
                    }
                }
        }
        viewModelScope.launch {
            chats.erasures.drop(1).collect {
                _inputText.value = ""
                _lastFeedback.value = null
                _errorRes.value = null
            }
        }
    }

    fun retry() {
        val key = chatKey(auth.currentSession.value) ?: return
        if (_state.value !is UiState.Success) _state.value = UiState.Success(chats.messages(key))
    }

    fun updateInput(text: String) {
        _inputText.value = text
    }

    fun sendQuery(customQuery: String = _inputText.value) {
        if (_sending.value) return
        val key = chatKey(auth.currentSession.value)
        if (key == null) {
            _errorRes.value = R.string.g5_error_signed_out
            return
        }
        val trimmed = customQuery.trim()
        if (trimmed.isEmpty()) return

        val since = chats.erasures.value
        val userMsg = AssistantMessage(
            messageId = "msg-user-${UUID.randomUUID()}",
            isFromUser = true,
            text = trimmed,
            timestampEpochMillis = System.currentTimeMillis(),
        )
        if (!chats.update(key, since) { it + userMsg }) return
        _inputText.value = ""
        _sending.value = true
        _errorRes.value = null

        viewModelScope.launch {
            // The chat outlives the screen, so the answer is still filed when the user has left.
            withContext(NonCancellable) {
                repository.ask(key.accountId, key.profileId, trimmed)
                    .onSuccess { reply -> chats.update(key, since) { it + reply } }
                    .onFailure { showUnlessErased(since) { _errorRes.value = g5ErrorMessageRes(it) } }
            }
            _sending.value = false
        }
    }

    /** Executes the proposed action ONLY after explicit user confirmation on the confirmation card. */
    fun confirmAction(messageId: String) {
        val key = chatKey(auth.currentSession.value)
        if (key == null) {
            _errorRes.value = R.string.g5_error_signed_out
            return
        }
        val since = chats.erasures.value
        val target = chats.messages(key).firstOrNull { it.messageId == messageId } ?: return
        val action = target.pendingAction ?: return
        if (target.actionConfirmed != null || !chats.beginConfirm(messageId)) return

        viewModelScope.launch {
            // Leaving must not lose the outcome: the card would offer the same action again.
            withContext(NonCancellable) {
                try {
                    repository.confirmAction(key.accountId, key.profileId, action)
                        .onSuccess { resultText ->
                            markAction(key, since, messageId, confirmed = true)
                            showUnlessErased(since) { _lastFeedback.value = resultText }
                        }
                        .onFailure { showUnlessErased(since) { _errorRes.value = g5ErrorMessageRes(it) } }
                } finally {
                    chats.endConfirm(messageId)
                }
            }
        }
    }

    fun cancelAction(messageId: String) {
        val key = chatKey(auth.currentSession.value) ?: return
        val target = chats.messages(key).firstOrNull { it.messageId == messageId } ?: return
        if (target.actionConfirmed == null) markAction(key, chats.erasures.value, messageId, confirmed = false)
    }

    private fun markAction(key: AssistantChatKey, since: Int, messageId: String, confirmed: Boolean) {
        chats.update(key, since) { list ->
            list.map { if (it.messageId == messageId) it.copy(actionConfirmed = confirmed) else it }
        }
    }

    /** What an erased chat still answers is not shown. */
    private inline fun showUnlessErased(since: Int, show: () -> Unit) {
        if (since == chats.erasures.value) show()
    }

    private fun chatKey(session: UserSession): AssistantChatKey? =
        if (session.isSignedIn && session.uid.isNotBlank()) {
            AssistantChatKey(session.uid, resolveProfileId(session.activeProfileId))
        } else {
            null
        }

    private fun resolveProfileId(activeProfileId: String?): String {
        val requested = requestedProfileId?.takeIf { it.isNotBlank() && it != "profile-grandpa-01" }
        return requested ?: activeProfileId ?: "profile-self-001"
    }
}
