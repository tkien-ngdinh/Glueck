package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.designsystem.Cyan300
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.Teal950
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.*
import com.glueck.app.features.g2_medication.data.DayIntake
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/** Geometry measured from S04 2062:645/928 (412x1481); values always come from state. */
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
    val spacing = GlueckTheme.spacing
    Column(
        Modifier.fillMaxSize().glueckPageBackground().imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 26.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            GlueckCircleIconButton(R.drawable.ic_search, stringResource(R.string.g2_s04_search), onClick = onToggleSearch)
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                GlueckCircleIconButton(R.drawable.ic_bell, stringResource(R.string.g2_s04_notifications),
                    showDot = remindersDegraded, onClick = onBell)
                // The avatar is only known for the FAKE demo profile; real profiles have no portrait on this route.
                if (demo) GlueckAvatar(initials = "MA", avatarRes = R.drawable.avatar_minh_anh, sizeDp = 44.dp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onBackground)
        if (searching) {
            Spacer(Modifier.height(12.dp))
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                value = query, onValueChange = onQueryChange, singleLine = true,
                placeholder = { Text(stringResource(R.string.g2_s04_search)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("s04_search"),
            )
        }
        Spacer(Modifier.height(12.dp))
        content()
        // 65dp clearance including the16dp section gap, measured from the tall frame.
        Spacer(Modifier.height(49.dp))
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
    selectedId: String?,
    onSelectOccurrence: (String?) -> Unit,
    selectedTab: Int,
    onSelectedTabChange: (Int) -> Unit,
    query: String = "",
    inventoryAction: (() -> Unit)? = null,
    content: @Composable (DaySchedule) -> Unit,
) {
    val referenceTime = LocalG2ReviewTime.current
    val currentTime by produceState(referenceTime ?: System.currentTimeMillis(), referenceTime, schedule.rows) {
        if (referenceTime != null) { value = referenceTime; return@produceState }
        while (true) {
            val tick = System.currentTimeMillis()
            value = tick
            val next = schedule.rows.map { it.occurrence.dueAtEpochMillis }.filter { it > tick }.minOrNull() ?: break
            kotlinx.coroutines.delay(next - tick)
        }
    }
    var pastFilter by rememberSaveable { mutableIntStateOf(0) }
    var details by rememberSaveable { mutableStateOf(false) }
    val needle = query.trim()
    val visible = schedule.rows.filter { needle.isEmpty() || it.occurrence.product.displayName.contains(needle, ignoreCase = true) }
    val open = visible.filter { it.occurrence.status == MedicationOccurrenceStatus.SCHEDULED || it.occurrence.status == MedicationOccurrenceStatus.SNOOZED }
    val past = visible.filterNot { it in open }
    // The overview always describes the whole loaded schedule; the search only narrows the lists.
    val states = schedule.rows.map { it.state(currentTime) }
    GlueckSegmentedTabs(
        options = listOf(R.string.showcase_s04_tab_today, R.string.showcase_s04_tab_past, R.string.showcase_s04_tab_upcoming).map { stringResource(it) },
        selectedIndex = selectedTab, onSelect = onSelectedTabChange, compactLabelSize = true,
    )
    Spacer(Modifier.height(14.dp))
    if (selectedTab == 0) {
        S04Overview(
            states = states,
            month = schedule.rows.firstOrNull()?.occurrence?.dueAtEpochMillis,
            onDetails = { details = true },
        )
        Spacer(Modifier.height(16.dp))
    }
    if (needle.isNotEmpty() && visible.isEmpty()) {
        Text(stringResource(R.string.g2_s04_search_none), Modifier.padding(10.dp), color = GlueckTheme.colors.textMuted)
    }
    if (selectedTab != 1) {
        S04DoseGroup(R.string.showcase_s04_next_up, open, true, currentTime, onSelect = { onSelectOccurrence(it) })
        Spacer(Modifier.height(16.dp))
    }
    if (selectedTab != 2) {
        val filtered = when (pastFilter) {
            1 -> past.filter { it.state(currentTime) == S04State.TAKEN }
            2 -> past.filter { it.state(currentTime) == S04State.CANCELED }
            else -> past
        }
        S04DoseGroup(
            R.string.showcase_s04_tab_past, if (selectedTab == 0) filtered.sortedBy { it.occurrence.dueAtEpochMillis }.takeLast(PAST_PREVIEW) else filtered,
            false, currentTime, onSelect = { onSelectOccurrence(it) },
            filter = pastFilter, onFilter = { pastFilter = it },
            onViewAll = if (selectedTab == 0 && filtered.size > PAST_PREVIEW) ({ onSelectedTabChange(1) }) else null,
        )
        Spacer(Modifier.height(16.dp))
    }
    val selected = schedule.rows.firstOrNull { it.occurrence.occurrenceId == selectedId }
    if (selected != null) {
        AlertDialog(
            onDismissRequest = { onSelectOccurrence(null) },
            title = { Text(selected.occurrence.product.displayName) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    content(schedule.copy(rows = listOf(selected)))
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { onSelectOccurrence(null) }) { Text(stringResource(R.string.g2_back)) } },
        )
    }
    if (details) S04DetailsDialog(states, inventoryAction, onDismiss = { details = false })
}

