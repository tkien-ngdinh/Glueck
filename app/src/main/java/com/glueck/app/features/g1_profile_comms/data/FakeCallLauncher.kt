package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateCallRequest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * In-memory C11 for FAKE mode: no media, no signaling, history lost with the process.
 * The `simulate*` functions stand in for the other device and the media layer.
 *
 * @param watchDispatcher Runs the C02 revocation watchers. It must start them eagerly, so that a
 * watcher is subscribed before the permission is re-checked.
 */
@Singleton
class FakeCallLauncher internal constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    cleanupRegistry: SessionCleanupRegistry,
    private val clock: () -> Long,
    watchDispatcher: CoroutineDispatcher,
) : CallLauncher, CallHistorySource {

    @Inject
    constructor(
        auth: AuthRepository,
        access: AccessChecker,
        cleanupRegistry: SessionCleanupRegistry,
    ) : this(auth, access, cleanupRegistry, { System.currentTimeMillis() }, Dispatchers.Unconfined)

    private val watchScope = CoroutineScope(SupervisorJob() + watchDispatcher)
    private val mutex = Mutex()
    private val calls = MutableStateFlow<Map<String, CallSessionSummary>>(emptyMap())
    private val requests = HashMap<Pair<String, String>, Pair<CreateCallRequest, String>>()
    private val watchers = ConcurrentHashMap<String, Job>()
    private val busyAccounts = ConcurrentHashMap.newKeySet<String>()

    /** Bumped on sign-out and account switch, so calls requested earlier are not created. */
    private var sessionGeneration = 0L

    /** An account being left, and the coroutines that are switching T01 away from it. */
    private class Closing(val uid: String, val transitions: List<Job>) {
        val inProgress get() = transitions.any { !it.isCompleted }
    }

    /**
     * Set once C11 cleanup has run while T01 still reports the account. It may not create or change
     * calls until the T01 transition ends: completed, failed or cancelled. T01 runs each transition
     * in its own scope, so the job seen by the cleanup handler ends with it.
     */
    @Volatile
    private var closing: Closing? = null

    init {
        cleanupRegistry.register("c11-active-calls") {
            mutex.withLock {
                sessionGeneration++
                val actor = auth.currentSession.value.uid
                val earlier = closing?.takeIf { it.uid == actor && it.inProgress }?.transitions.orEmpty()
                closing = Closing(actor, earlier + currentCoroutineContext().job)
                calls.value.values
                    .filter { it.status != CallStatus.ENDED && it.involves(actor) }
                    .forEach { finish(it, hangUpReason(it, actor)) }
            }
        }
    }

    override suspend fun createCall(request: CreateCallRequest): Result<CallSessionSummary> = guarded {
        val generation = mutex.withLock { sessionGeneration }
        val actor = actorId()
        val created = mutex.withLock {
            if (generation != sessionGeneration || actor != actorId()) {
                throw ContractError.Forbidden("Session changed")
            }
            if (request.requestId.isBlank()) throw ContractError.Conflict(message = "Blank requestId")
            requests[actor to request.requestId]?.let { (original, callId) ->
                if (original != request) throw ContractError.Conflict(message = "requestId already used")
                return@withLock calls.value.getValue(callId)
            }
            requireAllowed(actor, request.calleeAccountId, request.mediaType, request.context)
            if (isBusy(actor)) throw ContractError.Busy("Caller already has a call")
            open(actor, request.calleeAccountId, request.mediaType, request.context, request.calleeAccountId)
                .also { requests[actor to request.requestId] = request to it.callId }
        }
        watch(created)
    }

    override suspend fun acceptCall(callId: String): Result<CallSessionSummary> = guarded {
        mutex.withLock {
            val actor = actorId()
            val call = participantCall(callId, actor)
            if (call.calleeAccountId != actor) throw ContractError.Forbidden("Only the callee can accept")
            answer(call)
        }
    }

    override suspend fun rejectCall(callId: String): Result<CallSessionSummary> = guarded {
        mutex.withLock {
            val actor = actorId()
            val call = participantCall(callId, actor)
            if (call.calleeAccountId != actor) throw ContractError.Forbidden("Only the callee can reject")
            if (call.status == CallStatus.ENDED) return@withLock call
            requireStatus(call, CallStatus.RINGING)
            finish(call, CallEndReason.REJECTED)
        }
    }

    override suspend fun endCall(callId: String): Result<CallSessionSummary> = guarded {
        mutex.withLock {
            val actor = actorId()
            val call = participantCall(callId, actor)
            if (call.status == CallStatus.ENDED) call else finish(call, hangUpReason(call, actor))
        }
    }

    override suspend fun recentCalls(): Result<List<CallSessionSummary>> = guarded {
        val actor = actorId()
        calls.value.values.filter { it.status == CallStatus.ENDED && it.involves(actor) }
            .sortedByDescending { it.createdAtEpochMillis }
            .take(CallHistorySource.LIMIT)
    }

    override fun observeCallState(callId: String): Flow<CallSessionSummary> =
        combine(calls, auth.currentSession) { all, session ->
            if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
            // Same error for unknown IDs so callers cannot probe which calls exist.
            all[callId]?.takeIf { it.involves(session.uid) } ?: throw ContractError.Forbidden()
        }
            .distinctUntilChanged()
            .transformWhile {
                emit(it)
                it.status != CallStatus.ENDED
            }

    // region Simulation

    /** Rings the signed-in account, as a T02b push would. */
    suspend fun simulateIncomingCall(
        callerAccountId: String,
        mediaType: CallMediaType,
        context: CallContextRef? = null,
    ): Result<CallSessionSummary> = guarded {
        val created = mutex.withLock {
            val actor = actorId()
            requireAllowed(callerAccountId, actor, mediaType, context)
            open(callerAccountId, actor, mediaType, context, actor)
        }
        watch(created)
    }

    /** Marks an account as being in a call elsewhere. */
    fun simulateBusy(accountId: String, busy: Boolean = true) {
        if (busy) busyAccounts.add(accountId) else busyAccounts.remove(accountId)
    }

    suspend fun simulateRemoteAccept(callId: String): Result<CallSessionSummary> = simulate(callId) { answer(it) }

    /** The other side cancels, rejects or hangs up. */
    suspend fun simulateRemoteEnd(callId: String): Result<CallSessionSummary> = simulate(callId) {
        val other = if (it.callerAccountId == actorId()) it.calleeAccountId else it.callerAccountId
        finish(it, hangUpReason(it, other))
    }

    suspend fun simulateRingTimeout(callId: String): Result<CallSessionSummary> = simulate(callId) {
        requireStatus(it, CallStatus.RINGING)
        finish(it, CallEndReason.MISSED)
    }

    /** Both sides have media, either for the first time or after reconnecting. */
    suspend fun simulateConnected(callId: String): Result<CallSessionSummary> = simulate(callId) {
        requireStatus(it, CallStatus.CONNECTING, CallStatus.RECONNECTING)
        recheck(it)
        save(it.copy(status = CallStatus.IN_CALL, connectedAtEpochMillis = it.connectedAtEpochMillis ?: clock()))
    }

    suspend fun simulateConnectionLost(callId: String): Result<CallSessionSummary> = simulate(callId) {
        requireStatus(it, CallStatus.IN_CALL)
        save(it.copy(status = CallStatus.RECONNECTING))
    }

    /** Media failed or reconnecting gave up. */
    suspend fun simulateFailure(callId: String): Result<CallSessionSummary> = simulate(callId) {
        if (it.status == CallStatus.ENDED) it else finish(it, CallEndReason.FAILED)
    }

    // endregion

    private suspend fun simulate(
        callId: String,
        block: suspend (CallSessionSummary) -> CallSessionSummary,
    ): Result<CallSessionSummary> = guarded {
        mutex.withLock { block(participantCall(callId, actorId())) }
    }

    private inline fun <T> guarded(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: ContractError) {
            Result.failure(e)
        }

    private fun actorId(): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        if (closing?.let { it.uid == session.uid && it.inProgress } == true) {
            throw ContractError.Unauthenticated("Session is ending")
        }
        return session.uid
    }

    private fun participantCall(callId: String, actor: String): CallSessionSummary =
        calls.value[callId]?.takeIf { it.involves(actor) } ?: throw ContractError.Forbidden()

    private suspend fun requireAllowed(
        caller: String,
        callee: String,
        mediaType: CallMediaType,
        context: CallContextRef?,
    ) {
        val decision = access.canCall(caller, callee, context).getOrThrow()
        val allowed = when (mediaType) {
            CallMediaType.AUDIO -> decision.allowedAudio
            CallMediaType.VIDEO -> decision.allowedVideo
        }
        if (!allowed) throw ContractError.Forbidden("CallPolicy does not allow $mediaType")
    }

    /** Ends the call and rethrows if C02 no longer allows it. */
    private suspend fun recheck(call: CallSessionSummary) {
        try {
            requireAllowed(call.callerAccountId, call.calleeAccountId, call.mediaType, call.context)
        } catch (e: ContractError) {
            finish(call, CallEndReason.PERMISSION_REVOKED)
            throw e
        }
    }

    private suspend fun answer(call: CallSessionSummary): CallSessionSummary {
        if (call.status == CallStatus.ENDED) throw ContractError.Conflict(message = "Call already ended")
        if (call.status != CallStatus.RINGING) return call
        recheck(call)
        return save(call.copy(status = CallStatus.CONNECTING))
    }

    private fun open(
        caller: String,
        callee: String,
        mediaType: CallMediaType,
        context: CallContextRef?,
        /** The side being rung. */
        target: String,
    ): CallSessionSummary {
        val now = clock()
        val busy = isBusy(target)
        val call = CallSessionSummary(
            callId = "call-${UUID.randomUUID()}",
            callerAccountId = caller,
            calleeAccountId = callee,
            mediaType = mediaType,
            context = context,
            status = if (busy) CallStatus.ENDED else CallStatus.RINGING,
            endReason = CallEndReason.BUSY.takeIf { busy },
            createdAtEpochMillis = now,
            connectedAtEpochMillis = null,
            endedAtEpochMillis = now.takeIf { busy },
            revision = 1,
            isSimulated = true,
        )
        calls.update { it + (call.callId to call) }
        return call
    }

    private fun isBusy(accountId: String): Boolean =
        accountId in busyAccounts || calls.value.values.any { it.status != CallStatus.ENDED && it.involves(accountId) }

    /**
     * Ends the call as soon as C02 stops allowing it. Must run outside [mutex].
     * Returns the call as it is after the first check.
     */
    private suspend fun watch(call: CallSessionSummary): CallSessionSummary {
        if (call.status != CallStatus.ENDED) {
            val job = watchScope.launch(start = CoroutineStart.LAZY) {
                merge(
                    access.observeAccessChanged(call.callerAccountId),
                    access.observeAccessChanged(call.calleeAccountId),
                ).collect { revalidate(call.callId) }
            }
            watchers.put(call.callId, job)?.cancel()
            job.start()
            // Covers a revocation between the first check and the subscription.
            revalidate(call.callId)
        }
        return calls.value.getValue(call.callId)
    }

    private suspend fun revalidate(callId: String) {
        mutex.withLock {
            val call = calls.value[callId] ?: return
            if (call.status == CallStatus.ENDED) {
                watchers.remove(callId)?.cancel()
                return
            }
            try {
                recheck(call)
            } catch (e: ContractError) {
                // The call has been ended; there is no caller to report to.
            }
        }
    }

    private fun finish(call: CallSessionSummary, reason: CallEndReason): CallSessionSummary =
        save(call.copy(status = CallStatus.ENDED, endReason = reason, endedAtEpochMillis = clock()))
            .also { watchers.remove(call.callId)?.cancel() }

    private fun save(call: CallSessionSummary): CallSessionSummary {
        val next = call.copy(revision = call.revision + 1)
        calls.update { it + (next.callId to next) }
        return next
    }

    private fun hangUpReason(call: CallSessionSummary, by: String): CallEndReason = when {
        call.connectedAtEpochMillis != null -> CallEndReason.COMPLETED
        call.status == CallStatus.RINGING && by == call.calleeAccountId -> CallEndReason.REJECTED
        else -> CallEndReason.CANCELLED
    }

    private fun requireStatus(call: CallSessionSummary, vararg allowed: CallStatus) {
        if (call.status !in allowed) throw ContractError.Conflict(message = "Call is ${call.status}")
    }

    private fun CallSessionSummary.involves(accountId: String) =
        accountId == callerAccountId || accountId == calleeAccountId
}
