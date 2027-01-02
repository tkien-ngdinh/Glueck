package com.glueck.app.features.g3_tracking_chat.data

import org.junit.Assert.assertEquals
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
}
