package com.glueck.app.features.g1_profile_comms.data

import android.util.Log
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.features.g1_profile_comms.model.HelpClaim
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendPushDispatcher
import com.google.firebase.firestore.FirebaseFirestoreException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/*
 * C18 for EMULATOR / FIREBASE (#112): help requests in `help_requests/{requestId}`, changed straight
 * from the app. firestore.rules are the state machine (who may create, claim, cancel and complete);
 * this class adds the C02 relationship check the rules cannot make, and tells the other side through
 * T02b once a change is saved.
 */

/** One transaction of the request [HelpRequestStore.write] touched. [changed] is false for an idempotent retry. */
internal class HelpWrite(val request: HelpRequest, val changed: Boolean)

/** Where help requests live. A seam so the rules of C18 can be tested without Firebase. */
internal interface HelpRequestStore {
    /** Requests [accountId] sent or was asked to help with. Fails with a [ContractError]. */
    fun observe(accountId: String): Flow<List<HelpRequest>>

    /** One read of [requestId], or null. Not transactional: only for checks made before [write]. */
    suspend fun get(requestId: String): HelpRequest?

    /**
     * Reads [requestId], lets [decide] choose what it becomes (throw a [ContractError] to refuse), and
     * writes that in the same transaction unless it equals what was read.
     */
    suspend fun write(requestId: String, decide: (HelpRequest?) -> HelpRequest): HelpWrite
}

/** T02b `HELP_REQUEST_*` after a change is saved. Best effort: the change stands if a push fails. */
internal interface HelpPushNotifier {
    suspend fun created(request: HelpRequest)
    suspend fun claimed(request: HelpRequest)
}

@Singleton
class FirestoreHelpRequestRepository internal constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val cleanup: SessionCleanupRegistry,
    private val store: HelpRequestStore,
    private val push: HelpPushNotifier,
    private val clock: () -> Long,
) : HelpRequestRepository {

    @Inject
    internal constructor(
        auth: AuthRepository,
        access: AccessChecker,
        cleanup: SessionCleanupRegistry,
        store: FirestoreHelpRequestStore,
        push: BackendHelpPushNotifier,
    ) : this(auth, access, cleanup, store, push, { System.currentTimeMillis() })

    override fun observeRequests(): Flow<List<HelpRequest>> = flow {
        val uid = signedInUid()
        emitAll(
            store.observe(uid).map { all ->
                all.sortedWith(compareByDescending<HelpRequest> { it.createdAtEpochMillis }.thenBy { it.requestId })
            },
        )
    }

    override suspend fun create(draft: HelpDraft): Result<HelpRequest> = change { actor ->
        validate(actor, draft)
        draft.recipientAccountIds.forEach { access.canCall(actor, it).getOrThrow() }
        val now = clock()
        val profileId = auth.currentSession.value.activeProfileId
        val result = store.write(draft.requestId) { existing ->
            if (existing == null) {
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
                    profileId = profileId,
                )
            } else {
                // The same draft sent again (a retry after a lost answer) returns what was saved.
                val same = existing.requesterAccountId == actor && existing.reason == draft.reason &&
                    existing.note == draft.note && existing.recipientAccountIds == draft.recipientAccountIds
                if (!same) throw ContractError.Conflict(serverRevision = existing.revision)
                existing
            }
        }
        if (result.changed) push.created(result.request)
        result.request
    }

    override suspend fun claim(requestId: String, baseRevision: Long): Result<HelpRequest> = change { actor ->
        // The relationship may have been revoked after the request was sent.
        store.get(requestId)?.takeIf { it.involves(actor) }?.let {
            if (it.claim?.accountId != actor) access.canCall(it.requesterAccountId, actor).getOrThrow()
        }
        val result = store.write(requestId) { existing ->
            val request = visible(actor, existing)
            if (actor !in request.recipientAccountIds) throw ContractError.Forbidden("Not a recipient")
            // A retried claim by the winner must not fail or create a second one.
            if (request.claim?.accountId == actor) return@write request
            if (request.status != HelpStatus.WAITING || request.revision != baseRevision) {
                throw ContractError.Conflict(serverRevision = request.revision)
            }
            request.copy(status = HelpStatus.CLAIMED, claim = HelpClaim(actor, clock()), revision = request.revision + 1)
        }
        if (result.changed) push.claimed(result.request)
        result.request
    }

    override suspend fun cancel(requestId: String): Result<HelpRequest> = change { actor ->
        store.write(requestId) { existing ->
            val request = visible(actor, existing)
            if (request.requesterAccountId != actor) throw ContractError.Forbidden("Only the requester can cancel")
            finish(request, HelpStatus.CANCELLED)
        }.request
    }

    override suspend fun complete(requestId: String): Result<HelpRequest> = change { actor ->
        store.write(requestId) { existing ->
            val request = visible(actor, existing)
            if (request.requesterAccountId != actor && request.claim?.accountId != actor) {
                throw ContractError.Forbidden("Only the requester or the helper can finish")
            }
            finish(request, HelpStatus.COMPLETED)
        }.request
    }

    private fun validate(actor: String, draft: HelpDraft) {
        val valid = ID_FORMAT.matches(draft.requestId) && draft.recipientAccountIds.size in 1..MAX_RECIPIENTS &&
            actor !in draft.recipientAccountIds && draft.recipientAccountIds.all(ID_FORMAT::matches) &&
            draft.note.length <= MAX_NOTE
        if (!valid) throw ContractError.Conflict(message = "A request needs an ID, 1-$MAX_RECIPIENTS other recipients and a short note")
    }

    private fun finish(request: HelpRequest, status: HelpStatus): HelpRequest {
        if (request.status == status) return request
        if (request.status.isFinished) throw ContractError.Conflict(serverRevision = request.revision)
        return request.copy(status = status, revision = request.revision + 1)
    }

    /** Same error for unknown IDs so outsiders cannot probe which requests exist. */
    private fun visible(actor: String, request: HelpRequest?): HelpRequest =
        request?.takeIf { it.involves(actor) } ?: throw ContractError.Forbidden()

    private fun HelpRequest.involves(accountId: String) =
        requesterAccountId == accountId || accountId in recipientAccountIds

    private fun signedInUid(): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank() || cleanup.isTransitioning) throw ContractError.Unauthenticated()
        return session.uid
    }

    private suspend fun change(block: suspend (String) -> HelpRequest): Result<HelpRequest> = try {
        Result.success(block(signedInUid()))
    } catch (e: CancellationException) {
        throw e
    } catch (e: ContractError) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ContractError.Network(e.message ?: "Help request failed"))
    }

    companion object {
        const val RESPONSE_WINDOW_MILLIS = 15 * 60 * 1000L
        const val MAX_RECIPIENTS = 10
        const val MAX_NOTE = 500
        private val ID_FORMAT = Regex("[A-Za-z0-9._:-]{1,128}")
    }
}

