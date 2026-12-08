package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.features.g1_profile_comms.model.G1Simulator
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeG1Simulator @Inject constructor(
    private val calls: FakeCallLauncher,
    private val help: FakeHelpRequestRepository,
    private val packs: FakeOfflinePackRepository,
) : G1Simulator {
    override val isAvailable = true

    override suspend fun incomingCall(callerAccountId: String, mediaType: CallMediaType) =
        calls.simulateIncomingCall(callerAccountId, mediaType)

    override suspend fun remoteAccept(callId: String) = calls.simulateRemoteAccept(callId)
    override suspend fun mediaConnected(callId: String) = calls.simulateConnected(callId)
    override suspend fun connectionLost(callId: String) = calls.simulateConnectionLost(callId)
    override suspend fun remoteEnd(callId: String) = calls.simulateRemoteEnd(callId)
    override suspend fun ringTimeout(callId: String) = calls.simulateRingTimeout(callId)
    override suspend fun recipientClaim(requestId: String) = help.simulateRecipientClaim(requestId)
    override fun failNextDownload() = packs.failNextDownload()
}
