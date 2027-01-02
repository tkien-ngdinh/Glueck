package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.contracts.ContractError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure domain invariant checker for C10 support engagements and atomic shift locking (#109).
 *
 * Converts `(dayLabel, startHour, endHour)` to absolute epoch-hour intervals `[startEpochHour, endEpochHour)`
 * so overnight shifts spanning two calendar days (e.g. `22:00-06:00` on Dec 20 vs `02:00-06:00` on Dec 21)
 * and cross-engagement/cross-family claims are detected deterministically without API-26+ `java.time` dependencies.
 */
object C10ShiftLockLogic {

    const val CONFLICT_ALREADY_CLAIMED = "SHIFT_ALREADY_CLAIMED"
    const val CONFLICT_OVERLAP = "SHIFT_TIME_OVERLAP"
    const val SIDE_OWNER = "OWNER_SIDE"
    const val SIDE_HELPER = "HELPER_SIDE"

    /** Maps a user's [com.glueck.app.core.auth.CareRole] to its C10 two-party negotiation side. */
    fun sideForRole(role: com.glueck.app.core.auth.CareRole?): String =
        if (role == com.glueck.app.core.auth.CareRole.EXTERNAL_HELPER) SIDE_HELPER else SIDE_OWNER

    /** Collision-free lock token stored in `users/{uid}/shift_day_locks/{epochDay}` hour slots. */
    fun buildShiftLockToken(profileId: String, engagementId: String, shiftId: String): String =
        "$profileId/$engagementId/$shiftId"

    /**
     * Splits a shift into 1 (same-day) or 2 (overnight) per-UTC-day hour-key slices
     * matching `c10ExpectedKeysForShiftDay` in `firebase/firestore.rules`.
     */
    fun dayHourKeysForShift(
        dayLabel: String,
        startHour: Int,
        endHour: Int,
    ): List<Pair<Long, List<String>>>? {
        if (!isValidShiftWindow(startHour, endHour)) return null
        val epochDay = parseIsoDateToEpochDay(dayLabel) ?: return null
        val overnight = endHour <= startHour
        val day0End = if (overnight) 24 else endHour
        val day0Keys = (startHour until day0End).map { "h$it" }
        val result = mutableListOf(epochDay to day0Keys)
        if (overnight && endHour > 0) {
            val day1Keys = (0 until endHour).map { "h$it" }
            result += (epochDay + 1L) to day1Keys
        }
        return result
    }

    /**
     * Normalizes an overnight shift end hour within a local 24h window (e.g. `22..06` -> `22..30`).
     */
    fun normalizeEndHour(startHour: Int, endHour: Int): Int =
        if (endHour <= startHour) endHour + 24 else endHour

    /**
     * Returns true when half-open intervals `[startA, endA)` and `[startB, endB)` overlap.
     */
    fun intervalsOverlap(startA: Long, endA: Long, startB: Long, endB: Long): Boolean =
        startA < endB && startB < endA

    /**
     * Overload for integer hour windows (used by S22 reservation slots).
     */
    fun intervalsOverlap(startA: Int, endA: Int, startB: Int, endB: Int): Boolean =
        startA < endB && startB < endA

    /**
     * Validates shift hour bounds matching `c10ValidShiftHours` in `firebase/firestore.rules`.
     */
    fun isValidShiftWindow(startHour: Int, endHour: Int): Boolean =
        startHour in 0..23 && endHour in 0..24 && startHour != endHour

    /**
     * Parses an ISO-8601 date (`yyyy-MM-dd`) into civil epoch days since `1970-01-01`
     * using Howard Hinnant's Gregorian algorithm (compatible with minSdk 24).
     *
     * @param dayLabel Date string formatted as `yyyy-MM-dd`.
     * @return Epoch day number, or null if malformed.
     */
    fun parseIsoDateToEpochDay(dayLabel: String): Long? {
        val parts = dayLabel.trim().split("-")
        if (parts.size != 3) return null
        val y0 = parts[0].toLongOrNull() ?: return null
        val m0 = parts[1].toLongOrNull() ?: return null
        val d = parts[2].toLongOrNull() ?: return null
        if (m0 !in 1L..12L || d !in 1L..31L) return null
        val y = if (m0 <= 2L) y0 - 1L else y0
        val era = if (y >= 0L) y / 400L else (y - 399L) / 400L
        val yoe = y - era * 400L
        val doy = (153L * (m0 + if (m0 > 2L) -3L else 9L) + 2L) / 5L + d - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146097L + doe - 719468L
    }

    /**
     * Computes absolute epoch-hour interval `[startEpochHour, endEpochHour)` for a shift.
     * Overnight shifts (`endHour <= startHour`) extend seamlessly into the next calendar day.
     *
     * @param dayLabel ISO-8601 shift start date (`yyyy-MM-dd`).
     * @param startHour Shift start hour (`0..23`).
     * @param endHour Shift end hour (`0..24`, `!= startHour`).
     * @return Pair `(startEpochHour, endEpochHour)`, or null when inputs are invalid.
     */
    fun toEpochHourInterval(dayLabel: String, startHour: Int, endHour: Int): Pair<Long, Long>? {
        if (!isValidShiftWindow(startHour, endHour)) return null
        val epochDay = parseIsoDateToEpochDay(dayLabel) ?: return null
        val start = epochDay * 24L + startHour.toLong()
        val duration = (normalizeEndHour(startHour, endHour) - startHour).toLong()
        return start to (start + duration)
    }

    /**
     * Deterministic document ID for `users/{uid}/shift_claims/{claimId}` matching `firestore.rules`.
     */
    fun buildPersonalClaimId(profileId: String, engagementId: String, shiftId: String): String =
        "${profileId}__${engagementId}__${shiftId}"

    /**
     * Evaluates whether [actorUid]/[helperName] can atomically claim [target] given [engagement],
     * [existingShifts] (within the engagement or repository), and [personalActiveClaims]
     * (helper's claimed shifts across ALL engagements and ALL families).
     *
     * @throws ContractError.Forbidden when the parent engagement is already CLOSED.
     * @throws ContractError.Conflict with [CONFLICT_ALREADY_CLAIMED] if shift is not OPEN.
     * @throws ContractError.Conflict with [CONFLICT_OVERLAP] if shift overlaps any claimed shift
     * across same day, adjacent overnight boundary, other engagements, or other families.
     */
    fun validateShiftClaim(
        engagement: SupportEngagementItem,
        target: SupportShiftItem,
        existingShifts: List<SupportShiftItem>,
        actorUid: String?,
        helperName: String,
        personalActiveClaims: List<PersonalShiftClaim> = emptyList(),
    ) {
        if (engagement.status == EngagementStatus.CLOSED) {
            throw ContractError.Forbidden("Cannot claim a shift on a closed engagement")
        }
        if (target.status != ShiftStatus.OPEN || !target.assignedHelperUid.isNullOrBlank()) {
            throw ContractError.Conflict(message = CONFLICT_ALREADY_CLAIMED)
        }

        val targetInterval = toEpochHourInterval(target.dayLabel, target.startHour, target.endHour)
        val targetClaimId = buildPersonalClaimId(engagement.profileId, target.engagementId, target.shiftId)

        // 1. Check against personal shift claims across all engagements and families
        if (targetInterval != null) {
            val crossOverlap = personalActiveClaims.any { claim ->
                claim.claimId != targetClaimId &&
                    intervalsOverlap(
                        claim.startEpochHour,
                        claim.endEpochHour,
                        targetInterval.first,
                        targetInterval.second,
                    )
            }
            if (crossOverlap) {
                throw ContractError.Conflict(message = CONFLICT_OVERLAP)
            }
        }

        // 2. Check against claimed shifts in existingShifts (including cross-day overnight boundaries)
        val hasOverlap = existingShifts.any { other ->
            if (other.shiftId == target.shiftId || other.status != ShiftStatus.CLAIMED) {
                return@any false
            }
            val sameHelper = when {
                !actorUid.isNullOrBlank() && !other.assignedHelperUid.isNullOrBlank() ->
                    other.assignedHelperUid == actorUid
                else -> other.assignedHelperName.equals(helperName, ignoreCase = true)
            }
            if (!sameHelper) return@any false

            val otherInterval = toEpochHourInterval(other.dayLabel, other.startHour, other.endHour)
            if (targetInterval != null && otherInterval != null) {
                intervalsOverlap(
                    otherInterval.first,
                    otherInterval.second,
                    targetInterval.first,
                    targetInterval.second,
                )
            } else {
                other.dayLabel == target.dayLabel && intervalsOverlap(
                    other.startHour,
                    normalizeEndHour(other.startHour, other.endHour),
                    target.startHour,
                    normalizeEndHour(target.startHour, target.endHour),
                )
            }
        }
        if (hasOverlap) {
            throw ContractError.Conflict(message = CONFLICT_OVERLAP)
        }
    }
}

/**
 * Repository contract for G4 screens S09, S10, S22, and S23.
 * S02 directly consumes C02 [com.glueck.app.core.contracts.AccessChecker].
 */
interface G4CareRepository {
    /** Returns true if the signed-in account owns [householdId] (defaults true in FAKE mode). */
    suspend fun isHouseholdOwner(householdId: String): Boolean = true

    /** Returns true if the signed-in account owns [profileId] (defaults true in FAKE mode). */
    suspend fun isProfileOwner(profileId: String): Boolean = true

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

    /** Sends an append-only handoff linked to structured real source IDs (C04/ContactAttempt/C07). */
    suspend fun createAndSendHandoff(
        profileId: String,
        authorName: String,
        summary: String,
        sourceReference: String,
        attachedSourceIds: List<String>,
    ): Result<CareHandoffItem> = createAndSendHandoff(profileId, authorName, summary, sourceReference)

    /** Observes append-only C09 contact attempts for [profileId]. */
    fun observeContactAttempts(profileId: String): Flow<List<ContactAttemptItem>> = emptyFlow()

    /** Records an append-only C09 contact attempt (distinguishing system call metadata vs user note). */
    suspend fun recordContactAttempt(
        profileId: String,
        channel: ContactAttemptChannel,
        outcome: ContactAttemptOutcome,
        contactedName: String,
        summary: String,
        actorName: String,
        isSystemMetadata: Boolean = false,
    ): Result<ContactAttemptItem> =
        Result.failure(ContractError.NotFound("Contact attempts not configured"))

    /** Observes recorded C09-T06 overdue follow-up events for [profileId]. */
    fun observeFollowUpEvents(profileId: String): Flow<List<FollowUpEventItem>> = emptyFlow()

    /**
     * Atomically records an idempotent C09-T06 overdue follow-up event keyed by [eventId].
     * When [eventId] already exists, returns `newlyCreated = false` without writing a duplicate.
     */
    suspend fun recordTaskFollowUpEvent(
        profileId: String,
        taskId: String,
        taskTitle: String,
        assigneeName: String,
        overdueMinutes: Long,
        eventId: String,
    ): Result<FollowUpRecordResult> =
        Result.failure(ContractError.NotFound("Follow-up events not configured"))

    // S10 & C10 Support Engagements, Atomic Shift Lock & Community Events
    fun observeEngagements(
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
        scopedEngagementId: String? = null,
    ): Flow<List<SupportEngagementItem>>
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
        actorUid: String? = null,
        actorSide: String? = null,
    ): Result<SupportEngagementItem>
    suspend fun counterProposeEngagement(
        engagementId: String,
        updatedScopeSummary: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
        expectedRevision: Long? = null,
        actorUid: String? = null,
        actorSide: String? = null,
    ): Result<SupportEngagementItem>
    suspend fun closeEngagement(
        engagementId: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<SupportEngagementItem>

    suspend fun closeOrCancelEngagement(
        engagementId: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
        mode: EngagementClosureMode = EngagementClosureMode.COMPLETED,
    ): Result<EngagementClosureResult> = closeEngagement(engagementId, profileId).map {
        EngagementClosureResult(engagement = it, mode = mode)
    }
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

    // S22 (C22) — Household-aware asset overloads + QR Device Pairing & Remote Revocation (#114)
    suspend fun reserveAsset(
        assetId: String,
        borrowerName: String,
        startHour: Int,
        endHour: Int,
        householdId: String,
    ): Result<CareAssetItem> = reserveAsset(assetId, borrowerName, startHour, endHour)

    suspend fun checkInAssetByQr(
        qrCode: String,
        borrowerName: String,
        householdId: String,
    ): Result<CareAssetItem> = checkInAssetByQr(qrCode, borrowerName)

    /** Checks in a shared care asset with optional condition note and C01 photo document reference. */
    suspend fun checkInAssetByQr(
        qrCode: String,
        borrowerName: String,
        householdId: String,
        conditionNote: String,
        photoDocumentId: String?,
        photoChecksumSha256: String?,
    ): Result<CareAssetItem> = checkInAssetByQr(qrCode, borrowerName, householdId)

    suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
        householdId: String,
    ): Result<CareAssetItem> = returnAssetByQr(qrCode, conditionNote, needsCheck, outOfService)

    /** Returns a shared care asset with optional condition note and C01 photo document reference. */
    suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
        householdId: String,
        photoDocumentId: String?,
        photoChecksumSha256: String?,
    ): Result<CareAssetItem> = returnAssetByQr(qrCode, conditionNote, needsCheck, outOfService, householdId)

    fun observeActivePairToken(householdId: String): Flow<DevicePairTokenItem?> = flowOf(null)

    suspend fun createPairToken(
        householdId: String,
        ttlMinutes: Int = 15,
    ): Result<DevicePairTokenItem> =
        Result.failure(ContractError.NotFound("Device pairing not configured"))

    fun observePairedDevices(householdId: String): Flow<List<PairedDeviceItem>> = emptyFlow()

    suspend fun pairDeviceByQr(
        rawQrPayload: String,
        deviceName: String,
        pairedDisplayName: String,
        fallbackHouseholdId: String = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
    ): Result<PairedDeviceItem> =
        Result.failure(ContractError.NotFound("Device pairing not configured"))

    suspend fun revokePairedDevice(
        householdId: String,
        deviceId: String,
        reason: String = "",
    ): Result<PairedDeviceItem> =
        Result.failure(ContractError.NotFound("Device revocation not configured"))

    // S23 (C23) — Profile-aware shift replacement & decline/creation (#114)
    fun observeReplacements(
        profileId: String,
        scopedEngagementId: String? = null,
    ): Flow<List<ShiftReplacementItem>> = emptyFlow()

    fun observeReplacement(
        requestId: String,
        profileId: String,
    ): Flow<ShiftReplacementItem?> = observeReplacement(requestId)

    suspend fun createReplacementRequest(
        profileId: String,
        engagementId: String?,
        shiftId: String,
        shiftTimeLabel: String,
        originalHelperName: String,
        reason: String,
        handoffNote: String,
        scopePreview: String,
        pendingTasksCount: Int,
        candidates: List<ReplacementCandidate>,
        shiftDayLabel: String = "",
        shiftStartHour: Int = 14,
        shiftEndHour: Int = 18,
        originalHelperUid: String = "",
    ): Result<ShiftReplacementItem> =
        Result.failure(ContractError.NotFound("Replacement creation not configured"))

    /** Requester/owner invites a candidate while keeping request OPEN until that candidate accepts. */
    suspend fun inviteCandidate(
        requestId: String,
        candidateId: String,
        handoffNote: String = "",
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<ShiftReplacementItem> = recordCandidateOffer(requestId, candidateId, handoffNote, profileId)

    suspend fun recordCandidateOffer(
        requestId: String,
        candidateId: String,
        handoffNote: String,
        profileId: String,
    ): Result<ShiftReplacementItem> = recordCandidateOffer(requestId, candidateId, handoffNote)

    suspend fun declineCandidateOffer(
        requestId: String,
        candidateId: String,
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    ): Result<ShiftReplacementItem> =
        Result.failure(ContractError.NotFound("Decline offer not configured"))

    suspend fun confirmReplacement(
        requestId: String,
        candidateId: String,
        expectedRevision: Long,
        profileId: String,
    ): Result<ShiftReplacementItem> = confirmReplacement(requestId, candidateId, expectedRevision)

    /** Confirms shift replacement and generates a C09 handoff including unfinished [pendingTaskTitles]. */
    suspend fun confirmReplacement(
        requestId: String,
        candidateId: String,
        expectedRevision: Long,
        profileId: String,
        pendingTaskTitles: List<String>,
    ): Result<ShiftReplacementItem> = confirmReplacement(requestId, candidateId, expectedRevision, profileId)

    suspend fun markReplacementUnfilled(
        requestId: String,
        profileId: String,
    ): Result<ShiftReplacementItem> = markReplacementUnfilled(requestId)

    suspend fun cancelReplacement(
        requestId: String,
        profileId: String,
    ): Result<ShiftReplacementItem> = cancelReplacement(requestId)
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
    private val contactAttemptsFlow = MutableStateFlow(seedContactAttempts())
    private val followUpEventsFlow = MutableStateFlow<List<FollowUpEventItem>>(emptyList())
    private val engagementsFlow = MutableStateFlow(seedEngagements())
    private val shiftsFlow = MutableStateFlow(seedShifts())
    private val supportEventsFlow = MutableStateFlow(seedSupportEvents())
    private val assetsFlow = MutableStateFlow(seedAssets())
    private val replacementsFlow = MutableStateFlow(seedReplacements())
    private val pairTokensFlow = MutableStateFlow(seedPairTokens())
    private val pairedDevicesFlow = MutableStateFlow(seedPairedDevices())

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
    ): Result<CareHandoffItem> = createAndSendHandoff(
        profileId = profileId,
        authorName = authorName,
        summary = summary,
        sourceReference = sourceReference,
        attachedSourceIds = emptyList(),
    )

    override suspend fun createAndSendHandoff(
        profileId: String,
        authorName: String,
        summary: String,
        sourceReference: String,
        attachedSourceIds: List<String>,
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
            sourceReference = sourceReference.ifBlank { "C09" },
            status = HandoffStatus.SENT,
            createdAtEpochMillis = System.currentTimeMillis(),
            attachedSourceIds = attachedSourceIds.distinct(),
        )
        handoffsFlow.value = listOf(item) + handoffsFlow.value
        Result.success(item)
    }

    override fun observeContactAttempts(profileId: String): Flow<List<ContactAttemptItem>> =
        contactAttemptsFlow.map { list -> list.filter { it.profileId == profileId } }

    override suspend fun recordContactAttempt(
        profileId: String,
        channel: ContactAttemptChannel,
        outcome: ContactAttemptOutcome,
        contactedName: String,
        summary: String,
        actorName: String,
        isSystemMetadata: Boolean,
    ): Result<ContactAttemptItem> = mutex.withLock {
        val trimmedSummary = summary.trim()
        if (profileId.isBlank() || trimmedSummary.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Contact summary must not be blank"))
        }
        val now = System.currentTimeMillis()
        val item = ContactAttemptItem(
            attemptId = "contact-${idCounter.incrementAndGet()}",
            profileId = profileId,
            channel = channel,
            outcome = outcome,
            contactedName = contactedName.trim().ifBlank { "Người thân" },
            summary = trimmedSummary.take(500),
            actorName = actorName.trim().ifBlank { "Người chăm sóc" },
            recordedAtLabel = C09CareCoordinationLogic.formatHourMinute(now),
            recordedAtEpochMillis = now,
            isSystemMetadata = isSystemMetadata,
        )
        contactAttemptsFlow.value = listOf(item) + contactAttemptsFlow.value
        Result.success(item)
    }

    override fun observeFollowUpEvents(profileId: String): Flow<List<FollowUpEventItem>> =
        followUpEventsFlow.map { list -> list.filter { it.profileId == profileId } }

    override suspend fun recordTaskFollowUpEvent(
        profileId: String,
        taskId: String,
        taskTitle: String,
        assigneeName: String,
        overdueMinutes: Long,
        eventId: String,
    ): Result<FollowUpRecordResult> = mutex.withLock {
        if (profileId.isBlank() || taskId.isBlank() || eventId.isBlank()) {
            return@withLock Result.failure(ContractError.Forbidden("Invalid follow-up event parameters"))
        }
        val existing = followUpEventsFlow.value.firstOrNull {
            it.profileId == profileId && it.eventId == eventId
        }
        if (existing != null) {
            return@withLock Result.success(FollowUpRecordResult(event = existing, newlyCreated = false))
        }
        val created = FollowUpEventItem(
            eventId = eventId,
            profileId = profileId,
            taskId = taskId,
            taskTitle = taskTitle.trim(),
            assigneeName = assigneeName.trim().ifBlank { "—" },
            overdueMinutes = overdueMinutes.coerceAtLeast(0L),
            triggeredByAccountId = FakeAccessChecker.ACTOR_OWNER,
            createdAtEpochMillis = System.currentTimeMillis(),
        )
        followUpEventsFlow.value = listOf(created) + followUpEventsFlow.value
        Result.success(FollowUpRecordResult(event = created, newlyCreated = true))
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

    override fun observeEngagements(
        profileId: String,
        scopedEngagementId: String?,
    ): Flow<List<SupportEngagementItem>> = engagementsFlow.map { list ->
        list.filter { item ->
            item.profileId == profileId &&
                (scopedEngagementId.isNullOrBlank() || item.engagementId == scopedEngagementId)
        }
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
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            lastProposedByAccountId = FakeAccessChecker.ACTOR_OWNER,
            lastProposedSide = C10ShiftLockLogic.SIDE_OWNER,
            acceptedByAccountId = null,
            pendingScopeSummary = null,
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
        actorUid: String?,
        actorSide: String?,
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
        val effectiveActor = actorUid?.takeIf { it.isNotBlank() } ?: FakeAccessChecker.ACTOR_OWNER
        val effectiveSide = actorSide?.takeIf { it.isNotBlank() }
            ?: if (effectiveActor == FakeAccessChecker.ACTOR_EXTERNAL_HELPER) {
                C10ShiftLockLogic.SIDE_HELPER
            } else {
                C10ShiftLockLogic.SIDE_OWNER
            }
        if (existing.lastProposedByAccountId.isNotBlank() && existing.lastProposedByAccountId == effectiveActor) {
            return@withLock Result.failure(
                ContractError.Forbidden("Proposer cannot self-approve their own proposal"),
            )
        }
        if (existing.lastProposedSide.isNotBlank() && existing.lastProposedSide == effectiveSide) {
            return@withLock Result.failure(
                ContractError.Forbidden("Same side cannot self-approve; opposite party must confirm"),
            )
        }
        val promotedScope = existing.pendingScopeSummary?.takeIf { it.isNotBlank() } ?: existing.scopeSummary
        val updated = existing.copy(
            scopeSummary = promotedScope,
            pendingScopeSummary = null,
            status = EngagementStatus.ACTIVE,
            proposalRevision = existing.proposalRevision + 1L,
            acceptedByAccountId = effectiveActor,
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
        expectedRevision: Long?,
        actorUid: String?,
        actorSide: String?,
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
        if (expectedRevision != null && existing.proposalRevision != expectedRevision) {
            return@withLock Result.failure(
                ContractError.Conflict(
                    serverRevision = existing.proposalRevision,
                    message = "Stale proposal revision",
                ),
            )
        }
        val effectiveActor = actorUid?.takeIf { it.isNotBlank() } ?: FakeAccessChecker.ACTOR_OWNER
        val effectiveSide = actorSide?.takeIf { it.isNotBlank() }
            ?: if (effectiveActor == FakeAccessChecker.ACTOR_EXTERNAL_HELPER) {
                C10ShiftLockLogic.SIDE_HELPER
            } else {
                C10ShiftLockLogic.SIDE_OWNER
            }
        // Spec step 6: on ACTIVE engagement, preserve active scopeSummary until counterparty confirms
        val updated = if (existing.status == EngagementStatus.ACTIVE) {
            existing.copy(
                pendingScopeSummary = trimmed,
                proposalRevision = existing.proposalRevision + 1L,
                lastProposedByAccountId = effectiveActor,
                lastProposedSide = effectiveSide,
            )
        } else {
            existing.copy(
                scopeSummary = trimmed,
                pendingScopeSummary = null,
                status = EngagementStatus.PROPOSED,
                proposalRevision = existing.proposalRevision + 1L,
                lastProposedByAccountId = effectiveActor,
                lastProposedSide = effectiveSide,
                acceptedByAccountId = null,
            )
        }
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

    override suspend fun closeOrCancelEngagement(
        engagementId: String,
        profileId: String,
        mode: EngagementClosureMode,
    ): Result<EngagementClosureResult> = closeEngagement(engagementId, profileId).map { closed ->
        val canceledShifts = shiftsFlow.value.count {
            it.engagementId == engagementId && it.status == ShiftStatus.CANCELED
        }
        EngagementClosureResult(
            engagement = closed,
            mode = mode,
            canceledShiftCount = canceledShifts,
            revokedHelperUids = listOf(FakeAccessChecker.ACTOR_EXTERNAL_HELPER),
        )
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
            profileId = eng.profileId,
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
            // Passes ALL shifts across all engagements/profiles to enforce cross-engagement & cross-day overlap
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
            detail = "Ngày ${updated.dayLabel}",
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
                (engagementId == null || event.engagementId == engagementId)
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

    override fun observeActivePairToken(householdId: String): Flow<DevicePairTokenItem?> =
        pairTokensFlow.map { list ->
            val now = System.currentTimeMillis()
            list.firstOrNull {
                it.householdId == householdId &&
                    it.status == DevicePairTokenStatus.ACTIVE &&
                    it.expiresAtEpochMillis > now
            }
        }

    override suspend fun createPairToken(
        householdId: String,
        ttlMinutes: Int,
    ): Result<DevicePairTokenItem> = mutex.withLock {
        val hId = householdId.trim()
        if (hId.isEmpty() || ttlMinutes !in 1..60) {
            return@withLock Result.failure(ContractError.Forbidden("Invalid household or TTL"))
        }
        val tokenId = "tok-${idCounter.incrementAndGet()}"
        val pairCode = C22QrCodec.generatePairCode()
        val expiresAt = System.currentTimeMillis() + ttlMinutes * 60_000L
        val created = DevicePairTokenItem(
            tokenId = tokenId,
            householdId = hId,
            pairCode = pairCode,
            qrPayload = C22QrCodec.encodePairPayload(hId, tokenId, pairCode),
            status = DevicePairTokenStatus.ACTIVE,
            expiresAtEpochMillis = expiresAt,
            expiresAtLabel = "14:45",
        )
        pairTokensFlow.value = listOf(created) + pairTokensFlow.value.map { existing ->
            if (existing.householdId == hId && existing.status == DevicePairTokenStatus.ACTIVE) {
                existing.copy(status = DevicePairTokenStatus.REVOKED)
            } else {
                existing
            }
        }
        Result.success(created)
    }

    override fun observePairedDevices(householdId: String): Flow<List<PairedDeviceItem>> =
        pairedDevicesFlow.map { list -> list.filter { it.householdId == householdId } }

    override suspend fun pairDeviceByQr(
        rawQrPayload: String,
        deviceName: String,
        pairedDisplayName: String,
        fallbackHouseholdId: String,
    ): Result<PairedDeviceItem> = mutex.withLock {
        val trimmedDevice = deviceName.trim().take(80)
        val trimmedName = pairedDisplayName.trim().take(80)
        if (trimmedDevice.isEmpty() || trimmedName.isEmpty()) {
            return@withLock Result.failure(ContractError.Forbidden("Device name and display name required"))
        }
        val parsed = C22QrCodec.parseQrCode(rawQrPayload)
        val matchedToken = when (parsed) {
            is C22ScannedCode.PairToken -> pairTokensFlow.value.firstOrNull {
                it.householdId == parsed.householdId &&
                    it.tokenId == parsed.tokenId &&
                    it.pairCode.equals(parsed.pairCode, ignoreCase = true)
            }
            is C22ScannedCode.ManualPairCode -> pairTokensFlow.value.firstOrNull {
                it.householdId == fallbackHouseholdId &&
                    it.pairCode.equals(parsed.pairCode, ignoreCase = true)
            }
            else -> return@withLock Result.failure(ContractError.Forbidden("QR code is not a valid pairing token"))
        } ?: return@withLock Result.failure(ContractError.NotFound("Pairing token not found"))

        if (matchedToken.status != DevicePairTokenStatus.ACTIVE) {
            return@withLock Result.failure(ContractError.Conflict(message = "Pairing token already used or revoked"))
        }
        if (System.currentTimeMillis() >= matchedToken.expiresAtEpochMillis) {
            pairTokensFlow.value = pairTokensFlow.value.map {
                if (it.tokenId == matchedToken.tokenId) it.copy(status = DevicePairTokenStatus.EXPIRED) else it
            }
            return@withLock Result.failure(ContractError.Expired("Pairing token has expired"))
        }

        val deviceId = "dev-${idCounter.incrementAndGet()}"
        val pairedAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER
        val pairedDevice = PairedDeviceItem(
            deviceId = deviceId,
            householdId = matchedToken.householdId,
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            deviceName = trimmedDevice,
            pairedAccountId = pairedAccountId,
            pairedDisplayName = trimmedName,
            pairTokenId = matchedToken.tokenId,
            status = PairedDeviceStatus.ACTIVE,
            pairedAtLabel = "14:25",
        )
        pairTokensFlow.value = pairTokensFlow.value.map {
            if (it.tokenId == matchedToken.tokenId) {
                it.copy(
                    status = DevicePairTokenStatus.USED,
                    consumedByAccountId = pairedAccountId,
                    consumedDeviceId = deviceId,
                )
            } else {
                it
            }
        }
        pairedDevicesFlow.value = listOf(pairedDevice) + pairedDevicesFlow.value
        Result.success(pairedDevice)
    }

    override suspend fun revokePairedDevice(
        householdId: String,
        deviceId: String,
        reason: String,
    ): Result<PairedDeviceItem> = mutex.withLock {
        val existing = pairedDevicesFlow.value.firstOrNull {
            it.householdId == householdId && it.deviceId == deviceId
        } ?: return@withLock Result.failure(ContractError.NotFound("Paired device not found: $deviceId"))
        if (existing.status == PairedDeviceStatus.REVOKED) {
            return@withLock Result.success(existing)
        }
        val revoked = existing.copy(
            status = PairedDeviceStatus.REVOKED,
            revokedAtLabel = "14:30",
            revocationReason = reason.trim().ifEmpty { null },
        )
        pairedDevicesFlow.value = pairedDevicesFlow.value.map {
            if (it.deviceId == deviceId && it.householdId == householdId) revoked else it
        }
        Result.success(revoked)
    }

    override fun observeReplacements(
        profileId: String,
        scopedEngagementId: String?,
    ): Flow<List<ShiftReplacementItem>> = replacementsFlow.map { list ->
        list.filter { item ->
            item.profileId == profileId &&
                (scopedEngagementId.isNullOrBlank() || item.engagementId == scopedEngagementId)
        }
    }

    override suspend fun createReplacementRequest(
        profileId: String,
        engagementId: String?,
        shiftId: String,
        shiftTimeLabel: String,
        originalHelperName: String,
        reason: String,
        handoffNote: String,
        scopePreview: String,
        pendingTasksCount: Int,
        candidates: List<ReplacementCandidate>,
        shiftDayLabel: String,
        shiftStartHour: Int,
        shiftEndHour: Int,
        originalHelperUid: String,
    ): Result<ShiftReplacementItem> = mutex.withLock {
        val reqId = "shift-req-${idCounter.incrementAndGet()}"
        val item = ShiftReplacementItem(
            requestId = reqId,
            shiftId = shiftId,
            shiftTimeLabel = shiftTimeLabel,
            originalHelperName = originalHelperName,
            reason = reason,
            handoffNote = handoffNote,
            scopePreview = scopePreview,
            pendingTasksCount = pendingTasksCount,
            revision = 1L,
            status = ReplacementStatus.OPEN,
            candidates = candidates,
            profileId = profileId,
            engagementId = engagementId,
            shiftDayLabel = shiftDayLabel,
            shiftStartHour = shiftStartHour,
            shiftEndHour = shiftEndHour,
            originalHelperUid = originalHelperUid,
        )
        replacementsFlow.value = listOf(item) + replacementsFlow.value
        Result.success(item)
    }

    override suspend fun inviteCandidate(
        requestId: String,
        candidateId: String,
        handoffNote: String,
        profileId: String,
    ): Result<ShiftReplacementItem> = mutex.withLock {
        val current = replacementsFlow.value
        val existing = current.firstOrNull { it.requestId == requestId }
            ?: return@withLock Result.failure(ContractError.NotFound("Replacement request not found: $requestId"))
        val cand = existing.candidates.firstOrNull { it.candidateId == candidateId }
            ?: return@withLock Result.failure(ContractError.NotFound("Candidate not found: $candidateId"))
        if (cand.hasOverlapConflict) {
            return@withLock Result.failure(ContractError.Conflict(message = "Candidate has a shift overlap"))
        }
        val nextNote = handoffNote.trim().ifEmpty { existing.handoffNote }
        val updated = existing.copy(
            handoffNote = nextNote,
            candidates = existing.candidates.map {
                if (it.candidateId == candidateId) it.copy(invited = true) else it
            },
            revision = existing.revision + 1L,
        )
        replacementsFlow.value = current.map { if (it.requestId == existing.requestId) updated else it }
        Result.success(updated)
    }

    override suspend fun declineCandidateOffer(
        requestId: String,
        candidateId: String,
        profileId: String,
    ): Result<ShiftReplacementItem> = mutex.withLock {
        val current = replacementsFlow.value
        val existing = current.firstOrNull { it.requestId == requestId }
            ?: return@withLock Result.failure(ContractError.NotFound("Replacement request not found: $requestId"))
        if (existing.status == ReplacementStatus.REPLACED || existing.status == ReplacementStatus.CANCELED) {
            return@withLock Result.failure(ContractError.Forbidden("Replacement request is already finalized"))
        }
        if (existing.candidates.none { it.candidateId == candidateId }) {
            return@withLock Result.failure(ContractError.NotFound("Candidate not found: $candidateId"))
        }
        val updatedCandidates = existing.candidates.map {
            if (it.candidateId == candidateId) it.copy(offered = false) else it
        }
        val hasRemainingOffers = updatedCandidates.any { it.offered && !it.hasOverlapConflict }
        val updated = existing.copy(
            status = if (hasRemainingOffers) ReplacementStatus.OFFER_RECEIVED else ReplacementStatus.OPEN,
            revision = existing.revision + 1L,
            candidates = updatedCandidates,
        )
        replacementsFlow.value = current.map { if (it.requestId == existing.requestId) updated else it }
        Result.success(updated)
    }

    private fun seedPairTokens(): List<DevicePairTokenItem> = listOf(
        DevicePairTokenItem(
            tokenId = "tok-seed-01",
            householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            pairCode = "GLK-PAIR-8492",
            qrPayload = C22QrCodec.encodePairPayload(
                FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
                "tok-seed-01",
                "GLK-PAIR-8492",
            ),
            status = DevicePairTokenStatus.ACTIVE,
            expiresAtEpochMillis = System.currentTimeMillis() + 15 * 60_000L,
            expiresAtLabel = "14:45",
        ),
    )

    private fun seedPairedDevices(): List<PairedDeviceItem> = listOf(
        PairedDeviceItem(
            deviceId = "dev-seed-01",
            householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            deviceName = "Pixel 8",
            pairedAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            pairedDisplayName = "Cô Mai",
            pairTokenId = "tok-seed-prev-01",
            status = PairedDeviceStatus.ACTIVE,
            pairedAtLabel = "14:20",
        ),
        PairedDeviceItem(
            deviceId = "dev-seed-02",
            householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            deviceName = "Galaxy A54",
            pairedAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            pairedDisplayName = "Chị Lan",
            pairTokenId = "tok-seed-prev-02",
            status = PairedDeviceStatus.REVOKED,
            pairedAtLabel = "08:30",
            revokedAtLabel = "09:10",
            revocationReason = "Kết thúc ca hỗ trợ",
        ),
    )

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
    ): Result<CareAssetItem> = checkInAssetByQr(
        qrCode = qrCode,
        borrowerName = borrowerName,
        householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
        conditionNote = "",
        photoDocumentId = null,
        photoChecksumSha256 = null,
    )

    override suspend fun checkInAssetByQr(
        qrCode: String,
        borrowerName: String,
        householdId: String,
        conditionNote: String,
        photoDocumentId: String?,
        photoChecksumSha256: String?,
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

        val now = System.currentTimeMillis()
        val custodyId = "CUST-${idCounter.incrementAndGet()}"
        val cleanNote = conditionNote.trim().ifBlank { existing.conditionNote }
        val report = ConditionReportItem(
            reportId = "cr-${idCounter.incrementAndGet()}",
            assetId = existing.assetId,
            phase = ConditionReportPhase.CHECK_IN,
            conditionNote = cleanNote,
            photoDocumentId = photoDocumentId?.takeIf { it.isNotBlank() },
            photoChecksumSha256 = photoChecksumSha256?.takeIf { it.isNotBlank() },
            actorName = trimmedBorrower,
            actorAccountId = FakeAccessChecker.ACTOR_OWNER,
            recordedAtLabel = C09CareCoordinationLogic.formatHourMinute(now),
            recordedAtEpochMillis = now,
        )
        val updated = existing.copy(
            currentHolderName = trimmedBorrower,
            status = CareAssetStatus.IN_USE,
            conditionNote = cleanNote,
            conditionReports = (existing.conditionReports + report).takeLast(20),
            activeCustodyRecordId = custodyId,
        )
        assetsFlow.value = current.map { if (it.assetId == existing.assetId) updated else it }
        Result.success(updated)
    }

    override suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
    ): Result<CareAssetItem> = returnAssetByQr(
        qrCode = qrCode,
        conditionNote = conditionNote,
        needsCheck = needsCheck,
        outOfService = outOfService,
        householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
        photoDocumentId = null,
        photoChecksumSha256 = null,
    )

    override suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
        householdId: String,
        photoDocumentId: String?,
        photoChecksumSha256: String?,
    ): Result<CareAssetItem> = mutex.withLock {
        val trimmed = qrCode.trim()
        val current = assetsFlow.value
        val existing = current.firstOrNull { it.qrCode.equals(trimmed, ignoreCase = true) }
            ?: return@withLock Result.failure(ContractError.NotFound("Unknown QR code: $trimmed"))
        val canReturnOrReport = if (outOfService) {
            existing.status == CareAssetStatus.IN_USE || existing.status == CareAssetStatus.AVAILABLE
        } else {
            existing.status == CareAssetStatus.IN_USE
        }
        if (!canReturnOrReport) {
            return@withLock Result.failure(
                ContractError.Conflict(message = "Asset ${existing.assetId} is not IN_USE (${existing.status})"),
            )
        }
        val nextStatus = when {
            outOfService -> CareAssetStatus.OUT_OF_SERVICE
            needsCheck -> CareAssetStatus.NEEDS_CHECK
            else -> CareAssetStatus.AVAILABLE
        }
        val now = System.currentTimeMillis()
        val cleanNote = conditionNote.trim().ifBlank { existing.conditionNote }
        val report = ConditionReportItem(
            reportId = "cr-${idCounter.incrementAndGet()}",
            assetId = existing.assetId,
            phase = ConditionReportPhase.RETURN,
            conditionNote = cleanNote,
            photoDocumentId = photoDocumentId?.takeIf { it.isNotBlank() },
            photoChecksumSha256 = photoChecksumSha256?.takeIf { it.isNotBlank() },
            actorName = existing.currentHolderName ?: "Thành viên",
            actorAccountId = FakeAccessChecker.ACTOR_OWNER,
            recordedAtLabel = C09CareCoordinationLogic.formatHourMinute(now),
            recordedAtEpochMillis = now,
        )
        val updated = existing.copy(
            currentHolderName = null,
            status = nextStatus,
            conditionNote = cleanNote,
            conditionReports = (existing.conditionReports + report).takeLast(20),
            activeCustodyRecordId = null,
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
    ): Result<ShiftReplacementItem> = confirmReplacement(
        requestId = requestId,
        candidateId = candidateId,
        expectedRevision = expectedRevision,
        profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
        pendingTaskTitles = emptyList(),
    )

    override suspend fun confirmReplacement(
        requestId: String,
        candidateId: String,
        expectedRevision: Long,
        profileId: String,
        pendingTaskTitles: List<String>,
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
            confirmedReplacementUid = candidate.accountId.ifBlank { null },
        )
        replacementsFlow.value = current.map { if (it.requestId == existing.requestId) updated else it }
        shiftsFlow.value = shiftsFlow.value.map { shift ->
            if (shift.shiftId == existing.shiftId) {
                shift.copy(
                    status = ShiftStatus.CLAIMED,
                    assignedHelperName = candidate.displayName,
                    assignedHelperUid = candidate.accountId.ifBlank { shift.assignedHelperUid },
                    lockVersion = shift.lockVersion + 1L,
                )
            } else {
                shift
            }
        }

        // Automatically generate an append-only C09 handoff including unfinished C09 tasks (#132)
        val effectiveTasks = pendingTaskTitles.ifEmpty {
            tasksFlow.value
                .filter { it.profileId == existing.profileId && it.status != CareTaskStatus.DONE }
                .map { it.title }
        }
        val handoffSummary = C23ShiftReplacementLogic.buildReplacementHandoffSummary(
            shiftTimeLabel = updated.shiftTimeLabel,
            originalHelperName = updated.originalHelperName,
            replacementHelperName = candidate.displayName,
            handoffNote = updated.handoffNote,
            pendingTaskTitles = effectiveTasks,
        )
        val generatedHandoff = CareHandoffItem(
            handoffId = "handoff-${idCounter.incrementAndGet()}",
            profileId = existing.profileId,
            authorName = "Chủ hồ sơ",
            summary = handoffSummary,
            sourceReference = "C23 · ${updated.shiftId}",
            status = HandoffStatus.SENT,
            createdAtEpochMillis = System.currentTimeMillis(),
            attachedSourceIds = listOf("c23:${updated.requestId}"),
        )
        handoffsFlow.value = listOf(generatedHandoff) + handoffsFlow.value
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

    private fun seedContactAttempts(): List<ContactAttemptItem> = listOf(
        ContactAttemptItem(
            attemptId = "contact-01",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            channel = ContactAttemptChannel.C11_CALL,
            outcome = ContactAttemptOutcome.CONNECTED,
            contactedName = "Chị Lan",
            summary = "Trao đổi lịch tái khám và giấy tờ mang theo",
            actorName = "Cô Mai",
            recordedAtLabel = "09:10",
            recordedAtEpochMillis = System.currentTimeMillis(),
            isSystemMetadata = false,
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
            periodLabel = "21/12 - 28/12/2026",
            proposalRevision = 2L,
            status = EngagementStatus.PROPOSED,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            lastProposedByAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            lastProposedSide = C10ShiftLockLogic.SIDE_HELPER,
            acceptedByAccountId = null,
            pendingScopeSummary = null,
        ),
        SupportEngagementItem(
            engagementId = "engagement-02",
            helperName = "Chị Lan",
            scopeSummary = "Hỗ trợ theo ca và bàn giao chăm sóc",
            periodLabel = "10/12 - 17/12/2026",
            proposalRevision = 3L,
            status = EngagementStatus.CLOSED,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
            lastProposedByAccountId = FakeAccessChecker.ACTOR_OWNER,
            lastProposedSide = C10ShiftLockLogic.SIDE_OWNER,
            acceptedByAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            pendingScopeSummary = null,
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
            title = "Cô Mai đã nhận ca 14:00 - 18:00",
            detail = "Ngày 2026-12-21",
            actorAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
            actorName = "Cô Mai",
            createdAtLabel = "15:20",
        ),
        SupportEventItem(
            eventId = "ev-02",
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            eventType = SupportEventType.COMMUNITY_NOTE,
            title = "Nhắc mang sổ đo huyết áp ca chiều",
            detail = "",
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