// ───────────────────────────── Firestore ─────────────────────────────

@Singleton
internal class FirestoreHelpRequestStore @Inject constructor(
    private val clients: G4FirebaseClients,
) : HelpRequestStore {
    private val requests get() = clients.firestore.collection("help_requests")

    override fun observe(accountId: String): Flow<List<HelpRequest>> = callbackFlow {
        val registration = requests
            // Rules judge the query itself: array-contains proves the caller is a participant.
            .whereArrayContains("participants", accountId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapHelpFirestore(error))
                } else if (snapshot != null) {
                    trySend(snapshot.documents.mapNotNull { doc -> doc.data?.let { parseHelpRequest(doc.id, it) } })
                }
            }
        awaitClose { registration.remove() }
    }

    override suspend fun get(requestId: String): HelpRequest? = try {
        requests.document(requestId).get().await().let { doc -> doc.data?.let { parseHelpRequest(doc.id, it) } }
    } catch (e: FirebaseFirestoreException) {
        throw mapHelpFirestore(e)
    }

    override suspend fun write(requestId: String, decide: (HelpRequest?) -> HelpRequest): HelpWrite {
        val ref = requests.document(requestId)
        return try {
            clients.firestore.runTransaction { txn ->
                val snapshot = txn.get(ref)
                val existing = if (snapshot.exists()) {
                    snapshot.data?.let { parseHelpRequest(snapshot.id, it) } ?: throw ContractError.Retryable("Malformed help request")
                } else {
                    null
                }
                val next = decide(existing)
                if (next != existing) {
                    if (existing == null) txn.set(ref, next.toDocument()) else txn.update(ref, next.changeFields())
                }
                HelpWrite(next, next != existing)
            }.await()
        } catch (e: FirebaseFirestoreException) {
            throw mapHelpFirestore(e)
        }
    }
}

