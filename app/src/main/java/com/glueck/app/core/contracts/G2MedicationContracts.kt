package com.glueck.app.core.contracts

import java.math.BigDecimal

/** Read-only medication data for the active T01 profile. Failures use [ContractError]. */
interface MedicationSummaryProvider {
    suspend fun currentMedications(profileId: String): Result<MedicationSnapshot<ActiveMedication>>

    /** Reads open occurrences due in [now, untilExclusiveEpochMillis), using the provider clock. */
    suspend fun upcomingIntakes(
        profileId: String,
        untilExclusiveEpochMillis: Long,
    ): Result<MedicationSnapshot<MedicationOccurrence>>

    /** Reads open occurrences in [fromInclusiveEpochMillis, untilExclusiveEpochMillis), including overdue ones. */
    suspend fun openIntakes(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<MedicationSnapshot<MedicationOccurrence>>
}

/** Read-only stock within a household. Authorization is independent of profile access. */
interface CabinetStockQuery {
    suspend fun stock(householdId: String): Result<CabinetStockSnapshot>
}

/** Profile-scoped C04 intake history for the C07 chart, including confirmed C05 postings. */
interface MedicationJournalQuery {
    suspend fun journalIntakes(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<List<MedicationJournalIntake>>
}

data class MedicationJournalIntake(
    val occurrenceId: String,
    val name: String,
    val atEpochMillis: Long,
    val recorded: Boolean,
    val stockPosted: Boolean,
)

data class MedicationSnapshot<T>(
    val profileId: String,
    val items: List<T>,
    val revision: Long?,
    val updatedAtEpochMillis: Long?,
)

data class ActiveMedication(
    val medicationId: String,
    val product: MedicationProduct,
    /** Confirmed directions as recorded in the profile, if available. */
    val doseText: String?,
    val source: MedicationUseSource,
    val lastRecordedIntake: RecordedMedicationIntake?,
)

data class MedicationProduct(
    val displayName: String,
    val strengthText: String?,
    val dosageForm: String?,
    val dav: DavMedicationSource?,
    /** Original source text, if present; never inferred from the medicine name. */
    val activeIngredientText: String? = null,
)

data class DavMedicationSource(
    val sourceId: Long,
    val sourceUrl: String,
    val retrievedAtUtc: String,
)

data class MedicationUseSource(
    val kind: MedicationUseSourceKind,
    val sourceId: String,
    val updatedAtEpochMillis: Long,
)

enum class MedicationUseSourceKind { USER_DECLARED, CONFIRMED_PRESCRIPTION }

data class RecordedMedicationIntake(
    val occurrenceId: String,
    val recordedAtEpochMillis: Long,
    val reportedTakenAtEpochMillis: Long?,
    val source: MedicationIntakeSource,
)

enum class MedicationIntakeSource { SELF_REPORTED, CAREGIVER_REPORTED }

data class MedicationOccurrence(
    val occurrenceId: String,
    val scheduleId: String,
    val scheduleVersion: Long,
    val medicationId: String,
    val product: MedicationProduct,
    val doseText: String?,
    val scheduledAtEpochMillis: Long,
    val dueAtEpochMillis: Long,
    val scheduleZoneId: String,
    val status: MedicationOccurrenceStatus,
    val source: MedicationUseSource,
)

enum class MedicationOccurrenceStatus { SCHEDULED, SNOOZED, RECORDED, CANCELED }

data class CabinetStockSnapshot(
    val householdId: String,
    val updatedAtEpochMillis: Long?,
    val items: List<CabinetStockItem>,
)

data class CabinetStockItem(
    val stockId: String,
    val product: MedicationProduct,
    val availableQuantity: BigDecimal?,
    val unit: String?,
    val lowStockThreshold: BigDecimal?,
) {
    val alert: CabinetStockAlert
        get() = when {
            availableQuantity == null || availableQuantity.signum() < 0 || unit.isNullOrBlank() -> CabinetStockAlert.UNKNOWN
            availableQuantity.signum() == 0 -> CabinetStockAlert.OUT_OF_STOCK
            lowStockThreshold == null || lowStockThreshold.signum() < 0 -> CabinetStockAlert.UNKNOWN
            availableQuantity <= lowStockThreshold -> CabinetStockAlert.LOW
            else -> CabinetStockAlert.IN_STOCK
        }
}

enum class CabinetStockAlert { UNKNOWN, OUT_OF_STOCK, LOW, IN_STOCK }
