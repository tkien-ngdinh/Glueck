package com.glueck.app.features.g4_care_coordination.data

/**
 * Immutable domain models for package G4:
 * S09 (Care Tasks & Append-Only Handoffs), S10 (Support Engagements, Atomic Shift Lock &
 * Community Events), S22 (Shared Care Assets & QR Custody), and S23 (Shift Replacement).
 */

// --- S09: Care Tasks & Append-Only Handoff ---

enum class CareTaskStatus { PENDING, CLAIMED, IN_PROGRESS, DONE }

data class CareTaskItem(
    val taskId: String,
    val profileId: String,
    val title: String,
    val assigneeName: String,
    val scheduledTimeLabel: String,
    val sourceLabel: String,
    val status: CareTaskStatus,
)

enum class HandoffStatus { DRAFT, SENT, ACKNOWLEDGED }

data class HandoffAddendum(
    val addendumId: String,
    val authorName: String,
    val note: String,
    val createdAtLabel: String,
)

data class CareHandoffItem(
    val handoffId: String,
    val profileId: String,
    val authorName: String,
    val summary: String,
    val sourceReference: String,
    val status: HandoffStatus,
    val acknowledgedBy: String? = null,
    val addendums: List<HandoffAddendum> = emptyList(),
)

// --- S10: Support Engagement, Atomic Shifts & Community Events (C10) ---

enum class EngagementStatus { PROPOSED, AGREED, ACTIVE, CLOSED }

enum class EngagementClosureMode { COMPLETED, CANCELED }

data class EngagementClosureResult(
    val engagement: SupportEngagementItem,
    val mode: EngagementClosureMode = EngagementClosureMode.COMPLETED,
    val canceledShiftCount: Int = 0,
    val revokedHelperUids: List<String> = emptyList(),
    val revokedCallIds: List<String> = emptyList(),
)

enum class ShiftStatus { OPEN, CLAIMED, CANCELED }

data class SupportEngagementItem(
    val engagementId: String,
    val helperName: String,
    val scopeSummary: String,
    val periodLabel: String,
    val proposalRevision: Long,
    val status: EngagementStatus,
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val ownerAccountId: String = FakeAccessChecker.ACTOR_OWNER,
    val lastProposedByAccountId: String = "",
    val lastProposedSide: String = "",
    val acceptedByAccountId: String? = null,
    val pendingScopeSummary: String? = null,
)

data class SupportShiftItem(
    val shiftId: String,
    val engagementId: String,
    val dayLabel: String,
    val startHour: Int,
    val endHour: Int,
    val assignedHelperName: String?,
    val status: ShiftStatus,
    val assignedHelperUid: String? = null,
    val lockVersion: Long = 1L,
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
) {
    /** Formats the time window including overnight indicator when endHour <= startHour. */
    fun timeWindowLabel(): String =
        "%02d:00 - %02d:00".format(startHour, endHour)
}

/**
 * Helper-private active shift claim stored under `users/{uid}/shift_claims` to detect
 * cross-engagement and cross-family time overlaps without leaking schedules across families.
 */
data class PersonalShiftClaim(
    val claimId: String,
    val profileId: String,
    val engagementId: String,
    val shiftId: String,
    val dayLabel: String,
    val startHour: Int,
    val endHour: Int,
    val startEpochHour: Long,
    val endEpochHour: Long,
)

enum class SupportEventType {
    ENGAGEMENT_CREATED,
    PROPOSAL_UPDATED,
    PROPOSAL_ACCEPTED,
    ENGAGEMENT_CLOSED,
    SHIFT_CREATED,
    SHIFT_CLAIMED,
    SHIFT_CANCELED,
    COMMUNITY_NOTE,
}

data class SupportEventItem(
    val eventId: String,
    val profileId: String,
    val engagementId: String?,
    val eventType: SupportEventType,
    val title: String,
    val detail: String,
    val actorAccountId: String,
    val actorName: String,
    val createdAtLabel: String,
)

// --- S22: Shared Care Assets ---

enum class CareAssetStatus { AVAILABLE, RESERVED, IN_USE, NEEDS_CHECK, OUT_OF_SERVICE }

data class AssetReservationSlot(
    val reservationId: String,
    val borrowerName: String,
    val startHour: Int,
    val endHour: Int,
) {
    fun windowLabel(): String = "%02d:00 - %02d:00".format(startHour, endHour)
}

data class CareAssetItem(
    val assetId: String,
    val householdId: String,
    val name: String,
    val qrCode: String,
    val currentHolderName: String?,
    val status: CareAssetStatus,
    val conditionNote: String,
    val reservations: List<AssetReservationSlot> = emptyList(),
)

// --- S23: Shift Replacement ---

enum class ReplacementStatus { OPEN, OFFER_RECEIVED, REPLACED, UNFILLED, CANCELED }

data class ReplacementCandidate(
    val candidateId: String,
    val displayName: String,
    val hasOverlapConflict: Boolean,
    val offered: Boolean = false,
    val accountId: String = "",
    val invited: Boolean = false,
)

data class ShiftReplacementItem(
    val requestId: String,
    val shiftId: String,
    val shiftTimeLabel: String,
    val originalHelperName: String,
    val reason: String,
    val handoffNote: String = "",
    val scopePreview: String,
    val pendingTasksCount: Int,
    val revision: Long,
    val status: ReplacementStatus,
    val candidates: List<ReplacementCandidate>,
    val confirmedReplacementName: String? = null,
    val profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
    val engagementId: String? = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
    val shiftDayLabel: String = "",
    val shiftStartHour: Int = 14,
    val shiftEndHour: Int = 18,
    val originalHelperUid: String = "",
    val createdByAccountId: String = "",
    val offeredCandidateId: String? = null,
    val offeredCandidateUid: String? = null,
    val offeredCandidateName: String? = null,
    val confirmedReplacementUid: String? = null,
    val handoffSyncWarning: Boolean = false,
)

// --- S22 (C22): QR Device Pairing & Remote Revocation (#114) ---

enum class DevicePairTokenStatus { ACTIVE, USED, REVOKED, EXPIRED }

data class DevicePairTokenItem(
    val tokenId: String,
    val householdId: String,
    val pairCode: String,
    val qrPayload: String,
    val status: DevicePairTokenStatus,
    val expiresAtEpochMillis: Long,
    val expiresAtLabel: String,
    val consumedByAccountId: String? = null,
    val consumedDeviceId: String? = null,
)

enum class PairedDeviceStatus { ACTIVE, REVOKED }

data class PairedDeviceItem(
    val deviceId: String,
    val householdId: String,
    val ownerAccountId: String,
    val deviceName: String,
    val platform: String = "android",
    val pairedAccountId: String,
    val pairedDisplayName: String,
    val pairTokenId: String,
    val status: PairedDeviceStatus,
    val pairedAtLabel: String,
    val revokedAtLabel: String? = null,
    val revocationReason: String? = null,
)