internal fun mapHelpFirestore(e: Exception): ContractError =
    when ((e as? FirebaseFirestoreException)?.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> ContractError.Forbidden("Help request not allowed")
        FirebaseFirestoreException.Code.UNAUTHENTICATED -> ContractError.Unauthenticated()
        FirebaseFirestoreException.Code.NOT_FOUND -> ContractError.NotFound("Help request not found")
        FirebaseFirestoreException.Code.ABORTED, FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
            ContractError.Conflict(message = "Help request changed meanwhile")
        else -> ContractError.Network(e.message ?: "Help request failed")
    }

internal fun HelpRequest.toDocument(): Map<String, Any?> = mapOf(
    "requesterAccountId" to requesterAccountId,
    "recipientAccountIds" to recipientAccountIds.sorted(),
    "participants" to (listOf(requesterAccountId) + recipientAccountIds.sorted()),
    "profileId" to profileId,
    "reason" to reason.name,
    "note" to note,
    "status" to status.name,
    "claim" to claim?.let { mapOf("accountId" to it.accountId, "claimedAtEpochMillis" to it.claimedAtEpochMillis) },
    "createdAtEpochMillis" to createdAtEpochMillis,
    "respondByEpochMillis" to respondByEpochMillis,
    "revision" to revision,
)

/** The only fields a claim, cancel or complete may change; the rules refuse anything else. */
internal fun HelpRequest.changeFields(): Map<String, Any?> = mapOf(
    "status" to status.name,
    "claim" to claim?.let { mapOf("accountId" to it.accountId, "claimedAtEpochMillis" to it.claimedAtEpochMillis) },
    "revision" to revision,
)

/** Null when the document is not a well-formed help request. */
internal fun parseHelpRequest(requestId: String, raw: Map<String, Any?>): HelpRequest? {
    fun str(key: String) = raw[key] as? String
    fun long(key: String) = (raw[key] as? Number)?.toLong()
    val claim = (raw["claim"] as? Map<*, *>)?.let {
        HelpClaim(it["accountId"] as? String ?: return null, (it["claimedAtEpochMillis"] as? Number)?.toLong() ?: return null)
    }
    return HelpRequest(
        requestId = requestId,
        requesterAccountId = str("requesterAccountId") ?: return null,
        reason = str("reason")?.let { runCatching { HelpReason.valueOf(it) }.getOrNull() } ?: return null,
        note = str("note") ?: return null,
        recipientAccountIds = (raw["recipientAccountIds"] as? List<*>)?.filterIsInstance<String>()?.toSet() ?: return null,
        status = str("status")?.let { runCatching { HelpStatus.valueOf(it) }.getOrNull() } ?: return null,
        claim = claim,
        createdAtEpochMillis = long("createdAtEpochMillis") ?: return null,
        respondByEpochMillis = long("respondByEpochMillis") ?: return null,
        revision = long("revision") ?: return null,
        profileId = str("profileId"),
    )
}

// ───────────────────────────── T02b ─────────────────────────────

@Singleton
internal class BackendHelpPushNotifier @Inject constructor(
    private val dispatcher: GlueckBackendPushDispatcher,
) : HelpPushNotifier {

    override suspend fun created(request: HelpRequest) =
        send(request, PushEventType.HELP_REQUEST_CREATED, "created", request.recipientAccountIds.toList(), request.createdAtEpochMillis)

    override suspend fun claimed(request: HelpRequest) =
        send(request, PushEventType.HELP_REQUEST_CLAIMED, "claimed", listOf(request.requesterAccountId),
            request.claim?.claimedAtEpochMillis ?: request.createdAtEpochMillis)

    private suspend fun send(request: HelpRequest, type: PushEventType, label: String, to: List<String>, at: Long) {
        // T02b routes help pushes by profile; without one nobody is allowed to receive it.
        val profileId = request.profileId ?: return
        try {
            dispatcher.dispatchPushEvent(
                recipientAccountIds = to,
                payload = PushEventPayload(
                    eventId = "help-$label-${request.requestId}",
                    type = type,
                    targetRouteId = request.requestId,
                    genericTitleKey = PushGenericTitleKey.HELP_REQUEST,
                    occurredAtEpochMillis = at,
                    profileId = profileId,
                ),
            ).onFailure { warn("help push $label not sent (${it::class.simpleName})") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            warn("help push $label failed (${e::class.simpleName})")
        }
    }

    /** Class names only, never request data. Unit tests have no android.util.Log. */
    private fun warn(message: String) {
        runCatching { Log.w("HelpPush", message) }
    }
}
