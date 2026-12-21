package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import java.util.Calendar
import com.glueck.app.features.g3_tracking_chat.data.HealthReading
import com.glueck.app.features.g3_tracking_chat.data.JournalMarker
import com.glueck.app.features.g3_tracking_chat.data.JournalMarkerKind
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

@Composable
internal fun JournalTimeline(
    main: List<HealthReading>,
    secondary: List<HealthReading>,
    markers: List<JournalMarker>,
    range: Pair<Long, Long>,
    scale: Double,
    description: String,
    onMarker: (JournalMarker) -> Unit,
) {
    val teal = JournalColors.teal
    val secondaryInk = JournalColors.secondary
    val grid = JournalColors.line
    val markerColors = JournalMarkerKind.entries.associateWith { journalMarkerColors(it).second }
    val values = (main + secondary).map { it.value * scale }
    val hasReadings = values.isNotEmpty()
    val plotHeight = if (hasReadings) 124.dp else 8.dp
    val min = values.minOrNull() ?: 0.0
    val max = values.maxOrNull() ?: 1.0
    val spread = (max - min).coerceAtLeast(1.0)
    val step = when {
        spread > 60 -> 20.0
        spread > 25 -> 10.0
        spread > 7 -> 5.0
        spread > 2 -> 1.0
        else -> .5
    }
    val low = floor((min - spread * .1) / step) * step
    val high = (ceil((max + spread * .1) / step) * step).coerceAtLeast(low + step)
    val span = (range.second - range.first).coerceAtLeast(1)
    val labels = listOf(high, low + (high - low) * 2 / 3, low + (high - low) / 3, low)
    val day = Calendar.getInstance().apply { timeInMillis = range.first }
    val days = buildList {
        while (day.timeInMillis < range.second && size < 8) {
            add(day.timeInMillis)
            day.add(Calendar.DAY_OF_MONTH, 1)
        }
    }
    val dailyTicks = days.size in 2..7 && !GlueckTheme.isEasyMode
    val ticks = if (dailyTicks) days else listOf(range.first, range.first + span / 3, range.first + span * 2 / 3, range.second - 1)
    fun progress(at: Long): Float = ((at - range.first).toDouble() / span).toFloat().coerceIn(0f, 1f)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.semantics { contentDescription = description }) {
        Column(Modifier.width(90.dp)) {
            Column(Modifier.height(plotHeight), verticalArrangement = Arrangement.SpaceBetween) {
                if (hasReadings) labels.forEach { JournalText(G3Number(kotlin.math.round(it * 10) / 10), 11, color = JournalColors.secondary) }
            }
            Column(Modifier.height(52.dp), verticalArrangement = Arrangement.SpaceAround) {
                JournalText(stringResource(R.string.g3_history_med_lane), 12, color = JournalColors.secondary)
                JournalText(stringResource(R.string.g3_marker_visit), 12, color = JournalColors.secondary)
            }
        }
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(plotHeight + 52.dp).pointerInput(markers, range, plotHeight) {
                detectTapGestures { tap ->
                    val chartBottom = plotHeight.toPx()
                    if (tap.y >= chartBottom) {
                        val visit = tap.y >= (chartBottom + 26.dp.toPx())
                        markers.filter { (it.kind == JournalMarkerKind.VISIT) == visit }
                            .minByOrNull { abs(tap.x - progress(it.at) * size.width) }
                            ?.takeIf { abs(tap.x - progress(it.at) * size.width) < 24.dp.toPx() }
                            ?.let(onMarker)
                    }
                }
            }) {
                val chartTop = 8.dp.toPx()
                val chartBottom = (plotHeight - 6.dp).toPx()
                if (hasReadings) for (line in 0..3) {
                    val y = chartTop + (chartBottom - chartTop) * line / 3
                    drawLine(grid, Offset(0f, y), Offset(this.size.width, y))
                }
                if (hasReadings) {
                    ticks.forEach { at ->
                        val x = progress(at) * this.size.width
                        drawLine(grid, Offset(x, chartTop), Offset(x, this.size.height))
                    }
                }
                val midMedicine = (plotHeight + 13.dp).toPx()
                val midVisit = (plotHeight + 39.dp).toPx()
                drawLine(grid, Offset(0f, midMedicine), Offset(this.size.width, midMedicine))
                drawLine(grid, Offset(0f, midVisit), Offset(this.size.width, midVisit))
                markers.forEach { marker ->
                    val x = (progress(marker.at) * this.size.width).coerceIn(5.dp.toPx(), (this.size.width - 5.dp.toPx()).coerceAtLeast(5.dp.toPx()))
                    val y = if (marker.kind == JournalMarkerKind.VISIT) midVisit else midMedicine
                    val ink = markerColors.getValue(marker.kind)
                    if (hasReadings) drawLine(ink.copy(alpha = .35f), Offset(x, chartTop), Offset(x, y),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
                    if (marker.kind == JournalMarkerKind.VISIT) {
                        drawRoundRect(ink, Offset(x - 4.dp.toPx(), y - 4.dp.toPx()),
                            androidx.compose.ui.geometry.Size(8.dp.toPx(), 8.dp.toPx()),
                            androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                    } else drawCircle(ink, 4.dp.toPx(), Offset(x, y))
                }
                listOf(secondary to secondaryInk, main to teal).forEach { (readings, ink) ->
                    val points = readings.map { row ->
                        val x = (progress(row.at) * this.size.width).coerceIn(3.dp.toPx(), (this.size.width - 3.dp.toPx()).coerceAtLeast(3.dp.toPx()))
                        val y = chartBottom - ((row.value * scale - low) / (high - low)).toFloat() * (chartBottom - chartTop)
                        Offset(x, y)
                    }
                    points.zipWithNext().forEach { (from, to) -> drawLine(ink, from, to, 2.dp.toPx(), StrokeCap.Round) }
                    points.forEach { drawCircle(ink, 3.dp.toPx(), it) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                ticks.forEachIndexed { index, at ->
                    val label = if (dailyTicks && index != ticks.lastIndex) {
                        Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.DAY_OF_MONTH).toString()
                    } else G3DateNumeric(at, compact = true)
                    JournalText(label, 10, color = JournalColors.secondary, line = 16)
                }
            }
        }
    }
}
