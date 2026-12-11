package com.glueck.app.features.g5_experience_location.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantViewModelTest : G5ViewModelFixture() {

    @Test
    fun queryAlwaysProducesConfirmationCardBeforeExecution() = runTest(dispatcher) {
        val vm = assistantViewModel()
        assertEquals(UiState.Error(R.string.g5_error_signed_out), vm.state.value)

        signIn(CareRole.OWNER)
        vm.sendQuery("Hôm nay cần uống thuốc gì?")

        val messages = vm.state.value.data<List<AssistantMessage>>()
        assertEquals(2, messages.size)
        val botReply = messages.last()
        assertNotNull(botReply.pendingAction)
        // Action must remain unconfirmed and unexecuted until user explicitly confirms
        assertNull(botReply.actionConfirmed)
        assertNull(vm.lastFeedback.value)

        vm.confirmAction(botReply.messageId)
        val afterConfirm = vm.state.value.data<List<AssistantMessage>>().last()
        assertEquals(true, afterConfirm.actionConfirmed)
        assertNotNull(vm.lastFeedback.value)
    }

    @Test
    fun cancellingConfirmationCardNeverExecutesAction() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = assistantViewModel()
        vm.sendQuery("Ghi nhận huyết áp 126/78")

        val botReply = vm.state.value.data<List<AssistantMessage>>().last()
        vm.cancelAction(botReply.messageId)

        val afterCancel = vm.state.value.data<List<AssistantMessage>>().last()
        assertEquals(false, afterCancel.actionConfirmed)
        assertNull(vm.lastFeedback.value)
    }
}
