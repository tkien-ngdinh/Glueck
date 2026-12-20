package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.MedicationOccurrence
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
)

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
