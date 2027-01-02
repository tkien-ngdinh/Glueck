package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.RoundButton
import com.glueck.app.features.g2_medication.data.DayIntake
import com.glueck.app.features.g2_medication.data.EARLIER_DAYS
import com.glueck.app.features.g2_medication.data.demoScheduleWeek
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/** Header shared by S04 (Figma 2062:645 / 928) and S21 (2062:7581 / 7864), both 412x1481. */
@Composable
internal fun S04Page(
    demo: Boolean,
    title: Int = R.string.showcase_s04_title,
    searching: Boolean,
    onToggleSearch: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    remindersDegraded: Boolean,
    onBell: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    FigmaPage(bottom = G2BarClearance) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            RoundButton(R.drawable.ic_search, stringResource(R.string.g2_s04_search), onToggleSearch, size = 44.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FrameBell(remindersDegraded, onBell)
                // The portrait is only known for the FAKE demo profile; real profiles have no photo on this route.
                if (demo) FramePortrait(R.drawable.avatar_minh_anh)
            }
        }
        Spacer(Modifier.height(13.7.dp))
        FrameText(stringResource(title), Modifier.semantics { heading() }, style = frameText(34, FontWeight.Bold, -0.68f), color = MaterialTheme.colorScheme.onBackground)
        if (searching) {
            Gap(12)
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                value = query, onValueChange = onQueryChange, singleLine = true,
                placeholder = { Text(stringResource(R.string.g2_s04_search)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("s04_search"),
            )
        }
        Spacer(Modifier.height(15.3.dp))
        content()
    }
}

private enum class S04State { TAKEN, SOON, WAITING, LATER, OVERDUE, CANCELED }

private const val SOON_WINDOW_MILLIS = 60 * 60 * 1000L

private fun DayIntake.state(now: Long): S04State = when (occurrence.status) {
    MedicationOccurrenceStatus.RECORDED -> S04State.TAKEN
    MedicationOccurrenceStatus.CANCELED -> S04State.CANCELED
    MedicationOccurrenceStatus.SNOOZED -> S04State.WAITING
    else -> when {
        occurrence.dueAtEpochMillis <= now -> S04State.OVERDUE
        occurrence.dueAtEpochMillis - now <= SOON_WINDOW_MILLIS -> S04State.SOON
        else -> S04State.LATER
    }
}

