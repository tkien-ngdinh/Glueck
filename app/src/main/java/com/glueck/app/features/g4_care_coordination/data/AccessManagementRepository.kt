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
/**
 * Zero-PHI action types recorded in `/access_audits/{auditId}` (C02 · #129).
 */
enum class AccessAuditAction {
    GRANT_CREATED,
    GRANT_UPDATED,
    SCOPE_REVOKED,
    CALL_POLICY_REVOKED,
    GRANT_REVOKED,
    DEVICE_REVOKED,
    ENGAGEMENT_CLOSED,
    GRANT_EXPIRED,
}

/**
 * Minimal Zero-PHI access audit entry displayed on S02 ("Nhật ký truy cập").
 * Never stores medical notes, medication names, vitals, or health records.
 */
data class AccessAuditEntry(
    val auditId: String,
    val ownerAccountId: String,
    val actorId: String,
    val targetType: String,
    val targetId: String,
    val subjectAccountId: String = "",
    /** Client-resolved display name from user_directory; never stored inside `/access_audits`. */
    val subjectDisplayName: String = "",
    val deviceId: String? = null,
    /** Client-only device display label (never stored as PHI in `/access_audits`). */
    val deviceLabel: String? = null,
    val engagementId: String? = null,
    val action: AccessAuditAction,
    val scopes: List<String> = emptyList(),
    val occurredAtEpochMillis: Long,
)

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
    /** Optional C10 engagement binding (set for EXTERNAL_HELPER grants tied to an active/proposed round). */
    val engagementId: String? = null,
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

    /** Creates a grant optionally bound to a C10 [engagementId] and custom [effectiveFromEpochMillis]. */
    fun createGrantWithEngagement(
        grantId: String,
        targetType: GrantTargetType,
        targetId: String,
        ownerUid: String,
        granteeUid: String,
        role: CareRole,
        purpose: String,
        scopes: Map<CareScope, Set<CareAction>>,
        expiresAtEpochMillis: Long?,
        engagementId: String?,
        effectiveFromEpochMillis: Long? = null,
    ) = createGrant(
        grantId = grantId,
        targetType = targetType,
        targetId = targetId,
        ownerUid = ownerUid,
        granteeUid = granteeUid,
        role = role,
        purpose = purpose,
        scopes = scopes,
        expiresAtEpochMillis = expiresAtEpochMillis,
    )

    /** Updates an existing grant optionally setting or clearing [engagementId] and [effectiveFromEpochMillis]. */
    fun updateGrantUpsertWithEngagement(
        grantId: String,
        role: CareRole,
        purpose: String,
        scopes: Map<CareScope, Set<CareAction>>,
        expiresAtEpochMillis: Long?,
        nextRevision: Long,
        engagementId: String?,
        effectiveFromEpochMillis: Long? = null,
    ) = updateGrantUpsert(
        grantId = grantId,
        role = role,
        purpose = purpose,
        scopes = scopes,
        expiresAtEpochMillis = expiresAtEpochMillis,
        nextRevision = nextRevision,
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

    /** Creates or re-enables a decoupled call policy optionally bound to [engagementId] and [effectiveFromEpochMillis]. */
    suspend fun upsertCallPolicyWithEngagement(
        profileId: String,
        ownerUid: String,
        granteeUid: String,
        expiresAtEpochMillis: Long?,
        engagementId: String?,
        effectiveFromEpochMillis: Long? = null,
    ) = upsertCallPolicy(profileId, ownerUid, granteeUid, expiresAtEpochMillis)

    /** Marks the decoupled call policy between [granteeUid] and [ownerUid] as revoked if present. */
    suspend fun revokeCallPolicyIfExists(profileId: String, ownerUid: String, granteeUid: String)

    /** Appends an immutable Zero-PHI audit event to `/access_audits/{auditId}` using server timestamp. */
    suspend fun appendAccessAudit(entry: AccessAuditEntry) {}

    /** Lists immutable Zero-PHI audit events visible to [actorUid] for [targetIds]. */
    suspend fun listAccessAudits(targetIds: List<String>, actorUid: String): List<AccessAuditEntry> = emptyList()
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

    /** Lists Zero-PHI C02 access audit entries for [profileId] and [householdId] ordered newest first. */
    suspend fun listAccessAudits(
        profileId: String,
        householdId: String = "",
    ): Result<List<AccessAuditEntry>> = Result.success(emptyList())

    /**
     * Synchronizes C02 grants and decoupled C11 call policies upon C23 shift replacement (#132):
     * - Grants shift-bounded access (excluding historical health scopes) to [newHelperUid].
     * - Optionally revokes [oldHelperUid]'s C11 call policy when they hold no remaining shifts.
     */
    suspend fun syncShiftReplacementAccess(
        profileId: String,
        engagementId: String?,
        oldHelperUid: String?,
        newHelperUid: String,
        shiftEffectiveFromEpochMillis: Long,
        shiftExpiresAtEpochMillis: Long,
        includeMedicationConfirm: Boolean,
        revokeOldHelperCallPolicy: Boolean,
    ): Result<C23AccessSyncSummary> = Result.success(C23AccessSyncSummary())
}

/** Result of synchronizing C02 grants and C11 call policies after a C23 shift handover. */
data class C23AccessSyncSummary(
    val grantSynced: Boolean = false,
    val newHelperCallPolicyGranted: Boolean = false,
    val oldHelperCallPolicyRevoked: Boolean = false,
)

