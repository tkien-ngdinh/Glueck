package com.glueck.app.features.g3_tracking_chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.HealthReading
import com.glueck.app.features.g3_tracking_chat.data.GrowthMeasurement
import com.glueck.app.features.g3_tracking_chat.data.GrowthMetric
import com.glueck.app.features.g3_tracking_chat.data.GrowthSex
import com.glueck.app.features.g3_tracking_chat.data.LiveFamilyChat
import com.glueck.app.features.g3_tracking_chat.data.LiveTrackingRepository
import com.glueck.app.features.g3_tracking_chat.data.MeasurementPosition
import com.glueck.app.features.g3_tracking_chat.data.WhoGrowth
import com.glueck.app.features.g3_tracking_chat.data.g3LiveError
import com.glueck.app.features.g3_tracking_chat.viewmodel.TrackingState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
internal class G3LiveViewModel @Inject constructor(
    val tracking: LiveTrackingRepository,
    val chat: LiveFamilyChat,
) : ViewModel()

@Composable
internal fun LiveJournalRoute(target: G3Target, back: () -> Unit, vm: G3LiveViewModel = hiltViewModel()) {
    var reload by remember { mutableIntStateOf(0) }
    var showingHistory by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showingHistory) { showingHistory = false }
    val source = remember(target, reload) { vm.tracking.journal(target) }
    val readings by source.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val current = readings
    if (current is UiState.Success) {
        if (showingHistory) {
            LiveJournalHistory(target, current.data, back = { showingHistory = false })
        } else {
            HealthJournalEntryForm(
                back = back,
                onHistory = { showingHistory = true },
            ) { systolic, diastolic, at ->
                vm.tracking.addBloodPressure(target, systolic, diastolic, at).onSuccess { reload++ }
            }
        }
    } else {
        G3Page(stringResource(R.string.g3_journal), back) { LiveStatus(current) { reload++ } }
    }
}

@Composable
internal fun LiveGrowthOverview(
    target: G3Target,
    back: () -> Unit,
    vm: G3LiveViewModel = hiltViewModel(),
    actions: @Composable (record: () -> Unit) -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    val source = remember(target, reload) { vm.tracking.growth(target) }
    val state by source.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    var metric by rememberSaveable { mutableStateOf(GrowthMetric.WEIGHT) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val spaces = GlueckTheme.spacing
    Column(Modifier.fillMaxSize().glueckPageBackground(showBottomGlow = true).statusBarsPadding().padding(top = 11.dp)) {
        G3DashboardHeader(
            stringResource(R.string.g3_maternal_title), back, stringResource(R.string.g3_settings),
            Icons.Rounded.Settings, onAction = { settings = true },
        )
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = spaces.md),
            verticalArrangement = Arrangement.spacedBy(spaces.md),
        ) {
        val current = state
        if (current is UiState.Success) {
            val readings = current.data.sortedWith(compareBy({ it.measuredDay }, { it.ageDays }))
            val latest = readings.lastOrNull()
            if (latest != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        G3Note(stringResource(if (metric == GrowthMetric.WEIGHT) R.string.g3_latest_growth else R.string.g3_height))
                        Text(stringResource(R.string.g3_value_unit, G3Number(latest.value(metric)), stringResource(metric.unit)),
                            style = MaterialTheme.typography.displaySmall)
                    }
                    G3StatusPillBadge(stringResource(R.string.g3_recorded))
                }
                G3BrandCard(
                    middleIconRes = R.drawable.ic_nav_tracking,
                    primaryValue = latest.ageDays?.let { stringResource(R.string.g3_child_age, (it / 30.4375).toInt()) }
                        ?: stringResource(R.string.g3_growth_dashboard_title),
                    badge = stringResource(R.string.g3_who_label),
                    firstLabel = stringResource(R.string.g3_growth_dashboard_title),
                    firstValue = stringResource(metric.label),
                    secondLabel = stringResource(R.string.g3_growth_date),
                    secondValue = formatDay(latest.measuredDay),
                )
            }
            actions { editing = true }
            ActivityPanel(stringResource(R.string.g3_growth_measurements)) {
                if (latest != null) {
                    GrowthChart(readings, latest, metric)
                } else {
                    G3Empty(stringResource(R.string.g3_no_record))
                }
            }
            if (readings.isNotEmpty()) ActivityPanel(stringResource(R.string.g3_entries)) {
                val unit = stringResource(metric.unit)
                for (reading in readings.asReversed()) {
                    G3Note(stringResource(
                        R.string.g3_growth_history_entry,
                        formatDay(reading.measuredDay), G3Number(reading.value(metric)), unit,
                    ))
                }
            }
        } else {
            actions { }
            LiveStatus(current) { reload++ }
        }
        }
    }

    if (settings) AlertDialog(
        onDismissRequest = { settings = false },
        title = { Text(stringResource(R.string.g3_growth_measurements)) },
        text = { G3Choices(GrowthMetric.entries, { it == metric }, { stringResource(it.label) }, { metric = it; settings = false }) },
        confirmButton = { TextButton({ settings = false }) { Text(stringResource(R.string.action_close)) } },
    )
    val dialogState = state
    if (editing && dialogState is UiState.Success) {
        val last = dialogState.data.lastOrNull()
        GrowthEntryDialog(last, { editing = false }) { reading ->
            vm.tracking.addGrowth(target, reading)
        }
    }
}