@Composable
internal fun S04ScheduleSections(
    schedule: DaySchedule,
    onSelectOccurrence: (String) -> Unit,
    selectedTab: Int,
    onSelectedTabChange: (Int) -> Unit,
    query: String = "",
    inventoryAction: (() -> Unit)? = null,
) {
    val referenceTime = LocalG2ReviewTime.current
    val currentTime by produceState(referenceTime ?: System.currentTimeMillis(), referenceTime, schedule.rows) {
        if (referenceTime != null) { value = referenceTime; return@produceState }
        while (true) {
            val tick = System.currentTimeMillis()
            value = tick
            val next = schedule.rows.map { it.occurrence.dueAtEpochMillis }.filter { it > tick }.minOrNull() ?: break
            // At most a minute, so "Nhắc trong … phút" stays right.
            kotlinx.coroutines.delay(minOf(next - tick, 60_000L - tick % 60_000L))
        }
    }
    var pastFilter by rememberSaveable { mutableIntStateOf(0) }
    var details by rememberSaveable { mutableStateOf(false) }
    val needle = query.trim()
    fun List<DayIntake>.matching() = filter { needle.isEmpty() || it.occurrence.product.displayName.contains(needle, ignoreCase = true) }
    val visible = schedule.rows.matching()
    val earlier = if (selectedTab == 1) schedule.earlier.matching() else emptyList()
    val open = visible.filter { it.occurrence.status == MedicationOccurrenceStatus.SCHEDULED || it.occurrence.status == MedicationOccurrenceStatus.SNOOZED }
    val past = visible.filterNot { it in open }
    // The overview always describes the whole loaded schedule; the search only narrows the lists.
    val states = schedule.rows.map { it.state(currentTime) }
    FrameTabs(listOf(R.string.showcase_s04_tab_today, R.string.showcase_s04_tab_past, R.string.showcase_s04_tab_upcoming).map { stringResource(it) },
        selectedTab, onSelectedTabChange)
    if (selectedTab == 0) {
        Gap(16)
        S04Overview(states, schedule.rows.firstOrNull()?.occurrence?.dueAtEpochMillis, schedule.demo) { details = true }
    }
    if (needle.isNotEmpty() && visible.isEmpty() && earlier.isEmpty()) {
        Text(stringResource(R.string.g2_s04_search_none), Modifier.padding(start = 10.dp, end = 10.dp, top = 16.dp), color = GlueckTheme.colors.textMuted)
    }
    if (selectedTab != 1) {
        Gap(16)
        FrameCard(padding = PaddingValues(start = 10.dp, end = 10.dp, top = 21.dp, bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FrameTitle(stringResource(R.string.showcase_s04_next_up), GlueckTheme.colors.sectionAccentNext)
                FrameText(pluralStringResource(R.plurals.g2_s04_count, open.size, open.size), style = frameText(13, FontWeight.Normal, -0.49f), color = GlueckTheme.colors.textMuted, maxLines = 1)
            }
            Gap(11)
            S04Rows(open.sortedBy { it.occurrence.dueAtEpochMillis }, true, currentTime, schedule.demo, onSelectOccurrence)
        }
    }
    if (selectedTab != 2) {
        val filtered = when (pastFilter) {
            1 -> past.filter { it.state(currentTime) == S04State.TAKEN }
            2 -> past.filter { it.state(currentTime) == S04State.CANCELED }
            else -> past
        }
        Gap(16)
        FrameCard(padding = PaddingValues(start = 10.dp, end = 10.dp, top = 20.dp, bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FrameTitle(stringResource(R.string.showcase_s04_tab_past), GlueckTheme.colors.sectionAccentPast)
                FrameMenu(listOf(R.string.showcase_s04_filter_all, R.string.showcase_s04_action_taken, R.string.g2_schedule_canceled).map { stringResource(it) },
                    pastFilter) { pastFilter = it }
            }
            Gap(10)
            val sorted = filtered.sortedBy { it.occurrence.dueAtEpochMillis }
            S04Rows(if (selectedTab == 0) sorted.takeLast(PAST_PREVIEW) else sorted, false, currentTime, schedule.demo, onSelectOccurrence)
            if (selectedTab == 0) {
                Gap(10)
                FrameOutlineButton(stringResource(R.string.showcase_s04_view_full), { onSelectedTabChange(1) }, Modifier.fillMaxWidth().padding(horizontal = 10.dp))
            }
        }
    }
    if (earlier.isNotEmpty()) {
        Gap(16)
        FrameCard(padding = PaddingValues(start = 10.dp, end = 10.dp, top = 21.dp, bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FrameTitle(pluralStringResource(R.plurals.g2_s04_earlier, EARLIER_DAYS, EARLIER_DAYS), GlueckTheme.colors.sectionAccentPast)
                FrameText(pluralStringResource(R.plurals.g2_s04_count, earlier.size, earlier.size), style = frameText(13, FontWeight.Normal, -0.49f), color = GlueckTheme.colors.textMuted, maxLines = 1)
            }
            Gap(11)
            S04Rows(earlier, false, currentTime, schedule.demo, onSelectOccurrence)
        }
    }
    if (details) S04DetailsDialog(states, schedule.demo, inventoryAction, onDismiss = { details = false })
}

private const val PAST_PREVIEW = 3

@Composable
private fun S04Overview(states: List<S04State>, month: Long?, demo: Boolean, onDetails: () -> Unit) {
    val recorded = states.count { it == S04State.TAKEN }
    val remaining = states.count { it != S04State.TAKEN && it != S04State.CANCELED }
    val upcoming = states.count { it == S04State.SOON || it == S04State.WAITING || it == S04State.LATER }
    // Week-over-week figures exist only in the FAKE sample; a real profile shows its own rows and says so.
    val week = demoScheduleWeek.takeIf { demo }
    FrameCard(padding = PaddingValues(20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            FrameTitle(stringResource(R.string.showcase_s04_overview))
            // Display-only: the day schedule API has no other month to switch to.
            month?.let {
                FramePill(SimpleDateFormat("LLLL", g2Locale()).format(Date(it)).replaceFirstChar { c -> c.titlecase(g2Locale()) }, 109.8.dp, onClick = null)
            }
        }
        Gap(16)
        val note = stringResource(if (week != null) R.string.showcase_s04_vs_last_week else R.string.g2_s04_no_weekly_short)
        FrameStats(
            FrameStat(stringResource(R.string.showcase_s04_confirmed), (recorded + (week?.earlierConfirmed ?: 0)).toString(),
                week?.let { FrameTrend(stringResource(R.string.g2_percent, it.confirmedTrend), up = true) }, note),
            FrameStat(stringResource(R.string.showcase_s04_remaining), remaining.toString(),
                week?.let { FrameTrend(stringResource(R.string.g2_percent, it.remainingTrend), up = false) }, note),
            valueSize = 34,
        )
        Gap(16)
        FrameProgressRow(
            stringResource(if (week != null) R.string.showcase_s04_weekly_progress else R.string.g2_s04_progress),
            stringResource(if (week != null) R.string.g2_s04_family_upcoming else R.string.g2_s04_upcoming_sub, upcoming), onDetails,
        )
        Gap(16)
        if (week != null) FrameProgress(week.shares[0], week.shares[1], week.shares[2])
        else FrameProgress(recorded, upcoming, states.size - recorded - upcoming)
    }
}

