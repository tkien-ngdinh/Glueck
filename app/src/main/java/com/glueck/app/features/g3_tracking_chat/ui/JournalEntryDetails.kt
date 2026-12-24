package com.glueck.app.features.g3_tracking_chat.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.features.g3_tracking_chat.data.*
import com.glueck.app.features.g3_tracking_chat.viewmodel.StepRecording
import com.glueck.app.features.g3_tracking_chat.viewmodel.TrackingDetailsViewModel
import kotlinx.coroutines.launch

@Composable
internal fun JournalSteps(
    target: G3Target,
    back: () -> Unit,
    onSaved: () -> Unit,
    vm: TrackingDetailsViewModel = hiltViewModel(),
) {
    val state by vm.recording.collectAsStateWithLifecycle()
    var manual by rememberSaveable { mutableStateOf(false) }
    var bringingPermission by rememberSaveable { mutableStateOf(false) }
    var savingSensor by rememberSaveable { mutableStateOf(false) }
    val pending = state as? StepRecording.Pending
    val working = pending?.saving == true
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) vm.finishSteps()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        bringingPermission = false
        if (granted) vm.startSteps(target) else manual = true
    }
    LaunchedEffect(state) {
        when (state) {
            StepRecording.PermissionRequired -> if (!bringingPermission && !manual) {
                bringingPermission = true
                request.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            StepRecording.Unavailable -> manual = true
            StepRecording.Idle -> if (savingSensor) {
                savingSensor = false
                onSaved()
            }
            else -> Unit
        }
    }

    val exit = {
        if (!working) {
            if (state is StepRecording.Active) vm.finishSteps()
            back()
        }
    }
    if (manual) {
        JournalManualReading(HealthMetric.Steps, { manual = false; if (state == StepRecording.Unavailable ||
            state == StepRecording.PermissionRequired) { vm.discardSteps(); back() } }, onSaved) {
            vm.tracking.addJournal(target, HealthMetric.Steps, it)
        }
        return
    }
    BackHandler(onBack = exit)
    val active = state as? StepRecording.Active
    val count = pending?.count ?: active?.count ?: 0
    val failed = pending?.error != null
    val title = stringResource(R.string.g3_step_session)
    val subtitle = stringResource(when {
        failed -> R.string.g3_step_failed_detail
        pending != null -> R.string.g3_step_pending_detail
        active != null -> R.string.g3_step_active_detail
        else -> R.string.g3_step_idle_detail
    })
    JournalPage(
        header = { JournalBack(exit, stringResource(R.string.showcase_s07_title), enabled = !working) },
        footer = {
            when {
                active != null -> JournalAction(stringResource(R.string.g3_step_stop), vm::finishSteps)
                pending != null -> JournalAction(stringResource(when {
                    working -> R.string.g3_saving
                    failed -> R.string.g3_retry_save
                    else -> R.string.g3_save
                }), { savingSensor = true; vm.saveSteps(target) }, enabled = !working)
                else -> {
                    JournalAction(stringResource(R.string.g3_manual), { manual = true }, secondary = true)
                    JournalAction(stringResource(R.string.g3_step_begin), { vm.startSteps(target) }, enabled = !bringingPermission)
                }
            }
        },
        gap = 6,
        darkGlow = true,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        JournalHeading(title, subtitle, gap = 4)
        JournalCard(radius = 24, padding = 24, tinted = true) {
            Column(Modifier.fillMaxWidth().heightIn(min = 128.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                when {
                    failed -> JournalTag(stringResource(R.string.g3_step_failed), JournalColors.dangerSoft, JournalColors.danger)
                    pending != null -> JournalTag(stringResource(R.string.g3_step_pending), JournalColors.greenSoft, JournalColors.green)
                    active != null -> JournalTag(stringResource(R.string.g3_step_active), JournalColors.tealSoft, JournalColors.teal)
                    else -> JournalTag(stringResource(R.string.g3_step_idle))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    JournalText(G3Number(count), 56, FontWeight.SemiBold,
                        if (active != null || pending != null) JournalColors.teal else JournalColors.ink, line = 62)
                    JournalText(stringResource(R.string.g3_step_count_label), 14, FontWeight.SemiBold, JournalColors.secondary, line = 20)
                }
            }
        }
        JournalCard(
            modifier = Modifier.heightIn(min = if (active == null && pending == null) 176.dp else 108.dp),
            color = if (failed) JournalColors.dangerSoft else JournalColors.muted,
            radius = 20, padding = 20,
        ) {
            val (heading, body) = when {
                failed -> R.string.g3_step_failed_title to R.string.g3_step_failed_body
                pending != null -> R.string.g3_step_pending_title to R.string.g3_step_pending_body
                active != null -> R.string.g3_step_active_title to R.string.g3_step_active_body
                else -> R.string.g3_step_permission_title to R.string.g3_step_permission_body
            }
            JournalText(stringResource(heading), 15, FontWeight.SemiBold)
            JournalText(if (failed) stringResource(body, count) else stringResource(body), 14, color = JournalColors.secondary)
            if (active == null && pending == null) JournalText(stringResource(R.string.g3_step_manual_hint), color = JournalColors.secondary, line = 20)
        }
        }
    }
}

