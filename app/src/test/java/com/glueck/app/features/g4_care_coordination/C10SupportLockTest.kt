package com.glueck.app.features.g4_care_coordination

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g4_care_coordination.data.C10ShiftLockLogic
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import com.glueck.app.features.g4_care_coordination.data.SupportEngagementItem
import com.glueck.app.features.g4_care_coordination.data.SupportEventType
import com.glueck.app.features.g4_care_coordination.data.SupportShiftItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for C10 Support Engagement lifecycle, atomic shift claim/lock conflict checks,
 * overnight window overlap detection, and community/coordination events (#109).
 */
class C10SupportLockTest {

    private fun activeEngagement(status: EngagementStatus = EngagementStatus.ACTIVE) =
        SupportEngagementItem(
            engagementId = "eng-109",
            helperName = "Cô Mai",
            scopeSummary = "SUPPORT_SHIFTS",
            periodLabel = "20/12 - 27/12/2026",
            proposalRevision = 2L,
            status = status,
        )

    @Test
    fun `validateShiftClaim blocks already-claimed shifts, closed engagements, and overnight overlaps while allowing adjacent shifts`() {
        val eng = activeEngagement()
        val openShift = SupportShiftItem("s-1", "eng-109", "2026-12-20", 14, 18, null, ShiftStatus.OPEN)
        val claimedShift = openShift.copy(status = ShiftStatus.CLAIMED, assignedHelperUid = "uid-a", assignedHelperName = "Cô Mai")

        // Already claimed -> Conflict
        val alreadyClaimedErr = runCatching {
            C10ShiftLockLogic.validateShiftClaim(eng, claimedShift, listOf(claimedShift), "uid-b", "Chị Hoa")
        }.exceptionOrNull()
        assertTrue(alreadyClaimedErr is ContractError.Conflict)

        // Closed engagement -> Forbidden
        val closedErr = runCatching {
            C10ShiftLockLogic.validateShiftClaim(activeEngagement(EngagementStatus.CLOSED), openShift, emptyList(), "uid-a", "Cô Mai")
        }.exceptionOrNull()
        assertTrue(closedErr is ContractError.Forbidden)

        // Adjacent non-overlapping shift (18:00 - 22:00 after 14:00 - 18:00) -> allowed
        val adjacent = SupportShiftItem("s-2", "eng-109", "2026-12-20", 18, 22, null, ShiftStatus.OPEN)
        C10ShiftLockLogic.validateShiftClaim(eng, adjacent, listOf(claimedShift), "uid-a", "Cô Mai")

        // Overnight overlap (22:00 - 06:00 overlaps 23:00 - 03:00) -> Conflict
        val nightClaimed = SupportShiftItem("s-3", "eng-109", "2026-12-20", 22, 6, "Cô Mai", ShiftStatus.CLAIMED, "uid-a", 2L)
        val nightTarget = SupportShiftItem("s-4", "eng-109", "2026-12-20", 23, 3, null, ShiftStatus.OPEN)
        val overnightErr = runCatching {
            C10ShiftLockLogic.validateShiftClaim(eng, nightTarget, listOf(nightClaimed), "uid-a", "Cô Mai")
        }.exceptionOrNull()
        assertTrue(overnightErr is ContractError.Conflict)

        assertTrue(C10ShiftLockLogic.isValidShiftWindow(14, 18))
        assertFalse(C10ShiftLockLogic.isValidShiftWindow(14, 14))
        assertFalse(C10ShiftLockLogic.isValidShiftWindow(24, 25))
    }

    @Test
    fun `concurrent shift claims allow exactly one winner and record C10 coordination events`() = runTest {
        val repo = FakeG4CareRepository()
        val engId = "eng-race-109"
        repo.createEngagement(
            engagementId = engId,
            helperName = "Nhóm hỗ trợ",
            scopeSummary = "SUPPORT_SHIFTS",
            periodLabel = "20/12 - 27/12/2026",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
        ).getOrThrow()

        val shift = repo.createShift(
            engagementId = engId,
            dayLabel = "2026-12-21",
            startHour = 14,
            endHour = 18,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
        ).getOrThrow()

        val results = listOf(
            async { repo.claimShift(shift.shiftId, "Cô Mai", engId, FakeAccessChecker.DEFAULT_PROFILE_ID) },
            async { repo.claimShift(shift.shiftId, "Chị Hoa", engId, FakeAccessChecker.DEFAULT_PROFILE_ID) },
        ).awaitAll()

        assertEquals(1, results.count { it.isSuccess })
        assertEquals(1, results.count { it.exceptionOrNull() is ContractError.Conflict })

        repo.postSupportEvent(
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            engagementId = engId,
            eventType = SupportEventType.COMMUNITY_NOTE,
            title = "Thông báo bàn giao chiều",
            detail = "Đem theo sổ đo huyết áp.",
            actorName = "Chủ hồ sơ",
        ).getOrThrow()

        val events = repo.observeSupportEvents(FakeAccessChecker.DEFAULT_PROFILE_ID, engId).first()
        assertTrue(events.any { it.eventType == SupportEventType.ENGAGEMENT_CREATED })
        assertTrue(events.any { it.eventType == SupportEventType.SHIFT_CLAIMED })
        assertTrue(events.any { it.eventType == SupportEventType.COMMUNITY_NOTE })

        repo.closeEngagement(engId, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow()
        val closedShifts = repo.observeShifts(engId, FakeAccessChecker.DEFAULT_PROFILE_ID).first()
        assertTrue(closedShifts.all { it.status == ShiftStatus.CANCELED })
    }
}
