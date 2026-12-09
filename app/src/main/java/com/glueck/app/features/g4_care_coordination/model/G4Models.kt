package com.glueck.app.features.g4_care_coordination.model

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ProfileGrant

/**
 * Explicitly separates health-data sharing, household inventory, and 1-1 call permissions
 * in S02 so CallPolicy is never conflated with medical record access.
 */
enum class GrantCategory {
    MEDICAL_CARE,
    HOUSEHOLD_INVENTORY,
    CALL_ONLY,
}

enum class InviteStatus {
    PENDING,
    ACCEPTED,
    REVOKED,
    EXPIRED,
}

data class CareInvite(
    val inviteId: String,
    val profileId: String,
    val inviteeAccountId: String,
    val inviteeLabel: String,
    val role: CareRole,
    val category: GrantCategory,
    val purpose: String,
    val scopes: Map<CareScope, Set<CareAction>>,
    val ttlHours: Int?,
    val includeCallPolicy: Boolean,
    val status: InviteStatus,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long?,
)

data class CallPolicyBinding(
    val callerAccountId: String,
    val calleeAccountId: String,
    val policy: CallPolicy,
)

data class AccessSharingSnapshot(
    val profileId: String,
    val canManage: Boolean,
    val grants: List<ProfileGrant>,
    val invites: List<CareInvite>,
    val callPolicies: List<CallPolicyBinding>,
)

enum class CareTaskStatus {
    TODO,
    IN_PROGRESS,
    DONE,
}

data class CareTaskItem(
    val taskId: String,
    val profileId: String,
    val title: String,
    val assigneeId: String,
    val dueAtLabel: String,
    val status: CareTaskStatus,
    val updatedAtEpochMillis: Long,
)

/**
 * Immutable, append-only shift handoff entry for S09 (C09).
 * Existing entries cannot be edited or deleted once recorded.
 */
data class HandoffEntry(
    val entryId: String,
    val profileId: String,
    val authorId: String,
    val summary: String,
    val sourceLabel: String,
    val createdAtEpochMillis: Long,
)

data class CarePlanSnapshot(
    val profileId: String,
    val canWrite: Boolean,
    val tasks: List<CareTaskItem>,
    val handoffs: List<HandoffEntry>,
)

enum class EngagementStatus {
    PROPOSED,
    ACTIVE,
    PAUSED,
    CLOSED,
}

enum class ShiftStatus {
    SCHEDULED,
    IN_PROGRESS,
    COMPLETED,
    NEEDS_REPLACEMENT,
}

data class SupportShift(
    val shiftId: String,
    val engagementId: String,
    val title: String,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val startLabel: String,
    val endLabel: String,
    val assignedToAccountId: String,
    val status: ShiftStatus,
)

data class SupportEngagement(
    val engagementId: String,
    val householdId: String,
    val profileId: String,
    val helperId: String,
    val helperName: String,
    val proposalVersion: Int,
    val status: EngagementStatus,
    val notes: String,
    val shifts: List<SupportShift>,
)

enum class AssetStatus {
    AVAILABLE,
    RESERVED,
    CHECKED_OUT,
    MAINTENANCE,
}

enum class AssetCondition {
    GOOD,
    FAIR,
    NEEDS_CHECK,
}

data class AssetCustodyEvent(
    val eventId: String,
    val assetId: String,
    val actorId: String,
    val actionLabel: String,
    val condition: AssetCondition,
    val note: String,
    val occurredAtEpochMillis: Long,
)

data class SharedAsset(
    val assetId: String,
    val householdId: String,
    val name: String,
    val qrCode: String,
    val currentHolderId: String?,
    val reservedById: String?,
    val condition: AssetCondition,
    val status: AssetStatus,
    val custodyLog: List<AssetCustodyEvent>,
)

enum class ReplacementStatus {
    OPEN,
    PENDING_CONFIRMATION,
    ACCEPTED,
    DECLINED,
    CANCELLED,
}

