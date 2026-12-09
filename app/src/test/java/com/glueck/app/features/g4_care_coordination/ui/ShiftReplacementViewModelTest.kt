package com.glueck.app.features.g4_care_coordination.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ShiftReplacementViewModelTest : G4ViewModelFixture() {

    @Test
    fun acceptDeclineAndCancelTransitionReplacementStatus() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = replacementViewModel()

        // Accept shift-req-01
        vm.respond("shift-req-01", accept = true)
        assertEquals(R.string.g4_s23_updated_ok, vm.message.value)
        val accepted = vm.state.value.data<List<ShiftReplacementRequest>>()
            .first { it.requestId == "shift-req-01" }
        assertEquals(ReplacementStatus.ACCEPTED, accepted.status)

        // Responding again to finalized request yields conflict
        vm.respond("shift-req-01", accept = false)
        assertEquals(R.string.g4_error_conflict, vm.message.value)

        // Cancel shift-req-02
        vm.cancel("shift-req-02")
        val cancelled = vm.state.value.data<List<ShiftReplacementRequest>>()
            .first { it.requestId == "shift-req-02" }
        assertEquals(ReplacementStatus.CANCELLED, cancelled.status)
    }

    @Test
    fun helperCanCreateReplacementRequestAndDeclineIt() = runTest(dispatcher) {
        signIn(CareRole.EXTERNAL_HELPER)
        val vm = replacementViewModel()

        vm.updateCandidate(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER)
        vm.updateReason("Bận việc đột xuất buổi chiều")
        vm.submitReplacementRequest()

        assertEquals(R.string.g4_s23_created_ok, vm.message.value)
        assertEquals("", vm.form.value.reason)

        val created = vm.state.value.data<List<ShiftReplacementRequest>>()
            .first { it.reason == "Bận việc đột xuất buổi chiều" }
        assertEquals(ReplacementStatus.PENDING_CONFIRMATION, created.status)

        vm.respond(created.requestId, accept = false)
        val declined = vm.state.value.data<List<ShiftReplacementRequest>>()
            .first { it.requestId == created.requestId }
        assertEquals(ReplacementStatus.DECLINED, declined.status)
    }
}
