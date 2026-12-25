package com.glueck.app.features.g3_tracking_chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.GrowthMeasurement
import com.glueck.app.features.g3_tracking_chat.data.GrowthMetric
import com.glueck.app.features.g3_tracking_chat.data.LiveFamilyChat
import com.glueck.app.features.g3_tracking_chat.data.LiveTrackingRepository
import com.glueck.app.features.g3_tracking_chat.data.WhoGrowth
import com.glueck.app.features.g3_tracking_chat.data.g3LiveError
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Calendar
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
internal class G3LiveViewModel @Inject constructor(
    val tracking: LiveTrackingRepository,
    val chat: LiveFamilyChat,
    val profiles: ProfileRepository,
) : ViewModel()

@Composable
internal fun LiveJournalRoute(
    target: G3Target,
    back: () -> Unit,
    profileName: String?,
    vm: G3LiveViewModel = hiltViewModel(),
    evidenceId: String? = null,
) {
    androidx.compose.runtime.LaunchedEffect(target) { vm.tracking.retryThresholdPushes(target) }
    var reload by remember { mutableIntStateOf(0) }
    var showingHistory by rememberSaveable { mutableStateOf(false) }
    var showingSteps by rememberSaveable { mutableStateOf(false) }
    var showingSymptoms by rememberSaveable { mutableStateOf(false) }
    var historyMetric by rememberSaveable { mutableStateOf<HealthMetric?>(null) }
    var manualMetric by rememberSaveable { mutableStateOf<HealthMetric?>(null) }

    when {
        evidenceId != null -> {
            val snapshot by remember(target) { vm.tracking.journal(target) }
                .collectAsStateWithLifecycle(initialValue = UiState.Loading)
            val item = (snapshot as? UiState.Success)?.data?.records?.firstOrNull { it.id == evidenceId }
            val label = item?.let { stringResource(it.metric.label) } ?: stringResource(R.string.g3_goal_journal_source)
            JournalPage(header = { JournalBack(back, label) }) {
                when (val state = snapshot) {
                    is UiState.Error -> G3Note(stringResource(state.messageResId ?: R.string.g3_permission))
                    is UiState.Success -> if (item == null) G3Note(stringResource(R.string.g3_no_record))
                    else JournalCard(padding = 16) {
                        JournalText(stringResource(R.string.g3_value_unit, G3Number(item.value), stringResource(item.metric.unit)))
                        G3Note(G3DateNumeric(item.at))
                        G3Note(stringResource(if (item.manuallyAdded) R.string.g3_goal_manual_source else R.string.g3_goal_sensor_source))
                    }
                    else -> G3Note(stringResource(R.string.g3_loading))
                }
            }
        }
        showingSymptoms -> {
            val symptoms by remember(target) { vm.tracking.symptoms(target) }
                .collectAsStateWithLifecycle(initialValue = UiState.Loading)
            JournalSymptoms(
                state = symptoms,
                back = { showingSymptoms = false },
                save = { vm.tracking.recordSymptom(target, it) },
                nowEpochMillis = { vm.tracking.currentSymptomTimeMillis(target) },
            )
        }
        showingSteps -> JournalSteps(target, { showingSteps = false }, {
            showingSteps = false
            historyMetric = HealthMetric.Steps
            showingHistory = true
        })
        showingHistory -> {
            val source = remember(target, reload) { vm.tracking.journal(target) }
            val state by source.collectAsStateWithLifecycle(initialValue = UiState.Loading)
            LiveJournalHistory(target, state, { showingHistory = false }, { reload++ }, profileName, historyMetric)
        }
        manualMetric != null -> {
            val selected = requireNotNull(manualMetric)
            JournalManualReading(selected, { manualMetric = null },
                { manualMetric = null; historyMetric = selected; showingHistory = true },
                saveSleep = { start, end ->
                    vm.tracking.addJournal(target, selected, (end - start) / 3_600_000.0, end, start)
                },
            ) {
                vm.tracking.addJournal(target, selected, it)
            }
        }
        else -> HealthJournalEntryForm(
            back = back,
            onHistory = { historyMetric = null; showingHistory = true },
            onSteps = { showingSteps = true },
            profileName = profileName,
            onMeasure = { manualMetric = it },
            onSymptoms = { showingSymptoms = true },
        ) { systolic, diastolic, at ->
            vm.tracking.addBloodPressure(target, systolic, diastolic, at)
        }
    }
}

