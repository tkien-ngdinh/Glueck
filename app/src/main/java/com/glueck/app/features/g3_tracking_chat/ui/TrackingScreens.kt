package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.ShowcaseS07HealthLogForm
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.HealthReading
import com.glueck.app.features.g3_tracking_chat.data.g3LiveError
import com.glueck.app.features.g3_tracking_chat.data.validReading
import com.glueck.app.features.g3_tracking_chat.viewmodel.GoalsViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.HealthJournalViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.MaternalChildViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.TrackingState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.launch

@Composable
internal fun HealthJournalRoute(back: () -> Unit, vm: HealthJournalViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showingHistory by rememberSaveable { mutableStateOf(false) }
    if (showingHistory) {
        HealthJournalContent(state, { showingHistory = false }, vm::select, vm::setPeriod) { metric, value ->
            if (vm.add(metric, value)) Result.success(Unit)
            else Result.failure(IllegalArgumentException("Invalid health reading"))
        }
    } else {
        HealthJournalEntryForm(
            back = back,
            onHistory = {
                vm.select(HealthMetric.BloodPressureSystolic)
                showingHistory = true
            },
        ) { systolic, diastolic, at ->
            if (vm.addBloodPressure(systolic, diastolic, at)) Result.success(Unit)
            else Result.failure(IllegalArgumentException("Invalid blood pressure"))
        }
    }
}

@Composable
internal fun HealthJournalEntryForm(
    back: () -> Unit,
    onHistory: () -> Unit,
    save: suspend (systolic: Int, diastolic: Int, at: Long) -> Result<Unit>,
) {
    val scope = rememberCoroutineScope()
    var saving by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    ShowcaseS07HealthLogForm(
        onBack = back,
        onHistory = onHistory,
        saveEnabled = !saving,
        errorMessage = error?.let { stringResource(it) },
        onSaveValues = { systolic, diastolic, date, timeSlot ->
            if (!saving) {
                saving = true
                error = null
                val at = healthReadingEpochMillis(date, timeSlot)
                scope.launch {
                    save(systolic, diastolic, at).onFailure { error = g3LiveError(it) }
                    saving = false
                }
            }
        },
    )
}

private fun healthReadingEpochMillis(date: String, timeSlot: Int): Long {
    val year = Calendar.getInstance().get(Calendar.YEAR)
    val hour = listOf(8, 13, 20).getOrElse(timeSlot) { 8 }
    return runCatching {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).apply {
            isLenient = false
            timeZone = TimeZone.getDefault()
        }.parse("$date/$year $hour:00")?.time
    }.getOrNull() ?: System.currentTimeMillis()
}

@Composable
internal fun HealthJournalPage(
    readings: List<HealthReading>,
    today: Long,
    back: () -> Unit,
    add: suspend (HealthMetric, Double) -> Result<Unit>,
) {
    var metric by rememberSaveable { mutableStateOf(HealthMetric.Weight) }
    var period by rememberSaveable { mutableStateOf(7) }
    val state = remember(readings, metric, period, today) {
        val from = (today - period + 1) * DAY_MILLIS
        TrackingState(metric, period, readings.filter { it.metric == metric && it.at >= from }.sortedBy { it.at })
    }
    HealthJournalContent(state, back, { metric = it }, { period = it }, add)
}

