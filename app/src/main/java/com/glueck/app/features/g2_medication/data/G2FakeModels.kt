package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationProduct
import java.math.BigDecimal
import java.util.Calendar
import java.util.TimeZone

internal const val DEMO_PROFILE_ID = "profile-self-001"
internal const val DEMO_HOUSEHOLD_ID = "household-demo-001"
internal const val DEMO_CHANGE_SET_ID = "cs-01"
internal const val DEMO_STOCK_ID = "stock-demo-001"
internal const val DEMO_LOT_ID = "LOT-001"
internal const val SCHEDULE_ZONE = "Asia/Ho_Chi_Minh"
internal const val SNOOZE_MILLIS = 10 * 60_000L

internal enum class ImportKind { PRESCRIPTION, RECEIPT }

internal data class MedicationImport(
    val id: String,
    val profileId: String,
    val kind: ImportKind,
    val product: MedicationProduct,
    val evidence: DocumentRevisionRef?,
    val davMatch: DavCatalogDrug?,
    val simulatedOcr: Boolean,
    val householdId: String? = null,
    val lineId: String = G2_SINGLE_LINE,
)

internal data class StockLot(
    val lotId: String,
    val stockId: String,
    val product: MedicationProduct,
    val quantity: BigDecimal,
    val unit: String,
    val expiresAtEpochMillis: Long,
    val batchCode: String? = null,
    /** Cabinet or shelf chosen by the household (C05 transfer). */
    val location: String? = null,
    /** Low stock threshold in the lot unit, if the household has set one. */
    val minQuantity: BigDecimal? = null,
) {
    /** The C03 bill this lot was posted from; C05 names the lot after it. */
    val purchaseId: String? get() = lotId.takeIf { it.startsWith(LOT_ID_PREFIX) }?.removePrefix(LOT_ID_PREFIX)
}

internal const val LOT_ID_PREFIX = "lot-"

internal data class StockAllocation(val householdId: String, val lotId: String, val quantity: BigDecimal)

internal data class DayIntake(
    val occurrence: MedicationOccurrence,
    val stockDeducted: Boolean? = null,
    val stockPosting: StockPosting? = null,
    val corrections: List<IntakeCorrection> = emptyList(),
    /** Household of the linked lot. */
    val stockHouseholdId: String? = null,
)

internal enum class ChangeKind { KEEP, CHANGE, STOP, ADD, UNCLEAR }
internal data class ScheduleLine(val product: MedicationProduct, val minuteOfDay: Int?)
internal data class ChangeLine(val old: ScheduleLine?, val new: ScheduleLine?, val kind: ChangeKind)
internal data class SourceRevision(val prescriptionId: String, val revision: Long)
internal data class MedicationChangeSet(
    val id: String,
    val profileId: String,
    val previous: SourceRevision,
    val latest: SourceRevision,
    val scheduleVersion: Long,
    val lines: List<ChangeLine>,
    val prescribedAt: Long? = null,
    val profileName: String? = null,
)

/** [date] is null while a planned dose has no confirmed day. [detail] and [evidence] only come from the FAKE log. */
internal data class VaccinationEntry(
    val id: String,
    val name: String,
    val date: Long?,
    val lot: String?,
    val detail: String? = null,
    val evidence: Boolean? = null,
    val reminded: Boolean = false,
)
internal data class VaccinationLog(
    val records: List<VaccinationEntry>,
    val planned: List<VaccinationEntry>,
    val sample: VaccinationSample? = null,
)
/** Week-over-week figures printed in the S21 frame; only the FAKE log has them. */
internal data class VaccinationSample(val profileName: String, val newEvidence: Int, val fewerReminders: Int, val shares: List<Int>)

/** Seven days of stock movement. No stock API returns this yet, so only the FAKE cabinet has one. */
internal data class StockMovement(
    val received: Int,
    val issued: Int,
    val unit: String,
    val receivedTrend: Int,
    val issuedTrend: Int,
    /** Relative bar heights (received to issued), Monday first. */
    val days: List<Pair<Int, Int>>,
)

internal val demoStockMovement = StockMovement(
    received = 12, issued = 8, unit = "hộp", receivedTrend = 20, issuedTrend = 9,
    days = listOf(30 to 54, 10 to 40, 70 to 62, 6 to 34, 18 to 100, 8 to 26, 40 to 46),
)

