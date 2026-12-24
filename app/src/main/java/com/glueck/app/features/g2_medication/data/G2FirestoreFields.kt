package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DavMedicationSource
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.google.firebase.firestore.DocumentSnapshot
import java.math.BigDecimal

internal const val G2_KIND = "g2Kind"
internal const val PRESCRIPTION = "prescription"
internal const val RECEIPT_IMPORT = "receiptImport"
internal const val INTAKE = "intake"
internal const val PURCHASE = "purchaseDraft"
internal const val LOT = "lot"
internal const val MOVEMENT = "intakeMovement"
internal const val VACCINATION = "vaccination"
internal const val DISPENSE = "dispense"
internal const val G2_SINGLE_LINE = "line-1"
private const val STOCK_SCALE = 6
private const val STOCK_MAX_MICROS = 900_000_000_000_000L

internal fun MedicationProduct.fields() = mapOf(
    "name" to displayName, "strength" to strengthText, "form" to dosageForm,
    "ingredient" to activeIngredientText, "davId" to dav?.sourceId, "davUrl" to dav?.sourceUrl,
    "davRetrievedAt" to dav?.retrievedAtUtc,
)

internal fun DocumentSnapshot.product() = (get("product") as? Map<*, *>)?.product() ?: throw ContractError.Conflict()

private fun Map<*, *>.product(): MedicationProduct {
    fun required(field: String) = this[field] as? String ?: throw ContractError.Conflict()
    return MedicationProduct(
        displayName = required("name"),
        strengthText = this["strength"] as? String,
        dosageForm = this["form"] as? String,
        dav = (this["davId"] as? Number)?.let { DavMedicationSource(it.toLong(), required("davUrl"), required("davRetrievedAt")) },
        activeIngredientText = this["ingredient"] as? String,
    )
}

internal fun AppliedTransition.fields() = mapOf(
    G2_KIND to TRANSITION, "digest" to digest, "sourceIds" to sourceIds, "prescribedAt" to prescribedAt,
    "appliedAt" to appliedAt, "appliedBy" to appliedBy,
    "lines" to lines.map { line ->
        mapOf(
            "kind" to line.kind.name, "old" to line.old?.fields(), "oldAt" to line.oldAt, "new" to line.new?.fields(),
            "newAt" to line.newAt, "doseText" to line.doseText, "canceledIds" to line.canceledIds, "createdIds" to line.createdIds,
        )
    },
)

internal fun DocumentSnapshot.transition(): AppliedTransition {
    if (getString(G2_KIND) != TRANSITION) throw ContractError.Conflict()
    fun strings(value: Any?) = (value as? List<*>)?.filterIsInstance<String>().orEmpty()
    return AppliedTransition(
        id, text("digest"), strings(get("sourceIds")), number("prescribedAt"), number("appliedAt"), text("appliedBy"),
        (get("lines") as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty().map { line ->
            AppliedLine(
                ChangeKind.entries.firstOrNull { it.name == line["kind"] } ?: throw ContractError.Conflict(),
                (line["old"] as? Map<*, *>)?.product(), line["oldAt"] as? Long, (line["new"] as? Map<*, *>)?.product(),
                line["newAt"] as? Long, line["doseText"] as? String, strings(line["canceledIds"]), strings(line["createdIds"]),
            )
        },
    )
}

internal fun DocumentRevisionRef.fields() = mapOf("id" to documentId, "revision" to revision)

internal fun DocumentSnapshot.evidence() =
    getString("certificate.id")?.let { DocumentRevisionRef(it, number("certificate.revision")) }

internal fun IntakeAllocation.fields() = mapOf(
    "household" to householdId, "lot" to lotId, "quantity" to quantity.stripTrailingZeros().toPlainString(),
    "unit" to unit, "quantityMicros" to quantity.g2Micros(),
)

internal fun DocumentSnapshot.allocation(): IntakeAllocation? =
    getString("allocation.household")?.let {
        IntakeAllocation(it, text("allocation.lot"), decimal("allocation.quantity"), text("allocation.unit"))
    }

internal fun DocumentSnapshot.prescription() = SavedPrescription(id, product(), number("savedAt"), evidence())

internal fun DocumentSnapshot.intake(): SavedIntake = SavedIntake(
    occurrence = MedicationOccurrence(
        getString("occurrenceId") ?: id, getString("scheduleId") ?: id, number("version"),
        getString("medicationId") ?: text("prescriptionId"), product(), getString("doseText"),
        number("scheduledAt"), number("dueAt"), getString("scheduleZoneId") ?: SCHEDULE_ZONE,
        MedicationOccurrenceStatus.valueOf(text("status")),
        MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, text("prescriptionId"), number("sourceAt")),
    ),
    allocation = runCatching { allocation() }.getOrNull(),
    allocationPresent = get("allocation") != null,
    stockDeducted = getBoolean("stockDeducted"),
    recordedAt = getLong("recordedAt"),
    recordedBy = getString("recordedBy"),
    selfReported = getBoolean("selfReported"),
    changedAt = number("changedAt"),
    stockPosting = getString("stockPosting")?.let(StockPosting::valueOf),
    movementId = getString("movementId"),
    corrections = (get("corrections") as? List<*>)?.map { (it as? Map<*, *>)?.correction() ?: throw ContractError.Conflict() }.orEmpty(),
)