private val GrowthMetric.label: Int
    get() = if (this == GrowthMetric.WEIGHT) R.string.g3_weight else R.string.g3_height

private val GrowthMetric.unit: Int
    get() = if (this == GrowthMetric.WEIGHT) R.string.g3_unit_kg else R.string.g3_unit_cm

@Composable
private fun GrowthChart(readings: List<GrowthMeasurement>, latest: GrowthMeasurement, metric: GrowthMetric) {
    val unit = stringResource(metric.unit)
    val value = stringResource(R.string.g3_value_unit, G3Number(latest.value(metric)), unit)
    val percentile = WhoGrowth.percentile(latest, metric)
    val series = remember(readings, latest.sex, metric) {
        readings.filter { it.sex == latest.sex }.mapNotNull { reading ->
            val age = reading.ageDays ?: return@mapNotNull null
            val valueAtAge = reading.comparableValue(metric) ?: return@mapNotNull null
            age to valueAtAge
        }.sortedBy { it.first }
    }
    val references = remember(series, latest.sex, metric) {
        val sex = latest.sex ?: return@remember emptyList()
        if (series.isEmpty()) return@remember emptyList()
        val start = (series.first().first - 30).coerceAtLeast(0)
        val end = (series.last().first + 30).coerceAtMost(WhoGrowth.MAX_AGE_DAYS.toLong())
        val dates = if (start <= end) ((start..end step 15).toList() + end).distinct() else emptyList()
        listOf(-1.8807936, 0.0, 1.8807936).map { z ->
            dates.mapNotNull { day -> WhoGrowth.reference(sex, metric, day, z)?.let { day to it } }
        }
    }
    Text(value, style = MaterialTheme.typography.headlineMedium)
    G3Plot(
        series.map { it.second }, series.map { it.first },
        stringResource(R.string.g3_plot_description, stringResource(metric.label), value), references,
    )
    latest.ageDays?.let { G3Note(stringResource(R.string.g3_child_age, (it / 30.4375).toInt())) }
    if (references.any { it.isNotEmpty() }) {
        G3Note(stringResource(R.string.g3_who_legend, WhoGrowth.VERSION))
    }
    val rank = when {
        percentile == null -> stringResource(R.string.g3_who_unavailable)
        percentile < 0.1 -> stringResource(R.string.g3_who_percentile_below, G3Number(0.1))
        percentile > 99.9 -> stringResource(R.string.g3_who_percentile_above, G3Number(99.9))
        else -> stringResource(R.string.g3_who_percentile, G3Number(percentile))
    }
    G3Note(rank)
}

