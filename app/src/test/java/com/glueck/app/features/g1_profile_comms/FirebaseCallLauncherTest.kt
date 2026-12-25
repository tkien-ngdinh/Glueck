package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateCallRequest
import com.glueck.app.features.g1_profile_comms.data.FirebaseCallLauncher
import com.glueck.app.features.g1_profile_comms.data.NoopCallMedia
import com.glueck.app.features.g1_profile_comms.data.parseCallSummary
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseCallLauncherTest {
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)

    private fun call(status: CallStatus = CallStatus.RINGING, reason: CallEndReason? = null) = CallSessionSummary(
        callId = "c1", callerAccountId = "a", calleeAccountId = "b", mediaType = CallMediaType.AUDIO,
        context = null, status = status, endReason = reason, createdAtEpochMillis = 1,
        connectedAtEpochMillis = null, endedAtEpochMillis = null, revision = 1,
    )

    private fun request() = CreateCallRequest("r1", "b", CallMediaType.AUDIO)

    @Test
    fun signedOutNeverReachesTheServer() = runTest {
        val remote = FakeCallRemote(call())
        val calls = FirebaseCallLauncher(auth, remote, NoopCallMedia, cleanup)
        assertTrue(calls.createCall(request()).exceptionOrNull() is ContractError.Unauthenticated)
        assertTrue(calls.observeCallState("c1").runCatching { toList() }.exceptionOrNull() is ContractError.Unauthenticated)
        assertTrue(remote.asked.isEmpty())
    }

    @Test
    fun serverAnswersPassThroughAndFailuresBecomeResults() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val remote = FakeCallRemote(call())
        val calls = FirebaseCallLauncher(auth, remote, NoopCallMedia, cleanup)
        assertEquals(CallStatus.RINGING, calls.createCall(request()).getOrThrow().status)
        assertEquals(listOf("create:r1"), remote.asked)
        // Rejecting has its own route: `/calls/end` would hang up a call accepted elsewhere.
        calls.rejectCall("c1").getOrThrow()
        assertEquals("reject:c1", remote.asked.last())

        remote.failure = ContractError.Busy()
        assertTrue(calls.createCall(request()).exceptionOrNull() is ContractError.Busy)
        remote.failure = RuntimeException("socket closed")
        assertTrue(calls.endCall("c1").exceptionOrNull() is ContractError.Network)
    }

    @Test
    fun signOutEndsTheRunningCallAndBlocksNewOnes() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val remote = FakeCallRemote(call())
        val calls = FirebaseCallLauncher(auth, remote, NoopCallMedia, cleanup)
        calls.createCall(request()).getOrThrow()
        auth.signOut()
        assertTrue("end:c1" in remote.asked)
        assertTrue(calls.createCall(request()).exceptionOrNull() is ContractError.Unauthenticated)
    }

    @Test
    fun parsesAServerSnapshot() {
        val parsed = parseCallSummary(
            mapOf(
                "callId" to "c1", "callerAccountId" to "a", "calleeAccountId" to "b", "mediaType" to "VIDEO",
                "context" to mapOf("channelId" to "ch"), "status" to "ENDED", "endReason" to "PERMISSION_REVOKED",
                "createdAtEpochMillis" to 10L, "connectedAtEpochMillis" to 20L, "endedAtEpochMillis" to 50,
                "revision" to 4L, "roomName" to "call-c1",
            ),
        )!!
        assertEquals(CallMediaType.VIDEO, parsed.mediaType)
        assertEquals("ch", parsed.context?.channelId)
        assertEquals(CallEndReason.PERMISSION_REVOKED, parsed.endReason)
        assertEquals(30L, parsed.durationMillis)
        assertEquals(false, parsed.isSimulated)
    }

    @Test
    fun refusesMalformedSnapshots() {
        assertNull(parseCallSummary(emptyMap<String, Any>()))
        assertNull(parseCallSummary(mapOf("callId" to "c1", "status" to "NOPE", "mediaType" to "AUDIO")))
    }
}
