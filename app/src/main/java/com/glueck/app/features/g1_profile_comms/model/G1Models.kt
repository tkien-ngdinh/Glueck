package com.glueck.app.features.g1_profile_comms.model

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.LocationShareCardRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/*
 * G1-internal models and data sources for S11, S16, S18 and S19. Nothing here is shared with other
 * packages; cross-package APIs stay in core/contracts.
 */

/** Someone the signed-in account may currently call. */
data class Contact(
    val accountId: String,
    /** Known for the demo accounts only; the real directory has no role to show. */
    val role: CareRole?,
    val allowsAudio: Boolean,
    val allowsVideo: Boolean,
    /** From `user_directory`; null for demo accounts and accounts that have no entry yet. */
    val displayName: String? = null,
)

fun interface ContactDirectory {
    suspend fun callableContacts(): Result<List<Contact>>
}

// region C16

enum class Mood { GOOD, OKAY, LOW }

data class PrivateNote(
    val noteId: String,
    val text: String,
    val mood: Mood,
    val updatedAtEpochMillis: Long,
)

/** Notes of the signed-in account only. No other package or account can read them. */
interface PrivateSpaceRepository {
    /** True when opening the notes needs the device's biometric or screen lock (real modes). */
    val requiresDeviceAuth: Boolean get() = false

    suspend fun notes(): Result<List<PrivateNote>>

    /** Saving the same [noteId] again replaces the note. */
    suspend fun save(noteId: String, text: String, mood: Mood): Result<PrivateNote>

    suspend fun delete(noteId: String): Result<Unit>

    suspend fun deleteAll(): Result<Unit>

    /** Whether the account lets the assistant use its data. Off until the user turns it on. */
    suspend fun aiConsent(): Result<Boolean>

    suspend fun setAiConsent(granted: Boolean): Result<Unit>
}

// endregion
// region C18

enum class HelpReason { PICK_UP_ITEMS, TRANSPORT, KEEP_COMPANY, OTHER }

enum class HelpStatus {
    WAITING,
    CLAIMED,
    COMPLETED,
    CANCELLED,
    ;

    val isFinished: Boolean get() = this == COMPLETED || this == CANCELLED
}

data class HelpClaim(
    val accountId: String,
    val claimedAtEpochMillis: Long,
)

data class HelpRequest(
    val requestId: String,
    val requesterAccountId: String,
    val reason: HelpReason,
    val note: String,
    val recipientAccountIds: Set<String>,
    val status: HelpStatus,
    /** The single person responsible; null until somebody claims. */
    val claim: HelpClaim?,
    val createdAtEpochMillis: Long,
    /** After this, an unclaimed request asks the requester to contact someone else. */
    val respondByEpochMillis: Long,
    val revision: Long,
    /** The requester's active profile when it was sent; T02b needs it to route the push. Null when unknown. */
    val profileId: String? = null,
    /** The sender's C24 card: a reference only, never coordinates. */
    val locationShare: LocationShareCardRef? = null,
) {
    /** NEED_FOLLOW_UP: the response window passed and nobody has taken responsibility. */
    fun needsFollowUp(nowEpochMillis: Long): Boolean =
        status == HelpStatus.WAITING && nowEpochMillis > respondByEpochMillis
}

data class HelpDraft(
    /** Caller-generated stable ID; retrying the same draft does not create a second request. */
    val requestId: String,
    val reason: HelpReason,
    val note: String,
    val recipientAccountIds: Set<String>,
    /** The profile the request was written for; fixed for every retry. Null means the active one. */
    val profileId: String? = null,
    val locationShare: LocationShareCardRef? = null,
)

interface HelpRequestRepository {
    /** Requests the signed-in account sent or was asked to help with, newest first. */
    fun observeRequests(): Flow<List<HelpRequest>>

    suspend fun create(draft: HelpDraft): Result<HelpRequest>

    /**
     * Takes responsibility. Only one recipient can win; claiming again as the winner returns the
     * request unchanged, anyone else gets a Conflict.
     */
    suspend fun claim(requestId: String, baseRevision: Long): Result<HelpRequest>

    /** Requester only. */
    suspend fun cancel(requestId: String): Result<HelpRequest>

    /** Requester or the person who claimed. */
    suspend fun complete(requestId: String): Result<HelpRequest>
}

// endregion
// region C19

enum class PackItemStatus { PENDING, DOWNLOADING, VERIFIED, FAILED }

enum class PackStatus { DOWNLOADING, INCOMPLETE, READY, STALE }

data class PackItem(
    val documentId: String,
    val title: String,
    val mimeType: String,
    val revision: Long,
    val sizeBytes: Long,
    val checksumSha256: String,
    val status: PackItemStatus,
)

data class OfflinePack(
    val profileId: String,
    val ownerAccountId: String,
    val createdAtEpochMillis: Long,
    val items: List<PackItem>,
    val status: PackStatus,
) {
    val totalBytes: Long get() = items.sumOf { it.sizeBytes }
    val verifiedCount: Int get() = items.count { it.status == PackItemStatus.VERIFIED }
}

/** One offline pack per profile, for the profile owner only. */
interface OfflinePackRepository {
    /** The pack the user can open now; while the first pack is still downloading, that one. */
    fun observePack(profileId: String): Flow<OfflinePack?>

    /** A newer pack being built while [observePack] still emits the one in use; null otherwise. */
    fun observeReplacement(profileId: String): Flow<OfflinePack?> = flowOf(null)

    /** Fails with Forbidden unless the signed-in account owns the profile. */
    suspend fun requireOwner(profileId: String): Result<Unit>

    /** Replaces the profile's pack with a new manifest of [documentIds] and downloads it. */
    suspend fun create(profileId: String, documentIds: Set<String>): Result<Unit>

    /** Downloads the parts that are not verified yet. Conflict if a source document has changed. */
    suspend fun resume(profileId: String): Result<Unit>

    /** Marks the pack stale when a source document has a newer revision. */
    suspend fun checkFreshness(profileId: String): Result<Unit>

    /**
     * Reads the verified part that matches [item] exactly (document, revision and checksum), from
     * whichever pack holds it, without touching the source. NotFound if no pack holds that exact part.
     */
    suspend fun openItem(profileId: String, item: PackItem): Result<ByteArray>

    suspend fun delete(profileId: String): Result<Unit>

    companion object {
        const val MAX_FILES = 20
        const val MAX_BYTES = 50L * 1024 * 1024
    }
}

// endregion

/** Stands in for the other phone, the media layer and a bad network. Only available in FAKE mode. */
interface G1Simulator {
    val isAvailable: Boolean

    suspend fun incomingCall(callerAccountId: String, mediaType: CallMediaType): Result<CallSessionSummary>
    suspend fun remoteAccept(callId: String): Result<CallSessionSummary>
    suspend fun mediaConnected(callId: String): Result<CallSessionSummary>
    suspend fun connectionLost(callId: String): Result<CallSessionSummary>
    suspend fun remoteEnd(callId: String): Result<CallSessionSummary>
    suspend fun ringTimeout(callId: String): Result<CallSessionSummary>

    /** Another recipient takes the request. */
    suspend fun recipientClaim(requestId: String): Result<HelpRequest>

    /** The next offline pack file fails to download. */
    fun failNextDownload()
}
