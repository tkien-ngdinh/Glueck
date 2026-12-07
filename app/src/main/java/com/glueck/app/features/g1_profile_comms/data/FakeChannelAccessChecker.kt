package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.ChannelAccessChecker
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** In-memory stand-in for C25 membership until G3 provides the real [ChannelAccessChecker]. */
@Singleton
class FakeChannelAccessChecker @Inject constructor() : ChannelAccessChecker {
    private val members = ConcurrentHashMap.newKeySet<Pair<String, String>>().apply {
        add(DEMO_CHANNEL_ID to "fake-owner-001")
    }

    override suspend fun isActiveMember(channelId: String, accountId: String): Boolean =
        (channelId to accountId) in members

    fun join(channelId: String, accountId: String) {
        members.add(channelId to accountId)
    }

    fun leave(channelId: String, accountId: String) {
        members.remove(channelId to accountId)
    }

    companion object {
        const val DEMO_CHANNEL_ID = "channel-demo-001"
    }
}
