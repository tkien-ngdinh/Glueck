package com.glueck.app.features.g4_care_coordination

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.features.g4_care_coordination.data.AccessManagementStore
import com.glueck.app.features.g4_care_coordination.data.AccessManagementTransaction
import com.glueck.app.features.g4_care_coordination.data.CreateGrantRequest
import com.glueck.app.features.g4_care_coordination.data.FirestoreG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.GrantTargetType
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
import com.glueck.app.features.g4_care_coordination.data.TargetDocumentSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Regression unit tests for [FirestoreG4AccessManagementRepository] addressing #78 review findings:
 * - [P1 #1] Preserves existing profile/household documents (displayName, revision, extended fields)
 *   and rejects foreign-owned targets without overwriting.
 * - [P1 #2] Computes scope revocations transactionally from live server state; prevents stale UI
 *   from reactivating REVOKED/EXPIRED grants or restoring concurrently revoked scopes.
 */
class FirestoreG4AccessManagementRepositoryTest {

    private var serverNow: Long? = BASE_NOW
    private lateinit var auth: FakeAuthRepository
    private lateinit var store: InMemoryTransactionalStore
    private lateinit var repo: FirestoreG4AccessManagementRepository

    @Before
    fun setUp() {
        serverNow = BASE_NOW
        auth = FakeAuthRepository(SessionCleanupRegistry())
        store = InMemoryTransactionalStore { serverNow ?: BASE_NOW }
        repo = FirestoreG4AccessManagementRepository(
            store = store,
            authRepository = auth,
            serverTimeProvider = ServerTimeProvider { serverNow },
        )
    }

    @Test
    fun `existing profile with custom displayName, revision, and extra fields is never overwritten by ensureOwnerProfileExists or createGrant`() = runTest {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val originalProfile = linkedMapOf<String, Any?>(
            "ownerAccountId" to owner.uid,
            "displayName" to "Ông Nội (Hồ sơ thật)",
            "revision" to 7L,
            "bloodType" to "O+",
            "allergies" to listOf("Penicillin"),
            "updatedAt" to BASE_NOW - 10_000L,
        )
        store.seedTarget("profiles", "profile-self-001", originalProfile)

        // Opening S02/S09 calls ensureOwnerProfileExists
        assertTrue(repo.ensureOwnerProfileExists("profile-self-001").isSuccess)
        // Creating a grant also verifies target ownership
        val createResult = repo.createGrant(
            request = CreateGrantRequest(
                profileId = "profile-self-001",
                householdId = "household-demo-001",
                granteeAccountId = "uid-caregiver",
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "Hỗ trợ C09",
                ttlDays = 7,
                includeHealthRead = false,
                includeMedicationConfirm = false,
                includeCareTasksHandoff = true,
                includeInventoryScope = false,
                includeCallPolicy = false,
            ),
            nowEpochMillis = BASE_NOW,
        )
        assertTrue(createResult.isSuccess)

        // Profile document must remain 100% identical with zero writes performed on it
        assertEquals(0, store.targetWriteCount("profiles", "profile-self-001"))
        assertEquals(originalProfile, store.rawTarget("profiles", "profile-self-001"))
    }

    @Test
    fun `existing household with custom displayName, revision, and extra fields is preserved when granting inventory scope`() = runTest {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val originalHousehold = linkedMapOf<String, Any?>(
            "ownerAccountId" to owner.uid,
            "displayName" to "Tủ thuốc gia đình Q1",
            "revision" to 4L,
            "address" to "123 Nguyễn Trãi",
            "updatedAt" to BASE_NOW - 5_000L,
        )
        store.seedTarget("households", "household-demo-001", originalHousehold)

        val result = repo.createGrant(
            request = CreateGrantRequest(
                profileId = "profile-self-001",
                householdId = "household-demo-001",
                granteeAccountId = "uid-stock-helper",
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "Kiểm kho thuốc",
                ttlDays = 7,
                includeHealthRead = false,
                includeMedicationConfirm = false,
                includeCareTasksHandoff = false,
                includeInventoryScope = true,
                includeCallPolicy = false,
            ),
            nowEpochMillis = BASE_NOW,
        )
        assertTrue(result.isSuccess)
        assertEquals(0, store.targetWriteCount("households", "household-demo-001"))
        assertEquals(originalHousehold, store.rawTarget("households", "household-demo-001"))
    }

    @Test
    fun `missing target is created once safely while target owned by another account is rejected with Forbidden`() = runTest {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()

        // 1. Missing profile is created cleanly on first access, then preserved on second call
        assertTrue(repo.ensureOwnerProfileExists("profile-new-01").isSuccess)
        assertEquals(1, store.targetWriteCount("profiles", "profile-new-01"))
        assertEquals(owner.uid, store.rawTarget("profiles", "profile-new-01")?.get("ownerAccountId"))

        // Subsequent edits to the created profile are never overwritten
        store.mutateTarget("profiles", "profile-new-01") {
            it["displayName"] = "Tên đã chỉnh sửa"
            it["revision"] = 2L
        }
        assertTrue(repo.ensureOwnerProfileExists("profile-new-01").isSuccess)
        assertEquals(1, store.targetWriteCount("profiles", "profile-new-01"))
        assertEquals("Tên đã chỉnh sửa", store.rawTarget("profiles", "profile-new-01")?.get("displayName"))

        // 2. Profile & household owned by another user are rejected without mutation
        val foreignProfile = linkedMapOf<String, Any?>(
            "ownerAccountId" to "uid-other-owner",
            "displayName" to "Hồ sơ người khác",
            "revision" to 9L,
        )
        val foreignHousehold = linkedMapOf<String, Any?>(
            "ownerAccountId" to "uid-other-owner",
            "displayName" to "Kho nhà khác",
            "revision" to 3L,
        )
        store.seedTarget("profiles", "profile-foreign", foreignProfile)
        store.seedTarget("households", "household-foreign", foreignHousehold)

        val errProfile = repo.ensureOwnerProfileExists("profile-foreign").exceptionOrNull()
        assertTrue(errProfile is ContractError.Forbidden)
        assertEquals(0, store.targetWriteCount("profiles", "profile-foreign"))
        assertEquals(foreignProfile, store.rawTarget("profiles", "profile-foreign"))

        val errHousehold = repo.createGrant(
            request = CreateGrantRequest(
                profileId = "profile-new-01",
                householdId = "household-foreign",
                granteeAccountId = "uid-caregiver",
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "Test",
                ttlDays = 7,
                includeHealthRead = false,
                includeMedicationConfirm = false,
                includeCareTasksHandoff = false,
                includeInventoryScope = true,
                includeCallPolicy = false,
            ),
            nowEpochMillis = BASE_NOW,
        ).exceptionOrNull()
        assertTrue(errHousehold is ContractError.Forbidden)
        assertEquals(0, store.targetWriteCount("households", "household-foreign"))
        assertEquals(foreignHousehold, store.rawTarget("households", "household-foreign"))
    }

    @Test
    fun `stale UI revokeSingleScope after Revoke All fails with Conflict and never reactivates grant`() = runTest {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val grantId = GrantTargetType.buildGrantDocId(GrantTargetType.PROFILE, "profile-self-001", "uid-care")
        val staleUiGrant = ProfileGrant(
            grantId = grantId,
            profileId = "profile-self-001",
            ownerAccountId = owner.uid,
            granteeAccountId = "uid-care",
            role = CareRole.FAMILY_CAREGIVER,
            purpose = "Chăm sóc",
            scopes = mapOf(
                CareScope.MEDICATION to setOf(CareAction.READ, CareAction.CONFIRM_INTAKE),
                CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
            ),
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = BASE_NOW - 1_000L,
            expiresAtEpochMillis = BASE_NOW + ONE_DAY_MILLIS,
            revision = 1L,
            updatedAtEpochMillis = BASE_NOW,
        )
        store.seedGrant(staleUiGrant)

        // Screen B revokes full grant -> server becomes REVOKED, empty scopes, revision 2
        assertTrue(repo.revokeFullGrant(staleUiGrant).isSuccess)
        val afterFullRevoke = store.rawGrant(grantId)!!
        assertEquals(GrantStatus.REVOKED, afterFullRevoke.status)
        assertTrue(afterFullRevoke.scopes.isEmpty())
        assertEquals(2L, afterFullRevoke.revision)

        // Screen A (stale revision 1 UI) tries to revoke MEDICATION -> MUST NOT reactivate CARE_TASKS_HANDOFF
        val staleResult = repo.revokeSingleScope(staleUiGrant, CareScope.MEDICATION)
        assertTrue(staleResult.exceptionOrNull() is ContractError.Conflict)

        val finalGrant = store.rawGrant(grantId)!!
        assertEquals(GrantStatus.REVOKED, finalGrant.status)
        assertTrue(finalGrant.scopes.isEmpty())
        assertEquals(2L, finalGrant.revision)
    }

    @Test
    fun `revokeSingleScope never reactivates EXPIRED grants (by status or server-time TTL)`() = runTest {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val grantId = GrantTargetType.buildGrantDocId(GrantTargetType.PROFILE, "profile-self-001", "uid-exp")
        val expiringGrant = ProfileGrant(
            grantId = grantId,
            profileId = "profile-self-001",
            ownerAccountId = owner.uid,
            granteeAccountId = "uid-exp",
            role = CareRole.EXTERNAL_HELPER,
            purpose = "Hỗ trợ ca",
            scopes = mapOf(
                CareScope.MEDICATION to setOf(CareAction.READ),
                CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ),
            ),
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = BASE_NOW - ONE_DAY_MILLIS,
            expiresAtEpochMillis = BASE_NOW + 60_000L,
            revision = 1L,
            updatedAtEpochMillis = BASE_NOW,
        )
        store.seedGrant(expiringGrant)

        // Advance server time past expiry
        serverNow = BASE_NOW + 120_000L
        val err = repo.revokeSingleScope(expiringGrant, CareScope.MEDICATION).exceptionOrNull()
        assertTrue(err is ContractError.Expired)
        assertEquals(1L, store.rawGrant(grantId)!!.revision)
    }

    @Test
    fun `concurrent revokeSingleScope on two different scopes from stale revision-1 UIs revokes both without restoring either`() = runTest {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val grantId = GrantTargetType.buildGrantDocId(GrantTargetType.PROFILE, "profile-self-001", "uid-care")
        val staleRev1 = ProfileGrant(
            grantId = grantId,
            profileId = "profile-self-001",
            ownerAccountId = owner.uid,
            granteeAccountId = "uid-care",
            role = CareRole.FAMILY_CAREGIVER,
            purpose = "Chăm sóc",
            scopes = mapOf(
                CareScope.MEDICATION to setOf(CareAction.READ),
                CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
            ),
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = BASE_NOW - 1_000L,
            expiresAtEpochMillis = BASE_NOW + ONE_DAY_MILLIS,
            revision = 1L,
            updatedAtEpochMillis = BASE_NOW,
        )
        store.seedGrant(staleRev1)

        // Force both concurrent transactions to read revision 1 before either commits, triggering optimistic retry.
        store.enableTwoWayReadBarrier()

        val revokeMed = async { repo.revokeSingleScope(staleRev1, CareScope.MEDICATION) }
        val revokeCare = async { repo.revokeSingleScope(staleRev1, CareScope.CARE_TASKS_HANDOFF) }
        val results = awaitAll(revokeMed, revokeCare)

        assertTrue(results.all { it.isSuccess })
        val finalGrant = store.rawGrant(grantId)
        assertNotNull(finalGrant)
        assertEquals(GrantStatus.REVOKED, finalGrant!!.status)
        assertTrue(finalGrant.scopes.isEmpty())
        assertFalse(CareScope.MEDICATION in finalGrant.scopes)
        assertFalse(CareScope.CARE_TASKS_HANDOFF in finalGrant.scopes)
        assertEquals(3L, finalGrant.revision)
        assertTrue(store.retryCount.get() >= 1)
    }

    /**
     * In-memory transactional store faithfully simulating Firestore's optimistic concurrency control
     * (read snapshot -> retry on version conflict -> atomic commit).
     */
    private class InMemoryTransactionalStore(
        private val nowProvider: () -> Long,
    ) : AccessManagementStore {
        private val lock = Any()
        private var storeVersion = 0L
        private val targets = linkedMapOf<String, MutableMap<String, Any?>>()
        private val targetWrites = linkedMapOf<String, Int>()
        private val grants = linkedMapOf<String, ProfileGrant>()
        val retryCount = AtomicInteger(0)

        private var barrierCount = AtomicInteger(0)
        private var barrierGate: CompletableDeferred<Unit>? = null

        fun enableTwoWayReadBarrier() {
            barrierCount.set(0)
            barrierGate = CompletableDeferred()
        }

        fun seedTarget(collection: String, targetId: String, fields: Map<String, Any?>) = synchronized(lock) {
            targets["$collection/$targetId"] = LinkedHashMap(fields)
        }

        fun mutateTarget(collection: String, targetId: String, block: (MutableMap<String, Any?>) -> Unit) =
            synchronized(lock) {
                block(targets.getValue("$collection/$targetId"))
            }

        fun rawTarget(collection: String, targetId: String): Map<String, Any?>? = synchronized(lock) {
            targets["$collection/$targetId"]?.let { LinkedHashMap(it) }
        }

        fun targetWriteCount(collection: String, targetId: String): Int = synchronized(lock) {
            targetWrites["$collection/$targetId"] ?: 0
        }

        fun seedGrant(grant: ProfileGrant) = synchronized(lock) {
            grants[grant.grantId] = grant
        }

        fun rawGrant(grantId: String): ProfileGrant? = synchronized(lock) {
            grants[grantId]
        }

        override suspend fun <T> runTransaction(block: (AccessManagementTransaction) -> T): T {
            repeat(5) { attempt ->
                val snapshotVersion: Long
                val targetsCopy: Map<String, Map<String, Any?>>
                val grantsCopy: Map<String, ProfileGrant>
                synchronized(lock) {
                    snapshotVersion = storeVersion
                    targetsCopy = targets.mapValues { LinkedHashMap(it.value) }
                    grantsCopy = LinkedHashMap(grants)
                }

                // Pause first attempt of two concurrent callers right after snapshot read to force a real race.
                val gate = barrierGate
                if (attempt == 0 && gate != null) {
                    if (barrierCount.incrementAndGet() >= 2) {
                        barrierGate = null
                        gate.complete(Unit)
                    } else {
                        gate.await()
                    }
                }

                val stagedTargetCreates = linkedMapOf<String, MutableMap<String, Any?>>()
                val stagedGrantWrites = linkedMapOf<String, ProfileGrant>()

                val tx = object : AccessManagementTransaction {
                    override fun getTarget(collection: String, targetId: String): TargetDocumentSnapshot? {
                        val doc = targetsCopy["$collection/$targetId"] ?: return null
                        return TargetDocumentSnapshot(doc["ownerAccountId"] as? String)
                    }

                    override fun createTarget(
                        collection: String,
                        targetId: String,
                        ownerUid: String,
                        displayName: String,
                    ) {
                        stagedTargetCreates["$collection/$targetId"] = linkedMapOf(
                            "ownerAccountId" to ownerUid,
                            "displayName" to displayName,
                            "updatedAt" to nowProvider(),
                        )
                    }

                    override fun getGrant(grantId: String): ProfileGrant? = grantsCopy[grantId]

                    override fun createGrant(
                        grantId: String,
                        targetType: GrantTargetType,
                        targetId: String,
                        ownerUid: String,
                        granteeUid: String,
                        role: CareRole,
                        purpose: String,
                        scopes: Map<CareScope, Set<CareAction>>,
                        expiresAtEpochMillis: Long?,
                    ) {
                        stagedGrantWrites[grantId] = ProfileGrant(
                            grantId = grantId,
                            profileId = targetId,
                            ownerAccountId = ownerUid,
                            granteeAccountId = granteeUid,
                            role = role,
                            purpose = purpose,
                            scopes = scopes,
                            status = GrantStatus.ACTIVE,
                            effectiveFromEpochMillis = nowProvider(),
                            expiresAtEpochMillis = expiresAtEpochMillis,
                            revision = 1L,
                            updatedAtEpochMillis = nowProvider(),
                        )
                    }

                    override fun updateGrantUpsert(
                        grantId: String,
                        role: CareRole,
                        purpose: String,
                        scopes: Map<CareScope, Set<CareAction>>,
                        expiresAtEpochMillis: Long?,
                        nextRevision: Long,
                    ) {
                        val existing = grantsCopy.getValue(grantId)
                        stagedGrantWrites[grantId] = existing.copy(
                            role = role,
                            purpose = purpose,
                            status = GrantStatus.ACTIVE,
                            scopes = scopes,
                            expiresAtEpochMillis = expiresAtEpochMillis,
                            revision = nextRevision,
                            updatedAtEpochMillis = nowProvider(),
                        )
                    }

                    override fun updateGrantRevocation(
                        grantId: String,
                        scopes: Map<CareScope, Set<CareAction>>,
                        status: GrantStatus,
                        nextRevision: Long,
                    ) {
                        val existing = grantsCopy.getValue(grantId)
                        stagedGrantWrites[grantId] = existing.copy(
                            scopes = scopes,
                            status = status,
                            revision = nextRevision,
                            updatedAtEpochMillis = nowProvider(),
                        )
                    }
                }

                val result = block(tx)
                if (stagedTargetCreates.isEmpty() && stagedGrantWrites.isEmpty()) {
                    return result
                }

                val committed = synchronized(lock) {
                    if (storeVersion != snapshotVersion) {
                        false
                    } else {
                        for ((key, fields) in stagedTargetCreates) {
                            targets[key] = fields
                            targetWrites[key] = (targetWrites[key] ?: 0) + 1
                        }
                        for ((id, grant) in stagedGrantWrites) {
                            grants[id] = grant
                        }
                        storeVersion += 1L
                        true
                    }
                }
                if (committed) return result
                retryCount.incrementAndGet()
            }
            throw ContractError.Conflict(message = "Transaction contention limit exceeded")
        }

        override suspend fun listGrants(targetIds: List<String>, actorUid: String): List<ProfileGrant> =
            synchronized(lock) {
                grants.values.filter {
                    it.profileId in targetIds &&
                        (it.ownerAccountId == actorUid || it.granteeAccountId == actorUid)
                }
            }

        override suspend fun loadCallPoliciesByCaller(
            profileId: String,
            actorUid: String,
        ): Map<String, CallPolicy> = emptyMap()

        override suspend fun upsertCallPolicy(
            profileId: String,
            ownerUid: String,
            granteeUid: String,
            expiresAtEpochMillis: Long?,
        ) = Unit

        override suspend fun revokeCallPolicyIfExists(
            profileId: String,
            ownerUid: String,
            granteeUid: String,
        ) = Unit
    }

    companion object {
        private const val BASE_NOW = 1_765_000_000_000L
        private const val ONE_DAY_MILLIS = 86_400_000L
    }
}
