package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import java.math.BigDecimal

/*
 * C05 stock operations (#108). The rules here are shared by FAKE and Firestore: both read the lot,
 * plan the change with [planStockChange] and write the lot and its movement together.
 */

internal const val STOCK_MOVEMENT = "stockMovement"

/** Gives back what a corrected intake took from the lot (#126). Its ID follows from the movement it reverses. */
internal const val INTAKE_REVERSAL = "intakeReversal"
internal fun reversalId(movementId: String) = "correction-$movementId"
internal const val NEAR_EXPIRY_DAYS = 30
internal const val NEAR_EXPIRY_MILLIS = NEAR_EXPIRY_DAYS * 24L * 60 * 60 * 1000
internal const val MAX_STOCK_TEXT = 80

internal enum class StockChangeType {
    /** Hand out stock to a profile. Lowers the balance by a positive amount. */
    ISSUE,

    /** Move the lot to another cabinet or shelf. The balance stays the same. */
    TRANSFER,

    /** Set the counted balance (may go up or down) with a mandatory reason. */
    STOCKTAKE,
}

/**
 * One confirmed stock command. [quantity] is the issued amount for [StockChangeType.ISSUE] and the
 * counted balance for [StockChangeType.STOCKTAKE]. [minQuantity] optionally sets the low stock threshold.
 */
internal data class StockChange(
    val type: StockChangeType,
    val lotId: String,
    val quantity: BigDecimal? = null,
    val location: String? = null,
    val reason: String? = null,
    val recipientProfileId: String? = null,
    val minQuantity: BigDecimal? = null,
)

/** The balance and placement of a lot as read inside the same transaction. */
internal data class LotBalance(
    val quantityMicros: Long,
    val unit: String,
    val expiresAt: Long,
    val location: String?,
    val minQuantityMicros: Long?,
)

/** What a [StockChange] writes: the new lot fields and the movement that explains them. */
internal data class StockPlan(
    val type: StockChangeType,
    val beforeMicros: Long,
    val afterMicros: Long,
    /** Absolute change of the balance, 0 for a transfer. */
    val amountMicros: Long,
    val fromLocation: String?,
    val toLocation: String?,
    val minQuantityMicros: Long?,
)

/**
 * Validates [change] against the lot as read now. Throws [ContractError.Conflict] for any change that would
 * leave a negative balance, issue from an expired lot, miss a stocktake reason or change nothing.
 */
internal fun planStockChange(lot: LotBalance, change: StockChange, now: Long): StockPlan {
    if (!validDocumentId(change.lotId) || lot.quantityMicros < 0) throw ContractError.Conflict()
    change.reason?.let { if (it.isBlank() || it.length > MAX_STOCK_TEXT) throw ContractError.Conflict() }
    change.location?.let { if (it.isBlank() || it.length > MAX_STOCK_TEXT) throw ContractError.Conflict() }
    val threshold = change.minQuantity?.let { it.g2Micros() ?: throw ContractError.Conflict() }
    val before = lot.quantityMicros
    return when (change.type) {
        StockChangeType.ISSUE -> {
            val amount = change.quantity?.g2Micros()?.takeIf { it > 0 } ?: throw ContractError.Conflict()
            if (lot.expiresAt <= now || amount > before || change.recipientProfileId?.let(::validDocumentId) != true ||
                change.location != null || threshold != null
            ) throw ContractError.Conflict()
            StockPlan(change.type, before, before - amount, amount, lot.location, lot.location, lot.minQuantityMicros)
        }
        StockChangeType.TRANSFER -> {
            val target = change.location
            if (change.quantity != null || change.recipientProfileId != null) throw ContractError.Conflict()
            if ((target == null || target == lot.location) && (threshold == null || threshold == lot.minQuantityMicros)) {
                throw ContractError.Conflict()
            }
            StockPlan(change.type, before, before, 0, lot.location, target ?: lot.location, threshold ?: lot.minQuantityMicros)
        }
        StockChangeType.STOCKTAKE -> {
            val counted = change.quantity?.g2Micros() ?: throw ContractError.Conflict()
            if (change.reason == null || change.recipientProfileId != null || change.location != null ||
                (counted == before && (threshold == null || threshold == lot.minQuantityMicros))
            ) throw ContractError.Conflict()
            StockPlan(change.type, before, counted, Math.abs(counted - before), lot.location, lot.location,
                threshold ?: lot.minQuantityMicros)
        }
    }
}

/** Whether a stored movement is the replay of [change] (same request ID, same intent). */
internal fun StockMovementRecord.sameRequest(change: StockChange): Boolean =
    type == change.type && lotId == change.lotId && reason == change.reason &&
        recipientProfileId == change.recipientProfileId &&
        (change.location == null || toLocation == change.location) &&
        (change.minQuantity == null || minQuantity?.compareTo(change.minQuantity) == 0) &&
        when (change.type) {
            StockChangeType.ISSUE -> change.quantity?.compareTo(amount) == 0
            StockChangeType.STOCKTAKE -> change.quantity?.compareTo(after) == 0
            StockChangeType.TRANSFER -> true
        }

/** One line of a lot's history. Intake postings have no [type] and show as a dose taken, or given back when [reversal]. */
internal data class StockMovementRecord(
    val id: String,
    val lotId: String,
    val type: StockChangeType?,
    val amount: BigDecimal,
    val before: BigDecimal,
    val after: BigDecimal,
    val unit: String,
    val changedAt: Long,
    val reason: String? = null,
    val fromLocation: String? = null,
    val toLocation: String? = null,
    /** Only kept in memory by FAKE; Firestore keeps the recipient on the profile side. */
    val recipientProfileId: String? = null,
    val minQuantity: BigDecimal? = null,
    val reversal: Boolean = false,
)

internal enum class StockAlertKind { EXPIRED, OUT_OF_STOCK, NEAR_EXPIRY, LOW_STOCK }

internal data class StockAlert(val lotId: String, val kinds: Set<StockAlertKind>)

/**
 * C05 warnings. A lot is near expiry within [NEAR_EXPIRY_DAYS] days and low when its balance is at or below
 * its own threshold, or [fallbackThreshold] when the lot has none. Lots without a warning are left out.
 */
internal fun stockAlerts(lots: List<StockLot>, now: Long, fallbackThreshold: BigDecimal? = null): List<StockAlert> =
    lots.mapNotNull { lot ->
        val threshold = lot.minQuantity ?: fallbackThreshold
        val kinds = buildSet {
            if (lot.expiresAtEpochMillis <= now) add(StockAlertKind.EXPIRED)
            else if (lot.expiresAtEpochMillis - now <= NEAR_EXPIRY_MILLIS) add(StockAlertKind.NEAR_EXPIRY)
            if (lot.quantity.signum() == 0) add(StockAlertKind.OUT_OF_STOCK)
            else if (threshold != null && lot.quantity <= threshold) add(StockAlertKind.LOW_STOCK)
        }
        kinds.takeIf { it.isNotEmpty() }?.let { StockAlert(lot.lotId, it) }
    }
