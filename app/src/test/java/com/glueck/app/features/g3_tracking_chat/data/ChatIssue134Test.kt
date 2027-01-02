package com.glueck.app.features.g3_tracking_chat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ChatIssue134Test {
    @Test
    fun validateChatMediaLimits_enforcesImageVideoAndVoiceCaps() {
        // Image <= 5 MB
        assertNull(validateChatMediaLimits(LiveChatMessageType.MEDIA_IMAGE, 2L * 1024L * 1024L, null))
        assertNotNull(validateChatMediaLimits(LiveChatMessageType.MEDIA_IMAGE, CHAT_MAX_IMAGE_BYTES + 1L, null))
        assertNotNull(validateChatMediaLimits(LiveChatMessageType.MEDIA_IMAGE, 0L, null))

        // Video <= 20 MB and <= 30s
        assertNull(validateChatMediaLimits(LiveChatMessageType.MEDIA_VIDEO, 10L * 1024L * 1024L, 25_000L))
        assertNotNull(validateChatMediaLimits(LiveChatMessageType.MEDIA_VIDEO, CHAT_MAX_VIDEO_BYTES + 1L, 10_000L))
        assertNotNull(validateChatMediaLimits(LiveChatMessageType.MEDIA_VIDEO, 1_000_000L, 31_000L))

        // Voice <= 5 MB and <= 60s
        assertNull(validateChatMediaLimits(LiveChatMessageType.VOICE, 512_000L, 45_000L))
        assertNotNull(validateChatMediaLimits(LiveChatMessageType.VOICE, CHAT_MAX_VOICE_BYTES + 1L, 20_000L))
        assertNotNull(validateChatMediaLimits(LiveChatMessageType.VOICE, 512_000L, 61_000L))
    }

    @Test
    fun visitDataScope_containsVaccinationAsFifthScope() {
        assertEquals(5, VisitDataScope.entries.size)
        assertTrue(VisitDataScope.VACCINATION in VisitDataScope.entries)
    }

    @Test
    fun migration4To5_targetsExpectedVersionRange() {
        assertEquals(4, G3_TRACKING_MIGRATION_4_5.startVersion)
        assertEquals(5, G3_TRACKING_MIGRATION_4_5.endVersion)
    }

    @Test
    fun localDayKey_separatesVietnamMidnightFromPreviousEvening() {
        val prevTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"))
            // 2027-01-01 23:30 ICT (16:30 UTC) vs 2027-01-02 01:00 ICT (18:00 UTC)
            val beforeMidnight = java.time.Instant.parse("2027-01-01T16:30:00Z").toEpochMilli()
            val afterMidnight = java.time.Instant.parse("2027-01-01T18:00:00Z").toEpochMilli()
            val keyBefore = com.glueck.app.features.g3_tracking_chat.ui.localDayKey(beforeMidnight)
            val keyAfter = com.glueck.app.features.g3_tracking_chat.ui.localDayKey(afterMidnight)
            assertNotEquals(keyBefore, keyAfter)
        } finally {
            TimeZone.setDefault(prevTz)
        }
    }

    @Test
    fun shouldWipeChannelOnFailure_onlyWipesOnAuthLossOrRevokedChannel() {
        val forbidden = com.glueck.app.core.contracts.ContractError.Forbidden("denied")
        val unauth = com.glueck.app.core.contracts.ContractError.Unauthenticated("signed out")
        val expired = com.glueck.app.core.contracts.ContractError.Expired("expired")
        val network = com.glueck.app.core.contracts.ContractError.Network("offline")
        val docScope = ChatRecipientMissingScopeException("member missing scope")

        // Auth loss always wipes
        assertTrue(shouldWipeChannelOnFailure(unauth) { true })
        assertTrue(shouldWipeChannelOnFailure(expired) { true })

        // Forbidden wipes ONLY if channel READ access is revoked
        assertTrue(shouldWipeChannelOnFailure(forbidden) { false })
        org.junit.Assert.assertFalse(shouldWipeChannelOnFailure(forbidden) { true })

        // Message-level / transient errors never wipe outbox or cache
        org.junit.Assert.assertFalse(shouldWipeChannelOnFailure(docScope) { false })
        org.junit.Assert.assertFalse(shouldWipeChannelOnFailure(network) { false })
    }

    @Test
    fun buildChatLocationShareRequest_attachesInitialPointAndDeviceId() {
        val point = com.glueck.app.core.contracts.LocationPoint(
            latitude = 10.7769,
            longitude = 106.7009,
            accuracyMeters = 12f,
            capturedAtEpochMillis = 1_800_000_000_000L,
            sequence = 1L,
        )
        val req = com.glueck.app.features.g3_tracking_chat.viewmodel.buildChatLocationShareRequest(
            actorId = "acc-1",
            profileId = "prof-1",
            deviceId = "android-id-xyz",
            channelId = "ch-1",
            viewerAccountIds = setOf("acc-2"),
            initialPoint = point,
            requestId = "req-1",
        )
        assertEquals(point, req.initialPoint)
        assertEquals("android-id-xyz", req.deviceId)
        assertEquals(setOf("acc-2"), req.viewerAccountIds)
        assertTrue(req.restrictViewers)

        val fallback = com.glueck.app.features.g3_tracking_chat.viewmodel.buildChatLocationShareRequest(
            actorId = "acc-1",
            profileId = "prof-1",
            deviceId = "",
            channelId = "ch-1",
            viewerAccountIds = setOf("acc-2"),
            initialPoint = point,
            requestId = "req-2",
        )
        assertTrue(fallback.deviceId.isNotBlank())
        assertNotEquals("android-live", fallback.deviceId)
    }

    @Test
    fun capLocationViewers_enforcesMaxThreeForLargeChannels() {
        val sixMembers = listOf("me", "p1", "p2", "p3", "p4", "p5")
        val auto = com.glueck.app.features.g3_tracking_chat.viewmodel.capLocationViewers(sixMembers, "me")
        assertEquals(3, auto.size)
        assertTrue("me" !in auto)

        val chosen = com.glueck.app.features.g3_tracking_chat.viewmodel.capLocationViewers(
            sixMembers,
            "me",
            selectedViewerIds = setOf("p2", "p4", "p5", "p1", "me"),
        )
        assertEquals(3, chosen.size)
        assertTrue("me" !in chosen)

        val twoPeers = listOf("me", "p1", "p2")
        assertEquals(
            setOf("p1", "p2"),
            com.glueck.app.features.g3_tracking_chat.viewmodel.capLocationViewers(twoPeers, "me"),
        )
    }

    @Test
    fun resolveMemberLabel_prefersDirectoryDisplayName() {
        val names = mapOf("uid-abcdef123456" to "Bác sĩ Lan")
        assertEquals(
            "Bác sĩ Lan",
            com.glueck.app.features.g3_tracking_chat.viewmodel.resolveMemberLabel("uid-abcdef123456", names) { "Member · $it" },
        )
        assertEquals(
            "Member · uid-99",
            com.glueck.app.features.g3_tracking_chat.viewmodel.resolveMemberLabel("uid-999999", names) { "Member · $it" },
        )
    }

    @Test
    fun channelItemAllowed_allowsLaggingDeviceClockForServerTimestamps() {
        val serverNow = 1_800_000_000_000L
        val laggingDeviceNow = serverNow - 180_000L // 3 minutes behind NTP UTC (like Pixel_8 vs Render)
        val member = ChannelMembership(
            accountId = "acc-creator",
            role = ChannelMembershipRole.ADMIN,
            joinedAtEpochMillis = serverNow,
            removedAtEpochMillis = null,
        )
        val item = com.glueck.app.core.contracts.ChannelItemRef(
            source = com.glueck.app.core.contracts.SourceRef(
                sourceType = com.glueck.app.core.contracts.SourceType.DOCUMENT,
                sourceId = "doc-1",
            ),
            createdByAccountId = "acc-peer",
        )
        assertTrue(channelItemAllowed(member, com.glueck.app.core.contracts.CareAction.READ, null, null, laggingDeviceNow))
        assertTrue(channelItemAllowed(member, com.glueck.app.core.contracts.CareAction.READ, item, serverNow + 5_000L, laggingDeviceNow))
        assertFalse(channelItemAllowed(member, com.glueck.app.core.contracts.CareAction.READ, item, serverNow - 1L, laggingDeviceNow))
        assertFalse(channelItemAllowed(member.copy(removedAtEpochMillis = serverNow + 1_000L), com.glueck.app.core.contracts.CareAction.READ, null, null, serverNow + 5_000L))
    }
}
