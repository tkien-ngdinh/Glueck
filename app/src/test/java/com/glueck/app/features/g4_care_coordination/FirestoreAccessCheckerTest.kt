package com.glueck.app.features.g4_care_coordination

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangeReason
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.AccessGrantRemoteSource
import com.glueck.app.features.g4_care_coordination.data.CallPolicyRecord
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FirestoreAccessChecker
import com.glueck.app.features.g4_care_coordination.di.G4DiModule
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.inject.Provider

/**
 * Unit tests for [FirestoreAccessChecker] and [G4DiModule.provideAccessChecker] (#54):
 * - UID verification & fail-closed mismatch handling
 * - Server-time TTL evaluation & automatic multi-collector EXPIRED emission
 * - Partial scope revocation, full grant revocation, and CallPolicy revocation events
 * - Strict decoupling of CallPolicy and HOUSEHOLD_INVENTORY from medical profiles
 * - Lazy DataSourceMode DI binding (FAKE vs EMULATOR/FIREBASE)
 */
class FirestoreAccessCheckerTest {

    private var serverNow = BASE_SERVER_NOW
    private var authenticatedUid: String? = null
    private lateinit var remote: InMemoryFirestoreRemoteSource
    private lateinit var checker: FirestoreAccessChecker

    @Before
    fun setUp() {
        serverNow = BASE_SERVER_NOW
        authenticatedUid = null
        remote = InMemoryFirestoreRemoteSource()
        checker = FirestoreAccessChecker(
            remoteSource = remote,
            serverClock = { serverNow },
            authenticatedUidProvider = { authenticatedUid },
        )
    }

    @Test
    fun `valid grant succeeds with isSimulated false and rejects UID mismatch or unauthenticated`() = runTest {
        remote.putGrant(activeProfileGrant(grantee = "uid-care", scopes = mapOf(CareScope.MEDICATION to setOf(CareAction.READ))))

        // Blank actor -> Unauthenticated
        assertTrue(
            checker.checkAccess("", "profile-1", CareScope.MEDICATION, CareAction.READ)
                .exceptionOrNull() is ContractError.Unauthenticated,
        )

        // Authenticated UID mismatch -> Forbidden
        authenticatedUid = "uid-other"
        assertTrue(
            checker.checkAccess("uid-care", "profile-1", CareScope.MEDICATION, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )

        // Matching UID -> Success with isSimulated = false
        authenticatedUid = "uid-care"
        val decision = checker.checkAccess("uid-care", "profile-1", CareScope.MEDICATION, CareAction.READ).getOrThrow()
        assertFalse(decision.isSimulated)
        assertEquals(CareRole.FAMILY_CAREGIVER, decision.role)
        assertEquals(1, checker.listVisibleProfiles("uid-care", CareScope.MEDICATION).getOrThrow().size)
    }

    @Test
    fun `server-time TTL expires both profile grants and CallPolicy without trusting stale state`() = runTest {
        val expiresAt = BASE_SERVER_NOW + ONE_HOUR_MILLIS
        remote.putGrant(activeProfileGrant(grantee = "uid-helper", expiresAt = expiresAt, engagementId = "eng-1"))
        remote.putPolicy(
            CallPolicyRecord(
                callerAccountId = "uid-helper",
                calleeAccountId = "uid-owner",
                profileId = "profile-1",
                policy = CallPolicy(
                    policyId = "pol-1",
                    allowedAudio = true,
                    allowedVideo = true,
                    canInitiate = true,
                    canReceive = true,
                    effectiveFromEpochMillis = BASE_SERVER_NOW - 1_000L,
                    expiresAtEpochMillis = expiresAt,
                    engagementId = "eng-1",
                ),
                updatedAtEpochMillis = BASE_SERVER_NOW,
            ),
        )

        // Active before expiry
        assertTrue(checker.checkAccess("uid-helper", "profile-1", CareScope.PROFILE_CORE, CareAction.READ, "eng-1").isSuccess)
        assertTrue(checker.canCall("uid-helper", "uid-owner", CallContextRef(engagementId = "eng-1")).isSuccess)

        // At exact expiry boundary (server time) -> Expired
        val atExpiry = expiresAt
        assertTrue(
            checker.checkAccess("uid-helper", "profile-1", CareScope.PROFILE_CORE, CareAction.READ, "eng-1", atExpiry)
                .exceptionOrNull() is ContractError.Expired,
        )
        assertTrue(
            checker.canCall("uid-helper", "uid-owner", CallContextRef(engagementId = "eng-1"), atExpiry)
                .exceptionOrNull() is ContractError.Expired,
        )
        assertTrue(checker.listVisibleProfiles("uid-helper", serverNowEpochMillis = atExpiry).getOrThrow().isEmpty())
    }

    @Test
    fun `CallPolicy and HOUSEHOLD_INVENTORY remain strictly decoupled from profile and medication access`() = runTest {
        remote.putPolicy(
            CallPolicyRecord(
                callerAccountId = "uid-call-only",
                calleeAccountId = "uid-owner",
                profileId = "profile-1",
                policy = CallPolicy("pol-only", true, false, true, true, BASE_SERVER_NOW - 1_000L),
                updatedAtEpochMillis = BASE_SERVER_NOW,
            ),
        )
        remote.putGrant(
            activeProfileGrant(
                profileId = "household-1",
                grantee = "uid-stock-only",
                scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ)),
            ),
        )

