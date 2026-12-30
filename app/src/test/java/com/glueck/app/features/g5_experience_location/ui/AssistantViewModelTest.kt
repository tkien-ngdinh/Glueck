package com.glueck.app.features.g5_experience_location.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PrivacyConsentProvider
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.AesGcmCipher
import com.glueck.app.features.g1_profile_comms.data.FakePrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.di.G1DiModule
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.ui.assistant.AssistantViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private fun AssistantViewModel.leave() = ViewModelStore().apply { put("assistant", this@leave) }.clear()

    private fun AssistantViewModel.messages() = state.value.data<List<AssistantMessage>>()

    @Test
    fun aChatSurvivesLeavingTheScreenUntilPrivacyErasesIt() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val uid = auth.currentSession.value.uid
        assistantViewModel().apply { sendQuery("Ghi nhận huyết áp 126/78") }.leave()

        assertEquals(2, assistantViewModel().messages().size)
        assertEquals(0, aiData.clearAll("someone-else").removedItems)
        assertEquals(2, aiData.clearAll(uid).removedItems)
        assertEquals(emptyList<AssistantMessage>(), assistantViewModel().messages())
        assertEquals(0, aiData.clearAll(uid).removedItems)
    }

    @Test
    fun aChatEndsWithTheSession() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        assistantViewModel().sendQuery("Ghi nhận huyết áp 126/78")

        auth.signOut()
        signIn(CareRole.OWNER)

        assertEquals(emptyList<AssistantMessage>(), assistantViewModel().messages())
    }

    @Test
    fun aChatIsNotSharedBetweenProfiles() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        assistantViewModel("profile-a").sendQuery("Ghi nhận huyết áp 126/78")

        assertEquals(emptyList<AssistantMessage>(), assistantViewModel("profile-b").messages())
        assertEquals(2, aiData.clearAll(auth.currentSession.value.uid).removedItems)
    }

    /** Holds every answer back until [gate] opens. */
    private inner class SlowConfirm(val answer: Result<String>) : VietnameseAssistantRepository by assistantRepo {
        val gate = CompletableDeferred<Unit>()
        var calls = 0

        override suspend fun confirmAction(actorId: String, profileId: String, action: AssistantPendingAction): Result<String> {
            calls++
            gate.await()
            return answer
        }
    }

    @Test
    fun aConfirmationFinishedAfterAnEraseShowsNothing() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        for (answer in listOf(Result.success("done"), Result.failure(ContractError.Network("late")))) {
            val slow = SlowConfirm(answer)
            val vm = AssistantViewModel(SavedStateHandle(), auth, slow, chats)
            vm.sendQuery("Ghi nhận huyết áp 126/78")
            vm.confirmAction(vm.messages().last().messageId)

            aiData.clearAll(auth.currentSession.value.uid)
            slow.gate.complete(Unit)

            assertNull(vm.lastFeedback.value)
            assertNull(vm.errorRes.value)
            assertEquals(emptyList<AssistantMessage>(), vm.messages())
        }
    }

    @Test
    fun aFailedAnswerToAnErasedQuestionShowsNoError() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val gate = CompletableDeferred<Unit>()
        val slow = object : VietnameseAssistantRepository by assistantRepo {
            override suspend fun ask(actorId: String, profileId: String, query: String): Result<AssistantMessage> {
                gate.await()
                return Result.failure(ContractError.Network("late"))
            }
        }
        val vm = AssistantViewModel(SavedStateHandle(), auth, slow, chats)
        vm.sendQuery("Ghi nhận huyết áp 126/78")

        aiData.clearAll(auth.currentSession.value.uid)
        gate.complete(Unit)

        assertNull(vm.errorRes.value)
    }

    @Test
    fun aConfirmationLeftRunningIsNotOfferedAgain() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val slow = SlowConfirm(Result.success("done"))
        val first = AssistantViewModel(SavedStateHandle(), auth, slow, chats)
        first.sendQuery("Ghi nhận huyết áp 126/78")
        val id = first.messages().last().messageId
        first.confirmAction(id)
        first.leave()

        val second = AssistantViewModel(SavedStateHandle(), auth, slow, chats)
        second.confirmAction(id)
        slow.gate.complete(Unit)

        assertEquals(1, slow.calls)
        assertEquals(true, second.messages().last().actionConfirmed)
    }

    @Test
    fun aReplyToAnErasedQuestionDoesNotComeBack() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val gate = CompletableDeferred<Unit>()
        val slow = object : VietnameseAssistantRepository by assistantRepo {
            override suspend fun ask(actorId: String, profileId: String, query: String) =
                gate.await().let { assistantRepo.ask(actorId, profileId, query) }
        }
        val vm = AssistantViewModel(SavedStateHandle(), auth, slow, chats)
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
            chats = chats,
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

    @Test
    fun aiConsentDisabledBlocksSendingAndUpdatesWhenEnabled() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        var allowed = false
        val consent = object : PrivacyConsentProvider {
            override suspend fun aiConsent(): Result<Boolean> = Result.success(allowed)
        }
        var askCalls = 0
        val countingRepo = object : VietnameseAssistantRepository by assistantRepo {
            override suspend fun ask(actorId: String, profileId: String, query: String): Result<AssistantMessage> {
                askCalls++
                return assistantRepo.ask(actorId, profileId, query)
            }
        }
        val vm = AssistantViewModel(SavedStateHandle(), auth, countingRepo, chats, consent)
        assertFalse(vm.aiConsentEnabled.value)

        vm.sendQuery("Hôm nay uống thuốc gì?")
        assertEquals(0, askCalls)
        assertFalse(vm.sending.value)

        allowed = true
        vm.refreshConsent()
        assertTrue(vm.aiConsentEnabled.value)

        vm.sendQuery("Hôm nay uống thuốc gì?")
        assertEquals(1, askCalls)
    }

    @Test
    fun cancelPendingQueryClearHistorySpeakAndNavigationEventWork() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val gate = CompletableDeferred<Unit>()
        val slowRepo = object : VietnameseAssistantRepository by assistantRepo {
            override suspend fun ask(actorId: String, profileId: String, query: String): Result<AssistantMessage> {
                gate.await()
                return assistantRepo.ask(actorId, profileId, query)
            }
        }
        val vm = AssistantViewModel(SavedStateHandle(), auth, slowRepo, chats)

        vm.sendQuery("Kiểm tra tủ thuốc")
        assertTrue(vm.sending.value)
        vm.cancelPendingQuery()
        assertFalse(vm.sending.value)
        gate.complete(Unit)
        // Only the user message was added before cancellation
        assertEquals(1, vm.messages().size)

        vm.toggleSpeak("m1")
        assertEquals("m1", vm.speakingMessageId.value)
        vm.stopSpeaking("other")
        assertEquals("m1", vm.speakingMessageId.value)
        vm.clearHistory()
        assertEquals(emptyList<AssistantMessage>(), vm.messages())
        assertNull(vm.speakingMessageId.value)

        val navVm = AssistantViewModel(SavedStateHandle(), auth, assistantRepo, chats)
        val navDeferred = async { navVm.navigationEvents.first() }
        navVm.sendQuery("Open emergency card info")
        val reply = navVm.messages().last()
        navVm.confirmAction(reply.messageId)
        val (dest, _) = navDeferred.await()
        assertEquals(ScreenId.S12, dest)
    }

    @Test
    fun g1DiProviderReturnsUnboxedBooleanToAssistantViewModel() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val privateSpace = FakePrivateSpaceRepository(auth, AesGcmCipher())
        val provider = G1DiModule.providePrivacyConsentProvider(privateSpace)
        val vm = AssistantViewModel(SavedStateHandle(), auth, assistantRepo, chats, provider)

        val initial: Any? = vm.aiConsentEnabled.value
        assertEquals(false, initial)

        privateSpace.setAiConsent(true).getOrThrow()
        vm.refreshConsent()
        val updated: Any? = vm.aiConsentEnabled.value
        assertEquals(true, updated)
    }
}
