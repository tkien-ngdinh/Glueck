package com.glueck.app.features.g3_tracking_chat.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.CreateCallRequest
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.ChatItem
import com.glueck.app.features.g3_tracking_chat.data.FakeG3DataSource
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_CAREGIVER
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_OWNER
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_PROFILE
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val data: FakeG3DataSource,
    private val auth: AuthRepository,
    private val calls: CallLauncher,
    private val locations: LocationShareContract,
) : ViewModel() {
    internal val channels = data.channels
    internal val messages = data.messages
    private val _call = MutableStateFlow<CallSessionSummary?>(null)
    internal val call = _call.asStateFlow()
    private val _error = MutableStateFlow<Int?>(null)
    internal val error = _error.asStateFlow()
    private val _working = MutableStateFlow(false)
    internal val working = _working.asStateFlow()
    private val _shareState = MutableStateFlow<UiState<LocationShareCardRef>>(UiState.Empty)
    internal val shareState = _shareState.asStateFlow()
    private var callObserver: Job? = null
    private var shareCheck: Job? = null

    private fun canUseChannel(channelId: String): Boolean {
        val session = auth.currentSession.value
        return session.isSignedIn && session.uid == G3_DEMO_OWNER &&
            session.activeProfileId == G3_DEMO_PROFILE && channels.any { it.id == channelId }
    }

    internal fun send(channelId: String, clientMessageId: String, text: String) {
        if (clientMessageId.isBlank() || text.isBlank() || !canUseChannel(channelId)) return
        data.append(
            channelId,
            ChatItem.Text(clientMessageId, System.currentTimeMillis(), outgoing = true, text = text.trim()),
        )
    }

    internal fun startCall(channelId: String, media: CallMediaType) = perform(channelId) {
        val request = CreateCallRequest(
            requestId = UUID.randomUUID().toString(),
            calleeAccountId = G3_DEMO_CAREGIVER,
            mediaType = media,
            context = CallContextRef(channelId = channelId, profileId = G3_DEMO_PROFILE),
        )
        calls.createCall(request).onSuccess { summary ->
            _call.value = summary
            callObserver?.cancel()
            if (summary.status != CallStatus.ENDED) {
                callObserver = viewModelScope.launch {
                    calls.observeCallState(summary.callId)
                        .catch { _error.value = g3ErrorMessage(it) }
                        .collect { _call.value = it }
                }
            }
        }.onFailure { _error.value = g3ErrorMessage(it) }
    }

    internal fun endCall(channelId: String) = perform(channelId) {
        val id = _call.value?.takeIf { it.context?.channelId == channelId }?.callId
        if (id != null) {
            calls.endCall(id)
                .onSuccess { _call.value = it }
                .onFailure { _error.value = g3ErrorMessage(it) }
        }
    }

    internal fun shareLocation(channelId: String) = perform(channelId) {
        val id = UUID.randomUUID().toString()
        val request = CreateLocationShareRequest(
            actorId = auth.currentSession.value.uid,
            profileId = G3_DEMO_PROFILE,
            deviceId = "g3-demo-device",
            mode = LocationShareMode.SNAPSHOT,
            ttl = LocationShareTtl.MINUTES_15,
            channelId = channelId,
            viewerAccountIds = setOf(G3_DEMO_CAREGIVER),
            requestId = id,
        )
        locations.createSession(request).onSuccess { share ->
            if (canUseChannel(channelId)) {
                data.append(channelId, ChatItem.Location(id, share.createdAtEpochMillis, share.toCardRef()))
            }
        }.onFailure { _error.value = g3ErrorMessage(it) }
    }

    internal fun checkLocation(channelId: String, reference: LocationShareCardRef) {
        shareCheck?.cancel()
        shareCheck = viewModelScope.launch {
            _shareState.value = UiState.Loading
            if (!canUseChannel(channelId)) {
                _shareState.value = UiState.Error(R.string.g3_permission)
                return@launch
            }
            val result = locations.getVisibleSessions(auth.currentSession.value.uid, reference.profileId)
            _shareState.value = result.fold(
                onSuccess = { visible ->
                    val available = visible.any {
                        it.shareId == reference.shareId && it.channelId == channelId &&
                            it.status == LocationShareStatus.ACTIVE
                    }
                    if (available) UiState.Success(reference) else UiState.Error(R.string.g3_location_unavailable)
                },
                onFailure = { UiState.Error(g3ErrorMessage(it)) },
            )
        }
    }

    private fun perform(channelId: String, operation: suspend () -> Unit) {
        if (_working.value || !canUseChannel(channelId)) return
        _working.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                operation()
            } finally {
                _working.value = false
            }
        }
    }
}
