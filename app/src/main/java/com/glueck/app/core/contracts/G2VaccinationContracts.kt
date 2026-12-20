package com.glueck.app.core.contracts

/**
 * Read-only C21 vaccination doses of the active T01 profile, for G3 C08 (#108, #111).
 * Requires `VACCINATION × READ` on [profileId]. Failures use [ContractError].
 */
interface VaccinationScheduleQuery {
    suspend fun doses(profileId: String): Result<VaccinationDoseSnapshot>
}

data class VaccinationDoseSnapshot(
    val profileId: String,
    /** Sorted by [VaccinationDose.atEpochMillis] (undated last), then [VaccinationDose.doseId]. */
    val items: List<VaccinationDose>,
)

/**
 * One dose. Entries merged by DuplicateReview are left out; [duplicateReviewPending] marks a dose that still
 * looks like a duplicate of another one, so C08 should not count both until the user has reviewed them.
 */
data class VaccinationDose(
    val doseId: String,
    val name: String,
    val status: VaccinationDoseStatus,
    /** Appointment of a planned or canceled dose; null while a planned dose has no confirmed day. */
    val appointmentAtEpochMillis: Long?,
    /** Day the dose was given, as reported by the user; null unless [status] is COMPLETED. */
    val performedAtEpochMillis: Long?,
    val lotText: String?,
    val hasCertificate: Boolean,
    val duplicateReviewPending: Boolean,
    /** Version of the saved entry; null for the synthetic FAKE log. */
    val version: Long?,
    val scheduleZoneId: String = "Asia/Ho_Chi_Minh",
) {
    /** The day C08 places the dose on: when it was given, otherwise the appointment. */
    val atEpochMillis: Long? get() = performedAtEpochMillis ?: appointmentAtEpochMillis
}

enum class VaccinationDoseStatus { PLANNED, COMPLETED, CANCELED }
