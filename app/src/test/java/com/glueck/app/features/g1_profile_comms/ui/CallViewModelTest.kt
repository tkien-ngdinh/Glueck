package com.glueck.app.features.g1_profile_comms.ui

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
}
