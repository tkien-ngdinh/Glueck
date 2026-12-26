package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.MedicationProduct
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

/** C05-T06 (#126): days left come from the saved doses only, without a conversion or an assumed rhythm. */
class C05SupplyEstimateTest {
    private val now = demoDay(1_800_000_000_000L).timeInMillis + 10 * HOUR
    private val product = MedicationProduct("Synthetic", null, null, null)
    private val lot = StockLot("lot", "lot", product, BigDecimal(4), "viên", now + 60 * DAY)

    @Test fun countsDaysUntilTheFirstDoseTheLotCannotCover() {
        // Two a day, 4 in stock: today and tomorrow are covered, the third day is not.
        val doses = (0..4).flatMap { day -> listOf(dose(day, 11), dose(day, 20)) }
        assertEquals(SupplyEstimate.Days(2, wholeSchedule = false), estimate(doses))
        assertEquals(SupplyEstimate.Days(2, wholeSchedule = false), estimate(doses.shuffled()))
    }

    @Test fun saysWhenTheScheduleEndsBeforeTheLot() {
        assertEquals(SupplyEstimate.Days(1, wholeSchedule = true), estimate(listOf(dose(0, 20))))
        // A weekly dose is not averaged into a daily one.
        assertEquals(SupplyEstimate.Days(15, wholeSchedule = true), estimate(listOf(dose(0, 20), dose(7, 20), dose(14, 20))))
    }

    @Test fun anEmptyLotCoversNoDayWhenADoseIsDueToday() {
        val empty = lot.copy(quantity = BigDecimal.ZERO)
        assertEquals(SupplyEstimate.Days(0, wholeSchedule = false), estimateSupply(empty, listOf(dose(0, 20)), now))
        assertEquals(SupplyEstimate.Days(3, wholeSchedule = false), estimateSupply(empty, listOf(dose(3, 20)), now))
    }

    @Test fun dosesAfterTheLotExpiresAreNotCovered() {
        // It expires tomorrow at 10:00, so tomorrow's dose at 20:00 is the first one it cannot cover.
        val expiring = lot.copy(expiresAtEpochMillis = now + DAY)
        assertEquals(SupplyEstimate.Days(1, wholeSchedule = false), estimateSupply(expiring, (0..3).map { dose(it, 20) }, now))
    }

    @Test fun missingOrDifferentUnitsAreNeverConverted() {
        val unknown = SupplyEstimate.NotEnoughData
        assertEquals(unknown, estimate(emptyList()))
        assertEquals("A dose in another unit", unknown, estimate(listOf(dose(0, 20), dose(1, 20, unit = "vỉ"))))
        assertEquals("The same medicine without a lot", unknown, estimate(listOf(dose(0, 20), dose(1, 20).copy(allocation = null))))
        assertEquals("Only another lot is linked", unknown, estimate(listOf(dose(0, 20, lotId = "other"))))
        val other = dose(1, 20).copy(product = product.copy(displayName = "Other"), allocation = null)
        assertEquals(SupplyEstimate.Days(1, wholeSchedule = true), estimate(listOf(dose(0, 20), other)))
    }

    @Test fun earlierDaysAndStockAlreadyTakenDoNotCountAgain() {
        val one = lot.copy(quantity = BigDecimal.ONE)
        val doses = listOf(dose(-1, 20), dose(0, 8).copy(alreadyTaken = true), dose(0, 20))
        assertEquals(SupplyEstimate.Days(1, wholeSchedule = true), estimateSupply(one, doses, now))
    }

    private fun estimate(doses: List<PlannedUse>) = estimateSupply(lot, doses, now)

    private fun dose(day: Int, hour: Int, unit: String = "viên", lotId: String = "lot") = PlannedUse(
        product, demoDay(now, day).timeInMillis + hour * HOUR, IntakeAllocation("home", lotId, BigDecimal.ONE, unit),
    )

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }
}