private const val PAST_PREVIEW = 3

@Composable
internal fun S04SectionTitle(title: String, next: Boolean = false, past: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
        Box(Modifier.size(12.dp, 24.dp).clip(RoundedCornerShape(6.dp))
            .background(if (next) GlueckTheme.colors.sectionAccentNext else if (past) GlueckTheme.colors.sectionAccentPast else GlueckTheme.colors.sectionAccentOverview))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() })
    }
}

/** Pill matching the frame's month/filter control. A [chevron] is drawn only when it opens a menu. */
@Composable
internal fun S04Pill(text: String, chevron: Boolean, minWidth: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val body: @Composable () -> Unit = {
        Row(
            Modifier.padding(horizontal = spacing.md, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
        ) {
            Text(text, style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            if (chevron) Icon(painterResource(R.drawable.ic_chevron_down), null, tint = extended.textSecondary, modifier = Modifier.size(14.dp))
        }
    }
    val common = Modifier.widthIn(min = minWidth).heightIn(min = 36.dp).then(modifier)
    if (onClick != null) {
        Surface(onClick = onClick, shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder), modifier = common) { body() }
    } else {
        Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder), modifier = common) { body() }
    }
}

@Composable
private fun S04Overview(states: List<S04State>, month: Long?, onDetails: () -> Unit) {
    val extended = GlueckTheme.colors
    val recorded = states.count { it == S04State.TAKEN }
    val remaining = states.count { it != S04State.TAKEN && it != S04State.CANCELED }
    val upcoming = states.count { it == S04State.SOON || it == S04State.WAITING || it == S04State.LATER }
    GlueckCard(modifier = Modifier.heightIn(min = 334.dp), shape = RoundedCornerShape(26.dp),
        contentPadding = PaddingValues(20.dp), border = null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            S04SectionTitle(stringResource(R.string.showcase_s04_overview))
            // Display-only: the day schedule API has no other month to switch to, so no chevron is drawn.
            month?.let {
                val label = SimpleDateFormat("LLLL", g2Locale()).format(Date(it)).replaceFirstChar { c -> c.titlecase(g2Locale()) }
                S04Pill(label, chevron = false, minWidth = 110.dp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Surface(shape = MaterialTheme.shapes.medium, color = extended.raisedSurface) {
            Row(Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(6.dp)) {
                Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
                    S04Stat(stringResource(R.string.showcase_s04_confirmed), recorded)
                }
                Box(Modifier.weight(1f)) { S04Stat(stringResource(R.string.showcase_s04_remaining), remaining) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.g2_s04_progress), style = GlueckTextStyles.title15SemiBold.scaledForEasyMode())
                Text(stringResource(R.string.g2_s04_upcoming_sub, upcoming), style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = extended.textMuted)
            }
            Surface(onClick = onDetails, shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
                modifier = Modifier.heightIn(min = GlueckTheme.spacing.minTouchTarget).widthIn(min = 77.dp)) {
                Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.showcase_s04_details), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        S04ProgressBar(recorded, upcoming, states.size - recorded - upcoming)
    }
}

/** Three-part bar: taken, upcoming, everything else (overdue/canceled); all widths come from the loaded rows. */
@Composable
internal fun S04ProgressBar(taken: Int, upcoming: Int, other: Int) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = listOf(
        if (dark) MaterialTheme.colorScheme.onSurface else GlueckTheme.colors.progressPrimary,
        Cyan300,
        if (dark) Teal950 else Color(0xFFCAF0E9),
    )
    val parts = listOf(taken, upcoming, other).zip(colors).filter { it.first > 0 }
    Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (parts.isEmpty()) Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(colors[2]))
        parts.forEachIndexed { index, (count, color) ->
            val shape = RoundedCornerShape(
                topStart = if (index == 0) 5.dp else 0.dp, bottomStart = if (index == 0) 5.dp else 0.dp,
                topEnd = if (index == parts.lastIndex) 5.dp else 0.dp, bottomEnd = if (index == parts.lastIndex) 5.dp else 0.dp,
            )
            Box(Modifier.weight(count.toFloat()).fillMaxHeight().clip(shape).background(color))
        }
    }
}