@Composable
private fun S04DetailsDialog(states: List<S04State>, demo: Boolean, inventoryAction: (() -> Unit)?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.g2_s04_details_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    R.string.showcase_s04_confirmed to states.count { it == S04State.TAKEN },
                    R.string.g2_s04_details_upcoming to states.count { it == S04State.SOON || it == S04State.WAITING || it == S04State.LATER },
                    R.string.g2_s04_status_overdue to states.count { it == S04State.OVERDUE },
                    R.string.g2_schedule_canceled to states.count { it == S04State.CANCELED },
                ).forEach { (label, count) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(label), style = GlueckTextStyles.body13Regular.scaledForEasyMode())
                        Text(count.toString(), style = GlueckTextStyles.title15SemiBold.scaledForEasyMode())
                    }
                }
                Text(stringResource(if (demo) R.string.g2_s04_sample_week else R.string.g2_s04_no_weekly_data),
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
                if (inventoryAction != null) {
                    TextButton(onClick = { onDismiss(); inventoryAction() }) { Text(stringResource(R.string.screen_s05_title)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.g2_back)) } },
    )
}

@Composable
private fun S04Rows(rows: List<DayIntake>, next: Boolean, now: Long, demo: Boolean, onSelect: (String) -> Unit) {
    if (rows.isEmpty()) Text(stringResource(R.string.g2_empty_intakes), Modifier.padding(10.dp), color = GlueckTheme.colors.textMuted)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEach { row -> key(row.occurrence.occurrenceId) { S04DoseRow(row, next, now, demo, onSelect) } }
    }
}

@Composable
private fun S04DoseRow(row: DayIntake, next: Boolean, now: Long, demo: Boolean, onSelect: (String) -> Unit) {
    val intake = row.occurrence
    val state = row.state(now)
    val (status, tone, width) = when (state) {
        S04State.TAKEN -> Triple(R.string.showcase_s04_action_taken, FrameTone.TEAL, 80.9.dp)
        S04State.SOON -> Triple(R.string.showcase_s04_due_soon, FrameTone.TEAL, 82.4.dp)
        S04State.WAITING -> Triple(R.string.showcase_s04_waiting, FrameTone.TEAL, 68.2.dp)
        S04State.LATER -> Triple(R.string.showcase_s04_scheduled, FrameTone.NEUTRAL, 77.5.dp)
        S04State.OVERDUE -> Triple(R.string.g2_s04_status_overdue, FrameTone.DANGER, 72.8.dp)
        // The FAKE sample has the skipped dose of the frame; a real canceled schedule is not a skipped dose.
        S04State.CANCELED -> if (demo) Triple(R.string.showcase_s04_skipped, FrameTone.DANGER, 72.8.dp)
        else Triple(R.string.g2_schedule_canceled, FrameTone.NEUTRAL, 72.8.dp)
    }
    val subtitle = when {
        !next -> s04PastSubtitle(intake.dueAtEpochMillis, intake.scheduleZoneId, now)
        intake.doseText != null -> intake.doseText
        state == S04State.SOON -> stringResource(R.string.g2_s04_in_minutes, ((intake.dueAtEpochMillis - now + 59_999L) / 60_000L).toInt())
        else -> stringResource(R.string.g2_dose_missing)
    }
    FrameRow(R.drawable.ic_nav_meds, intake.product.displayName, subtitle, g2Time(intake.dueAtEpochMillis, intake.scheduleZoneId), stringResource(status), tone, width,
        upNext = next && (state == S04State.SOON || state == S04State.WAITING), highlighted = next && state == S04State.WAITING) { onSelect(intake.occurrenceId) }
}

/** "Hôm qua · buổi sáng": day relative to [now] plus the part of the day of the scheduled time. */
@Composable
private fun s04PastSubtitle(due: Long, zoneId: String, now: Long): String {
    val zone = TimeZone.getTimeZone(zoneId)
    val at = Calendar.getInstance(zone).apply { timeInMillis = due }
    val today = Calendar.getInstance(zone).apply { timeInMillis = now }
    val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun Calendar.sameDay(o: Calendar) = get(Calendar.YEAR) == o.get(Calendar.YEAR) && get(Calendar.DAY_OF_YEAR) == o.get(Calendar.DAY_OF_YEAR)
    val day = when {
        at.sameDay(today) -> stringResource(R.string.g2_s04_day_today)
        at.sameDay(yesterday) -> stringResource(R.string.g2_s04_day_yesterday)
        else -> g2Date(due, zoneId)
    }
    val part = when (at.get(Calendar.HOUR_OF_DAY)) {
        in 0..10 -> R.string.g2_s04_part_morning
        in 11..13 -> R.string.g2_s04_part_noon
        in 14..17 -> R.string.g2_s04_part_afternoon
        else -> R.string.g2_s04_part_evening
    }
    return "$day · ${stringResource(part)}"
}
