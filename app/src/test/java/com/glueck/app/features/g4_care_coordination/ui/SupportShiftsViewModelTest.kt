package com.glueck.app.features.g4_care_coordination.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.features.g4_care_coordination.model.EngagementStatus
import com.glueck.app.features.g4_care_coordination.model.SupportEngagement
import com.glueck.app.features.g4_care_coordination.ui.shifts.ShiftSlotOption
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SupportShiftsViewModelTest : G4ViewModelFixture() {

    @Test
    fun overlappingShiftIsRejectedAndValidShiftIsAdded() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = shiftsViewModel()

        val initialCount = vm.state.value.data<SupportEngagement>().shifts.size

        // Overlapping morning slot triggers ContractError.Conflict
        vm.updateForm(title = "Ca trùng giờ", slot = ShiftSlotOption.MORNING_OVERLAP)
        vm.addShift()
        assertEquals(R.string.g4_error_conflict, vm.message.value)
        assertEquals(initialCount, vm.state.value.data<SupportEngagement>().shifts.size)

        // Valid non-overlapping evening slot succeeds
        vm.updateForm(title = "Ca tối hợp lệ", slot = ShiftSlotOption.EVENING_VALID)
        vm.addShift()
        assertEquals(R.string.g4_s10_shift_added, vm.message.value)
        assertEquals(initialCount + 1, vm.state.value.data<SupportEngagement>().shifts.size)
    }

    @Test
    fun engagementStatusTransitionsToPausedAndClosed() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = shiftsViewModel()

        vm.updateEngagementStatus(EngagementStatus.PAUSED)
        assertEquals(EngagementStatus.PAUSED, vm.state.value.data<SupportEngagement>().status)

        vm.updateEngagementStatus(EngagementStatus.CLOSED)
        assertEquals(EngagementStatus.CLOSED, vm.state.value.data<SupportEngagement>().status)
        assertEquals(R.string.g4_s10_status_updated, vm.message.value)
    }
}
