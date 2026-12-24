package com.glueck.app.features.g2_medication.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.Charcoal750
import com.glueck.app.core.designsystem.Charcoal775
import com.glueck.app.core.designsystem.Charcoal800
import com.glueck.app.core.designsystem.Charcoal850
import com.glueck.app.core.designsystem.Cyan300
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.Emerald100
import com.glueck.app.core.designsystem.Emerald300
import com.glueck.app.core.designsystem.Emerald50
import com.glueck.app.core.designsystem.Emerald500
import com.glueck.app.core.designsystem.Emerald700
import com.glueck.app.core.designsystem.Navy800
import com.glueck.app.core.designsystem.Red200
import com.glueck.app.core.designsystem.Red25
import com.glueck.app.core.designsystem.Red350
import com.glueck.app.core.designsystem.Red400
import com.glueck.app.core.designsystem.Red500
import com.glueck.app.core.designsystem.Red750
import com.glueck.app.core.designsystem.Slate100
import com.glueck.app.core.designsystem.Slate200
import com.glueck.app.core.designsystem.Slate50
import com.glueck.app.core.designsystem.Slate700
import com.glueck.app.core.designsystem.Slate900
import com.glueck.app.core.designsystem.Slate950
import com.glueck.app.core.designsystem.Teal125
import com.glueck.app.core.designsystem.Teal175
import com.glueck.app.core.designsystem.Teal180
import com.glueck.app.core.designsystem.Teal200
import com.glueck.app.core.designsystem.Teal300
import com.glueck.app.core.designsystem.Teal50
import com.glueck.app.core.designsystem.Teal500
import com.glueck.app.core.designsystem.Teal75
import com.glueck.app.core.designsystem.Teal750
import com.glueck.app.core.designsystem.Teal975
import com.glueck.app.core.designsystem.Teal985
import com.glueck.app.core.designsystem.Zinc300
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.LocalGlueckEasyMode
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaRadial
import com.glueck.app.features.g1_profile_comms.ui.common.RoundButton
import com.glueck.app.features.g1_profile_comms.ui.common.figmaGradient
import com.glueck.app.features.g1_profile_comms.ui.common.figmaLabel
import com.glueck.app.features.g1_profile_comms.ui.common.figmaText
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import kotlin.math.roundToInt

/*
 * Shared pieces of the S03, S04, S05, S17 and S21 frames. Sizes, radii, colour stops and gradient
 * matrices are the layer values of those frames (412dp wide), on top of the G1 Figma kit.
 */

private val g2FrameScreens = listOf(ScreenId.S03, ScreenId.S04, ScreenId.S05, ScreenId.S17, ScreenId.S21)
private val g2BottomBarScreens = listOf(ScreenId.S04, ScreenId.S05, ScreenId.S21)

/** Routes drawn as full frames: they own the header, the system bar insets and the page glow. */
fun isG2FullScreenRoute(route: String?): Boolean = route != null && g2FrameScreens.any { GlueckScreen.byScreenId(it).routePattern == route }

/** The S03 and S17 frames have no bottom bar. */
fun isG2RouteWithBottomBar(route: String?): Boolean = route != null && g2BottomBarScreens.any { GlueckScreen.byScreenId(it).routePattern == route }

/** Space under the last card of a frame with the floating bar: 73 + 72 + 24. */
internal val G2BarClearance = 169.dp

/**
 * [figmaText] as these frames render it. Figma picks the optical size of Google Sans Flex, whose small
 * cuts run wider than the single cut bundled in the app; [optical] adds that width back. The line box is
 * exactly the 100% line of the frame, so stacked lines keep their distance.
 */
