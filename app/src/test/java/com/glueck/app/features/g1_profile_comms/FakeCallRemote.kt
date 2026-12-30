package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.CreateCallRequest
import com.glueck.app.features.g1_profile_comms.data.CallRemote
import com.glueck.app.features.g1_profile_comms.data.CallToken
import com.glueck.app.features.g1_profile_comms.data.MediaReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/** Scripted server: every call answers [reply] or throws [failure]. Records what was asked. */
class FakeCallRemote(
    var reply: CallSessionSummary? = null,
    var failure: Exception? = null,
) : CallRemote {
    val asked = mutableListOf<String>()

    private fun answer(what: String): CallSessionSummary {
        asked += what
        failure?.let { throw it }
        return reply ?: error("no reply scripted")
    }

    override suspend fun create(request: CreateCallRequest) = answer("create:${request.requestId}")
    override suspend fun accept(callId: String) = answer("accept:$callId")
    override suspend fun reject(callId: String) = answer("reject:$callId")
    override suspend fun end(callId: String) = answer("end:$callId")
    override suspend fun reportMedia(callId: String, state: MediaReport) = answer("media:$callId:$state")
    override suspend fun token(callId: String): CallToken {
        asked += "token:$callId"
        failure?.let { throw it }
        return CallToken("wss://example.invalid", "t")
    }

    override fun observe(callId: String): Flow<CallSessionSummary> =
        reply?.let { flowOf(it) } ?: emptyFlow()

    var recentCalls = emptyList<CallSessionSummary>()

    override suspend fun recent(accountId: String, limit: Int): List<CallSessionSummary> {
        asked += "recent:$accountId"
        failure?.let { throw it }
        return recentCalls.take(limit)
    }

    override fun observeIncoming(accountId: String): Flow<CallSessionSummary?> =
        flowOf(reply?.takeIf { it.status == CallStatus.RINGING })
}
