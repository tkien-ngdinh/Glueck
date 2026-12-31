package com.glueck.app.features.g5_experience_location.ui.assistant

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.PrivacyConsentProvider
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.data.AssistantChatKey
import com.glueck.app.features.g5_experience_location.data.AssistantSessionStore
import com.glueck.app.features.g5_experience_location.model.AiConsentRequiredException
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    private val privacyConsent: PrivacyConsentProvider,
) : ViewModel() {

    /** Convenience overload for existing unit tests that omit [PrivacyConsentProvider]. */
    constructor(
        savedState: SavedStateHandle,
        auth: AuthRepository,
        repository: VietnameseAssistantRepository,
        chats: AssistantSessionStore,
    ) : this(
        savedState = savedState,
        auth = auth,
        repository = repository,
        chats = chats,
        privacyConsent = AlwaysAllowPrivacyConsentProvider,
    )

    private object AlwaysAllowPrivacyConsentProvider : PrivacyConsentProvider {
        override suspend fun aiConsent(): Result<Boolean> = Result.success(true)
    }

    private val requestedProfileId: String? = savedState["profileId"]
    private var activeQueryJob: Job? = null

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

    private val _aiConsentEnabled = MutableStateFlow(privacyConsent === AlwaysAllowPrivacyConsentProvider)
    val aiConsentEnabled: StateFlow<Boolean> = _aiConsentEnabled.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _activeProfileId = MutableStateFlow(resolveProfileId(auth.currentSession.value.activeProfileId))
    val activeProfileId: StateFlow<String> = _activeProfileId.asStateFlow()

    private val _navigationEvents = MutableSharedFlow<Pair<ScreenId, String?>>(extraBufferCapacity = 4)
    val navigationEvents: SharedFlow<Pair<ScreenId, String?>> = _navigationEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            auth.currentSession
                .map { chatKey(it) }
                .distinctUntilChanged()
                .collectLatest { key ->
                    stopSpeaking()
                    activeQueryJob?.cancel()
                    activeQueryJob = null
                    _sending.value = false
                    if (key == null) {
                        _state.value = UiState.Error(R.string.g5_error_signed_out)
                    } else {
                        _activeProfileId.value = key.profileId
                        refreshConsent()
                        chats.observe(key).collect { _state.value = UiState.Success(it) }
                    }
                }
        }
        viewModelScope.launch {
            chats.erasures.drop(1).collect {
                _inputText.value = ""
                _lastFeedback.value = null
                _errorRes.value = null
                stopSpeaking()
            }
        }
    }

    fun refreshConsent() {
        viewModelScope.launch {
            _aiConsentEnabled.value = privacyConsent.aiConsent().getOrDefault(false)
        }
    }

    fun retry() {
        refreshConsent()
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
        stopSpeaking()

        activeQueryJob = viewModelScope.launch {
            try {
                val allowed = privacyConsent.aiConsent().getOrDefault(false)
                _aiConsentEnabled.value = allowed
                if (!allowed) {
                    return@launch
                }
                repository.ask(key.accountId, key.profileId, trimmed)
                    .onSuccess { reply ->
                        chats.update(key, since) { it + reply }
                    }
                    .onFailure { err ->
                        if (err is AiConsentRequiredException) {
                            _aiConsentEnabled.value = false
                        } else {
                            showUnlessErased(since) { _errorRes.value = g5ErrorMessageRes(err) }
                        }
                    }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                _sending.value = false
                activeQueryJob = null
            }
        }
    }

    fun cancelPendingQuery() {
        activeQueryJob?.cancel()
        activeQueryJob = null
        _sending.value = false
    }

    fun clearHistory() {
        val key = chatKey(auth.currentSession.value) ?: return
        cancelPendingQuery()
        stopSpeaking()
        chats.clear(key)
        _inputText.value = ""
        _lastFeedback.value = null
        _errorRes.value = null
    }

    fun toggleSpeak(messageId: String) {
        val next = if (_speakingMessageId.value == messageId) null else messageId
        if (next != null && _errorRes.value == R.string.g5_s14_tts_unavailable) {
            _errorRes.value = null
        }
        _speakingMessageId.value = next
    }

    fun stopSpeaking(utteranceId: String? = null) {
        if (utteranceId == null || _speakingMessageId.value == utteranceId) {
            _speakingMessageId.value = null
        }
    }

    fun reportTtsUnavailable() {
        _errorRes.value = R.string.g5_s14_tts_unavailable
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
                            showUnlessErased(since) {
                                _lastFeedback.value = resultText
                                action.targetScreen?.let { dest ->
                                    _navigationEvents.tryEmit(dest to key.profileId)
                                }
                            }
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
