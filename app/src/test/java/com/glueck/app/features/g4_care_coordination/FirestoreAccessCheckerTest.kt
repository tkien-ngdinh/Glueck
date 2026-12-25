package com.glueck.app.features.g4_care_coordination

import com.glueck.app.features.g4_care_coordination.data.FirebasePushEventRouter
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.AuthRepository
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
import com.glueck.app.features.g4_care_coordination.data.AuthenticatedSessionProvider
import com.glueck.app.features.g4_care_coordination.data.CallPolicyRecord
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FirestoreAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FirestoreServerTimeProvider
import com.glueck.app.features.g4_care_coordination.data.GrantTargetType
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
import com.glueck.app.features.g4_care_coordination.di.G4DiModule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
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
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Provider

class FirestoreAccessCheckerTest {

    private var serverNow: Long? = BASE_SERVER_NOW
    private lateinit var sessionProvider: FakeSessionProvider
    private lateinit var remote: InMemoryFirestoreRemoteSource
    private lateinit var checker: FirestoreAccessChecker

    @Before
    fun setUp() {
        serverNow = BASE_SERVER_NOW
        sessionProvider = FakeSessionProvider(initialUid = null)
        remote = InMemoryFirestoreRemoteSource()
        checker = FirestoreAccessChecker(
            remoteSource = remote,
            serverTimeProvider = ServerTimeProvider { serverNow },
            sessionProvider = sessionProvider,
        )
    }

