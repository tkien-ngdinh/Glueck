package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.model.HelpClaim
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * C18 for FAKE mode. Plays the server: requests outlive an account switch so that another demo
 * account can claim them, and every change is serialized so only one claim wins.
 */
@Singleton
class FakeHelpRequestRepository internal constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val clock: () -> Long,
    seedDefaults: Boolean,
) : HelpRequestRepository {

    @Inject
    constructor(auth: AuthRepository, access: AccessChecker) :
        this(auth, access, { System.currentTimeMillis() }, seedDefaults = true)

    private val mutex = Mutex()
    private val requests = MutableStateFlow<Map<String, HelpRequest>>(emptyMap())

    init {
        if (seedDefaults) seed()
    }

    override fun observeRequests(): Flow<List<HelpRequest>> =
        combine(requests, auth.currentSession) { all, session ->
            if (!session.isSignedIn) {
                emptyList()
            } else {
                all.values
                    .filter { it.involves(session.uid) }
                    .sortedWith(compareByDescending<HelpRequest> { it.createdAtEpochMillis }.thenBy { it.requestId })
            }
        }.distinctUntilChanged()

    override suspend fun create(draft: HelpDraft): Result<HelpRequest> = change { actor ->
        requests.value[draft.requestId]?.let { existing ->
            val same = existing.requesterAccountId == actor && existing.toDraft() == draft
            if (!same) throw ContractError.Conflict(serverRevision = existing.revision)
            return@change existing
        }
        if (draft.requestId.isBlank() || draft.recipientAccountIds.isEmpty()) {
            throw ContractError.Conflict(message = "A request needs an ID and a recipient")
        }
        draft.recipientAccountIds.forEach { access.canCall(actor, it).getOrThrow() }
        val now = clock()
        HelpRequest(
            requestId = draft.requestId,
            requesterAccountId = actor,
            reason = draft.reason,
            note = draft.note,
            recipientAccountIds = draft.recipientAccountIds,
            status = HelpStatus.WAITING,
            claim = null,
            createdAtEpochMillis = now,
            respondByEpochMillis = now + RESPONSE_WINDOW_MILLIS,
            revision = 1,
            profileId = draft.profileId,
            locationShare = draft.locationShare,
        ).also { save(it) }
    }

    override suspend fun claim(requestId: String, baseRevision: Long): Result<HelpRequest> = change { actor ->
        claimAs(actor, requestId, baseRevision)
    }

    override suspend fun cancel(requestId: String): Result<HelpRequest> = change { actor ->
        val request = visible(actor, requestId)
        if (request.requesterAccountId != actor) throw ContractError.Forbidden("Only the requester can cancel")
        finish(request, HelpStatus.CANCELLED)
    }

    override suspend fun complete(requestId: String): Result<HelpRequest> = change { actor ->
        val request = visible(actor, requestId)
        if (request.requesterAccountId != actor && request.claim?.accountId != actor) {
            throw ContractError.Forbidden("Only the requester or the helper can finish")
        }
        finish(request, HelpStatus.COMPLETED)
    }

    /** Demo only: the first recipient takes a request the signed-in account sent. */
    suspend fun simulateRecipientClaim(requestId: String): Result<HelpRequest> = change { actor ->
        val request = visible(actor, requestId)
        val recipient = request.claim?.accountId ?: request.recipientAccountIds.first { it != actor }
        claimAs(recipient, requestId, request.revision)
    }

    private suspend fun claimAs(actor: String, requestId: String, baseRevision: Long): HelpRequest {
        val request = visible(actor, requestId)
        if (actor !in request.recipientAccountIds) throw ContractError.Forbidden("Not a recipient")
        // A retried claim by the winner must not fail or create a second one.
        if (request.claim?.accountId == actor) return request
        if (request.status != HelpStatus.WAITING || request.revision != baseRevision) {
            throw ContractError.Conflict(serverRevision = request.revision)
        }
        // The relationship may have been revoked after the request was sent.
        access.canCall(request.requesterAccountId, actor).getOrThrow()
        return request.copy(
            status = HelpStatus.CLAIMED,
            claim = HelpClaim(actor, clock()),
            revision = request.revision + 1,
        ).also { save(it) }
    }

    private fun finish(request: HelpRequest, status: HelpStatus): HelpRequest {
        if (request.status == status) return request
        if (request.status.isFinished) throw ContractError.Conflict(serverRevision = request.revision)
        return request.copy(status = status, revision = request.revision + 1).also { save(it) }
    }

    /** Same error for unknown IDs so outsiders cannot probe which requests exist. */
    private fun visible(actor: String, requestId: String): HelpRequest =
        requests.value[requestId]?.takeIf { it.involves(actor) } ?: throw ContractError.Forbidden()

    private fun save(request: HelpRequest) = requests.update { it + (request.requestId to request) }

    private suspend fun change(block: suspend (String) -> HelpRequest): Result<HelpRequest> =
        try {
            val result = mutex.withLock {
                val session = auth.currentSession.value
                if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
                block(session.uid)
            }
            Result.success(result)
        } catch (e: ContractError) {
            Result.failure(e)
        }

    private fun HelpRequest.involves(accountId: String) =
        requesterAccountId == accountId || accountId in recipientAccountIds

    private fun HelpRequest.toDraft() = HelpDraft(requestId, reason, note, recipientAccountIds, profileId, locationShare)

    private fun seed() {
        val now = clock()
        save(
            HelpRequest(
                requestId = DEMO_REQUEST_ID,
                requesterAccountId = "fake-family_caregiver-001",
                reason = HelpReason.PICK_UP_ITEMS,
                note = DemoSeed.HELP_NOTE,
                recipientAccountIds = setOf("fake-owner-001"),
                status = HelpStatus.WAITING,
                claim = null,
                createdAtEpochMillis = now,
                respondByEpochMillis = now + RESPONSE_WINDOW_MILLIS,
                revision = 1,
            ),
        )
    }

    companion object {
        const val DEMO_REQUEST_ID = "help-01"
        const val RESPONSE_WINDOW_MILLIS = 15 * 60 * 1000L
    }
}
