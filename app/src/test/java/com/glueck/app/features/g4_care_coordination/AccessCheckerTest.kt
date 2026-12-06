package com.glueck.app.features.g4_care_coordination

import com.glueck.app.core.contracts.AccessChangeReason
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [FakeAccessChecker] covering all 5 [CareRole]s, scope/call decoupling,
 * server-time expiration, partial scope revocation, and engagement closure.
 */
class AccessCheckerTest {

    private var fakeServerNow = BASE_SERVER_NOW
    private lateinit var checker: FakeAccessChecker

    @Before
    fun setUp() {
        fakeServerNow = BASE_SERVER_NOW
        checker = FakeAccessChecker(clock = { fakeServerNow }, seedDefaults = true)
    }

    @Test
    fun `unauthenticated actor fails with ContractError Unauthenticated across all APIs`() = runTest {
        val accessResult = checker.checkAccess(
            actorId = "   ",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.PROFILE_CORE,
            action = CareAction.READ,
        )
        assertTrue(accessResult.exceptionOrNull() is ContractError.Unauthenticated)

        val visibleResult = checker.listVisibleProfiles(actorId = "")
        assertTrue(visibleResult.exceptionOrNull() is ContractError.Unauthenticated)

        val callResult = checker.canCall(
            callerAccountId = "",
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
        )
        assertTrue(callResult.exceptionOrNull() is ContractError.Unauthenticated)
    }

    @Test
    fun `owner has full access including manage grant`() = runTest {
        val result = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_OWNER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        )