    @Test
    fun `valid grant succeeds with isSimulated false and fails closed on null or mismatched UID`() = runTest {
        remote.putGrant(
            activeGrant(
                targetType = GrantTargetType.PROFILE,
                grantee = "uid-care",
                scopes = mapOf(CareScope.MEDICATION to setOf(CareAction.READ)),
            ),
        )

        // Blank actor -> Unauthenticated
        assertTrue(
            checker.checkAccess("", "profile-1", CareScope.MEDICATION, CareAction.READ)
                .exceptionOrNull() is ContractError.Unauthenticated,
        )

        // Null authenticated session -> Unauthenticated (fail-closed)
        sessionProvider.setUid(null)
        assertTrue(
            checker.checkAccess("uid-care", "profile-1", CareScope.MEDICATION, CareAction.READ)
                .exceptionOrNull() is ContractError.Unauthenticated,
        )

        // Authenticated UID mismatch -> Forbidden
        sessionProvider.setUid("uid-other")
        assertTrue(
            checker.checkAccess("uid-care", "profile-1", CareScope.MEDICATION, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )

        // Matching UID -> Success with isSimulated = false
        sessionProvider.setUid("uid-care")
        val decision = checker.checkAccess("uid-care", "profile-1", CareScope.MEDICATION, CareAction.READ).getOrThrow()
        assertFalse(decision.isSimulated)
        assertEquals(CareRole.FAMILY_CAREGIVER, decision.role)
        assertEquals(1, checker.listVisibleProfiles("uid-care", CareScope.MEDICATION).getOrThrow().size)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `session change mid-await rejects access fail-closed`() = runTest {
        sessionProvider.setUid("uid-A")
        remote.putGrant(
            activeGrant(
                targetType = GrantTargetType.PROFILE,
                profileId = "profile-1",
                grantee = "uid-A",
                scopes = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ)),
            ),
        )
        val gate = CompletableDeferred<Unit>()
        remote.getGrantGate = gate

        val pending = async {
            checker.checkAccess("uid-A", "profile-1", CareScope.PROFILE_CORE, CareAction.READ)
        }
        runCurrent()

        // Account switches while Firestore read is in flight
        sessionProvider.setUid("uid-B")
        gate.complete(Unit)

        val result = pending.await()
        assertTrue(result.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `profile grant and household grant with colliding target ID remain strictly isolated`() = runTest {
        sessionProvider.setUid("uid-A")
        // User A holds a valid PROFILE grant on ID "H"
        remote.putGrant(
            activeGrant(
                targetType = GrantTargetType.PROFILE,
                profileId = "H",
                grantee = "uid-A",
                scopes = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ)),
            ),
        )

        // Allowed on PROFILE namespace
        assertTrue(checker.checkAccess("uid-A", "H", CareScope.PROFILE_CORE, CareAction.READ).isSuccess)
        // Denied on HOUSEHOLD namespace even though target ID "H" matches
        assertTrue(
            checker.checkAccess("uid-A", "H", CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )
        assertTrue(
            checker.checkAccess("uid-A", "H", CareScope.SHARED_ASSETS, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )
    }

    @Test
    fun `server time provider ignores rolled-back device clock and fails closed when probe fails`() = runTest {
        sessionProvider.setUid("uid-helper")
        val deviceNow = System.currentTimeMillis()
        // Device clock thinks grant & CallPolicy are still valid for 24h
        val expiresAt = deviceNow + 24 * ONE_HOUR_MILLIS
        remote.putGrant(
            activeGrant(
                targetType = GrantTargetType.PROFILE,
                grantee = "uid-helper",
                expiresAt = expiresAt,
                engagementId = "eng-1",
            ),
        )
        remote.putPolicy(
            CallPolicyRecord(
                callerAccountId = "uid-helper",
                calleeAccountId = "uid-owner",
                profileId = "profile-1",
                policy = CallPolicy(
                    policyId = "pol-clock",
                    allowedAudio = true,
                    allowedVideo = true,
                    canInitiate = true,
                    canReceive = true,
                    effectiveFromEpochMillis = deviceNow - ONE_HOUR_MILLIS,
                    expiresAtEpochMillis = expiresAt,
                    engagementId = "eng-1",
                ),
                updatedAtEpochMillis = deviceNow,
            ),
        )

        // Server is already 1h past expiry while device clock lags behind by 25h
        var monotonicMs = 10_000L
        var probeResult: Long? = expiresAt + ONE_HOUR_MILLIS
        val serverTimeProvider = FirestoreServerTimeProvider(
            probeServerTime = { probeResult },
            elapsedRealtimeProvider = { monotonicMs },
            maxAnchorAgeMs = 60_000L,
        )
        val prodChecker = FirestoreAccessChecker(
            remoteSource = remote,
            serverTimeProvider = serverTimeProvider,
            sessionProvider = sessionProvider,
        )

        // No serverNowEpochMillis override -> must expire by server probe for both checkAccess & canCall
        assertTrue(
            prodChecker.checkAccess("uid-helper", "profile-1", CareScope.PROFILE_CORE, CareAction.READ, "eng-1")
                .exceptionOrNull() is ContractError.Expired,
        )
        assertTrue(
            prodChecker.canCall("uid-helper", "uid-owner", CallContextRef(engagementId = "eng-1"))
                .exceptionOrNull() is ContractError.Expired,
        )

        // Advance past anchor TTL and simulate server probe failure -> fail closed (Network error)
        monotonicMs += 120_000L
        probeResult = null
        assertTrue(
            prodChecker.checkAccess("uid-helper", "profile-1", CareScope.PROFILE_CORE, CareAction.READ, "eng-1")
                .exceptionOrNull() is ContractError.Network,
        )
        assertTrue(
            prodChecker.canCall("uid-helper", "uid-owner", CallContextRef(engagementId = "eng-1"))
                .exceptionOrNull() is ContractError.Network,
        )
    }

    @Test
    fun `server-time TTL expires both profile grants and CallPolicy without trusting stale state`() = runTest {
        sessionProvider.setUid("uid-helper")
        val expiresAt = BASE_SERVER_NOW + ONE_HOUR_MILLIS
        remote.putGrant(
            activeGrant(
                targetType = GrantTargetType.PROFILE,
                grantee = "uid-helper",
                expiresAt = expiresAt,
                engagementId = "eng-1",
            ),
        )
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

        assertTrue(checker.checkAccess("uid-helper", "profile-1", CareScope.PROFILE_CORE, CareAction.READ, "eng-1").isSuccess)
        assertTrue(checker.canCall("uid-helper", "uid-owner", CallContextRef(engagementId = "eng-1")).isSuccess)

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
            activeGrant(
                targetType = GrantTargetType.HOUSEHOLD,
                profileId = "household-1",
                grantee = "uid-stock-only",
                scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ)),
            ),
        )