data class ShiftReplacementRequest(
    val requestId: String,
    val engagementId: String,
    val shiftId: String,
    val shiftTitle: String,
    val shiftTimeLabel: String,
    val requestedBy: String,
    val candidateHelperId: String,
    val reason: String,
    val status: ReplacementStatus,
    val updatedAtEpochMillis: Long,
)

interface AccessManagementRepository {
    suspend fun loadAccessSnapshot(actorId: String, profileId: String): Result<AccessSharingSnapshot>

    suspend fun createInviteAndGrant(
        actorId: String,
        profileId: String,
        inviteeAccountId: String,
        inviteeLabel: String,
        role: CareRole,
        category: GrantCategory,
        purpose: String,
        scopes: Map<CareScope, Set<CareAction>>,
        ttlHours: Int?,
        includeCallPolicy: Boolean,
    ): Result<ProfileGrant?>

    suspend fun revokeScope(actorId: String, profileId: String, grantId: String, scope: CareScope): Result<Unit>

    suspend fun revokeGrant(actorId: String, profileId: String, grantId: String): Result<Unit>

    suspend fun grantStandaloneCallPolicy(
        actorId: String,
        profileId: String,
        calleeAccountId: String,
        ttlHours: Int?,
    ): Result<Unit>

    suspend fun revokeCallPolicy(
        actorId: String,
        profileId: String,
        calleeAccountId: String,
    ): Result<Unit>
}

interface CareTasksHandoffRepository {
    suspend fun loadCarePlan(actorId: String, profileId: String): Result<CarePlanSnapshot>

    suspend fun cycleTaskStatus(actorId: String, profileId: String, taskId: String): Result<CareTaskItem>

    suspend fun addTask(
        actorId: String,
        profileId: String,
        title: String,
        assigneeId: String,
        dueAtLabel: String,
    ): Result<CareTaskItem>

    /** Append-only: adds a new handoff entry without mutating or deleting prior entries. */
    suspend fun appendHandoff(
        actorId: String,
        profileId: String,
        summary: String,
        sourceLabel: String,
    ): Result<HandoffEntry>
}

interface SupportEngagementRepository {
    suspend fun listEngagements(actorId: String): Result<List<SupportEngagement>>

    suspend fun loadEngagement(actorId: String, engagementId: String): Result<SupportEngagement>

    suspend fun updateEngagementStatus(
        actorId: String,
        engagementId: String,
        status: EngagementStatus,
    ): Result<SupportEngagement>

    suspend fun addShift(
        actorId: String,
        engagementId: String,
        title: String,
        startEpochMillis: Long,
        endEpochMillis: Long,
        startLabel: String,
        endLabel: String,
        assignedToAccountId: String,
    ): Result<SupportShift>
}

interface SharedAssetRepository {
    suspend fun loadAssets(actorId: String, householdId: String): Result<List<SharedAsset>>

    suspend fun reserveAsset(actorId: String, householdId: String, assetId: String): Result<SharedAsset>

    suspend fun simulateQrHandover(
        actorId: String,
        householdId: String,
        qrCode: String,
        condition: AssetCondition,
        note: String,
    ): Result<SharedAsset>
}

interface ShiftReplacementRepository {
    suspend fun loadReplacements(actorId: String, requestId: String?): Result<List<ShiftReplacementRequest>>

    suspend fun createReplacementRequest(
        actorId: String,
        engagementId: String,
        shiftId: String,
        shiftTitle: String,
        shiftTimeLabel: String,
        candidateHelperId: String,
        reason: String,
    ): Result<ShiftReplacementRequest>

    suspend fun respondToReplacement(
        actorId: String,
        requestId: String,
        accept: Boolean,
    ): Result<ShiftReplacementRequest>

    suspend fun cancelReplacement(actorId: String, requestId: String): Result<ShiftReplacementRequest>
}
