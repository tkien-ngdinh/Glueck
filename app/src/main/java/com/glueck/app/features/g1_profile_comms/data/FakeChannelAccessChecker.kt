package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.ChannelAccessChecker
import com.glueck.app.core.contracts.ChannelItemRef
import com.glueck.app.core.contracts.SourceRef
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** In-memory stand-in for the C25 channel policy until G3 provides the real [ChannelAccessChecker]. */
@Singleton
class FakeChannelAccessChecker @Inject constructor() : ChannelAccessChecker {
    private data class Member(val joinedAt: Long, val canWrite: Boolean, val isAdmin: Boolean)

    /** Orders joins and sends without depending on a clock. */
    private val sequence = AtomicLong()
    private val members = ConcurrentHashMap<Pair<String, String>, Member>()
    private val sentAt = ConcurrentHashMap<Pair<String, SourceRef>, Long>()

    init {
        join(DEMO_CHANNEL_ID, "fake-owner-001", isAdmin = true)
    }

    override suspend fun canAccess(
        channelId: String,
        accountId: String,
        action: CareAction,
        item: ChannelItemRef?,
    ): Boolean {
        val member = members[channelId to accountId] ?: return false
        val own = item?.createdByAccountId == accountId
        // Sent items follow the current join time, even for their creator; unsent ones are private.
        val visible = item == null ||
            sentAt[channelId to item.source]?.let { it > member.joinedAt } ?: own
        return when (action) {
            CareAction.READ -> visible
            CareAction.WRITE -> member.canWrite && (item == null || member.isAdmin || (own && visible))
            else -> false
        }
    }

    fun join(channelId: String, accountId: String, canWrite: Boolean = true, isAdmin: Boolean = false) {
        members[channelId to accountId] = Member(sequence.incrementAndGet(), canWrite, isAdmin)
    }

    fun leave(channelId: String, accountId: String) {
        members.remove(channelId to accountId)
    }

    /** Records that the message carrying [source] was sent; until then only its creator sees it. */
    fun markSent(channelId: String, source: SourceRef) {
        sentAt.putIfAbsent(channelId to source, sequence.incrementAndGet())
    }

    companion object {
        const val DEMO_CHANNEL_ID = "channel-demo-001"
    }
}
