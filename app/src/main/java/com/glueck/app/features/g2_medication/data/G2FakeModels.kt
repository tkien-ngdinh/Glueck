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
)

internal data class StockAllocation(val householdId: String, val lotId: String, val quantity: BigDecimal)

internal data class DayIntake(
    val occurrence: MedicationOccurrence,
    val stockDeducted: Boolean? = null,
    val stockPosting: StockPosting? = null,
)

internal enum class ChangeKind { KEEP, CHANGE, STOP, UNCLEAR }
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
)

internal data class VaccinationEntry(val id: String, val name: String, val date: Long, val lot: String?)
internal data class VaccinationLog(val records: List<VaccinationEntry>, val planned: List<VaccinationEntry>)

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
    val a = ScheduleLine(DavCatalogSample.entries[0].toMedicationProduct(), 8 * 60)
    val b = ScheduleLine(DavCatalogSample.entries[1].toMedicationProduct(), 12 * 60)
    val c = ScheduleLine(DavCatalogSample.entries[2].toMedicationProduct(), 18 * 60)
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
            ChangeLine(null, c.copy(minuteOfDay = null), ChangeKind.UNCLEAR),
        ),
    )
}

internal fun demoVaccinations(now: Long) = VaccinationLog(
    records = listOf(
        VaccinationEntry("vaccination-demo-001", "Td", demoDay(now, -30).timeInMillis, "VAC-032"),
        VaccinationEntry("vaccination-demo-002", "Cúm mùa", demoDay(now, -5).timeInMillis, "VAC-041"),
        VaccinationEntry("vaccination-demo-003", "Viêm gan B", demoDay(now, -75).timeInMillis, "VAC-019"),
    ),
    planned = listOf(
        VaccinationEntry("vaccination-plan-001", "Td", demoDay(now, 14).timeInMillis, null),
        VaccinationEntry("vaccination-plan-002", "Phế cầu", demoDay(now, 10).timeInMillis, null),
    ),
)
