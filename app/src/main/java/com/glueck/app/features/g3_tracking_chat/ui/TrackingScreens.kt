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
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.ShowcaseS07HealthLogForm
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.HealthReading
import com.glueck.app.features.g3_tracking_chat.data.g3LiveError
import com.glueck.app.features.g3_tracking_chat.data.validReading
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
    var showingSymptoms by rememberSaveable { mutableStateOf(false) }
    var manualMetric by rememberSaveable { mutableStateOf<HealthMetric?>(null) }
    if (showingSymptoms) {
        val symptoms by vm.symptoms.collectAsStateWithLifecycle()
        JournalSymptoms(com.glueck.app.core.ui.UiState.Success(symptoms), { showingSymptoms = false }, vm::addSymptom)
    } else if (manualMetric != null) {
        val metric = requireNotNull(manualMetric)
        JournalManualReading(metric, { manualMetric = null }, {
            manualMetric = null
            vm.select(metric)
            showingHistory = true
        }) { value ->
            if (vm.add(metric, value)) Result.success(Unit)
            else Result.failure(IllegalArgumentException("Invalid health reading"))
        }
    } else if (showingHistory) {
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
            onSteps = { manualMetric = HealthMetric.Steps },
            onMeasure = { manualMetric = it },
            onSymptoms = { showingSymptoms = true },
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
    onSteps: (() -> Unit)? = null,
    profileName: String? = null,
    onMeasure: ((HealthMetric) -> Unit)? = null,
    onSymptoms: (() -> Unit)? = null,
    save: suspend (systolic: Int, diastolic: Int, at: Long) -> Result<Unit>,
) {
    val scope = rememberCoroutineScope()
    var saving by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val otherMetrics = if (onSteps == null || onMeasure == null) emptyList() else
        HealthMetric.entries.filterNot { it == HealthMetric.BloodPressureSystolic || it == HealthMetric.BloodPressureDiastolic }
            .map { choice ->
                stringResource(choice.label) to { if (choice == HealthMetric.Steps) onSteps() else onMeasure(choice) }
            }
    val defaultDate = remember {
        SimpleDateFormat("dd/MM", Locale.getDefault()).apply { timeZone = TimeZone.getDefault() }
            .format(java.util.Date())
    }
    ShowcaseS07HealthLogForm(
        onBack = back,
        onHistory = onHistory,
        metricActions = otherMetrics + listOfNotNull(onSymptoms?.let { stringResource(R.string.g3_symptoms) to it }),
        profileName = profileName,
        initialDateText = defaultDate,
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
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var showReference by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showRecorder by rememberSaveable { mutableStateOf(false) }
    var weightDraft by rememberSaveable { mutableStateOf("") }
    var heightDraft by rememberSaveable { mutableStateOf("") }
    var weightOverride by rememberSaveable { mutableStateOf<Double?>(null) }
    var heightOverride by rememberSaveable { mutableStateOf<Double?>(null) }
    val shownLatest = if (showHeight) heightOverride ?: latest.heightCm else weightOverride ?: latest.weightKg
    val value = stringResource(R.string.g3_value_unit, G3Number(shownLatest), unit)
    val locale = LocalConfiguration.current.locales[0]
    val monthLabels = if (locale.language == "vi") {
        listOf("T6", "T7", "T8", "T9", "T10", "T11", "T12")
    } else {
        listOf("Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    }
    val growthBars = listOf(36.5, 59.5, 28.8, 70.0, 48.0, 70.0, 42.2)

    Column(
        Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .padding(top = 11.dp),
    ) {
        G3DashboardHeader(
            title = stringResource(R.string.g3_growth_dashboard_title),
            onBack = back,
            actionLabel = stringResource(R.string.g3_settings),
            actionIcon = Icons.Rounded.Settings,
            onAction = { showSettings = true },
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(17.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(if (showHeight) R.string.g3_height else R.string.g3_latest_growth),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            letterSpacing = (-0.51).sp,
                        ),
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 36.sp,
                            lineHeight = 44.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1.38).sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                G3StatusPillBadge(stringResource(R.string.g3_recorded))
            }
            Spacer(Modifier.height(16.dp))
            G3BrandCard(
                middleIconRes = R.drawable.ic_nav_tracking,
                primaryValue = stringResource(R.string.g3_child_age, latest.ageMonths),
                badge = stringResource(R.string.g3_who_label),
                firstLabel = stringResource(R.string.g3_growth_profile_label),
                firstValue = stringResource(R.string.g3_child_name),
                secondLabel = stringResource(R.string.g3_growth_date),
                secondValue = stringResource(R.string.g3_growth_sample_date),
            )
            Spacer(Modifier.height(16.dp))
            G3QuickActionsCard {
                G3QuickAction(stringResource(R.string.g3_growth_record_action), Icons.Outlined.Lock, primary = true) { showRecorder = true }
                G3QuickAction(stringResource(R.string.g3_growth_details), Icons.Outlined.Visibility) { showDetails = true }
                G3QuickAction(stringResource(R.string.g3_growth_history_action), Icons.AutoMirrored.Outlined.ReceiptLong) { showHistory = !showHistory }
                G3QuickAction(stringResource(R.string.g3_growth_reference), Icons.Outlined.AccountBalance) { showReference = true }
            }
            Spacer(Modifier.height(16.dp))
            G3BarsCard(
                title = stringResource(R.string.g3_recent_growth),
                value = value,
                bars = growthBars,
                labels = monthLabels,
                selectedIndex = 5,
                footnote = stringResource(R.string.g3_growth_who_chart_note),
            )
            if (showHistory) {
                Spacer(Modifier.height(16.dp))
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
                Spacer(Modifier.height(16.dp))
                G3Section(stringResource(R.string.g3_child_stage)) {
                    G3Note(stringResource(R.string.g3_child_age, latest.ageMonths))
                    G3Note(stringResource(R.string.g3_child_stage_note))
                    G3Note(if (demoPercentile != null) stringResource(R.string.g3_who_demo_percentile, demoPercentile) else stringResource(R.string.g3_who_demo_note))
                }
            }
            Spacer(Modifier.height(24.dp))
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