@Composable
internal fun frameText(size: Int, weight: FontWeight, tracking: Float = 0f): TextStyle {
    val optical = when {
        size <= 11 -> 0.6f
        size == 12 -> 0.55f
        size <= 14 -> 0.5f
        size == 15 -> 0.37f
        size == 16 -> 0.29f
        size == 17 -> 0.2f
        else -> 0f
    }
    return figmaText(size, weight, tracking + optical).copy(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
}

/**
 * Line box of a frame text. Android pads Vietnamese lines for stacked marks, by about a third of the line;
 * this reports the Figma box (100% line, baseline at 0.975em) so the rows below stay where the frame has
 * them. The marks still draw into the gap above, as they do in Figma.
 */
internal class FrameLine(private val style: TextStyle) : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        // Unbounded height: the natural line is taller than the frame box, and a bounded one would cut the descenders.
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val first = placeable[FirstBaseline]
        if (first == AlignmentLine.Unspecified) return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        val height = (placeable[LastBaseline] - first + style.lineHeight.roundToPx()).coerceAtLeast(constraints.minHeight)
        val top = (style.fontSize.toPx() * 0.975f).roundToInt() - first
        return layout(placeable.width, height) { placeable.place(0, top) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = boxed(measurable.minIntrinsicHeight(width))
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = boxed(measurable.maxIntrinsicHeight(width))

    private fun IntrinsicMeasureScope.boxed(natural: Int): Int = style.lineHeight.roundToPx().let { if (natural < it * 2) it else natural }
}

@Composable
internal fun FrameText(
    text: AnnotatedString, modifier: Modifier = Modifier, style: TextStyle, color: Color, textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true,
) = Text(text, modifier.then(FrameLine(style)), style = style, color = color, textAlign = textAlign, maxLines = maxLines, overflow = overflow, softWrap = softWrap)

@Composable
internal fun FrameText(
    text: String, modifier: Modifier = Modifier, style: TextStyle, color: Color, textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true,
) = Text(text, modifier.then(FrameLine(style)), style = style, color = color, textAlign = textAlign, maxLines = maxLines, overflow = overflow, softWrap = softWrap)

/** A frame height that may only grow in Easy mode, where touch targets are 56dp. */
@Composable
internal fun easyHeight(height: Dp): Dp = if (LocalGlueckEasyMode.current) maxOf(height, GlueckTheme.spacing.minTouchTarget) else height

// ───────────────────────────── gradients ─────────────────────────────

/** A Figma linear layer: [a], [b], [c] are the first row of its gradient transform. */
private fun Modifier.figmaLinear(a: Float, b: Float, c: Float, vararg stops: Pair<Float, Color>): Modifier = drawWithCache {
    val gx = a / size.width
    val gy = b / size.height
    val length = gx * gx + gy * gy
    val start = Offset(-c * gx / length, -c * gy / length)
    val brush = Brush.linearGradient(colorStops = stops, start = start, end = start + Offset(gx / length, gy / length))
    onDrawBehind { drawRect(brush) }
}

/** Mint tile behind the pill icon in S03. */
@Composable
internal fun Modifier.medsTile(): Modifier = if (isDarkTheme) {
    figmaLinear(0.9f, 0.15f, 0f, 0f to Teal975, 1f to Teal985)
} else {
    figmaLinear(0.9f, 0.15f, 0f, 0f to Teal75, 1f to Teal175)
}

internal val medsTileInk: Color
    @Composable get() = if (isDarkTheme) Teal180 else Teal750

/** Navy to aqua tile of the next dose (S04) and the next vaccination (S21). */
internal fun Modifier.nextTile(): Modifier =
    figmaLinear(0.342f, 0.9397f, -0.1409f, 0f to Navy800, 0.55f to Cyan700, 1f to Cyan300)

/** The S05 stock card: vertical teal, aqua and mint glows, navy corner. */
internal fun Modifier.stockMesh(): Modifier = figmaGradient(
    listOf(Cyan700, Teal500),
    FigmaRadial(arrayOf(0f to Teal300, 0.60f to Teal300.copy(alpha = 0f)), 0.5556f, 0.3889f, 0.625f, -0.125f),
    FigmaRadial(arrayOf(0f to Teal200, 0.60f to Teal200.copy(alpha = 0f)), 0.7143f, -0.2143f, 0.625f, 0.5f),
    FigmaRadial(arrayOf(0f to Slate950, 0.32f to Slate900, 0.66f to Slate900.copy(alpha = 0f)), 0.4167f, 0.5f, 0.5f, 0.5f),
)

// ───────────────────────────── cards, titles, pills ─────────────────────────────

/**
 * Reports the drawn [height] of a small control while its 48dp touch area keeps reaching past it, so a
 * 36dp pill does not push its neighbours away from the frame's positions.
 */
internal fun Modifier.frameHeight(height: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0))
    val reported = if (placeable.height == 48.dp.roundToPx()) height.roundToPx() else placeable.height
    layout(placeable.width, reported) { placeable.place(0, (reported - placeable.height) / 2) }
}

