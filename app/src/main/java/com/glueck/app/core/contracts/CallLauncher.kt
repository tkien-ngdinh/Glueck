package com.glueck.app.core.contracts

import kotlinx.coroutines.flow.Flow

/**
 * C11 1-1 voice/video call contract, owned by G1. See `docs/contracts/C11_call_launcher.md`.
 *
 * The acting account always comes from the T01 session, and permission from C02
 * [AccessChecker.canCall]. Losing that permission ends a running call with
 * [CallEndReason.PERMISSION_REVOKED].
 */
interface CallLauncher {

    /**
     * Starts a call. A callee who is already in another call yields a successful summary that is
     * [CallStatus.ENDED] with [CallEndReason.BUSY], so it can still be shown as a call card.
     *
     * Fails with [ContractError.Busy] when the caller already has an unfinished call,
     * [ContractError.Forbidden] / [ContractError.Expired] when C02 denies the call or media type,
     * and [ContractError.Conflict] when `requestId` is reused for a different request.
     */
    suspend fun createCall(request: CreateCallRequest): Result<CallSessionSummary>

    /**
     * Accepts a ringing call; callee only. Permission is checked again. Fails with
     * [ContractError.Conflict] when the call is already over.
     */
    suspend fun acceptCall(callId: String): Result<CallSessionSummary>

    /**
     * Declines a ringing call; callee only, ending it as [CallEndReason.REJECTED]. Unlike [endCall]
     * it never hangs up: a call already accepted (also on another device of the callee) fails with
     * [ContractError.Conflict] and stays up. A finished call is returned unchanged.
     */
    suspend fun rejectCall(callId: String): Result<CallSessionSummary>

    /**
     * Cancels, rejects or hangs up, depending on who calls it and when. Ending an ended call
     * returns it unchanged.
     */
    suspend fun endCall(callId: String): Result<CallSessionSummary>

    /**
     * Emits snapshots of the latest state, not a log of transitions: a slow collector may miss
     * intermediate statuses and revisions. It always receives the final [CallStatus.ENDED]
     * snapshot, then completes.
     * Only the two participants may observe; others get a [ContractError] thrown by the flow.
     */
    fun observeCallState(callId: String): Flow<CallSessionSummary>
}

enum class CallMediaType {
    AUDIO,
    VIDEO,
}

enum class CallStatus {
    CREATED,
    RINGING,
    /** Accepted, media not yet connected on both sides. */
    CONNECTING,
    IN_CALL,
    RECONNECTING,
    ENDED,
}

enum class CallEndReason {
    /** Hung up after both sides had connected. */
    COMPLETED,
    /** Dropped by either side before the media connected, except a rejection. */
    CANCELLED,
    /** Declined by the callee while ringing. */
    REJECTED,
    BUSY,
    /** Rang until timeout. */
    MISSED,
    PERMISSION_REVOKED,
    /** Network or media failure. */
    FAILED,
}

/**
 * @param requestId Idempotency key chosen by the caller; reuse it only to retry the same request.
 * @param context Where the call was started from. It never adds permission.
 */
data class CreateCallRequest(
    val requestId: String,
    val calleeAccountId: String,
    val mediaType: CallMediaType,
    val context: CallContextRef? = null,
)

/**
 * Call metadata, safe to render as a chat card. A finished call says nothing about whether any
 * care task was done.
 */
data class CallSessionSummary(
    val callId: String,
    val callerAccountId: String,
    val calleeAccountId: String,
    val mediaType: CallMediaType,
    val context: CallContextRef?,
    val status: CallStatus,
    /** Non-null exactly when [status] is [CallStatus.ENDED]. */
    val endReason: CallEndReason?,
    val createdAtEpochMillis: Long,
    /** First time both sides were connected; null if that never happened. */
    val connectedAtEpochMillis: Long?,
    val endedAtEpochMillis: Long?,
    val revision: Long,
    /** True for fake sessions; no media is carried. */
    val isSimulated: Boolean = false,
    /** Names the server saved with the call, so a ringing callee sees who it is. */
    val callerDisplayName: String? = null,
    val calleeDisplayName: String? = null,
) {
    /** Talk time of a finished call; 0 if it never connected or is still running. */
    val durationMillis: Long
        get() = if (connectedAtEpochMillis != null && endedAtEpochMillis != null) {
            (endedAtEpochMillis - connectedAtEpochMillis).coerceAtLeast(0)
        } else {
            0
        }
}
