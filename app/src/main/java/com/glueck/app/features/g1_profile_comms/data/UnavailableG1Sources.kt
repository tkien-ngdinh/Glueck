package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.model.ContactDirectory
import com.glueck.app.features.g1_profile_comms.model.G1Simulator
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.Mood
import com.glueck.app.features.g1_profile_comms.model.OfflinePack
import com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository
import com.glueck.app.features.g1_profile_comms.model.PackItem
import com.glueck.app.features.g1_profile_comms.model.PrivateNote
import com.glueck.app.features.g1_profile_comms.model.PrivateSpaceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/* Used in EMULATOR/FIREBASE until the real sources exist; they never fall back to fake data. */

private fun error() = ContractError.NotFound("G1 source is not configured")

private fun <T> unavailable(): Result<T> = Result.failure(error())

internal val UnavailableContactDirectory = ContactDirectory { unavailable() }

internal object UnavailablePrivateSpaceRepository : PrivateSpaceRepository {
    override suspend fun notes() = unavailable<List<PrivateNote>>()
    override suspend fun save(noteId: String, text: String, mood: Mood) = unavailable<PrivateNote>()
    override suspend fun delete(noteId: String) = unavailable<Unit>()
    override suspend fun deleteAll() = unavailable<Unit>()
    override suspend fun aiConsent() = unavailable<Boolean>()
    override suspend fun setAiConsent(granted: Boolean) = unavailable<Unit>()
}

internal object UnavailableHelpRequestRepository : HelpRequestRepository {
    override fun observeRequests(): Flow<List<HelpRequest>> = flow { throw error() }
    override suspend fun create(draft: HelpDraft) = unavailable<HelpRequest>()
    override suspend fun claim(requestId: String, baseRevision: Long) = unavailable<HelpRequest>()
    override suspend fun cancel(requestId: String) = unavailable<HelpRequest>()
    override suspend fun complete(requestId: String) = unavailable<HelpRequest>()
}

internal object UnavailableOfflinePackRepository : OfflinePackRepository {
    override fun observePack(profileId: String): Flow<OfflinePack?> = flow { throw error() }
    override suspend fun requireOwner(profileId: String) = unavailable<Unit>()
    override suspend fun create(profileId: String, documentIds: Set<String>) = unavailable<Unit>()
    override suspend fun resume(profileId: String) = unavailable<Unit>()
    override suspend fun checkFreshness(profileId: String) = unavailable<Unit>()
    override suspend fun openItem(profileId: String, item: PackItem) = unavailable<ByteArray>()
    override suspend fun delete(profileId: String) = unavailable<Unit>()
}

internal object UnavailableG1Simulator : G1Simulator {
    override val isAvailable = false
    override suspend fun incomingCall(callerAccountId: String, mediaType: CallMediaType) =
        unavailable<CallSessionSummary>()
    override suspend fun remoteAccept(callId: String) = unavailable<CallSessionSummary>()
    override suspend fun mediaConnected(callId: String) = unavailable<CallSessionSummary>()
    override suspend fun connectionLost(callId: String) = unavailable<CallSessionSummary>()
    override suspend fun remoteEnd(callId: String) = unavailable<CallSessionSummary>()
    override suspend fun ringTimeout(callId: String) = unavailable<CallSessionSummary>()
    override suspend fun recipientClaim(requestId: String) = unavailable<HelpRequest>()
    override fun failNextDownload() = Unit
}
