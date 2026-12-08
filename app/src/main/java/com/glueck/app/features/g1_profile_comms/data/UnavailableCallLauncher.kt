package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateCallRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Used in EMULATOR/FIREBASE until the real C11 source exists (#55); never falls back to fake calls. */
internal object UnavailableCallLauncher : CallLauncher {
    private fun error() = ContractError.NotFound("G1 call source is not configured")

    override suspend fun createCall(request: CreateCallRequest) = Result.failure<CallSessionSummary>(error())
    override suspend fun acceptCall(callId: String) = Result.failure<CallSessionSummary>(error())
    override suspend fun endCall(callId: String) = Result.failure<CallSessionSummary>(error())
    override fun observeCallState(callId: String): Flow<CallSessionSummary> = flow { throw error() }
}
