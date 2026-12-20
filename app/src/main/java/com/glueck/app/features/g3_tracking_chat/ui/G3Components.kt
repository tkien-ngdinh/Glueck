package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.glueck.app.features.g3_tracking_chat.data.JournalMarker
import com.glueck.app.features.g3_tracking_chat.data.JournalMarkerKind
import kotlin.math.abs

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCircleIconButton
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
internal fun G3DashboardHeader(
    title: String,
    onBack: () -> Unit,
    actionLabel: String,
    actionIcon: ImageVector,
    onAction: () -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlueckCircleIconButton(
            iconRes = R.drawable.ic_chevron_left,
            contentDescription = stringResource(R.string.nav_back),
            sizeDp = 48.dp,
            bordered = false,
            onClick = onBack,
        )
        Text(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.42).sp,
            ),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Surface(
            onClick = onAction,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(48.dp).semantics { role = Role.Button },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = actionIcon,
                    contentDescription = actionLabel,
                    tint = if (isDark) Color(0xFFD4D4D8) else Color(0xFF344054),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
internal fun G3StatusPillBadge(text: String) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val borderColor = if (isDark) Color(0xFF49C8C3) else Color(0xFFCAF0E9)
    val contentColor = if (isDark) Color(0xFF8BE2E3) else Color(0xFF005556)
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.height(32.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_shield_outline),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = text,
                color = contentColor,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.61).sp,
                ),
            )
        }
    }
}

@Composable
internal fun G3BrandCard(
    @DrawableRes middleIconRes: Int,
    primaryValue: String,
    badge: String,
    firstLabel: String,
    firstValue: String,
    secondLabel: String,
    secondValue: String,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val cardShape = RoundedCornerShape(26.dp)
    Box(Modifier.fillMaxWidth().height(222.dp)) {
        // Back stacked teal card centered (336x200 in 380dp slot = 22dp horizontal inset)
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 22.dp)
                .fillMaxWidth()
                .height(200.dp)
                .alpha(0.92f)
                .clip(cardShape)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val base = Brush.horizontalGradient(
                        0.0f to Color(0xFF005B5D),
                        0.55f to Color(0xFF008C8B),
                        0.82f to Color(0xFF8CD5C6),
                        1.0f to Color(0xFFEBD9A6),
                    )
                    val topMintGlow = Brush.radialGradient(
                        0.0f to Color(0x99B4EFE3),
                        0.65f to Color.Transparent,
                        center = Offset(w * 0.72f, h * 0.0f),
                        radius = w * 0.48f,
                    )
                    val warmRightGlow = Brush.radialGradient(
                        0.0f to Color(0xCCFDDCAB),
                        0.6f to Color.Transparent,
                        center = Offset(w * 0.96f, h * 0.12f),
                        radius = w * 0.42f,
                    )
                    onDrawBehind {
                        drawRect(base)
                        drawRect(topMintGlow)
                        drawRect(warmRightGlow)
                    }
                }
                .border(1.dp, Color.White.copy(alpha = 0.14f), cardShape),
        )

        // Front dark Glueck card (380x206, top offset 16dp)
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(206.dp)
                .clip(cardShape)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val base = Brush.linearGradient(
                        0.0f to Color(0xFF0A0F1D),
                        0.60f to Color(0xFF0D1726),
                        1.0f to Color(0xFF08373C),
                        start = Offset(0f, 0f),
                        end = Offset(w, h),
                    )
                    val warmBottomGlow = Brush.radialGradient(
                        0.0f to Color(0x40FDDCAB),
                        0.65f to Color.Transparent,
                        center = Offset(w * 0.62f, h * 0.98f),
                        radius = w * 0.60f,
                    )
                    val rightTeal = Brush.radialGradient(
                        0.0f to Color(0x75008C8B),
                        0.65f to Color.Transparent,
                        center = Offset(w * 0.94f, h * 0.08f),
                        radius = w * 0.65f,
                    )
                    val leftTeal = Brush.radialGradient(
                        0.0f to Color(0x88078A89),
                        0.65f to Color.Transparent,
                        center = Offset(w * 0.06f, h * 0.94f),
                        radius = w * 0.56f,
                    )
                    val sheen = Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.5f to Color.White.copy(alpha = 0.06f),
                        1.0f to Color.Transparent,
                        startX = w * 0.18f,
                        endX = w * 0.55f,
                    )
                    onDrawBehind {
                        drawRect(base)
                        drawRect(warmBottomGlow)
                        drawRect(rightTeal)
                        drawRect(leftTeal)
                        drawRect(sheen)
                    }
                }
                .border(1.dp, Color.White.copy(alpha = 0.14f), cardShape),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                repeat(15) { index ->
                    val y = -6.dp.toPx() + index * 16.dp.toPx()
                    val wave = Path().apply {
                        moveTo(-size.width * .06f, y)
                        cubicTo(
                            size.width * .18f, y - 16.dp.toPx(),
                            size.width * .34f, y + 18.dp.toPx(),
                            size.width * .56f, y + 2.dp.toPx(),
                        )
                        cubicTo(
                            size.width * .76f, y - 14.dp.toPx(),
                            size.width * .88f, y + 14.dp.toPx(),
                            size.width * 1.12f, y - 6.dp.toPx(),
                        )
                    }
                    drawPath(wave, Color.White.copy(alpha = 0.07f), style = Stroke(1.2.dp.toPx()))
                }
            }
            Column(
                Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_tracking),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = "Glueck",
                        modifier = Modifier.padding(start = 8.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.25).sp,
                        ),
                    )
                    Spacer(Modifier.weight(1f))
                    Canvas(Modifier.size(22.dp)) {
                        val arcColor = Color.White.copy(alpha = 0.85f)
                        val stroke = 1.8.dp.toPx()
                        listOf(0.45f, 0.72f, 1.0f).forEach { factor ->
                            val r = size.minDimension * 0.42f * factor
                            drawArc(
                                color = arcColor,
                                startAngle = -38f,
                                sweepAngle = 76f,
                                useCenter = false,
                                topLeft = Offset(size.width * 0.35f - r, size.height * 0.5f - r),
                                size = Size(r * 2f, r * 2f),
                                style = Stroke(stroke, cap = StrokeCap.Round),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(middleIconRes),
                        contentDescription = null,
                        tint = Color(0xFFB4EFE3),
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = primaryValue,
                        modifier = Modifier.padding(start = 14.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.14.sp,
                        ),
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = firstLabel,
                            color = Color.White.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, letterSpacing = (-0.58).sp),
                        )
                        Text(
                            text = firstValue,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.63).sp),
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = secondLabel,
                            color = Color.White.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, letterSpacing = (-0.56).sp),
                        )
                        Text(
                            text = secondValue,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.32).sp),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 61.5.dp)
                            .height(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (isDark) 0.08f else 0.14f))
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(
                            text = badge,
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.64).sp,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun G3QuickActionsCard(content: @Composable RowScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().heightIn(min = 108.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
            content = content,
        )
    }
}

