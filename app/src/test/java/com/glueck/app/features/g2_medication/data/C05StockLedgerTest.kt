package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

class C05StockLedgerTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000
    private val lot = LotBalance(5_000_000, "viên", now + 90 * day, "Tủ A", null)

    @Test fun issueLowersTheBalanceAndKeepsPlacement() {
        val plan = planStockChange(lot, issue("1.5"), now)
        assertEquals(StockPlan(StockChangeType.ISSUE, 5_000_000, 3_500_000, 1_500_000, "Tủ A", "Tủ A", null), plan)
        // The whole balance may be issued, never more.
        assertEquals(0L, planStockChange(lot, issue("5"), now).afterMicros)
        conflict { planStockChange(lot, issue("5.000001"), now) }
    }

    @Test fun issueNeedsAPositiveAmountARecipientAndAnUnexpiredLot() {
        conflict { planStockChange(lot, issue("0"), now) }
        conflict { planStockChange(lot, issue("1").copy(recipientProfileId = null), now) }
        conflict { planStockChange(lot, issue("1").copy(recipientProfileId = "a/b"), now) }
        conflict { planStockChange(lot.copy(expiresAt = now), issue("1"), now) }
        conflict { planStockChange(lot, issue("1").copy(location = "Tủ B"), now) }
    }

    @Test fun transferMovesTheLotOrSetsAThresholdWithoutChangingTheBalance() {
        val moved = planStockChange(lot, StockChange(StockChangeType.TRANSFER, "lot-1", location = "Tủ B"), now)
        assertEquals(5_000_000L, moved.afterMicros)
        assertEquals(0L, moved.amountMicros)
        assertEquals("Tủ A" to "Tủ B", moved.fromLocation to moved.toLocation)
        val threshold = planStockChange(lot, StockChange(StockChangeType.TRANSFER, "lot-1", minQuantity = BigDecimal("2")), now)
        assertEquals("Tủ A", threshold.toLocation)
        assertEquals(2_000_000L, threshold.minQuantityMicros)
        // Nothing to change, or a quantity on a transfer, is rejected.
        conflict { planStockChange(lot, StockChange(StockChangeType.TRANSFER, "lot-1", location = "Tủ A"), now) }
        conflict { planStockChange(lot, StockChange(StockChangeType.TRANSFER, "lot-1"), now) }
        conflict { planStockChange(lot, StockChange(StockChangeType.TRANSFER, "lot-1", BigDecimal.ONE, location = "Tủ B"), now) }
        conflict { planStockChange(lot, StockChange(StockChangeType.TRANSFER, "lot-1", location = " "), now) }
    }

    @Test fun stocktakeSetsTheCountedBalanceInBothDirectionsWithAReason() {
        val up = planStockChange(lot, count("7.25", "Đếm lại"), now)
        assertEquals(7_250_000L to 2_250_000L, up.afterMicros to up.amountMicros)
        val down = planStockChange(lot, count("0", "Hỏng"), now)
        assertEquals(0L to 5_000_000L, down.afterMicros to down.amountMicros)
        // An expired lot can still be counted down, e.g. to discard it.
        assertEquals(0L, planStockChange(lot.copy(expiresAt = now - 1), count("0", "Hết hạn"), now).afterMicros)
        conflict { planStockChange(lot, count("4", null), now) }
        conflict { planStockChange(lot, count("4", " "), now) }
        conflict { planStockChange(lot, count("4", "x".repeat(MAX_STOCK_TEXT + 1)), now) }
        conflict { planStockChange(lot, count("5", "Không đổi"), now) }
        // The same count with a new threshold is still a change.
        assertEquals(1_000_000L, planStockChange(lot, count("5", "Ngưỡng").copy(minQuantity = BigDecimal.ONE), now).minQuantityMicros)
    }

    @Test fun replayIsRecognisedOnlyForTheSameIntent() {
        val record = StockMovementRecord("stock-r", "lot-1", StockChangeType.ISSUE, BigDecimal("1.5"), BigDecimal(5),
            BigDecimal("3.5"), "viên", now, recipientProfileId = "profile-1")
        assertTrue(record.sameRequest(issue("1.50")))
        assertFalse(record.sameRequest(issue("2")))
        assertFalse(record.sameRequest(issue("1.5").copy(recipientProfileId = "profile-2")))
        assertFalse(record.sameRequest(count("3.5", "x")))
        val counted = record.copy(type = StockChangeType.STOCKTAKE, reason = "Đếm lại", recipientProfileId = null)
        assertTrue(counted.sameRequest(count("3.5", "Đếm lại")))
        assertFalse(counted.sameRequest(count("3.5", "Khác")))
    }

    @Test fun alertsFlagNearExpiryWithinThirtyDaysAndLowStockAgainstEachThreshold() {
        fun lot(id: String, quantity: String, days: Long, min: String? = null) = StockLot(id, id,
            MedicationProduct("Synthetic", null, null, null), BigDecimal(quantity), "viên", now + days * day,
            minQuantity = min?.let(::BigDecimal))
        val alerts = stockAlerts(listOf(
            lot("ok", "10", 90), lot("near", "10", NEAR_EXPIRY_DAYS.toLong()), lot("far", "10", NEAR_EXPIRY_DAYS + 1L),
            lot("low", "3", 90, "3"), lot("above", "3.5", 90, "3"), lot("fallback", "2", 90),
            lot("out", "0", 90), lot("expired", "1", 0),
        ), now, fallbackThreshold = BigDecimal(2)).associate { it.lotId to it.kinds }
        assertEquals(setOf(StockAlertKind.NEAR_EXPIRY), alerts["near"])
        assertEquals(setOf(StockAlertKind.LOW_STOCK), alerts["low"])
        assertEquals(setOf(StockAlertKind.LOW_STOCK), alerts["fallback"])
        assertEquals(setOf(StockAlertKind.OUT_OF_STOCK), alerts["out"])
        assertEquals(setOf(StockAlertKind.EXPIRED, StockAlertKind.LOW_STOCK), alerts["expired"])
        assertEquals(setOf("near", "low", "fallback", "out", "expired"), alerts.keys)
        // Without any threshold a low balance is not guessed.
        assertTrue(stockAlerts(listOf(lot("plain", "1", 90)), now).isEmpty())
    }

    @Test fun stockCommandsSurviveTheJournalCodec() {
        listOf(
            issue("1.5"),
            StockChange(StockChangeType.TRANSFER, "lot-1", location = "Tủ B", minQuantity = BigDecimal("0.5")),
            count("0", "Hỏng"),
        ).forEach { change ->
            val decoded = G2CommandCodec.decode(G2CommandCodec.encode(G2WriteCommand.Stock(change))) as G2WriteCommand.Stock
            assertEquals(change.copy(quantity = change.quantity?.stripTrailingZeros(), minQuantity = change.minQuantity?.stripTrailingZeros()),
                decoded.change.copy(quantity = decoded.change.quantity?.stripTrailingZeros()))
            assertEquals(G2WriteKind.STOCK_CHANGE, decoded.kind)
        }
        val review = G2WriteCommand.VaccinationReview("dup", 2L, "kept", merge = true)
        assertEquals(review, G2CommandCodec.decode(G2CommandCodec.encode(review)))
        // Review and plan changes of one entry version share a journal key.
        assertEquals(G2WriteCommand.VaccinationChange("dup", 2L, null, null, true).requestIdForExistingEntity(),
            review.requestIdForExistingEntity())
    }

    private fun issue(amount: String) =
        StockChange(StockChangeType.ISSUE, "lot-1", BigDecimal(amount), recipientProfileId = "profile-1")

    private fun count(amount: String, reason: String?) =
        StockChange(StockChangeType.STOCKTAKE, "lot-1", BigDecimal(amount), reason = reason)

    private fun conflict(block: () -> Unit) {
        try {
            block()
            fail("Expected a conflict")
        } catch (_: ContractError.Conflict) {
        }
    }
}
