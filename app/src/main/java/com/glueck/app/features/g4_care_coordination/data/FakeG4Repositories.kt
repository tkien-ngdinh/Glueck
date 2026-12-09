package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangeReason
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.features.g4_care_coordination.model.AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.model.AccessSharingSnapshot
import com.glueck.app.features.g4_care_coordination.model.AssetCondition
import com.glueck.app.features.g4_care_coordination.model.AssetCustodyEvent
import com.glueck.app.features.g4_care_coordination.model.AssetStatus
import com.glueck.app.features.g4_care_coordination.model.CallPolicyBinding
import com.glueck.app.features.g4_care_coordination.model.CareInvite
import com.glueck.app.features.g4_care_coordination.model.CarePlanSnapshot
import com.glueck.app.features.g4_care_coordination.model.CareTaskItem
import com.glueck.app.features.g4_care_coordination.model.CareTaskStatus
import com.glueck.app.features.g4_care_coordination.model.CareTasksHandoffRepository
import com.glueck.app.features.g4_care_coordination.model.EngagementStatus
import com.glueck.app.features.g4_care_coordination.model.GrantCategory
import com.glueck.app.features.g4_care_coordination.model.HandoffEntry
import com.glueck.app.features.g4_care_coordination.model.InviteStatus
import com.glueck.app.features.g4_care_coordination.model.ReplacementStatus
import com.glueck.app.features.g4_care_coordination.model.SharedAsset
import com.glueck.app.features.g4_care_coordination.model.SharedAssetRepository
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRepository
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRequest
import com.glueck.app.features.g4_care_coordination.model.ShiftStatus
import com.glueck.app.features.g4_care_coordination.model.SupportEngagement
import com.glueck.app.features.g4_care_coordination.model.SupportEngagementRepository
import com.glueck.app.features.g4_care_coordination.model.SupportShift
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val ONE_HOUR_MILLIS = 3_600_000L

