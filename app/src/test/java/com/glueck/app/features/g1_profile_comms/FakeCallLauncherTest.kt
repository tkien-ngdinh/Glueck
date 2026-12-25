package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateCallRequest
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FakeCallLauncher
import com.glueck.app.features.g1_profile_comms.data.FirebaseCallLauncher
import com.glueck.app.features.g1_profile_comms.data.NoopCallMedia
import com.glueck.app.features.g1_profile_comms.di.G1DiModule
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_CARE_RECIPIENT as RECIPIENT
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_EXTERNAL_HELPER as HELPER
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_FAMILY_CAREGIVER as FAMILY
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_OWNER as OWNER
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_VIEW_ONLY as VIEW_ONLY
import javax.inject.Provider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FakeCallLauncherTest {
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)

    private class Fixture(val calls: FakeCallLauncher, val access: FakeAccessChecker, val now: () -> Long)

    /** The clock follows virtual time so that C02 expiry timers can be tested. */
    private fun TestScope.fixture(): Fixture {
        val now = { 1_800_000_000_000L + testScheduler.currentTime }
        val access = FakeAccessChecker(clock = now)
        val calls = FakeCallLauncher(auth, access, cleanup, now, UnconfinedTestDispatcher(testScheduler))
        return Fixture(calls, access, now)
    }

    @Test
    fun everyOperationRequiresASession() = runTest {
        val calls = fixture().calls
        assertFailure<ContractError.Unauthenticated>(calls.createCall(request(FAMILY)))
        assertFailure<ContractError.Unauthenticated>(calls.acceptCall("call-x"))
        assertFailure<ContractError.Unauthenticated>(calls.endCall("call-x"))
        val observed = runCatching { calls.observeCallState("call-x").first() }
        assertTrue(observed.exceptionOrNull() is ContractError.Unauthenticated)
    }

    @Test
    fun outgoingCallConnectsAndEndsAsCompletedCard() = runTest {
        val fixture = fixture()
        val calls = fixture.calls
        signIn(CareRole.OWNER)
        val context = CallContextRef(channelId = "channel-demo-001")

        val created = calls.createCall(request(FAMILY, context = context)).getOrThrow()
        assertEquals(CallStatus.RINGING, created.status)
        assertEquals(context, created.context)
        assertTrue(created.isSimulated)

        val seen = mutableListOf<CallSessionSummary>()
        val observer = launch(UnconfinedTestDispatcher(testScheduler)) {
            calls.observeCallState(created.callId).toList(seen)
        }
        calls.simulateRemoteAccept(created.callId).getOrThrow()
        calls.simulateConnected(created.callId).getOrThrow()
        advanceTimeBy(5_000)
        calls.simulateConnectionLost(created.callId).getOrThrow()
        calls.simulateConnected(created.callId).getOrThrow()
        val ended = calls.endCall(created.callId).getOrThrow()

        assertEquals(CallEndReason.COMPLETED, ended.endReason)
        assertEquals(5_000L, ended.durationMillis)
        assertEquals(
            listOf(
                CallStatus.RINGING,
                CallStatus.CONNECTING,
                CallStatus.IN_CALL,
                CallStatus.RECONNECTING,
                CallStatus.IN_CALL,
                CallStatus.ENDED,
            ),
            seen.map { it.status },
        )
        assertTrue("flow completes after ENDED", observer.isCompleted)
        assertEquals(ended, calls.endCall(created.callId).getOrThrow())
        assertFailure<ContractError.Conflict>(calls.simulateRemoteAccept(created.callId))
    }

    @Test
    fun endingBeforeMediaConnectsIsNeverCompleted() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)

        val cancelled = calls.createCall(request(FAMILY, "r1")).getOrThrow()
        assertEquals(CallEndReason.CANCELLED, calls.endCall(cancelled.callId).getOrThrow().endReason)

        val declined = calls.createCall(request(FAMILY, "r2")).getOrThrow()
        assertEquals(CallEndReason.REJECTED, calls.simulateRemoteEnd(declined.callId).getOrThrow().endReason)

        val missed = calls.createCall(request(FAMILY, "r3")).getOrThrow()
        assertEquals(CallEndReason.MISSED, calls.simulateRingTimeout(missed.callId).getOrThrow().endReason)

        val connecting = calls.createCall(request(FAMILY, "r4")).getOrThrow()
        calls.simulateRemoteAccept(connecting.callId).getOrThrow()
        val dropped = calls.endCall(connecting.callId).getOrThrow()
        assertEquals(CallEndReason.CANCELLED, dropped.endReason)
        assertEquals(0L, dropped.durationMillis)
        assertNull(dropped.connectedAtEpochMillis)
    }

    @Test
    fun calleeAcceptsOrRejectsAnIncomingCall() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)

        val first = calls.simulateIncomingCall(FAMILY, CallMediaType.AUDIO).getOrThrow()
        assertEquals(OWNER, first.calleeAccountId)
        assertEquals(CallStatus.CONNECTING, calls.acceptCall(first.callId).getOrThrow().status)
        assertEquals(CallStatus.CONNECTING, calls.acceptCall(first.callId).getOrThrow().status)
        calls.endCall(first.callId).getOrThrow()
        assertFailure<ContractError.Conflict>(calls.acceptCall(first.callId))

        val second = calls.simulateIncomingCall(FAMILY, CallMediaType.AUDIO).getOrThrow()
        assertEquals(CallEndReason.REJECTED, calls.endCall(second.callId).getOrThrow().endReason)
    }

    @Test
    fun rejectDeclinesARingingCallButNeverHangsUpAnAcceptedOne() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)
        val accepted = calls.simulateIncomingCall(FAMILY, CallMediaType.AUDIO).getOrThrow()
        calls.acceptCall(accepted.callId).getOrThrow()
        assertFailure<ContractError.Conflict>(calls.rejectCall(accepted.callId))
        assertEquals(CallStatus.CONNECTING, calls.observeCallState(accepted.callId).first().status)
        calls.endCall(accepted.callId).getOrThrow()

        val ringing = calls.simulateIncomingCall(FAMILY, CallMediaType.AUDIO).getOrThrow()
        assertEquals(CallEndReason.REJECTED, calls.rejectCall(ringing.callId).getOrThrow().endReason)

        val outgoing = calls.createCall(request(FAMILY)).getOrThrow()
        assertFailure<ContractError.Forbidden>(calls.rejectCall(outgoing.callId))
    }

    @Test
    fun callerCannotAcceptAndOutsidersCannotSeeTheCall() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)
        val call = calls.createCall(request(FAMILY)).getOrThrow()
        assertFailure<ContractError.Forbidden>(calls.acceptCall(call.callId))

        signIn(CareRole.VIEW_ONLY)
        assertFailure<ContractError.Forbidden>(calls.endCall(call.callId))
        val observed = runCatching { calls.observeCallState(call.callId).first() }
        assertTrue(observed.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun busyCalleeGetsABusyCardAndBusyCallerGetsAnError() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)

        calls.simulateBusy(FAMILY)
        val busy = calls.createCall(request(FAMILY, "r1")).getOrThrow()
        assertEquals(CallStatus.ENDED, busy.status)
        assertEquals(CallEndReason.BUSY, busy.endReason)
        calls.simulateBusy(FAMILY, busy = false)

        val active = calls.createCall(request(FAMILY, "r2")).getOrThrow()
        assertFailure<ContractError.Busy>(calls.createCall(request(RECIPIENT, "r3")))

        // A second caller does not interrupt the running call.
        val second = calls.simulateIncomingCall(RECIPIENT, CallMediaType.AUDIO).getOrThrow()
        assertEquals(CallEndReason.BUSY, second.endReason)
        assertEquals(CallStatus.RINGING, calls.observeCallState(active.callId).first().status)
    }

    @Test
    fun requestIdMakesCreateIdempotent() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)

        val created = calls.createCall(request(FAMILY)).getOrThrow()
        assertEquals(created, calls.createCall(request(FAMILY)).getOrThrow())
        assertFailure<ContractError.Conflict>(calls.createCall(request(FAMILY, media = CallMediaType.AUDIO)))
        assertFailure<ContractError.Conflict>(calls.createCall(request(FAMILY, requestId = " ")))
    }

    @Test
    fun callPermissionComesFromC02Only() = runTest {
        val fixture = fixture()
        val calls = fixture.calls
        signIn(CareRole.OWNER)

        // A chat channel in the context does not grant the right to call.
        val context = CallContextRef(channelId = "channel-demo-001")
        assertFailure<ContractError.Forbidden>(calls.createCall(request(VIEW_ONLY, context = context)))
        assertFailure<ContractError.Forbidden>(calls.createCall(request(OWNER, "self")))

        fixture.access.upsertCallPolicy(OWNER, VIEW_ONLY, audioOnlyPolicy(fixture.now()))
        assertFailure<ContractError.Forbidden>(calls.createCall(request(VIEW_ONLY, "video")))
        assertEquals(
            CallStatus.RINGING,
            calls.createCall(request(VIEW_ONLY, "audio", CallMediaType.AUDIO)).getOrThrow().status,
        )
    }

    @Test
    fun revokingTheCallPolicyEndsARunningCall() = runTest {
        val fixture = fixture()
        val calls = fixture.calls
        val callId = connectedCall(calls, FAMILY)

        fixture.access.revokeCallPolicy(OWNER, FAMILY)
        runCurrent()

        val ended = calls.observeCallState(callId).first()
        assertEquals(CallStatus.ENDED, ended.status)
        assertEquals(CallEndReason.PERMISSION_REVOKED, ended.endReason)
        assertFailure<ContractError.Forbidden>(calls.createCall(request(FAMILY, "again")))
    }

    @Test
    fun revokingTheOtherSidesGrantEndsARunningCall() = runTest {
        val fixture = fixture()
        val callId = connectedCall(fixture.calls, FAMILY)

        // C02 notifies only the grantee, who is not the signed-in account here.
        fixture.access.revokeGrant(FakeAccessChecker.GRANT_FAMILY)
        runCurrent()

        assertEquals(CallEndReason.PERMISSION_REVOKED, fixture.calls.observeCallState(callId).first().endReason)
    }

    @Test
    fun expiringShiftEndsARunningCall() = runTest {
        val fixture = fixture()
        val callId = connectedCall(fixture.calls, HELPER)

        advanceTimeBy(8L * 24 * 60 * 60 * 1000)
        runCurrent()

        assertEquals(CallEndReason.PERMISSION_REVOKED, fixture.calls.observeCallState(callId).first().endReason)
    }

    @Test
    fun revocationWhileRingingBlocksAccept() = runTest {
        val fixture = fixture()
        val calls = fixture.calls
        signIn(CareRole.OWNER)
        val call = calls.simulateIncomingCall(FAMILY, CallMediaType.VIDEO).getOrThrow()

        fixture.access.revokeCallPolicy(OWNER, FAMILY)
        runCurrent()

        assertEquals(CallEndReason.PERMISSION_REVOKED, calls.observeCallState(call.callId).first().endReason)
        assertFailure<ContractError.Conflict>(calls.acceptCall(call.callId))
    }

    @Test
    fun signOutEndsTheCall() = runTest {
        val calls = fixture().calls
        val callId = connectedCall(calls, FAMILY)

        auth.signOut()
        signIn(CareRole.OWNER)

        assertEquals(CallEndReason.COMPLETED, calls.observeCallState(callId).first().endReason)
    }

    @Test
    fun noCallCanStartWhileSignOutCleanupIsStillRunning() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)
        val release = CompletableDeferred<Unit>()
        // Registered after C11, so C11 has already cleaned up while this one is suspended.
        cleanup.register("slow-handler") { release.await() }
        val signOut = launch(UnconfinedTestDispatcher(testScheduler)) { auth.signOut() }

        assertTrue(auth.currentSession.value.isSignedIn)
        assertFailure<ContractError.Unauthenticated>(calls.createCall(request(FAMILY)))
        assertFailure<ContractError.Unauthenticated>(calls.simulateIncomingCall(FAMILY, CallMediaType.AUDIO))
        // A new session object for the same account does not reopen it.
        auth.setActiveProfile("profile-other").getOrThrow()
        assertFailure<ContractError.Unauthenticated>(calls.createCall(request(FAMILY)))

        release.complete(Unit)
        signOut.join()
        signIn(CareRole.OWNER)
        assertEquals(CallStatus.RINGING, calls.createCall(request(FAMILY)).getOrThrow().status)
    }

    @Test
    fun cancelledAccountSwitchLeavesTheOldAccountAbleToCall() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)
        // Registered after C11, so the switch is cancelled once C11 has already cleaned up.
        cleanup.register("slow-handler") { awaitCancellation() }
        val switch = launch(UnconfinedTestDispatcher(testScheduler)) {
            auth.signInDemo(CareRole.FAMILY_CAREGIVER)
        }
        assertFailure<ContractError.Unauthenticated>(calls.createCall(request(FAMILY)))

        switch.cancelAndJoin()

        assertEquals(OWNER, auth.currentSession.value.uid)
        assertEquals(CallStatus.RINGING, calls.createCall(request(FAMILY)).getOrThrow().status)
    }

    @Test
    fun timedOutAccountSwitchUnblocksACallerThatKeepsRunning() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)
        cleanup.register("slow-handler") { withTimeout(1_000) { awaitCancellation() } }

        try {
            auth.signInDemo(CareRole.FAMILY_CAREGIVER)
            fail("The switch should time out")
        } catch (e: TimeoutCancellationException) {
            // The caller carries on in the same coroutine with the old session.
        }

        assertEquals(OWNER, auth.currentSession.value.uid)
        assertEquals(CallStatus.RINGING, calls.createCall(request(FAMILY)).getOrThrow().status)
    }

    @Test
    fun signingBackInWithinOneCoroutineCanCallAtOnce() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)
        var result: Result<CallSessionSummary>? = null

        launch(UnconfinedTestDispatcher(testScheduler)) {
            auth.signOut()
            signIn(CareRole.OWNER)
            result = calls.createCall(request(FAMILY))
        }.join()

        assertEquals(CallStatus.RINGING, result!!.getOrThrow().status)
    }

    @Test
    fun slowCollectorMayMissStatesButStillGetsTheEnd() = runTest {
        val calls = fixture().calls
        signIn(CareRole.OWNER)
        val call = calls.createCall(request(FAMILY)).getOrThrow()
        val release = CompletableDeferred<Unit>()
        val seen = mutableListOf<CallStatus>()
        val observer = launch(UnconfinedTestDispatcher(testScheduler)) {
            calls.observeCallState(call.callId).collect {
                seen.add(it.status)
                release.await()
            }
        }

        calls.simulateRemoteAccept(call.callId).getOrThrow()
        calls.simulateConnected(call.callId).getOrThrow()
        calls.endCall(call.callId).getOrThrow()
        release.complete(Unit)
        observer.join()

        assertTrue("intermediate states are skipped: $seen", CallStatus.CONNECTING !in seen)
        assertEquals(CallStatus.ENDED, seen.last())
    }

    @Test
    fun realModesNeverFallBackToFakeCalls() = runTest {
        val unused = Provider<FakeCallLauncher> { error("Fake must not be created") }
        val real = FirebaseCallLauncher(auth, FakeCallRemote(), NoopCallMedia, cleanup)
        for (mode in listOf(DataSourceMode.EMULATOR, DataSourceMode.FIREBASE)) {
            assertSame(real, G1DiModule.provideCallLauncher(mode, unused) { real })
        }
        val fake = fixture().calls
        assertSame(fake, G1DiModule.provideCallLauncher(DataSourceMode.FAKE, { fake }) { error("Real must not be created") })
    }

    private suspend fun signIn(role: CareRole) {
        auth.signInDemo(role).getOrThrow()
    }

    private suspend fun connectedCall(calls: FakeCallLauncher, callee: String): String {
        signIn(CareRole.OWNER)
        val call = calls.createCall(request(callee)).getOrThrow()
        calls.simulateRemoteAccept(call.callId).getOrThrow()
        calls.simulateConnected(call.callId).getOrThrow()
        return call.callId
    }

    private fun request(
        callee: String,
        requestId: String = "request-1",
        media: CallMediaType = CallMediaType.VIDEO,
        context: CallContextRef? = null,
    ) = CreateCallRequest(requestId, callee, media, context)

    private fun audioOnlyPolicy(now: Long) = CallPolicy(
        policyId = "call-audio-only",
        allowedAudio = true,
        allowedVideo = false,
        canInitiate = true,
        canReceive = true,
        effectiveFromEpochMillis = now,
    )

    private inline fun <reified E : ContractError> assertFailure(result: Result<*>) {
        assertTrue("Expected ${E::class.simpleName}, got $result", result.exceptionOrNull() is E)
    }
}