/** White 28dp card. The padding is exact, so callers keep the frame's own offsets. */
@Composable
internal fun FrameCard(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(0.dp), content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
internal fun FrameTitle(text: String, accent: Color = GlueckTheme.colors.sectionAccentOverview, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(12.dp, 24.dp).background(accent, RoundedCornerShape(4.dp)))
        FrameText(text, Modifier.semantics { heading() }, style = frameText(18, FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
    }
}

/** 36dp month or filter pill. */
@Composable
internal fun FramePill(text: String, minWidth: Dp, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val body: @Composable () -> Unit = {
        Row(
            Modifier.widthIn(min = minWidth).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            FrameText(text, style = frameText(13, FontWeight.Normal, -0.48f), color = figmaLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(R.drawable.ic_chevron_down), null, tint = figmaLabel, modifier = Modifier.size(14.dp))
        }
    }
    val border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder)
    val sized = modifier.frameHeight(36.dp).heightIn(min = easyHeight(36.dp))
    if (onClick != null) Surface(onClick, sized, shape = CircleShape, color = MaterialTheme.colorScheme.surface, border = border) { body() }
    else Surface(sized, shape = CircleShape, color = MaterialTheme.colorScheme.surface, border = border) { body() }
}

/** Filled pill action of a frame. [pinned] is the bottom action (teal in dark), otherwise it inverts like the one inside a card. */
@Composable
internal fun FrameCta(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp, textSize: Int, enabled: Boolean = true, pinned: Boolean = false) {
    val colors = GlueckTheme.colors
    val fill = if (!enabled) colors.cardBorder else if (pinned) colors.saveCtaSurface else colors.inverseCta
    val ink = if (!enabled) colors.textSecondary else if (pinned) colors.onSaveCta else colors.onInverseCta
    Surface(onClick, modifier.frameHeight(height).heightIn(min = easyHeight(height)), enabled = enabled, shape = CircleShape, color = fill) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            FrameText(text, style = frameText(textSize, FontWeight.SemiBold, -0.32f), color = ink, textAlign = TextAlign.Center)
        }
    }
}

/** Outlined action: the small "Chi tiết" pill and the full-width one under a list. */
@Composable
internal fun FrameOutlineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 48.dp, textSize: Int = 14, enabled: Boolean = true) {
    Surface(onClick, modifier.frameHeight(height).heightIn(min = easyHeight(height)), enabled = enabled, shape = CircleShape, color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder)) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            FrameText(text, style = frameText(textSize, FontWeight.SemiBold, if (textSize > 14) -0.32f else -0.48f), color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f), textAlign = TextAlign.Center)
        }
    }
}

/** Filter pill with its menu. */
@Composable
internal fun FrameMenu(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FramePill(labels[selected], 97.7.dp, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            labels.forEachIndexed { index, label -> DropdownMenuItem(text = { Text(label) }, onClick = { onSelect(index); open = false }) }
        }
    }
}

/** Two lines and the 40dp "Chi tiết" pill above the progress bar. */
@Composable
internal fun FrameProgressRow(title: String, subtitle: String, onDetails: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.2.dp)) {
            FrameText(title, style = frameText(15, FontWeight.SemiBold, -0.33f), color = MaterialTheme.colorScheme.onSurface)
            FrameText(subtitle, style = frameText(13, FontWeight.Normal, -0.33f), color = GlueckTheme.colors.textMuted)
        }
        FrameOutlineButton(stringResource(R.string.showcase_s04_details), onDetails, height = 40.dp)
    }
}

internal enum class FrameTone { TEAL, SUCCESS, WARNING, DANGER, NEUTRAL }

private class ToneColors(val fill: Color, val border: Color, val ink: Color)