@Singleton
class FakeAccessManagementRepository internal constructor(
    private val accessChecker: FakeAccessChecker,
    private val clock: () -> Long,
) : AccessManagementRepository {

    @Inject
    constructor(accessChecker: FakeAccessChecker) : this(
        accessChecker = accessChecker,
        clock = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()
    private val seq = AtomicLong(0L)
    private val invites = mutableListOf<CareInvite>()

    init {
        val now = clock()
        invites.add(
            CareInvite(
                inviteId = "invite-demo-01",
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                inviteeAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                inviteeLabel = "Cô Nguyễn Thị Lan",
                role = CareRole.EXTERNAL_HELPER,
                category = GrantCategory.MEDICAL_CARE,
                purpose = "Hỗ trợ ca chăm sóc buổi sáng (7 ngày)",
                scopes = mapOf(
                    CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
                    CareScope.SUPPORT_SHIFTS to setOf(CareAction.READ, CareAction.WRITE),
                ),
                ttlHours = 168,
                includeCallPolicy = true,
                status = InviteStatus.ACCEPTED,
                createdAtEpochMillis = now - 24 * ONE_HOUR_MILLIS,
                expiresAtEpochMillis = now + 144 * ONE_HOUR_MILLIS,
            ),
        )
    }

    override suspend fun loadAccessSnapshot(
        actorId: String,
        profileId: String,
    ): Result<AccessSharingSnapshot> {
        val readDecision = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.READ,
        )
        if (readDecision.isFailure) {
            return Result.failure(readDecision.exceptionOrNull()!!)
        }
        val canManage = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        ).isSuccess

        val grants = accessChecker.listGrantsForProfile(profileId)
        val callPolicies = accessChecker.listCallPoliciesForActor(actorId)
            .map { (caller, callee, policy) -> CallPolicyBinding(caller, callee, policy) }
        val profileInvites = mutex.withLock {
            invites.filter { it.profileId == profileId }.toList()
        }
        return Result.success(
            AccessSharingSnapshot(
                profileId = profileId,
                canManage = canManage,
                grants = grants,
                invites = profileInvites,
                callPolicies = callPolicies,
            ),
        )
    }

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
    ): Result<ProfileGrant?> {
        val manageCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        )
        if (manageCheck.isFailure) {
            return Result.failure(manageCheck.exceptionOrNull()!!)
        }
        if (inviteeAccountId.isBlank() || inviteeLabel.isBlank()) {
            return Result.failure(ContractError.Forbidden("Invitee account and label are required"))
        }

        val now = clock()
        val expiresAt = ttlHours?.takeIf { it > 0 }?.let { now + it * ONE_HOUR_MILLIS }
        val idNum = seq.incrementAndGet()

        val effectiveScopes = when (category) {
            GrantCategory.CALL_ONLY -> emptyMap()
            GrantCategory.HOUSEHOLD_INVENTORY -> mapOf(
                CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ, CareAction.WRITE),
            )
            GrantCategory.MEDICAL_CARE -> scopes
                .filterKeys { it != CareScope.HOUSEHOLD_INVENTORY && it != CareScope.ACCESS_MANAGEMENT }
                .ifEmpty {
                    mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ))
                }
        }

        val callPolicy = if (category == GrantCategory.CALL_ONLY || includeCallPolicy) {
            CallPolicy(
                policyId = "call-policy-s02-$idNum",
                allowedAudio = true,
                allowedVideo = true,
                canInitiate = true,
                canReceive = true,
                effectiveFromEpochMillis = now,
                expiresAtEpochMillis = expiresAt,
            )
        } else {
            null
        }

        val invite = CareInvite(
            inviteId = "invite-$idNum",
            profileId = profileId,
            inviteeAccountId = inviteeAccountId.trim(),
            inviteeLabel = inviteeLabel.trim(),
            role = role,
            category = category,
            purpose = purpose.ifBlank { inviteeLabel.trim() },
            scopes = effectiveScopes,
            ttlHours = ttlHours,
            includeCallPolicy = callPolicy != null,
            status = InviteStatus.ACCEPTED,
            createdAtEpochMillis = now,
            expiresAtEpochMillis = expiresAt,
        )
        mutex.withLock {
            invites.add(0, invite)
        }

        if (category == GrantCategory.CALL_ONLY && callPolicy != null) {
            accessChecker.upsertCallPolicy(
                callerAccountId = actorId,
                calleeAccountId = inviteeAccountId.trim(),
                policy = callPolicy,
            )
            accessChecker.upsertCallPolicy(
                callerAccountId = inviteeAccountId.trim(),
                calleeAccountId = actorId,
                policy = callPolicy,
            )
            return Result.success(null)
        }

        val targetProfileId = if (category == GrantCategory.HOUSEHOLD_INVENTORY) {
            FakeAccessChecker.DEFAULT_HOUSEHOLD_ID
        } else {
            profileId
        }
        val grant = ProfileGrant(
            grantId = "grant-s02-$idNum",
            profileId = targetProfileId,
            ownerAccountId = actorId,
            granteeAccountId = inviteeAccountId.trim(),
            role = role,
            purpose = invite.purpose,
            scopes = effectiveScopes,
            callPolicy = callPolicy,
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = now,
            expiresAtEpochMillis = expiresAt,
            revision = 1L,
            updatedAtEpochMillis = now,
        )
        accessChecker.upsertGrant(grant, AccessChangeReason.GRANTED)
        return Result.success(grant)
    }

    override suspend fun revokeScope(
        actorId: String,
        profileId: String,
        grantId: String,
        scope: CareScope,
    ): Result<Unit> {
        val manageCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        )
        if (manageCheck.isFailure) return Result.failure(manageCheck.exceptionOrNull()!!)

        val updated = accessChecker.revokeScopes(grantId, setOf(scope))
            ?: return Result.failure(ContractError.NotFound("Grant $grantId not found"))
        if (updated.scopes.isEmpty()) {
            accessChecker.revokeGrant(grantId, AccessChangeReason.FULL_GRANT_REVOKED)
        }
        return Result.success(Unit)
    }

    override suspend fun revokeGrant(
        actorId: String,
        profileId: String,
        grantId: String,
    ): Result<Unit> {
        val manageCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        )
        if (manageCheck.isFailure) return Result.failure(manageCheck.exceptionOrNull()!!)

        accessChecker.revokeGrant(grantId)
            ?: return Result.failure(ContractError.NotFound("Grant $grantId not found"))
        return Result.success(Unit)
    }

    override suspend fun grantStandaloneCallPolicy(
        actorId: String,
        profileId: String,
        calleeAccountId: String,
        ttlHours: Int?,
    ): Result<Unit> {
        val manageCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        )
        if (manageCheck.isFailure) return Result.failure(manageCheck.exceptionOrNull()!!)

        val now = clock()
        val expiresAt = ttlHours?.takeIf { it > 0 }?.let { now + it * ONE_HOUR_MILLIS }
        val policy = CallPolicy(
            policyId = "call-standalone-${seq.incrementAndGet()}",
            allowedAudio = true,
            allowedVideo = true,
            canInitiate = true,
            canReceive = true,
            effectiveFromEpochMillis = now,
            expiresAtEpochMillis = expiresAt,
        )
        accessChecker.upsertCallPolicy(actorId, calleeAccountId, policy)
        accessChecker.upsertCallPolicy(calleeAccountId, actorId, policy)
        return Result.success(Unit)
    }

    override suspend fun revokeCallPolicy(
        actorId: String,
        profileId: String,
        calleeAccountId: String,
    ): Result<Unit> {
        val manageCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.ACCESS_MANAGEMENT,
            action = CareAction.MANAGE_GRANT,
        )
        if (manageCheck.isFailure) return Result.failure(manageCheck.exceptionOrNull()!!)

        accessChecker.revokeCallPolicy(actorId, calleeAccountId, profileId)
        return Result.success(Unit)
    }
}