@Composable
internal fun HealthJournalContent(
    state: TrackingState,
    back: () -> Unit,
    select: (HealthMetric) -> Unit,
    setPeriod: (Int) -> Unit,
    add: suspend (HealthMetric, Double) -> Result<Unit>,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val unit = stringResource(state.metric.unit)
    val label = stringResource(state.metric.label)
    G3Page(stringResource(R.string.g3_journal), back) {
        Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs)) {
            G3Choices(HealthMetric.entries, { it == state.metric }, { stringResource(it.label) }, select)
            G3Choices(listOf(7, 14), { it == state.days }, { stringResource(R.string.g3_n_days, it) }, setPeriod)
        }
        G3Section(label) {
            val readings = state.readings
            val latest = readings.lastOrNull()
            if (latest == null) {
                G3Empty(stringResource(R.string.g3_no_readings))
            } else {
                val latestValue = stringResource(R.string.g3_value_unit, G3Number(latest.value), unit)
                Text(latestValue, style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"))
                G3Note(stringResource(R.string.g3_latest_on, G3Date(latest.at)))
                G3Plot(
                    readings.map { it.value }, readings.map { it.at },
                    stringResource(R.string.g3_plot_description, label, latestValue),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    G3Note(G3Date(readings.first().at, compact = true))
                    if (readings.size > 1) G3Note(G3Date(latest.at, compact = true))
                }
            }
            GlueckButton(stringResource(R.string.g3_add_reading), { editing = true }, Modifier.fillMaxWidth())
        }
        G3Section(stringResource(R.string.g3_entries)) {
            val spacing = GlueckTheme.spacing
            for (reading in state.readings.asReversed()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(G3Date(reading.at), style = MaterialTheme.typography.bodyLarge)
                        G3Note(stringResource(if (reading.manuallyAdded) R.string.g3_manual else R.string.g3_sample_source))
                    }
                    Text(
                        stringResource(R.string.g3_value_unit, G3Number(reading.value), unit),
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
    }
    if (editing) {
        var value by rememberSaveable { mutableStateOf("") }
        var error by remember { mutableStateOf<Int?>(null) }
        var saving by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!saving) editing = false },
            title = { Text(stringResource(R.string.g3_add_reading)) },
            text = {
                GlueckTextField(
                    value, {
                        value = it
                        error = null
                    }, stringResource(R.string.g3_value_unit, label, unit),
                    errorMessage = error?.let { stringResource(it) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (state.metric == HealthMetric.Steps) KeyboardType.Number else KeyboardType.Decimal,
                    ),
                )
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_save), {
                    val number = value.trim().replace(',', '.').toDoubleOrNull()
                    if (number == null || !validReading(state.metric, number)) {
                        error = R.string.g3_invalid_reading
                    } else if (!saving) {
                        saving = true
                        coroutineScope.launch {
                            add(state.metric, number).onSuccess { editing = false }
                                .onFailure { error = g3LiveError(it) }
                            saving = false
                        }
                    }
                }, enabled = !saving)
            },
            dismissButton = {
                TextButton(onClick = { editing = false }, enabled = !saving) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

@Composable
internal fun MaternalChildRoute(back: () -> Unit, vm: MaternalChildViewModel = hiltViewModel()) {
    val showHeight by vm.showHeight.collectAsStateWithLifecycle()
    val latest = vm.measurements.first()
    val unit = stringResource(if (showHeight) R.string.g3_unit_cm else R.string.g3_unit_kg)
    val metric = stringResource(if (showHeight) R.string.g3_height else R.string.g3_weight)
    val points = vm.measurements.map { if (showHeight) it.heightCm else it.weightKg }
    val value = stringResource(R.string.g3_value_unit, G3Number(points.first()), unit)
    G3Page(stringResource(R.string.g3_growth), back) {
        G3FamilyHeader()
        G3Section(stringResource(R.string.g3_latest_growth)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    G3Note(stringResource(if (showHeight) R.string.g3_height else R.string.g3_weight))
                    Text(value, style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"))
                }
                Text(
                    stringResource(R.string.g3_who_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    G3Note(stringResource(R.string.g3_growth_profile_label))
                    Text(stringResource(R.string.g3_child_name), style = MaterialTheme.typography.titleSmall)
                }
                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                    G3Note(stringResource(R.string.g3_growth_date))
                    Text(stringResource(R.string.g3_growth_sample_date), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        G3Section(stringResource(R.string.g3_child_stage)) {
            G3Note(stringResource(R.string.g3_child_age, latest.ageMonths))
            G3Note(stringResource(R.string.g3_child_stage_note))
        }
        G3Section(stringResource(R.string.g3_growth_measurements)) {
            G3Choices(
                listOf(false, true),
                { it == showHeight },
                { stringResource(if (it) R.string.g3_height else R.string.g3_weight) },
                vm::showHeight,
            )
            Text(value, style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"))
            G3Plot(
                points, vm.measurements.map { it.ageMonths.toLong() },
                stringResource(R.string.g3_plot_description, metric, value),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                G3Note(stringResource(R.string.g3_child_age, vm.measurements.first().ageMonths))
                G3Note(stringResource(R.string.g3_child_age, latest.ageMonths))
            }
            val demoPercentile = if (showHeight) latest.demoHeightPercentile else latest.demoWeightPercentile
            G3Note(
                if (demoPercentile != null) stringResource(R.string.g3_who_demo_percentile, demoPercentile)
                else stringResource(R.string.g3_who_demo_note),
            )
        }
        G3Section(stringResource(R.string.g3_entries)) {
            vm.measurements.asReversed().forEach { reading ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.g3_child_age, reading.ageMonths), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.g3_value_unit, G3Number(if (showHeight) reading.heightCm else reading.weightKg), unit),
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }
        }
    }
}

@Composable
internal fun GoalsRoute(back: () -> Unit, vm: GoalsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val spacing = GlueckTheme.spacing
    var editing by rememberSaveable { mutableStateOf(false) }
    val thisWeek = state.week
    val steps = stringResource(R.string.g3_unit_steps)
    G3Page(stringResource(R.string.g3_goals), back) {
        G3FamilyHeader()
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            G3Choices(
                listOf(-1, 0, 1),
                { it == state.offset },
                { stringResource(listOf(R.string.g3_prior_week, R.string.g3_current_week, R.string.g3_next_week)[it + 1]) },
                vm::selectWeek,
            )
            G3Note(stringResource(R.string.g3_range, G3Date(thisWeek.days.first().day * DAY_MILLIS), G3Date(thisWeek.days.last().day * DAY_MILLIS)))
        }
        val completedDays = thisWeek.days.count { it.steps != null && it.steps >= thisWeek.version.target }
        G3Section(stringResource(R.string.g3_weekly_progress)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("$completedDays/${thisWeek.days.size}", style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"))
                G3Note(stringResource(R.string.g3_goal_value, G3Number(thisWeek.version.target)))
            }
            G3Note(stringResource(R.string.g3_goal_summary, completedDays, thisWeek.days.size))
        }
        G3Section(stringResource(R.string.g3_step_goal)) {
            Text(
                stringResource(R.string.g3_goal_value, G3Number(thisWeek.version.target)),
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
            )
            G3Note(stringResource(R.string.g3_goal_effective, G3Date(thisWeek.version.effectiveWeek * DAY_MILLIS)))
            val recorded = thisWeek.days.mapNotNull { it.steps }
            if (recorded.isNotEmpty()) {
                G3Note(stringResource(R.string.g3_goal_summary, recorded.count { it >= thisWeek.version.target }, recorded.size))
            }
            GlueckButton(stringResource(R.string.g3_change_goal), { editing = true }, variant = GlueckButtonVariant.Secondary)
        }
        G3Section(stringResource(R.string.g3_daily_progress)) {
            thisWeek.days.forEach { day ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Text(G3Date(day.day * DAY_MILLIS, compact = true), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (day.steps == null) {
                        G3Note(stringResource(R.string.g3_no_record))
                    } else {
                        Text(
                            stringResource(R.string.g3_value_unit, G3Number(day.steps), steps),
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (day.steps >= thisWeek.version.target) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            G3Note(stringResource(R.string.g3_goal_journal_source))
        }
    }
    if (editing) {
        var target by rememberSaveable { mutableStateOf("") }
        val valid = target.toIntOrNull()?.takeIf { it in 1..100_000 }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.g3_change_goal)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    G3Note(stringResource(R.string.g3_goal_preview_note, G3Date(state.nextWeek * DAY_MILLIS)))
                    GlueckTextField(
                        target, { target = it }, stringResource(R.string.g3_goal_target),
                        errorMessage = if (target.isNotEmpty() && valid == null) {
                            stringResource(R.string.g3_invalid_goal, G3Number(100_000))
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    valid?.let { Text(stringResource(R.string.g3_goal_value, G3Number(it)), style = MaterialTheme.typography.titleMedium) }
                }
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_save), {
                    valid?.let(vm::scheduleTarget)
                    editing = false
                }, enabled = valid != null)
            },
            dismissButton = {
                TextButton(onClick = { editing = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}