@Composable
private fun FrameTone.colors(): ToneColors = if (isDarkTheme) when (this) {
    FrameTone.TEAL -> ToneColors(Teal500.copy(alpha = 0.16f), Teal300, Cyan300)
    FrameTone.SUCCESS -> ToneColors(Emerald500.copy(alpha = 0.16f), Emerald300.copy(alpha = 0.4f), Emerald300)
    FrameTone.WARNING -> warningTone()
    FrameTone.DANGER -> ToneColors(Red500.copy(alpha = 0.14f), Red400.copy(alpha = 0.45f), Red350)
    FrameTone.NEUTRAL -> ToneColors(Charcoal850, Charcoal750, Zinc300)
} else when (this) {
    FrameTone.TEAL -> ToneColors(Teal50, Teal200, Teal750)
    FrameTone.SUCCESS -> ToneColors(Emerald50, Emerald100, Emerald700)
    FrameTone.WARNING -> warningTone()
    FrameTone.DANGER -> ToneColors(Red25, Red200, Red750)
    FrameTone.NEUTRAL -> ToneColors(Slate50, Slate200, Slate700)
}

@Composable
private fun warningTone() = GlueckTheme.colors.run { ToneColors(warningContainer, warningContainer, onWarningContainer) }

@Composable
internal fun FrameBadge(
    text: String, tone: FrameTone, modifier: Modifier = Modifier, minWidth: Dp = 0.dp, height: Dp = 24.dp,
    radius: Dp = 8.dp, bordered: Boolean = true, start: Dp = 9.dp, end: Dp = 9.dp, textSize: Int = 12,
    weight: FontWeight = FontWeight.SemiBold, gap: Dp = 3.dp, iconSize: Dp = 11.dp, tracking: Float = -0.55f, @DrawableRes icon: Int? = null,
) {
    val colors = tone.colors()
    Surface(modifier, shape = RoundedCornerShape(radius), color = colors.fill, border = if (bordered) BorderStroke(1.dp, colors.border) else null) {
        Row(
            Modifier.widthIn(min = minWidth).heightIn(min = height).padding(start = start, end = end),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(painterResource(icon), null, tint = colors.ink, modifier = Modifier.size(iconSize))
                Spacer(Modifier.width(gap))
            }
            FrameText(text, style = frameText(textSize, weight, tracking), color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Three-way switch: 52dp track, 44dp thumb. */
@Composable
internal fun FrameTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val track = if (isDarkTheme) Charcoal775 else MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().background(track, CircleShape).padding(4.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { index, label ->
            val on = index == selected
            Box(
                Modifier.weight(1f).heightIn(min = easyHeight(44.dp)).clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                FrameText(label, style = frameText(15, if (on) FontWeight.SemiBold else FontWeight.Medium, -0.4f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = if (on) MaterialTheme.colorScheme.onSurface else figmaLabel)
            }
        }
    }
}

// ───────────────────────────── overview ─────────────────────────────

/** "↑ 20%" chip. [good] picks teal or red; the arrow follows [up]. */
internal class FrameTrend(val text: String, val up: Boolean, val good: Boolean = true)

internal class FrameStat(val label: String, val value: String, val trend: FrameTrend?, val note: String)

/** Grey box with the first figure on a white inner card. */
@Composable
internal fun FrameStats(first: FrameStat, second: FrameStat, valueSize: Int, top: Dp = 15.6.dp, gap: Dp = 5.dp, chipGap: Dp = 4.4.dp, height: Dp = 160.dp) {
    Surface(shape = RoundedCornerShape(24.dp), color = GlueckTheme.colors.raisedSurface) {
        Row(Modifier.fillMaxWidth().heightIn(min = height).height(IntrinsicSize.Min).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(first, second).forEachIndexed { index, stat ->
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .background(if (index == 0) MaterialTheme.colorScheme.surface else Color.Transparent, RoundedCornerShape(20.dp))
                        .padding(start = 14.dp, end = 8.dp, top = top, bottom = 10.dp),
                ) {
                    FrameText(stat.label, style = frameText(13, FontWeight.Normal, -0.55f), color = figmaLabel, maxLines = 2)
                    Spacer(Modifier.height(gap))
                    FrameText(stat.value, style = frameText(valueSize, FontWeight.Medium, if (valueSize < 34) -1.15f else 0f),
                        color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    Spacer(Modifier.height(chipGap))
                    if (stat.trend != null) {
                        FrameBadge(stat.trend.text, if (stat.trend.good) FrameTone.TEAL else FrameTone.DANGER, end = 8.dp, tracking = -0.3f,
                            icon = if (stat.trend.up) R.drawable.ic_trend_up else R.drawable.ic_trend_down)
                        Spacer(Modifier.height(8.2.dp))
                    }
                    FrameText(stat.note, style = frameText(12, FontWeight.Normal, -0.44f), color = GlueckTheme.colors.textMuted, maxLines = 2)
                }
            }
        }
    }
}

/** Three-part bar: done, coming, the rest. */
@Composable
internal fun FrameProgress(done: Int, coming: Int, rest: Int) {
    val dark = isDarkTheme
    val colors = listOf(
        if (dark) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
        Cyan300,
        if (dark) Teal500.copy(alpha = 0.22f) else Teal125,
    )
    val parts = listOf(done, coming, rest).zip(colors).filter { it.first > 0 }
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (parts.isEmpty()) Box(Modifier.weight(1f).fillMaxHeight().background(colors[2]))
        parts.forEach { (count, color) -> Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(color)) }
    }
}

// ───────────────────────────── list row ─────────────────────────────

/** 80dp row of S04 and S21: 60dp tile, two lines, value and badge on the right. */
@Composable
internal fun FrameRow(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    value: String,
    badge: String,
    tone: FrameTone,
    badgeWidth: Dp,
    upNext: Boolean,
    highlighted: Boolean,
    onClick: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(22.dp)
    val color = if (highlighted) GlueckTheme.colors.raisedSurface else Color.Transparent
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(60.dp).clip(RoundedCornerShape(18.dp))
                    .then(if (upNext) Modifier.nextTile() else Modifier.background(if (isDarkTheme) Charcoal800 else Slate100)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), null, modifier = Modifier.size(22.dp),
                    tint = if (upNext) Color.White else if (isDarkTheme) Teal75 else GlueckTheme.colors.textSecondary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.2.dp)) {
                FrameText(title, style = frameText(15, FontWeight.SemiBold, -0.41f), color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (LocalGlueckEasyMode.current) 2 else 1, overflow = TextOverflow.Ellipsis)
                FrameText(subtitle, style = frameText(13, FontWeight.Normal, -0.45f), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.7.dp)) {
                FrameText(value, style = frameText(15, FontWeight.SemiBold, -0.33f), color = MaterialTheme.colorScheme.onSurface)
                FrameBadge(badge, tone, minWidth = badgeWidth)
            }
        }
    }
    if (onClick != null) Surface(onClick, shape = shape, color = color, content = content) else Surface(shape = shape, color = color, content = content)
}

// ───────────────────────────── header ─────────────────────────────

/** Portrait with the 3dp ring in the page colour. */
@Composable
internal fun FramePortrait(@DrawableRes photo: Int, onClick: (() -> Unit)? = null) {
    val openSettings = com.glueck.app.core.ui.LocalOpenSettings.current
    val settingsDesc = stringResource(R.string.app_settings_title)
    val action = onClick ?: openSettings
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = settingsDesc, onClick = action)
            .semantics { contentDescription = settingsDesc },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.requiredSize(50.dp).background(if (isDarkTheme) MaterialTheme.colorScheme.background else Color.White, CircleShape))
        Image(painterResource(photo), null, Modifier.size(44.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    }
}

@Composable
internal fun FrameBell(showDot: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(44.dp)) {
        RoundButton(R.drawable.ic_bell, stringResource(R.string.g2_s04_notifications), onClick, size = 44.dp)
        if (showDot) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 10.dp).size(8.dp)
                .background(if (isDarkTheme) MaterialTheme.colorScheme.background else Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(4.dp).background(GlueckTheme.colors.dotIndicator, CircleShape))
            }
        }
    }
}
