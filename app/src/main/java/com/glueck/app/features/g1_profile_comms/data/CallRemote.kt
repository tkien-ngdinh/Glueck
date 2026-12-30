package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateCallRequest
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/** LiveKit connection data for one participant of one call. Never logged or persisted. */
class CallToken(
    val url: String,
    val token: String,
    /** How long until the C02 policy behind this call runs out; null when it has no end. */
    val expiresInMillis: Long? = null,
)

/** The server side of C11 (Render HTTP routes + Firestore listeners). A seam so tests do not need Firebase. */
interface CallRemote {
    suspend fun create(request: CreateCallRequest): CallSessionSummary
    suspend fun accept(callId: String): CallSessionSummary
    suspend fun reject(callId: String): CallSessionSummary
    suspend fun end(callId: String): CallSessionSummary
    suspend fun reportMedia(callId: String, state: MediaReport): CallSessionSummary
    suspend fun token(callId: String): CallToken

    /** Snapshots of the call; throws [ContractError.Forbidden] for a stranger or an unknown id. */
    fun observe(callId: String): Flow<CallSessionSummary>

    /** The newest call that is ringing for [accountId], or null. */
    fun observeIncoming(accountId: String): Flow<CallSessionSummary?>

    /** Up to [limit] calls of [accountId], newest first. */
    suspend fun recent(accountId: String, limit: Int): List<CallSessionSummary>
}

enum class MediaReport { CONNECTED, RECONNECTING, FAILED }

@Singleton
class FirebaseCallRemote @Inject constructor(
    private val clients: G4FirebaseClients,
    private val api: CallBackendApi,
) : CallRemote {

    override suspend fun create(request: CreateCallRequest): CallSessionSummary = call(
        "/calls/start",
        buildMap {
            put("requestId", request.requestId)
            put("calleeAccountId", request.calleeAccountId)
            put("mediaType", request.mediaType.name)
            request.context?.let { ctx ->
                put(
                    "context",
                    buildMap {
                        ctx.channelId?.let { put("channelId", it) }
                        ctx.profileId?.let { put("profileId", it) }
                        ctx.engagementId?.let { put("engagementId", it) }
                    },
                )
            }
        },
    ).let(::summaryOf)

    override suspend fun accept(callId: String) = summaryOf(call("/calls/accept", mapOf("callId" to callId)))

    override suspend fun reject(callId: String) = summaryOf(call("/calls/reject", mapOf("callId" to callId)))

    override suspend fun end(callId: String) = summaryOf(call("/calls/end", mapOf("callId" to callId)))

    override suspend fun reportMedia(callId: String, state: MediaReport) =
        summaryOf(call("/calls/media", mapOf("callId" to callId, "state" to state.name)))

    override suspend fun token(callId: String): CallToken {
        val data = call("/calls/token", mapOf("callId" to callId))
        return CallToken(
            url = data["url"] as? String ?: throw ContractError.Retryable("Malformed token reply"),
            token = data["token"] as? String ?: throw ContractError.Retryable("Malformed token reply"),
            expiresInMillis = (data["expiresInMillis"] as? Number)?.toLong(),
        )
    }

    override fun observe(callId: String): Flow<CallSessionSummary> = callbackFlow {
        val registration = clients.firestore.collection("calls").document(callId)
            .addSnapshotListener { snapshot, error ->
                when {
                    error != null -> close(mapFirestore(error))
                    snapshot == null -> Unit
                    else -> {
                        val summary = snapshot.toSummary()
                        if (summary == null) {
                            close(ContractError.Forbidden("Not a call of this account"))
                        } else {
                            trySend(summary)
                            // C11: the final ENDED snapshot is delivered, then the flow completes.
                            if (summary.status == CallStatus.ENDED) close()
                        }
                    }
                }
            }
        awaitClose { registration.remove() }
    }

    override fun observeIncoming(accountId: String): Flow<CallSessionSummary?> = callbackFlow {
        val registration = clients.firestore.collection("calls")
            // Rules judge the query itself: array-contains proves the caller is a participant.
            .whereArrayContains("participants", accountId)
            .whereEqualTo("calleeAccountId", accountId)
            .whereEqualTo("status", CallStatus.RINGING.name)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapFirestore(error))
                } else if (snapshot != null) {
                    trySend(
                        snapshot.documents.mapNotNull { it.toSummary() }.maxByOrNull { it.createdAtEpochMillis },
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    override suspend fun recent(accountId: String, limit: Int): List<CallSessionSummary> = try {
        clients.firestore.collection("calls")
            .whereArrayContains("participants", accountId)
            .orderBy("createdAtEpochMillis", Query.Direction.DESCENDING)
            .limit(limit.toLong())
            .get().await().documents.mapNotNull { it.toSummary() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw mapFirestore(e)
    }

    /** The reply object of [path]. Failures arrive as the [ContractError] the server meant. */
    private suspend fun call(path: String, data: Map<String, Any>): Map<*, *> = try {
        api.post(path, data)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ContractError) {
        throw e
    } catch (e: Exception) {
        throw ContractError.Network(e.message ?: "Call request failed")
    }

    /** The `/calls/...` routes wrap the call as `{ ok, call }`. */
    private fun summaryOf(data: Map<*, *>): CallSessionSummary =
        (data["call"] as? Map<*, *>)?.let(::parseCallSummary) ?: throw ContractError.Retryable("Malformed call reply")

    private fun DocumentSnapshot.toSummary(): CallSessionSummary? =
        if (exists()) data?.let(::parseCallSummary) else null

    private fun mapFirestore(e: Exception): ContractError =
        when ((e as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> ContractError.Forbidden("Not a call of this account")
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> ContractError.Unauthenticated()
            else -> ContractError.Network(e.message ?: "Call listener failed")
        }
}

/** Server failures already are [ContractError]s; anything else is a transport problem. */
internal fun mapCallError(e: Exception): ContractError =
    e as? ContractError ?: ContractError.Network(e.message ?: "Call request failed")

/** Reads the client-visible fields of `calls/{id}` or of a callable reply. Null when malformed. */
internal fun parseCallSummary(raw: Map<*, *>): CallSessionSummary? {
    fun str(key: String) = raw[key] as? String
    fun long(key: String) = (raw[key] as? Number)?.toLong()
    val status = str("status")?.let { runCatching { CallStatus.valueOf(it) }.getOrNull() } ?: return null
    val media = str("mediaType")?.let { runCatching { CallMediaType.valueOf(it) }.getOrNull() } ?: return null
    val context = (raw["context"] as? Map<*, *>)?.let {
        CallContextRef(
            channelId = it["channelId"] as? String,
            profileId = it["profileId"] as? String,
            engagementId = it["engagementId"] as? String,
        )
    }
    return CallSessionSummary(
        callId = str("callId") ?: return null,
        callerAccountId = str("callerAccountId") ?: return null,
        calleeAccountId = str("calleeAccountId") ?: return null,
        mediaType = media,
        context = context,
        status = status,
        endReason = str("endReason")?.let { runCatching { CallEndReason.valueOf(it) }.getOrNull() },
        createdAtEpochMillis = long("createdAtEpochMillis") ?: return null,
        connectedAtEpochMillis = long("connectedAtEpochMillis"),
        endedAtEpochMillis = long("endedAtEpochMillis"),
        revision = long("revision") ?: return null,
        isSimulated = false,
        callerDisplayName = str("callerDisplayName"),
        calleeDisplayName = str("calleeDisplayName"),
    )
}
