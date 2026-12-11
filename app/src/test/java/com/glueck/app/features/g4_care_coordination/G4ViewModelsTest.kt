package com.glueck.app.features.g4_care_coordination

import androidx.lifecycle.SavedStateHandle
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus
import com.glueck.app.features.g4_care_coordination.data.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.data.EngagementStatus
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.HandoffStatus
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.data.ShiftStatus
import com.glueck.app.features.g4_care_coordination.ui.S02AccessSharingViewModel
import com.glueck.app.features.g4_care_coordination.ui.S09CareTasksHandoffViewModel
import com.glueck.app.features.g4_care_coordination.ui.S10SupportShiftsViewModel
import com.glueck.app.features.g4_care_coordination.ui.S22SharedAssetsViewModel
import com.glueck.app.features.g4_care_coordination.ui.S23ShiftReplacementViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Unit tests covering all 5 G4 ViewModels (S02, S09, S10, S22, S23).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class G4ViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `s02 creates decoupled grant, revokes CallPolicy independently, and revokes full grant`() = runTest {
        val fakeNow = 1_765_000_000_000L
        val checker = FakeAccessChecker(clock = { fakeNow }, seedDefaults = true)
        val vm = S02AccessSharingViewModel(checker, SavedStateHandle()) { fakeNow }

        vm.onInviteeChanged("uid-aunt-01")
        vm.onPurposeChanged("Hỗ trợ cuối tuần")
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
            checker.checkAccess("uid-aunt-01", FakeAccessChecker.DEFAULT_PROFILE_ID, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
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
    fun `s09 advances tasks, acknowledges handoff, and appends immutable addendums`() = runTest {
        val repo = FakeG4CareRepository()
        val vm = S09CareTasksHandoffViewModel(repo, SavedStateHandle())
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.uiState.collect {} }

        vm.advanceTask("task-02")
        assertEquals(CareTaskStatus.CLAIMED, vm.uiState.value.tasks.first { it.taskId == "task-02" }.status)

        vm.onNewHandoffSummaryChanged("Đã kiểm tra hồ sơ trước khám.")
        vm.sendNewHandoff()
        val created = vm.uiState.value.handoffs.first()
        val originalSummary = created.summary
        assertEquals(HandoffStatus.SENT, created.status)

        vm.acknowledgeHandoff(created.handoffId)
        assertEquals(HandoffStatus.ACKNOWLEDGED, vm.uiState.value.handoffs.first { it.handoffId == created.handoffId }.status)

        vm.onAddendumDraftChanged(created.handoffId, "Ghi chú thêm: Đã gọi báo bác sĩ.")
        vm.appendAddendum(created.handoffId)
        val updated = vm.uiState.value.handoffs.first { it.handoffId == created.handoffId }
        assertEquals(originalSummary, updated.summary)
        assertEquals(1, updated.addendums.size)
        assertEquals("Ghi chú thêm: Đã gọi báo bác sĩ.", updated.addendums.single().note)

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
        assertEquals("Chị Hoa (Đã mời)", finalState.confirmedReplacementName)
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