@Composable
internal fun RowScope.G3QuickAction(
    label: String,
    icon: ImageVector,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val tileBg = when {
        primary && isDark -> Color(0xFF006B6D)
        primary -> Color(0xFF101828)
        isDark -> Color(0xFF078A89).copy(alpha = 0.16f)
        else -> Color(0xFFEAF8F5)
    }
    val iconTint = when {
        primary -> Color.White
        isDark -> Color(0xFF8BE2E3)
        else -> Color(0xFF005556)
    }
    val labelColor = if (isDark) Color(0xFFD4D4D8) else Color(0xFF344054)
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(52.dp).semantics { role = Role.Button },
            shape = RoundedCornerShape(16.dp),
            color = tileBg,
            contentColor = iconTint,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, label, modifier = Modifier.size(20.dp))
            }
        }
        Text(
            text = label,
            color = labelColor,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.55).sp,
            ),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
internal fun G3BarsCard(
    title: String,
    value: String,
    bars: List<Double>,
    labels: List<String>,
    selectedIndex: Int,
    footnote: String,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val muted = if (isDark) Color(0xFF303033) else Color(0xFFE4E7EC)
    val selectedBrush = Brush.verticalGradient(listOf(Color(0xFF49C8C3), Color(0xFF006B6D)))
    val labelMuted = if (isDark) Color(0xFF8E8E95) else Color(0xFF5F6A7D)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.38).sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.27).sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(14.dp))
            Canvas(Modifier.fillMaxWidth().height(70.dp)) {
                if (bars.isNotEmpty()) {
                    val maxValue = bars.max().coerceAtLeast(1.0)
                    val gap = 8.dp.toPx()
                    val barWidth = (size.width - gap * (bars.size - 1)) / bars.size
                    val radius = CornerRadius(10.dp.toPx())
                    bars.forEachIndexed { index, bar ->
                        val h = (size.height * (bar / maxValue).toFloat()).coerceAtLeast(8.dp.toPx())
                        val topLeft = Offset(index * (barWidth + gap), size.height - h)
                        val barSize = Size(barWidth, h)
                        if (index == selectedIndex) {
                            drawRoundRect(
                                brush = selectedBrush,
                                topLeft = topLeft,
                                size = barSize,
                                cornerRadius = radius,
                            )
                        } else {
                            drawRoundRect(
                                color = muted,
                                topLeft = topLeft,
                                size = barSize,
                                cornerRadius = radius,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEachIndexed { index, label ->
                    Text(
                        text = label,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        color = if (index == selectedIndex) MaterialTheme.colorScheme.onSurface else labelMuted,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (index == selectedIndex) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.sp,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(17.dp))
            Text(
                text = footnote,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    letterSpacing = (-0.44).sp,
                ),
            )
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
internal fun G3DateNumeric(time: Long, compact: Boolean = false, utc: Boolean = false): String {
    val locale = LocalConfiguration.current.locales[0]
    val pattern = if (compact) "dd/MM" else "dd/MM/yyyy"
    return SimpleDateFormat(pattern, locale).apply {
        timeZone = if (utc) TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
    }.format(Date(time))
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
    markers: List<JournalMarker> = emptyList(),
    range: Pair<Long, Long>? = null,
    onMarker: (JournalMarker) -> Unit = {},
) {
    if (points.isEmpty() && markers.isEmpty()) return
    val ink = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val latest = MaterialTheme.colorScheme.surface
    val visitInk = MaterialTheme.colorScheme.tertiary
    val referencePoints = references.flatten()
    val values = points + referencePoints.map { it.second }
    val min = values.minOrNull() ?: 0.0
    val max = values.maxOrNull() ?: 0.0
    val domain = xValues + referencePoints.map { it.first } + markers.map { it.at }
    val startTime = range?.first ?: domain.min()
    val span = (range?.second ?: domain.max()) - startTime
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
            for (tick in if (points.isEmpty()) emptyList() else listOf(high, middle, low)) {
                Text(
                    G3Number(tick),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val chart = Modifier.weight(1f).height(120.dp)
        Canvas(if (markers.isEmpty()) chart else chart.pointerInput(markers, startTime, span, onMarker) {
            detectTapGestures { tap ->
                val inset = 8.dp.toPx()
                val width = (size.width - 2 * inset).coerceAtLeast(1f)
                val closest = markers.minByOrNull {
                    abs(tap.x - timelineX(it.at, startTime, span, inset, width))
                }
                if (closest != null && abs(tap.x - timelineX(closest.at, startTime, span, inset, width)) <= 24.dp.toPx()) {
                    onMarker(closest)
                }
            }
        }) {
            val inset = 8.dp.toPx()
            val usableHeight = size.height - inset * 2
            for (line in 0..2) {
                val y = inset + usableHeight * line / 2
                drawLine(grid, Offset(0f, y), Offset(size.width, y))
            }
            fun point(xValue: Long, value: Double): Offset {
                val x = timelineX(xValue, startTime, span, inset, size.width - 2 * inset)
                val y = inset + usableHeight * ((high - value) / (high - low)).toFloat()
                return Offset(x, y)
            }
            for (marker in markers) {
                val visit = marker.kind == JournalMarkerKind.VISIT
                val color = if (visit) visitInk else ink
                val x = timelineX(marker.at, startTime, span, inset, size.width - 2 * inset)
                val end = Offset(x, size.height - inset)
                drawLine(color.copy(alpha = 0.55f), Offset(x, inset), end, strokeWidth = 1.dp.toPx())
                if (visit) drawRect(color, Offset(x - 3.dp.toPx(), end.y - 3.dp.toPx()), androidx.compose.ui.geometry.Size(6.dp.toPx(), 6.dp.toPx()))
                else drawCircle(color, 3.dp.toPx(), end)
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
            coordinates.lastOrNull()?.let {
                drawCircle(ink, radius = 5.dp.toPx(), center = it)
                drawCircle(latest, radius = 2.dp.toPx(), center = it)
            }
        }
    }
}

private fun timelineX(time: Long, start: Long, span: Long, inset: Float, width: Float): Float =
    inset + width * if (span <= 0L) 0.5f else ((time - start).toDouble() / span).toFloat().coerceIn(0f, 1f)
