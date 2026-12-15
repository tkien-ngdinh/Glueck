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
 * Repository contract for S02 Access Sharing management (C02).
 * Implementations exist for both [com.glueck.app.core.data.DataSourceMode.FAKE] and Firestore.
 */
interface G4AccessManagementRepository {

    /**
     * Lists grants attached to [profileId] and [householdId] visible to the signed-in account.
     *
     * @param profileId Medical profile identifier.
     * @param householdId Household identifier for decoupled C05 inventory grants.
     * @return [Result.success] containing grants sorted by role/ID, or [Result.failure] with [ContractError].
     */
    /** Ensures the owner's root profile document exists on backend storage. */
    suspend fun ensureOwnerProfileExists(profileId: String): Result<Unit>

    suspend fun listGrants(profileId: String, householdId: String): Result<List<ProfileGrant>>

    /**
     * Creates or updates profile grants, household inventory grants, and/or decoupled [CallPolicy].
     *
     * @param request Sanitized permission selection from S02 UI.
     * @param nowEpochMillis Current UTC epoch millis used to compute effective/expiry timestamps.
     * @return [Result.success] with refreshed grant list, or [Result.failure] with [ContractError].
     */
    suspend fun createGrant(request: CreateGrantRequest, nowEpochMillis: Long): Result<List<ProfileGrant>>

