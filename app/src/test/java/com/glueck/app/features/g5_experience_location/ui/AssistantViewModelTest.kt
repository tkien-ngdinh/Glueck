package com.glueck.app.features.g5_experience_location.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.ui.assistant.AssistantViewModel
import kotlinx.coroutines.CompletableDeferred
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

    @Test
    fun englishPromptsMatchExpectedActionKinds() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = assistantViewModel()

        vm.sendQuery("Log a new blood pressure reading")
        assertEquals(
            AssistantActionKind.LOG_VITAL_NOTE,
            vm.state.value.data<List<AssistantMessage>>().last().pendingAction?.kind,
        )

        vm.sendQuery("Check family medicine cabinet")
        assertEquals(
            AssistantActionKind.CHECK_CABINET_STOCK,
            vm.state.value.data<List<AssistantMessage>>().last().pendingAction?.kind,
        )

        vm.sendQuery("Open emergency card info")
        assertEquals(
            AssistantActionKind.OPEN_EMERGENCY_CARD,
            vm.state.value.data<List<AssistantMessage>>().last().pendingAction?.kind,
        )
    }

    @Test
    fun privacyEraseRemovesOnlyTheSignedInAccountsTranscript() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = assistantViewModel()
        vm.sendQuery("Ghi nhận huyết áp 126/78")

        assertEquals(0, aiData.clearAll("someone-else").removedItems)
        assertEquals(2, vm.state.value.data<List<AssistantMessage>>().size)

        assertEquals(2, aiData.clearAll(auth.currentSession.value.uid).removedItems)
        assertEquals(emptyList<AssistantMessage>(), vm.state.value.data<List<AssistantMessage>>())

        ViewModelStore().apply { put("assistant", vm) }.clear()
        assertEquals(emptyMap<String, Int>(), aiData.clearAll(auth.currentSession.value.uid).removed)
    }

    @Test
    fun aReplyToAnErasedQuestionDoesNotComeBack() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val gate = CompletableDeferred<Unit>()
        val slow = object : VietnameseAssistantRepository by assistantRepo {
            override suspend fun ask(actorId: String, profileId: String, query: String) =
                gate.await().let { assistantRepo.ask(actorId, profileId, query) }
        }
        val vm = AssistantViewModel(SavedStateHandle(), auth, slow, aiData)
        vm.sendQuery("Ghi nhận huyết áp 126/78")

        aiData.clearAll(auth.currentSession.value.uid)
        gate.complete(Unit)

        assertEquals(emptyList<AssistantMessage>(), vm.state.value.data<List<AssistantMessage>>())
    }

    @Test
    fun confirmActionPreservesMessagesSentWhileConfirmationIsInFlight() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val confirmGate = CompletableDeferred<Unit>()
        var confirmCalls = 0
        val gatedRepo = object : VietnameseAssistantRepository {
            override suspend fun ask(actorId: String, profileId: String, query: String) =
                assistantRepo.ask(actorId, profileId, query)

            override suspend fun confirmAction(
                actorId: String,
                profileId: String,
                action: AssistantPendingAction,
            ): Result<String> {
                confirmCalls++
                confirmGate.await()
                return Result.success("Confirmed ${action.actionId}")
            }
        }
        val vm = AssistantViewModel(
            savedState = SavedStateHandle(mapOf("profileId" to "profile-self-001")),
            auth = auth,
            repository = gatedRepo,
            aiData = aiData,
        )

        vm.sendQuery("Hôm nay cần uống thuốc gì?")
        val firstBotId = vm.state.value.data<List<AssistantMessage>>().last().messageId

        // Start confirming first action and trigger a duplicate confirm while in flight
        vm.confirmAction(firstBotId)
        vm.confirmAction(firstBotId)
        assertEquals(1, confirmCalls)

        // User sends a second query before the first confirmation completes
        vm.sendQuery("Open emergency card info")
        assertEquals(4, vm.state.value.data<List<AssistantMessage>>().size)

        // Complete first confirmation: all 4 messages must remain intact
        confirmGate.complete(Unit)
        val finalMessages = vm.state.value.data<List<AssistantMessage>>()
        assertEquals(4, finalMessages.size)
        assertEquals(true, finalMessages.first { it.messageId == firstBotId }.actionConfirmed)
    }
}
