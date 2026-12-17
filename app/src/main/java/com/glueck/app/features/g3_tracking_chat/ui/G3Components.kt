package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import java.text.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

@Composable
internal fun G3Page(
    title: String,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GlueckTheme.spacing
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(
            if (onBack != null) Modifier.statusBarsPadding() else Modifier,
        ),
    ) {
        G3Header(title, onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenPadding, vertical = spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
            content = content,
        )
    }
}

@Composable
internal fun G3Header(title: String, onBack: (() -> Unit)? = null) {
    val spacing = GlueckTheme.spacing
    Row(
        Modifier.fillMaxWidth().padding(
            start = if (onBack == null) spacing.screenPadding else spacing.xs,
            end = spacing.screenPadding,
            top = spacing.xs,
            bottom = spacing.xs,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        if (onBack != null) {
            IconButton(onBack, Modifier.sizeIn(minWidth = spacing.minTouchTarget, minHeight = spacing.minTouchTarget)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.nav_back))
            }
        }
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
    }
}

@Composable
internal fun G3FamilyHeader(actions: @Composable RowScope.() -> Unit = {}) {
    val spacing = GlueckTheme.spacing
    Row(
        Modifier.fillMaxWidth().padding(vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf(R.drawable.avatar_minh_anh, R.drawable.avatar_ha, R.drawable.avatar_me).forEachIndexed { index, avatar ->
                Image(
                    painter = painterResource(avatar),
                    contentDescription = null,
                    modifier = Modifier
                        .size(34.dp)
                        .offset(x = if (index == 0) 0.dp else (-7).dp)
                        .clip(CircleShape)
                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.g3_family_name), style = MaterialTheme.typography.titleSmall)
            G3Note(stringResource(R.string.g3_family_status))
        }
        actions()
    }
}

@Composable
internal fun G3Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val spacing = GlueckTheme.spacing
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun G3Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun G3Empty(text: String, onRetry: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
        G3Note(text)
        if (onRetry != null) {
            GlueckButton(stringResource(R.string.action_retry), onRetry, variant = GlueckButtonVariant.Secondary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> G3Choices(
    items: List<T>,
    selected: (T) -> Boolean,
    label: @Composable (T) -> String,
    onChoose: (T) -> Unit,
) {
    val spacing = GlueckTheme.spacing
    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        for (item in items) {
            FilterChip(
                selected = selected(item),
                onClick = { onChoose(item) },
                label = { Text(label(item)) },
                modifier = Modifier.height(spacing.minTouchTarget),
            )
        }
    }
}

@Composable
internal fun G3Date(time: Long, compact: Boolean = false): String {
    val locale = LocalConfiguration.current.locales[0]
    val format = if (compact) {
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMd")
        SimpleDateFormat(pattern, locale)
    } else {
        DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
    }
    return format.apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(time))
}

@Composable
internal fun G3Time(time: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT, LocalConfiguration.current.locales[0])
    .format(Date(time))

@Composable
internal fun G3Number(number: Number): String = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0])
    .apply { maximumFractionDigits = 1 }
    .format(number)

@Composable
internal fun G3Plot(
    points: List<Double>,
    xValues: List<Long>,
    description: String,
    references: List<List<Pair<Long, Double>>> = emptyList(),
) {
    if (points.isEmpty()) return
    val ink = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val latest = MaterialTheme.colorScheme.surface
    val referencePoints = references.flatten()
    val values = points + referencePoints.map { it.second }
    val min = values.min()
    val max = values.max()
    val domain = xValues + referencePoints.map { it.first }
    val pad = 0.15 * (max - min).coerceAtLeast(1.0)
    val low = (min - pad).coerceAtLeast(0.0)
    val high = max + pad
    val middle = (high + low) / 2
    val spacing = GlueckTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.height(120.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            for (tick in listOf(high, middle, low)) {
                Text(
                    G3Number(tick),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Canvas(Modifier.weight(1f).height(120.dp)) {
            val inset = 8.dp.toPx()
            val usableHeight = size.height - inset * 2
            for (line in 0..2) {
                val y = inset + usableHeight * line / 2
                drawLine(grid, Offset(0f, y), Offset(size.width, y))
            }
            val firstX = domain.min()
            val xSpan = domain.max() - firstX
            fun point(xValue: Long, value: Double): Offset {
                val progress = if (xSpan == 0L) 0.5f else (xValue - firstX).toFloat() / xSpan
                val x = inset + (size.width - 2 * inset) * progress
                val y = inset + usableHeight * ((high - value) / (high - low)).toFloat()
                return Offset(x, y)
            }
            references.forEach { reference ->
                reference.zipWithNext().forEach { (start, end) ->
                    drawLine(
                        grid, point(start.first, start.second), point(end.first, end.second),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())),
                    )
                }
            }
            val coordinates = points.mapIndexed { index, value -> point(xValues[index], value) }
            coordinates.zipWithNext().forEach { (start, end) ->
                drawLine(ink, start, end, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            }
            coordinates.forEach { point -> drawCircle(ink, radius = 3.dp.toPx(), center = point) }
            drawCircle(ink, radius = 5.dp.toPx(), center = coordinates.last())
            drawCircle(latest, radius = 2.dp.toPx(), center = coordinates.last())
        }
    }
}
