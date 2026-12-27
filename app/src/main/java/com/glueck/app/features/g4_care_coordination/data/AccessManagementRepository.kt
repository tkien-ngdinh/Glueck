package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangeReason
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshot of recently signed-in accounts keyed by [CareRole].
 */
data class RecentActorsSnapshot(
    val byRole: Map<CareRole, String> = emptyMap(),
)

/**
 * In-memory registry of recently signed-in accounts (role -> UID) so S02 can offer
 * 1-tap UID quick-fill during two-account Emulator verification without manual typing.
 */
@Singleton
class G4RecentSessionRegistry @Inject constructor() {
    private val _recentActors = MutableStateFlow(RecentActorsSnapshot())
    val recentActors: StateFlow<RecentActorsSnapshot> = _recentActors.asStateFlow()

    /**
     * Records a signed-in account's [role] and [uid].
     *
     * @param role Role associated with the active session.
     * @param uid Authenticated account UID.
     */
    fun record(role: CareRole, uid: String) {
        if (uid.isBlank()) return
        _recentActors.update { current ->
            current.copy(byRole = current.byRole + (role to uid))
        }
    }
}

/**
 * Input request for creating or updating scoped grants (and optional CallPolicy) from S02.
 */
data class CreateGrantRequest(
    val profileId: String,
    val householdId: String,
    val granteeAccountId: String,
    val role: CareRole,
    val purpose: String,
    val ttlDays: Int,
    val includeHealthRead: Boolean,
    val includeMedicationConfirm: Boolean,
    val includeCareTasksHandoff: Boolean,
    val includeInventoryScope: Boolean,
    val includeCallPolicy: Boolean,
)

/**
 * Lightweight snapshot of a target profile or household document read inside a transaction.
 */
data class TargetDocumentSnapshot(
    val ownerAccountId: String?,
)

/**
 * Transactional read/write operations over C02 target and grant collections.
 * All reads must occur before writes inside a transaction block.
 */
interface AccessManagementTransaction {
    /** Reads a profile or household target document; returns null if it does not exist. */
    fun getTarget(collection: String, targetId: String): TargetDocumentSnapshot?

    /** Creates a new profile or household target document when absent. */
    fun createTarget(collection: String, targetId: String, ownerUid: String, displayName: String)

    /** Reads a grant document by deterministic [grantId]; returns null if absent. */
    fun getGrant(grantId: String): ProfileGrant?

    /** Creates a brand-new grant document at revision 1. */
    fun createGrant(
        grantId: String,
        targetType: GrantTargetType,
        targetId: String,
        ownerUid: String,
        granteeUid: String,
        role: CareRole,
        purpose: String,
        scopes: Map<CareScope, Set<CareAction>>,
        expiresAtEpochMillis: Long?,
    )

    /** Updates an existing grant document during upsert/re-grant with [nextRevision]. */
    fun updateGrantUpsert(
        grantId: String,
        role: CareRole,
        purpose: String,
        scopes: Map<CareScope, Set<CareAction>>,
        expiresAtEpochMillis: Long?,
        nextRevision: Long,
    )

    /** Updates scopes, status, and monotonic [nextRevision] during revocation. */
    fun updateGrantRevocation(
        grantId: String,
        scopes: Map<CareScope, Set<CareAction>>,
        status: GrantStatus,
        nextRevision: Long,
    )
}

/**
 * Storage gateway abstracting Firestore transactions and queries for [FirestoreG4AccessManagementRepository].
 */
interface AccessManagementStore {
    /** Executes [block] atomically inside a backend transaction with optimistic concurrency control. */
    suspend fun <T> runTransaction(block: (AccessManagementTransaction) -> T): T

    /** Lists grants matching [targetIds] visible to [actorUid] as owner or grantee. */
    suspend fun listGrants(targetIds: List<String>, actorUid: String): List<ProfileGrant>

    /** Loads call policies scoped to [profileId] involving [actorUid], keyed by caller UID. */
    suspend fun loadCallPoliciesByCaller(profileId: String, actorUid: String): Map<String, CallPolicy>

    /** Creates or re-enables a decoupled call policy between [granteeUid] and [ownerUid]. */
    suspend fun upsertCallPolicy(
        profileId: String,
        ownerUid: String,
        granteeUid: String,
        expiresAtEpochMillis: Long?,
    )

