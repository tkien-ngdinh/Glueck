package com.glueck.app.features.g3_tracking_chat.ui

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.IndeterminateCheckBox
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.*
import com.glueck.app.features.g3_tracking_chat.viewmodel.TrackingDetailsViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val MMHG_TO_KPA = 0.133322387415

@Composable
internal fun LiveJournalHistory(
    target: G3Target,
    readings: UiState<TrackingSnapshot<HealthReading>>,
    back: () -> Unit,
    retryReadings: () -> Unit,
    profileName: String?,
    initialMetric: HealthMetric? = null,
    vm: TrackingDetailsViewModel = hiltViewModel(),
) {
    var metric by rememberSaveable { mutableStateOf(initialMetric) }
    var days by rememberSaveable { mutableIntStateOf(7) }
    var start by rememberSaveable { mutableStateOf<Long?>(null) }
    var end by rememberSaveable { mutableStateOf<Long?>(null) }
    var kpa by rememberSaveable { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var editThreshold by rememberSaveable { mutableStateOf(false) }
    var pendingMarker by rememberSaveable { mutableStateOf<String?>(null) }
    val now = remember { System.currentTimeMillis() }
    val range = remember(days, start, end, now) {
        val customStart = start
        val customEnd = end
        if (customStart != null && customEnd != null) customStart to customEnd else calendarRange(now, days)
    }
    val selected = metric ?: HealthMetric.BloodPressureSystolic
    val bloodPressure = selected == HealthMetric.BloodPressureSystolic || selected == HealthMetric.BloodPressureDiastolic
    val thresholds by remember(target, reload) { vm.tracking.thresholds(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val medicine by remember(target, range, reload) { vm.sources.medicationMarkers(target, range.first, range.second) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val visits by remember(target, range, reload) { vm.sources.visitMarkers(target, range.first, range.second) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val snapshot = (readings as? UiState.Success)?.data
    val matching = snapshot?.records.orEmpty().filter { it.at >= range.first && it.at < range.second }.sortedBy { it.at }
    val visible = matching.filter { it.metric == selected }
    val diastolic = if (metric == null) matching.filter { it.metric == HealthMetric.BloodPressureDiastolic } else emptyList()
    val markers = (medicine.items() + visits.items()).sortedBy { it.at }
    val threshold = thresholds.items().firstOrNull { it.metric == selected }
    val unit = if (kpa && bloodPressure) "kPa" else stringResource(selected.unit)
    val scale = if (kpa && bloodPressure) MMHG_TO_KPA else 1.0

    BackHandler(!editThreshold, back)
    if (editThreshold) {
        JournalThreshold(selected, thresholds.items(), profileName, target.accountId, { editThreshold = false }) { choice, lower, upper ->
            vm.tracking.setThreshold(target, choice, lower, upper)
        }
        return
    }
    val title = stringResource(R.string.g3_history_title)
    val context = LocalContext.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val journal = stringResource(R.string.g3_journal)
    val detail = profileName?.let { "$journal - $it" } ?: journal
    val metricLabel = metric?.let { stringResource(it.label) } ?: stringResource(R.string.showcase_s07_metric_bp)
    val pillMetricLabel = if (metric == null) stringResource(R.string.g3_history_bp_filter) else metricLabel
    val chooseDates = {
        fun pick(initial: Long, minimum: Long?, select: (Long) -> Unit) {
            val calendar = Calendar.getInstance().apply { timeInMillis = initial }
            DatePickerDialog(context, { _, year, month, day ->
                calendar.clear()
                calendar.set(year, month, day)
                select(calendar.timeInMillis)
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).apply {
                minimum?.let { datePicker.minDate = it }
            }.show()
        }
        pick(range.first, null) { from ->
            pick(maxOf(from, range.second - 1), from) { until ->
                start = from
                end = Calendar.getInstance().apply { timeInMillis = until; add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
            }
        }
    }
    var openRange by remember { mutableStateOf(false) }
    val missingVisitAccess = (visits as? UiState.Error)?.messageResId == R.string.g3_permission
    JournalPage(
        header = { JournalBack(back, title, detail = detail) },
        gap = if (missingVisitAccess) 12 else 16,
        topAt = if (missingVisitAccess) 48 else 40,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            JournalFilter(pillMetricLabel, stringResource(R.string.g3_threshold_metric), R.string.g3_history_metric_hint,
                Modifier.weight(120f), primary = true, accessibleLabel = metricLabel) { dismiss ->
                HistoryChoice(stringResource(R.string.showcase_s07_metric_bp), metric == null) { metric = null; dismiss() }
                HealthMetric.entries.forEach { choice ->
                    HistoryChoice(stringResource(choice.label), metric == choice) { metric = choice; dismiss() }
                }
            }
            val rangeLabel = dateRangeLabel(range, locale)
            JournalFilter(rangeLabel, stringResource(R.string.g3_history_custom_range), R.string.g3_history_range_hint,
                Modifier.weight(122f), changed = start != null || days != 7, open = openRange, onOpenChange = { openRange = it }) { dismiss ->
                listOf(7, 14, 30).forEach { period ->
                    HistoryChoice(stringResource(R.string.g3_n_days, period), days == period && start == null) {
                        days = period
                        start = null
                        end = null
                        dismiss()
                    }
                }
                HistoryChoice(stringResource(R.string.g3_history_custom_range), start != null) { dismiss(); chooseDates() }
            }
            JournalFilter(unit, stringResource(R.string.g3_history_unit), R.string.g3_history_unit_hint, Modifier.weight(122f), changed = kpa && bloodPressure, enabled = bloodPressure) { dismiss ->
                listOf(stringResource(selected.unit), "kPa").forEachIndexed { index, option ->
                    HistoryChoice(option, option == unit) { kpa = index == 1; dismiss() }
                }
            }
        }

        if (missingVisitAccess) {
            HistoryStatus(R.string.g3_history_visit_denied, R.string.g3_history_visit_denied_detail,
                minHeight = 100, color = JournalColors.infoSoft, ink = JournalColors.info)
        }
        val fromCache = snapshot?.fromCache == true
        if (fromCache) JournalNotice(
            stringResource(R.string.g3_tracking_cache_title),
            stringResource(R.string.g3_tracking_cache_detail),
        )
        val isEmpty = !fromCache && readings is UiState.Success && visible.isEmpty() && diastolic.isEmpty() &&
            medicine is UiState.Success && (visits is UiState.Success || missingVisitAccess) && markers.isEmpty()
        when {
            fromCache && visible.isEmpty() && diastolic.isEmpty() && markers.isEmpty() -> Unit
            isEmpty -> HistoryStatus(
                R.string.g3_history_empty, R.string.g3_history_empty_detail,
                color = JournalColors.muted, action = R.string.g3_history_custom_range,
            ) { openRange = true }
            readings is UiState.Success -> {
                JournalCard(gap = 12, tinted = true) {
                    val latest = visible.lastOrNull()
                    if (latest != null) {
                        val bottom = diastolic.lastOrNull { it.at == latest.at }
                        val value = listOfNotNull(latest, bottom).map { G3Number(it.value * scale) }.joinToString("/")
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                JournalText(stringResource(R.string.g3_date_time, stringResource(R.string.g3_history_recent),
                                    G3DateNumeric(latest.at, compact = true)), 12, color = JournalColors.secondary, line = 16)
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    JournalText(value, 26, FontWeight.Bold, JournalColors.teal, line = 30)
                                    JournalText(unit, 13, color = JournalColors.secondary, line = 16)
                                }
                            }
                            if (metric == null) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    JournalSeriesLabel(stringResource(HealthMetric.BloodPressureSystolic.label), JournalColors.teal)
                                    JournalSeriesLabel(stringResource(HealthMetric.BloodPressureDiastolic.label), JournalColors.secondary)
                                }
                            }
                        }
                    } else JournalText(stringResource(R.string.g3_no_readings), 15, FontWeight.SemiBold)
                    if (latest != null || markers.isNotEmpty()) {
                        JournalTimeline(visible, diastolic, markers, range, scale, metricLabel) { pendingMarker = it.id }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            JournalMarkerKind.entries.filterNot { it == JournalMarkerKind.VISIT }.forEach { kind ->
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(kind.icon, null, Modifier.size(16.dp), tint = journalMarkerColors(kind).second)
                                    JournalText(stringResource(kind.label), 12, color = JournalColors.secondary)
                                }
                            }
                        }
                    }
                }
                threshold?.let { saved ->
                    visible.lastOrNull(saved::exceededBy)?.let {
                        JournalNotice(stringResource(R.string.g3_threshold_exceeded, G3Number(it.value * scale), unit, G3DateNumeric(it.at)),
                            error = true)
                    }
                }
            }
            readings == UiState.Loading -> JournalNotice(stringResource(R.string.state_loading))
            readings is UiState.Error -> HistoryStatus(
                R.string.g3_history_load_error, R.string.g3_history_load_error_detail,
                color = JournalColors.dangerSoft, ink = JournalColors.danger, action = R.string.action_retry,
            ) {
                retryReadings()
                reload++
            }
            else -> JournalNotice(stringResource(R.string.g3_no_readings))
        }

        val markerError = (medicine as? UiState.Error) ?: (visits as? UiState.Error)?.takeUnless { missingVisitAccess }
        if (markerError != null && readings !is UiState.Error) {
            val error = markerError.messageResId
            JournalNotice(stringResource(R.string.g3_journal_partial), error?.let { stringResource(it) }, error = true)
            if (error != R.string.g3_permission) JournalAction(stringResource(R.string.action_retry), { reload++ }, secondary = true)
        }
        if (!isEmpty && readings is UiState.Success) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    JournalText(stringResource(R.string.g3_history_markers), 16, FontWeight.SemiBold, line = 20)
                    JournalText(stringResource(R.string.g3_marker_count, markers.size), 12, color = JournalColors.teal, line = 16)
                }
                if (medicine == UiState.Loading || visits == UiState.Loading) {
                    JournalText(stringResource(R.string.state_loading), color = JournalColors.secondary)
                } else if (markers.isEmpty()) {
                    JournalCard { JournalText(stringResource(R.string.g3_no_record), color = JournalColors.secondary) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    markers.asReversed().forEach { marker ->
                        val (fill, ink) = journalMarkerColors(marker.kind)
                        Surface({ pendingMarker = marker.id }, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                            color = JournalColors.card, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(marker.kind.icon, null, Modifier.size(18.dp), tint = ink)
                                Column(Modifier.weight(1f)) {
                                    JournalText(marker.title, 14, FontWeight.SemiBold)
                                    JournalText(stringResource(R.string.g3_date_time, G3DateNumeric(marker.at, compact = true), G3Time(marker.at)),
                                        12, color = JournalColors.secondary)
                                }
                                JournalTag(stringResource(marker.visitStatus?.labelRes ?: marker.kind.label), fill, ink)
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = JournalColors.secondary)
                            }
                        }
                    }
                }
            }
        }
        if (thresholds is UiState.Success) {
            Surface({ editThreshold = true }, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                color = JournalColors.muted, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.heightIn(min = 62.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        JournalText(stringResource(R.string.g3_user_threshold), 15, FontWeight.SemiBold)
                        JournalText(threshold?.let { stringResource(R.string.g3_threshold_effective, G3DateNumeric(it.effectiveAt, compact = true)) }
                            ?: stringResource(R.string.g3_threshold_edit), 12, color = JournalColors.secondary)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = JournalColors.secondary)
                }
            }
        } else LiveStatus(thresholds) { reload++ }
    }
    markers.firstOrNull { it.id == pendingMarker }?.let { marker ->
        JournalMarkerDialog(marker) { pendingMarker = null }
    }
}