        // Call-only user can call, cannot read profile or medication
        val callDecision = checker.canCall("uid-call-only", "uid-owner").getOrThrow()
        assertFalse(callDecision.isSimulated)
        assertTrue(
            checker.checkAccess("uid-call-only", "profile-1", CareScope.PROFILE_CORE, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )

        // Inventory-only user can read household inventory, cannot read profile or call
        assertTrue(checker.checkAccess("uid-stock-only", "household-1", CareScope.HOUSEHOLD_INVENTORY, CareAction.READ).isSuccess)
        assertTrue(
            checker.checkAccess("uid-stock-only", "profile-1", CareScope.MEDICATION, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )
        assertTrue(checker.canCall("uid-stock-only", "uid-owner").exceptionOrNull() is ContractError.Forbidden)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `observeAccessChanged emits partial scope revoke, full revoke, call policy revoke, and automatic TTL EXPIRED to multiple collectors`() = runTest {
        val virtualClock = { BASE_SERVER_NOW + testScheduler.currentTime }
        val timedChecker = FirestoreAccessChecker(remote, virtualClock) { null }

        val initialGrant = activeProfileGrant(
            grantee = "uid-care",
            scopes = mapOf(
                CareScope.PROFILE_CORE to setOf(CareAction.READ),
                CareScope.MEDICATION to setOf(CareAction.READ),
            ),
            expiresAt = BASE_SERVER_NOW + ONE_HOUR_MILLIS,
        )
        val initialPolicy = CallPolicyRecord(
            callerAccountId = "uid-care",
            calleeAccountId = "uid-owner",
            profileId = "profile-1",
            policy = CallPolicy("pol-care", true, true, true, true, BASE_SERVER_NOW - 1_000L),
            updatedAtEpochMillis = BASE_SERVER_NOW,
        )
        remote.putGrant(initialGrant)
        remote.putPolicy(initialPolicy)

        val collector1 = mutableListOf<AccessChangedEvent>()
        val collector2 = mutableListOf<AccessChangedEvent>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            timedChecker.observeAccessChanged("uid-care").collect { collector1.add(it) }
        }
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            timedChecker.observeAccessChanged("uid-care").collect { collector2.add(it) }
        }
        runCurrent()

        // 1. Partial scope revocation (remove MEDICATION)
        val afterPartial = initialGrant.copy(
            scopes = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ)),
            revision = 2L,
        )
        remote.putGrant(afterPartial)
        runCurrent()
        assertEquals(AccessChangeReason.PARTIAL_SCOPE_REVOKED, collector1.last().reason)
        assertEquals(setOf(CareScope.MEDICATION), collector1.last().revokedScopes)

        // 2. CallPolicy revocation
        remote.putPolicy(initialPolicy.copy(policy = initialPolicy.policy.copy(isRevoked = true)))
        runCurrent()
        assertEquals(AccessChangeReason.CALL_POLICY_REVOKED, collector1.last().reason)
        assertTrue(collector1.last().callPolicyRevoked)

        // 3. Automatic TTL expiry reaches BOTH collectors independently
        advanceTimeBy(ONE_HOUR_MILLIS)
        runCurrent()
        assertEquals(AccessChangeReason.EXPIRED, collector1.last().reason)
        assertEquals(AccessChangeReason.EXPIRED, collector2.last().reason)

        // 4. Full revocation
        remote.putGrant(afterPartial.copy(status = GrantStatus.REVOKED, scopes = emptyMap(), revision = 3L))
        runCurrent()
        assertEquals(AccessChangeReason.FULL_GRANT_REVOKED, collector1.last().reason)
    }

    @Test
    fun `G4DiModule binds FakeAccessChecker in FAKE mode and FirestoreAccessChecker in EMULATOR or FIREBASE mode`() {
        val fake = FakeAccessChecker(clock = { BASE_SERVER_NOW }, seedDefaults = false)
        val failFirestore = Provider<FirestoreAccessChecker> { error("Must not instantiate Firestore in FAKE") }
        val failFake = Provider<FakeAccessChecker> { error("Must not instantiate Fake in real modes") }

        assertSame(fake, G4DiModule.provideAccessChecker(DataSourceMode.FAKE, Provider { fake }, failFirestore))
        assertSame(checker, G4DiModule.provideAccessChecker(DataSourceMode.EMULATOR, failFake, Provider { checker }))
        assertSame(checker, G4DiModule.provideAccessChecker(DataSourceMode.FIREBASE, failFake, Provider { checker }))
    }

    private fun activeProfileGrant(
        profileId: String = "profile-1",
        grantee: String,
        scopes: Map<CareScope, Set<CareAction>> = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ)),
        expiresAt: Long? = null,
        engagementId: String? = null,
    ) = ProfileGrant(
        grantId = "${profileId}__${grantee}",
        profileId = profileId,
        ownerAccountId = "uid-owner",
        granteeAccountId = grantee,
        role = CareRole.FAMILY_CAREGIVER,
        purpose = "Test grant",
        scopes = scopes,
        engagementId = engagementId,
        status = GrantStatus.ACTIVE,
        effectiveFromEpochMillis = BASE_SERVER_NOW - 1_000L,
        expiresAtEpochMillis = expiresAt,
        revision = 1L,
        updatedAtEpochMillis = BASE_SERVER_NOW,
    )

    private class InMemoryFirestoreRemoteSource : AccessGrantRemoteSource {
        private val grants = MutableStateFlow(emptyList<ProfileGrant>())
        private val policies = MutableStateFlow(emptyList<CallPolicyRecord>())

        fun putGrant(grant: ProfileGrant) {
            grants.value = grants.value.filterNot { it.grantId == grant.grantId } + grant
        }

        fun putPolicy(record: CallPolicyRecord) {
            policies.value = policies.value.filterNot { it.policy.policyId == record.policy.policyId } + record
        }

        override suspend fun getGrant(profileId: String, granteeAccountId: String): Result<ProfileGrant?> {
            val docId = "${profileId}__${granteeAccountId}"
            return Result.success(grants.value.firstOrNull { it.grantId == docId })
        }

        override suspend fun listActiveGrants(granteeAccountId: String): Result<List<ProfileGrant>> =
            Result.success(
                grants.value.filter {
                    it.granteeAccountId == granteeAccountId && it.status == GrantStatus.ACTIVE
                },
            )

        override suspend fun findCallPolicies(
            callerAccountId: String,
            calleeAccountId: String,
        ): Result<List<CallPolicyRecord>> =
            Result.success(
                policies.value.filter {
                    it.callerAccountId == callerAccountId && it.calleeAccountId == calleeAccountId
                },
            )

        override fun observeGrantsForActor(actorId: String): Flow<List<ProfileGrant>> =
            grants.map { list -> list.filter { it.granteeAccountId == actorId } }

        override fun observeCallPoliciesForActor(actorId: String): Flow<List<CallPolicyRecord>> =
            policies.map { list ->
                list.filter { it.callerAccountId == actorId || it.calleeAccountId == actorId }
            }
    }

    companion object {
        private const val BASE_SERVER_NOW = 1_765_000_000_000L
        private const val ONE_HOUR_MILLIS = 3_600_000L
    }
}
