package com.glueck.app.features.g1_profile_comms.ui.help

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserDirectory
import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateCallRequest
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.model.Contact
import com.glueck.app.features.g1_profile_comms.model.ContactDirectory
import com.glueck.app.features.g1_profile_comms.model.G1Simulator
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import com.glueck.app.features.g1_profile_comms.ui.common.errorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

data class HelpContent(
    val accountId: String,
    /** The request named by the route first, then newest first. */
    val requests: List<HelpRequest>,
    val contacts: List<Contact>,
    /** Account ID to name, for everyone the requests and contacts mention. */
    val names: Map<String, String> = emptyMap(),
)

data class HelpForm(
    val reason: HelpReason = HelpReason.TRANSPORT,
    val note: String = "",
    val recipients: Set<String> = emptySet(),
    val sending: Boolean = false,
    /** Kept until the request is sent, so a retry cannot create a second one. */
    val requestId: String? = null,
)

/** S18. */
@HiltViewModel
class HelpViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val auth: AuthRepository,
    private val repository: HelpRequestRepository,
    private val contacts: ContactDirectory,
    private val calls: CallLauncher,
    private val simulator: G1Simulator,
    private val directory: UserDirectory,
) : ViewModel() {

    private val routeRequestId: String? = savedState["requestId"]
    private val reload = MutableStateFlow(0)

    private val _state = MutableStateFlow<UiState<HelpContent>>(UiState.Loading)
    val state: StateFlow<UiState<HelpContent>> = _state.asStateFlow()

    private val _form = MutableStateFlow(HelpForm())
    val form: StateFlow<HelpForm> = _form.asStateFlow()

    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    /** Set when a call was started; the screen opens S11 and then reports it handled. */
    private val _openCall = MutableStateFlow<String?>(null)
    val openCall: StateFlow<String?> = _openCall.asStateFlow()

    /** Request IDs with an action running, so a double tap sends one action. */
    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    val busy: StateFlow<Set<String>> = _busy.asStateFlow()

    val canSimulate: Boolean = simulator.isAvailable

    init {
        viewModelScope.launch {
            var account: String? = null
            combine(
                auth.currentSession.map { it.uid }.distinctUntilChanged(),
                reload,
            ) { uid, _ -> uid }.collectLatest { uid ->
                if (account != uid) {
                    account = uid
                    _form.value = HelpForm()
                    _message.value = null
                    _openCall.value = null
                    _state.value = UiState.Loading
                }
                observe(uid)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun editForm(reason: HelpReason = _form.value.reason, note: String = _form.value.note) {
        val current = _form.value
        if (current.sending) return
        val changed = reason != current.reason || note != current.note
        _form.value = current.copy(reason = reason, note = note, requestId = current.requestId.takeUnless { changed })
    }

    fun toggleRecipient(accountId: String) {
        val current = _form.value
        if (current.sending) return
        val next = if (accountId in current.recipients) {
            current.recipients - accountId
        } else {
            current.recipients + accountId
        }
        _form.value = current.copy(recipients = next, requestId = null)
    }

    fun send() {
        val current = _form.value
        if (current.sending) return
        if (current.recipients.isEmpty()) {
            _message.value = R.string.g1_s18_need_recipient
            return
        }
        // T02b routes the push by profile, so the server refuses a request without one.
        if (auth.currentSession.value.activeProfileId == null) {
            _message.value = R.string.g1_s18_need_profile
            return
        }
        val requestId = current.requestId ?: "help-${UUID.randomUUID()}"
        _form.value = current.copy(sending = true, requestId = requestId)
        viewModelScope.launch {
            repository.create(HelpDraft(requestId, current.reason, current.note.trim(), current.recipients))
                .onSuccess {
                    _form.value = HelpForm()
                    _message.value = R.string.g1_s18_sent
                }
                .onFailure {
                    _form.value = current.copy(sending = false, requestId = requestId)
                    _message.value = errorMessageRes(it)
                }
        }
    }

    fun claim(request: HelpRequest) = act(request.requestId, R.string.g1_s18_claimed_by_you) {
        repository.claim(request.requestId, request.revision)
    }

    fun cancel(request: HelpRequest) = act(request.requestId, null) { repository.cancel(request.requestId) }

    fun complete(request: HelpRequest) = act(request.requestId, null) { repository.complete(request.requestId) }

    fun simulateRecipientClaim(request: HelpRequest) =
        act(request.requestId, null) { simulator.recipientClaim(request.requestId) }

    /** Calling never changes the request: a call does not prove that help was given. */
    fun call(request: HelpRequest) {
        val uid = auth.currentSession.value.uid
        val peer = if (request.requesterAccountId == uid) request.claim?.accountId else request.requesterAccountId
        if (peer == null) return
        act(request.requestId, null) {
            calls.createCall(CreateCallRequest(UUID.randomUUID().toString(), peer, CallMediaType.AUDIO))
                .onSuccess { _openCall.value = it.callId }
        }
    }

    fun onCallOpened() {
        _openCall.value = null
    }

    private fun <T> act(requestId: String, successMessage: Int?, action: suspend () -> Result<T>) {
        if (requestId in _busy.value) return
        _busy.update { it + requestId }
        _message.value = null
        viewModelScope.launch {
            try {
                action()
                    .onSuccess { _message.value = successMessage }
                    .onFailure {
                        _message.value = if (it is ContractError.Conflict) {
                            R.string.g1_s18_already_taken
                        } else {
                            errorMessageRes(it)
                        }
                    }
            } finally {
                _busy.update { it - requestId }
            }
        }
    }

    private suspend fun observe(uid: String) {
        if (uid.isBlank()) {
            _state.value = UiState.Error(errorMessageRes(ContractError.Unauthenticated()))
            return
        }
        val callable = contacts.callableContacts().getOrElse {
            _state.value = UiState.Error(errorMessageRes(it))
            return
        }
        repository.observeRequests()
            .catch { _state.value = UiState.Error(errorMessageRes(it)) }
            .collect { requests ->
                val ordered = requests.sortedByDescending { it.requestId == routeRequestId }
                if (ordered.isEmpty() && callable.isEmpty()) {
                    _state.value = UiState.Empty
                    return@collect
                }
                val known = callable.mapNotNull { c -> c.displayName?.let { c.accountId to it } }.toMap()
                _state.value = UiState.Success(HelpContent(uid, ordered, callable, known))
                val unknown = ordered
                    .flatMap { listOfNotNull(it.requesterAccountId, it.claim?.accountId) + it.recipientAccountIds }
                    .distinct()
                    .filter { it != uid && it !in known }
                // The list is shown first; names that need a read are filled in afterwards.
                val read = coroutineScope {
                    unknown.map { id -> async { id to directory.displayName(id) } }.awaitAll()
                }.mapNotNull { (id, name) -> name?.let { id to it } }
                val own = auth.currentSession.value.displayName.takeIf { it.isNotBlank() }?.let { uid to it }
                val extra = read + listOfNotNull(own)
                if (extra.isNotEmpty()) {
                    _state.value = UiState.Success(HelpContent(uid, ordered, callable, known + extra))
                }
            }
    }
}
