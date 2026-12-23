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
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus
import com.glueck.app.features.g4_care_coordination.data.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.HandoffStatus
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import com.glueck.app.features.g4_care_coordination.ui.S02AccessSharingViewModel
import com.glueck.app.features.g4_care_coordination.ui.S09CareTasksHandoffViewModel
import com.glueck.app.features.g4_care_coordination.ui.S10SupportShiftsViewModel
import com.glueck.app.features.g4_care_coordination.ui.S22SharedAssetsViewModel
import com.glueck.app.features.g4_care_coordination.ui.S23ShiftReplacementViewModel
import com.glueck.app.features.g4_care_coordination.ui.common.AppProfileSetupViewModel
import com.glueck.app.features.g4_care_coordination.ui.common.InMemoryProfileSetupStorage
import com.glueck.app.features.g4_care_coordination.ui.common.ProfileSetupPreferencesStore
import com.glueck.app.features.g4_care_coordination.ui.common.ProfileSetupRelation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Unit tests covering all 5 G4 ViewModels (S02, S09, S10, S22, S23) and edge-case review fixes:
 * - [P1 #1] Globally unique grant/policy IDs across consecutive S02 ViewModel instances
 * - [P2 #2] Independent householdId-scoped HOUSEHOLD_INVENTORY grant in S02
 * - [P2 #3] Strict unknown-ID handling (empty/null/NotFound without mutating seeded records)
 * - [P2 #4] QR check-in guards for NEEDS_CHECK, IN_USE by another holder, and idempotent same holder
 */
@OptIn(ExperimentalCoroutinesApi::class)
class G4ViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `s02 creates decoupled grant, revokes CallPolicy independently, and revokes full grant`() = runTest {
        val fakeNow = 1_765_000_000_000L
        val checker = FakeAccessChecker(clock = { fakeNow }, seedDefaults = true)
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        val accessRepo = FakeG4AccessManagementRepository(checker)
        val vm = S02AccessSharingViewModel(accessRepo, checker, auth, SavedStateHandle()) { fakeNow }

        vm.onInviteeChanged("uid-aunt-01")
        vm.onPurposeChanged("Weekend care")
        vm.onRoleSelected(CareRole.FAMILY_CAREGIVER)
        vm.onToggleHealthRead(true)
        vm.onToggleMedicationConfirm(true)
        vm.onToggleInventoryScope(false)
        vm.onToggleCallPolicy(true)
        vm.createGrant()

        val created = vm.uiState.value.grants.firstOrNull { it.granteeAccountId == "uid-aunt-01" }
        assertNotNull(created)
        assertTrue(checker.checkAccess("uid-aunt-01", FakeAccessChecker.DEFAULT_PROFILE_ID, CareScope.MEDICATION, CareAction.CONFIRM_INTAKE).isSuccess)
        assertTrue(checker.canCall("uid-aunt-01", FakeAccessChecker.ACTOR_OWNER).isSuccess)
        assertTrue(
            checker.checkAccess("uid-aunt-01", FakeAccessChecker.DEFAULT_HOUSEHOLD_ID, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )

        vm.revokeCallPolicyOnly(created!!)
        assertTrue(checker.canCall("uid-aunt-01", FakeAccessChecker.ACTOR_OWNER).exceptionOrNull() is ContractError.Forbidden)
        assertTrue(checker.checkAccess("uid-aunt-01", FakeAccessChecker.DEFAULT_PROFILE_ID, CareScope.PROFILE_CORE, CareAction.READ).isSuccess)

        vm.revokeSingleScope(created.grantId, CareScope.MEDICATION)
        assertTrue(
            checker.checkAccess("uid-aunt-01", FakeAccessChecker.DEFAULT_PROFILE_ID, CareScope.MEDICATION, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )
        assertTrue(checker.checkAccess("uid-aunt-01", FakeAccessChecker.DEFAULT_PROFILE_ID, CareScope.PROFILE_CORE, CareAction.READ).isSuccess)

        vm.revokeFullGrant(created.grantId)
        val afterRevoke = vm.uiState.value.grants.first { it.grantId == created.grantId }
        assertEquals(GrantStatus.REVOKED, afterRevoke.status)
    }

    @Test
    fun `s02 two consecutive viewmodels sharing singleton checker preserve both grants and revoke both call policies`() = runTest {
        val fakeNow = 1_765_000_000_000L
        val sharedChecker = FakeAccessChecker(clock = { fakeNow }, seedDefaults = true)
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        val accessRepo = FakeG4AccessManagementRepository(sharedChecker)

        // First S02 screen instance creates grant A with CallPolicy
        val vm1 = S02AccessSharingViewModel(accessRepo, sharedChecker, auth, SavedStateHandle()) { fakeNow }
        vm1.onInviteeChanged("uid-account-A")
        vm1.onPurposeChanged("Care A")
        vm1.onToggleCallPolicy(true)
        vm1.createGrant()

        // Navigate back and open a fresh S02 ViewModel instance -> create grant B with CallPolicy
        val vm2 = S02AccessSharingViewModel(accessRepo, sharedChecker, auth, SavedStateHandle()) { fakeNow }
        vm2.onInviteeChanged("uid-account-B")
        vm2.onPurposeChanged("Care B")
        vm2.onToggleCallPolicy(true)
        vm2.createGrant()

        val grantA = vm2.uiState.value.grants.firstOrNull { it.granteeAccountId == "uid-account-A" }
        val grantB = vm2.uiState.value.grants.firstOrNull { it.granteeAccountId == "uid-account-B" }
        assertNotNull(grantA)
        assertNotNull(grantB)
        assertNotEquals(grantA!!.grantId, grantB!!.grantId)
        assertNotEquals(grantA.callPolicy?.policyId, grantB.callPolicy?.policyId)

        // Both accounts can call and read profile
        assertTrue(sharedChecker.canCall("uid-account-A", FakeAccessChecker.ACTOR_OWNER).isSuccess)
        assertTrue(sharedChecker.canCall("uid-account-B", FakeAccessChecker.ACTOR_OWNER).isSuccess)

        // Revoking grant A removes A's call policy while keeping B intact, then revoking B blocks B
        vm2.revokeFullGrant(grantA.grantId)
        assertTrue(sharedChecker.canCall("uid-account-A", FakeAccessChecker.ACTOR_OWNER).exceptionOrNull() is ContractError.Forbidden)
        assertTrue(sharedChecker.canCall("uid-account-B", FakeAccessChecker.ACTOR_OWNER).isSuccess)

        vm2.revokeFullGrant(grantB.grantId)
        assertTrue(sharedChecker.canCall("uid-account-B", FakeAccessChecker.ACTOR_OWNER).exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `s02 creates independent household inventory grant on householdId without granting profile or other household access`() = runTest {
        val fakeNow = 1_765_000_000_000L
        val checker = FakeAccessChecker(clock = { fakeNow }, seedDefaults = true)
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        val accessRepo = FakeG4AccessManagementRepository(checker)
        val vm = S02AccessSharingViewModel(accessRepo, checker, auth, SavedStateHandle()) { fakeNow }

        // Enable ONLY household inventory scope on DEFAULT_HOUSEHOLD_ID
        vm.onInviteeChanged("uid-stock-reader-01")
        vm.onPurposeChanged("Check household cabinet stock")
        vm.onHouseholdIdChanged(FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)
        vm.onToggleHealthRead(false)
        vm.onToggleMedicationConfirm(false)
        vm.onToggleCallPolicy(false)
        vm.onToggleInventoryScope(true)
        vm.createGrant()

        // Listed in S02 with profileId = DEFAULT_HOUSEHOLD_ID
        val invGrant = vm.uiState.value.grants.firstOrNull {
            it.granteeAccountId == "uid-stock-reader-01" && it.profileId == FakeAccessChecker.DEFAULT_HOUSEHOLD_ID
        }
        assertNotNull(invGrant)

        // Exact household inventory READ succeeds
        assertTrue(
            checker.checkAccess(
                "uid-stock-reader-01",
                FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
                CareScope.HOUSEHOLD_INVENTORY,
                CareAction.READ,
            ).isSuccess,
        )
        // Medical profile access is NOT granted
        assertTrue(
            checker.checkAccess(
                "uid-stock-reader-01",
                FakeAccessChecker.DEFAULT_PROFILE_ID,
                CareScope.PROFILE_CORE,
                CareAction.READ,
            ).exceptionOrNull() is ContractError.Forbidden,
        )
        // Different household is still Forbidden
        assertTrue(
            checker.checkAccess(
                "uid-stock-reader-01",
                "household-other-999",
                CareScope.HOUSEHOLD_INVENTORY,
                CareAction.READ,
            ).exceptionOrNull() is ContractError.Forbidden,
        )

        // Can be revoked cleanly from S02
        vm.revokeFullGrant(invGrant!!.grantId)
        assertTrue(
            checker.checkAccess(
                "uid-stock-reader-01",
                FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
                CareScope.HOUSEHOLD_INVENTORY,
                CareAction.READ,
            ).exceptionOrNull() is ContractError.Forbidden,
        )
    }

    @Test
    fun `s09 advances tasks, acknowledges handoff, and appends immutable addendums`() = runTest {
        val repo = FakeG4CareRepository()
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        val vm = S09CareTasksHandoffViewModel(repo, auth, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        vm.advanceTask("task-02")
        assertEquals(CareTaskStatus.CLAIMED, vm.uiState.value.tasks.first { it.taskId == "task-02" }.status)

        vm.onNewHandoffSummaryChanged("Pre-visit checklist reviewed.")
        vm.sendNewHandoff()
        val created = vm.uiState.value.handoffs.first()
        val originalSummary = created.summary
        assertEquals(HandoffStatus.SENT, created.status)

        vm.acknowledgeHandoff(created.handoffId)
        assertEquals(HandoffStatus.ACKNOWLEDGED, vm.uiState.value.handoffs.first { it.handoffId == created.handoffId }.status)

        vm.onAddendumDraftChanged(created.handoffId, "Follow-up: Doctor notified.")
        vm.appendAddendum(created.handoffId)
        val updated = vm.uiState.value.handoffs.first { it.handoffId == created.handoffId }
        assertEquals(originalSummary, updated.summary)
        assertEquals(1, updated.addendums.size)
        assertEquals("Follow-up: Doctor notified.", updated.addendums.single().note)

        vm.onAddendumDraftChanged(created.handoffId, "   ")
        vm.appendAddendum(created.handoffId)
        assertTrue(vm.uiState.value.feedback?.isError == true)
        assertEquals(1, vm.uiState.value.handoffs.first { it.handoffId == created.handoffId }.addendums.size)
    }

    @Test
    fun `s10 enforces proposal revision, blocks overlapping shifts, and cancels shifts on closure`() = runTest {
        val repo = FakeG4CareRepository()
        val vm = S10SupportShiftsViewModel(repo, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        vm.acceptProposal(expectedRevision = 999L)
        assertTrue(vm.uiState.value.feedback?.isError == true)

        val rev = vm.uiState.value.engagement!!.proposalRevision
        vm.acceptProposal(expectedRevision = rev)
        assertEquals(EngagementStatus.ACTIVE, vm.uiState.value.engagement?.status)

        vm.claimShift("shift-02", helperName = "Cô Mai")
        assertTrue(vm.uiState.value.feedback?.isError == true)
        assertEquals(ShiftStatus.OPEN, vm.uiState.value.shifts.first { it.shiftId == "shift-02" }.status)

        vm.claimShift("shift-03", helperName = "Cô Mai")
        assertEquals(ShiftStatus.CLAIMED, vm.uiState.value.shifts.first { it.shiftId == "shift-03" }.status)

        vm.closeEngagement()
        assertEquals(EngagementStatus.CLOSED, vm.uiState.value.engagement?.status)
        assertTrue(vm.uiState.value.shifts.all { it.status == ShiftStatus.CANCELED })
    }

    @Test
    fun `s22 blocks overlapping reservations, supports mock QR custody, and locks broken assets`() = runTest {
        val repo = FakeG4CareRepository()
        val vm = S22SharedAssetsViewModel(repo, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        vm.reserveAsset("asset-01", "Quỳnh", 9, 11)
        assertTrue(vm.uiState.value.feedback?.isError == true)

        vm.reserveAsset("asset-01", "Quỳnh", 10, 12)
        assertFalse(vm.uiState.value.feedback?.isError == true)

        vm.checkInByQr("GLUECK-ASSET-BP01", "Quỳnh")
        assertEquals(CareAssetStatus.IN_USE, vm.uiState.value.assets.first { it.assetId == "asset-01" }.status)

        vm.returnByQr("GLUECK-ASSET-BP01", outOfService = true)
        assertEquals(CareAssetStatus.OUT_OF_SERVICE, vm.uiState.value.assets.first { it.assetId == "asset-01" }.status)

        vm.reserveAsset("asset-01", "Quỳnh", 14, 16)
        assertTrue(vm.uiState.value.feedback?.isError == true)
    }

    @Test
    fun `s22 checkInByQr blocks NEEDS_CHECK and another holder IN_USE while allowing idempotent same holder`() = runTest {
        val repo = FakeG4CareRepository()
        val vm = S22SharedAssetsViewModel(repo, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        // 1. NEEDS_CHECK (GLUECK-ASSET-TH03) -> rejected, status & null holder preserved
        vm.checkInByQr("GLUECK-ASSET-TH03", "Quỳnh")
        assertTrue(vm.uiState.value.feedback?.isError == true)
        val thermometer = vm.uiState.value.assets.first { it.assetId == "asset-03" }
        assertEquals(CareAssetStatus.NEEDS_CHECK, thermometer.status)
        assertNull(thermometer.currentHolderName)

        // 2. IN_USE held by "Anh Minh" (GLUECK-ASSET-WC02) -> another user rejected without overwriting custody
        vm.checkInByQr("GLUECK-ASSET-WC02", "Quỳnh")
        assertTrue(vm.uiState.value.feedback?.isError == true)
        val wheelchair = vm.uiState.value.assets.first { it.assetId == "asset-02" }
        assertEquals(CareAssetStatus.IN_USE, wheelchair.status)
        assertEquals("Anh Minh", wheelchair.currentHolderName)

        // 3. Same holder repeating QR check-in -> idempotent success
        vm.checkInByQr("GLUECK-ASSET-WC02", "Anh Minh")
        assertFalse(vm.uiState.value.feedback?.isError == true)
        assertEquals("Anh Minh", vm.uiState.value.assets.first { it.assetId == "asset-02" }.currentHolderName)
    }

    @Test
    fun `s23 enforces offer-before-commit, blocks overlap candidate, and commits replacement`() = runTest {
        val repo = FakeG4CareRepository()
        val vm = S23ShiftReplacementViewModel(repo, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        val rev = vm.uiState.value.replacement!!.revision

        vm.confirmReplacement("cand-01", expectedRevision = rev)
        assertTrue(vm.uiState.value.feedback?.isError == true)
        assertEquals(ReplacementStatus.OPEN, vm.uiState.value.replacement?.status)

        vm.recordCandidateOffer("cand-02")
        assertTrue(vm.uiState.value.feedback?.isError == true)

        vm.recordCandidateOffer("cand-01")
        assertEquals(ReplacementStatus.OFFER_RECEIVED, vm.uiState.value.replacement?.status)

        vm.confirmReplacement("cand-01", expectedRevision = 99L)
        assertTrue(vm.uiState.value.feedback?.isError == true)

        vm.confirmReplacement("cand-01", expectedRevision = rev)
        val finalState = vm.uiState.value.replacement!!
        assertEquals(ReplacementStatus.REPLACED, finalState.status)
        assertEquals("Chị Hoa", finalState.confirmedReplacementName)
    }

    @Test
    fun `unknown IDs return empty or NotFound across queries and mutations without mutating seeded data`() = runTest {
        val repo = FakeG4CareRepository()

        // Queries for unknown IDs must return empty / null (never fallback to seeded records)
        assertTrue(repo.observeTasks("missing-profile").first().isEmpty())
        assertTrue(repo.observeHandoffs("missing-profile").first().isEmpty())
        assertNull(repo.observeEngagement("missing-engagement").first())
        assertTrue(repo.observeShifts("missing-engagement").first().isEmpty())
        assertTrue(repo.observeAssets("missing-household").first().isEmpty())
        assertNull(repo.observeReplacement("missing-request").first())

        // Mutations for unknown IDs must fail with NotFound
        assertTrue(repo.closeEngagement("missing-engagement").exceptionOrNull() is ContractError.NotFound)
        assertTrue(repo.acceptEngagementProposal("missing-engagement", 2L).exceptionOrNull() is ContractError.NotFound)
        assertTrue(repo.counterProposeEngagement("missing-engagement", "Updated").exceptionOrNull() is ContractError.NotFound)
        assertTrue(repo.recordCandidateOffer("missing-request", "cand-01").exceptionOrNull() is ContractError.NotFound)
        assertTrue(repo.confirmReplacement("missing-request", "cand-01", 1L).exceptionOrNull() is ContractError.NotFound)
        assertTrue(repo.markReplacementUnfilled("missing-request").exceptionOrNull() is ContractError.NotFound)
        assertTrue(repo.cancelReplacement("missing-request").exceptionOrNull() is ContractError.NotFound)

        // Seeded engagement, shifts, and replacement request remain untouched
        val seededEng = repo.observeEngagement(FakeAccessChecker.DEFAULT_ENGAGEMENT_ID).first()
        assertEquals(EngagementStatus.PROPOSED, seededEng?.status)
        assertEquals(ShiftStatus.CLAIMED, repo.observeShifts(FakeAccessChecker.DEFAULT_ENGAGEMENT_ID).first().first { it.shiftId == "shift-01" }.status)
        assertEquals(ReplacementStatus.OPEN, repo.observeReplacement("shift-req-01").first()?.status)
    }

    @Test
    fun `c02 and c09 two-account flow grants care scope, blocks out-of-scope, assigns task, handoffs, acknowledges, and denies after revoke`() = runTest {
        val fakeNow = 1_765_000_000_000L
        val checker = FakeAccessChecker(clock = { fakeNow }, seedDefaults = false)
        val accessRepo = FakeG4AccessManagementRepository(checker)
        val careRepo = FakeG4CareRepository()
        val auth = FakeAuthRepository(SessionCleanupRegistry())

        // 1. Owner signs in and grants ONLY CARE_TASKS_HANDOFF to Family Caregiver
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val s02Vm = S02AccessSharingViewModel(accessRepo, checker, auth, SavedStateHandle()) { fakeNow }
        s02Vm.onInviteeChanged("fake-family_caregiver-001")
        s02Vm.onPurposeChanged("Hỗ trợ giao việc & bàn giao C09")
        s02Vm.onRoleSelected(CareRole.FAMILY_CAREGIVER)
        s02Vm.onToggleHealthRead(false)
        s02Vm.onToggleMedicationConfirm(false)
        s02Vm.onToggleCareTasksHandoff(true)
        s02Vm.onToggleInventoryScope(false)
        s02Vm.onToggleCallPolicy(false)
        s02Vm.createGrant()

        val grant = s02Vm.uiState.value.grants.first { it.granteeAccountId == "fake-family_caregiver-001" }

        // 2. Owner assigns a new care task in S09
        val s09Vm = S09CareTasksHandoffViewModel(careRepo, auth, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { s09Vm.uiState.collect {} }
        s09Vm.onNewTaskTitleChanged("Đo huyết áp chiều 16:00")
        s09Vm.onNewTaskAssigneeChanged("Demo FAMILY_CAREGIVER")
        s09Vm.onNewTaskTimeChanged("16:00")
        s09Vm.createTask()
        assertTrue(s09Vm.uiState.value.tasks.any { it.title == "Đo huyết áp chiều 16:00" })

        // 3. Switch to Family Caregiver -> verify CARE_TASKS_HANDOFF allowed, MEDICATION denied
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        s02Vm.verifyBackendAccess()
        assertEquals(true, s02Vm.uiState.value.careTasksAccessAllowed)
        assertEquals(false, s02Vm.uiState.value.medicationAccessAllowed)

        // 4. Caregiver sends handoff -> Owner acknowledges -> history persists across fresh ViewModel
        s09Vm.onNewHandoffSummaryChanged("Đã đo huyết áp 124/78 mmHg, tinh thần tốt.")
        s09Vm.sendNewHandoff()
        val sentHandoff = s09Vm.uiState.value.handoffs.first()

        auth.signInDemo(CareRole.OWNER).getOrThrow()
        s09Vm.acknowledgeHandoff(sentHandoff.handoffId)

        val reopenedS09Vm = S09CareTasksHandoffViewModel(careRepo, auth, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { reopenedS09Vm.uiState.collect {} }
        val persisted = reopenedS09Vm.uiState.value.handoffs.first { it.handoffId == sentHandoff.handoffId }
        assertEquals(HandoffStatus.ACKNOWLEDGED, persisted.status)
        assertEquals("Demo OWNER", persisted.acknowledgedBy)

        // 5. Owner revokes grant -> Caregiver re-checks backend access -> DENIED
        s02Vm.revokeFullGrant(grant.grantId)
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        s02Vm.verifyBackendAccess()
        assertEquals(false, s02Vm.uiState.value.careTasksAccessAllowed)
    }

    @Test
    fun `s23 selecting a non-first valid candidate sends offer only for that candidate without auto-confirming`() = runTest {
        val repo = FakeG4CareRepository()
        val vm = S23ShiftReplacementViewModel(repo, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        // Select the third candidate ("cand-03" - Nguyễn Thu Hà), not the first ("cand-01" - Chị Hoa)
        vm.selectCandidate("cand-03")
        assertEquals("cand-03", vm.uiState.value.selectedCandidateId)
        assertTrue(vm.uiState.value.canSubmitReplacementOffer)

        // Attach handoff note and send offer via primary CTA
        vm.onHandoffNoteChanged("Bàn giao sổ thuốc và máy đo huyết áp")
        vm.sendReplacementOfferForSelected()
        val afterOffer = vm.uiState.value.replacement!!
        assertEquals("Bàn giao sổ thuốc và máy đo huyết áp", afterOffer.handoffNote)
        assertEquals("", vm.uiState.value.handoffNoteInput)
        assertEquals(ReplacementStatus.OFFER_RECEIVED, afterOffer.status)
        assertNull(afterOffer.confirmedReplacementName)
        assertFalse(afterOffer.candidates.first { it.candidateId == "cand-01" }.offered)
        assertTrue(afterOffer.candidates.first { it.candidateId == "cand-03" }.offered)
        // CTA disables after offer is recorded so confirmation remains a separate explicit action
        assertFalse(vm.uiState.value.canSubmitReplacementOffer)

        // Explicit confirmation commits cand-03
        vm.confirmReplacement("cand-03", afterOffer.revision)
        val afterConfirm = vm.uiState.value.replacement!!
        assertEquals(ReplacementStatus.REPLACED, afterConfirm.status)
        assertEquals("Nguyễn Thu Hà", afterConfirm.confirmedReplacementName)
    }

    @Test
    fun `s23 selecting a conflicting candidate disables CTA and rejects offer without falling back to first candidate`() = runTest {
        val repo = FakeG4CareRepository()
        val vm = S23ShiftReplacementViewModel(repo, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        // Select conflicting candidate ("cand-02" - Anh Tuấn)
        vm.selectCandidate("cand-02")
        assertEquals("cand-02", vm.uiState.value.selectedCandidateId)
        assertFalse(vm.uiState.value.canSubmitReplacementOffer)

        // Programmatic submission must fail with conflict and never touch cand-01
        vm.sendReplacementOfferForSelected()
        assertTrue(vm.uiState.value.feedback?.isError == true)
        val req = vm.uiState.value.replacement!!
        assertEquals(ReplacementStatus.OPEN, req.status)
        assertFalse(req.candidates.first { it.candidateId == "cand-01" }.offered)
        assertFalse(req.candidates.first { it.candidateId == "cand-02" }.offered)
    }

    @Test
    fun `s10 computes upcoming days dynamically, preserves base scope on schedule proposal, and maps non-blank failures accurately`() = runTest {
        val repo = FakeG4CareRepository()
        // Fixed clock: 2026-12-17 09:00 UTC -> dynamic 5-day strip starts on 2026-12-17 (never past)
        val fixedNow = 1_797_498_000_000L
        val vm = S10SupportShiftsViewModel(repo, SavedStateHandle()) { fixedNow }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        val initial = vm.uiState.value.engagement!!
        val chosenDay = vm.uiState.value.dayOptions[2]
        assertEquals("2026-12-17", vm.uiState.value.dayOptions.first().isoDate)
        assertEquals("2026-12-19", chosenDay.isoDate)

        // Choose day index 2, 18:30 (index 2), one-time (repeat = false)
        vm.onSelectDay(2)
        vm.onSelectTime(2)
        vm.onToggleRepeatWeekdays(false)
        vm.submitScheduledProposal()

        val updated = vm.uiState.value.engagement!!
        assertEquals(EngagementStatus.PROPOSED, updated.status)
        assertEquals(initial.proposalRevision + 1L, updated.proposalRevision)
        // Original base scopes must be preserved, not overwritten
        assertTrue(updated.scopeSummary.contains("MEDICATION"))
        assertTrue(updated.scopeSummary.contains("CARE_TASKS_HANDOFF"))
        assertTrue(updated.scopeSummary.contains("${chosenDay.dowLabel} ${chosenDay.dayNumber}"))
        assertTrue(updated.scopeSummary.contains(chosenDay.isoDate))
        assertTrue(updated.scopeSummary.contains("18:30"))
        assertTrue(updated.scopeSummary.contains("Một lần"))
        assertFalse(vm.uiState.value.feedback?.isError == true)

        // Submitting on a closed engagement must map to generic action-failed, NOT blank-proposal error
        vm.closeEngagement()
        vm.submitScheduledProposal()
        assertEquals(R.string.g4_common_err_action_failed, vm.uiState.value.feedback?.messageRes)
        assertTrue(vm.uiState.value.feedback?.isError == true)
    }

    @Test
    fun `app profile setup persists display name, relation, and care reminder preference across viewmodel instances`() = runTest {
        val store = ProfileSetupPreferencesStore(InMemoryProfileSetupStorage())
        var persistedEasyMode = false

        val vm1 = AppProfileSetupViewModel(
            profileSetupStore = store,
            initialEasyMode = false,
            onPersistEasyMode = { persistedEasyMode = it },
        )
        vm1.updateDisplayName("Trần Thị Lan")
        vm1.selectRelation(ProfileSetupRelation.MOTHER)
        vm1.setCareRemindersEnabled(false)
        vm1.setEasyModeEnabled(true)
        vm1.saveProfileSetup()

        assertTrue(persistedEasyMode)
        assertTrue(store.load().completedSetup)

        // Fresh ViewModel instance restores all persisted choices
        val vm2 = AppProfileSetupViewModel(
            profileSetupStore = store,
            initialEasyMode = persistedEasyMode,
            onPersistEasyMode = { persistedEasyMode = it },
        )
        assertEquals("Trần Thị Lan", vm2.uiState.value.displayName)
        assertEquals(ProfileSetupRelation.MOTHER, vm2.uiState.value.selectedRelation)
        assertFalse(vm2.uiState.value.careRemindersEnabled)
        assertTrue(vm2.uiState.value.easyModeEnabled)
    }

    @Test
    fun `profile setup saves local preferences while the cloud profile request is offline`() = runTest {
        val store = ProfileSetupPreferencesStore(InMemoryProfileSetupStorage())
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val loadResult = CompletableDeferred<Result<Profile>>()
        val fake = FakeProfileDocumentStore(auth, FakeAccessChecker(), FakeChannelAccessChecker(), cleanup)
        var loads = 0
        val profiles = object : ProfileRepository by fake {
            override suspend fun ensurePrimaryProfile(displayName: String): Result<Profile> {
                loads++
                return loadResult.await()
            }

            override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate): Result<Profile> =
                error("A local preference save must never update the cloud profile")
        }
        val vm = AppProfileSetupViewModel(store, true, {}, auth, profiles)

        vm.updateDisplayName(session.displayName)
        vm.setCareRemindersEnabled(false)
        vm.saveProfileSetup()
        assertEquals(1, loads)
        assertTrue(store.load().completedSetup)
        assertFalse(store.load().careRemindersEnabled)
        assertTrue(vm.consumeSaveCompletion())
        assertFalse(vm.consumeSaveCompletion())

        loadResult.complete(Result.failure(ContractError.Network()))
        assertFalse(vm.uiState.value.saveFailed)
    }

    @Test
    fun `profile setup reuses the loaded revision and refreshes it after a failed name save`() = runTest {
        val store = ProfileSetupPreferencesStore(InMemoryProfileSetupStorage())
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val original = Profile("primary", null, "Tên trên hồ sơ", 1990, 1, session.uid, 0)
        val fake = FakeProfileDocumentStore(auth, FakeAccessChecker(), FakeChannelAccessChecker(), cleanup)
        var loads = 0
        val revisions = mutableListOf<Long>()
        val updates = mutableListOf<ProfileUpdate>()
        val profiles = object : ProfileRepository by fake {
            override suspend fun ensurePrimaryProfile(displayName: String): Result<Profile> {
                loads++
                return Result.success(original.copy(revision = loads.toLong()))
            }

            override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate): Result<Profile> {
                assertEquals(original.profileId, profileId)
                revisions += baseRevision
                updates += update
                return if (revisions.size == 1) Result.failure(ContractError.Network())
                else Result.success(original.copy(displayName = update.displayName, revision = baseRevision + 1))
            }
        }
        val vm = AppProfileSetupViewModel(store, true, {}, auth, profiles)
        assertEquals(original.displayName, vm.uiState.value.displayName)

        vm.updateDisplayName("Tên mới")
        vm.saveProfileSetup()
        assertEquals(1, loads)
        assertTrue(vm.uiState.value.saveFailed)
        assertFalse(store.load().completedSetup)
        assertFalse(vm.consumeSaveCompletion())

        vm.setEditingName(true)
        assertFalse(vm.uiState.value.saveFailed)
        vm.setEditingName(false)
        vm.saveProfileSetup()
        assertEquals(2, loads)
        assertEquals(listOf(1L, 2L), revisions)
        assertEquals(List(2) { ProfileUpdate("Tên mới", original.birthYear) }, updates)
        assertTrue(store.load().completedSetup)
        assertEquals("Tên mới", store.load().displayName)
        assertTrue(vm.consumeSaveCompletion())
    }

    @Test
    fun `s02 rejects blank invitee UID or blank purpose with missing fields error`() = runTest {
        val fakeNow = 1_765_000_000_000L
        val checker = FakeAccessChecker(clock = { fakeNow }, seedDefaults = false)
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        val accessRepo = FakeG4AccessManagementRepository(checker)
        val vm = S02AccessSharingViewModel(accessRepo, checker, auth, SavedStateHandle()) { fakeNow }

        // Blank UID and purpose must fail with g4_s02_err_missing_fields without creating any grant
        vm.createGrant()
        assertEquals(R.string.g4_s02_err_missing_fields, vm.uiState.value.feedback?.messageRes)
        assertTrue(vm.uiState.value.feedback?.isError == true)
        assertTrue(vm.uiState.value.grants.isEmpty())

        // Non-blank UID but blank purpose must still fail
        vm.onInviteeChanged("uid-family-01")
        vm.createGrant()
        assertEquals(R.string.g4_s02_err_missing_fields, vm.uiState.value.feedback?.messageRes)
        assertTrue(vm.uiState.value.feedback?.isError == true)
        assertTrue(vm.uiState.value.grants.isEmpty())
    }

}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule : TestWatcher() {
    private val dispatcher = UnconfinedTestDispatcher()

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
