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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
                        .offset(x = (index * -7).dp)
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
internal fun G3DashboardHeader(title: String, actionLabel: String, actionIcon: ImageVector, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.size(40.dp))
        Text(title, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        IconButton(onAction, Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer)) {
            Icon(actionIcon, actionLabel, tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
internal fun G3BrandCard(
    icon: ImageVector,
    primaryValue: String,
    badge: String,
    firstLabel: String,
    firstValue: String,
    secondLabel: String,
    secondValue: String,
) {
    Box(Modifier.fillMaxWidth().height(184.dp)) {
        Box(
            Modifier.fillMaxWidth().height(176.dp).clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF006B6D), Color(0xFF91D7CA), Color(0xFFE9D9A7)))),
        )
        Box(
            Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp).height(160.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF171927), Color(0xFF090D1B), Color(0xFF083E42)))),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                repeat(7) { index ->
                    val y = size.height * .16f + index * 24.dp.toPx()
                    val wave = Path().apply {
                        moveTo(-size.width * .08f, y)
                        cubicTo(size.width * .18f, y - 22.dp.toPx(), size.width * .28f, y + 28.dp.toPx(), size.width * .52f, y + 2.dp.toPx())
                        cubicTo(size.width * .73f, y - 18.dp.toPx(), size.width * .83f, y + 20.dp.toPx(), size.width * 1.08f, y - 8.dp.toPx())
                    }
                    drawPath(wave, Color.White.copy(alpha = .055f), style = Stroke(1.dp.toPx()))
                }
            }
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = Color(0xFFB4F3E8), modifier = Modifier.size(22.dp))
                    Text("Glueck", Modifier.padding(start = 8.dp), color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("◔))", color = Color(0xFFB4F3E8), style = MaterialTheme.typography.titleSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = Color(0xFF9CEADD), modifier = Modifier.size(24.dp))
                    Text(primaryValue, Modifier.padding(start = 14.dp), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(badge, Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .15f)).padding(horizontal = 14.dp, vertical = 7.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(firstLabel, color = Color(0xFFB5BBC6), style = MaterialTheme.typography.bodySmall)
                        Text(firstValue, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(secondLabel, color = Color(0xFFB5BBC6), style = MaterialTheme.typography.bodySmall)
                        Text(secondValue, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun G3QuickAction(label: String, icon: ImageVector, selected: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(48.dp).semantics { role = Role.Button },
            shape = RoundedCornerShape(18.dp),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, label, modifier = Modifier.size(21.dp)) }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
internal fun G3BarsCard(title: String, value: String, bars: List<Double>, labels: List<String>, selectedIndex: Int, footnote: String) {
    val muted = MaterialTheme.colorScheme.surfaceVariant
    val active = MaterialTheme.colorScheme.primary
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                if (bars.isNotEmpty()) {
                    val maxValue = bars.max().coerceAtLeast(1.0)
                    val gap = 8.dp.toPx()
                    val barWidth = (size.width - gap * (bars.size - 1)) / bars.size
                    bars.forEachIndexed { index, bar ->
                        val h = (size.height * (bar / maxValue).toFloat()).coerceAtLeast(8.dp.toPx())
                        drawRoundRect(
                            color = if (index == selectedIndex) active else muted,
                            topLeft = Offset(index * (barWidth + gap), size.height - h),
                            size = androidx.compose.ui.geometry.Size(barWidth, h),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEachIndexed { index, label ->
                    Text(label, color = if (index == selectedIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, fontWeight = if (index == selectedIndex) FontWeight.Bold else FontWeight.Normal)
                }
            }
            Text(footnote, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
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
