package com.glueck.app.features.g3_tracking_chat.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.HealthReading
import com.glueck.app.features.g3_tracking_chat.data.JournalMarker
import com.glueck.app.features.g3_tracking_chat.data.JournalMarkerKind
import com.glueck.app.features.g3_tracking_chat.data.UserThreshold
import com.glueck.app.features.g3_tracking_chat.data.g3LiveError
import com.glueck.app.features.g3_tracking_chat.viewmodel.StepRecording
import com.glueck.app.features.g3_tracking_chat.viewmodel.TrackingDetailsViewModel
import com.glueck.app.features.g3_tracking_chat.viewmodel.TrackingState
import java.util.Calendar
import kotlinx.coroutines.launch

@Composable
internal fun LiveJournalHistory(
    target: G3Target,
    readings: List<HealthReading>,
    back: () -> Unit,
    vm: TrackingDetailsViewModel = hiltViewModel(),
) {
    var metric by rememberSaveable { mutableStateOf(HealthMetric.BloodPressureSystolic) }
    var days by rememberSaveable { mutableIntStateOf(7) }
    var reload by remember { mutableIntStateOf(0) }
    var editThreshold by rememberSaveable { mutableStateOf(false) }
    var pendingMarker by remember { mutableStateOf<String?>(null) }
    val now = remember { System.currentTimeMillis() }
    val range = remember(days, now) { calendarRange(now, days) }
    val thresholds by remember(target, reload) { vm.tracking.thresholds(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val medicine by remember(target, range, reload) { vm.sources.medicationMarkers(target, range.first, range.second) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val visits by remember(target, range, reload) { vm.sources.visitMarkers(target, range.first, range.second) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val visible = remember(readings, metric, range) {
        readings.filter { it.metric == metric && it.at >= range.first && it.at < range.second }.sortedBy { it.at }
    }
    val markers = (medicine.items() + visits.items()).sortedBy { it.at }
    val threshold = thresholds.items().firstOrNull { it.metric == metric }
    val over = threshold?.let { limit -> visible.lastOrNull(limit::exceededBy) }
    var openSteps by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, target, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) vm.finishSteps()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            vm.finishSteps()
        }
    }

    HealthJournalContent(
        TrackingState(metric, days, visible),
        back = { vm.finishSteps(); back() },
        select = { metric = it },
        setPeriod = { days = it },
        markers = markers,
        range = range,
        onMarker = { pendingMarker = it.id },
        measuredBySensor = true,
        actions = {
            G3Section(stringResource(R.string.g3_user_threshold)) {
                val unit = stringResource(metric.unit)
                threshold?.let {
                    val lower = it.lower?.let { bound -> stringResource(R.string.g3_threshold_min_value, G3Number(bound), unit) }
                    val upper = it.upper?.let { bound -> stringResource(R.string.g3_threshold_max_value, G3Number(bound), unit) }
                    G3Note(listOfNotNull(lower, upper).joinToString(" · "))
                    G3Note(stringResource(R.string.g3_threshold_effective, G3Date(it.effectiveAt)))
                }
                over?.let {
                    Text(
                        stringResource(R.string.g3_threshold_exceeded, G3Number(it.value), unit, G3Date(it.at)),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                    )
                }
                if (thresholds is UiState.Success) {
                    GlueckButton(stringResource(R.string.g3_threshold_edit), { editThreshold = true }, variant = GlueckButtonVariant.Secondary)
                } else LiveStatus(thresholds) { reload++ }
            }
            GlueckButton(stringResource(R.string.g3_step_session), {
                if (openSteps) vm.finishSteps()
                metric = HealthMetric.Steps
                openSteps = !openSteps
            }, Modifier.fillMaxWidth(), variant = GlueckButtonVariant.Secondary)
            if (openSteps) StepSessionPanel(vm, target)
        },
        events = {
            G3Section(stringResource(R.string.g3_journal_markers)) {
                if (medicine is UiState.Error || visits is UiState.Error) {
                    G3Note(stringResource(R.string.g3_journal_partial))
                    TextButton({ reload++ }) { Text(stringResource(R.string.action_retry)) }
                }
                if (medicine is UiState.Loading || visits is UiState.Loading) G3Note(stringResource(R.string.state_loading))
                if (markers.isEmpty() && medicine is UiState.Success && visits is UiState.Success) {
                    G3Empty(stringResource(R.string.g3_no_record))
                }
                markers.asReversed().forEach { marker ->
                    TextButton({ pendingMarker = marker.id }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.g3_marker_row, G3Date(marker.at, compact = true), stringResource(marker.kind.label), marker.title))
                    }
                }
            }
        },
    ) { selected, value -> vm.tracking.addJournal(target, selected, value) }

    if (editThreshold && thresholds is UiState.Success) {
        ThresholdDialog(metric, threshold, { editThreshold = false }) { lower, upper ->
            vm.tracking.setThreshold(target, metric, lower, upper)
        }
    }
    markers.firstOrNull { it.id == pendingMarker }?.let { marker ->
        AlertDialog(
            onDismissRequest = { pendingMarker = null },
            title = { Text(marker.title) },
            text = { Text(stringResource(R.string.g3_marker_details, stringResource(marker.kind.label), G3Date(marker.at), G3Time(marker.at))) },
            confirmButton = { TextButton({ pendingMarker = null }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

private fun calendarRange(now: Long, days: Int): Pair<Long, Long> {
    val date = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_MONTH, 1)
    }
    val end = date.timeInMillis
    date.add(Calendar.DAY_OF_MONTH, -days)
    return date.timeInMillis to end
}

internal fun <T : Any> UiState<List<T>>.items(): List<T> = (this as? UiState.Success)?.data.orEmpty()

private val JournalMarkerKind.label: Int get() = when (this) {
    JournalMarkerKind.MEDICATION_DUE -> R.string.g3_marker_med_due
    JournalMarkerKind.MEDICATION_RECORDED -> R.string.g3_marker_med_recorded
    JournalMarkerKind.MEDICATION_STOCK_POSTED -> R.string.g3_marker_med_posted
    JournalMarkerKind.VISIT -> R.string.g3_marker_visit
}

@Composable
private fun StepSessionPanel(vm: TrackingDetailsViewModel, target: G3Target) {
    val state by vm.recording.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) vm.startSteps(target)
    }
    G3Section(stringResource(R.string.g3_step_session)) {
        when (val recording = state) {
            StepRecording.Idle -> GlueckButton(stringResource(R.string.g3_step_start), { vm.startSteps(target) })
            StepRecording.Unavailable -> G3Note(stringResource(R.string.g3_step_unavailable))
            StepRecording.PermissionRequired -> {
                G3Note(stringResource(R.string.g3_step_permission))
                TextButton({ permission.launch(Manifest.permission.ACTIVITY_RECOGNITION) }) {
                    Text(stringResource(R.string.g3_step_grant))
                }
            }
            is StepRecording.Active -> {
                Text(stringResource(R.string.g3_value_unit, G3Number(recording.count), stringResource(R.string.g3_unit_steps)))
                GlueckButton(stringResource(R.string.g3_step_end), vm::finishSteps)
            }
            is StepRecording.Pending -> {
                Text(stringResource(R.string.g3_value_unit, G3Number(recording.count), stringResource(R.string.g3_unit_steps)))
                recording.error?.let { G3Note(stringResource(g3LiveError(it))) }
                GlueckButton(stringResource(R.string.g3_save), { vm.saveSteps(target) }, enabled = !recording.saving)
                TextButton(vm::discardSteps, enabled = !recording.saving) { Text(stringResource(android.R.string.cancel)) }
            }
        }
    }
}