    /** Marks the decoupled call policy between [granteeUid] and [ownerUid] as revoked if present. */
    suspend fun revokeCallPolicyIfExists(profileId: String, ownerUid: String, granteeUid: String)
}

/**
 * Repository contract for S02 Access Sharing management (C02).
 * Implementations exist for both [com.glueck.app.core.data.DataSourceMode.FAKE] and Firestore.
 */
interface G4AccessManagementRepository {

    /** Ensures the owner's root profile document exists on backend storage without overwriting existing data. */
    suspend fun ensureOwnerProfileExists(profileId: String): Result<Unit>

    /**
     * Lists grants attached to [profileId] and [householdId] visible to the signed-in account.
     *
     * @param profileId Medical profile identifier.
     * @param householdId Household identifier for decoupled C05 inventory grants.
     * @return [Result.success] containing grants sorted by role/ID, or [Result.failure] with [ContractError].
     */
    suspend fun listGrants(profileId: String, householdId: String): Result<List<ProfileGrant>>

    /**
     * Creates or updates profile grants, household inventory grants, and/or decoupled [CallPolicy].
     *
     * @param request Sanitized permission selection from S02 UI.
     * @param nowEpochMillis Current UTC epoch millis used to compute expiry timestamps.
     * @return [Result.success] with refreshed grant list, or [Result.failure] with [ContractError].
     */
    suspend fun createGrant(request: CreateGrantRequest, nowEpochMillis: Long): Result<List<ProfileGrant>>

    /**
     * Revokes a single [CareScope] from [grant] without disturbing remaining scopes or [CallPolicy].
     * Always evaluates against live server state and never reactivates REVOKED/EXPIRED grants.
     *
     * @param grant Target grant to modify.
     * @param scope Scope to remove.
     * @return [Result.success] on update, or [Result.failure] with [ContractError].
     */
    suspend fun revokeSingleScope(grant: ProfileGrant, scope: CareScope): Result<Unit>

    /**
     * Revokes only the [CallPolicy] associated with [grant] without touching medical scopes.
     *
     * @param grant Target grant carrying participant & profile identifiers.
     * @return [Result.success] on revocation, or [Result.failure] with [ContractError].
     */
    suspend fun revokeCallPolicyOnly(grant: ProfileGrant): Result<Unit>

    /**
     * Fully revokes [grant] (and any attached [CallPolicy]).
     *
     * @param grant Target grant to revoke.
     * @return [Result.success] on revocation, or [Result.failure] with [ContractError].
     */
    suspend fun revokeFullGrant(grant: ProfileGrant): Result<Unit>
}

/**
 * In-memory [G4AccessManagementRepository] delegating to [FakeAccessChecker] for DataSourceMode.FAKE.
 */