@Singleton
class FakeCareTasksHandoffRepository internal constructor(
    private val accessChecker: FakeAccessChecker,
    private val clock: () -> Long,
) : CareTasksHandoffRepository {

    @Inject
    constructor(accessChecker: FakeAccessChecker) : this(
        accessChecker = accessChecker,
        clock = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()
    private val seq = AtomicLong(0L)
    private val tasksByProfile = LinkedHashMap<String, MutableList<CareTaskItem>>()
    private val handoffsByProfile = LinkedHashMap<String, MutableList<HandoffEntry>>()

    init {
        val now = clock()
        val defaultTasks = mutableListOf(
            CareTaskItem(
                taskId = "care-task-01",
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                title = "Đo huyết áp buổi chiều và ghi nhận lên sổ",
                assigneeId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                dueAtLabel = "17:00",
                status = CareTaskStatus.IN_PROGRESS,
                updatedAtEpochMillis = now - 2 * ONE_HOUR_MILLIS,
            ),
            CareTaskItem(
                taskId = "care-task-02",
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                title = "Kiểm tra hộp thuốc tối trước ăn",
                assigneeId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                dueAtLabel = "18:30",
                status = CareTaskStatus.TODO,
                updatedAtEpochMillis = now - ONE_HOUR_MILLIS,
            ),
            CareTaskItem(
                taskId = "care-task-03",
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                title = "Nhắc uống đủ 1.5L nước trong ngày",
                assigneeId = FakeAccessChecker.ACTOR_CARE_RECIPIENT,
                dueAtLabel = "20:00",
                status = CareTaskStatus.DONE,
                updatedAtEpochMillis = now - 4 * ONE_HOUR_MILLIS,
            ),
        )
        tasksByProfile[FakeAccessChecker.DEFAULT_PROFILE_ID] = defaultTasks

        val defaultHandoffs = mutableListOf(
            HandoffEntry(
                entryId = "handoff-01",
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                authorId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                summary = "Đã uống thuốc huyết áp sáng 07:30, ăn sáng tốt, tinh thần tỉnh táo.",
                sourceLabel = "Ca sáng - Người thân",
                createdAtEpochMillis = now - 5 * ONE_HOUR_MILLIS,
            ),
            HandoffEntry(
                entryId = "handoff-02",
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                authorId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                summary = "Huyết áp trưa 126/78 mmHg, đã đi bộ nhẹ 15 phút trong sân.",
                sourceLabel = "Ca trưa - Hỗ trợ ngoài",
                createdAtEpochMillis = now - 2 * ONE_HOUR_MILLIS,
            ),
        )
        handoffsByProfile[FakeAccessChecker.DEFAULT_PROFILE_ID] = defaultHandoffs
    }

    override suspend fun loadCarePlan(
        actorId: String,
        profileId: String,
    ): Result<CarePlanSnapshot> {
        val readCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.READ,
        )
        if (readCheck.isFailure) return Result.failure(readCheck.exceptionOrNull()!!)

        val canWrite = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.WRITE,
        ).isSuccess

        return mutex.withLock {
            val tasks = tasksByProfile[profileId].orEmpty().toList()
            val handoffs = handoffsByProfile[profileId].orEmpty().toList()
            Result.success(
                CarePlanSnapshot(
                    profileId = profileId,
                    canWrite = canWrite,
                    tasks = tasks,
                    handoffs = handoffs,
                ),
            )
        }
    }

    override suspend fun cycleTaskStatus(
        actorId: String,
        profileId: String,
        taskId: String,
    ): Result<CareTaskItem> {
        val writeCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.WRITE,
        )
        if (writeCheck.isFailure) return Result.failure(writeCheck.exceptionOrNull()!!)

        return mutex.withLock {
            val list = tasksByProfile[profileId]
                ?: return@withLock Result.failure(ContractError.NotFound("No tasks for $profileId"))
            val index = list.indexOfFirst { it.taskId == taskId }
            if (index < 0) return@withLock Result.failure(ContractError.NotFound("Task $taskId not found"))
            val current = list[index]
            val nextStatus = when (current.status) {
                CareTaskStatus.TODO -> CareTaskStatus.IN_PROGRESS
                CareTaskStatus.IN_PROGRESS -> CareTaskStatus.DONE
                CareTaskStatus.DONE -> CareTaskStatus.TODO
            }
            val updated = current.copy(status = nextStatus, updatedAtEpochMillis = clock())
            list[index] = updated
            Result.success(updated)
        }
    }

    override suspend fun addTask(
        actorId: String,
        profileId: String,
        title: String,
        assigneeId: String,
        dueAtLabel: String,
    ): Result<CareTaskItem> {
        val writeCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.WRITE,
        )
        if (writeCheck.isFailure) return Result.failure(writeCheck.exceptionOrNull()!!)
        if (title.isBlank()) {
            return Result.failure(ContractError.Forbidden("Task title must not be blank"))
        }

        val item = CareTaskItem(
            taskId = "care-task-${seq.incrementAndGet()}",
            profileId = profileId,
            title = title.trim(),
            assigneeId = assigneeId.ifBlank { actorId },
            dueAtLabel = dueAtLabel.ifBlank { "18:00" },
            status = CareTaskStatus.TODO,
            updatedAtEpochMillis = clock(),
        )
        mutex.withLock {
            tasksByProfile.getOrPut(profileId) { mutableListOf() }.add(0, item)
        }
        return Result.success(item)
    }

    override suspend fun appendHandoff(
        actorId: String,
        profileId: String,
        summary: String,
        sourceLabel: String,
    ): Result<HandoffEntry> {
        val writeCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = CareAction.WRITE,
        )
        if (writeCheck.isFailure) return Result.failure(writeCheck.exceptionOrNull()!!)
        if (summary.isBlank()) {
            return Result.failure(ContractError.Forbidden("Handoff summary must not be blank"))
        }

        val entry = HandoffEntry(
            entryId = "handoff-${seq.incrementAndGet()}",
            profileId = profileId,
            authorId = actorId,
            summary = summary.trim(),
            sourceLabel = sourceLabel.ifBlank { "Ghi chú bàn giao" },
            createdAtEpochMillis = clock(),
        )
        mutex.withLock {
            // Append-only: add to end of immutable chronological log; never edit or delete.
            handoffsByProfile.getOrPut(profileId) { mutableListOf() }.add(entry)
        }
        return Result.success(entry)
    }
}