@Composable
internal fun GrowthEntryDialog(
    last: GrowthMeasurement?,
    dismiss: () -> Unit,
    editing: GrowthMeasurement? = null,
    save: suspend (GrowthMeasurement) -> Result<Unit>,
) {
    var birth by rememberSaveable { mutableStateOf(last?.birthDay?.let(::formatDay).orEmpty()) }
    var measured by rememberSaveable {
        mutableStateOf(editing?.measuredDay?.let(::formatDay) ?: SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()))
    }
    var sex by rememberSaveable { mutableStateOf(last?.sex) }
    var position by rememberSaveable { mutableStateOf(editing?.position) }
    var weight by rememberSaveable { mutableStateOf(editing?.weightKg.inputText()) }
    var height by rememberSaveable { mutableStateOf(editing?.lengthOrHeightCm.inputText()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val today = parseDay(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()))!!
    val measurement = growthInput(birth, measured, sex, position, weight, height)?.takeIf { it.measuredDay <= today }
    val scope = rememberCoroutineScope()
    val spacing = GlueckTheme.spacing
    AlertDialog(
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text(stringResource(R.string.g3_add_reading)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                item { GlueckTextField(birth, { birth = it.take(10) }, stringResource(R.string.g3_growth_birth_date)) }
                item { GlueckTextField(measured, { measured = it.take(10) }, stringResource(R.string.g3_growth_measurement_date)) }
                item {
                    G3Choices(GrowthSex.entries, { it == sex }, {
                        stringResource(if (it == GrowthSex.BOYS) R.string.g3_growth_boy else R.string.g3_growth_girl)
                    }, { sex = if (it == sex) null else it })
                }
                item {
                    GlueckTextField(weight, { weight = it }, stringResource(R.string.g3_weight),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                item {
                    GlueckTextField(height, { height = it }, stringResource(R.string.g3_growth_length_or_height),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
                item {
                    G3Choices(MeasurementPosition.entries, { it == position }, {
                        stringResource(if (it == MeasurementPosition.LYING) R.string.g3_growth_lying else R.string.g3_growth_standing)
                    }, { position = if (it == position) null else it })
                }
                error?.let { id -> item { G3Note(stringResource(id)) } }
            }
        },
        confirmButton = {
            GlueckButton(stringResource(R.string.g3_save), {
                if (measurement == null) {
                    error = R.string.g3_invalid_reading
                } else if (!saving) {
                    saving = true
                    scope.launch {
                        save(measurement).onSuccess { dismiss() }.onFailure { error = g3LiveError(it) }
                        saving = false
                    }
                }
            }, enabled = !saving)
        },
        dismissButton = { TextButton(dismiss, enabled = !saving) { Text(stringResource(R.string.action_close)) } },
    )
}

private fun growthInput(
    birth: String, measured: String, sex: GrowthSex?, position: MeasurementPosition?, kg: String, cm: String,
): GrowthMeasurement? {
    val birthDay = if (birth.isBlank()) null else parseDay(birth) ?: return null
    return GrowthMeasurement(
        birthDay,
        parseDay(measured) ?: return null,
        sex,
        kg.replace(',', '.').toDoubleOrNull() ?: return null,
        cm.replace(',', '.').toDoubleOrNull() ?: return null,
        position,
    ).takeIf { it.isValid }
}

private fun isoDay() = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
    isLenient = false
    timeZone = TimeZone.getTimeZone("UTC")
}

private fun parseDay(value: String): Long? =
    if (!value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) null
    else runCatching { Math.floorDiv(isoDay().parse(value)!!.time, DAY_MILLIS) }.getOrNull()

private fun formatDay(epoch: Long) = isoDay().format(Date(epoch * DAY_MILLIS))

@Composable
internal fun LiveChatRoute(target: G3Target, back: () -> Unit, vm: G3LiveViewModel = hiltViewModel()) {
    var reload by remember { mutableIntStateOf(0) }
    val source = remember(target, reload) { vm.chat.messages(target) }
    val state by source.collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var clientMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val current = state
    val spacing = GlueckTheme.spacing

    Column(Modifier.fillMaxSize().imePadding()) {
        G3Header(stringResource(R.string.g3_chat), back)
        Column(Modifier.fillMaxSize().padding(spacing.screenPadding), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(stringResource(R.string.g3_family_channel), style = MaterialTheme.typography.titleMedium)
            if (current !is UiState.Success) {
                LiveStatus(current) { reload++ }
                return@Column
            }
            val messages = current.data
            LaunchedEffect(messages.lastOrNull()?.clientMessageId) {
                if (messages.isNotEmpty()) list.scrollToItem(messages.lastIndex)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list,
                verticalArrangement = Arrangement.spacedBy(spacing.sm, androidx.compose.ui.Alignment.Bottom)) {
                items(messages, key = { it.clientMessageId }) { TextMessage(it, showDemoContact = false) }
            }
            error?.let { G3Note(stringResource(it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GlueckTextField(text, {
                    if (!working && it.length <= 800 && text != it) {
                        text = it
                        clientMessageId = null
                        error = null
                    }
                }, stringResource(R.string.g3_message), modifier = Modifier.weight(1f))
                GlueckButton(stringResource(if (error != null) R.string.action_retry else R.string.g3_send), {
                    if (!working) {
                        val id = clientMessageId ?: UUID.randomUUID().toString()
                        clientMessageId = id
                        val draft = text
                        working = true
                        scope.launch {
                            vm.chat.send(target, id, draft)
                                .onSuccess { text = ""; clientMessageId = null; error = null }
                                .onFailure { error = g3LiveError(it) }
                            working = false
                        }
                    }
                }, enabled = text.isNotBlank() && !working)
            }
        }
    }
}

@Composable
internal fun LiveStatus(state: UiState<*>, retry: () -> Unit) {
    when (state) {
        UiState.Loading -> G3Note(stringResource(R.string.state_loading))
        is UiState.Error -> G3Empty(stringResource(state.messageResId ?: R.string.state_error_generic), retry)
        UiState.Empty -> G3Empty(stringResource(R.string.g3_no_record))
        is UiState.Success -> Unit
    }
}