@Singleton
class FakeG4AccessManagementRepository @Inject constructor(
    private val fakeAccessChecker: FakeAccessChecker,
) : G4AccessManagementRepository {

    override suspend fun ensureOwnerProfileExists(profileId: String): Result<Unit> =
        Result.success(Unit)

    override suspend fun listGrants(
        profileId: String,
        householdId: String,
    ): Result<List<ProfileGrant>> {
        val profileGrants = fakeAccessChecker.listGrantsForProfile(profileId)
        val trimmedHousehold = householdId.trim()
        val inventoryGrants = if (trimmedHousehold.isNotEmpty() && trimmedHousehold != profileId) {
            fakeAccessChecker.listGrantsForProfile(trimmedHousehold)
        } else {
            emptyList()
        }
        return Result.success((profileGrants + inventoryGrants).distinctBy { it.grantId })
    }

    override suspend fun createGrant(
        request: CreateGrantRequest,
        nowEpochMillis: Long,
    ): Result<List<ProfileGrant>> {
        val profileScopes = buildProfileScopes(request)
        val expiresAt = if (request.ttlDays > 0) nowEpochMillis + request.ttlDays * ONE_DAY_MILLIS else null

        if (profileScopes.isNotEmpty() || request.includeCallPolicy) {
            val callPolicy = if (request.includeCallPolicy) {
                CallPolicy(
                    policyId = "call-policy-s02-${UUID.randomUUID()}",
                    allowedAudio = true,
                    allowedVideo = true,
                    canInitiate = true,
                    canReceive = true,
                    effectiveFromEpochMillis = nowEpochMillis - 1_000L,
                    expiresAtEpochMillis = expiresAt,
                )
            } else {
                null
            }

            val profileGrant = ProfileGrant(
                grantId = "grant-s02-${UUID.randomUUID()}",
                profileId = request.profileId,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = request.granteeAccountId,
                role = request.role,
                purpose = request.purpose,
                scopes = profileScopes,
                callPolicy = callPolicy,
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = nowEpochMillis - 1_000L,
                expiresAtEpochMillis = expiresAt,
                revision = 1L,
                updatedAtEpochMillis = nowEpochMillis,
            )
            fakeAccessChecker.upsertGrant(profileGrant, AccessChangeReason.GRANTED)
        }

        if (request.includeInventoryScope) {
            val inventoryGrant = ProfileGrant(
                grantId = "grant-s02-inv-${UUID.randomUUID()}",
                profileId = request.householdId,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = request.granteeAccountId,
                role = request.role,
                purpose = request.purpose,
                scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ)),
                callPolicy = null,
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = nowEpochMillis - 1_000L,
                expiresAtEpochMillis = expiresAt,
                revision = 1L,
                updatedAtEpochMillis = nowEpochMillis,
            )
            fakeAccessChecker.upsertGrant(inventoryGrant, AccessChangeReason.GRANTED)
        }

        return listGrants(request.profileId, request.householdId)
    }

    override suspend fun revokeSingleScope(grant: ProfileGrant, scope: CareScope): Result<Unit> {
        fakeAccessChecker.revokeScopes(grant.grantId, setOf(scope))
        return Result.success(Unit)
    }

    override suspend fun revokeCallPolicyOnly(grant: ProfileGrant): Result<Unit> {
        fakeAccessChecker.revokeCallPolicy(
            callerAccountId = grant.granteeAccountId,
            calleeAccountId = grant.ownerAccountId,
            profileId = grant.profileId,
        )
        return Result.success(Unit)
    }

    override suspend fun revokeFullGrant(grant: ProfileGrant): Result<Unit> {
        fakeAccessChecker.revokeGrant(grant.grantId)
        return Result.success(Unit)
    }

    private companion object {
        const val ONE_DAY_MILLIS = 86_400_000L
    }
}

/**
 * Cloud Firestore [G4AccessManagementRepository] enforcing C02 Rules (`#54`) & Auth (`#55`).
 *
 * Concurrency & data-integrity guarantees:
 * - [ensureOwnerProfileExists] and target checks run inside a transaction that NEVER overwrites
 *   an existing profile or household document (preserving `displayName`, `revision`, and custom fields).
 * - [revokeSingleScope] runs inside a transaction against live server `scopes`, `status`, and
 *   verified server time so stale UI actions can never reactivate a REVOKED/EXPIRED grant or restore
 *   a scope revoked by a concurrent session.
 */
