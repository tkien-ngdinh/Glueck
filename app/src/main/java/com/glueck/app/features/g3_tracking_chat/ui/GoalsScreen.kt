package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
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
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.FakeG3DataSource
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.GoalStatus
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.HealthReading
import com.glueck.app.features.g3_tracking_chat.data.LiveGoalsRepository
import com.glueck.app.features.g3_tracking_chat.data.LiveTrackingRepository
import com.glueck.app.features.g3_tracking_chat.data.SelfCareGoal
import com.glueck.app.features.g3_tracking_chat.data.effectiveGoal
import com.glueck.app.features.g3_tracking_chat.data.goalMetrics
import com.glueck.app.features.g3_tracking_chat.data.goalProgress
import com.glueck.app.features.g3_tracking_chat.data.localGoalDay
import com.glueck.app.features.g3_tracking_chat.data.validReading
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.TimeZone
import java.util.Calendar
import java.util.UUID
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
internal class GoalsScreenViewModel @Inject constructor(
    val fake: FakeG3DataSource,
    val goals: Provider<LiveGoalsRepository>,
    val tracking: Provider<LiveTrackingRepository>,
) : ViewModel() {
    val demoVersions = MutableStateFlow(fake.goalVersions.value.map {
        SelfCareGoal("demo-${it.effectiveWeek}", HealthMetric.Steps, it.target.toDouble(), it.effectiveWeek, GoalStatus.ACTIVE, 0)
    })
}