@Composable
private fun ThresholdDialog(
    metric: HealthMetric,
    current: UserThreshold?,
    dismiss: () -> Unit,
    save: suspend (Double?, Double?) -> Result<Unit>,
) {
    var lower by rememberSaveable { mutableStateOf(current?.lower.inputText()) }
    var upper by rememberSaveable { mutableStateOf(current?.upper.inputText()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val unit = stringResource(metric.unit)
    AlertDialog(
        onDismissRequest = { if (!working) dismiss() },
        title = { Text(stringResource(R.string.g3_user_threshold)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                G3Note(stringResource(metric.label))
                GlueckTextField(lower, { lower = it; error = null }, stringResource(R.string.g3_threshold_min, unit),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                GlueckTextField(upper, { upper = it; error = null }, stringResource(R.string.g3_threshold_max, unit),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                error?.let { G3Note(stringResource(it)) }
            }
        },
        confirmButton = {
            GlueckButton(stringResource(R.string.g3_save), {
                val min = lower.trim().replace(',', '.').toDoubleOrNull()
                val max = upper.trim().replace(',', '.').toDoubleOrNull()
                if ((lower.isNotBlank() && min == null) || (upper.isNotBlank() && max == null) ||
                    !UserThreshold(metric, min, max, 0, "").isValid
                ) {
                    error = R.string.g3_threshold_invalid
                } else {
                    working = true
                    scope.launch {
                        save(min, max).onSuccess { dismiss() }.onFailure { error = g3LiveError(it) }
                        working = false
                    }
                }
            }, enabled = !working)
        },
        dismissButton = { TextButton(dismiss, enabled = !working) { Text(stringResource(android.R.string.cancel)) } },
    )
}

internal fun Double?.inputText(): String = this?.toString()?.removeSuffix(".0").orEmpty()