@Singleton
class FirestoreG4AccessManagementRepository @Inject constructor(
    private val store: AccessManagementStore,
    private val authRepository: AuthRepository,
    private val serverTimeProvider: ServerTimeProvider,
) : G4AccessManagementRepository {

    override suspend fun ensureOwnerProfileExists(profileId: String): Result<Unit> = runStoreOp {
        val ownerUid = requireSignedInUid()
        val trimmed = profileId.trim()
        if (trimmed.isNotEmpty()) {
            ensureTargetOwned(COLLECTION_PROFILES, trimmed, ownerUid)
        }
    }

    override suspend fun listGrants(
        profileId: String,
        householdId: String,
    ): Result<List<ProfileGrant>> = runStoreOp {
        val uid = requireSignedInUid()
        val targets = buildList {
            if (profileId.isNotBlank()) add(profileId.trim())
            val hh = householdId.trim()
            if (hh.isNotEmpty() && hh != profileId.trim()) add(hh)
        }

        val grants = store.listGrants(targets, uid)
        val policiesByGrantee = store.loadCallPoliciesByCaller(profileId.trim(), uid)
        grants
            .map { grant ->
                val isProfileGrant = !grant.grantId.startsWith("HOUSEHOLD__")
                if (isProfileGrant) {
                    val policy = policiesByGrantee[grant.granteeAccountId]
                    if (policy != null) grant.copy(callPolicy = policy) else grant
                } else {
                    grant
                }
            }
            .sortedWith(compareBy({ it.role.ordinal }, { it.grantId }))
    }

    override suspend fun createGrant(
        request: CreateGrantRequest,
        nowEpochMillis: Long,
    ): Result<List<ProfileGrant>> = runStoreOp {
        val ownerUid = requireSignedInUid()
        val expiresAtMs = if (request.ttlDays > 0) nowEpochMillis + request.ttlDays * ONE_DAY_MILLIS else null

        val profileScopes = buildProfileScopes(request)
        if (profileScopes.isNotEmpty() || request.includeCallPolicy) {
            ensureTargetOwned(COLLECTION_PROFILES, request.profileId, ownerUid)
        }

        if (profileScopes.isNotEmpty()) {
            upsertGrantTransactionally(
                targetType = GrantTargetType.PROFILE,
                targetId = request.profileId,
                ownerUid = ownerUid,
                granteeUid = request.granteeAccountId,
                role = request.role,
                purpose = request.purpose,
                scopes = profileScopes,
                expiresAtEpochMillis = expiresAtMs,
            )
        }

        if (request.includeCallPolicy) {
            store.upsertCallPolicy(
                profileId = request.profileId,
                ownerUid = ownerUid,
                granteeUid = request.granteeAccountId,
                expiresAtEpochMillis = expiresAtMs,
            )
        }

        if (request.includeInventoryScope) {
            ensureTargetOwned(COLLECTION_HOUSEHOLDS, request.householdId, ownerUid)
            upsertGrantTransactionally(
                targetType = GrantTargetType.HOUSEHOLD,
                targetId = request.householdId,
                ownerUid = ownerUid,
                granteeUid = request.granteeAccountId,
                role = request.role,
                purpose = request.purpose,
                scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ)),
                expiresAtEpochMillis = expiresAtMs,
            )
        }

        listGrants(request.profileId, request.householdId).getOrThrow()
    }

    override suspend fun revokeSingleScope(grant: ProfileGrant, scope: CareScope): Result<Unit> =
        runStoreOp {
            val ownerUid = requireSignedInUid()
            val verifiedServerNow = serverTimeProvider.currentServerTimeMillis(ownerUid)

            store.runTransaction { tx ->
                val live = tx.getGrant(grant.grantId)
                    ?: throw ContractError.NotFound("Grant not found: ${grant.grantId}")
                if (live.ownerAccountId != ownerUid) {
                    throw ContractError.Forbidden("Only owner can revoke scopes on ${grant.grantId}")
                }
                if (live.status == GrantStatus.REVOKED) {
                    throw ContractError.Conflict(
                        serverRevision = live.revision,
                        message = "Grant ${grant.grantId} is already revoked",
                    )
                }
                if (live.status == GrantStatus.EXPIRED) {
                    throw ContractError.Expired("Grant ${grant.grantId} has already expired")
                }
                val liveExpiresAt = live.expiresAtEpochMillis
                if (liveExpiresAt != null) {
                    val now = verifiedServerNow
                        ?: throw ContractError.Network("Unable to verify server time before scope revocation")
                    if (now >= liveExpiresAt) {
                        throw ContractError.Expired("Grant ${grant.grantId} has expired")
                    }
                }

                // Always compute remaining scopes from the live server document, never stale UI state.
                val remainingScopes = live.scopes.filterKeys { it != scope }
                if (remainingScopes.size == live.scopes.size) {
                    return@runTransaction
                }

                val nextStatus = if (remainingScopes.isEmpty()) GrantStatus.REVOKED else live.status
                tx.updateGrantRevocation(
                    grantId = grant.grantId,
                    scopes = remainingScopes,
                    status = nextStatus,
                    nextRevision = live.revision + 1L,
                )
            }
            Unit
        }

    override suspend fun revokeCallPolicyOnly(grant: ProfileGrant): Result<Unit> = runStoreOp {
        val ownerUid = requireSignedInUid()
        store.revokeCallPolicyIfExists(grant.profileId, ownerUid, grant.granteeAccountId)
    }

    override suspend fun revokeFullGrant(grant: ProfileGrant): Result<Unit> = runStoreOp {
        val ownerUid = requireSignedInUid()
        store.runTransaction { tx ->
            val live = tx.getGrant(grant.grantId)
                ?: throw ContractError.NotFound("Grant not found: ${grant.grantId}")
            if (live.ownerAccountId != ownerUid) {
                throw ContractError.Forbidden("Only owner can revoke ${grant.grantId}")
            }
            if (live.status == GrantStatus.REVOKED && live.scopes.isEmpty()) {
                return@runTransaction
            }
            tx.updateGrantRevocation(
                grantId = grant.grantId,
                scopes = emptyMap(),
                status = GrantStatus.REVOKED,
                nextRevision = live.revision + 1L,
            )
        }

        if (grant.grantId.startsWith("PROFILE__")) {
            store.revokeCallPolicyIfExists(grant.profileId, ownerUid, grant.granteeAccountId)
        }
    }

    /**
     * Race-safe create-if-absent ownership check:
     * - If the target document exists and belongs to [ownerUid], returns immediately without writing
     *   (preserving `displayName`, `revision`, `updatedAt`, and all extended fields).
     * - If it exists and belongs to another account, throws [ContractError.Forbidden].
     * - Only creates a minimal document when it does not yet exist.
     */
    private suspend fun ensureTargetOwned(
        collection: String,
        targetId: String,
        ownerUid: String,
    ) {
        store.runTransaction { tx ->
            val existing = tx.getTarget(collection, targetId)
            if (existing != null) {
                if (existing.ownerAccountId != ownerUid) {
                    throw ContractError.Forbidden("Only owner can manage grants for $collection/$targetId")
                }
                return@runTransaction
            }
            tx.createTarget(
                collection = collection,
                targetId = targetId,
                ownerUid = ownerUid,
                displayName = targetId,
            )
        }
    }

    private suspend fun upsertGrantTransactionally(
        targetType: GrantTargetType,
        targetId: String,
        ownerUid: String,
        granteeUid: String,
        role: CareRole,
        purpose: String,
        scopes: Map<CareScope, Set<CareAction>>,
        expiresAtEpochMillis: Long?,
    ) {
        val docId = GrantTargetType.buildGrantDocId(targetType, targetId, granteeUid)
        store.runTransaction { tx ->
            val existing = tx.getGrant(docId)
            if (existing == null) {
                tx.createGrant(
                    grantId = docId,
                    targetType = targetType,
                    targetId = targetId,
                    ownerUid = ownerUid,
                    granteeUid = granteeUid,
                    role = role,
                    purpose = purpose,
                    scopes = scopes,
                    expiresAtEpochMillis = expiresAtEpochMillis,
                )
            } else {
                if (existing.ownerAccountId != ownerUid) {
                    throw ContractError.Forbidden("Only owner can update grant $docId")
                }
                tx.updateGrantUpsert(
                    grantId = docId,
                    role = role,
                    purpose = purpose,
                    scopes = scopes,
                    expiresAtEpochMillis = expiresAtEpochMillis,
                    nextRevision = existing.revision + 1L,
                )
            }
        }
    }

    private fun requireSignedInUid(): String {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            throw ContractError.Unauthenticated("Sign in required to manage access grants")
        }
        return session.uid
    }

    private inline fun <T> runStoreOp(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: ContractError) {
        Result.failure(error)
    } catch (error: FirebaseFirestoreException) {
        val nested = error.cause as? ContractError
        Result.failure(nested ?: mapFirestoreException(error))
    } catch (error: Exception) {
        val nested = error.cause as? ContractError
        Result.failure(nested ?: ContractError.Network(error.message ?: "Firestore access request failed"))
    }

    private companion object {
        const val COLLECTION_PROFILES = "profiles"
        const val COLLECTION_HOUSEHOLDS = "households"
        const val ONE_DAY_MILLIS = 86_400_000L
    }
}