@Composable
private fun S04Stat(label: String, value: Int) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(value.toString(), style = GlueckTextStyles.stat34Medium.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        // The trend chip ("↑ 8% so với tuần trước") needs a week-over-week history this route does not have.
        Text(stringResource(R.string.g2_s04_no_weekly_short), style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
    }
}

@Composable
private fun S04DetailsDialog(states: List<S04State>, inventoryAction: (() -> Unit)?, onDismiss: () -> Unit) {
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
                Text(stringResource(R.string.g2_s04_no_weekly_data), style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
                if (inventoryAction != null) {
                    TextButton(onClick = { onDismiss(); inventoryAction() }) { Text(stringResource(R.string.screen_s05_title)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.g2_back)) } },
    )
}

@Composable
private fun S04DoseGroup(
    title: Int,
    rows: List<DayIntake>,
    next: Boolean,
    now: Long,
    onSelect: (String) -> Unit,
    filter: Int = 0,
    onFilter: ((Int) -> Unit)? = null,
    onViewAll: (() -> Unit)? = null,
) {
    GlueckCard(modifier = Modifier.heightIn(min = if (next) 318.dp else 392.dp), shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 16.dp), border = null) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            S04SectionTitle(stringResource(title), next, past = !next)
            if (onFilter != null) {
                var menu by remember { mutableStateOf(false) }
                val labels = listOf(R.string.showcase_s04_filter_all, R.string.showcase_s04_action_taken, R.string.g2_schedule_canceled).map { stringResource(it) }
                Box {
                    S04Pill(labels[filter], chevron = true, minWidth = 98.dp, onClick = { menu = true })
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        labels.forEachIndexed { index, label ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { onFilter(index); menu = false })
                        }
                    }
                }
            } else {
                Text(stringResource(R.string.g2_s04_count, rows.size), style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 1)
            }
        }
        Spacer(Modifier.height(4.dp))
        if (rows.isEmpty()) Text(stringResource(R.string.g2_empty_intakes), Modifier.padding(10.dp), color = GlueckTheme.colors.textMuted)
        (if (next) rows.sortedBy { it.occurrence.dueAtEpochMillis } else rows).forEach { row ->
            key(row.occurrence.occurrenceId) { S04DoseRow(row, next, now, onSelect) }
        }
        if (onViewAll != null) {
            Spacer(Modifier.height(8.dp))
            Surface(onClick = onViewAll, shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).heightIn(min = 46.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.showcase_s04_view_full), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun S04DoseRow(row: DayIntake, next: Boolean, now: Long, select: (String) -> Unit) {
    val intake = row.occurrence
    val state = row.state(now)
    val status = when (state) {
        S04State.TAKEN -> R.string.showcase_s04_action_taken
        S04State.CANCELED -> R.string.g2_schedule_canceled
        S04State.WAITING -> R.string.showcase_s04_waiting
        S04State.SOON -> R.string.showcase_s04_due_soon
        S04State.LATER -> R.string.showcase_s04_scheduled
        S04State.OVERDUE -> R.string.g2_s04_status_overdue
    }
    val tone = when (state) {
        S04State.TAKEN, S04State.SOON, S04State.WAITING -> GlueckBadgeTone.Teal
        S04State.OVERDUE -> GlueckBadgeTone.Danger
        else -> GlueckBadgeTone.Neutral
    }
    val subtitle = if (next) intake.doseText ?: stringResource(R.string.g2_dose_missing) else s04PastSubtitle(intake.dueAtEpochMillis, intake.scheduleZoneId, now)
    val highlighted = state == S04State.SOON || state == S04State.WAITING
    Surface(onClick = { select(intake.occurrenceId) }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md)) {
            if (next && highlighted) {
                GlueckTealIconBox(R.drawable.ic_nav_meds, sizeDp = 60, iconSizeDp = 24, cornerRadiusDp = 18.dp, useDoseMesh = true)
            } else {
                Surface(Modifier.size(60.dp), shape = RoundedCornerShape(18.dp), color = GlueckTheme.colors.raisedSurface) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_nav_meds), null, tint = GlueckTheme.colors.textMuted, modifier = Modifier.size(24.dp))
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(intake.product.displayName, style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(g2Time(intake.dueAtEpochMillis, intake.scheduleZoneId), style = GlueckTextStyles.title15SemiBold.scaledForEasyMode())
                GlueckStatusBadge(stringResource(status), tone = tone,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), shape = RoundedCornerShape(8.dp))
            }
        }
    }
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
