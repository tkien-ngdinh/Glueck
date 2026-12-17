package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var showReference by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showRecorder by rememberSaveable { mutableStateOf(false) }
    var weightDraft by rememberSaveable { mutableStateOf("") }
    var heightDraft by rememberSaveable { mutableStateOf("") }
    var weightOverride by rememberSaveable { mutableStateOf<Double?>(null) }
    var heightOverride by rememberSaveable { mutableStateOf<Double?>(null) }
    val rawValues = vm.measurements.map { if (showHeight) it.heightCm else it.weightKg }
    val shownLatest = if (showHeight) heightOverride ?: latest.heightCm else weightOverride ?: latest.weightKg
    val chartValues = rawValues.mapIndexed { index, value -> if (index == 0) shownLatest else value }
    val value = stringResource(R.string.g3_value_unit, G3Number(shownLatest), unit)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        G3DashboardHeader(stringResource(R.string.g3_growth), stringResource(R.string.g3_settings), Icons.Rounded.Settings) {
            showSettings = true
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    G3Note(stringResource(if (showHeight) R.string.g3_height else R.string.g3_latest_growth))
                    Text(value, style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                }
                Text(
                    stringResource(R.string.g3_recorded),
                    Modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            G3BrandCard(
                icon = Icons.Rounded.Favorite,
                primaryValue = stringResource(R.string.g3_child_age, latest.ageMonths),
                badge = stringResource(R.string.g3_who_label),
                firstLabel = stringResource(R.string.g3_growth_profile_label),
                firstValue = stringResource(R.string.g3_child_name),
                secondLabel = stringResource(R.string.g3_growth_date),
                secondValue = stringResource(R.string.g3_growth_sample_date),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                G3QuickAction(stringResource(R.string.g3_add_reading), Icons.Rounded.Add, onClick = { showRecorder = true })
                G3QuickAction(stringResource(R.string.g3_growth_details), Icons.Rounded.Info, onClick = { showDetails = true })
                G3QuickAction(stringResource(R.string.g3_entries), Icons.Rounded.History, onClick = { showHistory = !showHistory })
                G3QuickAction(stringResource(R.string.g3_who_label), Icons.Rounded.Favorite, onClick = { showReference = true })
            }
            G3BarsCard(
                title = stringResource(R.string.g3_recent_growth),
                value = value,
                bars = chartValues,
                labels = vm.measurements.map { it.ageMonths.toString() },
                selectedIndex = 0,
                footnote = stringResource(R.string.g3_who_demo_note),
            )
            if (showHistory) {
                G3Section(stringResource(R.string.g3_entries)) {
                    vm.measurements.forEach { reading ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.g3_child_age, reading.ageMonths))
                            Text(stringResource(R.string.g3_value_unit, G3Number(if (showHeight) reading.heightCm else reading.weightKg), unit))
                        }
                    }
                }
            }
            val demoPercentile = if (showHeight) latest.demoHeightPercentile else latest.demoWeightPercentile
            if (showDetails) {
                G3Section(stringResource(R.string.g3_child_stage)) {
                    G3Note(stringResource(R.string.g3_child_age, latest.ageMonths))
                    G3Note(stringResource(R.string.g3_child_stage_note))
                    G3Note(if (demoPercentile != null) stringResource(R.string.g3_who_demo_percentile, demoPercentile) else stringResource(R.string.g3_who_demo_note))
                }
            }
        }
    }
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text(stringResource(R.string.g3_settings)) },
            text = { G3Choices(listOf(false, true), { it == showHeight }, { stringResource(if (it) R.string.g3_height else R.string.g3_weight) }, vm::showHeight) },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
    if (showReference) {
        AlertDialog(
            onDismissRequest = { showReference = false },
            title = { Text(stringResource(R.string.g3_who_label)) },
            text = { G3Note(stringResource(R.string.g3_who_demo_note)) },
            confirmButton = { TextButton(onClick = { showReference = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text(stringResource(R.string.g3_growth_details)) },
            text = { G3Note(stringResource(R.string.g3_child_stage_note)) },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
    if (showRecorder) {
        AlertDialog(
            onDismissRequest = { showRecorder = false },
            title = { Text(stringResource(R.string.g3_add_reading)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlueckTextField(weightDraft, { weightDraft = it }, stringResource(R.string.g3_weight), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    GlueckTextField(heightDraft, { heightDraft = it }, stringResource(R.string.g3_growth_length_or_height), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_save), {
                    weightDraft.replace(',', '.').toDoubleOrNull()?.let { weightOverride = it }
                    heightDraft.replace(',', '.').toDoubleOrNull()?.let { heightOverride = it }
                    showRecorder = false
                })
            },
            dismissButton = { TextButton(onClick = { showRecorder = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
internal fun GoalsRoute(back: () -> Unit, vm: GoalsViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val spacing = GlueckTheme.spacing
    var editing by rememberSaveable { mutableStateOf(false) }
    var recording by rememberSaveable { mutableStateOf(false) }
    val thisWeek = state.week
    val completedDays = thisWeek.days.count { it.steps != null && it.steps >= thisWeek.version.target }
    val activity = stringResource(R.string.g3_activity)
    val endDate = G3Date(thisWeek.days.last().day * DAY_MILLIS, compact = true)
    val locale = LocalConfiguration.current.locales[0]
    val weekNumber = java.util.Calendar.getInstance(locale).apply {
        timeInMillis = thisWeek.days.first().day * DAY_MILLIS
    }.get(java.util.Calendar.WEEK_OF_YEAR)
    val weekdayLabels = if (locale.language == "vi") {
        listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
    } else {
        listOf("M", "T", "W", "T", "F", "S", "S")
    }
    val bars = thisWeek.days.map { it.steps?.toDouble() ?: 0.0 }
    val selectedBar = thisWeek.days.indexOfLast { it.steps != null }.coerceAtLeast(0)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        G3DashboardHeader(stringResource(R.string.g3_goals), stringResource(R.string.g3_settings), Icons.Rounded.Settings) {
            editing = true
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    G3Note(stringResource(R.string.g3_weekly_progress))
                    Text("$completedDays/${thisWeek.days.size}", style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                }
                Text(
                    stringResource(R.string.g3_in_progress),
                    Modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            G3BrandCard(
                icon = Icons.Rounded.Check,
                primaryValue = stringResource(R.string.g3_week_number, weekNumber),
                badge = stringResource(R.string.g3_goal_version),
                firstLabel = stringResource(R.string.g3_goal_objective),
                firstValue = activity,
                secondLabel = stringResource(R.string.g3_goal_end),
                secondValue = endDate,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { recording = true }) { Text(stringResource(R.string.g3_record_progress)) }
                TextButton(onClick = { editing = true }) { Text(stringResource(R.string.g3_change_goal)) }
            }
            G3BarsCard(
                title = stringResource(R.string.g3_week_completion),
                value = stringResource(R.string.g3_days_count, thisWeek.days.count { it.steps != null }),
                bars = bars,
                labels = weekdayLabels,
                selectedIndex = selectedBar,
                footnote = stringResource(R.string.g3_goal_journal_source),
            )
            G3Section(stringResource(R.string.g3_daily_progress)) {
                thisWeek.days.forEach { day ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(vertical = spacing.xs), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(G3Date(day.day * DAY_MILLIS, compact = true))
                        Text(day.steps?.let { stringResource(R.string.g3_value_unit, G3Number(it), stringResource(R.string.g3_unit_steps)) }
                            ?: stringResource(R.string.g3_no_record))
                    }
                }
            }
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
    if (recording) {
        var stepsDraft by rememberSaveable { mutableStateOf("") }
        val steps = stepsDraft.toIntOrNull()?.takeIf { it in 1..100_000 }
        AlertDialog(
            onDismissRequest = { recording = false },
            title = { Text(stringResource(R.string.g3_record_progress)) },
            text = {
                GlueckTextField(
                    stepsDraft, { stepsDraft = it }, stringResource(R.string.g3_goal_target),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_save), {
                    steps?.let(vm::recordSteps)
                    recording = false
                }, enabled = steps != null)
            },
            dismissButton = { TextButton(onClick = { recording = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}
