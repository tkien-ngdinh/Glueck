package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ChannelAccessChecker
import com.glueck.app.core.contracts.ChannelItemRef
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import javax.inject.Inject
import kotlinx.coroutines.tasks.await

internal data class ChannelMetaRecord(val type: String?, val profileId: String?)

internal data class ChannelMemberRecord(
    val role: String?,
    val joinedAtEpochMillis: Long?,
    val removedAtEpochMillis: Long?,
)

internal data class PublishedSourceRecord(
    val exists: Boolean,
    val createdByAccountId: String?,
    val sentAtEpochMillis: Long?,
)

internal interface ChannelAccessRemote {
    suspend fun getChannel(channelId: String): ChannelMetaRecord
    suspend fun getMember(channelId: String, accountId: String): ChannelMemberRecord
    suspend fun getPublishedSource(channelId: String, sourceKey: String): PublishedSourceRecord
}

internal class FirestoreChannelAccessChecker internal constructor(
    private val auth: AuthRepository,
    private val cleanup: SessionCleanupRegistry,
    private val profiles: AccessChecker,
    private val clock: () -> Long = System::currentTimeMillis,
    private val remote: ChannelAccessRemote,
) : ChannelAccessChecker {
    @Inject
    constructor(
        firebase: G4FirebaseClients,
        auth: AuthRepository,
        cleanup: SessionCleanupRegistry,
        profiles: AccessChecker,
    ) : this(
        auth = auth,
        cleanup = cleanup,
        profiles = profiles,
        clock = System::currentTimeMillis,
        remote = FirestoreChannelAccessRemote(firebase),
    )

    override suspend fun canAccess(
        channelId: String,
        accountId: String,
        action: CareAction,
        item: ChannelItemRef?,
    ): Boolean {
        if (!validDocumentKey(channelId) || !validDocumentKey(accountId) || !isCurrent(accountId)) return false
        return try {
            val meta = remote.getChannel(channelId)
            val type = ChannelType.entries.firstOrNull { it.name == meta.type } ?: return false
            if (type == ChannelType.CARE_ENGAGEMENT) {
                val profileId = meta.profileId ?: return false
                // The server's channel read already enforces the engagement, including unscoped owner access.
                if (profiles.checkAccess(accountId, profileId, CareScope.CARE_CHAT, action).isFailure) return false
            }
            val member = remote.getMember(channelId, accountId)
            val role = ChannelMembershipRole.entries.firstOrNull { it.name == member.role } ?: return false
            val membership = ChannelMembership(
                accountId, role, member.joinedAtEpochMillis ?: return false, member.removedAtEpochMillis,
            )
            val now = clock()
            if (!channelItemAllowed(membership, action, null, null, now)) return false
            val sentAt = if (item == null) null else {
                if (!validDocumentKey(item.source.sourceId)) return false
                val reference = remote.getPublishedSource(
                    channelId, "${item.source.sourceType.name}:${item.source.sourceId}",
                )
                if (!reference.exists) null
                else {
                    if (reference.createdByAccountId != item.createdByAccountId) return false
                    reference.sentAtEpochMillis ?: return false
                }
            }
            isCurrent(accountId) && channelItemAllowed(membership, action, item, sentAt, now)
        } catch (error: FirebaseFirestoreException) {
            when (error.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.UNAUTHENTICATED,
                FirebaseFirestoreException.Code.NOT_FOUND -> false
                else -> throw error
            }
        }
    }

    private fun isCurrent(accountId: String): Boolean {
        val session = auth.currentSession.value
        return !cleanup.isTransitioning && session.isSignedIn && session.uid == accountId
    }

    private fun validDocumentKey(value: String): Boolean =
        value.isNotBlank() && value.length <= 256 && '/' !in value && value != "." && value != ".."
}

private class FirestoreChannelAccessRemote(
    private val firebase: G4FirebaseClients,
) : ChannelAccessRemote {
    override suspend fun getChannel(channelId: String): ChannelMetaRecord {
        val meta = channel(channelId).get(Source.SERVER).await()
        return ChannelMetaRecord(meta.getString("type"), meta.getString("profileId"))
    }

    override suspend fun getMember(channelId: String, accountId: String): ChannelMemberRecord {
        val member = channel(channelId).collection("members").document(accountId).get(Source.SERVER).await()
        return ChannelMemberRecord(
            member.getString("role"),
            member.getLong("joinedAtEpochMillis"),
            member.getLong("removedAtEpochMillis"),
        )
    }

    override suspend fun getPublishedSource(channelId: String, sourceKey: String): PublishedSourceRecord {
        val reference = channel(channelId).collection("published_sources").document(sourceKey).get(Source.SERVER).await()
        return PublishedSourceRecord(
            exists = reference.exists(),
            createdByAccountId = reference.getString("createdByAccountId"),
            sentAtEpochMillis = reference.getLong("sentAtEpochMillis"),
        )
    }

    private fun channel(channelId: String) =
        firebase.firestore.collection("care_chat_channels").document(channelId)
}
