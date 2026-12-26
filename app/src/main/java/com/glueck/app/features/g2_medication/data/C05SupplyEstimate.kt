package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.MedicationProduct
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

/** One open dose of C04 as C05 needs it. [alreadyTaken] marks a dose whose amount has left the lot before. */
internal data class PlannedUse(
    val product: MedicationProduct,
    val dueAt: Long,
    val allocation: IntakeAllocation?,
    val alreadyTaken: Boolean = false,
)

internal sealed interface SupplyEstimate {
    /**
     * The lot covers every planned dose of [days] days, today included. [wholeSchedule] is true when the saved
     * schedule ends before the lot does, so [days] is only as far as the schedule goes.
     */
    data class Days(val days: Int, val wholeSchedule: Boolean) : SupplyEstimate

    /** No linked dose, a dose without a lot, or units that differ. Nothing is converted or guessed. */
    data object NotEnoughData : SupplyEstimate
}

/**
 * C05-T06: how long [lot] lasts for the saved C04 doses. It walks the doses in order instead of averaging them, because
 * the schedule holds single doses and does not say that they repeat. Doses due after the lot expires are not covered.
 */
internal fun estimateSupply(lot: StockLot, planned: List<PlannedUse>, now: Long): SupplyEstimate {
    val today = demoDay(now).timeInMillis
    val open = planned.filter { it.dueAt >= today }
    val linked = open.filter { it.allocation?.lotId == lot.lotId }.sortedBy(PlannedUse::dueAt)
    val unclear = open.any { it.allocation == null && sameProduct(it.product, lot.product) }
    if (linked.isEmpty() || unclear || linked.any { it.allocation?.unit != lot.unit || it.allocation.quantity.signum() <= 0 }) {
        return SupplyEstimate.NotEnoughData
    }
    var left: BigDecimal = lot.quantity
    for (dose in linked) {
        if (dose.alreadyTaken) continue
        left -= requireNotNull(dose.allocation).quantity
        if (left.signum() < 0 || dose.dueAt >= lot.expiresAtEpochMillis) {
            return SupplyEstimate.Days(daysBetween(today, dose.dueAt), wholeSchedule = false)
        }
    }
    return SupplyEstimate.Days(daysBetween(today, linked.last().dueAt) + 1, wholeSchedule = true)
}

/** Whole calendar days in [SCHEDULE_ZONE], which has no daylight saving. */
private fun daysBetween(today: Long, at: Long): Int =
    TimeUnit.MILLISECONDS.toDays(demoDay(at).timeInMillis - today).toInt()