@Composable
private fun JournalSeriesLabel(label: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp, 3.dp).background(color, CircleShape))
        JournalText(label, 11, color = JournalColors.secondary, line = 14)
    }
}

@Composable
private fun JournalFilter(
    label: String,
    title: String,
    description: Int,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    changed: Boolean = false,
    enabled: Boolean = true,
    open: Boolean? = null,
    onOpenChange: ((Boolean) -> Unit)? = null,
    accessibleLabel: String = label,
    menu: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
    var localOpen by remember { mutableStateOf(false) }
    fun setOpen(value: Boolean) {
        onOpenChange?.invoke(value) ?: run { localOpen = value }
    }
    val color = when {
        primary -> JournalColors.brand
        changed -> JournalColors.tealSoft
        else -> JournalColors.card
    }
    val ink = when {
        primary -> Color.White
        changed -> JournalColors.teal
        else -> JournalColors.ink
    }
    Box(modifier) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            Surface({ setOpen(true) }, Modifier.fillMaxWidth().heightIn(min = 40.dp), enabled = enabled,
                shape = CircleShape, color = color, border = if (primary) null else BorderStroke(1.dp, JournalColors.line)) {
                Row(
                    Modifier.padding(horizontal = 7.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val labelModifier = if (accessibleLabel == label) Modifier
                        else Modifier.clearAndSetSemantics { contentDescription = accessibleLabel }
                    JournalText(label, 13, FontWeight.SemiBold, ink, labelModifier.weight(1f, fill = false),
                        line = 18, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (enabled) Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_chevron_down), null,
                        Modifier.size(12.dp), tint = ink)
                }
            }
        }
        if (open ?: localOpen) {
            HistoryDialog({ setOpen(false) }) {
                JournalText(title, 18, FontWeight.SemiBold)
                JournalText(stringResource(description), color = JournalColors.secondary)
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    menu { setOpen(false) }
                }
                HistoryChoice(stringResource(R.string.g1_cancel), false) { setOpen(false) }
            }
        }
    }
}

