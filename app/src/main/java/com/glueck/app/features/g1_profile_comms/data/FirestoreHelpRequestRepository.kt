package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.features.g1_profile_comms.model.HelpClaim
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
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
 * C18 for EMULATOR / FIREBASE (#112): help requests in `help_requests/{requestId}`. The app only
 * reads them; every change is a `POST /help/...` on the Render server, which checks C02 and saves the
 * T02b event in the same transaction (functions/src/g1_help).
 */

/** Where help requests are read. A seam so the repository can be tested without Firebase. */
internal interface HelpRequestStore {
    /** Requests [accountId] sent or was asked to help with. Fails with a [ContractError]. */
    fun observe(accountId: String): Flow<List<HelpRequest>>
}

/** The server's C18 routes. Returns the request as saved; fails with the server's [ContractError]. */
internal interface HelpBackend {
    suspend fun post(path: String, body: Map<String, Any?>): HelpRequest
}

@Singleton
class FirestoreHelpRequestRepository internal constructor(
    private val auth: AuthRepository,
    private val cleanup: SessionCleanupRegistry,
    private val store: HelpRequestStore,
    private val backend: HelpBackend,
) : HelpRequestRepository {

    @Inject
    internal constructor(
        auth: AuthRepository,
        cleanup: SessionCleanupRegistry,
        store: FirestoreHelpRequestStore,
        backend: RenderHelpBackend,
    ) : this(auth, cleanup, store as HelpRequestStore, backend as HelpBackend)

    override fun observeRequests(): Flow<List<HelpRequest>> = flow {
        val uid = signedInUid()
        emitAll(
            store.observe(uid).map { all ->
                all.sortedWith(compareByDescending<HelpRequest> { it.createdAtEpochMillis }.thenBy { it.requestId })
            },
        )
    }

    override suspend fun create(draft: HelpDraft): Result<HelpRequest> = change {
        val card = draft.locationShare?.let {
            "locationShare" to mapOf(
                "shareId" to it.shareId,
                "mode" to it.mode.name,
                "createdAtEpochMillis" to it.createdAtEpochMillis,
                "expiresAtEpochMillis" to it.expiresAtEpochMillis,
            )
        }
        backend.post(
            "/help/create",
            listOfNotNull(
                "requestId" to draft.requestId,
                "recipientAccountIds" to draft.recipientAccountIds.sorted(),
                // Routes the push; the server refuses a request without one.
                "profileId" to (draft.profileId ?: auth.currentSession.value.activeProfileId),
                "reason" to draft.reason.name,
                "note" to draft.note,
                card,
            ).toMap(),
        )
    }

    override suspend fun claim(requestId: String, baseRevision: Long): Result<HelpRequest> = change {
        backend.post("/help/claim", mapOf("requestId" to requestId, "baseRevision" to baseRevision))
    }

    override suspend fun cancel(requestId: String): Result<HelpRequest> = change {
        backend.post("/help/cancel", mapOf("requestId" to requestId))
    }

    override suspend fun complete(requestId: String): Result<HelpRequest> = change {
        backend.post("/help/complete", mapOf("requestId" to requestId))
    }

    private fun signedInUid(): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank() || cleanup.isTransitioning) throw ContractError.Unauthenticated()
        return session.uid
    }

    private suspend fun change(block: suspend () -> HelpRequest): Result<HelpRequest> = try {
        signedInUid()
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ContractError) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ContractError.Network(e.message ?: "Help request failed"))
    }
}

// ───────────────────────────── Server ─────────────────────────────

@Singleton
internal class RenderHelpBackend @Inject constructor(
    private val api: CallBackendApi,
) : HelpBackend {
    override suspend fun post(path: String, body: Map<String, Any?>): HelpRequest {
        val saved = api.post(path, body)["request"] as? Map<*, *>
        val fields = saved?.entries?.associate { it.key.toString() to it.value }
        return fields?.let { parseHelpRequest(it["requestId"] as? String ?: "", it) }
            ?.takeIf { it.requestId.isNotEmpty() }
            ?: throw ContractError.Retryable("Malformed help reply")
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

/** A malformed card is dropped; the request itself stays usable. */
private fun parseLocationCard(raw: Any?, profileId: String?): LocationShareCardRef? {
    val card = raw as? Map<*, *> ?: return null
    return LocationShareCardRef(
        shareId = card["shareId"] as? String ?: return null,
        profileId = profileId ?: return null,
        mode = LocationShareMode.entries.firstOrNull { it.name == card["mode"] } ?: return null,
        createdAtEpochMillis = (card["createdAtEpochMillis"] as? Number)?.toLong() ?: return null,
        expiresAtEpochMillis = (card["expiresAtEpochMillis"] as? Number)?.toLong() ?: return null,
    )
}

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
        locationShare = parseLocationCard(raw["locationShare"], str("profileId")),
    )
}
