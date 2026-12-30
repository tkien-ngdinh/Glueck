package com.glueck.app.features.g1_profile_comms.ui.call

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserDirectory
import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateCallRequest
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.CallHistorySource
import com.glueck.app.features.g1_profile_comms.data.CallMedia
import com.glueck.app.features.g1_profile_comms.data.CallVideo
import com.glueck.app.features.g1_profile_comms.data.IncomingCallNotice
import com.glueck.app.features.g1_profile_comms.data.IncomingCallSource
import com.glueck.app.features.g1_profile_comms.data.NoopCallMedia
import com.glueck.app.features.g1_profile_comms.model.Contact
import com.glueck.app.features.g1_profile_comms.model.ContactDirectory
import com.glueck.app.features.g1_profile_comms.model.G1Simulator
import com.glueck.app.features.g1_profile_comms.ui.common.errorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CallContent {
    data class Picker(
        val contacts: List<Contact>,
        val history: List<CallHistoryItem> = emptyList(),
        val historyLoading: Boolean = false,
        /** Set when the history cannot be read; the contacts still work. */
        @param:StringRes val historyError: Int? = null,
    ) : CallContent

    data class Session(
        val call: CallSessionSummary,
        val peerAccountId: String,
        val incoming: Boolean,
        val peerName: String? = null,
    ) : CallContent
}

/** One finished call as the signed-in account saw it. */
data class CallHistoryItem(
    val call: CallSessionSummary,
    val peerAccountId: String,
    val incoming: Boolean,
    val peerName: String?,
    /** False once C02 no longer lists the other person for this kind of call. */
    val canCallBack: Boolean,
)

/** Local media switches. No media exists in FAKE mode. */
data class CallControls(
    val micOn: Boolean = true,
    val cameraOn: Boolean = true,
    val speakerOn: Boolean = true,
    val frontCamera: Boolean = true,
)