        assertTrue(result.isSuccess)
        val decision = result.getOrThrow()
        assertEquals(CareRole.OWNER, decision.role)
        assertTrue(decision.isSimulated)
    }

    @Test
    fun `care recipient can confirm medication intake and view own grant but cannot manage grants`() = runTest {
        val confirmResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_CARE_RECIPIENT,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.MEDICATION,
            action = CareAction.CONFIRM_INTAKE,
        )
        assertTrue(confirmResult.isSuccess)
        assertEquals(CareRole.CARE_RECIPIENT, confirmResult.getOrThrow().role)

        val manageResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_CARE_RECIPIENT,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        )
        assertTrue(manageResult.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `family caregiver can read medication and write care tasks but is denied access management`() = runTest {
        val taskResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.WRITE,
        )
        assertTrue(taskResult.isSuccess)
        assertEquals(CareRole.FAMILY_CAREGIVER, taskResult.getOrThrow().role)

        val forbiddenManage = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        )
        assertTrue(forbiddenManage.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `view only role can read allowed scopes but cannot write or initiate call`() = runTest {
        val readResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_VIEW_ONLY,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.EMERGENCY_CARD,
            action = CareAction.READ,
        )
        assertTrue(readResult.isSuccess)
        assertEquals(CareRole.VIEW_ONLY, readResult.getOrThrow().role)

        val writeResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_VIEW_ONLY,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.MEDICATION,
            action = CareAction.WRITE,
        )
        assertTrue(writeResult.exceptionOrNull() is ContractError.Forbidden)

        // Health read scope does NOT imply call permission
        val callResult = checker.canCall(
            callerAccountId = FakeAccessChecker.ACTOR_VIEW_ONLY,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
        )
        assertTrue(callResult.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `call policy is decoupled from health data read scopes`() = runTest {
        val callOnlyActor = "uid-call-only-01"
        checker.upsertCallPolicy(
            callerAccountId = callOnlyActor,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
            policy = CallPolicy(
                policyId = "policy-call-only",
                allowedAudio = true,
                allowedVideo = false,
                canInitiate = true,
                canReceive = true,
                effectiveFromEpochMillis = BASE_SERVER_NOW - 1_000L,
            ),
        )

        val callResult = checker.canCall(
            callerAccountId = callOnlyActor,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
        )
        assertTrue(callResult.isSuccess)
        assertTrue(callResult.getOrThrow().allowedAudio)
        assertFalse(callResult.getOrThrow().allowedVideo)

        val healthReadResult = checker.checkAccess(
            actorId = callOnlyActor,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.PROFILE_CORE,
            action = CareAction.READ,
        )
        assertTrue(healthReadResult.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `household inventory scope does not grant health profile access`() = runTest {
        val inventoryResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_INVENTORY_MANAGER,
            profileId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            scope = CareScope.HOUSEHOLD_INVENTORY,
            action = CareAction.WRITE,
        )
        assertTrue(inventoryResult.isSuccess)

        val profileResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_INVENTORY_MANAGER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.PROFILE_CORE,
            action = CareAction.READ,
        )
        assertTrue(profileResult.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `external helper access expires based on server time for both data and calls`() = runTest {
        val activeBeforeExpiry = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.MEDICATION,
            action = CareAction.CONFIRM_INTAKE,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
        )
        assertTrue(activeBeforeExpiry.isSuccess)

        // Advance server time past 7-day helper expiry window
        val expiredTime = BASE_SERVER_NOW + 8L * ONE_DAY_MILLIS

        val expiredDataResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.MEDICATION,
            action = CareAction.CONFIRM_INTAKE,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            serverNowEpochMillis = expiredTime,
        )
        assertTrue(expiredDataResult.exceptionOrNull() is ContractError.Expired)

        val expiredCallResult = checker.canCall(
            callerAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
            context = CallContextRef(engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID),
            serverNowEpochMillis = expiredTime,
        )
        assertTrue(expiredCallResult.exceptionOrNull() is ContractError.Expired)

        val visibleAfterExpiry = checker.listVisibleProfiles(
            actorId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            serverNowEpochMillis = expiredTime,
        )
        assertTrue(visibleAfterExpiry.getOrThrow().isEmpty())
    }

    @Test
    fun `external helper with wrong engagementId is rejected with Forbidden`() = runTest {
        val result = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.WRITE,
            engagementId = "engagement-other-99",
        )
        assertTrue(result.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `grant not yet effective is rejected with Forbidden`() = runTest {
        val futureActor = "uid-future-helper"
        checker.upsertGrant(
            ProfileGrant(
                grantId = "grant-future-01",
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = futureActor,
                role = CareRole.EXTERNAL_HELPER,
                purpose = "Ca hỗ trợ tuần sau",
                scopes = mapOf(CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ)),
                engagementId = "engagement-future",
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = BASE_SERVER_NOW + ONE_DAY_MILLIS,
                expiresAtEpochMillis = BASE_SERVER_NOW + 3L * ONE_DAY_MILLIS,
                revision = 1L,
                updatedAtEpochMillis = BASE_SERVER_NOW,
            ),
        )

        val result = checker.checkAccess(
            actorId = futureActor,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.READ,
            engagementId = "engagement-future",
            serverNowEpochMillis = BASE_SERVER_NOW,
        )
        assertTrue(result.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `partial scope revocation blocks revoked scope keeps remaining scopes and emits event`() = runTest {
        val eventDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            checker.observeAccessChanged(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER).first()
        }
        runCurrent()

        checker.revokeScopes(
            grantId = FakeAccessChecker.GRANT_FAMILY,
            scopesToRevoke = setOf(CareScope.MEDICATION),
        )

        val event: AccessChangedEvent = eventDeferred.await()
        assertEquals(AccessChangeReason.PARTIAL_SCOPE_REVOKED, event.reason)
        assertEquals(setOf(CareScope.MEDICATION), event.revokedScopes)
        assertFalse(event.callPolicyRevoked)

        // Revoked scope is now forbidden
        val medResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.MEDICATION,
            action = CareAction.READ,
        )
        assertTrue(medResult.exceptionOrNull() is ContractError.Forbidden)

        // Unrevoked scope & CallPolicy remain active
        val emergencyResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.EMERGENCY_CARD,
            action = CareAction.READ,
        )
        assertTrue(emergencyResult.isSuccess)

        val callResult = checker.canCall(
            callerAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
        )
        assertTrue(callResult.isSuccess)
    }

    @Test
    fun `closing engagement revokes both data grant and call policy and emits event`() = runTest {
        val eventDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            checker.observeAccessChanged(FakeAccessChecker.ACTOR_EXTERNAL_HELPER).first()
        }
        runCurrent()

        checker.closeEngagement(FakeAccessChecker.DEFAULT_ENGAGEMENT_ID)

        val event = eventDeferred.await()
        assertEquals(AccessChangeReason.ENGAGEMENT_CLOSED, event.reason)
        assertTrue(event.callPolicyRevoked)

        val dataResult = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.READ,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
        )
        assertTrue(dataResult.exceptionOrNull() is ContractError.Forbidden)

        val callResult = checker.canCall(
            callerAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
            context = CallContextRef(engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID),
        )
        assertTrue(callResult.exceptionOrNull() is ContractError.Forbidden)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `observer automatically receives EXPIRED event when grant TTL elapses without manual revoke`() = runTest {
        val virtualClock = { BASE_SERVER_NOW + testScheduler.currentTime }
        val timedChecker = FakeAccessChecker(clock = virtualClock, seedDefaults = true)

        val eventDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            timedChecker.observeAccessChanged(FakeAccessChecker.ACTOR_EXTERNAL_HELPER).first()
        }
        runCurrent()

        // Advance virtual time to the 7-day expiry boundary (no manual revoke call)
        advanceTimeBy(7L * ONE_DAY_MILLIS)
        runCurrent()

        val event = eventDeferred.await()
        assertEquals(AccessChangeReason.EXPIRED, event.reason)
        assertEquals(FakeAccessChecker.GRANT_HELPER, event.grantId)
        assertTrue(event.callPolicyRevoked)
    }

    @Test
    fun `revoking call policy invalidates both directions and embedded grant policy while preserving health scopes`() = runTest {
        val familyEventDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            checker.observeAccessChanged(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER).first()
        }
        val ownerEventDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            checker.observeAccessChanged(FakeAccessChecker.ACTOR_OWNER).first()
        }
        runCurrent()

        checker.revokeCallPolicy(
            callerAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
        )

        assertEquals(AccessChangeReason.CALL_POLICY_REVOKED, familyEventDeferred.await().reason)
        assertEquals(AccessChangeReason.CALL_POLICY_REVOKED, ownerEventDeferred.await().reason)

        // Both directions must now be forbidden
        val forwardCall = checker.canCall(
            callerAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
        )
        val reverseCall = checker.canCall(
            callerAccountId = FakeAccessChecker.ACTOR_OWNER,
            calleeAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
        )
        assertTrue(forwardCall.exceptionOrNull() is ContractError.Forbidden)
        assertTrue(reverseCall.exceptionOrNull() is ContractError.Forbidden)

        // Health scopes on the grant remain unaffected
        val healthAccess = checker.checkAccess(
            actorId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.MEDICATION,
            action = CareAction.READ,
        )
        assertTrue(healthAccess.isSuccess)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `multiple concurrent collectors each receive exactly one EXPIRED event without duplicates`() = runTest {
        val virtualClock = { BASE_SERVER_NOW + testScheduler.currentTime }
        val timedChecker = FakeAccessChecker(clock = virtualClock, seedDefaults = true)

        val eventsCollector1 = mutableListOf<AccessChangedEvent>()
        val eventsCollector2 = mutableListOf<AccessChangedEvent>()

        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            timedChecker.observeAccessChanged(FakeAccessChecker.ACTOR_EXTERNAL_HELPER).collect {
                eventsCollector1.add(it)
            }
        }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            timedChecker.observeAccessChanged(FakeAccessChecker.ACTOR_EXTERNAL_HELPER).collect {
                eventsCollector2.add(it)
            }
        }
        runCurrent()

        advanceTimeBy(7L * ONE_DAY_MILLIS)
        runCurrent()

        assertEquals(1, eventsCollector1.size)
        assertEquals(1, eventsCollector2.size)

        for (event in listOf(eventsCollector1.single(), eventsCollector2.single())) {
            assertEquals(AccessChangeReason.EXPIRED, event.reason)
            assertEquals(FakeAccessChecker.GRANT_HELPER, event.grantId)
            assertEquals(FakeAccessChecker.DEFAULT_PROFILE_ID, event.profileId)
            assertTrue(event.callPolicyRevoked)
        }
    }

    companion object {
        private const val BASE_SERVER_NOW = 1_765_000_000_000L
        private const val ONE_DAY_MILLIS = 86_400_000L
    }
}