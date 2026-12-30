package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateCallRequest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach

/**
 * C11 for EMULATOR / FIREBASE (#82). The server decides everything (C02 check, busy, idempotency,
 * who may read); this class only adds the T01 session check and turns failures into [Result].
 *
 * The acting account is the signed-in Firebase user, which the server reads from the request's
 * auth token. [AuthRepository.currentSession] is checked first so a signed-out app never calls out.
 */
@Singleton
class FirebaseCallLauncher @Inject constructor(
    private val auth: AuthRepository,
    private val remote: CallRemote,
    private val media: CallMedia,
    private val cleanup: SessionCleanupRegistry,
) : CallLauncher, IncomingCallSource, CallHistorySource {

    /** Unfinished calls this process has seen, so sign-out can hang them up. */
    private val running = ConcurrentHashMap.newKeySet<String>()

    init {
        // C11: signing out or switching account ends the account's running calls. From here until T01
        // has switched, signedInUid() refuses new work (Unauthenticated).
        cleanup.register("c11-active-calls") {
            media.leave()
            running.toList().forEach { id -> runCatching { remote.end(id) } }
            running.clear()
        }
    }

    override suspend fun createCall(request: CreateCallRequest) = attempt { remote.create(request) }

    override suspend fun acceptCall(callId: String) = attempt { remote.accept(callId) }

    override suspend fun rejectCall(callId: String) = attempt { remote.reject(callId) }

    override suspend fun endCall(callId: String) = attempt { remote.end(callId) }

    override fun observeCallState(callId: String): Flow<CallSessionSummary> = flow {
        signedInUid()
        emitAll(remote.observe(callId).onEach(::track))
    }

    override fun observeIncoming(): Flow<CallSessionSummary?> = flow {
        emitAll(remote.observeIncoming(signedInUid()))
    }

    override suspend fun recentCalls(): Result<List<CallSessionSummary>> =
        attempt { remote.recent(signedInUid(), CallHistorySource.LIMIT).filter { it.status == CallStatus.ENDED } }

    private fun signedInUid(): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || cleanup.isTransitioning) throw ContractError.Unauthenticated()
        return session.uid
    }

    private fun track(value: Any?) {
        val call = value as? CallSessionSummary ?: return
        if (call.status == CallStatus.ENDED) running.remove(call.callId) else running.add(call.callId)
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        signedInUid()
        Result.success(block().also(::track))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(mapCallError(e))
    }
}

/** Calls that ring for the signed-in account. The server also sends T02b CALL_INCOMING; S11 listens to Firestore itself so it works with the app open. */
fun interface IncomingCallSource {
    fun observeIncoming(): Flow<CallSessionSummary?>
}

/** Finished calls of the signed-in account, newest first, with how each one ended. */
fun interface CallHistorySource {
    suspend fun recentCalls(): Result<List<CallSessionSummary>>

    companion object {
        const val LIMIT = 30
    }
}

internal object FakeIncomingCalls : IncomingCallSource {
    override fun observeIncoming(): Flow<CallSessionSummary?> = kotlinx.coroutines.flow.emptyFlow()
}