@Composable
internal fun GoalsRoute(
    back: () -> Unit,
    target: G3Target? = null,
    recordReading: () -> Unit = {},
    openEvidence: (String) -> Unit = {},
    vm: GoalsScreenViewModel = hiltViewModel(),
) {
    val zone = remember { TimeZone.getDefault() }
    val today = localGoalDay(System.currentTimeMillis(), zone)
    val thisWeek = today - Math.floorMod(today + 3, 7L)
    if (target == null) {
        val versions by vm.demoVersions.collectAsStateWithLifecycle()
        val readings by vm.fake.health.collectAsStateWithLifecycle()
        GoalDashboard(back, recordReading, openEvidence, today, vm.fake.thisWeek, versions, readings, zone) { id, metric, value, day, status ->
            vm.demoVersions.value += SelfCareGoal(id.toString(), metric, value, day, status, System.currentTimeMillis(), day == today)
            Result.success(Unit)
        }
        return
    }
    var reload by remember { mutableIntStateOf(0) }
    val goalState by remember(target, reload) { vm.goals.get().versions(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val journalState by remember(target, reload) { vm.tracking.get().journal(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val versions = (goalState as? UiState.Success)?.data
    val readings = (journalState as? UiState.Success)?.data?.records
    val failure = (goalState as? UiState.Error) ?: (journalState as? UiState.Error)
    if (versions == null || readings == null) {
        G3Page(stringResource(R.string.g3_goals), back) {
            G3Empty(stringResource(failure?.messageResId ?: R.string.g3_loading))
            if (failure != null) GlueckButton(stringResource(R.string.g3_refresh), { reload++ })
        }
    } else {
        GoalDashboard(back, recordReading, openEvidence, today, thisWeek, versions, readings, zone) { id, metric, value, day, status ->
            vm.goals.get().save(target, id, metric, value, day, status, zone)
        }
    }
}

@Composable
private fun GoalDashboard(
    back: () -> Unit,
    recordReading: () -> Unit,
    openEvidence: (String) -> Unit,
    today: Long,
    thisWeek: Long,
    versions: List<SelfCareGoal>,
    readings: List<HealthReading>,
    zone: TimeZone,
    save: suspend (UUID, HealthMetric, Double, Long, GoalStatus) -> Result<Unit>,
) {
    var metric by rememberSaveable { mutableStateOf(HealthMetric.Steps) }
    var shift by rememberSaveable { mutableIntStateOf(0) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val spacing = GlueckTheme.spacing
    val weekStart = thisWeek + shift * 7
    val days = remember(metric, weekStart, versions, readings, zone) {
        goalProgress(metric, weekStart, versions, readings, zone)
    }
    val current = effectiveGoal(versions.filter { it.metric == metric }, today)
    val weekGoal = days.lastOrNull { it.goal != null }?.goal
    val recorded = days.count { it.amount != null }
    val completed = days.count { day ->
        day.goal?.let { it.status == GoalStatus.ACTIVE && (day.amount ?: -1.0) >= it.dailyTarget } == true
    }
    val unit = stringResource(metric.unit)
    val weekLabel = G3DateNumeric(weekStart * DAY_MILLIS, compact = true, utc = true)
    val endLabel = G3DateNumeric((weekStart + 6) * DAY_MILLIS, compact = true, utc = true)
    val activeDays = days.count { it.goal?.status == GoalStatus.ACTIVE }
    val locale = LocalConfiguration.current.locales[0]
    val weekNumber = Calendar.getInstance(TimeZone.getTimeZone("UTC"), locale).apply {
        firstDayOfWeek = Calendar.MONDAY
        minimalDaysInFirstWeek = 4
        timeInMillis = weekStart * DAY_MILLIS
    }.get(Calendar.WEEK_OF_YEAR)
    val weekdayLabels = if (locale.language == "vi") listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")
        else listOf("M", "T", "W", "T", "F", "S", "S")
    Column(
        Modifier.fillMaxSize().glueckPageBackground(showBottomGlow = true).statusBarsPadding(),
    ) {
        G3DashboardHeader(
            title = stringResource(R.string.g3_goals), onBack = back,
            actionLabel = stringResource(R.string.g3_settings), actionIcon = Icons.Rounded.Settings,
            onAction = { editing = true },
        )
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.g3_weekly_progress), style = MaterialTheme.typography.labelLarge)
                    Text(
                        if (activeDays == 0 || recorded == 0) stringResource(R.string.g3_no_record) else "$completed/$activeDays",
                        style = MaterialTheme.typography.displaySmall,
                    )
                }
                G3StatusPillBadge(stringResource(weekGoal?.status.label()))
            }
            G3BrandCard(
                middleIconRes = R.drawable.ic_check, primaryValue = stringResource(R.string.g3_week_number, weekNumber),
                badge = stringResource(metric.label),
                firstLabel = stringResource(R.string.g3_goal_objective),
                firstValue = weekGoal?.let { stringResource(R.string.g3_value_unit, G3Number(it.dailyTarget), unit) }
                    ?: stringResource(R.string.g3_no_record),
                secondLabel = stringResource(R.string.g3_goal_end), secondValue = endLabel,
            )
            G3QuickActionsCard {
                G3QuickAction(stringResource(R.string.g3_record_progress), Icons.Outlined.Lock, primary = true, onClick = recordReading)
                G3QuickAction(stringResource(R.string.g3_growth_details), Icons.Outlined.Visibility) { details = !details }
                G3QuickAction(stringResource(R.string.g3_growth_history_action), Icons.AutoMirrored.Outlined.ReceiptLong) { history = !history }
                G3QuickAction(stringResource(R.string.g3_change_goal), Icons.Outlined.AccountBalance) { if (!saving) editing = true }
            }
            G3BarsCard(
                title = stringResource(R.string.g3_week_completion),
                value = stringResource(R.string.g3_days_count, recorded),
                bars = days.map { it.amount },
                labels = weekdayLabels,
                selectedIndex = days.indexOfFirst { it.day == today && it.amount != null },
                footnote = stringResource(R.string.g3_goal_version_note),
            )
            G3Choices(goalMetrics, { it == metric }, { stringResource(it.label) }) { metric = it }
            if (error) G3Note(stringResource(R.string.g3_save_failed))
            if (details) G3Section(stringResource(R.string.g3_goal_objective)) {
                G3Note("$weekLabel – $endLabel")
                G3Note(stringResource(R.string.g3_goal_summary, completed, recorded))
                if (weekGoal != null) G3Note(
                    stringResource(R.string.g3_goal_effective, G3DateNumeric(weekGoal.effectiveDay * DAY_MILLIS, utc = true)),
                )
            }
            if (history) G3Section(stringResource(R.string.g3_daily_progress)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { shift-- }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.g3_previous_week))
                    }
                    TextButton(onClick = { shift++ }, enabled = shift < 1, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.g3_next_week))
                    }
                }
                for (day in days) {
                    Text(G3DateNumeric(day.day * DAY_MILLIS, compact = true, utc = true))
                    if (day.evidence.isEmpty()) G3Note(stringResource(R.string.g3_no_record))
                    for (reading in day.evidence) {
                        val label = stringResource(R.string.g3_value_unit, G3Number(reading.value), unit) + " · " +
                            stringResource(if (reading.manuallyAdded) R.string.g3_goal_manual_source else R.string.g3_goal_sensor_source) +
                            " · " + G3DateNumeric(reading.at, compact = true)
                        val sourceId = reading.id
                        if (sourceId == null) G3Note(label)
                        else TextButton(onClick = { openEvidence(sourceId) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(label)
                        }
                    }
                }
            }
        }
    }
    if (editing) {
        var input by rememberSaveable(metric) { mutableStateOf("") }
        val value = input.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && validReading(metric, it) }
        val effectiveDay = if (current == null || current.status == GoalStatus.ENDED) today else thisWeek + 7
        var operationId by rememberSaveable(metric) { mutableStateOf(UUID.randomUUID().toString()) }
        var attemptedPayload by rememberSaveable(metric) { mutableStateOf<String?>(null) }
        fun submit(target: Double, day: Long, status: GoalStatus) {
            if (saving) return
            val payloadKey = "${metric.name}|$target|$day|${status.name}"
            val resolvedId = resolveAttemptOperationId(operationId, attemptedPayload, payloadKey)
            operationId = resolvedId
            attemptedPayload = payloadKey
            saving = true
            error = false
            scope.launch {
                try {
                    val outcome = save(UUID.fromString(resolvedId), metric, target, day, status)
                    if (outcome.exceptionOrNull() is com.glueck.app.core.contracts.ContractError.Conflict) {
                        operationId = UUID.randomUUID().toString()
                        attemptedPayload = null
                    }
                    editing = outcome.isFailure
                    error = outcome.isFailure
                    if (outcome.isSuccess && day > today) shift = 1
                } finally {
                    saving = false
                }
            }
        }
        AlertDialog(
            onDismissRequest = { if (!saving) editing = false },
            title = { Text(stringResource(R.string.g3_change_goal)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    if (effectiveDay > today) G3Note(
                        stringResource(R.string.g3_goal_preview_note, G3DateNumeric(effectiveDay * DAY_MILLIS, utc = true)),
                    )
                    if (current?.status == GoalStatus.PAUSED) {
                        G3Note(stringResource(R.string.g3_goal_paused_edit_note))
                    }
                    GlueckTextField(input, {
                        input = it
                        if (error) {
                            error = false
                            operationId = UUID.randomUUID().toString()
                            attemptedPayload = null
                        }
                    }, unit, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (error) G3Note(stringResource(R.string.g3_save_failed))
                    if (current != null && current.status != GoalStatus.ENDED) {
                        val next = if (current.status == GoalStatus.ACTIVE) GoalStatus.PAUSED else GoalStatus.ACTIVE
                        TextButton(onClick = { submit(current.dailyTarget, today, next) }, enabled = !saving) {
                            Text(stringResource(if (next == GoalStatus.PAUSED) R.string.g3_pause_goal else R.string.g3_resume_goal))
                        }
                        TextButton(onClick = { submit(current.dailyTarget, today, GoalStatus.ENDED) }, enabled = !saving) {
                            Text(stringResource(R.string.g3_end_goal))
                        }
                    }
                }
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_save), { value?.let { submit(it, effectiveDay, GoalStatus.ACTIVE) } },
                    enabled = value != null && !saving)
            },
            dismissButton = { TextButton(onClick = { editing = false }, enabled = !saving) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

internal fun resolveAttemptOperationId(
    currentId: String,
    previousPayloadKey: String?,
    nextPayloadKey: String,
    newId: () -> String = { UUID.randomUUID().toString() },
): String = if (previousPayloadKey == null || previousPayloadKey == nextPayloadKey) currentId else newId()

private fun GoalStatus?.label(): Int = when (this) {
    GoalStatus.ACTIVE -> R.string.g3_in_progress
    GoalStatus.PAUSED -> R.string.g3_goal_paused
    GoalStatus.ENDED -> R.string.g3_goal_ended
    null -> R.string.g3_no_record
}