@Singleton
class FakeSupportEngagementRepository internal constructor(
    private val accessChecker: FakeAccessChecker,
    private val clock: () -> Long,
) : SupportEngagementRepository {

    @Inject
    constructor(accessChecker: FakeAccessChecker) : this(
        accessChecker = accessChecker,
        clock = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()
    private val seq = AtomicLong(0L)
    private val engagements = LinkedHashMap<String, SupportEngagement>()

    init {
        val now = clock()
        val shift1Start = now + 2 * ONE_HOUR_MILLIS
        val shift1End = now + 6 * ONE_HOUR_MILLIS
        val shift2Start = now + 24 * ONE_HOUR_MILLIS
        val shift2End = now + 28 * ONE_HOUR_MILLIS

        val mainEngagement = SupportEngagement(
            engagementId = "eng-01",
            householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            helperId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            helperName = "Cô Nguyễn Thị Lan",
            proposalVersion = 1,
            status = EngagementStatus.ACTIVE,
            notes = "Hỗ trợ đo huyết áp, chuẩn bị bữa trưa và nhắc thuốc chiều.",
            shifts = listOf(
                SupportShift(
                    shiftId = "shift-01",
                    engagementId = "eng-01",
                    title = "Ca sáng - Hỗ trợ sinh hoạt",
                    startEpochMillis = shift1Start,
                    endEpochMillis = shift1End,
                    startLabel = "08:00",
                    endLabel = "12:00",
                    assignedToAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                    status = ShiftStatus.SCHEDULED,
                ),
                SupportShift(
                    shiftId = "shift-02",
                    engagementId = "eng-01",
                    title = "Ca chiều - Nhắc thuốc & đi dạo",
                    startEpochMillis = shift2Start,
                    endEpochMillis = shift2End,
                    startLabel = "14:00",
                    endLabel = "18:00",
                    assignedToAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                    status = ShiftStatus.SCHEDULED,
                ),
            ),
        )
        engagements["eng-01"] = mainEngagement
        engagements[FakeAccessChecker.DEFAULT_ENGAGEMENT_ID] = mainEngagement.copy(
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
        )
    }

    override suspend fun listEngagements(actorId: String): Result<List<SupportEngagement>> {
        if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())
        val accessResult = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SUPPORT_SHIFTS,
            action = CareAction.READ,
        )
        if (accessResult.isFailure) return Result.failure(accessResult.exceptionOrNull()!!)
        return mutex.withLock {
            Result.success(engagements.values.distinctBy { it.engagementId }.toList())
        }
    }

    override suspend fun loadEngagement(
        actorId: String,
        engagementId: String,
    ): Result<SupportEngagement> {
        if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())
        val accessResult = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SUPPORT_SHIFTS,
            action = CareAction.READ,
        )
        if (accessResult.isFailure) return Result.failure(accessResult.exceptionOrNull()!!)

        return mutex.withLock {
            val found = engagements[engagementId] ?: engagements.values.firstOrNull()
                ?: return@withLock Result.failure(ContractError.NotFound("Engagement $engagementId not found"))
            Result.success(found)
        }
    }

    override suspend fun updateEngagementStatus(
        actorId: String,
        engagementId: String,
        status: EngagementStatus,
    ): Result<SupportEngagement> {
        val writeCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SUPPORT_SHIFTS,
            action = CareAction.WRITE,
        )
        if (writeCheck.isFailure) return Result.failure(writeCheck.exceptionOrNull()!!)

        val updated = mutex.withLock {
            val current = engagements[engagementId]
                ?: return@withLock Result.failure<SupportEngagement>(
                    ContractError.NotFound("Engagement $engagementId not found"),
                )
            val next = current.copy(
                status = status,
                proposalVersion = current.proposalVersion + 1,
            )
            engagements[engagementId] = next
            Result.success(next)
        }
        if (updated.isSuccess && status == EngagementStatus.CLOSED) {
            accessChecker.closeEngagement(engagementId)
        }
        return updated
    }

    override suspend fun addShift(
        actorId: String,
        engagementId: String,
        title: String,
        startEpochMillis: Long,
        endEpochMillis: Long,
        startLabel: String,
        endLabel: String,
        assignedToAccountId: String,
    ): Result<SupportShift> {
        val writeCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SUPPORT_SHIFTS,
            action = CareAction.WRITE,
        )
        if (writeCheck.isFailure) return Result.failure(writeCheck.exceptionOrNull()!!)
        if (title.isBlank() || endEpochMillis <= startEpochMillis) {
            return Result.failure(ContractError.Forbidden("Invalid shift title or time range"))
        }

        return mutex.withLock {
            val current = engagements[engagementId]
                ?: return@withLock Result.failure(ContractError.NotFound("Engagement $engagementId not found"))
            val overlap = current.shifts.any { existing ->
                existing.assignedToAccountId == assignedToAccountId &&
                    startEpochMillis < existing.endEpochMillis &&
                    endEpochMillis > existing.startEpochMillis
            }
            if (overlap) {
                return@withLock Result.failure(
                    ContractError.Conflict(message = "Shift overlaps with an existing shift for $assignedToAccountId"),
                )
            }
            val newShift = SupportShift(
                shiftId = "shift-${seq.incrementAndGet()}",
                engagementId = engagementId,
                title = title.trim(),
                startEpochMillis = startEpochMillis,
                endEpochMillis = endEpochMillis,
                startLabel = startLabel,
                endLabel = endLabel,
                assignedToAccountId = assignedToAccountId,
                status = ShiftStatus.SCHEDULED,
            )
            engagements[engagementId] = current.copy(shifts = current.shifts + newShift)
            Result.success(newShift)
        }
    }
}