        sessionProvider.setUid("uid-call-only")
        val callDecision = checker.canCall("uid-call-only", "uid-owner").getOrThrow()
        assertFalse(callDecision.isSimulated)
        assertTrue(
            checker.checkAccess("uid-call-only", "profile-1", CareScope.PROFILE_CORE, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )

        sessionProvider.setUid("uid-stock-only")
        assertTrue(checker.checkAccess("uid-stock-only", "household-1", CareScope.HOUSEHOLD_INVENTORY, CareAction.READ).isSuccess)
        assertTrue(
            checker.checkAccess("uid-stock-only", "profile-1", CareScope.MEDICATION, CareAction.READ)
                .exceptionOrNull() is ContractError.Forbidden,
        )
        assertTrue(checker.canCall("uid-stock-only", "uid-owner").exceptionOrNull() is ContractError.Forbidden)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `observeAccessChanged emits partial revoke, full revoke, policy revoke, and automatic TTL EXPIRED to multiple collectors`() = runTest {
        sessionProvider.setUid("uid-care")
        val timedChecker = FirestoreAccessChecker(
            remoteSource = remote,
            serverTimeProvider = ServerTimeProvider { BASE_SERVER_NOW + testScheduler.currentTime },
            sessionProvider = sessionProvider,
        )

        val initialGrant = activeGrant(
            targetType = GrantTargetType.PROFILE,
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

        // 1. Partial scope revocation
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

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `observeAccessChanged tears down all listeners and emits revocation on logout or listener permission error`() = runTest {
        sessionProvider.setUid("uid-care")
        remote.putGrant(activeGrant(targetType = GrantTargetType.PROFILE, grantee = "uid-care"))

        // Case A: Snapshot listener emits PERMISSION_DENIED (mapped to ContractError.Forbidden)
        val eventsA = mutableListOf<AccessChangedEvent>()
        var errorA: Throwable? = null
        val jobA = launch(start = CoroutineStart.UNDISPATCHED) {
            checker.observeAccessChanged("uid-care")
                .catch { errorA = it }
                .collect { eventsA.add(it) }
        }
        runCurrent()
        assertEquals(2, remote.activeListenerCount.get())

        remote.failGrantListeners(ContractError.Forbidden("Permission denied by Firestore Rules"))
        runCurrent()
        jobA.join()

        assertTrue(errorA is ContractError.Forbidden)
        assertEquals(AccessChangeReason.FULL_GRANT_REVOKED, eventsA.last().reason)
        assertEquals(0, remote.activeListenerCount.get())

        // Case B: User signs out while observing -> listeners removed & revocation emitted
        val eventsB = mutableListOf<AccessChangedEvent>()
        var errorB: Throwable? = null
        val jobB = launch(start = CoroutineStart.UNDISPATCHED) {
            checker.observeAccessChanged("uid-care")
                .catch { errorB = it }
                .collect { eventsB.add(it) }
        }
        runCurrent()
        assertEquals(2, remote.activeListenerCount.get())

        sessionProvider.setUid(null)
        runCurrent()
        jobB.join()

        assertTrue(errorB is ContractError.Unauthenticated)
        assertEquals(AccessChangeReason.FULL_GRANT_REVOKED, eventsB.last().reason)
        assertEquals(0, remote.activeListenerCount.get())

        // Case C: Transient network error closes flow & cleans up listeners WITHOUT emitting false revocation
        sessionProvider.setUid("uid-care")
        val eventsC = mutableListOf<AccessChangedEvent>()
        var errorC: Throwable? = null
        val jobC = launch(start = CoroutineStart.UNDISPATCHED) {
            checker.observeAccessChanged("uid-care")
                .catch { errorC = it }
                .collect { eventsC.add(it) }
        }
        runCurrent()
        assertEquals(2, remote.activeListenerCount.get())

        remote.failGrantListeners(ContractError.Network("Temporary network outage"))
        runCurrent()
        jobC.join()

        assertTrue(errorC is ContractError.Network)
        assertTrue(eventsC.isEmpty())
        assertEquals(0, remote.activeListenerCount.get())

        // Case D: Switching to another account revokes access & tears down old listeners
        sessionProvider.setUid("uid-care")
        val eventsD = mutableListOf<AccessChangedEvent>()
        var errorD: Throwable? = null
        val jobD = launch(start = CoroutineStart.UNDISPATCHED) {
            checker.observeAccessChanged("uid-care")
                .catch { errorD = it }
                .collect { eventsD.add(it) }
        }
        runCurrent()
        assertEquals(2, remote.activeListenerCount.get())

        sessionProvider.setUid("uid-other")
        runCurrent()
        jobD.join()

        assertTrue(errorD is ContractError.Forbidden)
        assertEquals(AccessChangeReason.FULL_GRANT_REVOKED, eventsD.last().reason)
        assertEquals(0, remote.activeListenerCount.get())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `renewing CallPolicy with same policyId emits EXPIRED again at new expiry time`() = runTest {
        sessionProvider.setUid("uid-care")
        val timedChecker = FirestoreAccessChecker(
            remoteSource = remote,
            serverTimeProvider = ServerTimeProvider { BASE_SERVER_NOW + testScheduler.currentTime },
            sessionProvider = sessionProvider,
        )

        val t1 = BASE_SERVER_NOW + ONE_HOUR_MILLIS
        val t2 = BASE_SERVER_NOW + 3 * ONE_HOUR_MILLIS
        val policyV1 = CallPolicyRecord(
            callerAccountId = "uid-care",
            calleeAccountId = "uid-owner",
            profileId = "profile-1",
            policy = CallPolicy(
                policyId = "pol-renew",
                allowedAudio = true,
                allowedVideo = true,
                canInitiate = true,
                canReceive = true,
                effectiveFromEpochMillis = BASE_SERVER_NOW - 1_000L,
                expiresAtEpochMillis = t1,
            ),
            updatedAtEpochMillis = BASE_SERVER_NOW,
        )
        remote.putPolicy(policyV1)

        val events = mutableListOf<AccessChangedEvent>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            timedChecker.observeAccessChanged("uid-care").collect { events.add(it) }
        }
        runCurrent()

        // 1st expiry at T1
        advanceTimeBy(ONE_HOUR_MILLIS)
        runCurrent()
        assertEquals(1, events.count { it.grantId == "pol-renew" && it.reason == AccessChangeReason.EXPIRED })

        // Renew SAME policyId with new expiresAt = T2
        remote.putPolicy(
            policyV1.copy(
                policy = policyV1.policy.copy(expiresAtEpochMillis = t2),
                updatedAtEpochMillis = t1 + 5_000L,
            ),
        )
        runCurrent()

        // 2nd expiry at T2
        advanceTimeBy(2 * ONE_HOUR_MILLIS)
        runCurrent()
        assertEquals(2, events.count { it.grantId == "pol-renew" && it.reason == AccessChangeReason.EXPIRED })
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

    private fun activeGrant(
        targetType: GrantTargetType,
        profileId: String = "profile-1",
        grantee: String,
        scopes: Map<CareScope, Set<CareAction>> = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ)),
        expiresAt: Long? = null,
        engagementId: String? = null,
    ) = ProfileGrant(
        grantId = GrantTargetType.buildGrantDocId(targetType, profileId, grantee),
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

    @Test
    fun `incoming call push opens S11 on the callee's session`() = runTest {
        remote.putPolicy(
            CallPolicyRecord(
                callerAccountId = "uid-a",
                calleeAccountId = "uid-b",
                profileId = "profile-1",
                policy = CallPolicy(
                    policyId = "policy-ab", allowedAudio = true, allowedVideo = true, canInitiate = true,
                    canReceive = true, effectiveFromEpochMillis = BASE_SERVER_NOW - 1_000L,
                ),
                updatedAtEpochMillis = BASE_SERVER_NOW,
            ),
        )
        sessionProvider.setUid("uid-b")
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val session = object : AuthRepository by auth {
            override val currentSession = MutableStateFlow(UserSession(uid = "uid-b", displayName = "B", email = "b@example.invalid", isSignedIn = true))
        }
        val router = FirebasePushEventRouter(session, checker, ServerTimeProvider { serverNow })
        val push = mapOf(
            "eventId" to "call-incoming-c1", "eventType" to "CALL_INCOMING", "targetRouteId" to "c1",
            "genericTitleKey" to "push_title_call_incoming", "occurredAtEpochMillis" to "$BASE_SERVER_NOW",
            "senderAccountId" to "uid-a", "recipientAccountId" to "uid-b",
        )

        assertEquals(
            GlueckScreen.S11TwoWayCall.createRoute("c1"),
            router.routeRawData(push).getOrThrow().deepLinkRoute,
        )
        // canCall stays a caller-side question, and only the caller -> callee direction is granted.
        assertTrue(checker.canCall("uid-a", "uid-b").exceptionOrNull() is ContractError.Forbidden)
        assertTrue(checker.canReceiveCall("uid-b", "uid-a").exceptionOrNull() is ContractError.Forbidden)
        assertTrue(router.routeRawData(push + ("senderAccountId" to "uid-x")).isFailure)
    }

    private class FakeSessionProvider(initialUid: String?) : AuthenticatedSessionProvider {
        private val uidFlow = MutableStateFlow(initialUid)

        fun setUid(uid: String?) {
            uidFlow.value = uid
        }

        override fun currentUid(): String? = uidFlow.value

        override fun observeCurrentUid(): Flow<String?> = uidFlow
    }

    private class InMemoryFirestoreRemoteSource : AccessGrantRemoteSource {
        private val grants = MutableStateFlow(emptyList<ProfileGrant>())
        private val policies = MutableStateFlow(emptyList<CallPolicyRecord>())
        private val grantListenerErrors = MutableSharedFlow<ContractError>(extraBufferCapacity = 8)
        val activeListenerCount = AtomicInteger(0)
        var getGrantGate: CompletableDeferred<Unit>? = null

        fun putGrant(grant: ProfileGrant) {
            grants.value = grants.value.filterNot { it.grantId == grant.grantId } + grant
        }

        fun putPolicy(record: CallPolicyRecord) {
            policies.value = policies.value.filterNot { it.policy.policyId == record.policy.policyId } + record
        }

        fun failGrantListeners(error: ContractError) {
            grantListenerErrors.tryEmit(error)
        }

        override suspend fun getGrant(
            targetType: GrantTargetType,
            profileId: String,
            granteeAccountId: String,
        ): Result<ProfileGrant?> {
            getGrantGate?.await()
            val docId = GrantTargetType.buildGrantDocId(targetType, profileId, granteeAccountId)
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

        override fun observeGrantsForActor(actorId: String): Flow<List<ProfileGrant>> = callbackFlow {
            activeListenerCount.incrementAndGet()
            val dataJob = launch {
                grants.collect { list ->
                    trySend(list.filter { it.granteeAccountId == actorId })
                }
            }
            val errJob = launch {
                grantListenerErrors.collect { err ->
                    close(err)
                }
            }
            awaitClose {
                dataJob.cancel()
                errJob.cancel()
                activeListenerCount.decrementAndGet()
            }
        }

        override fun observeCallPoliciesForActor(actorId: String): Flow<List<CallPolicyRecord>> = callbackFlow {
            activeListenerCount.incrementAndGet()
            val dataJob = launch {
                policies.collect { list ->
                    trySend(list.filter { it.callerAccountId == actorId || it.calleeAccountId == actorId })
                }
            }
            awaitClose {
                dataJob.cancel()
                activeListenerCount.decrementAndGet()
            }
        }
    }

    companion object {
        private const val BASE_SERVER_NOW = 1_765_000_000_000L
        private const val ONE_HOUR_MILLIS = 3_600_000L
    }
}
