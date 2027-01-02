package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import java.util.Calendar
import java.util.TimeZone

/**
 * Pure domain helpers for C23 shift replacement: shift-bounded C02 permission scoping
 * (strictly excluding historical health records), shift window epoch calculation,
 * and automatic C09 handoff assembly from unfinished care tasks (#132).
 */
object C23ShiftReplacementLogic {

    private const val MILLIS_PER_HOUR = 3_600_000L

    /**
     * Scopes strictly forbidden from being auto-granted during a C23 shift replacement so
     * replacement helpers never receive historical medical records.
     */
    val FORBIDDEN_HISTORICAL_SCOPES: Set<CareScope> = setOf(
        CareScope.PROFILE_CORE,
        CareScope.HEALTH_TRACKING,
        CareScope.VISITS_REPORTS,
        CareScope.MATERNAL_CHILD,
        CareScope.VACCINATION,
        CareScope.EMERGENCY_CARD,
        CareScope.LOCATION_SHARING,
        CareScope.ACCESS_MANAGEMENT,
    )

    /**
     * Builds the minimal shift-scoped C02 permission map granted to a confirmed replacement helper.
     *
     * Never grants any historical health scope in [FORBIDDEN_HISTORICAL_SCOPES].
     *
     * @param includeMedicationConfirm Whether the engagement scope permits read/confirm intake on C04.
     * @return Strict scope-to-actions map bounded to the replacement shift.
     */
    fun buildShiftScopedGrants(
        includeMedicationConfirm: Boolean,
    ): Map<CareScope, Set<CareAction>> = buildMap {
        put(CareScope.SUPPORT_SHIFTS, setOf(CareAction.READ, CareAction.WRITE))
        put(CareScope.CARE_TASKS_HANDOFF, setOf(CareAction.READ, CareAction.WRITE))
        if (includeMedicationConfirm) {
            put(CareScope.MEDICATION, setOf(CareAction.READ, CareAction.CONFIRM_INTAKE))
        }
    }

    /**
     * Infers whether an engagement scope summary includes medication intake confirmation.
     */
    fun scopeSummaryIncludesMedication(scopeSummary: String): Boolean {
        val lower = scopeSummary.lowercase()
        return lower.contains("medication") || lower.contains("thuốc")
    }

    /**
     * Computes `(effectiveFromEpochMillis, expiresAtEpochMillis)` for a C10 shift window
     * `(dayLabel, startHour, endHour)` in [timeZone], supporting overnight shifts (`endHour <= startHour`).
     *
     * Falls back to `[fallbackNowMillis, fallbackNowMillis + durationHours]` when [dayLabel] is blank
     * or malformed.
     */
    fun computeShiftWindowEpochMillis(
        dayLabel: String,
        startHour: Int,
        endHour: Int,
        fallbackNowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Pair<Long, Long> {
        val durationHours = if (C10ShiftLockLogic.isValidShiftWindow(startHour, endHour)) {
            (C10ShiftLockLogic.normalizeEndHour(startHour, endHour) - startHour).toLong()
        } else {
            4L
        }
        val parts = dayLabel.trim().split("-")
        if (parts.size == 3) {
            val year = parts[0].toIntOrNull()
            val month = parts[1].toIntOrNull()
            val day = parts[2].toIntOrNull()
            if (year != null && month != null && day != null && month in 1..12 && day in 1..31 && startHour in 0..23) {
                val cal = Calendar.getInstance(timeZone).apply {
                    clear()
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month - 1)
                    set(Calendar.DAY_OF_MONTH, day)
                    set(Calendar.HOUR_OF_DAY, startHour)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val startMs = cal.timeInMillis
                return startMs to (startMs + durationHours * MILLIS_PER_HOUR)
            }
        }
        return fallbackNowMillis to (fallbackNowMillis + durationHours * MILLIS_PER_HOUR)
    }

    /**
     * Formats a concise real C10 shift identifier label (e.g. `Ca #SH-2026-1231` or `Ca #SHIFT-01`)
     * without any hardcoded placeholder number.
     */
    fun formatShiftHeaderCode(req: ShiftReplacementItem): String {
        val dayDigits = req.shiftDayLabel.trim()
        if (dayDigits.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) {
            return "Ca #SH-${dayDigits.replace("-", "").take(4)}-${dayDigits.replace("-", "").takeLast(4)}"
        }
        val rawId = req.shiftId.trim().uppercase()
        return if (rawId.isNotEmpty()) "Ca #$rawId" else "Ca #${req.requestId.uppercase()}"
    }

    /**
     * Builds the append-only C09 handoff summary generated upon C23 shift replacement confirmation,
     * listing unfinished C09 tasks transferred to the incoming helper.
     */
    fun buildReplacementHandoffSummary(
        shiftTimeLabel: String,
        originalHelperName: String,
        replacementHelperName: String,
        handoffNote: String,
        pendingTaskTitles: List<String>,
    ): String {
        val base = "Chuyển giao ca $shiftTimeLabel từ $originalHelperName sang $replacementHelperName."
        val cleanTasks = pendingTaskTitles.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val tasksPart = if (cleanTasks.isNotEmpty()) {
            " Việc dở dang (${cleanTasks.size}): ${cleanTasks.joinToString("; ")}."
        } else {
            ""
        }
        val notePart = handoffNote.trim().takeIf { it.isNotEmpty() }?.let { " Ghi chú: $it" }.orEmpty()
        return "$base$tasksPart$notePart".trim()
    }
}