/** S11. An unknown route `callId` opens the contact picker. */
@HiltViewModel
class CallViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val calls: CallLauncher,
    private val contacts: ContactDirectory,
    private val simulator: G1Simulator,
    private val activeCall: ActiveCallHolder,
    private val media: CallMedia,
    private val incomingCalls: IncomingCallSource,
    private val directory: UserDirectory,
    private val callHistory: CallHistorySource,
    private val incomingNotice: IncomingCallNotice,
) : ViewModel() {

    private val callId = MutableStateFlow<String?>(savedState["callId"])
    private val reload = MutableStateFlow(0)

    private val _state = MutableStateFlow<UiState<CallContent>>(UiState.Loading)
    val state: StateFlow<UiState<CallContent>> = _state.asStateFlow()

    private val _controls = MutableStateFlow(CallControls())
    val controls: StateFlow<CallControls> = _controls.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    val canSimulate: Boolean = simulator.isAvailable

    /** True when a real call carries media, so S11 must ask for the microphone (and camera). */
    val hasMedia: Boolean = media !== NoopCallMedia
    val video: StateFlow<CallVideo> = media.video

    private var micGranted: Boolean? = null
    private var cameraGranted = false
    private var lastCall: CallSessionSummary? = null

    /** Reused while the same tap is retried, as C11 requires. */
    private var pendingRequest: CreateCallRequest? = null

    init {
        viewModelScope.launch {
            var account: String? = null
            combine(
                auth.currentSession.map { it.uid }.distinctUntilChanged(),
                callId,
                reload,
            ) { uid, id, _ -> uid to id }.collectLatest { (uid, id) ->
                if (account != uid) {
                    account = uid
                    pendingRequest = null
                    _message.value = null
                    _state.value = UiState.Loading
                }
                show(uid, id)
            }
        }
        viewModelScope.launch {
            // Push (T02b) is out of scope, so the callee learns of a ring while S11 is open.
            auth.currentSession.map { it.uid }.distinctUntilChanged().collectLatest { uid ->
                if (uid.isBlank()) return@collectLatest
                // Combined with callId so a ring that arrives before S11 is free is not lost.
                incomingCalls.observeIncoming()
                    .catch { _message.value = errorMessageRes(it) }
                    .combine(callId) { ringing, id -> ringing.takeIf { id == null } }
                    .collect { ringing -> if (ringing != null && activeCall.callId == null) open(ringing) }
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun call(contact: Contact, mediaType: CallMediaType) = start(contact.accountId, mediaType)

    fun callBack() {
        val session = session() ?: return
        start(session.peerAccountId, session.call.mediaType)
    }

    fun callBack(item: CallHistoryItem) {
        if (item.canCallBack) start(item.peerAccountId, item.call.mediaType)
    }

    fun accept() = onCurrentCall { calls.acceptCall(it) }

    /** S11 "reject": if another device already accepted, the call stays up. */
    fun reject() = onCurrentCall(conflictMessage = R.string.g1_s11_answered_elsewhere) { calls.rejectCall(it) }

    fun end() = onCurrentCall { calls.endCall(it) }

    /** Result of the runtime permission request. Without the microphone there is no call. */
    fun onMediaPermissions(microphone: Boolean, camera: Boolean) {
        micGranted = microphone
        cameraGranted = camera
        if (!microphone) {
            _message.value = R.string.g1_s11_mic_denied
            end()
        } else {
            if (!camera && lastCall?.mediaType == CallMediaType.VIDEO && _controls.value.cameraOn) {
                // Without a camera the call goes on as voice; the switch must not claim otherwise.
                changeControls { it.copy(cameraOn = false) }
                _message.value = R.string.g1_s11_camera_denied
            }
            joinMedia()
        }
    }

    private fun joinMedia() {
        val call = lastCall ?: return
        if (micGranted != true) return
        if (call.status != CallStatus.CONNECTING && call.status != CallStatus.IN_CALL &&
            call.status != CallStatus.RECONNECTING
        ) {
            return
        }
        val controls = _controls.value
        media.join(
            call,
            micOn = controls.micOn,
            cameraOn = controls.cameraOn && cameraGranted && call.mediaType == CallMediaType.VIDEO,
            speakerOn = controls.speakerOn,
        )
    }

    fun backToContacts() {
        activeCall.callId = null
        lastCall = null
        _message.value = null
        callId.value = null
        retry()
    }

    fun toggleMic() = changeControls { it.copy(micOn = !it.micOn) }.let { media.setMic(it.micOn) }

    fun toggleCamera() {
        if (hasMedia && !cameraGranted && !_controls.value.cameraOn) {
            _message.value = R.string.g1_s11_camera_denied
            return
        }
        changeControls { it.copy(cameraOn = !it.cameraOn) }.let { media.setCamera(it.cameraOn && cameraGranted) }
    }

    fun toggleSpeaker() = changeControls { it.copy(speakerOn = !it.speakerOn) }.let { media.setSpeaker(it.speakerOn) }

    fun switchCamera() {
        changeControls { it.copy(frontCamera = !it.frontCamera) }
        media.switchCamera()
    }

    private fun changeControls(change: (CallControls) -> CallControls): CallControls {
        val next = change(_controls.value)
        _controls.value = next
        lastCall?.let { activeCall.controls = it.callId to next }
        return next
    }

    /** A new call starts from its own switches and permission answer, never the previous call's. */
    private fun onCallChanged(call: CallSessionSummary) {
        _controls.value = activeCall.controls?.takeIf { it.first == call.callId }?.second
            ?: CallControls(cameraOn = call.mediaType == CallMediaType.VIDEO)
        micGranted = null
        cameraGranted = false
    }

    // region Demo controls (FAKE only)

    fun simulateIncoming() {
        val picker = (_state.value as? UiState.Success)?.data as? CallContent.Picker ?: return
        val caller = picker.contacts.firstOrNull() ?: return
        viewModelScope.launch {
            simulator.incomingCall(caller.accountId, CallMediaType.VIDEO)
                .onSuccess { open(it) }
                .onFailure { _message.value = errorMessageRes(it) }
        }
    }

    fun simulateRemoteAccept() = onCurrentCall { simulator.remoteAccept(it) }
    fun simulateConnected() = onCurrentCall { simulator.mediaConnected(it) }
    fun simulateConnectionLost() = onCurrentCall { simulator.connectionLost(it) }
    fun simulateRemoteEnd() = onCurrentCall { simulator.remoteEnd(it) }
    fun simulateRingTimeout() = onCurrentCall { simulator.ringTimeout(it) }

    // endregion

    private fun session(): CallContent.Session? =
        (_state.value as? UiState.Success)?.data as? CallContent.Session

    private fun start(peerAccountId: String, mediaType: CallMediaType) {
        val request = pendingRequest
            ?.takeIf { it.calleeAccountId == peerAccountId && it.mediaType == mediaType }
            ?: CreateCallRequest(UUID.randomUUID().toString(), peerAccountId, mediaType)
        pendingRequest = request
        _message.value = null
        viewModelScope.launch {
            calls.createCall(request)
                .onSuccess {
                    pendingRequest = null
                    open(it)
                }
                .onFailure { _message.value = errorMessageRes(it) }
        }
    }

    private fun open(call: CallSessionSummary) {
        activeCall.callId = call.callId
        callId.value = call.callId
    }

    private fun onCurrentCall(
        conflictMessage: Int? = null,
        action: suspend (String) -> Result<CallSessionSummary>,
    ) {
        val id = session()?.call?.callId ?: return
        _message.value = null
        viewModelScope.launch {
            action(id).onFailure {
                _message.value = conflictMessage.takeIf { _ -> it is ContractError.Conflict } ?: errorMessageRes(it)
            }
        }
    }

    private suspend fun show(uid: String, id: String?) {
        if (uid.isBlank()) {
            _state.value = UiState.Error(errorMessageRes(ContractError.Unauthenticated()))
            return
        }
        if (id == null) {
            showPicker()
            return
        }
        var unknown = false
        calls.observeCallState(id)
            .catch { error ->
                // C11 answers Forbidden for unknown IDs and for calls of other people alike.
                if (error is ContractError.Forbidden) {
                    unknown = true
                } else {
                    _state.value = UiState.Error(errorMessageRes(error))
                }
            }
            .collect { call ->
                activeCall.callId = call.callId.takeIf { call.status != CallStatus.ENDED }
                if (lastCall?.callId != call.callId) onCallChanged(call)
                lastCall = call
                joinMedia()
                val incoming = call.calleeAccountId == uid
                if (incoming && call.status != CallStatus.RINGING) incomingNotice.clear(call.callId)
                val peer = if (incoming) call.callerAccountId else call.calleeAccountId
                val saved = if (incoming) call.callerDisplayName else call.calleeDisplayName
                val known = saved ?: (session()?.takeIf { it.peerAccountId == peer }?.peerName)
                _state.value = UiState.Success(CallContent.Session(call, peer, incoming, known))
                // Shown at once; a call saved without names gets them as soon as they are read.
                if (known == null) {
                    directory.displayName(peer)?.let { name ->
                        _state.value = UiState.Success(CallContent.Session(call, peer, incoming, name))
                    }
                }
            }
        if (unknown) {
            val running = activeCall.callId?.takeIf { it != id }
            // Back to null, not just the picker: an incoming call only opens while no call is selected.
            if (running == null) activeCall.callId = null
            callId.value = running
        }
    }

    private suspend fun showPicker() {
        val people = contacts.callableContacts().getOrElse {
            _state.value = UiState.Error(errorMessageRes(it))
            return
        }
        if (people.isEmpty()) {
            _state.value = UiState.Empty
            return
        }
        // Calling must not wait for the history.
        _state.value = UiState.Success(CallContent.Picker(people, historyLoading = true))
        val uid = auth.currentSession.value.uid
        val picker = callHistory.recentCalls().fold(
            onSuccess = { calls -> CallContent.Picker(people, historyItems(uid, calls, people)) },
            onFailure = { CallContent.Picker(people, historyError = errorMessageRes(it)) },
        )
        _state.value = UiState.Success(picker)
    }

    private suspend fun historyItems(
        uid: String,
        calls: List<CallSessionSummary>,
        people: List<Contact>,
    ): List<CallHistoryItem> {
        val names = HashMap<String, String?>()
        return calls.map { call ->
            val incoming = call.calleeAccountId == uid
            val peer = if (incoming) call.callerAccountId else call.calleeAccountId
            val contact = people.firstOrNull { it.accountId == peer }
            val saved = if (incoming) call.callerDisplayName else call.calleeDisplayName
            CallHistoryItem(
                call = call,
                peerAccountId = peer,
                incoming = incoming,
                peerName = saved ?: contact?.displayName ?: names.getOrPut(peer) { directory.displayName(peer) },
                canCallBack = when (call.mediaType) {
                    CallMediaType.AUDIO -> contact?.allowsAudio
                    CallMediaType.VIDEO -> contact?.allowsVideo
                } == true,
            )
        }
    }
}
