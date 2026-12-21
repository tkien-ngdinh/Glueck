package com.glueck.app.features.g4_care_coordination

import androidx.lifecycle.SavedStateHandle
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.features.g4_care_coordination.data.C10ShiftLockLogic
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.G4CareRepository
import com.glueck.app.features.g4_care_coordination.data.PersonalShiftClaim
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import com.glueck.app.features.g4_care_coordination.data.SupportEngagementItem
import com.glueck.app.features.g4_care_coordination.data.SupportEventType
import com.glueck.app.features.g4_care_coordination.data.SupportShiftItem
import com.glueck.app.features.g4_care_coordination.ui.S09CareTasksHandoffViewModel
import com.glueck.app.features.g4_care_coordination.ui.S10SupportShiftsViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Unit tests for C10 Support Engagement lifecycle, two-party confirmation, cross-day overnight
 * and cross-family overlap detection, multi-engagement creation/switching, S09 helper scoping,
 * and distinct claim conflict vs load error states (#109 review fixes).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class C10SupportLockTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private fun activeEngagement(
        id: String = "eng-109",
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
        status: EngagementStatus = EngagementStatus.ACTIVE,
    ) = SupportEngagementItem(
        engagementId = id,
        helperName = "Cô Mai",
        scopeSummary = "Hỗ trợ theo ca",
        periodLabel = "20/12 - 27/12/2026",
        proposalRevision = 2L,
        status = status,
        profileId = profileId,
    )

    @Test
    fun `detects cross-day overnight overlap (22-06 on day 20 vs 02-06 on day 21) and allows adjacent 06-10`() {
        val eng = activeEngagement()
        val nightDay20 = SupportShiftItem(
            shiftId = "s-night-20",
            engagementId = "eng-109",
            dayLabel = "2026-12-20",
            startHour = 22,
            endHour = 6,
            assignedHelperName = "Cô Mai",
            status = ShiftStatus.CLAIMED,
            assignedHelperUid = "uid-helper-a",
            lockVersion = 2L,
        )

        // 02:00-06:00 on day 21 overlaps 22:00-06:00 on day 20 -> CONFLICT_OVERLAP
        val earlyDay21 = SupportShiftItem(
            shiftId = "s-early-21",
            engagementId = "eng-109",
            dayLabel = "2026-12-21",
            startHour = 2,
            endHour = 6,
            assignedHelperName = null,
            status = ShiftStatus.OPEN,
        )
        val crossDayErr = runCatching {
            C10ShiftLockLogic.validateShiftClaim(eng, earlyDay21, listOf(nightDay20), "uid-helper-a", "Cô Mai")
        }.exceptionOrNull()
        assertTrue(crossDayErr is ContractError.Conflict)
        assertEquals(C10ShiftLockLogic.CONFLICT_OVERLAP, crossDayErr?.message)

        // Adjacent 06:00-10:00 on day 21 right after 22:00-06:00 -> allowed
        val morningDay21 = earlyDay21.copy(shiftId = "s-morning-21", startHour = 6, endHour = 10)
        C10ShiftLockLogic.validateShiftClaim(eng, morningDay21, listOf(nightDay20), "uid-helper-a", "Cô Mai")

        // Reverse check: already holding 02:00-06:00 on day 21 blocks claiming 22:00-06:00 on day 20
        val claimedEarly21 = earlyDay21.copy(status = ShiftStatus.CLAIMED, assignedHelperUid = "uid-helper-a", assignedHelperName = "Cô Mai")
        val openNight20 = nightDay20.copy(status = ShiftStatus.OPEN, assignedHelperUid = null, assignedHelperName = null)
        val reverseErr = runCatching {
            C10ShiftLockLogic.validateShiftClaim(eng, openNight20, listOf(claimedEarly21), "uid-helper-a", "Cô Mai")
        }.exceptionOrNull()
        assertTrue(reverseErr is ContractError.Conflict)
        assertEquals(C10ShiftLockLogic.CONFLICT_OVERLAP, reverseErr?.message)
    }

    @Test
    fun `detects cross-engagement and cross-family overlap via personalActiveClaims and distinguishes already-claimed`() {
        val engFamilyB = activeEngagement(id = "eng-family-B", profileId = "profile-family-B")
        val targetShift = SupportShiftItem(
            shiftId = "s-b1",
            engagementId = "eng-family-B",
            dayLabel = "2026-12-21",
            startHour = 3,
            endHour = 7,
            assignedHelperName = null,
            status = ShiftStatus.OPEN,
            profileId = "profile-family-B",
        )
        val nightInterval = C10ShiftLockLogic.toEpochHourInterval("2026-12-20", 22, 6)!!
        val claimFamilyA = PersonalShiftClaim(
            claimId = C10ShiftLockLogic.buildPersonalClaimId("profile-family-A", "eng-family-A", "s-a1"),
            profileId = "profile-family-A",
            engagementId = "eng-family-A",
            shiftId = "s-a1",
            dayLabel = "2026-12-20",
            startHour = 22,
            endHour = 6,
            startEpochHour = nightInterval.first,
            endEpochHour = nightInterval.second,
        )

        val crossFamilyErr = runCatching {
            C10ShiftLockLogic.validateShiftClaim(
                engagement = engFamilyB,
                target = targetShift,
                existingShifts = emptyList(),
                actorUid = "uid-helper-a",
                helperName = "Cô Mai",
                personalActiveClaims = listOf(claimFamilyA),
            )
        }.exceptionOrNull()
        assertTrue(crossFamilyErr is ContractError.Conflict)
        assertEquals(C10ShiftLockLogic.CONFLICT_OVERLAP, crossFamilyErr?.message)

        // Already claimed shift returns CONFLICT_ALREADY_CLAIMED (distinct from overlap)
        val alreadyClaimed = targetShift.copy(status = ShiftStatus.CLAIMED, assignedHelperUid = "uid-other", assignedHelperName = "Chị Hoa")
        val raceErr = runCatching {
            C10ShiftLockLogic.validateShiftClaim(engFamilyB, alreadyClaimed, listOf(alreadyClaimed), "uid-helper-a", "Cô Mai")
        }.exceptionOrNull()
        assertTrue(raceErr is ContractError.Conflict)
        assertEquals(C10ShiftLockLogic.CONFLICT_ALREADY_CLAIMED, raceErr?.message)
    }

    @Test
    fun `enforces two-party confirmation and expectedRevision on counter-proposals`() = runTest {
        val repo = FakeG4CareRepository()
        val created = repo.createEngagement(
            engagementId = "eng-2p",
            helperName = "Cô Mai",
            scopeSummary = "Hỗ trợ theo ca",
            periodLabel = "21/12 - 28/12/2026",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
        ).getOrThrow()

        // Same proposer (OWNER) cannot self-approve -> Forbidden
        val selfApproveErr = repo.acceptEngagementProposal(
            engagementId = created.engagementId,
            expectedRevision = created.proposalRevision,
            actorUid = FakeAccessChecker.ACTOR_OWNER,
        ).exceptionOrNull()
        assertTrue(selfApproveErr is ContractError.Forbidden)

        // Counterparty (EXTERNAL_HELPER) approves -> ACTIVE (rev 2)
        val accepted = repo.acceptEngagementProposal(
            engagementId = created.engagementId,
            expectedRevision = created.proposalRevision,
            actorUid = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
        ).getOrThrow()
        assertEquals(EngagementStatus.ACTIVE, accepted.status)
        assertEquals(2L, accepted.proposalRevision)

        // Stale counter-proposal (expectedRevision = 1 instead of 2) -> Conflict
        val staleCounterErr = repo.counterProposeEngagement(
            engagementId = created.engagementId,
            updatedScopeSummary = "Đổi giờ ca",
            expectedRevision = 1L,
            actorUid = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
        ).exceptionOrNull()
        assertTrue(staleCounterErr is ContractError.Conflict)

        // Fresh counter-proposal (expectedRevision = 2) -> PROPOSED (rev 3)
        val counter = repo.counterProposeEngagement(
            engagementId = created.engagementId,
            updatedScopeSummary = "Đổi sang ca tối",
            expectedRevision = 2L,
            actorUid = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
        ).getOrThrow()
        assertEquals(EngagementStatus.PROPOSED, counter.status)
        assertEquals(3L, counter.proposalRevision)
    }

    @Test
    fun `s10 allows creating a new engagement after closing previous one and distinguishes race-loss vs load error`() = runTest {
        val repo = FakeG4CareRepository()
        val fixedNow = 1_797_843_600_000L // 2026-12-21
        val vm = S10SupportShiftsViewModel(repo, SavedStateHandle()) { fixedNow }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        val firstEngId = vm.uiState.value.engagementId
        vm.closeEngagement()
        assertEquals(EngagementStatus.CLOSED, vm.uiState.value.engagement?.status)

        // Create a brand-new engagement after closing the first one
        vm.setShowCreateEngagementForm(true)
        vm.onNewHelperNameChanged("Chị Lan")
        vm.createEngagement()
        val secondEng = vm.uiState.value.engagement
        assertNotNull(secondEng)
        assertNotEquals(firstEngId, secondEng!!.engagementId)
        assertEquals("Chị Lan", secondEng.helperName)
        assertEquals(EngagementStatus.PROPOSED, secondEng.status)
        assertEquals(2, vm.uiState.value.engagements.size)

        // Switch back to the closed engagement and verify state updates
        vm.selectEngagement(firstEngId)
        assertEquals(EngagementStatus.CLOSED, vm.uiState.value.engagement?.status)

        // Switch to the new engagement, add shift, race claim -> loser gets g4_s10_err_shift_already_claimed
        vm.selectEngagement(secondEng.engagementId)
        vm.createShiftFromSelectedSchedule()
        val openShift = vm.uiState.value.shifts.single()
        repo.claimShift(openShift.shiftId, "Chị Hoa", secondEng.engagementId).getOrThrow()
        vm.claimShift(openShift.shiftId, "Cô Mai")
        assertEquals(R.string.g4_s10_err_shift_already_claimed, vm.uiState.value.feedback?.messageRes)

        // Permission-denied stream sets loadError so UI does not falsely show Create form
        val forbiddenRepo = object : G4CareRepository by repo {
            override fun observeEngagements(profileId: String, scopedEngagementId: String?): Flow<List<SupportEngagementItem>> =
                flow { throw ContractError.Forbidden("Denied") }
            override fun observeEngagement(engagementId: String, profileId: String): Flow<SupportEngagementItem?> =
                flow { throw ContractError.Forbidden("Denied") }
        }
        val deniedVm = S10SupportShiftsViewModel(forbiddenRepo, SavedStateHandle()) { fixedNow }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { deniedVm.uiState.collect {} }
        assertNotNull(deniedVm.uiState.value.loadError)
        assertTrue(deniedVm.uiState.value.loadError!!.isError)
    }

    @Test
    fun `s09 scopes support_events reads and posts to EXTERNAL_HELPER engagementId from active grant`() = runTest {
        val now = 1_797_843_600_000L
        val checker = FakeAccessChecker(clock = { now }, seedDefaults = false)
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        val helperSession = auth.signInDemo(CareRole.EXTERNAL_HELPER).getOrThrow()
        checker.upsertGrant(
            ProfileGrant(
                grantId = "PROFILE__${FakeAccessChecker.DEFAULT_PROFILE_ID}__${helperSession.uid}",
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = helperSession.uid,
                role = CareRole.EXTERNAL_HELPER,
                purpose = "Ca chiều",
                scopes = mapOf(
                    CareScope.SUPPORT_SHIFTS to setOf(CareAction.READ, CareAction.WRITE),
                    CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
                ),
                callPolicy = null,
                engagementId = "eng-helper-99",
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now - 60_000L,
                expiresAtEpochMillis = now + 86_400_000L,
                revision = 1L,
                updatedAtEpochMillis = now,
            ),
        )
        val accessRepo = FakeG4AccessManagementRepository(checker)
        val careRepo = FakeG4CareRepository()
        // Seed an event in another engagement that must NOT leak to this helper
        careRepo.postSupportEvent(
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            engagementId = "eng-other-02",
            eventType = SupportEventType.COMMUNITY_NOTE,
            title = "Sự kiện đợt khác",
            detail = "Không được lộ",
            actorName = "Owner",
        ).getOrThrow()

        val s09Vm = S09CareTasksHandoffViewModel(careRepo, auth, accessRepo, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { s09Vm.uiState.collect {} }

        assertTrue(s09Vm.uiState.value.supportEvents.none { it.engagementId == "eng-other-02" })

        s09Vm.onNewEventTitleChanged("Ghi chú bàn giao của helper")
        s09Vm.postCommunityEvent()
        val posted = s09Vm.uiState.value.supportEvents.firstOrNull { it.title == "Ghi chú bàn giao của helper" }
        assertNotNull(posted)
        assertEquals("eng-helper-99", posted!!.engagementId)
    }

    @Test
    fun `concurrent shift claims allow exactly one winner and record C10 coordination events`() = runTest {
        val repo = FakeG4CareRepository()
        val engId = "eng-race-109"
        repo.createEngagement(
            engagementId = engId,
            helperName = "Nhóm hỗ trợ",
            scopeSummary = "Hỗ trợ theo ca",
            periodLabel = "21/12 - 28/12/2026",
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

        val events = repo.observeSupportEvents(FakeAccessChecker.DEFAULT_PROFILE_ID, engId).first()
        assertTrue(events.any { it.eventType == SupportEventType.ENGAGEMENT_CREATED })
        assertTrue(events.any { it.eventType == SupportEventType.SHIFT_CLAIMED })
    }
}