@Singleton
class FakeSharedAssetRepository internal constructor(
    private val accessChecker: FakeAccessChecker,
    private val clock: () -> Long,
) : SharedAssetRepository {

    @Inject
    constructor(accessChecker: FakeAccessChecker) : this(
        accessChecker = accessChecker,
        clock = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()
    private val seq = AtomicLong(0L)
    private val assets = mutableListOf<SharedAsset>()

    init {
        val now = clock()
        assets.addAll(
            listOf(
                SharedAsset(
                    assetId = "asset-01",
                    householdId = "household-01",
                    name = "Máy đo huyết áp bắp tay Omron",
                    qrCode = "GLUECK-ASSET-01",
                    currentHolderId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                    reservedById = null,
                    condition = AssetCondition.GOOD,
                    status = AssetStatus.CHECKED_OUT,
                    custodyLog = listOf(
                        AssetCustodyEvent(
                            eventId = "custody-01",
                            assetId = "asset-01",
                            actorId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                            actionLabel = "Mượn thiết bị qua QR",
                            condition = AssetCondition.GOOD,
                            note = "Đo huyết áp buổi sáng",
                            occurredAtEpochMillis = now - 3 * ONE_HOUR_MILLIS,
                        ),
                    ),
                ),
                SharedAsset(
                    assetId = "asset-02",
                    householdId = "household-01",
                    name = "Máy đo SpO2 kẹp ngón tay",
                    qrCode = "GLUECK-ASSET-02",
                    currentHolderId = null,
                    reservedById = null,
                    condition = AssetCondition.GOOD,
                    status = AssetStatus.AVAILABLE,
                    custodyLog = emptyList(),
                ),
                SharedAsset(
                    assetId = "asset-03",
                    householdId = "household-01",
                    name = "Nhiệt kế hồng ngoại Microlife",
                    qrCode = "GLUECK-ASSET-03",
                    currentHolderId = null,
                    reservedById = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                    condition = AssetCondition.FAIR,
                    status = AssetStatus.RESERVED,
                    custodyLog = emptyList(),
                ),
            ),
        )
    }

    private suspend fun verifyAssetAccess(actorId: String, action: CareAction): Result<Unit> {
        if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())
        val sharedAssetsCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SHARED_ASSETS,
            action = action,
        )
        if (sharedAssetsCheck.isSuccess) return Result.success(Unit)

        // Allow caregivers/helpers with active care or shift grants to view/handover household devices.
        val careTaskCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.CARE_TASKS_HANDOFF,
            action = action,
        )
        return if (careTaskCheck.isSuccess) Result.success(Unit)
        else Result.failure(sharedAssetsCheck.exceptionOrNull()!!)
    }

    override suspend fun loadAssets(
        actorId: String,
        householdId: String,
    ): Result<List<SharedAsset>> {
        val access = verifyAssetAccess(actorId, CareAction.READ)
        if (access.isFailure) return Result.failure(access.exceptionOrNull()!!)

        return mutex.withLock {
            Result.success(assets.toList())
        }
    }

    override suspend fun reserveAsset(
        actorId: String,
        householdId: String,
        assetId: String,
    ): Result<SharedAsset> {
        val access = verifyAssetAccess(actorId, CareAction.WRITE)
        if (access.isFailure) return Result.failure(access.exceptionOrNull()!!)

        return mutex.withLock {
            val index = assets.indexOfFirst { it.assetId == assetId }
            if (index < 0) return@withLock Result.failure(ContractError.NotFound("Asset $assetId not found"))
            val current = assets[index]
            if (current.status == AssetStatus.CHECKED_OUT) {
                return@withLock Result.failure(ContractError.Conflict(message = "Asset is currently checked out"))
            }
            val now = clock()
            val event = AssetCustodyEvent(
                eventId = "custody-${seq.incrementAndGet()}",
                assetId = current.assetId,
                actorId = actorId,
                actionLabel = "Đặt giữ thiết bị",
                condition = current.condition,
                note = "Đặt trước qua S22",
                occurredAtEpochMillis = now,
            )
            val updated = current.copy(
                status = AssetStatus.RESERVED,
                reservedById = actorId,
                custodyLog = current.custodyLog + event,
            )
            assets[index] = updated
            Result.success(updated)
        }
    }

    override suspend fun simulateQrHandover(
        actorId: String,
        householdId: String,
        qrCode: String,
        condition: AssetCondition,
        note: String,
    ): Result<SharedAsset> {
        val access = verifyAssetAccess(actorId, CareAction.WRITE)
        if (access.isFailure) return Result.failure(access.exceptionOrNull()!!)

        val normalizedQr = qrCode.trim().uppercase()
        if (normalizedQr.isBlank()) {
            return Result.failure(ContractError.NotFound("QR code is empty"))
        }

        return mutex.withLock {
            val index = assets.indexOfFirst { it.qrCode.uppercase() == normalizedQr }
            if (index < 0) {
                return@withLock Result.failure(ContractError.NotFound("No asset matching QR $normalizedQr"))
            }
            val current = assets[index]
            val isReturning = current.status == AssetStatus.CHECKED_OUT && current.currentHolderId == actorId
            val now = clock()
            val event = AssetCustodyEvent(
                eventId = "custody-${seq.incrementAndGet()}",
                assetId = current.assetId,
                actorId = actorId,
                actionLabel = if (isReturning) "Trả thiết bị (QR)" else "Nhận bàn giao (QR)",
                condition = condition,
                note = note.ifBlank { current.name },
                occurredAtEpochMillis = now,
            )
            val updated = if (isReturning) {
                current.copy(
                    status = AssetStatus.AVAILABLE,
                    currentHolderId = null,
                    reservedById = null,
                    condition = condition,
                    custodyLog = current.custodyLog + event,
                )
            } else {
                current.copy(
                    status = AssetStatus.CHECKED_OUT,
                    currentHolderId = actorId,
                    reservedById = null,
                    condition = condition,
                    custodyLog = current.custodyLog + event,
                )
            }
            assets[index] = updated
            Result.success(updated)
        }
    }
}

