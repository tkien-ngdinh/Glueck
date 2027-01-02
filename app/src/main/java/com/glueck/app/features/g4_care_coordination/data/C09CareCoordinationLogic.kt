package com.glueck.app.features.g4_care_coordination.data

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure domain logic for C09 care task overdue detection, deterministic follow-up event IDs,
 * and structured source-backed handoff previews (#132).
 *
 * Compatible with minSdk 24 (uses [Calendar] instead of `java.time`).
 */
object C09CareCoordinationLogic {

    /** Default grace period (minutes) after scheduled HH:mm before flagging an unresponded task. */
    const val DEFAULT_OVERDUE_GRACE_MINUTES = 15L
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val MILLIS_PER_DAY = 86_400_000L
    private val TIME_HH_MM_REGEX = Regex("^(\\d{1,2}):(\\d{2})$")

    /**
     * Parses a `"HH:mm"` label onto the same calendar day as [nowEpochMillis] in [timeZone].
     *
     * @param scheduledTimeLabel Task schedule time formatted as `HH:mm`.
     * @param nowEpochMillis Reference clock timestamp in UTC epoch milliseconds.
     * @param timeZone Target calendar timezone (defaults to device local timezone).
     * @return Scheduled timestamp in UTC epoch milliseconds, or null if malformed.
     */
    fun parseScheduledDueEpochMillis(
        scheduledTimeLabel: String,
        nowEpochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long? {
        val match = TIME_HH_MM_REGEX.matchEntire(scheduledTimeLabel.trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowEpochMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    /**
     * Computes how many whole minutes [task] is overdue past its scheduled time without completion.
     *
     * Only [CareTaskStatus.PENDING] and [CareTaskStatus.CLAIMED] tasks that have passed the
     * [graceMinutes] threshold are flagged; [CareTaskStatus.IN_PROGRESS] and [CareTaskStatus.DONE]
     * return null. Never interprets overdue status as an emergency.
     *
     * @param task Candidate care task.
     * @param nowEpochMillis Current clock timestamp in UTC epoch milliseconds.
     * @param graceMinutes Minimum delay in minutes before escalating.
     * @param timeZone Timezone used to interpret `HH:mm`.
     * @return Overdue minutes (`>= graceMinutes`), or null when not overdue.
     */
    fun computeOverdueMinutes(
        task: CareTaskItem,
        nowEpochMillis: Long,
        graceMinutes: Long = DEFAULT_OVERDUE_GRACE_MINUTES,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long? {
        if (task.status == CareTaskStatus.DONE || task.status == CareTaskStatus.IN_PROGRESS) {
            return null
        }
        val dueAt = parseScheduledDueEpochMillis(task.scheduledTimeLabel, nowEpochMillis, timeZone)
            ?: return null
        val elapsedMillis = nowEpochMillis - dueAt
        if (elapsedMillis < graceMinutes * MILLIS_PER_MINUTE) {
            return null
        }
        return elapsedMillis / MILLIS_PER_MINUTE
    }

    /**
     * Builds a deterministic, opaque, PushPayloadSanitizer-safe event ID for C09-T06 follow-up
     * deduplication keyed by `(taskId, utcEpochDay)`.
     *
     * @param taskId Care task document ID.
     * @param nowEpochMillis Current UTC epoch milliseconds.
     * @return Opaque event ID matching `^[A-Za-z0-9._:-]{1,128}$`.
     */
    fun buildFollowUpEventId(taskId: String, nowEpochMillis: Long): String {
        val safeTask = taskId.replace(Regex("[^A-Za-z0-9._:-]"), "_").take(64).ifBlank { "task" }
        val utcDay = nowEpochMillis / MILLIS_PER_DAY
        return "c09-fu-$safeTask-$utcDay"
    }

    /**
     * Builds the structured `sourceReference` and human-readable handoff preview body from
     * user-selected real sources and an optional caregiver note.
     *
     * @param selectedSources Real C04/ContactAttempt/C07/C09 sources chosen by the caregiver.
     * @param customNote Optional free-text caregiver note appended to the preview.
     * @return Pair `(sourceReference, previewBody)`.
     */
    fun buildHandoffPreview(
        selectedSources: List<HandoffSourceOption>,
        customNote: String,
    ): Pair<String, String> {
        val reference = selectedSources
            .map { it.referenceCode.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")
            .ifBlank { "C09" }

        val parts = mutableListOf<String>()
        selectedSources.forEach { src ->
            val cleanTitle = src.title.trim()
            val cleanSub = src.subtitle.trim()
            if (cleanSub.isNotEmpty()) {
                parts += "$cleanTitle: $cleanSub"
            } else if (cleanTitle.isNotEmpty()) {
                parts += cleanTitle
            }
        }
        val trimmedNote = customNote.trim()
        if (trimmedNote.isNotEmpty()) {
            parts += trimmedNote
        }
        val body = parts.joinToString(". ").let { text ->
            if (text.isNotEmpty() && !text.endsWith(".")) "$text." else text
        }
        return reference to body
    }

    /**
     * Checks whether [epochMillis] falls on the same local calendar day as [nowEpochMillis].
     * Returns true when [epochMillis] is `0L` (legacy/seed item without a persisted timestamp).
     */
    fun isSameLocalDay(
        epochMillis: Long,
        nowEpochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Boolean {
        if (epochMillis <= 0L) return true
        val c1 = Calendar.getInstance(timeZone).apply { timeInMillis = epochMillis }
        val c2 = Calendar.getInstance(timeZone).apply { timeInMillis = nowEpochMillis }
        return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
            c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
    }

    /** Formats a UTC epoch timestamp as `HH:mm` in [timeZone]. */
    fun formatHourMinute(
        epochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = epochMillis }
        return String.format(
            Locale.US,
            "%02d:%02d",
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
        )
    }
}