@Composable
private fun HistoryChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Surface(onClick, Modifier.fillMaxWidth().heightIn(min = 40.dp), shape = CircleShape,
            color = if (selected) JournalColors.tealSoft else JournalColors.card,
            border = BorderStroke(1.dp, if (selected) JournalColors.teal else JournalColors.line)) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), contentAlignment = Alignment.CenterStart) {
                JournalText(label, 14, FontWeight.Medium, if (selected) JournalColors.teal else JournalColors.ink)
            }
        }
    }
}

@Composable
private fun HistoryDialog(dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(dismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 26.dp), contentAlignment = Alignment.Center) {
            JournalCard(Modifier.widthIn(max = 360.dp), radius = 24, gap = 10, tinted = true, content = content)
        }
    }
}

@Composable
private fun HistoryStatus(
    title: Int,
    description: Int,
    minHeight: Int = 148,
    color: Color,
    ink: Color = JournalColors.ink,
    action: Int? = null,
    onClick: () -> Unit = {},
) {
    JournalCard(color = color, radius = 16, tinted = action == R.string.g3_history_custom_range) {
        Column(Modifier.heightIn(min = (minHeight - 32).dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            JournalText(stringResource(title), 15, FontWeight.SemiBold, ink, line = 20)
            JournalText(stringResource(description), 14, color = JournalColors.secondary, line = 20)
            if (action != null) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                    Button(onClick, Modifier.heightIn(min = 40.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (action == R.string.action_retry) JournalColors.brand else JournalColors.card,
                            contentColor = if (action == R.string.action_retry) Color.White else JournalColors.ink,
                        )) {
                        JournalText(stringResource(action), 13, FontWeight.SemiBold, LocalContentColor.current)
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalMarkerDialog(marker: JournalMarker, dismiss: () -> Unit) {
    val (source, description) = when (marker.kind) {
        JournalMarkerKind.MEDICATION_DUE -> "C04" to R.string.g3_marker_med_due_details
        JournalMarkerKind.MEDICATION_RECORDED -> "C04" to R.string.g3_marker_med_recorded_details
        JournalMarkerKind.MEDICATION_STOCK_POSTED -> "C04/C05" to R.string.g3_marker_med_posted_details
        JournalMarkerKind.VISIT -> "C06" to R.string.g3_marker_visit_details
    }
    val (fill, ink) = journalMarkerColors(marker.kind)
    HistoryDialog(dismiss) {
        JournalText(marker.title, 18, FontWeight.SemiBold, line = 24)
        JournalText(stringResource(R.string.g3_marker_details, source, G3DateNumeric(marker.at), G3Time(marker.at)),
            13, color = JournalColors.secondary)
        JournalTag(stringResource(marker.visitStatus?.labelRes ?: marker.kind.label), fill, ink)
        HorizontalDivider(color = JournalColors.line)
        JournalText(stringResource(description), color = JournalColors.secondary)
        HistoryChoice(stringResource(R.string.action_close), false, dismiss)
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

internal val JournalMarkerKind.label: Int get() = when (this) {
    JournalMarkerKind.MEDICATION_DUE -> R.string.g3_marker_due_short
    JournalMarkerKind.MEDICATION_RECORDED -> R.string.g3_marker_recorded_short
    JournalMarkerKind.MEDICATION_STOCK_POSTED -> R.string.g3_marker_posted_short
    JournalMarkerKind.VISIT -> R.string.g3_marker_visit
}

@Composable
internal fun journalMarkerColors(kind: JournalMarkerKind): Pair<Color, Color> = when (kind) {
    JournalMarkerKind.MEDICATION_DUE -> JournalColors.warningSoft to JournalColors.warning
    JournalMarkerKind.MEDICATION_RECORDED -> JournalColors.greenSoft to JournalColors.green
    JournalMarkerKind.MEDICATION_STOCK_POSTED -> JournalColors.tealSoft to JournalColors.teal
    JournalMarkerKind.VISIT -> JournalColors.muted to JournalColors.ink
}

internal fun Double?.inputText(): String = this?.toString()?.removeSuffix(".0").orEmpty()

internal val JournalMarkerKind.icon get() = when (this) {
    JournalMarkerKind.VISIT -> Icons.Outlined.Event
    JournalMarkerKind.MEDICATION_DUE -> Icons.Outlined.Circle
    JournalMarkerKind.MEDICATION_RECORDED -> Icons.Outlined.CheckCircle
    JournalMarkerKind.MEDICATION_STOCK_POSTED -> Icons.Outlined.IndeterminateCheckBox
}

private fun dateRangeLabel(range: Pair<Long, Long>, locale: Locale): String {
    val start = Date(range.first)
    val end = Date(range.second - 1)
    val month = SimpleDateFormat("MM/yyyy", locale)
    val numeric = SimpleDateFormat("dd/MM/yyyy", locale)
    return if (month.format(start) == month.format(end)) {
        SimpleDateFormat("dd", locale).format(start) + "–" + numeric.format(end)
    } else {
        numeric.format(start) + "–" + numeric.format(end)
    }
}
