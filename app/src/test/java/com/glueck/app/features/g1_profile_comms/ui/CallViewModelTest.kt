package com.glueck.app.features.g1_profile_comms.ui

import com.glueck.app.features.g1_profile_comms.data.NoopCallMedia
import com.glueck.app.features.g1_profile_comms.data.CallMedia
import com.glueck.app.features.g1_profile_comms.data.CallHistorySource
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.IncomingCallSource
import com.glueck.app.features.g1_profile_comms.ui.call.CallContent
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_CARE_RECIPIENT
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_OWNER
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_VIEW_ONLY
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallViewModelTest : G1ViewModelFixture() {

    @Test
    fun unknownCallIdShowsOnlyPeopleThatMayBeCalled() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val picker = callViewModel().state.value.data<CallContent.Picker>()
        val ids = picker.contacts.map { it.accountId }
        assertTrue(ACTOR_CARE_RECIPIENT in ids)
        assertFalse(ACTOR_VIEW_ONLY in ids)
        assertFalse(ACTOR_OWNER in ids)
    }

    @Test
    fun incomingCallOpensWhenTheRouteCallIdIsUnknown() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val ringing = simulator.incomingCall(ACTOR_CARE_RECIPIENT, CallMediaType.VIDEO).getOrThrow()
        // S11 opened from Home carries a sample callId that no call has.
        val viewModel = callViewModel(incoming = IncomingCallSource { flowOf(ringing) })

        val session = viewModel.state.value.data<CallContent.Session>()
        assertEquals(ringing.callId, session.call.callId)
        assertTrue(session.incoming)
    }

    @Test
    fun outgoingCallGoesThroughEveryStateUntilEnded() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = callViewModel()
        val contact = viewModel.state.value.data<CallContent.Picker>().contacts.first()
        fun call() = viewModel.state.value.data<CallContent.Session>().call

        viewModel.call(contact, CallMediaType.VIDEO)
        assertEquals(CallStatus.RINGING, call().status)
        viewModel.simulateRemoteAccept()
        assertEquals(CallStatus.CONNECTING, call().status)
        viewModel.simulateConnected()
        assertEquals(CallStatus.IN_CALL, call().status)
        viewModel.simulateConnectionLost()
        assertEquals(CallStatus.RECONNECTING, call().status)
        viewModel.simulateConnected()
        viewModel.end()
        assertEquals(CallEndReason.COMPLETED, call().endReason)

        viewModel.backToContacts()
        assertTrue(viewModel.state.value.data<CallContent>() is CallContent.Picker)
    }

    @Test
    fun incomingCallCanBeDeclined() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = callViewModel()
        viewModel.simulateIncoming()
        assertTrue(viewModel.state.value.data<CallContent.Session>().incoming)

        viewModel.reject()
        assertEquals(CallEndReason.REJECTED, viewModel.state.value.data<CallContent.Session>().call.endReason)
    }

    @Test
    fun theOtherPersonIsNamedFromTheDirectory() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = callViewModel()
        val contact = viewModel.state.value.data<CallContent.Picker>().contacts.first()
        names[contact.accountId] = "Nguyễn Thu Hà"
        viewModel.call(contact, CallMediaType.AUDIO)

        assertEquals("Nguyễn Thu Hà", viewModel.state.value.data<CallContent.Session>().peerName)
    }

    @Test
    fun rejectingACallAnotherSessionAnsweredSaysSoAndKeepsIt() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = callViewModel()
        viewModel.simulateIncoming()
        val callId = viewModel.state.value.data<CallContent.Session>().call.callId
        calls.acceptCall(callId).getOrThrow()

        viewModel.reject()

        assertEquals(R.string.g1_s11_answered_elsewhere, viewModel.message.value)
        assertEquals(CallStatus.CONNECTING, viewModel.state.value.data<CallContent.Session>().call.status)
    }

    @Test
    fun reopeningTheScreenReturnsToTheRunningCall() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val first = callViewModel()
        first.call(first.state.value.data<CallContent.Picker>().contacts.first(), CallMediaType.AUDIO)
        val callId = first.state.value.data<CallContent.Session>().call.callId

        assertEquals(callId, callViewModel().state.value.data<CallContent.Session>().call.callId)
    }

    @Test
    fun signOutEndsTheScreenSession() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = callViewModel()
        viewModel.simulateIncoming()
        auth.signOut()
        assertEquals(UiState.Error(R.string.g1_error_signed_out), viewModel.state.value)
    }

    @Test
    fun accountThatMayCallNobodyShowsEmpty() = runTest(dispatcher) {
        signIn(CareRole.VIEW_ONLY)
        assertEquals(UiState.Empty, callViewModel().state.value)
    }

    private class RecordingMedia : CallMedia by NoopCallMedia {
        val joinedWithCamera = mutableListOf<Boolean>()
        override fun join(call: CallSessionSummary, micOn: Boolean, cameraOn: Boolean, speakerOn: Boolean) {
            joinedWithCamera += cameraOn
        }
    }

    @Test
    fun finishedCallsAreListedNewestFirstAndCanBeCalledBack() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = callViewModel()
        assertTrue(viewModel.state.value.data<CallContent.Picker>().history.isEmpty())
        viewModel.simulateIncoming()
        viewModel.reject()
        advance(1_000)
        viewModel.backToContacts()
        val contact = viewModel.state.value.data<CallContent.Picker>().contacts.first { it.allowsAudio }
        viewModel.call(contact, CallMediaType.AUDIO)
        viewModel.end()
        viewModel.backToContacts()

        val history = viewModel.state.value.data<CallContent.Picker>().history
        assertEquals(listOf(false, true), history.map { it.incoming })
        assertEquals(CallEndReason.REJECTED, history.last().call.endReason)
        assertTrue(history.first().canCallBack)

        viewModel.callBack(history.first())
        val session = viewModel.state.value.data<CallContent.Session>()
        assertEquals(contact.accountId, session.peerAccountId)
        assertEquals(CallStatus.RINGING, session.call.status)
    }

    @Test
    fun aPastPeerWhoMayNoLongerBeCalledCannotBeCalledBack() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val old = CallSessionSummary(
            callId = "old", callerAccountId = "stranger", calleeAccountId = ACTOR_OWNER,
            mediaType = CallMediaType.AUDIO, context = null, status = CallStatus.ENDED,
            endReason = CallEndReason.COMPLETED, createdAtEpochMillis = 1, connectedAtEpochMillis = 2,
            endedAtEpochMillis = 3, revision = 1,
        )
        val viewModel = callViewModel(history = { Result.success(listOf(old)) })

        val item = viewModel.state.value.data<CallContent.Picker>().history.single()
        assertFalse(item.canCallBack)
        viewModel.callBack(item)
        assertTrue(viewModel.state.value.data<CallContent>() is CallContent.Picker)
    }

    @Test
    fun contactsStayUsableWhenTheHistoryCannotBeRead() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = callViewModel(history = { Result.failure(ContractError.Network("offline")) })
        val picker = viewModel.state.value.data<CallContent.Picker>()
        assertTrue(picker.contacts.isNotEmpty())
        assertEquals(R.string.g1_error_network, picker.historyError)
    }

    @Test
    fun aVideoCallWithoutTheCameraGoesOnAsVoice() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val media = RecordingMedia()
        val viewModel = callViewModel(media = media)
        viewModel.simulateIncoming()
        viewModel.accept()
        viewModel.onMediaPermissions(microphone = true, camera = false)

        assertFalse(viewModel.controls.value.cameraOn)
        assertEquals(R.string.g1_s11_camera_denied, viewModel.message.value)
        assertTrue(media.joinedWithCamera.isNotEmpty())
        assertFalse(true in media.joinedWithCamera)
        assertEquals(CallStatus.CONNECTING, viewModel.state.value.data<CallContent.Session>().call.status)

        viewModel.toggleCamera()
        assertFalse(viewModel.controls.value.cameraOn)
    }

    @Test
    fun theRingingNotificationIsTakenDownOnceTheCallIsAnswered() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = callViewModel()
        viewModel.simulateIncoming()
        val callId = viewModel.state.value.data<CallContent.Session>().call.callId
        assertTrue(clearedNotices.isEmpty())
        viewModel.accept()
        assertEquals(callId, clearedNotices.first())
    }
}