internal fun IntakeCorrection.fields() = mapOf(
    "version" to version, "reason" to reason, "correctedAt" to correctedAt, "correctedBy" to correctedBy,
    "recordedAt" to recordedAt, "recordedBy" to recordedBy, "selfReported" to selfReported,
    "stockPosting" to stockPosting?.name, "movementId" to movementId, "reversal" to reversal.name,
)

private fun Map<*, *>.correction(): IntakeCorrection {
    fun number(field: String) = this[field] as? Long ?: throw ContractError.Conflict()
    fun text(field: String) = this[field] as? String ?: throw ContractError.Conflict()
    return IntakeCorrection(
        number("version"), text("reason"), number("correctedAt"), text("correctedBy"), number("recordedAt"),
        this["recordedBy"] as? String, this["selfReported"] as? Boolean,
        (this["stockPosting"] as? String)?.let(StockPosting::valueOf), this["movementId"] as? String,
        StockReversal.valueOf(text("reversal")),
    )
}

internal fun DocumentSnapshot.lot() = StockLot(
    id, id, product(), getLong("quantityMicros")?.g2Quantity() ?: decimal("quantity"), text("unit"), number("expiresAt"),
    getString("batchCode"), getString("location"), getLong("minQuantityMicros")?.g2Quantity(),
)

internal fun DocumentSnapshot.lotBalance() = LotBalance(
    getLong("quantityMicros") ?: decimal("quantity").g2Micros() ?: throw ContractError.Conflict(),
    text("unit"), number("expiresAt"), getString("location"), getLong("minQuantityMicros"),
)

/** A typed stock movement or an intake movement of the lot history. */
internal fun DocumentSnapshot.stockMovement(): StockMovementRecord = StockMovementRecord(
    id = id, lotId = text("lot"),
    type = getString("type")?.let(StockChangeType::valueOf),
    amount = number("amountMicros").g2Quantity(), before = number("beforeMicros").g2Quantity(),
    after = number("afterMicros").g2Quantity(), unit = text("unit"), changedAt = number("changedAt"),
    reason = getString("reason"), fromLocation = getString("fromLocation"), toLocation = getString("toLocation"),
    minQuantity = getLong("minQuantityMicros")?.g2Quantity(),
    reversal = getString(G2_KIND) == INTAKE_REVERSAL,
)

internal fun DocumentSnapshot.vaccination() = SavedVaccination(
    VaccinationDraft(id, text("name"), number("date"), getString("lot"), getBoolean("planned") == true),
    evidence(), number("version"), getLong("reminderAt"),
    getString("status") ?: "ACTIVE", getLong("appointmentAt") ?: number("date"), getLong("performedAt"),
    getString("mergedInto"), (get("distinctFrom") as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
)

internal fun DocumentSnapshot.text(field: String) = getString(field) ?: throw ContractError.Conflict()
internal fun DocumentSnapshot.number(field: String) = getLong(field) ?: throw ContractError.Conflict()
internal fun DocumentSnapshot.decimal(field: String) =
    text(field).toBigDecimalOrNull() ?: throw ContractError.Conflict()

internal fun validDocumentId(id: String) = id.isNotBlank() && '/' !in id && id != "." && id != ".."

/** A fixed precision representation of the same stock unit for exact arithmetic in Rules. */
internal fun BigDecimal.g2Micros(): Long? = try {
    movePointRight(STOCK_SCALE).longValueExact().takeIf { it in 0..STOCK_MAX_MICROS }
} catch (_: ArithmeticException) {
    null
}

private val stockQuantityInput = Regex("[0-9]{1,9}(?:[.,][0-9]{1,6})?")

/** A counted balance: like [parseG2Quantity] but zero is allowed. */
internal fun parseG2Count(text: String): BigDecimal? = text.trim()
    .takeIf(stockQuantityInput::matches)?.replace(',', '.')?.toBigDecimalOrNull()
    ?.takeIf { it.g2Micros() != null }

internal fun parseG2Quantity(text: String): BigDecimal? = parseG2Count(text)?.takeIf { it.signum() > 0 }

internal fun Long.g2Quantity(): BigDecimal = BigDecimal.valueOf(this, STOCK_SCALE).stripTrailingZeros()