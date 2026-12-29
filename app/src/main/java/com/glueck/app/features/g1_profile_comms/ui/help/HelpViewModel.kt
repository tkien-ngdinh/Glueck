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
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.di.G1ApplicationScope
import com.glueck.app.features.g1_profile_comms.data.HelpLocationSharer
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
    /** The sender's consent to add a C24 location card; off unless ticked for this request. */
    val attachLocation: Boolean = false,
)

/** One request being sent, kept until it is accepted or given up so a retry cannot create a second. */
private class Attempt(val account: String, val attach: Boolean, var draft: HelpDraft) {
    var prepared = false
}

/** C24 lets this many people view one share. */
const val MAX_LOCATION_VIEWERS = 3

private const val MAX_NOTE = 500

/** How long a request with no answer may take to show up before its location share is stopped. */
internal const val RECONCILE_MILLIS = 60_000L
internal const val RECONCILE_RETRY_MILLIS = 5_000L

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
    private val location: HelpLocationSharer,
    @param:G1ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private var attempt: Attempt? = null
    private var closed = false

    /** Set when a location may be shown on a map; the screen reports it handled. */
    private val _openMap = MutableStateFlow<LocationPoint?>(null)
    val openMap: StateFlow<LocationPoint?> = _openMap.asStateFlow()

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
                    // T01 cleanup has already stopped an unconfirmed share of the old account.
                    attempt = null
                    _openMap.value = null
                    _form.value = HelpForm()
                    _message.value = null
                    _openCall.value = null
                    _state.value = UiState.Loading
                }
                observe(uid)
            }
        }
    }

    init {
        viewModelScope.launch {
            auth.currentSession.map { it.activeProfileId }.distinctUntilChanged().collect { profileId ->
                // A request written for another profile is not retried from here.
                val pending = attempt ?: return@collect
                if (!_form.value.sending && pending.draft.profileId != profileId) settle(pending)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun editForm(reason: HelpReason = _form.value.reason, note: String = _form.value.note) {
        val current = _form.value
        if (current.sending) return
        if (reason == current.reason && note == current.note) return
        change(current.copy(reason = reason, note = note))
    }

    fun toggleRecipient(accountId: String) {
        val current = _form.value
        if (current.sending) return
        val next = if (accountId in current.recipients) {
            current.recipients - accountId
        } else {
            current.recipients + accountId
        }
        change(current.copy(recipients = next))
    }

    fun setAttachLocation(attach: Boolean) {
        val current = _form.value
        if (current.sending || attach == current.attachLocation) return
        change(current.copy(attachLocation = attach))
    }

    fun onLocationDenied() {
        _message.value = R.string.g1_s18_location_denied
    }

    /** A changed draft is a new request; what was made for the old one is given up. */
    private fun change(next: HelpForm) {
        attempt?.let(::settle)
        _form.value = next
    }

    fun send() {
        val current = _form.value
        if (current.sending) return
        // A request written for another profile is never sent again from this one.
        attempt?.takeIf { it.draft.profileId != auth.currentSession.value.activeProfileId }?.let(::settle)
        val next = attempt ?: newAttempt(current) ?: return
        attempt = next
        _form.value = current.copy(sending = true)
        // Not tied to the screen: leaving it must not cut a request off halfway.
        appScope.launch { deliver(next) }
    }

    private fun newAttempt(form: HelpForm): Attempt? {
        val session = auth.currentSession.value
        // T02b routes the push by profile, so the server refuses a request without one.
        val profileId = session.activeProfileId
        val problem = when {
            form.recipients.isEmpty() -> R.string.g1_s18_need_recipient
            profileId == null -> R.string.g1_s18_need_profile
            form.attachLocation && form.recipients.size > MAX_LOCATION_VIEWERS -> R.string.g1_s18_location_limit
            else -> null
        }
        if (problem != null || profileId == null) {
            _message.value = problem
            return null
        }
        val draft = HelpDraft(
            "help-${UUID.randomUUID()}",
            form.reason,
            form.note.trim().take(MAX_NOTE),
            form.recipients,
            profileId,
        )
        return Attempt(session.uid, form.attachLocation, draft)
    }

    private suspend fun deliver(sent: Attempt) {
        // Decided once: a retry must send exactly what the first try sent.
        if (!sent.prepared) {
            val draft = sent.draft
            // Help matters more than the location: without one the request still goes out.
            val card = if (sent.attach) {
                location.share(draft.requestId, draft.profileId.orEmpty(), draft.recipientAccountIds).getOrNull()
            } else {
                null
            }
            sent.draft = draft.copy(locationShare = card)
            sent.prepared = true
        }
        if (attempt !== sent || auth.currentSession.value.uid != sent.account) {
            // Never reached the server, so nothing can be waiting for this share.
            stopShare(sent)
            return
        }
        repository.create(sent.draft)
            .onSuccess { accepted(sent) }
            .onFailure {
                if (attempt !== sent) return@onFailure
                _form.value = _form.value.copy(sending = false)
                _message.value = errorMessageRes(it)
                // No answer: the server may have it.
                val unknown = it is ContractError.Network || it is ContractError.Retryable
                val elsewhere = auth.currentSession.value.activeProfileId != sent.draft.profileId
                when {
                    !unknown -> giveUp(sent)
                    elsewhere -> {
                        _message.value = R.string.g1_s18_unconfirmed
                        settle(sent)
                    }
                    closed -> settle(sent)
                    // Otherwise the same request is kept for a retry.
                }
            }
    }

    private fun accepted(sent: Attempt) {
        if (attempt !== sent) return
        attempt = null
        val card = sent.draft.locationShare
        card?.let { location.keep(it.shareId) }
        _form.value = HelpForm()
        _message.value = when {
            !sent.attach -> R.string.g1_s18_sent
            card == null -> R.string.g1_s18_sent_without_location
            card.expiresAtEpochMillis <= System.currentTimeMillis() -> R.string.g1_s18_sent_location_expired
            else -> R.string.g1_s18_sent
        }
    }

    /** The server refused it: no request exists, so the share goes at once. */
    private fun giveUp(refused: Attempt) {
        if (attempt === refused) attempt = null
        stopShare(refused)
    }

    /**
     * Drops an attempt whose outcome is unknown. Its share is stopped only if the request does not
     * show up; this runs outside the screen, which may be gone by then.
     */
    private fun settle(abandoned: Attempt) {
        if (attempt === abandoned) attempt = null
        val card = abandoned.draft.locationShare ?: return
        appScope.launch {
            val saved = withTimeoutOrNull(RECONCILE_MILLIS) {
                repository.observeRequests()
                    // A listener ends at its first error, and one failed read says nothing
                    // about the request: listen again until the window closes.
                    .retryWhen { cause, _ ->
                        val temporary = cause is ContractError.Network || cause is ContractError.Retryable
                        if (temporary) delay(RECONCILE_RETRY_MILLIS)
                        temporary
                    }
                    .catch { }
                    .firstOrNull { list ->
                        list.any {
                            it.requestId == abandoned.draft.requestId && it.requesterAccountId == abandoned.account
                        }
                    }
            }
            // Another account: T01 cleanup has already dealt with the share.
            if (auth.currentSession.value.uid != abandoned.account) return@launch
            if (saved != null) location.keep(card.shareId) else location.stop(card.shareId)
        }
    }

    private fun stopShare(of: Attempt) {
        val card = of.draft.locationShare ?: return
        appScope.launch { location.stop(card.shareId) }
    }

    override fun onCleared() {
        closed = true
        // A running send decides for itself once it has an answer.
        if (!_form.value.sending) attempt?.let(::settle)
    }

    /** Opens the sender's location, if C24 still shows it to this account. */
    fun openLocation(request: HelpRequest) {
        val card = request.locationShare ?: return
        if (request.requestId in _busy.value) return
        _busy.update { it + request.requestId }
        _message.value = null
        viewModelScope.launch {
            try {
                location.point(card)
                    .onSuccess { _openMap.value = it }
                    .onFailure {
                        _message.value = if (it is ContractError.Expired) {
                            R.string.g1_s18_location_gone
                        } else {
                            errorMessageRes(it)
                        }
                    }
            } finally {
                _busy.update { it - request.requestId }
            }
        }
    }

    fun onMapOpened() {
        _openMap.value = null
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
                // A lost answer: the request shows up here even though sending looked like it failed.
                attempt?.let { sent ->
                    val saved = requests.any {
                        it.requestId == sent.draft.requestId && it.requesterAccountId == sent.account
                    }
                    if (saved) accepted(sent)
                }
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