/**
 * Concrete Firebase Cloud Firestore implementation of [AccessManagementStore].
 * Keeps [FirebaseFirestore] lazy so FAKE mode never initializes Firebase clients.
 */
@Singleton
class FirebaseAccessManagementStore @Inject constructor(
    private val clients: G4FirebaseClients,
) : AccessManagementStore {

    private val firestore: FirebaseFirestore
        get() = clients.firestore

    override suspend fun <T> runTransaction(block: (AccessManagementTransaction) -> T): T {
        val db = firestore
        return db.runTransaction { tx ->
            block(
                object : AccessManagementTransaction {
                    override fun getTarget(collection: String, targetId: String): TargetDocumentSnapshot? {
                        val snap = tx.get(db.collection(collection).document(targetId))
                        return if (!snap.exists()) null else TargetDocumentSnapshot(snap.getString(FIELD_OWNER_ID))
                    }

                    override fun createTarget(
                        collection: String,
                        targetId: String,
                        ownerUid: String,
                        displayName: String,
                    ) {
                        val ref = db.collection(collection).document(targetId)
                        tx.set(
                            ref,
                            mapOf(
                                FIELD_OWNER_ID to ownerUid,
                                "displayName" to displayName,
                                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                            ),
                        )
                    }

                    override fun getGrant(grantId: String): ProfileGrant? {
                        val snap = tx.get(db.collection(COLLECTION_PROFILE_GRANTS).document(grantId))
                        return if (!snap.exists()) null else snap.toProfileGrant()
                    }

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
                        val ref = db.collection(COLLECTION_PROFILE_GRANTS).document(grantId)
                        tx.set(
                            ref,
                            linkedMapOf<String, Any?>(
                                FIELD_TARGET_TYPE to targetType.name,
                                FIELD_PROFILE_ID to targetId,
                                FIELD_OWNER_ID to ownerUid,
                                FIELD_GRANTEE_ID to granteeUid,
                                FIELD_ROLE to role.name,
                                FIELD_PURPOSE to purpose,
                                FIELD_STATUS to GrantStatus.ACTIVE.name,
                                FIELD_SCOPES to encodeScopes(scopes),
                                FIELD_EFFECTIVE_FROM to FieldValue.serverTimestamp(),
                                FIELD_EXPIRES_AT to expiresAtEpochMillis?.let { Timestamp(Date(it)) },
                                FIELD_REVISION to 1L,
                                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                            ),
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
                        val ref = db.collection(COLLECTION_PROFILE_GRANTS).document(grantId)
                        tx.update(
                            ref,
                            linkedMapOf<String, Any?>(
                                FIELD_ROLE to role.name,
                                FIELD_PURPOSE to purpose,
                                FIELD_STATUS to GrantStatus.ACTIVE.name,
                                FIELD_SCOPES to encodeScopes(scopes),
                                "pairedDeviceId" to null,
                                "pairedPreviousSharedAssetsActions" to null,
                                FIELD_EFFECTIVE_FROM to FieldValue.serverTimestamp(),
                                FIELD_EXPIRES_AT to expiresAtEpochMillis?.let { Timestamp(Date(it)) },
                                FIELD_REVISION to nextRevision,
                                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                            ),
                        )
                    }

                    override fun updateGrantRevocation(
                        grantId: String,
                        scopes: Map<CareScope, Set<CareAction>>,
                        status: GrantStatus,
                        nextRevision: Long,
                    ) {
                        val ref = db.collection(COLLECTION_PROFILE_GRANTS).document(grantId)
                        tx.update(
                            ref,
                            mapOf(
                                FIELD_SCOPES to encodeScopes(scopes),
                                FIELD_STATUS to status.name,
                                FIELD_REVISION to nextRevision,
                                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                },
            )
        }.await()
    }

    override suspend fun listGrants(targetIds: List<String>, actorUid: String): List<ProfileGrant> {
        val collected = linkedMapOf<String, ProfileGrant>()
        for (targetId in targetIds) {
            val asOwner = firestore.collection(COLLECTION_PROFILE_GRANTS)
                .whereEqualTo(FIELD_PROFILE_ID, targetId)
                .whereEqualTo(FIELD_OWNER_ID, actorUid)
                .get(Source.SERVER)
                .await()
            for (doc in asOwner.documents) {
                doc.toProfileGrant()?.let { collected[it.grantId] = it }
            }

            val asGrantee = firestore.collection(COLLECTION_PROFILE_GRANTS)
                .whereEqualTo(FIELD_PROFILE_ID, targetId)
                .whereEqualTo(FIELD_GRANTEE_ID, actorUid)
                .get(Source.SERVER)
                .await()
            for (doc in asGrantee.documents) {
                doc.toProfileGrant()?.let { collected[it.grantId] = it }
            }
        }
        return collected.values.toList()
    }

    override suspend fun loadCallPoliciesByCaller(
        profileId: String,
        actorUid: String,
    ): Map<String, CallPolicy> {
        if (profileId.isBlank()) return emptyMap()
        val result = linkedMapOf<String, CallPolicy>()
        val queries = listOf(
            firestore.collection(COLLECTION_CALL_POLICIES)
                .whereEqualTo(FIELD_PROFILE_ID, profileId)
                .whereEqualTo(FIELD_OWNER_ID, actorUid),
            firestore.collection(COLLECTION_CALL_POLICIES)
                .whereEqualTo(FIELD_PROFILE_ID, profileId)
                .whereEqualTo(FIELD_CALLER_ID, actorUid),
        )
        for (query in queries) {
            val snap = runCatching { query.get(Source.SERVER).await() }.getOrNull() ?: continue
            for (doc in snap.documents) {
                val caller = doc.getString(FIELD_CALLER_ID) ?: continue
                result[caller] = CallPolicy(
                    policyId = doc.id,
                    allowedAudio = doc.getBoolean("allowedAudio") ?: true,
                    allowedVideo = doc.getBoolean("allowedVideo") ?: true,
                    canInitiate = doc.getBoolean("canInitiate") ?: true,
                    canReceive = doc.getBoolean("canReceive") ?: true,
                    effectiveFromEpochMillis = doc.readEpochMillis(FIELD_EFFECTIVE_FROM) ?: 0L,
                    expiresAtEpochMillis = doc.readEpochMillis(FIELD_EXPIRES_AT),
                    isRevoked = doc.getBoolean(FIELD_IS_REVOKED) ?: false,
                )
            }
        }
        return result
    }

    override suspend fun upsertCallPolicy(
        profileId: String,
        ownerUid: String,
        granteeUid: String,
        expiresAtEpochMillis: Long?,
    ) {
        val docId = buildCallPolicyDocId(profileId, granteeUid, ownerUid)
        val ref = firestore.collection(COLLECTION_CALL_POLICIES).document(docId)
        val expiresAt = expiresAtEpochMillis?.let { Timestamp(Date(it)) }
        val existing = runCatching { ref.get(Source.SERVER).await() }.getOrNull()

        if (existing == null || !existing.exists()) {
            ref.set(
                linkedMapOf<String, Any?>(
                    FIELD_OWNER_ID to ownerUid,
                    FIELD_PROFILE_ID to profileId,
                    FIELD_CALLER_ID to granteeUid,
                    FIELD_CALLEE_ID to ownerUid,
                    "allowedAudio" to true,
                    "allowedVideo" to true,
                    "canInitiate" to true,
                    "canReceive" to true,
                    FIELD_IS_REVOKED to false,
                    FIELD_EFFECTIVE_FROM to FieldValue.serverTimestamp(),
                    FIELD_EXPIRES_AT to expiresAt,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).await()
        } else {
            ref.update(
                linkedMapOf<String, Any?>(
                    FIELD_IS_REVOKED to false,
                    FIELD_EFFECTIVE_FROM to FieldValue.serverTimestamp(),
                    FIELD_EXPIRES_AT to expiresAt,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }

    override suspend fun revokeCallPolicyIfExists(
        profileId: String,
        ownerUid: String,
        granteeUid: String,
    ) {
        val docId = buildCallPolicyDocId(profileId, granteeUid, ownerUid)
        val ref = firestore.collection(COLLECTION_CALL_POLICIES).document(docId)
        val snap = runCatching { ref.get(Source.SERVER).await() }.getOrNull()
        if (snap != null && snap.exists()) {
            ref.update(
                mapOf(
                    FIELD_IS_REVOKED to true,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
    }

    private fun encodeScopes(scopes: Map<CareScope, Set<CareAction>>): Map<String, List<String>> =
        scopes.entries.associate { (scope, actions) -> scope.name to actions.map { it.name } }

    private fun DocumentSnapshot.toProfileGrant(): ProfileGrant? {
        val profileId = getString(FIELD_PROFILE_ID) ?: return null
        val ownerId = getString(FIELD_OWNER_ID) ?: return null
        val granteeId = getString(FIELD_GRANTEE_ID) ?: return null
        val targetType = GrantTargetType.fromRaw(getString(FIELD_TARGET_TYPE)) ?: return null
        val role = getString(FIELD_ROLE)?.let { raw -> CareRole.entries.firstOrNull { it.name == raw } }
            ?: CareRole.VIEW_ONLY
        val status = getString(FIELD_STATUS)?.let { raw -> GrantStatus.entries.firstOrNull { it.name == raw } }
            ?: GrantStatus.REVOKED
        val effectiveFrom = readEpochMillis(FIELD_EFFECTIVE_FROM) ?: 0L
        val expiresAt = readEpochMillis(FIELD_EXPIRES_AT)
        val updatedAt = readEpochMillis(FIELD_UPDATED_AT) ?: effectiveFrom
        val revision = getLong(FIELD_REVISION) ?: 1L
        val rawScopes = get(FIELD_SCOPES) as? Map<*, *>
        val parsedScopes = linkedMapOf<CareScope, Set<CareAction>>()
        rawScopes?.forEach { (k, v) ->
            val scope = CareScope.entries.firstOrNull { it.name == k?.toString() } ?: return@forEach
            if (GrantTargetType.forScope(scope) != targetType) return@forEach
            val actions = (v as? Iterable<*>)?.mapNotNull { item ->
                CareAction.entries.firstOrNull { it.name == item?.toString() }
            }?.toSet().orEmpty()
            if (actions.isNotEmpty()) parsedScopes[scope] = actions
        }

        return ProfileGrant(
            grantId = id,
            profileId = profileId,
            ownerAccountId = ownerId,
            granteeAccountId = granteeId,
            role = role,
            purpose = getString(FIELD_PURPOSE).orEmpty(),
            scopes = parsedScopes,
            callPolicy = null,
            engagementId = getString("engagementId"),
            status = status,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = expiresAt,
            revision = revision,
            updatedAtEpochMillis = updatedAt,
        )
    }

    private fun DocumentSnapshot.readEpochMillis(field: String): Long? =
        when (val raw = get(field)) {
            is Timestamp -> raw.toDate().time
            is Number -> raw.toLong()
            else -> null
        }

    private fun buildCallPolicyDocId(profileId: String, granteeUid: String, ownerUid: String): String =
        "CALL__${profileId}__${granteeUid}__${ownerUid}"

    private companion object {
        const val COLLECTION_PROFILE_GRANTS = "profile_grants"
        const val COLLECTION_CALL_POLICIES = "call_policies"
        const val FIELD_TARGET_TYPE = "targetType"
        const val FIELD_PROFILE_ID = "profileId"
        const val FIELD_OWNER_ID = "ownerAccountId"
        const val FIELD_GRANTEE_ID = "granteeAccountId"
        const val FIELD_CALLER_ID = "callerAccountId"
        const val FIELD_CALLEE_ID = "calleeAccountId"
        const val FIELD_ROLE = "role"
        const val FIELD_PURPOSE = "purpose"
        const val FIELD_STATUS = "status"
        const val FIELD_SCOPES = "scopes"
        const val FIELD_EFFECTIVE_FROM = "effectiveFrom"
        const val FIELD_EXPIRES_AT = "expiresAt"
        const val FIELD_REVISION = "revision"
        const val FIELD_UPDATED_AT = "updatedAt"
        const val FIELD_IS_REVOKED = "isRevoked"
    }
}

private fun mapFirestoreException(error: FirebaseFirestoreException): ContractError =
    when (error.code) {
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            ContractError.Unauthenticated(error.message ?: "Unauthenticated")
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            ContractError.Forbidden(error.message ?: "Permission denied by Firestore Rules")
        FirebaseFirestoreException.Code.NOT_FOUND ->
            ContractError.NotFound(error.message ?: "Document not found")
        FirebaseFirestoreException.Code.ABORTED,
        FirebaseFirestoreException.Code.FAILED_PRECONDITION,
            -> ContractError.Conflict(message = error.message ?: "Firestore revision conflict")
        else -> ContractError.Network(error.message ?: "Firestore error")
    }

private fun buildProfileScopes(request: CreateGrantRequest): Map<CareScope, Set<CareAction>> {
    val scopes = linkedMapOf<CareScope, Set<CareAction>>()
    if (request.includeHealthRead) {
        scopes[CareScope.PROFILE_CORE] = setOf(CareAction.READ)
        scopes[CareScope.EMERGENCY_CARD] = setOf(CareAction.READ)
    }
    if (request.includeMedicationConfirm) {
        scopes[CareScope.MEDICATION] = if (request.role == CareRole.VIEW_ONLY) {
            setOf(CareAction.READ)
        } else {
            setOf(CareAction.READ, CareAction.CONFIRM_INTAKE)
        }
    }
    if (request.includeCareTasksHandoff) {
        scopes[CareScope.CARE_TASKS_HANDOFF] = if (request.role == CareRole.VIEW_ONLY) {
            setOf(CareAction.READ)
        } else {
            setOf(CareAction.READ, CareAction.WRITE)
        }
    }
    return scopes
}