@Composable
internal fun LiveGrowthOverview(
    target: G3Target,
    back: () -> Unit,
    profileName: String,
    openMeasurements: () -> Unit,
    openDetails: Boolean,
    setDetails: (Boolean) -> Unit,
    vm: G3LiveViewModel = hiltViewModel(),
    careActions: @Composable () -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    val data by remember(target, reload) { vm.tracking.growth(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    var metric by rememberSaveable { mutableStateOf(GrowthMetric.WEIGHT) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    val growthSnapshot = (data as? UiState.Success)?.data
    val readings = growthSnapshot?.records.orEmpty().sortedWith(compareBy({ it.measuredDay }, { it.ageDays }))
    val latest = readings.lastOrNull()
    val title = stringResource(R.string.g3_growth_dashboard_title)
    if (history || openDetails) {
        val close = { history = false; setDetails(false) }
        BackHandler(onBack = close)
        JournalPage(header = { JournalBack(close, title) }) {
            JournalHeading(stringResource(if (history) R.string.g3_growth_history_action else R.string.g3_growth_details))
            if (growthSnapshot?.fromCache == true) GrowthCacheNotice()
            if (latest == null) {
                if (growthSnapshot?.fromCache != true) JournalNotice(stringResource(R.string.g3_no_record))
            } else if (history) {
                for (reading in readings.asReversed()) {
                    JournalCard {
                        JournalText(G3DateNumeric(reading.measuredDay * DAY_MILLIS, utc = true), 15, androidx.compose.ui.text.font.FontWeight.SemiBold)
                        JournalText(stringResource(R.string.g3_value_unit, G3Number(reading.value(metric)), stringResource(metric.unit)))
                    }
                }
            } else {
                JournalCard {
                    if (data is UiState.Success) GrowthChart(readings, latest, metric)
                }
            }
        }
        return
    }

    JournalPage(header = {
        JournalBack(back, title, centered = true, trailing = {
            SmallMaternalAction(Icons.Outlined.Settings, stringResource(R.string.g3_settings)) { settings = true }
        })
    }, gap = 12, darkGlow = true) {
        if (growthSnapshot?.fromCache == true) GrowthCacheNotice()
        if (latest != null) {
            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    JournalText(stringResource(if (metric == GrowthMetric.WEIGHT) R.string.g3_latest_growth else R.string.g3_height),
                        13, color = JournalColors.secondary, line = 16)
                    JournalText(stringResource(R.string.g3_value_unit, G3Number(latest.value(metric)), stringResource(metric.unit)),
                        36, androidx.compose.ui.text.font.FontWeight.Bold, line = 45)
                }
                JournalTag(stringResource(R.string.g3_recorded), JournalColors.tealSoft, JournalColors.teal)
            }
            G3BrandCard(
                middleIconRes = R.drawable.ic_nav_tracking,
                primaryValue = latest.ageDays?.let { stringResource(R.string.g3_child_age, (it / 30.4375).toInt()) } ?: title,
                badge = stringResource(R.string.g3_who_label),
                firstLabel = stringResource(R.string.g3_growth_profile_label),
                firstValue = profileName,
                secondLabel = stringResource(R.string.g3_growth_date),
                secondValue = G3DateNumeric(latest.measuredDay * DAY_MILLIS, utc = true),
            )
        }
        G3QuickActionsCard {
            G3QuickAction(stringResource(R.string.g3_growth_record_action), Icons.Outlined.Add, primary = true, onClick = openMeasurements)
            G3QuickAction(stringResource(R.string.g3_growth_details), Icons.Outlined.Info) { setDetails(true) }
            G3QuickAction(stringResource(R.string.g3_growth_history_action), Icons.Outlined.History) { history = true }
            G3QuickAction(stringResource(R.string.g3_growth_reference), Icons.AutoMirrored.Outlined.ShowChart) { setDetails(true) }
        }
        val state = data
        if (state is UiState.Success) {
            if (latest != null) {
                val currentMonth = journalDayCalendar(latest.measuredDay).monthKey()
                val months = (currentMonth - 6..currentMonth).toList()
                val byMonth = readings.associateBy { journalDayCalendar(it.measuredDay).monthKey() }
                G3BarsCard(
                    stringResource(R.string.g3_recent_growth),
                    stringResource(R.string.g3_value_unit, G3Number(latest.value(metric)), stringResource(metric.unit)),
                    months.map { byMonth[it]?.value(metric) ?: 0.0 },
                    months.map { stringResource(R.string.g3_chart_month, it % 12 + 1) },
                    months.lastIndex, stringResource(R.string.g3_growth_who_chart_note),
                )
            } else if (!state.data.fromCache) {
                JournalCard {
                    JournalText(stringResource(R.string.g3_recent_growth), 16, androidx.compose.ui.text.font.FontWeight.SemiBold)
                    JournalText(stringResource(R.string.g3_no_record), color = JournalColors.secondary)
                }
            }
        } else {
            LiveStatus(state) { reload++ }
        }
        careActions()
    }
    if (settings) AlertDialog(
        onDismissRequest = { settings = false },
        title = { Text(stringResource(R.string.g3_growth_reference)) },
        text = {
            Column {
                G3Choices(GrowthMetric.entries, { it == metric }, { stringResource(it.label) }, { metric = it; settings = false })
                JournalText(stringResource(R.string.g3_growth_who_chart_note), color = JournalColors.secondary)
            }
        },
        confirmButton = { TextButton({ settings = false }) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun GrowthCacheNotice() {
    JournalNotice(
        stringResource(R.string.g3_tracking_cache_title),
        stringResource(R.string.g3_tracking_cache_detail),
    )
}

private fun Calendar.monthKey(): Int = get(Calendar.YEAR) * 12 + get(Calendar.MONTH)

private val GrowthMetric.label: Int
    get() = if (this == GrowthMetric.WEIGHT) R.string.g3_weight else R.string.g3_height

private val GrowthMetric.unit: Int
    get() = if (this == GrowthMetric.WEIGHT) R.string.g3_unit_kg else R.string.g3_unit_cm

@Composable
internal fun GrowthChart(readings: List<GrowthMeasurement>, latest: GrowthMeasurement, metric: GrowthMetric, compact: Boolean = false) {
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
    if (!compact) Text(value, style = MaterialTheme.typography.headlineMedium)
    G3Plot(
        series.map { it.second }, series.map { it.first },
        stringResource(R.string.g3_plot_description, stringResource(metric.label), value), references,
    )
    if (!compact) latest.ageDays?.let { G3Note(stringResource(R.string.g3_child_age, (it / 30.4375).toInt())) }
    if (!compact && references.any { it.isNotEmpty() }) {
        G3Note(stringResource(R.string.g3_who_legend, WhoGrowth.VERSION))
    }
    val rank = when {
        percentile == null -> stringResource(R.string.g3_who_unavailable)
        percentile < 0.1 -> stringResource(R.string.g3_who_percentile_below, G3Number(0.1))
        percentile > 99.9 -> stringResource(R.string.g3_who_percentile_above, G3Number(99.9))
        else -> stringResource(R.string.g3_who_percentile, G3Number(percentile))
    }
    if (!compact || percentile != null) G3Note(rank)
}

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
