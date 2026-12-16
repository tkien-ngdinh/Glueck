package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.luminance
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.*
import com.glueck.app.features.g2_medication.data.DayIntake
import java.text.SimpleDateFormat
import java.util.Date

/** Geometry measured from S04 2062:645/928 (412x1481); values always come from state. */
@Composable
internal fun S04Page(onBack: (() -> Unit)?, inventoryAction: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val spacing = GlueckTheme.spacing
    Column(
        Modifier.fillMaxSize().glueckPageBackground().imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 26.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            GlueckCircleIconButton(R.drawable.ic_chevron_left, stringResource(R.string.g2_back), onClick = onBack)
            if (inventoryAction != null) {
                GlueckCircleIconButton(R.drawable.ic_vault_box, stringResource(R.string.screen_s05_title), onClick = inventoryAction)
            } else {
                // No profile portrait is available from this route contract.
                GlueckAvatar(initials = "?", avatarRes = null, sizeDp = 44.dp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.showcase_s04_title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(12.dp))
        content()
        // 65dp clearance including the16dp section gap, measured from the tall frame.
        Spacer(Modifier.height(49.dp))
    }
}

@Composable
internal fun S04ScheduleSections(
    schedule: DaySchedule,
    selectedId: String?,
    onSelectOccurrence: (String?) -> Unit,
    selectedTab: Int,
    onSelectedTabChange: (Int) -> Unit,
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
    val open = schedule.rows.filter { it.occurrence.status == MedicationOccurrenceStatus.SCHEDULED || it.occurrence.status == MedicationOccurrenceStatus.SNOOZED }
    val past = schedule.rows.filterNot { it in open }
    val recorded = schedule.rows.count { it.occurrence.status == MedicationOccurrenceStatus.RECORDED }
    GlueckSegmentedTabs(
        options = listOf(R.string.showcase_s04_tab_today, R.string.showcase_s04_tab_past, R.string.showcase_s04_tab_upcoming).map { stringResource(it) },
        selectedIndex = selectedTab, onSelect = onSelectedTabChange, compactLabelSize = true,
    )
    Spacer(Modifier.height(14.dp))
    if (selectedTab == 0) {
        S04Overview(recorded, open.size, schedule.rows.firstOrNull()?.occurrence?.dueAtEpochMillis)
        Spacer(Modifier.height(16.dp))
    }
    if (selectedTab != 1) {
        S04DoseGroup(R.string.showcase_s04_next_up, open, true, currentTime) { onSelectOccurrence(it) }
        Spacer(Modifier.height(16.dp))
    }
    if (selectedTab != 2) {
        S04DoseGroup(R.string.showcase_s04_tab_past, past, false, currentTime) { onSelectOccurrence(it) }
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
}

@Composable
private fun S04SectionTitle(title: String, next: Boolean = false, past: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
        Box(Modifier.size(12.dp, 24.dp).clip(RoundedCornerShape(6.dp))
            .background(if (next) GlueckTheme.colors.sectionAccentNext else if (past) GlueckTheme.colors.sectionAccentPast else GlueckTheme.colors.sectionAccentOverview))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun S04Overview(recorded: Int, remaining: Int, at: Long?) {
    val extended = GlueckTheme.colors
    GlueckCard(modifier = Modifier.heightIn(min = 334.dp), shape = RoundedCornerShape(26.dp),
        contentPadding = PaddingValues(20.dp), border = null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            S04SectionTitle(stringResource(R.string.showcase_s04_overview))
            at?.let { Text(SimpleDateFormat("LLLL", g2Locale()).format(Date(it)),
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.height(16.dp))
        Surface(shape = MaterialTheme.shapes.medium, color = extended.raisedSurface) {
            Row(Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(6.dp)) {
                Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface) {
                    S04Stat(stringResource(R.string.showcase_s04_confirmed), recorded)
                }
                Box(Modifier.weight(1f)) { S04Stat(stringResource(R.string.showcase_s04_remaining), remaining) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.g2_s04_progress), style = GlueckTextStyles.title15SemiBold.scaledForEasyMode())
        Text(stringResource(R.string.g2_s04_no_weekly_data), style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = extended.textMuted)
        Spacer(Modifier.height(16.dp))
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        LinearProgressIndicator(progress = { if (recorded + remaining == 0) 0f else recorded.toFloat() / (recorded + remaining) },
            modifier = Modifier.fillMaxWidth().height(10.dp),
            color = if (dark) MaterialTheme.colorScheme.onSurface else extended.progressPrimary,
            trackColor = if (dark) com.glueck.app.core.designsystem.Teal950 else extended.raisedSurface,
            drawStopIndicator = {})
    }
}

@Composable
private fun S04Stat(label: String, value: Int) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(value.toString(), style = GlueckTextStyles.stat34Medium.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Text("—", style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(stringResource(R.string.g2_s04_no_weekly_short), style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
    }
}

@Composable
private fun S04DoseGroup(title: Int, rows: List<DayIntake>, next: Boolean, now: Long, select: (String) -> Unit) {
    GlueckCard(modifier = Modifier.heightIn(min = if (next) 318.dp else 392.dp), shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 16.dp), border = null) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            S04SectionTitle(stringResource(title), next, past = !next)
            Text(rows.size.toString(), style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(4.dp))
        if (rows.isEmpty()) Text(stringResource(R.string.g2_empty_intakes), Modifier.padding(10.dp), color = GlueckTheme.colors.textMuted)
        rows.sortedBy { it.occurrence.dueAtEpochMillis }.forEach { row ->
            key(row.occurrence.occurrenceId) {
                val intake = row.occurrence
                val status = when (intake.status) {
                    MedicationOccurrenceStatus.RECORDED -> R.string.g2_status_recorded
                    MedicationOccurrenceStatus.CANCELED -> R.string.g2_schedule_canceled
                    MedicationOccurrenceStatus.SNOOZED -> R.string.g2_status_snoozed
                    else -> if (intake.dueAtEpochMillis <= now) R.string.g2_status_unconfirmed else R.string.g2_status_scheduled
                }
                Surface(onClick = { select(intake.occurrenceId) }, shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md)) {
                        if (next) {
                            GlueckTealIconBox(R.drawable.ic_nav_meds, sizeDp = 60, iconSizeDp = 24,
                                cornerRadiusDp = 18.dp, useDoseMesh = true)
                        } else {
                            Surface(Modifier.size(60.dp), shape = RoundedCornerShape(18.dp), color = GlueckTheme.colors.raisedSurface) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_nav_meds), null,
                                        tint = GlueckTheme.colors.textMuted, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(intake.product.displayName, style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(intake.doseText ?: stringResource(R.string.g2_dose_missing),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(g2Time(intake.dueAtEpochMillis, intake.scheduleZoneId), style = GlueckTextStyles.title15SemiBold.scaledForEasyMode())
                            GlueckStatusBadge(stringResource(status), tone = if (next || intake.status == MedicationOccurrenceStatus.RECORDED) GlueckBadgeTone.Teal else GlueckBadgeTone.Neutral,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), shape = RoundedCornerShape(8.dp))
                        }
                    }
                }
            }
        }
    }
}