@Composable
internal fun JournalManualReading(
    metric: HealthMetric,
    back: () -> Unit,
    onSaved: () -> Unit,
    saveSleep: (suspend (Long, Long) -> Result<Unit>)? = null,
    save: suspend (Double) -> Result<Unit>,
) {
    var value by rememberSaveable { mutableStateOf("") }
    var started by rememberSaveable { mutableStateOf("") }
    var ended by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val exit = { if (!working) back() }
    BackHandler(onBack = exit)
    val steps = metric == HealthMetric.Steps
    val sleepInterval = metric == HealthMetric.Sleep && saveSleep != null
    val label = stringResource(if (steps) R.string.g3_step_number else metric.label)
    JournalPage(header = { JournalBack(exit, stringResource(R.string.showcase_s07_title), enabled = !working) }, footer = {
        JournalAction(stringResource(if (working) R.string.g3_saving else R.string.g3_save), {
            val zone = java.util.TimeZone.getDefault()
            val startAt = if (sleepInterval) parseJournalDate(started, "yyyy-MM-dd HH:mm", zone) else null
            val endAt = if (sleepInterval) parseJournalDate(ended, "yyyy-MM-dd HH:mm", zone) else null
            val interval = if (startAt == null || endAt == null) null else endAt - startAt
            val reading = if (sleepInterval) interval?.takeIf { it > 0 }?.div(3_600_000.0)
                else value.trim().replace(',', '.').toDoubleOrNull()
            if (reading == null || !validReading(metric, reading) || (endAt != null && endAt > System.currentTimeMillis())) {
                error = R.string.g3_invalid_reading
            } else {
                working = true
                scope.launch {
                    val result = if (sleepInterval && saveSleep != null && startAt != null && endAt != null) {
                        saveSleep(startAt, endAt)
                    } else save(reading)
                    result.onSuccess { onSaved() }.onFailure { error = g3LiveError(it) }
                    working = false
                }
            }
        }, enabled = !working)
    }, gap = if (steps) 6 else 12, darkGlow = steps) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        JournalHeading(stringResource(if (steps) R.string.g3_step_manual_title else R.string.g3_add_reading),
            if (steps) stringResource(R.string.g3_step_manual_detail) else null, gap = 4)
        JournalCard(modifier = Modifier.heightIn(min = if (steps) 158.dp else 0.dp), padding = 20, tinted = steps) {
            if (sleepInterval) {
                JournalField(stringResource(R.string.g3_sleep_started_at), started, { started = it; error = null }, enabled = !working)
                JournalField(stringResource(R.string.g3_sleep_ended_at), ended, { ended = it; error = null },
                    enabled = !working, hint = error?.let { stringResource(it) }, isError = error != null)
            } else JournalField(label, value, { value = it; error = null }, suffix = if (steps) null else stringResource(metric.unit),
                hint = error?.let { stringResource(it) } ?: if (steps) stringResource(R.string.g3_step_input_hint) else null,
                isError = error != null, enabled = !working, pill = steps, labelGap = if (steps) 12 else 4,
                hintGap = if (steps) 12 else 4,
                options = KeyboardOptions(keyboardType = if (steps) KeyboardType.Number else KeyboardType.Decimal))
        }
        if (steps) {
            JournalCard(Modifier.heightIn(min = 108.dp), color = JournalColors.infoSoft, padding = 20) {
                JournalText(stringResource(R.string.g3_step_fallback_title), 15, FontWeight.SemiBold, JournalColors.info)
                JournalText(stringResource(R.string.g3_step_fallback_body), color = JournalColors.secondary)
            }
        }
        }
    }
}