@Singleton
class FakeShiftReplacementRepository internal constructor(
    private val accessChecker: FakeAccessChecker,
    private val clock: () -> Long,
) : ShiftReplacementRepository {

    @Inject
    constructor(accessChecker: FakeAccessChecker) : this(
        accessChecker = accessChecker,
        clock = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()
    private val seq = AtomicLong(0L)
    private val requests = mutableListOf<ShiftReplacementRequest>()

    init {
        val now = clock()
        requests.addAll(
            listOf(
                ShiftReplacementRequest(
                    requestId = "shift-req-01",
                    engagementId = "eng-01",
                    shiftId = "shift-01",
                    shiftTitle = "Ca sáng - Hỗ trợ sinh hoạt",
                    shiftTimeLabel = "08:00 - 12:00",
                    requestedBy = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                    candidateHelperId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                    reason = "Bận việc gia đình buổi sáng thứ Bảy",
                    status = ReplacementStatus.PENDING_CONFIRMATION,
                    updatedAtEpochMillis = now - ONE_HOUR_MILLIS,
                ),
                ShiftReplacementRequest(
                    requestId = "shift-req-02",
                    engagementId = "eng-01",
                    shiftId = "shift-02",
                    shiftTitle = "Ca chiều - Nhắc thuốc & đi dạo",
                    shiftTimeLabel = "14:00 - 18:00",
                    requestedBy = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                    candidateHelperId = FakeAccessChecker.ACTOR_OWNER,
                    reason = "Cần đổi ca do khám định kỳ",
                    status = ReplacementStatus.OPEN,
                    updatedAtEpochMillis = now - 30 * 60_000L,
                ),
            ),
        )
    }

    override suspend fun loadReplacements(
        actorId: String,
        requestId: String?,
    ): Result<List<ShiftReplacementRequest>> {
        val readCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SUPPORT_SHIFTS,
            action = CareAction.READ,
        )
        if (readCheck.isFailure) return Result.failure(readCheck.exceptionOrNull()!!)

        return mutex.withLock {
            val ordered = if (requestId != null) {
                val target = requests.filter { it.requestId == requestId }
                val others = requests.filterNot { it.requestId == requestId }
                target + others
            } else {
                requests.toList()
            }
            Result.success(ordered)
        }
    }

    override suspend fun createReplacementRequest(
        actorId: String,
        engagementId: String,
        shiftId: String,
        shiftTitle: String,
        shiftTimeLabel: String,
        candidateHelperId: String,
        reason: String,
    ): Result<ShiftReplacementRequest> {
        val writeCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SUPPORT_SHIFTS,
            action = CareAction.WRITE,
        )
        if (writeCheck.isFailure) return Result.failure(writeCheck.exceptionOrNull()!!)
        if (reason.isBlank()) {
            return Result.failure(ContractError.Forbidden("Replacement reason is required"))
        }

        val item = ShiftReplacementRequest(
            requestId = "shift-req-${seq.incrementAndGet() + 2}",
            engagementId = engagementId,
            shiftId = shiftId,
            shiftTitle = shiftTitle.ifBlank { "Ca chăm sóc" },
            shiftTimeLabel = shiftTimeLabel.ifBlank { "08:00 – 12:00" },
            requestedBy = actorId,
            candidateHelperId = candidateHelperId.ifBlank { FakeAccessChecker.ACTOR_FAMILY_CAREGIVER },
            reason = reason.trim(),
            status = ReplacementStatus.PENDING_CONFIRMATION,
            updatedAtEpochMillis = clock(),
        )
        mutex.withLock {
            requests.add(0, item)
        }
        return Result.success(item)
    }

    override suspend fun respondToReplacement(
        actorId: String,
        requestId: String,
        accept: Boolean,
    ): Result<ShiftReplacementRequest> {
        val writeCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SUPPORT_SHIFTS,
            action = CareAction.WRITE,
        )
        if (writeCheck.isFailure) return Result.failure(writeCheck.exceptionOrNull()!!)

        return mutex.withLock {
            val index = requests.indexOfFirst { it.requestId == requestId }
            if (index < 0) return@withLock Result.failure(ContractError.NotFound("Request $requestId not found"))
            val current = requests[index]
            if (current.status != ReplacementStatus.OPEN &&
                current.status != ReplacementStatus.PENDING_CONFIRMATION
            ) {
                return@withLock Result.failure(
                    ContractError.Conflict(message = "Replacement request is already ${current.status}"),
                )
            }
            val updated = current.copy(
                status = if (accept) ReplacementStatus.ACCEPTED else ReplacementStatus.DECLINED,
                updatedAtEpochMillis = clock(),
            )
            requests[index] = updated
            Result.success(updated)
        }
    }

    override suspend fun cancelReplacement(
        actorId: String,
        requestId: String,
    ): Result<ShiftReplacementRequest> {
        val writeCheck = accessChecker.checkAccess(
            actorId = actorId,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            scope = CareScope.SUPPORT_SHIFTS,
            action = CareAction.WRITE,
        )
        if (writeCheck.isFailure) return Result.failure(writeCheck.exceptionOrNull()!!)

        return mutex.withLock {
            val index = requests.indexOfFirst { it.requestId == requestId }
            if (index < 0) return@withLock Result.failure(ContractError.NotFound("Request $requestId not found"))
            val current = requests[index]
            if (current.status != ReplacementStatus.OPEN &&
                current.status != ReplacementStatus.PENDING_CONFIRMATION
            ) {
                return@withLock Result.failure(
                    ContractError.Conflict(message = "Replacement request is already ${current.status}"),
                )
            }
            val updated = current.copy(
                status = ReplacementStatus.CANCELLED,
                updatedAtEpochMillis = clock(),
            )
            requests[index] = updated
            Result.success(updated)
        }
    }
}
