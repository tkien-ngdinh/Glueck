package com.glueck.app.features.g4_care_coordination.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.model.CarePlanSnapshot
import com.glueck.app.features.g4_care_coordination.model.CareTaskStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CareTasksHandoffViewModelTest : G4ViewModelFixture() {

    @Test
    fun appendHandoffPreservesPreviousEntriesInChronologicalOrder() = runTest(dispatcher) {
        signIn(CareRole.FAMILY_CAREGIVER)
        val vm = careViewModel()

        val initial = vm.state.value.data<CarePlanSnapshot>()
        val initialCount = initial.handoffs.size
        val firstEntry = initial.handoffs.first()

        vm.updateHandoffForm(
            summary = "Đã cho uống thuốc tối lúc 19:00, ăn cháo hết bát.",
            sourceLabel = "Ca tối - Người thân",
        )
        vm.appendHandoff()

        assertEquals(R.string.g4_s09_handoff_appended, vm.message.value)
        assertEquals("", vm.handoffForm.value.summary)

        val updated = vm.state.value.data<CarePlanSnapshot>()
        assertEquals(initialCount + 1, updated.handoffs.size)
        // Prior entries remain untouched
        assertEquals(firstEntry, updated.handoffs.first())
        assertEquals(
            "Đã cho uống thuốc tối lúc 19:00, ăn cháo hết bát.",
            updated.handoffs.last().summary,
        )
    }

    @Test
    fun caregiverCanAddAndCycleCareTaskStatus() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = careViewModel()

        vm.updateTaskForm(title = "Đo đường huyết trước ăn", dueAtLabel = "18:00")
        vm.addTask()

        assertEquals(R.string.g4_s09_task_added, vm.message.value)
        val afterAdd = vm.state.value.data<CarePlanSnapshot>()
        val newTask = afterAdd.tasks.first { it.title == "Đo đường huyết trước ăn" }
        assertEquals(CareTaskStatus.TODO, newTask.status)

        vm.cycleTaskStatus(newTask.taskId)
        val afterCycle = vm.state.value.data<CarePlanSnapshot>()
            .tasks.first { it.taskId == newTask.taskId }
        assertEquals(CareTaskStatus.IN_PROGRESS, afterCycle.status)
    }

    @Test
    fun viewOnlyCannotAccessCareTasksAndHandoff() = runTest(dispatcher) {
        signIn(CareRole.VIEW_ONLY)
        val vm = careViewModel()

        assertEquals(UiState.Error(R.string.g4_error_forbidden), vm.state.value)
        assertFalse(vm.state.value is UiState.Success)
        assertTrue(vm.handoffForm.value.summary.isEmpty())
    }
}
