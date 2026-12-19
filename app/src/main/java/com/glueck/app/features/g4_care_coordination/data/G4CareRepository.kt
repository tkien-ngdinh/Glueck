package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.contracts.ContractError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure domain invariant checker for C10 support engagements and atomic shift locking (#109).
 * Decoupled from Firestore I/O so business rules can be unit-tested offline deterministically.
 */
object C10ShiftLockLogic {

    /**
     * Normalizes an overnight shift end hour (e.g. `22:00 - 06:00` -> `22..30`).
     */
    fun normalizeEndHour(startHour: Int, endHour: Int): Int =
        if (endHour <= startHour) endHour + 24 else endHour

    /**
     * Returns true when half-open intervals `[startA, endA)` and `[startB, endB)` overlap.
     */
    fun intervalsOverlap(startA: Int, endA: Int, startB: Int, endB: Int): Boolean =
        startA < endB && startB < endA

    /**
     * Validates shift hour bounds matching `c10ValidShiftHours` in `firebase/firestore.rules`.
     */
    fun isValidShiftWindow(startHour: Int, endHour: Int): Boolean =
        startHour in 0..23 && endHour in 0..24 && startHour != endHour

    /**
     * Evaluates whether [actorUid]/[helperName] can atomically claim [target] given [engagement]
     * and [existingShifts] read inside a Firestore transaction.
     *
     * @throws ContractError.Forbidden when the parent engagement is already CLOSED.
     * @throws ContractError.Conflict when [target] is no longer OPEN or overlaps another claimed shift.
     */
    fun validateShiftClaim(
        engagement: SupportEngagementItem,
        target: SupportShiftItem,
        existingShifts: List<SupportShiftItem>,
        actorUid: String?,
        helperName: String,
    ) {
        if (engagement.status == EngagementStatus.CLOSED) {
            throw ContractError.Forbidden("Cannot claim a shift on a closed engagement")
        }
        if (target.status != ShiftStatus.OPEN || !target.assignedHelperUid.isNullOrBlank()) {
            throw ContractError.Conflict(message = "Shift is already claimed or unavailable")
        }
        val targetEnd = normalizeEndHour(target.startHour, target.endHour)
        val hasOverlap = existingShifts.any { other ->
            if (other.shiftId == target.shiftId || other.status != ShiftStatus.CLAIMED) {
                return@any false
            }
            if (other.dayLabel != target.dayLabel) {
                return@any false
            }
            val sameHelper = when {
                !actorUid.isNullOrBlank() && !other.assignedHelperUid.isNullOrBlank() ->
                    other.assignedHelperUid == actorUid
                else -> other.assignedHelperName.equals(helperName, ignoreCase = true)
            }
            sameHelper && intervalsOverlap(
                other.startHour,
                normalizeEndHour(other.startHour, other.endHour),
                target.startHour,
                targetEnd,
            )
        }
        if (hasOverlap) {
            throw ContractError.Conflict(message = "Shift overlaps with an existing claimed shift")
        }
    }
}

/**
 * Repository contract for G4 screens S09, S10, S22, and S23.
 * S02 directly consumes C02 [com.glueck.app.core.contracts.AccessChecker].
 */
interface G4CareRepository {
    // S09
    fun observeTasks(profileId: String): Flow<List<CareTaskItem>>
    fun observeHandoffs(profileId: String): Flow<List<CareHandoffItem>>
    suspend fun createTask(
        profileId: String,
        title: String,
        assigneeName: String,
        scheduledTimeLabel: String,
        sourceLabel: String = "C09",
    ): Result<CareTaskItem>
    suspend fun advanceTaskStatus(
        taskId: String,
        actorName: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<CareTaskItem>
    suspend fun createAndSendHandoff(
        profileId: String,
        authorName: String,
        summary: String,
        sourceReference: String,
    ): Result<CareHandoffItem>
    suspend fun acknowledgeHandoff(
        handoffId: String,
        receiverName: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<CareHandoffItem>
    /** Strictly append-only: adds an immutable addendum without altering or deleting original summary. */
    suspend fun appendHandoffAddendum(
        handoffId: String,
        authorName: String,
        note: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<CareHandoffItem>

    // S10 & C10 Support Engagements, Atomic Shift Lock & Community Events
    fun observeEngagement(
        engagementId: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Flow<SupportEngagementItem?>
    fun observeShifts(
        engagementId: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Flow<List<SupportShiftItem>>
    suspend fun createEngagement(
        engagementId: String,
        helperName: String,
        scopeSummary: String,
        periodLabel: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<SupportEngagementItem>
    suspend fun acceptEngagementProposal(
        engagementId: String,
        expectedRevision: Long,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<SupportEngagementItem>
    suspend fun counterProposeEngagement(
        engagementId: String,
        updatedScopeSummary: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<SupportEngagementItem>
    suspend fun closeEngagement(
        engagementId: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<SupportEngagementItem>
    suspend fun createShift(
        engagementId: String,
        dayLabel: String,
        startHour: Int,
        endHour: Int,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<SupportShiftItem>
    suspend fun claimShift(
        shiftId: String,
        helperName: String,
        engagementId: String = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<SupportShiftItem>
    fun observeSupportEvents(
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
        engagementId: String? = null,
    ): Flow<List<SupportEventItem>>
    suspend fun postSupportEvent(
        profileId: String,
        engagementId: String?,
        eventType: SupportEventType,
        title: String,
        detail: String,
        actorName: String,
    ): Result<SupportEventItem>

    // S22
    fun observeAssets(householdId: String): Flow<List<CareAssetItem>>
    suspend fun reserveAsset(
        assetId: String,
        borrowerName: String,
        startHour: Int,
        endHour: Int,
    ): Result<CareAssetItem>
    suspend fun checkInAssetByQr(qrCode: String, borrowerName: String): Result<CareAssetItem>
    suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
    ): Result<CareAssetItem>

    // S23
    fun observeReplacement(requestId: String): Flow<ShiftReplacementItem?>
    suspend fun recordCandidateOffer(requestId: String, candidateId: String): Result<ShiftReplacementItem>
    suspend fun recordCandidateOffer(
        requestId: String,
        candidateId: String,
        handoffNote: String,
    ): Result<ShiftReplacementItem> = recordCandidateOffer(requestId, candidateId)
    suspend fun confirmReplacement(
        requestId: String,
        candidateId: String,
        expectedRevision: Long,
    ): Result<ShiftReplacementItem>
    suspend fun markReplacementUnfilled(requestId: String): Result<ShiftReplacementItem>
    suspend fun cancelReplacement(requestId: String): Result<ShiftReplacementItem>
}

/**
 * Thread-safe in-memory fake implementation of [G4CareRepository] for DataSourceMode.FAKE.
 * Strictly honors exact IDs (never falls back to another profile/household/record).
 */
@Singleton
class FakeG4CareRepository @Inject constructor() : G4CareRepository {

    private val mutex = Mutex()
    private val idCounter = AtomicInteger(100)

    private val tasksFlow = MutableStateFlow(seedTasks())
    private val handoffsFlow = MutableStateFlow(seedHandoffs())
    private val engagementsFlow = MutableStateFlow(seedEngagements())
    private val shiftsFlow = MutableStateFlow(seedShifts())
    private val supportEventsFlow = MutableStateFlow(seedSupportEvents())
    private val assetsFlow = MutableStateFlow(seedAssets())
    private val replacementsFlow = MutableStateFlow(seedReplacements())

    override fun observeTasks(profileId: String): Flow<List<CareTaskItem>> =
        tasksFlow.map { list -> list.filter { it.profileId == profileId } }

    override fun observeHandoffs(profileId: String): Flow<List<CareHandoffItem>> =
        handoffsFlow.map { list -> list.filter { it.profileId == profileId } }

    override suspend fun createTask(
        profileId: String,
        title: String,
        assigneeName: String,
        scheduledTimeLabel: String,
        sourceLabel: String,
    ): Result<CareTaskItem> = mutex.withLock {
        val trimmedTitle = title.trim()
        if (profileId.isBlank() || trimmedTitle.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Profile ID and task title must not be blank"))
        }
        val item = CareTaskItem(
            taskId = "task-${idCounter.incrementAndGet()}",
            profileId = profileId,
            title = trimmedTitle,
            assigneeName = assigneeName.trim().ifBlank { "—" },
            scheduledTimeLabel = scheduledTimeLabel.trim().ifBlank { "09:00" },
            sourceLabel = sourceLabel.ifBlank { "C09" },
            status = CareTaskStatus.PENDING,
        )
        tasksFlow.value = listOf(item) + tasksFlow.value
        Result.success(item)
    }

    override suspend fun advanceTaskStatus(
        taskId: String,
        actorName: String,
        profileId: String,
    ): Result<CareTaskItem> = mutex.withLock {
        val current = tasksFlow.value
        val existing = current.firstOrNull { it.taskId == taskId }
            ?: return@withLock Result.failure(ContractError.NotFound("Task not found: $taskId"))

        val nextStatus = when (existing.status) {
            CareTaskStatus.PENDING -> CareTaskStatus.CLAIMED
            CareTaskStatus.CLAIMED -> CareTaskStatus.IN_PROGRESS
            CareTaskStatus.IN_PROGRESS -> CareTaskStatus.DONE
            CareTaskStatus.DONE -> CareTaskStatus.DONE
        }
        val updated = existing.copy(
            status = nextStatus,
            assigneeName = if (existing.status == CareTaskStatus.PENDING) actorName else existing.assigneeName,
        )
        tasksFlow.value = current.map { if (it.taskId == taskId) updated else it }
        Result.success(updated)
    }

    override suspend fun createAndSendHandoff(
        profileId: String,
        authorName: String,
        summary: String,
        sourceReference: String,
    ): Result<CareHandoffItem> = mutex.withLock {
        val trimmedSummary = summary.trim()
        if (profileId.isBlank() || trimmedSummary.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Profile ID and handoff summary must not be blank"))
        }
        val item = CareHandoffItem(
            handoffId = "handoff-${idCounter.incrementAndGet()}",
            profileId = profileId,
            authorName = authorName,
            summary = trimmedSummary,
            sourceReference = sourceReference.ifBlank { "C09-manual" },
            status = HandoffStatus.SENT,
        )
        handoffsFlow.value = listOf(item) + handoffsFlow.value
        Result.success(item)
    }

    override suspend fun acknowledgeHandoff(
        handoffId: String,
        receiverName: String,
        profileId: String,
    ): Result<CareHandoffItem> = mutex.withLock {
        val current = handoffsFlow.value
        val existing = current.firstOrNull { it.handoffId == handoffId }
            ?: return@withLock Result.failure(ContractError.NotFound("Handoff not found: $handoffId"))
        if (existing.status == HandoffStatus.ACKNOWLEDGED) {
            return@withLock Result.success(existing)
        }
        val updated = existing.copy(
            status = HandoffStatus.ACKNOWLEDGED,
            acknowledgedBy = receiverName,
        )
        handoffsFlow.value = current.map { if (it.handoffId == handoffId) updated else it }
        Result.success(updated)
    }

    override suspend fun appendHandoffAddendum(
        handoffId: String,
        authorName: String,
        note: String,
        profileId: String,
    ): Result<CareHandoffItem> = mutex.withLock {
        val trimmed = note.trim()
        if (trimmed.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Addendum note must not be blank"))
        }
        val current = handoffsFlow.value
        val existing = current.firstOrNull { it.handoffId == handoffId }
            ?: return@withLock Result.failure(ContractError.NotFound("Handoff not found: $handoffId"))
        val addendum = HandoffAddendum(
            addendumId = "add-${idCounter.incrementAndGet()}",
            authorName = authorName,
            note = trimmed,
            createdAtLabel = "14:30",
        )
        val updated = existing.copy(addendums = existing.addendums + addendum)
        handoffsFlow.value = current.map { if (it.handoffId == handoffId) updated else it }
        Result.success(updated)
    }

    override fun observeEngagement(
        engagementId: String,
        profileId: String,
    ): Flow<SupportEngagementItem?> =
        engagementsFlow.map { list -> list.firstOrNull { it.engagementId == engagementId } }

    override fun observeShifts(
        engagementId: String,
        profileId: String,
    ): Flow<List<SupportShiftItem>> =
        shiftsFlow.map { list -> list.filter { it.engagementId == engagementId } }

    override suspend fun createEngagement(
        engagementId: String,
        helperName: String,
        scopeSummary: String,
        periodLabel: String,
        profileId: String,
    ): Result<SupportEngagementItem> = mutex.withLock {
        val helper = helperName.trim()
        val scope = scopeSummary.trim()
        val period = periodLabel.trim()
        if (engagementId.isBlank() || helper.isEmpty() || scope.isEmpty() || period.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Engagement fields must not be blank"))
        }
        if (engagementsFlow.value.any { it.engagementId == engagementId }) {
            return@withLock Result.failure(ContractError.Conflict(message = "Engagement already exists"))
        }
        val item = SupportEngagementItem(
            engagementId = engagementId,
            helperName = helper,
            scopeSummary = scope,
            periodLabel = period,
            proposalRevision = 1L,
            status = EngagementStatus.PROPOSED,
            profileId = profileId,
        )
        engagementsFlow.value = listOf(item) + engagementsFlow.value
        recordFakeEventLocked(
            profileId = profileId,
            engagementId = engagementId,
            eventType = SupportEventType.ENGAGEMENT_CREATED,
            title = "Tạo đợt hỗ trợ cho $helper",
            detail = "$period · $scope",
            actorName = "Chủ hồ sơ",
        )
        Result.success(item)
    }

    override suspend fun acceptEngagementProposal(
        engagementId: String,
        expectedRevision: Long,
        profileId: String,
    ): Result<SupportEngagementItem> = mutex.withLock {
        val current = engagementsFlow.value
        val existing = current.firstOrNull { it.engagementId == engagementId }
            ?: return@withLock Result.failure(ContractError.NotFound("Engagement not found: $engagementId"))
        if (existing.status == EngagementStatus.CLOSED) {
            return@withLock Result.failure(ContractError.Forbidden("Engagement is already closed"))
        }
        if (existing.proposalRevision != expectedRevision) {
            return@withLock Result.failure(
                ContractError.Conflict(
                    serverRevision = existing.proposalRevision,
                    message = "Stale proposal revision",
                ),
            )
        }
        val updated = existing.copy(
            status = EngagementStatus.ACTIVE,
            proposalRevision = existing.proposalRevision + 1L,
        )
        engagementsFlow.value = current.map { if (it.engagementId == existing.engagementId) updated else it }
        recordFakeEventLocked(
            profileId = existing.profileId,
            engagementId = existing.engagementId,
            eventType = SupportEventType.PROPOSAL_ACCEPTED,
            title = "Đã chấp nhận đề xuất đợt hỗ trợ",
            detail = "Phiên bản #${updated.proposalRevision}",
            actorName = existing.helperName,
        )
        Result.success(updated)
    }

    override suspend fun counterProposeEngagement(
        engagementId: String,
        updatedScopeSummary: String,
        profileId: String,
    ): Result<SupportEngagementItem> = mutex.withLock {
        val trimmed = updatedScopeSummary.trim()
        if (trimmed.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Proposal summary must not be blank"))
        }
        val current = engagementsFlow.value
        val existing = current.firstOrNull { it.engagementId == engagementId }
            ?: return@withLock Result.failure(ContractError.NotFound("Engagement not found: $engagementId"))
        if (existing.status == EngagementStatus.CLOSED) {
            return@withLock Result.failure(ContractError.Forbidden("Cannot propose on closed engagement"))
        }
        val updated = existing.copy(
            scopeSummary = trimmed,
            status = EngagementStatus.PROPOSED,
            proposalRevision = existing.proposalRevision + 1L,
        )
        engagementsFlow.value = current.map { if (it.engagementId == existing.engagementId) updated else it }
        recordFakeEventLocked(
            profileId = existing.profileId,
            engagementId = existing.engagementId,
            eventType = SupportEventType.PROPOSAL_UPDATED,
            title = "Cập nhật đề xuất phiên bản #${updated.proposalRevision}",
            detail = trimmed.take(200),
            actorName = "Chủ hồ sơ",
        )
        Result.success(updated)
    }

    override suspend fun closeEngagement(
        engagementId: String,
        profileId: String,
    ): Result<SupportEngagementItem> = mutex.withLock {
        val current = engagementsFlow.value
        val existing = current.firstOrNull { it.engagementId == engagementId }
            ?: return@withLock Result.failure(ContractError.NotFound("Engagement not found: $engagementId"))
        val updated = existing.copy(
            status = EngagementStatus.CLOSED,
            proposalRevision = existing.proposalRevision + 1L,
        )
        engagementsFlow.value = current.map { if (it.engagementId == existing.engagementId) updated else it }
        shiftsFlow.value = shiftsFlow.value.map { shift ->
            if (shift.engagementId == existing.engagementId && shift.status != ShiftStatus.CANCELED) {
                shift.copy(status = ShiftStatus.CANCELED, lockVersion = shift.lockVersion + 1L)
            } else {
                shift
            }
        }
        recordFakeEventLocked(
            profileId = existing.profileId,
            engagementId = existing.engagementId,
            eventType = SupportEventType.ENGAGEMENT_CLOSED,
            title = "Đã kết thúc đợt hỗ trợ",
            detail = "Tất cả ca còn lại đã được hủy.",
            actorName = "Chủ hồ sơ",
        )
        Result.success(updated)
    }

    override suspend fun createShift(
        engagementId: String,
        dayLabel: String,
        startHour: Int,
        endHour: Int,
        profileId: String,
    ): Result<SupportShiftItem> = mutex.withLock {
        val eng = engagementsFlow.value.firstOrNull { it.engagementId == engagementId }
            ?: return@withLock Result.failure(ContractError.NotFound("Engagement not found: $engagementId"))
        if (eng.status == EngagementStatus.CLOSED) {
            return@withLock Result.failure(ContractError.Forbidden("Cannot add shift to closed engagement"))
        }
        if (dayLabel.isBlank() || !C10ShiftLockLogic.isValidShiftWindow(startHour, endHour)) {
            return@withLock Result.failure(ContractError.Forbidden("Invalid shift schedule window"))
        }
        val item = SupportShiftItem(
            shiftId = "shift-${idCounter.incrementAndGet()}",
            engagementId = engagementId,
            dayLabel = dayLabel.trim(),
            startHour = startHour,
            endHour = endHour,
            assignedHelperName = null,
            status = ShiftStatus.OPEN,
            assignedHelperUid = null,
            lockVersion = 1L,
        )
        shiftsFlow.value = shiftsFlow.value + item
        recordFakeEventLocked(
            profileId = eng.profileId,
            engagementId = engagementId,
            eventType = SupportEventType.SHIFT_CREATED,
            title = "Mở ca hỗ trợ mới (${item.dayLabel})",
            detail = item.timeWindowLabel(),
            actorName = "Chủ hồ sơ",
        )
        Result.success(item)
    }

    override suspend fun claimShift(
        shiftId: String,
        helperName: String,
        engagementId: String,
        profileId: String,
    ): Result<SupportShiftItem> = mutex.withLock {
        val current = shiftsFlow.value
        val target = current.firstOrNull { it.shiftId == shiftId }
            ?: return@withLock Result.failure(ContractError.NotFound("Shift not found: $shiftId"))
        val eng = engagementsFlow.value.firstOrNull { it.engagementId == target.engagementId }
            ?: return@withLock Result.failure(ContractError.NotFound("Engagement not found: ${target.engagementId}"))
        try {
            C10ShiftLockLogic.validateShiftClaim(
                engagement = eng,
                target = target,
                existingShifts = current,
                actorUid = null,
                helperName = helperName,
            )
        } catch (err: ContractError) {
            return@withLock Result.failure(err)
        }
        val updated = target.copy(
            assignedHelperName = helperName,
            status = ShiftStatus.CLAIMED,
            lockVersion = target.lockVersion + 1L,
        )
        shiftsFlow.value = current.map { if (it.shiftId == shiftId) updated else it }
        recordFakeEventLocked(
            profileId = eng.profileId,
            engagementId = eng.engagementId,
            eventType = SupportEventType.SHIFT_CLAIMED,
            title = "$helperName đã nhận ca ${updated.timeWindowLabel()}",
            detail = "Ngày ${updated.dayLabel} (Khóa ca #${updated.lockVersion})",
            actorName = helperName,
        )
        Result.success(updated)
    }

    override fun observeSupportEvents(
        profileId: String,
        engagementId: String?,
    ): Flow<List<SupportEventItem>> = supportEventsFlow.map { list ->
        list.filter { event ->
            event.profileId == profileId &&
                (engagementId == null || event.engagementId == null || event.engagementId == engagementId)
        }
    }

    override suspend fun postSupportEvent(
        profileId: String,
        engagementId: String?,
        eventType: SupportEventType,
        title: String,
        detail: String,
        actorName: String,
    ): Result<SupportEventItem> = mutex.withLock {
        val trimmedTitle = title.trim()
        if (profileId.isBlank() || trimmedTitle.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Event title must not be blank"))
        }
        val item = recordFakeEventLocked(
            profileId = profileId,
            engagementId = engagementId,
            eventType = eventType,
            title = trimmedTitle.take(160),
            detail = detail.trim().take(500),
            actorName = actorName.trim().ifBlank { "Thành viên" },
        )
        Result.success(item)
    }

    private fun recordFakeEventLocked(
        profileId: String,
        engagementId: String?,
        eventType: SupportEventType,
        title: String,
        detail: String,
        actorName: String,
    ): SupportEventItem {
        val item = SupportEventItem(
            eventId = "ev-${idCounter.incrementAndGet()}",
            profileId = profileId,
            engagementId = engagementId,
            eventType = eventType,
            title = title,
            detail = detail,
            actorAccountId = FakeAccessChecker.ACTOR_OWNER,
            actorName = actorName,
            createdAtLabel = "15:20",
        )
        supportEventsFlow.value = listOf(item) + supportEventsFlow.value
        return item
    }

    override fun observeAssets(householdId: String): Flow<List<CareAssetItem>> =
        assetsFlow.map { list -> list.filter { it.householdId == householdId } }

    override suspend fun reserveAsset(
        assetId: String,
        borrowerName: String,
        startHour: Int,
        endHour: Int,
    ): Result<CareAssetItem> = mutex.withLock {
        if (startHour !in 0..23 || endHour !in 1..24 || startHour >= endHour) {
            return@withLock Result.failure(ContractError.Forbidden("Invalid reservation hour window"))
        }
        val current = assetsFlow.value
        val existing = current.firstOrNull { it.assetId == assetId }
            ?: return@withLock Result.failure(ContractError.NotFound("Asset not found: $assetId"))
        if (existing.status == CareAssetStatus.OUT_OF_SERVICE || existing.status == CareAssetStatus.NEEDS_CHECK) {
            return@withLock Result.failure(ContractError.Busy("Asset is unavailable for reservation"))
        }
        val overlaps = existing.reservations.any { slot ->
            C10ShiftLockLogic.intervalsOverlap(slot.startHour, slot.endHour, startHour, endHour)
        }
        if (overlaps) {
            return@withLock Result.failure(ContractError.Conflict(message = "Asset reservation time overlaps"))
        }
        val newSlot = AssetReservationSlot(
            reservationId = "res-${idCounter.incrementAndGet()}",
            borrowerName = borrowerName,
            startHour = startHour,
            endHour = endHour,
        )
        val nextStatus = if (existing.status == CareAssetStatus.AVAILABLE) {
            CareAssetStatus.RESERVED
        } else {
            existing.status
        }
        val updated = existing.copy(
            status = nextStatus,
            reservations = existing.reservations + newSlot,
        )
        assetsFlow.value = current.map { if (it.assetId == assetId) updated else it }
        Result.success(updated)
    }

    override suspend fun checkInAssetByQr(
        qrCode: String,
        borrowerName: String,
    ): Result<CareAssetItem> = mutex.withLock {
        val trimmed = qrCode.trim()
        val trimmedBorrower = borrowerName.trim()
        if (trimmedBorrower.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Borrower name must not be blank"))
        }
        val current = assetsFlow.value
        val existing = current.firstOrNull { it.qrCode.equals(trimmed, ignoreCase = true) }
            ?: return@withLock Result.failure(ContractError.NotFound("Unknown QR code: $trimmed"))

        if (existing.status == CareAssetStatus.OUT_OF_SERVICE ||
            existing.status == CareAssetStatus.NEEDS_CHECK
        ) {
            return@withLock Result.failure(
                ContractError.Busy("Asset cannot be checked in while ${existing.status}"),
            )
        }
        if (existing.status == CareAssetStatus.IN_USE) {
            if (existing.currentHolderName.equals(trimmedBorrower, ignoreCase = true)) {
                return@withLock Result.success(existing)
            }
            return@withLock Result.failure(
                ContractError.Conflict(message = "Asset is already held by ${existing.currentHolderName}"),
            )
        }

        val updated = existing.copy(
            currentHolderName = trimmedBorrower,
            status = CareAssetStatus.IN_USE,
        )
        assetsFlow.value = current.map { if (it.assetId == existing.assetId) updated else it }
        Result.success(updated)
    }

    override suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
    ): Result<CareAssetItem> = mutex.withLock {
        val trimmed = qrCode.trim()
        val current = assetsFlow.value
        val existing = current.firstOrNull { it.qrCode.equals(trimmed, ignoreCase = true) }
            ?: return@withLock Result.failure(ContractError.NotFound("Unknown QR code: $trimmed"))
        val nextStatus = when {
            outOfService -> CareAssetStatus.OUT_OF_SERVICE
            needsCheck -> CareAssetStatus.NEEDS_CHECK
            else -> CareAssetStatus.AVAILABLE
        }
        val updated = existing.copy(
            currentHolderName = null,
            status = nextStatus,
            conditionNote = conditionNote.trim().ifBlank { existing.conditionNote },
        )
        assetsFlow.value = current.map { if (it.assetId == existing.assetId) updated else it }
        Result.success(updated)
    }

    override fun observeReplacement(requestId: String): Flow<ShiftReplacementItem?> =
        replacementsFlow.map { list -> list.firstOrNull { it.requestId == requestId } }

    override suspend fun recordCandidateOffer(
        requestId: String,
        candidateId: String,
    ): Result<ShiftReplacementItem> = recordCandidateOffer(requestId, candidateId, "")

    override suspend fun recordCandidateOffer(
        requestId: String,
        candidateId: String,
        handoffNote: String,
    ): Result<ShiftReplacementItem> = mutex.withLock {
        val current = replacementsFlow.value
        val existing = current.firstOrNull { it.requestId == requestId }
            ?: return@withLock Result.failure(ContractError.NotFound("Replacement request not found: $requestId"))
        if (existing.status == ReplacementStatus.REPLACED || existing.status == ReplacementStatus.CANCELED) {
            return@withLock Result.failure(ContractError.Forbidden("Replacement request is already finalized"))
        }
        val candidate = existing.candidates.firstOrNull { it.candidateId == candidateId }
            ?: return@withLock Result.failure(ContractError.NotFound("Candidate not found: $candidateId"))
        if (candidate.hasOverlapConflict) {
            return@withLock Result.failure(ContractError.Conflict(message = "Candidate has a shift overlap"))
        }
        val trimmedNote = handoffNote.trim()
        val updated = existing.copy(
            status = ReplacementStatus.OFFER_RECEIVED,
            handoffNote = if (trimmedNote.isNotEmpty()) trimmedNote else existing.handoffNote,
            candidates = existing.candidates.map {
                if (it.candidateId == candidateId) it.copy(offered = true) else it
            },
        )
        replacementsFlow.value = current.map { if (it.requestId == existing.requestId) updated else it }
        Result.success(updated)
    }

    override suspend fun confirmReplacement(
        requestId: String,
        candidateId: String,
        expectedRevision: Long,
    ): Result<ShiftReplacementItem> = mutex.withLock {
        val current = replacementsFlow.value
        val existing = current.firstOrNull { it.requestId == requestId }
            ?: return@withLock Result.failure(ContractError.NotFound("Replacement request not found: $requestId"))
        if (existing.status == ReplacementStatus.REPLACED || existing.status == ReplacementStatus.CANCELED) {
            return@withLock Result.failure(ContractError.Forbidden("Replacement already finalized"))
        }
        if (existing.revision != expectedRevision) {
            return@withLock Result.failure(
                ContractError.Conflict(
                    serverRevision = existing.revision,
                    message = "Stale replacement revision",
                ),
            )
        }
        val candidate = existing.candidates.firstOrNull { it.candidateId == candidateId }
            ?: return@withLock Result.failure(ContractError.NotFound("Candidate not found: $candidateId"))
        if (!candidate.offered) {
            return@withLock Result.failure(ContractError.Forbidden("Candidate must accept offer before commit"))
        }
        if (candidate.hasOverlapConflict) {
            return@withLock Result.failure(ContractError.Conflict(message = "Candidate has a shift overlap"))
        }
        val updated = existing.copy(
            status = ReplacementStatus.REPLACED,
            revision = existing.revision + 1L,
            confirmedReplacementName = candidate.displayName,
        )
        replacementsFlow.value = current.map { if (it.requestId == existing.requestId) updated else it }
        Result.success(updated)
    }

    override suspend fun markReplacementUnfilled(requestId: String): Result<ShiftReplacementItem> =
        mutex.withLock {
            val current = replacementsFlow.value
            val existing = current.firstOrNull { it.requestId == requestId }
                ?: return@withLock Result.failure(ContractError.NotFound("Replacement request not found: $requestId"))
            if (existing.status == ReplacementStatus.REPLACED) {
                return@withLock Result.failure(ContractError.Forbidden("Already replaced"))
            }
            val updated = existing.copy(
                status = ReplacementStatus.UNFILLED,
                revision = existing.revision + 1L,
            )
            replacementsFlow.value = current.map { if (it.requestId == existing.requestId) updated else it }
            Result.success(updated)
        }

    override suspend fun cancelReplacement(requestId: String): Result<ShiftReplacementItem> =
        mutex.withLock {
            val current = replacementsFlow.value
            val existing = current.firstOrNull { it.requestId == requestId }
                ?: return@withLock Result.failure(ContractError.NotFound("Replacement request not found: $requestId"))
            if (existing.status == ReplacementStatus.REPLACED) {
                return@withLock Result.failure(ContractError.Forbidden("Already replaced"))
            }
            val updated = existing.copy(
                status = ReplacementStatus.CANCELED,
                revision = existing.revision + 1L,
            )
            replacementsFlow.value = current.map { if (it.requestId == existing.requestId) updated else it }
            Result.success(updated)
        }

    private fun seedTasks(): List<CareTaskItem> = listOf(
        CareTaskItem(
            taskId = "task-01",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            title = "Chuẩn bị hồ sơ & đo huyết áp buổi sáng",
            assigneeName = "Chị Lan",
            scheduledTimeLabel = "08:00",
            sourceLabel = "C09",
            status = CareTaskStatus.CLAIMED,
        ),
        CareTaskItem(
            taskId = "task-02",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            title = "Gọi hỏi thăm sau bữa trưa (tham chiếu C11)",
            assigneeName = "—",
            scheduledTimeLabel = "13:00",
            sourceLabel = "C09",
            status = CareTaskStatus.PENDING,
        ),
        CareTaskItem(
            taskId = "task-03",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            title = "Đối chiếu sổ thuốc buổi tối (không tự ghi uống)",
            assigneeName = "Cô Mai",
            scheduledTimeLabel = "20:00",
            sourceLabel = "C10 #01",
            status = CareTaskStatus.IN_PROGRESS,
        ),
    )

    private fun seedHandoffs(): List<CareHandoffItem> = listOf(
        CareHandoffItem(
            handoffId = "handoff-01",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            authorName = "Chị Lan",
            summary = "Đã đo huyết áp sáng (126/80 mmHg), thuốc sáng đã tham chiếu bản ghi C04 hợp lệ.",
            sourceReference = "C07 #v12 · C04 #occ-01",
            status = HandoffStatus.SENT,
            addendums = listOf(
                HandoffAddendum(
                    addendumId = "add-01",
                    authorName = "Chị Lan",
                    note = "Bổ sung: Ông ăn hết bát cháo sáng, tinh thần tỉnh táo.",
                    createdAtLabel = "09:15",
                ),
            ),
        ),
    )

    private fun seedEngagements(): List<SupportEngagementItem> = listOf(
        SupportEngagementItem(
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            helperName = "Cô Mai",
            scopeSummary = "MEDICATION (READ, CONFIRM_INTAKE) · CARE_TASKS_HANDOFF (READ, WRITE)",
            periodLabel = "08/12 - 15/12/2026",
            proposalRevision = 2L,
            status = EngagementStatus.PROPOSED,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
        ),
    )

    private fun seedShifts(): List<SupportShiftItem> = listOf(
        SupportShiftItem(
            shiftId = "shift-01",
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            dayLabel = "2026-12-08",
            startHour = 14,
            endHour = 18,
            assignedHelperName = "Cô Mai",
            status = ShiftStatus.CLAIMED,
            lockVersion = 2L,
        ),
        SupportShiftItem(
            shiftId = "shift-02",
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            dayLabel = "2026-12-08",
            startHour = 16,
            endHour = 20,
            assignedHelperName = null,
            status = ShiftStatus.OPEN,
            lockVersion = 1L,
        ),
        SupportShiftItem(
            shiftId = "shift-03",
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            dayLabel = "2026-12-09",
            startHour = 8,
            endHour = 12,
            assignedHelperName = null,
            status = ShiftStatus.OPEN,
            lockVersion = 1L,
        ),
    )

    private fun seedSupportEvents(): List<SupportEventItem> = listOf(
        SupportEventItem(
            eventId = "ev-01",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            eventType = SupportEventType.SHIFT_CLAIMED,
            title = "Cô Mai đã nhận ca chiều 14:00 - 18:00",
            detail = "Khóa ca nguyên tử thành công, sẵn sàng bàn giao đầu ca.",
            actorAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            actorName = "Cô Mai",
            createdAtLabel = "13:45",
        ),
        SupportEventItem(
            eventId = "ev-02",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            eventType = SupportEventType.COMMUNITY_NOTE,
            title = "Lịch tập vật lý trị liệu cộng đồng chiều Thứ 5",
            detail = "Nhờ người hỗ trợ chuẩn bị sổ khám trước 15:00.",
            actorAccountId = FakeAccessChecker.ACTOR_OWNER,
            actorName = "Chủ hồ sơ",
            createdAtLabel = "10:15",
        ),
    )

    private fun seedAssets(): List<CareAssetItem> = listOf(
        CareAssetItem(
            assetId = "asset-01",
            householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            name = "Omron HEM-7120",
            qrCode = "GLUECK-ASSET-BP01",
            currentHolderName = "Phòng Ông Nội",
            status = CareAssetStatus.AVAILABLE,
            conditionNote = "OK · Battery 100%",
            reservations = listOf(
                AssetReservationSlot("res-01", "Chị Lan", 8, 10),
            ),
        ),
        CareAssetItem(
            assetId = "asset-02",
            householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            name = "Wheelchair Aluminum",
            qrCode = "GLUECK-ASSET-WC02",
            currentHolderName = "Anh Minh",
            status = CareAssetStatus.IN_USE,
            conditionNote = "Brakes OK",
        ),
        CareAssetItem(
            assetId = "asset-03",
            householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            name = "IR Thermometer",
            qrCode = "GLUECK-ASSET-TH03",
            currentHolderName = null,
            status = CareAssetStatus.NEEDS_CHECK,
            conditionNote = "AAA battery low",
        ),
    )

    private fun seedReplacements(): List<ShiftReplacementItem> = listOf(
        ShiftReplacementItem(
            requestId = "shift-req-01",
            shiftId = "shift-01",
            shiftTimeLabel = "2026-12-08 · 14:00 - 18:00",
            originalHelperName = "Cô Mai",
            reason = "Family emergency",
            scopePreview = "MEDICATION + CARE_TASKS_HANDOFF (14:00 - 18:00)",
            pendingTasksCount = 2,
            revision = 1L,
            status = ReplacementStatus.OPEN,
            candidates = listOf(
                ReplacementCandidate("cand-01", "Chị Hoa", hasOverlapConflict = false),
                ReplacementCandidate("cand-02", "Anh Tuấn", hasOverlapConflict = true),
                ReplacementCandidate("cand-03", "Nguyễn Thu Hà", hasOverlapConflict = false),
            ),
        ),
    )
}