/**
 * In-memory [G4AccessManagementRepository] delegating to [FakeAccessChecker] for DataSourceMode.FAKE.
 */
@Singleton
class FakeG4AccessManagementRepository @Inject constructor(
    private val fakeAccessChecker: FakeAccessChecker,
) : G4AccessManagementRepository {

    private fun todayAt(hour: Int, minute: Int): Long = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, hour)
        set(java.util.Calendar.MINUTE, minute)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    private val auditLog = mutableListOf(
        AccessAuditEntry(
            auditId = "audit-fake-01",
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            actorId = FakeAccessChecker.ACTOR_OWNER,
            targetType = "PROFILE",
            targetId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            subjectAccountId = "uid-ha9a2c",
            subjectDisplayName = "Nguyễn Thu Hà",
            action = AccessAuditAction.GRANT_CREATED,
            scopes = listOf(CareScope.MEDICATION.name),
            occurredAtEpochMillis = todayAt(18, 42),
        ),
        AccessAuditEntry(
            auditId = "audit-fake-02",
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            actorId = FakeAccessChecker.ACTOR_OWNER,
            targetType = "PROFILE",
            targetId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            subjectAccountId = "uid-mai4f10",
            subjectDisplayName = "Cô Mai",
            action = AccessAuditAction.CALL_POLICY_REVOKED,
            scopes = emptyList(),
            occurredAtEpochMillis = todayAt(17, 15),
        ),
        AccessAuditEntry(
            auditId = "audit-fake-03",
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            actorId = FakeAccessChecker.ACTOR_OWNER,
            targetType = "PROFILE",
            targetId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            subjectAccountId = "uid-lan7e31",
            subjectDisplayName = "Chị Lan",
            action = AccessAuditAction.GRANT_CREATED,
            scopes = listOf(CareScope.SUPPORT_SHIFTS.name),
            occurredAtEpochMillis = todayAt(14, 20),
        ),
        AccessAuditEntry(
            auditId = "audit-fake-04",
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            actorId = FakeAccessChecker.ACTOR_OWNER,
            targetType = "HOUSEHOLD",
            targetId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            subjectAccountId = "uid-mai4f10",
            deviceId = "dev-01",
            deviceLabel = "Pixel 8",
            action = AccessAuditAction.DEVICE_REVOKED,
            scopes = listOf(CareScope.SHARED_ASSETS.name),
            occurredAtEpochMillis = 1798251000000L,
        ),
        AccessAuditEntry(
            auditId = "audit-fake-05",
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            actorId = FakeAccessChecker.ACTOR_OWNER,
            targetType = "PROFILE",
            targetId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            subjectAccountId = "uid-tuanc80b",
            subjectDisplayName = "Anh Tuấn",
            action = AccessAuditAction.GRANT_EXPIRED,
            scopes = listOf(CareScope.SUPPORT_SHIFTS.name),
            occurredAtEpochMillis = 1798131540000L,
        ),
    )

    override suspend fun ensureOwnerProfileExists(profileId: String): Result<Unit> =
        Result.success(Unit)

    override suspend fun listAccessAudits(
        profileId: String,
        householdId: String,
    ): Result<List<AccessAuditEntry>> = Result.success(
        auditLog.sortedByDescending { it.occurredAtEpochMillis },
    )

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
            val existingProfileGrant = fakeAccessChecker.listGrantsForProfile(request.profileId)
                .lastOrNull {
                    it.profileId == request.profileId &&
                        it.granteeAccountId == request.granteeAccountId &&
                        it.status == GrantStatus.ACTIVE &&
                        !it.engagementId.isNullOrBlank()
                }
            val boundEngagementId = when {
                !request.engagementId.isNullOrBlank() && request.role == CareRole.EXTERNAL_HELPER ->
                    request.engagementId.trim()
                request.role == CareRole.EXTERNAL_HELPER ->
                    existingProfileGrant?.engagementId
                else -> null
            }

            val callPolicy = if (request.includeCallPolicy) {
                CallPolicy(
                    policyId = "call-policy-s02-${UUID.randomUUID()}",
                    allowedAudio = true,
                    allowedVideo = true,
                    canInitiate = true,
                    canReceive = true,
                    effectiveFromEpochMillis = nowEpochMillis - 1_000L,
                    expiresAtEpochMillis = expiresAt,
                    engagementId = boundEngagementId,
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
                engagementId = boundEngagementId,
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

        auditLog.add(
            0,
            AccessAuditEntry(
                auditId = "audit-fake-${UUID.randomUUID()}",
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                actorId = FakeAccessChecker.ACTOR_OWNER,
                targetType = "PROFILE",
                targetId = request.profileId,
                subjectAccountId = request.granteeAccountId,
                action = AccessAuditAction.GRANT_CREATED,
                scopes = profileScopes.keys.map { it.name },
                occurredAtEpochMillis = nextAuditTimestamp(nowEpochMillis),
            ),
        )
        return listGrants(request.profileId, request.householdId)
    }

    override suspend fun revokeSingleScope(grant: ProfileGrant, scope: CareScope): Result<Unit> {
        fakeAccessChecker.revokeScopes(grant.grantId, setOf(scope))
        auditLog.add(
            0,
            AccessAuditEntry(
                auditId = "audit-fake-${UUID.randomUUID()}",
                ownerAccountId = grant.ownerAccountId,
                actorId = grant.ownerAccountId,
                targetType = if (grant.grantId.startsWith("HOUSEHOLD__")) "HOUSEHOLD" else "PROFILE",
                targetId = grant.profileId,
                subjectAccountId = grant.granteeAccountId,
                action = AccessAuditAction.SCOPE_REVOKED,
                scopes = listOf(scope.name),
                occurredAtEpochMillis = nextAuditTimestamp(),
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun revokeCallPolicyOnly(grant: ProfileGrant): Result<Unit> {
        fakeAccessChecker.revokeCallPolicy(
            callerAccountId = grant.granteeAccountId,
            calleeAccountId = grant.ownerAccountId,
            profileId = grant.profileId,
        )
        auditLog.add(
            0,
            AccessAuditEntry(
                auditId = "audit-fake-${UUID.randomUUID()}",
                ownerAccountId = grant.ownerAccountId,
                actorId = grant.ownerAccountId,
                targetType = "PROFILE",
                targetId = grant.profileId,
                subjectAccountId = grant.granteeAccountId,
                action = AccessAuditAction.CALL_POLICY_REVOKED,
                occurredAtEpochMillis = nextAuditTimestamp(),
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun revokeFullGrant(grant: ProfileGrant): Result<Unit> {
        fakeAccessChecker.revokeGrant(grant.grantId)
        auditLog.add(
            0,
            AccessAuditEntry(
                auditId = "audit-fake-${UUID.randomUUID()}",
                ownerAccountId = grant.ownerAccountId,
                actorId = grant.ownerAccountId,
                targetType = if (grant.grantId.startsWith("HOUSEHOLD__")) "HOUSEHOLD" else "PROFILE",
                targetId = grant.profileId,
                subjectAccountId = grant.granteeAccountId,
                action = AccessAuditAction.GRANT_REVOKED,
                scopes = grant.scopes.keys.map { it.name },
                occurredAtEpochMillis = nextAuditTimestamp(),
            ),
        )
        return Result.success(Unit)
    }

    override suspend fun syncShiftReplacementAccess(
        profileId: String,
        engagementId: String?,
        oldHelperUid: String?,
        newHelperUid: String,
        shiftEffectiveFromEpochMillis: Long,
        shiftExpiresAtEpochMillis: Long,
        includeMedicationConfirm: Boolean,
        revokeOldHelperCallPolicy: Boolean,
    ): Result<C23AccessSyncSummary> {
        if (profileId.isBlank() || newHelperUid.isBlank()) {
            return Result.success(C23AccessSyncSummary())
        }
        val scopes = C23ShiftReplacementLogic.buildShiftScopedGrants(includeMedicationConfirm)
        val newCallPolicy = CallPolicy(
            policyId = "call-c23-${UUID.randomUUID()}",
            allowedAudio = true,
            allowedVideo = true,
            canInitiate = true,
            canReceive = true,
            effectiveFromEpochMillis = shiftEffectiveFromEpochMillis,
            expiresAtEpochMillis = shiftExpiresAtEpochMillis,
            engagementId = engagementId,
            isRevoked = false,
        )
        val grant = ProfileGrant(
            grantId = GrantTargetType.buildGrantDocId(GrantTargetType.PROFILE, profileId, newHelperUid),
            profileId = profileId,
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            granteeAccountId = newHelperUid,
            role = CareRole.EXTERNAL_HELPER,
            purpose = "Quyền thay ca giới hạn trong khung giờ (C23)",
            scopes = scopes,
            callPolicy = newCallPolicy,
            engagementId = engagementId,
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = shiftEffectiveFromEpochMillis,
            expiresAtEpochMillis = shiftExpiresAtEpochMillis,
            revision = 1L,
            updatedAtEpochMillis = nextAuditTimestamp(),
        )
        fakeAccessChecker.upsertGrant(grant, AccessChangeReason.GRANTED)
        auditLog.add(
            0,
            AccessAuditEntry(
                auditId = "audit-fake-${UUID.randomUUID()}",
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                actorId = FakeAccessChecker.ACTOR_OWNER,
                targetType = "PROFILE",
                targetId = profileId,
                subjectAccountId = newHelperUid,
                engagementId = engagementId,
                action = AccessAuditAction.GRANT_UPDATED,
                scopes = scopes.keys.map { it.name },
                occurredAtEpochMillis = nextAuditTimestamp(),
            ),
        )

        var oldRevoked = false
        if (revokeOldHelperCallPolicy && !oldHelperUid.isNullOrBlank() && oldHelperUid != newHelperUid) {
            fakeAccessChecker.revokeCallPolicy(
                callerAccountId = oldHelperUid,
                calleeAccountId = FakeAccessChecker.ACTOR_OWNER,
                profileId = profileId,
            )
            oldRevoked = true
            auditLog.add(
                0,
                AccessAuditEntry(
                    auditId = "audit-fake-${UUID.randomUUID()}",
                    ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                    actorId = FakeAccessChecker.ACTOR_OWNER,
                    targetType = "PROFILE",
                    targetId = profileId,
                    subjectAccountId = oldHelperUid,
                    engagementId = engagementId,
                    action = AccessAuditAction.CALL_POLICY_REVOKED,
                    occurredAtEpochMillis = nextAuditTimestamp(),
                ),
            )
        }
        return Result.success(
            C23AccessSyncSummary(
                grantSynced = true,
                newHelperCallPolicyGranted = true,
                oldHelperCallPolicyRevoked = oldRevoked,
            ),
        )
    }

    private fun nextAuditTimestamp(candidate: Long = System.currentTimeMillis()): Long {
        val latest = auditLog.maxOfOrNull { it.occurredAtEpochMillis } ?: 0L
        return maxOf(candidate, latest + 1L)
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

        val requestedEngagementId = request.engagementId
            ?.trim()
            ?.takeIf { it.isNotEmpty() && request.role == CareRole.EXTERNAL_HELPER }

        var effectiveEngagementId: String? = requestedEngagementId
        if (profileScopes.isNotEmpty()) {
            effectiveEngagementId = upsertGrantTransactionally(
                targetType = GrantTargetType.PROFILE,
                targetId = request.profileId,
                ownerUid = ownerUid,
                granteeUid = request.granteeAccountId,
                role = request.role,
                purpose = request.purpose,
                scopes = profileScopes,
                expiresAtEpochMillis = expiresAtMs,
                engagementId = requestedEngagementId,
                verifiedServerNowEpochMillis = nowEpochMillis,
            )
        }

        if (request.includeCallPolicy) {
            store.upsertCallPolicyWithEngagement(
                profileId = request.profileId,
                ownerUid = ownerUid,
                granteeUid = request.granteeAccountId,
                expiresAtEpochMillis = expiresAtMs,
                engagementId = effectiveEngagementId,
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

        runCatching {
            val allScopes = buildList {
                addAll(profileScopes.keys.map { it.name })
                if (request.includeInventoryScope) add(CareScope.HOUSEHOLD_INVENTORY.name)
            }
            store.appendAccessAudit(
                AccessAuditEntry(
                    auditId = "audit-c02-${UUID.randomUUID()}",
                    ownerAccountId = ownerUid,
                    actorId = ownerUid,
                    targetType = if (profileScopes.isNotEmpty() || request.includeCallPolicy) "PROFILE" else "HOUSEHOLD",
                    targetId = if (profileScopes.isNotEmpty() || request.includeCallPolicy) request.profileId else request.householdId,
                    subjectAccountId = request.granteeAccountId,
                    action = AccessAuditAction.GRANT_CREATED,
                    scopes = allScopes,
                    occurredAtEpochMillis = nowEpochMillis,
                ),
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
            runCatching {
                store.appendAccessAudit(
                    AccessAuditEntry(
                        auditId = "audit-scope-${UUID.randomUUID()}",
                        ownerAccountId = ownerUid,
                        actorId = ownerUid,
                        targetType = if (grant.grantId.startsWith("HOUSEHOLD__")) "HOUSEHOLD" else "PROFILE",
                        targetId = grant.profileId,
                        subjectAccountId = grant.granteeAccountId,
                        action = AccessAuditAction.SCOPE_REVOKED,
                        scopes = listOf(scope.name),
                        occurredAtEpochMillis = verifiedServerNow ?: System.currentTimeMillis(),
                    ),
                )
            }
            Unit
        }

    override suspend fun revokeCallPolicyOnly(grant: ProfileGrant): Result<Unit> = runStoreOp {
        val ownerUid = requireSignedInUid()
        store.revokeCallPolicyIfExists(grant.profileId, ownerUid, grant.granteeAccountId)
        runCatching {
            store.appendAccessAudit(
                AccessAuditEntry(
                    auditId = "audit-call-${UUID.randomUUID()}",
                    ownerAccountId = ownerUid,
                    actorId = ownerUid,
                    targetType = "PROFILE",
                    targetId = grant.profileId,
                    subjectAccountId = grant.granteeAccountId,
                    action = AccessAuditAction.CALL_POLICY_REVOKED,
                    occurredAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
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
        runCatching {
            store.appendAccessAudit(
                AccessAuditEntry(
                    auditId = "audit-revoke-${UUID.randomUUID()}",
                    ownerAccountId = ownerUid,
                    actorId = ownerUid,
                    targetType = if (grant.grantId.startsWith("HOUSEHOLD__")) "HOUSEHOLD" else "PROFILE",
                    targetId = grant.profileId,
                    subjectAccountId = grant.granteeAccountId,
                    action = AccessAuditAction.GRANT_REVOKED,
                    scopes = grant.scopes.keys.map { it.name },
                    occurredAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun listAccessAudits(
        profileId: String,
        householdId: String,
    ): Result<List<AccessAuditEntry>> = runStoreOp {
        val uid = requireSignedInUid()
        val targets = buildList {
            if (profileId.isNotBlank()) add(profileId.trim())
            val hh = householdId.trim()
            if (hh.isNotEmpty() && hh != profileId.trim()) add(hh)
        }
        store.listAccessAudits(targets, uid).sortedByDescending { it.occurredAtEpochMillis }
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
        engagementId: String? = null,
        effectiveFromEpochMillis: Long? = null,
        preserveStrongerExisting: Boolean = false,
        verifiedServerNowEpochMillis: Long? = null,
        onPreservedWithoutUpdate: (() -> Unit)? = null,
    ): String? {
        val docId = GrantTargetType.buildGrantDocId(targetType, targetId, granteeUid)
        var resolvedEngagementId: String? = engagementId?.trim()?.takeIf { it.isNotEmpty() }
        store.runTransaction { tx ->
            val existing = tx.getGrant(docId)
            if (existing == null) {
                tx.createGrantWithEngagement(
                    grantId = docId,
                    targetType = targetType,
                    targetId = targetId,
                    ownerUid = ownerUid,
                    granteeUid = granteeUid,
                    role = role,
                    purpose = purpose,
                    scopes = scopes,
                    expiresAtEpochMillis = expiresAtEpochMillis,
                    engagementId = resolvedEngagementId,
                    effectiveFromEpochMillis = effectiveFromEpochMillis,
                )
            } else {
                if (existing.ownerAccountId != ownerUid) {
                    throw ContractError.Forbidden("Only owner can update grant $docId")
                }
                val existingExpiresAt = existing.expiresAtEpochMillis
                val isUnexpiredExisting = when {
                    existingExpiresAt == null -> true
                    verifiedServerNowEpochMillis != null -> verifiedServerNowEpochMillis < existingExpiresAt
                    else -> false
                }
                val isActiveExisting = existing.status == GrantStatus.ACTIVE && isUnexpiredExisting
                val effectiveRole = if (preserveStrongerExisting && isActiveExisting &&
                    existing.role != CareRole.EXTERNAL_HELPER && existing.role != CareRole.VIEW_ONLY
                ) {
                    existing.role
                } else {
                    role
                }
                val hasTimedHistoricalScopes = existing.expiresAtEpochMillis != null &&
                    existing.scopes.keys.any { it in C23ShiftReplacementLogic.FORBIDDEN_HISTORICAL_SCOPES }
                val extendsTimedGrant = existing.expiresAtEpochMillis != null &&
                    (expiresAtEpochMillis == null || expiresAtEpochMillis > existing.expiresAtEpochMillis)
                if (preserveStrongerExisting && isActiveExisting && hasTimedHistoricalScopes && extendsTimedGrant) {
                    // Never strip active family permissions or extend TTL of timed historical scopes; leave untouched for S02 review.
                    onPreservedWithoutUpdate?.invoke()
                    resolvedEngagementId = existing.engagementId
                    return@runTransaction
                }
                val effectiveScopes = if (preserveStrongerExisting && isActiveExisting) {
                    buildMap<CareScope, Set<CareAction>> {
                        existing.scopes.forEach { (k, v) -> put(k, v) }
                        scopes.forEach { (k, v) -> put(k, (get(k).orEmpty() + v)) }
                    }
                } else {
                    scopes
                }
                val effectiveExpiresAt = if (preserveStrongerExisting && isActiveExisting) {
                    when {
                        existing.expiresAtEpochMillis == null -> null
                        expiresAtEpochMillis == null -> null
                        else -> maxOf(existing.expiresAtEpochMillis, expiresAtEpochMillis)
                    }
                } else {
                    expiresAtEpochMillis
                }
                val effectiveFrom = if (
                    preserveStrongerExisting &&
                    isActiveExisting &&
                    effectiveFromEpochMillis != null &&
                    existing.effectiveFromEpochMillis > 0L
                ) {
                    minOf(existing.effectiveFromEpochMillis, effectiveFromEpochMillis)
                } else {
                    effectiveFromEpochMillis
                }
                // Preserve active EXTERNAL_HELPER engagement binding when S02 re-grants mid-engagement (Item 2).
                resolvedEngagementId = when {
                    !engagementId.isNullOrBlank() && effectiveRole == CareRole.EXTERNAL_HELPER -> engagementId.trim()
                    targetType == GrantTargetType.PROFILE &&
                        effectiveRole == CareRole.EXTERNAL_HELPER &&
                        isActiveExisting &&
                        !existing.engagementId.isNullOrBlank() -> existing.engagementId
                    else -> null
                }
                tx.updateGrantUpsertWithEngagement(
                    grantId = docId,
                    role = effectiveRole,
                    purpose = purpose,
                    scopes = effectiveScopes,
                    expiresAtEpochMillis = effectiveExpiresAt,
                    nextRevision = existing.revision + 1L,
                    engagementId = resolvedEngagementId,
                    effectiveFromEpochMillis = effectiveFrom,
                )
            }
        }
        return resolvedEngagementId
    }

    override suspend fun syncShiftReplacementAccess(
        profileId: String,
        engagementId: String?,
        oldHelperUid: String?,
        newHelperUid: String,
        shiftEffectiveFromEpochMillis: Long,
        shiftExpiresAtEpochMillis: Long,
        includeMedicationConfirm: Boolean,
        revokeOldHelperCallPolicy: Boolean,
    ): Result<C23AccessSyncSummary> = runStoreOp {
        val uid = requireSignedInUid()
        if (profileId.isBlank() || newHelperUid.isBlank()) {
            return@runStoreOp C23AccessSyncSummary()
        }
        // Only the profile owner can mutate profile_grants and call_policies under Firestore Rules.
        val isOwner = store.runTransaction { tx ->
            tx.getTarget("profiles", profileId)?.ownerAccountId == uid
        }
        if (!isOwner) {
            return@runStoreOp C23AccessSyncSummary()
        }

        val scopes = C23ShiftReplacementLogic.buildShiftScopedGrants(includeMedicationConfirm)
        val cleanEng = engagementId?.trim()?.takeIf { it.isNotEmpty() }
        var grantSynced = false
        var newCallGranted = false
        if (newHelperUid != uid) {
            val verifiedServerNow = serverTimeProvider.currentServerTimeMillis(uid)
                ?: throw ContractError.Network(
                    "Unable to verify server time before synchronizing shift replacement access",
                )
            var skippedDueToTimedHistorical = false
            upsertGrantTransactionally(
                targetType = GrantTargetType.PROFILE,
                targetId = profileId,
                ownerUid = uid,
                granteeUid = newHelperUid,
                role = CareRole.EXTERNAL_HELPER,
                purpose = "C23 shift-bounded replacement access",
                scopes = scopes,
                expiresAtEpochMillis = shiftExpiresAtEpochMillis,
                engagementId = cleanEng,
                effectiveFromEpochMillis = shiftEffectiveFromEpochMillis,
                preserveStrongerExisting = true,
                verifiedServerNowEpochMillis = verifiedServerNow,
                onPreservedWithoutUpdate = { skippedDueToTimedHistorical = true },
            )
            grantSynced = !skippedDueToTimedHistorical
            val existingCallPolicy = store.loadCallPoliciesByCaller(profileId, uid)[newHelperUid]
            val mergedCallWindow = mergeShiftCallPolicyWindow(
                existing = existingCallPolicy,
                shiftEffectiveFromEpochMillis = shiftEffectiveFromEpochMillis,
                shiftExpiresAtEpochMillis = shiftExpiresAtEpochMillis,
                shiftEngagementId = cleanEng,
                verifiedServerNowEpochMillis = verifiedServerNow,
            )
            store.upsertCallPolicyWithEngagement(
                profileId = profileId,
                ownerUid = uid,
                granteeUid = newHelperUid,
                expiresAtEpochMillis = mergedCallWindow.expiresAtEpochMillis,
                engagementId = mergedCallWindow.engagementId,
                effectiveFromEpochMillis = mergedCallWindow.effectiveFromEpochMillis,
            )
            newCallGranted = true
            if (grantSynced) store.appendAccessAudit(
                AccessAuditEntry(
                    auditId = "audit-${UUID.randomUUID()}",
                    ownerAccountId = uid,
                    actorId = uid,
                    targetType = "PROFILE",
                    targetId = profileId,
                    subjectAccountId = newHelperUid,
                    engagementId = cleanEng,
                    action = AccessAuditAction.GRANT_UPDATED,
                    scopes = scopes.keys.map { it.name },
                    occurredAtEpochMillis = verifiedServerNow,
                ),
            )
        }

        var oldCallRevoked = false
        if (revokeOldHelperCallPolicy &&
            !oldHelperUid.isNullOrBlank() &&
            oldHelperUid != newHelperUid &&
            oldHelperUid != uid
        ) {
            store.revokeCallPolicyIfExists(
                profileId = profileId,
                ownerUid = uid,
                granteeUid = oldHelperUid,
            )
            oldCallRevoked = true
            store.appendAccessAudit(
                AccessAuditEntry(
                    auditId = "audit-${UUID.randomUUID()}",
                    ownerAccountId = uid,
                    actorId = uid,
                    targetType = "PROFILE",
                    targetId = profileId,
                    subjectAccountId = oldHelperUid,
                    engagementId = cleanEng,
                    action = AccessAuditAction.CALL_POLICY_REVOKED,
                    occurredAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }

        C23AccessSyncSummary(
            grantSynced = grantSynced,
            newHelperCallPolicyGranted = newCallGranted,
            oldHelperCallPolicyRevoked = oldCallRevoked,
        )
    }

    private data class MergedCallPolicyWindow(
        val effectiveFromEpochMillis: Long,
        val expiresAtEpochMillis: Long?,
        val engagementId: String?,
    )

    /**
     * Computes the effective call-policy window for a C23 shift replacement:
     * - When [existing] is active (not revoked) and unexpired at [verifiedServerNowEpochMillis],
     *   widens `[effectiveFrom, expiresAt]` so permanent/broader callers (e.g. family caregivers)
     *   never lose calling before or after the shift, and never binds an unbounded policy to [shiftEngagementId].
     * - When [existing] is absent, revoked, or already expired at [verifiedServerNowEpochMillis],
     *   applies the exact shift-bounded window `[shiftEffectiveFromEpochMillis, shiftExpiresAtEpochMillis]`.
     */
    private fun mergeShiftCallPolicyWindow(
        existing: CallPolicy?,
        shiftEffectiveFromEpochMillis: Long,
        shiftExpiresAtEpochMillis: Long,
        shiftEngagementId: String?,
        verifiedServerNowEpochMillis: Long,
    ): MergedCallPolicyWindow {
        if (existing == null || existing.isRevoked) {
            return MergedCallPolicyWindow(
                effectiveFromEpochMillis = shiftEffectiveFromEpochMillis,
                expiresAtEpochMillis = shiftExpiresAtEpochMillis,
                engagementId = shiftEngagementId,
            )
        }
        val existingExpiresAt = existing.expiresAtEpochMillis
        if (existingExpiresAt != null && verifiedServerNowEpochMillis >= existingExpiresAt) {
            return MergedCallPolicyWindow(
                effectiveFromEpochMillis = shiftEffectiveFromEpochMillis,
                expiresAtEpochMillis = shiftExpiresAtEpochMillis,
                engagementId = shiftEngagementId,
            )
        }
        val mergedEffectiveFrom = if (existing.effectiveFromEpochMillis > 0L) {
            minOf(existing.effectiveFromEpochMillis, shiftEffectiveFromEpochMillis)
        } else {
            minOf(verifiedServerNowEpochMillis, shiftEffectiveFromEpochMillis)
        }
        val mergedExpiresAt = when (existingExpiresAt) {
            null -> null
            else -> maxOf(existingExpiresAt, shiftExpiresAtEpochMillis)
        }
        // Keep engagementId null for non-engagement policies (e.g. family members) so closing the shift engagement
        // never revokes their permanent calling capability.
        val mergedEngagementId = existing.engagementId
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { shiftEngagementId ?: it }
        return MergedCallPolicyWindow(
            effectiveFromEpochMillis = mergedEffectiveFrom,
            expiresAtEpochMillis = mergedExpiresAt,
            engagementId = mergedEngagementId,
        )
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
                    ) = createGrantWithEngagement(
                        grantId, targetType, targetId, ownerUid, granteeUid, role, purpose, scopes, expiresAtEpochMillis, null,
                    )

                    override fun createGrantWithEngagement(
                        grantId: String,
                        targetType: GrantTargetType,
                        targetId: String,
                        ownerUid: String,
                        granteeUid: String,
                        role: CareRole,
                        purpose: String,
                        scopes: Map<CareScope, Set<CareAction>>,
                        expiresAtEpochMillis: Long?,
                        engagementId: String?,
                        effectiveFromEpochMillis: Long?,
                    ) {
                        val ref = db.collection(COLLECTION_PROFILE_GRANTS).document(grantId)
                        val payload = linkedMapOf<String, Any?>(
                            FIELD_TARGET_TYPE to targetType.name,
                            FIELD_PROFILE_ID to targetId,
                            FIELD_OWNER_ID to ownerUid,
                            FIELD_GRANTEE_ID to granteeUid,
                            FIELD_ROLE to role.name,
                            FIELD_PURPOSE to purpose,
                            FIELD_STATUS to GrantStatus.ACTIVE.name,
                            FIELD_SCOPES to encodeScopes(scopes),
                            FIELD_EFFECTIVE_FROM to (effectiveFromEpochMillis?.let { Timestamp(Date(it)) } ?: FieldValue.serverTimestamp()),
                            FIELD_EXPIRES_AT to expiresAtEpochMillis?.let { Timestamp(Date(it)) },
                            FIELD_REVISION to 1L,
                            FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                        )
                        if (!engagementId.isNullOrBlank() && targetType == GrantTargetType.PROFILE) {
                            payload["engagementId"] = engagementId.trim()
                        }
                        tx.set(ref, payload)
                    }

                    override fun updateGrantUpsert(
                        grantId: String,
                        role: CareRole,
                        purpose: String,
                        scopes: Map<CareScope, Set<CareAction>>,
                        expiresAtEpochMillis: Long?,
                        nextRevision: Long,
                    ) = updateGrantUpsertWithEngagement(
                        grantId, role, purpose, scopes, expiresAtEpochMillis, nextRevision, null,
                    )

                    override fun updateGrantUpsertWithEngagement(
                        grantId: String,
                        role: CareRole,
                        purpose: String,
                        scopes: Map<CareScope, Set<CareAction>>,
                        expiresAtEpochMillis: Long?,
                        nextRevision: Long,
                        engagementId: String?,
                        effectiveFromEpochMillis: Long?,
                    ) {
                        val ref = db.collection(COLLECTION_PROFILE_GRANTS).document(grantId)
                        val payload = linkedMapOf<String, Any?>(
                            FIELD_ROLE to role.name,
                            FIELD_PURPOSE to purpose,
                            FIELD_STATUS to GrantStatus.ACTIVE.name,
                            FIELD_SCOPES to encodeScopes(scopes),
                            "pairedDeviceId" to null,
                            "pairedPreviousSharedAssetsActions" to null,
                            "engagementId" to engagementId?.trim()?.takeIf { it.isNotEmpty() },
                            FIELD_EFFECTIVE_FROM to (effectiveFromEpochMillis?.let { Timestamp(Date(it)) } ?: FieldValue.serverTimestamp()),
                            FIELD_EXPIRES_AT to expiresAtEpochMillis?.let { Timestamp(Date(it)) },
                            FIELD_REVISION to nextRevision,
                            FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                        )
                        tx.update(ref, payload)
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
            val snap = query.get(Source.SERVER).await()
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
                    engagementId = doc.getString("engagementId")?.takeIf { it.isNotBlank() },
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
    ) = upsertCallPolicyWithEngagement(profileId, ownerUid, granteeUid, expiresAtEpochMillis, null)

    override suspend fun upsertCallPolicyWithEngagement(
        profileId: String,
        ownerUid: String,
        granteeUid: String,
        expiresAtEpochMillis: Long?,
        engagementId: String?,
        effectiveFromEpochMillis: Long?,
    ) {
        val docId = buildCallPolicyDocId(profileId, granteeUid, ownerUid)
        val ref = firestore.collection(COLLECTION_CALL_POLICIES).document(docId)
        val effectiveFromValue: Any = effectiveFromEpochMillis?.let { Timestamp(Date(it)) } ?: FieldValue.serverTimestamp()
        val expiresAt = expiresAtEpochMillis?.let { Timestamp(Date(it)) }
        val cleanEng = engagementId?.trim()?.takeIf { it.isNotEmpty() }
        val existing = runCatching { ref.get(Source.SERVER).await() }.getOrNull()

        if (existing == null || !existing.exists()) {
            val payload = linkedMapOf<String, Any?>(
                FIELD_OWNER_ID to ownerUid,
                FIELD_PROFILE_ID to profileId,
                FIELD_CALLER_ID to granteeUid,
                FIELD_CALLEE_ID to ownerUid,
                "allowedAudio" to true,
                "allowedVideo" to true,
                "canInitiate" to true,
                "canReceive" to true,
                FIELD_IS_REVOKED to false,
                FIELD_EFFECTIVE_FROM to effectiveFromValue,
                FIELD_EXPIRES_AT to expiresAt,
                FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
            )
            if (cleanEng != null) payload["engagementId"] = cleanEng
            ref.set(payload).await()
        } else {
            val preservedEng = cleanEng ?: existing.getString("engagementId")
                ?.takeIf { existing.getBoolean(FIELD_IS_REVOKED) != true && it.isNotBlank() }
            ref.update(
                linkedMapOf<String, Any?>(
                    FIELD_IS_REVOKED to false,
                    "engagementId" to preservedEng,
                    FIELD_EFFECTIVE_FROM to effectiveFromValue,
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

    override suspend fun appendAccessAudit(entry: AccessAuditEntry) {
        val payload = linkedMapOf<String, Any>(
            "auditId" to entry.auditId,
            FIELD_OWNER_ID to entry.ownerAccountId,
            "actorId" to entry.actorId,
            FIELD_TARGET_TYPE to entry.targetType,
            "targetId" to entry.targetId,
            "action" to entry.action.name,
            "scopes" to entry.scopes.take(16),
            "occurredAt" to FieldValue.serverTimestamp(),
        )
        if (entry.subjectAccountId.isNotBlank()) {
            payload["subjectAccountId"] = entry.subjectAccountId
        }
        entry.deviceId?.takeIf { it.isNotBlank() }?.let { payload["deviceId"] = it }
        entry.engagementId?.takeIf { it.isNotBlank() }?.let { payload["engagementId"] = it }
        firestore.collection(COLLECTION_ACCESS_AUDITS)
            .document(entry.auditId)
            .set(payload)
            .await()
    }

    override suspend fun listAccessAudits(
        targetIds: List<String>,
        actorUid: String,
    ): List<AccessAuditEntry> {
        val targetSet = targetIds.filter { it.isNotBlank() }.toSet()
        val collected = linkedMapOf<String, AccessAuditEntry>()
        val queries = listOf(
            firestore.collection(COLLECTION_ACCESS_AUDITS)
                .whereEqualTo(FIELD_OWNER_ID, actorUid),
            firestore.collection(COLLECTION_ACCESS_AUDITS)
                .whereEqualTo("actorId", actorUid),
        )
        for (q in queries) {
            // Propagate network/permission errors so S02 shows an error state instead of fake empty state (#129).
            val snap = q.get(Source.SERVER).await()
            for (doc in snap.documents) {
                val parsed = doc.toAccessAuditEntry() ?: continue
                if (targetSet.isEmpty() || parsed.targetId in targetSet) {
                    collected[parsed.auditId] = parsed
                }
            }
        }
        val entries = collected.values.sortedByDescending { it.occurredAtEpochMillis }
        val subjectUids = entries.mapNotNull { it.subjectAccountId.takeIf { uid -> uid.isNotBlank() } }.distinct().take(20)
        val namesByUid = linkedMapOf<String, String>()
        for (uid in subjectUids) {
            // Best-effort client-side display name enrichment from user_directory (never persisted to access_audits).
            val name = runCatching {
                firestore.collection("user_directory").document(uid).get().await().getString("displayName")
            }.getOrNull()?.trim()
            if (!name.isNullOrEmpty()) namesByUid[uid] = name
        }
        return entries.map { entry ->
            val resolved = namesByUid[entry.subjectAccountId]
            if (resolved != null) entry.copy(subjectDisplayName = resolved) else entry
        }
    }

    private fun DocumentSnapshot.toAccessAuditEntry(): AccessAuditEntry? {
        val ownerId = getString(FIELD_OWNER_ID) ?: return null
        val actorId = getString("actorId") ?: return null
        val rawAction = getString("action") ?: return null
        val action = AccessAuditAction.entries.firstOrNull { it.name == rawAction } ?: return null
        val targetType = getString(FIELD_TARGET_TYPE) ?: "PROFILE"
        val targetId = getString("targetId") ?: getString(FIELD_PROFILE_ID).orEmpty()
        val subject = getString("subjectAccountId") ?: getString("pairedAccountId").orEmpty()
        val scopes = (get("scopes") as? Iterable<*>)?.mapNotNull { it?.toString() }.orEmpty()
        val occurredAt = readEpochMillis("occurredAt") ?: 0L
        return AccessAuditEntry(
            auditId = getString("auditId") ?: id,
            ownerAccountId = ownerId,
            actorId = actorId,
            targetType = targetType,
            targetId = targetId,
            subjectAccountId = subject,
            deviceId = getString("deviceId"),
            engagementId = getString("engagementId"),
            action = action,
            scopes = scopes,
            occurredAtEpochMillis = occurredAt,
        )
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
        const val COLLECTION_ACCESS_AUDITS = "access_audits"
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
