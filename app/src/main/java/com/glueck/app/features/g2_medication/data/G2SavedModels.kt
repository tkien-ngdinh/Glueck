package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import java.math.BigDecimal

internal data class SavedPrescription(
    val id: String,
    val product: MedicationProduct,
    val savedAt: Long,
    val evidence: DocumentRevisionRef? = null,
)

internal data class IntakeAllocation(
    val householdId: String,
    val lotId: String,
    val quantity: BigDecimal,
    val unit: String,
)

internal data class ScheduleInput(
    val id: String,
    val prescriptionId: String,
    val dueAt: Long,
    val doseText: String?,
    val allocation: IntakeAllocation?,
)

internal enum class StockPosting { UNLINKED, PENDING, POSTED }

/** What happened to the stock a corrected record had taken. */
internal enum class StockReversal {
    /** The record had not posted to a lot. */
    NONE,

    /** The amount went back to the lot in the same commit. */
    POSTED,

    /** The actor may not write the household stock, so the lot still counts the dose as used. */
    PENDING,

    /** The lot was counted after the record took its stock, so the counted balance is already right and stays. */
    COUNTED,
}

/**
 * C04 CorrectionEvent: a recorded result that was entered by mistake. The dose is open again and this entry keeps
 * the withdrawn record as it was, with the mandatory [reason].
 */
internal data class IntakeCorrection(
    /** Version of the dose while it was recorded; one correction per version. */
    val version: Long,
    val reason: String,
    val correctedAt: Long,
    val correctedBy: String,
    val recordedAt: Long,
    val recordedBy: String?,
    val selfReported: Boolean?,
    val stockPosting: StockPosting?,
    val movementId: String?,
    val reversal: StockReversal,
)

internal const val MAX_CORRECTION_REASON = 200
internal const val MAX_CORRECTIONS = 20

/** The trimmed reason, or a conflict when it is missing or too long. */
internal fun correctionReason(text: String): String =
    text.trim().takeIf { it.length in 1..MAX_CORRECTION_REASON } ?: throw com.glueck.app.core.contracts.ContractError.Conflict()

internal data class SavedIntake(
    val occurrence: MedicationOccurrence,
    val allocation: IntakeAllocation?,
    val stockDeducted: Boolean?,
    val recordedAt: Long?,
    val recordedBy: String?,
    val selfReported: Boolean?,
    val changedAt: Long,
    val stockPosting: StockPosting? = null,
    val movementId: String? = null,
    val allocationPresent: Boolean = allocation != null,
    /** Oldest first. */
    val corrections: List<IntakeCorrection> = emptyList(),
)

/**
 * ID of the movement that confirming this dose at [version] posts. A dose confirmed again after a correction needs
 * a new one, because the first movement and its reversal both stay in the ledger.
 */
internal fun SavedIntake.nextMovementId(version: Long): String =
    "movement-" + occurrence.occurrenceId + if (corrections.isEmpty()) "" else "-v" + (version + 1)

/** Stock still held by the withdrawn record: confirming again must reuse it instead of taking a second amount. */
internal val SavedIntake.heldMovementId: String?
    get() = corrections.heldMovementId

internal fun SavedIntake.row() =
    DayIntake(occurrence, stockDeducted, stockPosting, corrections, allocation?.householdId)

/** Doses recorded in the [EARLIER_DAYS] days before [today], the start of a day. Newest record first. */
internal fun List<SavedIntake>.recordedBefore(today: Long): List<SavedIntake> {
    val start = demoDay(today, -EARLIER_DAYS).timeInMillis
    return filter { it.occurrence.status == MedicationOccurrenceStatus.RECORDED && it.changedAt in start until today }
        .sortedByDescending { it.changedAt }
}

internal val List<IntakeCorrection>.heldMovementId: String?
    get() = lastOrNull()?.takeIf { it.reversal == StockReversal.PENDING }?.movementId

/** The household side of a confirmed bill, before and after its lot is posted. */
internal data class SavedReceipt(val id: String, val product: MedicationProduct, val savedAt: Long)

internal data class PurchaseDraft(val id: String, val product: MedicationProduct)

internal data class VaccinationDraft(
    val id: String,
    val name: String,
    val date: Long,
    val lot: String?,
    val planned: Boolean,
)

internal data class SavedVaccination(
    val draft: VaccinationDraft,
    val certificate: DocumentRevisionRef?,
    val version: Long,
    val reminderAt: Long?,
    val status: String = "ACTIVE",
    val appointmentAt: Long = draft.date,
    val performedAt: Long? = null,
    /** Set when DuplicateReview merged this entry into another one (status [MERGED]). */
    val mergedInto: String? = null,
    /** Entries the user confirmed are separate doses, so DuplicateReview no longer pairs them. */
    val distinctFrom: Set<String> = emptySet(),
)