    /**
     * Revokes a single [CareScope] from [grant] without disturbing remaining scopes or [CallPolicy].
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
 * Uses namespaced deterministic IDs (`PROFILE__<id>__<uid>`, `HOUSEHOLD__<id>__<uid>`),
 * monotonic revisions, and `FieldValue.serverTimestamp()` on every mutation.
 */
@Singleton
class FirestoreG4AccessManagementRepository @Inject constructor(
    private val clients: G4FirebaseClients,
    private val authRepository: AuthRepository,
) : G4AccessManagementRepository {

    private val firestore: FirebaseFirestore
        get() = clients.firestore

    override suspend fun ensureOwnerProfileExists(profileId: String): Result<Unit> = runFirestoreOp {
        val ownerUid = requireSignedInUid()
        if (profileId.isNotBlank()) {
            ensureTargetOwned(COLLECTION_PROFILES, profileId.trim(), ownerUid)
        }
    }

    override suspend fun listGrants(
        profileId: String,
        householdId: String,
    ): Result<List<ProfileGrant>> = runFirestoreOp {
        val uid = requireSignedInUid()
        val targets = buildList {
            if (profileId.isNotBlank()) add(profileId.trim())
            val hh = householdId.trim()
            if (hh.isNotEmpty() && hh != profileId.trim()) add(hh)
        }

        val collected = linkedMapOf<String, ProfileGrant>()
        for (targetId in targets) {
            val asOwner = firestore.collection(COLLECTION_PROFILE_GRANTS)
                .whereEqualTo(FIELD_PROFILE_ID, targetId)
                .whereEqualTo(FIELD_OWNER_ID, uid)
                .get(Source.SERVER)
                .await()
            for (doc in asOwner.documents) {
                doc.toProfileGrant()?.let { collected[it.grantId] = it }
            }

            val asGrantee = firestore.collection(COLLECTION_PROFILE_GRANTS)
                .whereEqualTo(FIELD_PROFILE_ID, targetId)
                .whereEqualTo(FIELD_GRANTEE_ID, uid)
                .get(Source.SERVER)
                .await()
            for (doc in asGrantee.documents) {
                doc.toProfileGrant()?.let { collected[it.grantId] = it }
            }
        }

        val policiesByGrantee = loadCallPoliciesByParticipant(profileId.trim(), uid)
        collected.values
            .map { grant ->
                val targetType = GrantTargetType.fromRaw(
                    if (grant.grantId.startsWith("HOUSEHOLD__")) "HOUSEHOLD" else "PROFILE",
                )
                if (targetType == GrantTargetType.PROFILE) {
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
    ): Result<List<ProfileGrant>> = runFirestoreOp {
        val ownerUid = requireSignedInUid()
        val expiresAt = if (request.ttlDays > 0) {
            Timestamp(Date(nowEpochMillis + request.ttlDays * ONE_DAY_MILLIS))
        } else {
            null
        }

        val profileScopes = buildProfileScopes(request)
        if (profileScopes.isNotEmpty() || request.includeCallPolicy) {
            ensureTargetOwned(COLLECTION_PROFILES, request.profileId, ownerUid)
        }

        if (profileScopes.isNotEmpty()) {
            upsertFirestoreGrant(
                targetType = GrantTargetType.PROFILE,
                targetId = request.profileId,
                ownerUid = ownerUid,
                granteeUid = request.granteeAccountId,
                role = request.role,
                purpose = request.purpose,
                scopes = profileScopes,
                expiresAt = expiresAt,
            )
        }

        if (request.includeCallPolicy) {
            upsertCallPolicy(
                profileId = request.profileId,
                ownerUid = ownerUid,
                granteeUid = request.granteeAccountId,
                expiresAt = expiresAt,
            )
        }

        if (request.includeInventoryScope) {
            ensureTargetOwned(COLLECTION_HOUSEHOLDS, request.householdId, ownerUid)
            upsertFirestoreGrant(
                targetType = GrantTargetType.HOUSEHOLD,
                targetId = request.householdId,
                ownerUid = ownerUid,
                granteeUid = request.granteeAccountId,
                role = request.role,
                purpose = request.purpose,
                scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ)),
                expiresAt = expiresAt,
            )
        }

        listGrants(request.profileId, request.householdId).getOrThrow()
    }

    override suspend fun revokeSingleScope(grant: ProfileGrant, scope: CareScope): Result<Unit> =
        runFirestoreOp {
            requireSignedInUid()
            val ref = firestore.collection(COLLECTION_PROFILE_GRANTS).document(grant.grantId)
            val snap = ref.get(Source.SERVER).await()
            if (!snap.exists()) {
                throw ContractError.NotFound("Grant not found: ${grant.grantId}")
            }
            val currentRevision = snap.getLong(FIELD_REVISION) ?: grant.revision
            val remainingScopes = grant.scopes.filterKeys { it != scope }
            val nextStatus = if (remainingScopes.isEmpty()) GrantStatus.REVOKED else GrantStatus.ACTIVE

            ref.update(
                mapOf(
                    FIELD_SCOPES to encodeScopes(remainingScopes),
                    FIELD_STATUS to nextStatus.name,
                    FIELD_REVISION to currentRevision + 1L,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).await()
            Unit
        }

    override suspend fun revokeCallPolicyOnly(grant: ProfileGrant): Result<Unit> = runFirestoreOp {
        val ownerUid = requireSignedInUid()
        val policyId = buildCallPolicyDocId(grant.profileId, grant.granteeAccountId, ownerUid)
        val ref = firestore.collection(COLLECTION_CALL_POLICIES).document(policyId)
        val snap = ref.get(Source.SERVER).await()
        if (snap.exists()) {
            ref.update(
                mapOf(
                    FIELD_IS_REVOKED to true,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).await()
        }
        Unit
    }

    override suspend fun revokeFullGrant(grant: ProfileGrant): Result<Unit> = runFirestoreOp {
        val ownerUid = requireSignedInUid()
        val ref = firestore.collection(COLLECTION_PROFILE_GRANTS).document(grant.grantId)
        val snap = ref.get(Source.SERVER).await()
        if (!snap.exists()) {
            throw ContractError.NotFound("Grant not found: ${grant.grantId}")
        }
        val currentRevision = snap.getLong(FIELD_REVISION) ?: grant.revision
        ref.update(
            mapOf(
                FIELD_STATUS to GrantStatus.REVOKED.name,
                FIELD_SCOPES to emptyMap<String, List<String>>(),
                FIELD_REVISION to currentRevision + 1L,
                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
            ),
        ).await()

        if (grant.grantId.startsWith("PROFILE__")) {
            val policyRef = firestore.collection(COLLECTION_CALL_POLICIES)
                .document(buildCallPolicyDocId(grant.profileId, grant.granteeAccountId, ownerUid))
            val policySnap = runCatching { policyRef.get(Source.SERVER).await() }.getOrNull()
            if (policySnap != null && policySnap.exists()) {
                policyRef.update(
                    mapOf(
                        FIELD_IS_REVOKED to true,
                        FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
        }
        Unit
    }

    /**
     * Ensures the target profile or household document exists and is owned by [ownerUid]
     * so `isProfileOwner` / `isHouseholdOwner` rules pass on a clean Emulator.
     */
    private suspend fun ensureTargetOwned(
        collection: String,
        targetId: String,
        ownerUid: String,
    ) {
        val ref = firestore.collection(collection).document(targetId)
        try {
            // Firestore rules allow create when ownerAccountId == currentUid(), and allow update
            // when existing ownerAccountId == currentUid() (rejecting other owners with PERMISSION_DENIED).
            ref.set(
                mapOf(
                    FIELD_OWNER_ID to ownerUid,
                    "displayName" to targetId,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).await()
        } catch (error: FirebaseFirestoreException) {
            if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                throw ContractError.Forbidden("Target $collection/$targetId is owned by another account")
            }
            throw error
        }
    }

    private suspend fun upsertFirestoreGrant(
        targetType: GrantTargetType,
        targetId: String,
        ownerUid: String,
        granteeUid: String,
        role: CareRole,
        purpose: String,
        scopes: Map<CareScope, Set<CareAction>>,
        expiresAt: Timestamp?,
    ) {
        val docId = GrantTargetType.buildGrantDocId(targetType, targetId, granteeUid)
        val ref = firestore.collection(COLLECTION_PROFILE_GRANTS).document(docId)
        val existing = runCatching { ref.get(Source.SERVER).await() }.getOrNull()

        if (existing == null || !existing.exists()) {
            val payload = linkedMapOf<String, Any?>(
                FIELD_TARGET_TYPE to targetType.name,
                FIELD_PROFILE_ID to targetId,
                FIELD_OWNER_ID to ownerUid,
                FIELD_GRANTEE_ID to granteeUid,
                FIELD_ROLE to role.name,
                FIELD_PURPOSE to purpose,
                FIELD_STATUS to GrantStatus.ACTIVE.name,
                FIELD_SCOPES to encodeScopes(scopes),
                FIELD_EFFECTIVE_FROM to FieldValue.serverTimestamp(),
                FIELD_EXPIRES_AT to expiresAt,
                FIELD_REVISION to 1L,
                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
            )
            ref.set(payload).await()
        } else {
            val currentRevision = existing.getLong(FIELD_REVISION) ?: 1L
            val updates = linkedMapOf<String, Any?>(
                FIELD_ROLE to role.name,
                FIELD_PURPOSE to purpose,
                FIELD_STATUS to GrantStatus.ACTIVE.name,
                FIELD_SCOPES to encodeScopes(scopes),
                FIELD_EFFECTIVE_FROM to FieldValue.serverTimestamp(),
                FIELD_EXPIRES_AT to expiresAt,
                FIELD_REVISION to currentRevision + 1L,
                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
            )
            ref.update(updates).await()
        }
    }

    private suspend fun upsertCallPolicy(
        profileId: String,
        ownerUid: String,
        granteeUid: String,
        expiresAt: Timestamp?,
    ) {
        val docId = buildCallPolicyDocId(profileId, granteeUid, ownerUid)
        val ref = firestore.collection(COLLECTION_CALL_POLICIES).document(docId)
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

    private suspend fun loadCallPoliciesByParticipant(
        profileId: String,
        uid: String,
    ): Map<String, CallPolicy> {
        if (profileId.isBlank()) return emptyMap()
        val result = linkedMapOf<String, CallPolicy>()
        val queries = listOf(
            firestore.collection(COLLECTION_CALL_POLICIES)
                .whereEqualTo(FIELD_PROFILE_ID, profileId)
                .whereEqualTo(FIELD_OWNER_ID, uid),
            firestore.collection(COLLECTION_CALL_POLICIES)
                .whereEqualTo(FIELD_PROFILE_ID, profileId)
                .whereEqualTo(FIELD_CALLER_ID, uid),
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

    private fun requireSignedInUid(): String {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            throw ContractError.Unauthenticated("Sign in required to manage access grants")
        }
        return session.uid
    }

    private inline fun <T> runFirestoreOp(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: ContractError) {
        Result.failure(error)
    } catch (error: FirebaseFirestoreException) {
        Result.failure(mapFirestoreException(error))
    } catch (error: Exception) {
        Result.failure(ContractError.Network(error.message ?: "Firestore access request failed"))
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
        const val COLLECTION_PROFILES = "profiles"
        const val COLLECTION_HOUSEHOLDS = "households"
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
        const val ONE_DAY_MILLIS = 86_400_000L
    }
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
