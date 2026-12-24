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

internal class FirestoreChannelAccessChecker @Inject constructor(
    private val firebase: G4FirebaseClients,
    private val auth: AuthRepository,
    private val cleanup: SessionCleanupRegistry,
    private val profiles: AccessChecker,
) : ChannelAccessChecker {
    override suspend fun canAccess(
        channelId: String,
        accountId: String,
        action: CareAction,
        item: ChannelItemRef?,
    ): Boolean {
        if (!validDocumentKey(channelId) || !validDocumentKey(accountId) || !isCurrent(accountId)) return false
        val channel = firebase.firestore.collection("care_chat_channels").document(channelId)
        return try {
            val meta = channel.get(Source.SERVER).await()
            val type = ChannelType.entries.firstOrNull { it.name == meta.getString("type") } ?: return false
            if (type == ChannelType.CARE_ENGAGEMENT) {
                val profileId = meta.getString("profileId") ?: return false
                // The server's channel read already enforces the engagement, including unscoped owner access.
                if (profiles.checkAccess(accountId, profileId, CareScope.CARE_CHAT, action).isFailure) return false
            }
            val member = channel.collection("members").document(accountId).get(Source.SERVER).await()
            val role = ChannelMembershipRole.entries.firstOrNull { it.name == member.getString("role") } ?: return false
            val membership = ChannelMembership(
                accountId, role, member.getLong("joinedAtEpochMillis") ?: return false, member.getLong("removedAtEpochMillis"),
            )
            val now = System.currentTimeMillis()
            if (!channelItemAllowed(membership, action, null, null, now)) return false
            val sentAt = if (item == null) null else {
                if (!validDocumentKey(item.source.sourceId)) return false
                val reference = channel.collection("published_sources")
                    .document("${item.source.sourceType.name}:${item.source.sourceId}")
                    .get(Source.SERVER).await()
                if (!reference.exists()) null
                else {
                    if (reference.getString("createdByAccountId") != item.createdByAccountId) return false
                    reference.getLong("sentAtEpochMillis") ?: return false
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