@Composable
internal fun JournalThreshold(
    initial: HealthMetric,
    thresholds: List<UserThreshold>,
    profileName: String?,
    accountId: String,
    back: () -> Unit,
    save: suspend (HealthMetric, Double?, Double?) -> Result<Unit>,
) {
    var metric by rememberSaveable { mutableStateOf(initial) }
    val saved = thresholds.firstOrNull { it.metric == metric }
    var lower by rememberSaveable(metric) { mutableStateOf(saved?.lower.inputText()) }
    var upper by rememberSaveable(metric) { mutableStateOf(saved?.upper.inputText()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val unit = stringResource(metric.unit)
    val exit = { if (!working) back() }
    BackHandler(onBack = exit)
    JournalPage(header = { JournalBack(exit, stringResource(R.string.g3_history_back), enabled = !working) }, footer = {
        JournalAction(stringResource(when {
            working -> R.string.g3_saving
            error != null && error != R.string.g3_threshold_invalid -> R.string.g3_retry_save
            else -> R.string.g3_threshold_save
        }), {
            val min = lower.trim().replace(',', '.').toDoubleOrNull()
            val max = upper.trim().replace(',', '.').toDoubleOrNull()
            if ((lower.isNotBlank() && min == null) || (upper.isNotBlank() && max == null) ||
                !UserThreshold(metric, min, max, 0, "").isValid
            ) {
                error = R.string.g3_threshold_invalid
            } else {
                working = true
                error = null
                scope.launch {
                    save(metric, min, max).onSuccess { submitted = true }.onFailure { error = g3LiveError(it) }
                    working = false
                }
            }
        }, enabled = !working && error != R.string.g3_threshold_invalid)
    }, gap = 6, darkGlow = true) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            JournalHeading(stringResource(R.string.g3_user_threshold), stringResource(R.string.g3_threshold_detail),
                gap = 12, descriptionLine = 20)
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalText(stringResource(R.string.g3_threshold_metric), 15, FontWeight.SemiBold, JournalColors.secondary, line = 20)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                                Surface({ menu = true }, enabled = !working,
                                    modifier = Modifier.heightIn(min = 40.dp), shape = androidx.compose.foundation.shape.CircleShape,
                                    color = JournalColors.tealSoft,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, JournalColors.tealSoft),
                                ) {
                                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                                        val label = when (metric) {
                                            HealthMetric.BloodPressureSystolic -> R.string.g3_threshold_systolic_full
                                            HealthMetric.BloodPressureDiastolic -> R.string.g3_threshold_diastolic_full
                                            else -> metric.label
                                        }
                                        JournalText(stringResource(label), 15, FontWeight.SemiBold, JournalColors.teal, line = 20)
                                    }
                                }
                            }
                            DropdownMenu(menu, { menu = false }) {
                                HealthMetric.entries.forEach { choice ->
                                    DropdownMenuItem({ Text(stringResource(choice.label)) }, {
                                        metric = choice
                                        error = null
                                        submitted = false
                                        menu = false
                                    })
                                }
                            }
                        }
                        Surface(shape = androidx.compose.foundation.shape.CircleShape, color = JournalColors.muted,
                            modifier = Modifier.defaultMinSize(minWidth = 81.dp, minHeight = 40.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                JournalText(unit, 14, FontWeight.SemiBold, JournalColors.secondary, line = 20)
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalText(stringResource(R.string.g3_threshold_bounds), 13, color = JournalColors.secondary, line = 18)
                    val invalid = error == R.string.g3_threshold_invalid
                    val placeholder = stringResource(R.string.g3_threshold_blank)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val options = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        JournalField(stringResource(R.string.g3_threshold_lower), lower, { lower = it; error = null; submitted = false },
                            Modifier.weight(1f), suffix = unit.takeIf { lower.isNotBlank() }, isError = invalid, enabled = !working, options = options, pill = true, placeholder = placeholder)
                        JournalField(stringResource(R.string.g3_threshold_upper), upper, { upper = it; error = null; submitted = false },
                            Modifier.weight(1f), suffix = unit.takeIf { upper.isNotBlank() }, isError = invalid, enabled = !working, options = options, pill = true, placeholder = placeholder)
                    }
                    if (invalid) JournalText(stringResource(R.string.g3_threshold_invalid), 13, color = JournalColors.danger, line = 18)
                }
            }
            JournalCard(Modifier.heightIn(min = 187.dp), padding = 17, gap = 12, tinted = true) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    JournalText(stringResource(R.string.g3_threshold_stored), 15, FontWeight.SemiBold)
                    if (saved != null || submitted) JournalTag(stringResource(R.string.g3_threshold_applied), JournalColors.tealSoft, JournalColors.teal)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(R.string.g3_threshold_lower to saved?.lower, R.string.g3_threshold_upper to saved?.upper).forEach { (label, value) ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            JournalText(stringResource(label), 12, color = JournalColors.secondary, line = 16)
                            JournalText(value?.let { stringResource(R.string.g3_value_unit, G3Number(it), unit) }
                                ?: stringResource(R.string.g3_threshold_unset), if (value == null) 18 else 26, FontWeight.Bold, line = if (value == null) 22 else 30)
                        }
                    }
                }
                if (saved != null) {
                    androidx.compose.material3.HorizontalDivider(color = JournalColors.line)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        profileName?.takeIf { saved.setBy == accountId }?.let {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                JournalText(stringResource(R.string.g3_threshold_author), 13, color = JournalColors.secondary)
                                JournalText(it, 13, FontWeight.SemiBold)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            JournalText(stringResource(R.string.g3_threshold_since), 13, color = JournalColors.secondary)
                            JournalText(stringResource(R.string.g3_date_time, G3DateNumeric(saved.effectiveAt), G3Time(saved.effectiveAt)), 13, FontWeight.SemiBold)
                        }
                    }
                }
            }
            error?.takeUnless { it == R.string.g3_threshold_invalid }?.let { JournalNotice(stringResource(it), error = true) }
        }
    }
}
