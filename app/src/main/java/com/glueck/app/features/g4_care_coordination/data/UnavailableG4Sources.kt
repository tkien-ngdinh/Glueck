package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.features.g4_care_coordination.model.AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.model.AccessSharingSnapshot
import com.glueck.app.features.g4_care_coordination.model.AssetCondition
import com.glueck.app.features.g4_care_coordination.model.CarePlanSnapshot
import com.glueck.app.features.g4_care_coordination.model.CareTaskItem
import com.glueck.app.features.g4_care_coordination.model.CareTasksHandoffRepository
import com.glueck.app.features.g4_care_coordination.model.EngagementStatus
import com.glueck.app.features.g4_care_coordination.model.GrantCategory
import com.glueck.app.features.g4_care_coordination.model.HandoffEntry
import com.glueck.app.features.g4_care_coordination.model.SharedAsset
import com.glueck.app.features.g4_care_coordination.model.SharedAssetRepository
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRepository
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRequest
import com.glueck.app.features.g4_care_coordination.model.SupportEngagement
import com.glueck.app.features.g4_care_coordination.model.SupportEngagementRepository
import com.glueck.app.features.g4_care_coordination.model.SupportShift

private fun <T> unavailable(feature: String): Result<T> =
    Result.failure(ContractError.NotFound("$feature is not configured for this data mode"))

internal object UnavailableAccessManagementRepository : AccessManagementRepository {
    override suspend fun loadAccessSnapshot(actorId: String, profileId: String): Result<AccessSharingSnapshot> =
        unavailable("C02 AccessManagementRepository")

    override suspend fun createInviteAndGrant(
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
    ): Result<ProfileGrant?> = unavailable("C02 AccessManagementRepository")

    override suspend fun revokeScope(
        actorId: String,
        profileId: String,
        grantId: String,
        scope: CareScope,
    ): Result<Unit> = unavailable("C02 AccessManagementRepository")

    override suspend fun revokeGrant(actorId: String, profileId: String, grantId: String): Result<Unit> =
        unavailable("C02 AccessManagementRepository")

    override suspend fun grantStandaloneCallPolicy(
        actorId: String,
        profileId: String,
        calleeAccountId: String,
        ttlHours: Int?,
    ): Result<Unit> = unavailable("C02 AccessManagementRepository")

    override suspend fun revokeCallPolicy(
        actorId: String,
        profileId: String,
        calleeAccountId: String,
    ): Result<Unit> = unavailable("C02 AccessManagementRepository")
}

internal object UnavailableCareTasksHandoffRepository : CareTasksHandoffRepository {
    override suspend fun loadCarePlan(actorId: String, profileId: String): Result<CarePlanSnapshot> =
        unavailable("C09 CareTasksHandoffRepository")

    override suspend fun cycleTaskStatus(
        actorId: String,
        profileId: String,
        taskId: String,
    ): Result<CareTaskItem> = unavailable("C09 CareTasksHandoffRepository")

    override suspend fun addTask(
        actorId: String,
        profileId: String,
        title: String,
        assigneeId: String,
        dueAtLabel: String,
    ): Result<CareTaskItem> = unavailable("C09 CareTasksHandoffRepository")

    override suspend fun appendHandoff(
        actorId: String,
        profileId: String,
        summary: String,
        sourceLabel: String,
    ): Result<HandoffEntry> = unavailable("C09 CareTasksHandoffRepository")
}

internal object UnavailableSupportEngagementRepository : SupportEngagementRepository {
    override suspend fun listEngagements(actorId: String): Result<List<SupportEngagement>> =
        unavailable("C10 SupportEngagementRepository")

    override suspend fun loadEngagement(actorId: String, engagementId: String): Result<SupportEngagement> =
        unavailable("C10 SupportEngagementRepository")

    override suspend fun updateEngagementStatus(
        actorId: String,
        engagementId: String,
        status: EngagementStatus,
    ): Result<SupportEngagement> = unavailable("C10 SupportEngagementRepository")

    override suspend fun addShift(
        actorId: String,
        engagementId: String,
        title: String,
        startEpochMillis: Long,
        endEpochMillis: Long,
        startLabel: String,
        endLabel: String,
        assignedToAccountId: String,
    ): Result<SupportShift> = unavailable("C10 SupportEngagementRepository")
}

internal object UnavailableSharedAssetRepository : SharedAssetRepository {
    override suspend fun loadAssets(actorId: String, householdId: String): Result<List<SharedAsset>> =
        unavailable("C22 SharedAssetRepository")

    override suspend fun reserveAsset(
        actorId: String,
        householdId: String,
        assetId: String,
    ): Result<SharedAsset> = unavailable("C22 SharedAssetRepository")

    override suspend fun simulateQrHandover(
        actorId: String,
        householdId: String,
        qrCode: String,
        condition: AssetCondition,
        note: String,
    ): Result<SharedAsset> = unavailable("C22 SharedAssetRepository")
}

internal object UnavailableShiftReplacementRepository : ShiftReplacementRepository {
    override suspend fun loadReplacements(
        actorId: String,
        requestId: String?,
    ): Result<List<ShiftReplacementRequest>> = unavailable("C23 ShiftReplacementRepository")

    override suspend fun createReplacementRequest(
        actorId: String,
        engagementId: String,
        shiftId: String,
        shiftTitle: String,
        shiftTimeLabel: String,
        candidateHelperId: String,
        reason: String,
    ): Result<ShiftReplacementRequest> = unavailable("C23 ShiftReplacementRepository")

    override suspend fun respondToReplacement(
        actorId: String,
        requestId: String,
        accept: Boolean,
    ): Result<ShiftReplacementRequest> = unavailable("C23 ShiftReplacementRepository")

    override suspend fun cancelReplacement(
        actorId: String,
        requestId: String,
    ): Result<ShiftReplacementRequest> = unavailable("C23 ShiftReplacementRepository")
}
