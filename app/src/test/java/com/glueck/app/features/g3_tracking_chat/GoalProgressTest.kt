package com.glueck.app.features.g3_tracking_chat

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.ChannelItemRef
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.features.g3_tracking_chat.data.ChannelMembership
import com.glueck.app.features.g3_tracking_chat.data.ChannelMembershipRole
import com.glueck.app.features.g3_tracking_chat.data.GoalStatus
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.HealthReading
import com.glueck.app.features.g3_tracking_chat.data.SYMPTOM_CLOCK_SKEW_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.SelfCareGoal
import com.glueck.app.features.g3_tracking_chat.data.SymptomEvent
import com.glueck.app.features.g3_tracking_chat.data.channelItemAllowed
import com.glueck.app.features.g3_tracking_chat.data.effectiveGoal
import com.glueck.app.features.g3_tracking_chat.data.goalProgress
import com.glueck.app.features.g3_tracking_chat.data.isValidSymptomEvent
import com.glueck.app.features.g3_tracking_chat.data.previewDueDate
import com.glueck.app.features.g3_tracking_chat.ui.resolveAttemptOperationId
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalProgressTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val trackingZone = TimeZone.getTimeZone(zone.id)
    private val monday = LocalDate.of(2026, 12, 21)

    @Test
    fun goalChangesApplyFromTheirEffectiveDayAndLeaveMissingDataSeparate() {
        val day = monday.toEpochDay()
        val old = SelfCareGoal("initial", HealthMetric.Steps, 5000.0, day, GoalStatus.ACTIVE, 1)
        val replacement = old.copy(id = "next", dailyTarget = 6000.0, effectiveDay = day + 7, createdAt = 2)
        val reading = HealthReading(HealthMetric.Steps, 0.0, monday.atStartOfDay(zone).toInstant().toEpochMilli())
        val versions = listOf(old, replacement)

        val previousWeek = goalProgress(HealthMetric.Steps, day, versions, listOf(reading), trackingZone)
        val nextWeek = goalProgress(HealthMetric.Steps, day + 7, versions, emptyList(), trackingZone)

        assertEquals(old, previousWeek.last().goal)
        assertEquals(replacement, nextWeek.first().goal)
        assertEquals(0.0, previousWeek.first().amount ?: error("Missing recorded zero"), 0.0)
        assertNull(previousWeek[1].amount)
    }

    @Test
    fun scheduledTargetDoesNotResumeAPausedGoal() {
        val day = monday.toEpochDay()
        val active = SelfCareGoal("active", HealthMetric.Water, 1500.0, day, GoalStatus.ACTIVE, 1)
        val change = active.copy(id = "target", dailyTarget = 1600.0, effectiveDay = day + 7, createdAt = 2, phaseChange = false)
        val pause = active.copy(id = "pause", effectiveDay = day + 2, status = GoalStatus.PAUSED, createdAt = 3)
        val resumed = change.copy(id = "resume", effectiveDay = day + 8, createdAt = 4, phaseChange = true)
        val versions = listOf(active, change, pause, resumed)
        assertEquals(GoalStatus.ACTIVE, effectiveGoal(versions, day + 1)?.status)
        assertEquals(GoalStatus.PAUSED, effectiveGoal(versions, day + 7)?.status)
        assertEquals(1600.0, effectiveGoal(versions, day + 7)?.dailyTarget)
        assertEquals(GoalStatus.ACTIVE, effectiveGoal(versions, day + 8)?.status)
    }

    @Test
    fun sleepAcrossMidnightIsSplitUsingTheSourceIntervalWithoutDoubleCounting() {
        val start = monday.atTime(23, 0).atZone(zone).toInstant().toEpochMilli()
        val end = monday.plusDays(1).atTime(6, 0).atZone(zone).toInstant().toEpochMilli()
        val reading = HealthReading(HealthMetric.Sleep, 7.0, end, true, "sleep-id", start)
        val days = goalProgress(HealthMetric.Sleep, monday.toEpochDay(), emptyList(), listOf(reading, reading), trackingZone)

        assertEquals(1.0, days[0].amount ?: error("Missing first day"), 0.0)
        assertEquals(6.0, days[1].amount ?: error("Missing second day"), 0.0)
        assertEquals(listOf(reading), days[1].evidence)
        assertNull(days[2].amount)
    }

    @Test
    fun channelItemPolicyUsesPublicationTimeAndCurrentMembership() {
        val member = ChannelMembership("member", ChannelMembershipRole.MEMBER, 100, null)
        val item = ChannelItemRef(SourceRef(SourceType.CHAT_MESSAGE, "item"), "sender")
        assertFalse(channelItemAllowed(member, CareAction.READ, item, 99, 200))
        assertTrue(channelItemAllowed(member, CareAction.READ, item, 100, 200))
        assertFalse(channelItemAllowed(member, CareAction.READ, item, null, 200))
        assertTrue(channelItemAllowed(member, CareAction.READ, item.copy(createdByAccountId = "member"), null, 200))
        assertFalse(channelItemAllowed(member, CareAction.WRITE, item, 100, 200))
        assertTrue(channelItemAllowed(member.copy(role = ChannelMembershipRole.ADMIN), CareAction.WRITE, item, 100, 200))
        assertFalse(channelItemAllowed(member.copy(removedAtEpochMillis = 180), CareAction.READ, item, 100, 200))
    }

    @Test
    fun dueDatePreviewKeepsOldAndNewReferenceDates() {
        val proposed = monday.plusDays(3)
        val preview = previewDueDate(monday.toEpochDay(), proposed.toEpochDay())
        assertEquals(monday.minusWeeks(40).toEpochDay(), preview.originalPregnancyStart)
        assertEquals(proposed.minusWeeks(40).toEpochDay(), preview.proposedPregnancyStart)
    }

    @Test
    fun malformedSleepIntervalWithStartAtOrAfterEndIsIgnoredWithoutNegativeProgress() {
        val noon = monday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val sameStart = HealthReading(HealthMetric.Sleep, 0.0, noon, true, "same", noon)
        val reversed = HealthReading(HealthMetric.Sleep, 2.0, noon, true, "reversed", noon + 3_600_000L)
        val zeroStart = HealthReading(HealthMetric.Sleep, 3.0, noon, true, "zero", 0L)
        val legacy = HealthReading(HealthMetric.Sleep, 6.5, noon, true, "legacy", null)

        val badOnly = goalProgress(HealthMetric.Sleep, monday.toEpochDay(), emptyList(), listOf(sameStart, reversed, zeroStart), trackingZone)
        assertNull(badOnly[0].amount)
        assertTrue(badOnly[0].evidence.isEmpty())

        val withLegacy = goalProgress(HealthMetric.Sleep, monday.toEpochDay(), emptyList(), listOf(sameStart, reversed, zeroStart, legacy), trackingZone)
        assertEquals(6.5, withLegacy[0].amount ?: error("Legacy sleep missing"), 0.0)
        assertEquals(listOf(legacy), withLegacy[0].evidence)
    }

    @Test
    fun operationIdStaysStableOnIdenticalRetryAndRotatesWhenPayloadChanges() {
        val first = resolveAttemptOperationId("op-1", null, "Steps|5000|20812|ACTIVE") { "op-2" }
        val retry = resolveAttemptOperationId(first, "Steps|5000|20812|ACTIVE", "Steps|5000|20812|ACTIVE") { "op-3" }
        val changed = resolveAttemptOperationId(retry, "Steps|5000|20812|ACTIVE", "Steps|5000|20812|PAUSED") { "op-4" }

        assertEquals("op-1", first)
        assertEquals("op-1", retry)
        assertEquals("op-4", changed)
    }

    @Test
    fun symptomValidatorAllowsMinorClockSkewAndRejectsFarFutureOrMalformedEntries() {
        val now = 1_798_000_000_000L
        assertTrue(isValidSymptomEvent(SymptomEvent("s-1", "Mild cough", now + 30_000L), now))
        assertTrue(isValidSymptomEvent(SymptomEvent("s-2", "Mild cough", now + SYMPTOM_CLOCK_SKEW_MILLIS), now))
        assertFalse(isValidSymptomEvent(SymptomEvent("s-3", "Mild cough", now + SYMPTOM_CLOCK_SKEW_MILLIS + 1L), now))
        assertFalse(isValidSymptomEvent(SymptomEvent("s-4", "Mild cough", 0L), now))
        assertFalse(isValidSymptomEvent(SymptomEvent("s-5", "   ", now), now))
        assertFalse(isValidSymptomEvent(SymptomEvent("s-6", "x".repeat(501), now), now))
        assertFalse(isValidSymptomEvent(SymptomEvent("a/b", "Valid", now), now))
        assertFalse(isValidSymptomEvent(SymptomEvent("..", "Valid", now), now))
    }
}