/** Week figures of the S04 frame. The schedule API covers one day, so only the FAKE profile has them. */
internal data class ScheduleWeek(val earlierConfirmed: Int, val confirmedTrend: Int, val remainingTrend: Int, val shares: List<Int>)

internal val demoScheduleWeek = ScheduleWeek(earlierConfirmed = 12, confirmedTrend = 8, remainingTrend = 5, shares = listOf(58, 31, 11))

/** The FAKE lots shown first in the S05 frame. */
internal val demoWatchedLots = listOf("A042", "B117", "C009")

private fun frameProduct(letter: Char) = MedicationProduct(displayName = "Mục thuốc $letter", strengthText = null, dosageForm = null, dav = null)

/** 22 sample lots: the three of the S05 frame plus 19 others, so the FAKE cabinet holds 24. */
internal fun demoFrameLots(now: Long): List<StockLot> {
    fun lot(code: String, letter: Char, quantity: Int, days: Int) =
        StockLot(code, "stock-$code", frameProduct(letter), java.math.BigDecimal(quantity), "hộp", demoDay(now, days).timeInMillis)
    return listOf(lot("A042", 'A', 8, 240), lot("B117", 'B', 2, 200), lot("C009", 'C', 1, 12)) +
        (1..19).map { lot("D%03d".format(it), 'D' + (it - 1) % 8, 3 + it % 7, 210 + it * 9) }
}

internal fun demoDay(now: Long, daysFromToday: Int = 0): Calendar =
    Calendar.getInstance(TimeZone.getTimeZone(SCHEDULE_ZONE)).apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, daysFromToday)
    }

internal fun demoChangeSet(): MedicationChangeSet {
    val a = ScheduleLine(frameProduct('A'), 8 * 60)
    val b = ScheduleLine(frameProduct('B'), 12 * 60)
    val c = ScheduleLine(frameProduct('C'), 18 * 60)
    val d = ScheduleLine(frameProduct('D'), 20 * 60)
    return MedicationChangeSet(
        id = DEMO_CHANGE_SET_ID,
        profileId = DEMO_PROFILE_ID,
        previous = SourceRevision("RX-DEMO-01", 1L),
        latest = SourceRevision("RX-DEMO-02", 1L),
        scheduleVersion = 1L,
        lines = listOf(
            ChangeLine(a, a, ChangeKind.KEEP),
            ChangeLine(b, b.copy(minuteOfDay = 13 * 60), ChangeKind.CHANGE),
            ChangeLine(c, null, ChangeKind.STOP),
            ChangeLine(null, d, ChangeKind.ADD),
        ),
        prescribedAt = 1_797_583_860_000L, // 18/12/2026 15:51 in SCHEDULE_ZONE, as printed in the frame
        profileName = "Minh Anh",
    )
}

internal fun demoVaccinations(now: Long): VaccinationLog {
    fun day(offset: Int) = demoDay(now, offset).timeInMillis
    return VaccinationLog(
        records = listOf(
            VaccinationEntry("vaccination-demo-001", "Mũi đã ghi 01", day(-6), "VAC-041", "Chứng từ đính kèm", evidence = true),
            VaccinationEntry("vaccination-demo-002", "Mũi đã ghi 02", day(-44), "VAC-032", "Đã đối soát hồ sơ", evidence = true),
            VaccinationEntry("vaccination-demo-003", "Mũi đã ghi 03", day(-71), "VAC-019", "Cần bổ sung chứng từ", evidence = false),
        ) + (4..8).map {
            VaccinationEntry("vaccination-demo-00$it", "Mũi đã ghi 0$it", day(-71 - (it - 3) * 40), "VAC-00$it", "Đã đối soát hồ sơ", evidence = true)
        },
        planned = listOf(
            VaccinationEntry("vaccination-plan-001", "Mũi nhắc theo hồ sơ", day(3), null, "Đến lịch trong tuần"),
            VaccinationEntry("vaccination-plan-002", "Mũi tiếp theo", day(7), null, "Theo lịch đã lưu", reminded = true),
            VaccinationEntry("vaccination-plan-003", "Mũi cần kiểm tra", null, null, "Chưa có ngày xác nhận"),
        ),
        sample = VaccinationSample("Linh", newEvidence = 2, fewerReminders = 1, shares = listOf(58, 31, 11)),
    )
}
