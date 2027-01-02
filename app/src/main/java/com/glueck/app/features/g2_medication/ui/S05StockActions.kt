package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.glueck.app.R
import com.glueck.app.core.designsystem.Charcoal800
import com.glueck.app.core.designsystem.Cyan600
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.Indigo100
import com.glueck.app.core.designsystem.Indigo25
import com.glueck.app.core.designsystem.Slate100
import com.glueck.app.core.designsystem.Slate550
import com.glueck.app.core.designsystem.Zinc550
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.RingBadge
import com.glueck.app.features.g1_profile_comms.ui.common.darkPageGlows
import com.glueck.app.features.g1_profile_comms.ui.common.figmaLabel
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import com.glueck.app.features.g1_profile_comms.ui.common.sparkleMesh
import com.glueck.app.features.g1_profile_comms.ui.common.warmMesh
import com.glueck.app.features.g2_medication.data.EvidenceSource
import com.glueck.app.features.g2_medication.data.StockChangeType
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.StockMovementRecord
import com.glueck.app.features.g2_medication.data.SupplyEstimate
import com.glueck.app.features.g2_medication.data.parseG2Count
import com.glueck.app.features.g2_medication.data.parseG2Quantity
import java.math.BigDecimal
import java.text.NumberFormat

/*
 * C05 commands of S05 (#108): issue to the active profile, transfer/threshold, stocktake, lot details and history.
 * S05 has no frame for them, so each page takes its layout and layer values from the closest frame (412x915):
 *  - issue, stocktake: S23 (Figma 2062:8771 / 8902), with the choices of Loopra 46 Top up (51:99845 / 110073);
 *  - transfer: Loopra 68 Transfer (51:102809 / 113125), with the input of S07 (2062:1215 / 1300);
 *  - lot details: S17 (2062:6651 / 6743); history: the lot card above with the list card of S04 (2062:645 / 928).
 */

internal enum class StockMode(val label: Int) {
    ISSUE(R.string.g2_s05_action_out),
    TRANSFER(R.string.g2_stock_transfer_title),
    STOCKTAKE(R.string.g2_s05_action_count),
    HISTORY(R.string.g2_s05_action_history),
}

/** Callbacks of the real S05 route. [mayWrite] false keeps only the history. */
internal class StockCallbacks(
    val mayWrite: Boolean,
    val canIssue: Boolean,
    val busy: Boolean,
    val issue: (lotId: String, amount: String) -> Unit,
    val transfer: (lotId: String, location: String, threshold: String) -> Unit,
    val stocktake: (lotId: String, counted: String, reason: String, threshold: String) -> Unit,
    val history: (lotId: String) -> Unit,
) {
    fun allows(mode: StockMode) = mode == StockMode.HISTORY || (mayWrite && (mode != StockMode.ISSUE || canIssue))
}

private val writeModes = listOf(StockMode.ISSUE, StockMode.TRANSFER, StockMode.STOCKTAKE)

/** How many lots a page lists before "view all". */
private const val LISTED_LOTS = 2

// ───────────────────────────── page ─────────────────────────────

/** Full-screen page over S05 and its bottom bar. The content scrolls; [footer] stays 30dp above the edge or above the keyboard. */
@Composable
internal fun StockPage(
    onBack: () -> Unit,
    chips: @Composable RowScope.() -> Unit,
    chipsAtEnd: Boolean = false,
    footer: (@Composable RowScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) = Dialog(onBack, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val dark = isDarkTheme
    val view = LocalView.current
    (view.parent as? DialogWindowProvider)?.window?.let { window ->
        SideEffect {
            window.setDimAmount(0f)
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val bottom = if (typing) 12.dp else maxOf(30.dp, navigationBar + 6.dp)
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .then(if (dark) Modifier.darkPageGlows() else Modifier).imePadding(),
    ) {
        Column(
            // Scrolled text stops below the status bar instead of running under the clock.
            Modifier.weight(1f).fillMaxWidth().padding(top = statusBar).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = maxOf(52.dp - statusBar, 0.dp), bottom = if (footer == null) bottom else 16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BackButton(onBack)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState(if (chipsAtEnd) Int.MAX_VALUE else 0)).selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), content = chips,
                    )
                }
            }
            content()
        }
        if (footer != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (typing) 8.dp else 0.dp, bottom = bottom),
                horizontalArrangement = Arrangement.spacedBy(10.dp), content = footer,
            )
        }
    }
}

@Composable
internal fun StockTitle(text: String, subtitle: String? = null) {
    Spacer(Modifier.height(if (subtitle == null) 14.2.dp else 12.2.dp))
    FrameText(text, Modifier.semantics { heading() }, style = frameText(32, FontWeight.Bold, -1.02f), color = MaterialTheme.colorScheme.onBackground)
    if (subtitle != null) {
        Spacer(Modifier.height(4.5.dp))
        FrameText(subtitle, style = frameText(14, FontWeight.Normal, -0.41f), color = GlueckTheme.colors.textMuted)
    }
    Spacer(Modifier.height(if (subtitle == null) 15.8.dp else 15.3.dp))
}

/** 40dp pill of the header and of the quick amounts. [selected] is null for a plain action. */
@Composable
internal fun StockChip(text: String, selected: Boolean?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = GlueckTheme.colors
    val on = selected == true
    Surface(
        onClick,
        modifier.frameHeight(40.dp).heightIn(min = easyHeight(40.dp)).semantics {
            if (selected != null) {
                role = Role.Tab
                this.selected = on
            }
        },
        shape = CircleShape, color = if (on) colors.inverseCta else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (on) colors.inverseCta else colors.cardBorder),
    ) {
        Box(Modifier.padding(horizontal = 15.dp), contentAlignment = Alignment.Center) {
            FrameText(text, style = frameText(14, FontWeight.SemiBold, -0.6f), color = if (on) colors.onInverseCta else colors.textSecondary, maxLines = 1)
        }
    }
}

// ───────────────────────────── issue, transfer, stocktake ─────────────────────────────

@Composable
internal fun StockActionPage(
    mode: StockMode,
    lots: List<StockLot>,
    initialLot: String?,
    callbacks: StockCallbacks,
    number: NumberFormat,
    onMode: (StockMode, lotId: String?) -> Unit,
    dismiss: () -> Unit,
) {
    var lotId by rememberSaveable { mutableStateOf(initialLot ?: lots.firstOrNull()?.lotId) }
    var amount by rememberSaveable(mode, lotId) { mutableStateOf("") }
    var location by rememberSaveable(mode, lotId) { mutableStateOf("") }
    var threshold by rememberSaveable(mode, lotId) { mutableStateOf("") }
    var reason by rememberSaveable(mode, lotId) { mutableStateOf("") }
    val lot = lots.firstOrNull { it.lotId == lotId } ?: return
    val unit = lot.unitLabel()
    val issued = parseG2Quantity(amount)
    val counted = parseG2Count(amount)
    val validThreshold = threshold.isBlank() || parseG2Quantity(threshold) != null
    val ready = !callbacks.busy && validThreshold && when (mode) {
        StockMode.ISSUE -> callbacks.canIssue && issued != null && issued <= lot.quantity
        StockMode.TRANSFER -> location.isNotBlank() || threshold.isNotBlank()
        StockMode.STOCKTAKE -> counted != null && reason.isNotBlank()
        StockMode.HISTORY -> false
    }
    val confirm = when (mode) {
        StockMode.ISSUE ->
            if (ready && issued != null) stringResource(R.string.g2_stock_issue_confirm, number.format(issued), unit)
            else stringResource(R.string.g2_s05_action_out)
        StockMode.STOCKTAKE -> stringResource(R.string.g2_stock_count_confirm)
        else -> stringResource(R.string.g2_stock_transfer_confirm)
    }
    StockPage(
        dismiss,
        chips = {
            writeModes.filter(callbacks::allows).forEach { item ->
                StockChip(stringResource(item.label), item == mode, { if (item != mode) onMode(item, lotId) })
            }
        },
        chipsAtEnd = mode != StockMode.ISSUE,
        footer = {
            FrameCta(confirm, {
                when (mode) {
                    StockMode.ISSUE -> callbacks.issue(lot.lotId, amount)
                    StockMode.TRANSFER -> callbacks.transfer(lot.lotId, location, threshold)
                    StockMode.STOCKTAKE -> callbacks.stocktake(lot.lotId, amount, reason, threshold)
                    StockMode.HISTORY -> Unit
                }
                dismiss()
            }, Modifier.weight(1f), 54.dp, 16, ready, pinned = true)
        },
    ) {
        StockTitle(stringResource(mode.label), if (mode == StockMode.TRANSFER) stringResource(R.string.g2_stock_transfer_subtitle) else null)
        when (mode) {
            StockMode.ISSUE -> {
                val error = when {
                    amount.isNotBlank() && issued == null -> R.string.g2_stock_decimal_invalid
                    issued != null && issued > lot.quantity -> R.string.g2_stock_exceeds
                    else -> null
                }
                AmountCard(
                    R.string.g2_stock_issue_amount, amount, unit, error, { amount = it },
                    R.string.g2_stock_left, stringResource(R.string.g2_stock_amount, number.format(lot.quantity - (issued ?: BigDecimal.ZERO)), unit),
                    bottom = 16.dp,
                ) {
                    Spacer(Modifier.height(18.4.dp))
                    QuickAmounts(lot.quantity, issued, number) { amount = it }
                }
            }
            StockMode.STOCKTAKE -> AmountCard(
                R.string.g2_stock_counted, amount, unit,
                R.string.g2_stock_count_invalid.takeIf { amount.isNotBlank() && counted == null }, { amount = it },
                R.string.g2_stock_difference, counted?.let { signed(it - lot.quantity, unit, number) } ?: stringResource(R.string.g2_not_recorded),
                bottom = 20.dp,
            ) {
                Spacer(Modifier.height(18.4.dp))
                StockInput(R.string.g2_stock_reason, reason, { reason = it }, height = 44.dp, textSize = 14, centered = true)
            }
            else -> {
                FieldLabel(stringResource(R.string.g2_stock_location))
                StockInput(
                    R.string.g2_stock_location, location, { location = it }, height = 52.dp, textSize = 16,
                    placeholder = lot.location ?: stringResource(R.string.g2_stock_location_hint),
                )
            }
        }
        Gap(16)
        LotCard(lots, lot, number) { lotId = it }
        Gap(16)
        if (mode == StockMode.ISSUE) {
            StockNote(stringResource(R.string.g2_stock_issue_recipient), stringResource(R.string.g2_stock_issue_recipient_note))
        } else {
            FieldLabel(stringResource(R.string.g2_stock_threshold_optional))
            ThresholdCard(threshold, unit, lot.minQuantity?.let { stringResource(R.string.g2_stock_amount, number.format(it), unit) }) { threshold = it }
            if (!validThreshold) {
                Gap(8)
                ErrorText(stringResource(R.string.g2_stock_decimal_invalid), TextAlign.Start)
            }
        }
    }
}

@Composable
private fun signed(value: BigDecimal, unit: String, number: NumberFormat): String =
    stringResource(R.string.g2_stock_amount, (if (value.signum() > 0) "+" else "") + number.format(value), unit)

/** The large centred number of S23 with its unit, the resulting balance or the [error] under it, then [below]. */
@Composable
private fun AmountCard(
    label: Int,
    value: String,
    unit: String,
    error: Int?,
    update: (String) -> Unit,
    resultLabel: Int,
    result: String,
    bottom: Dp,
    below: @Composable ColumnScope.() -> Unit,
) = FrameCard(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 21.6.dp, bottom = bottom)) {
    val colors = GlueckTheme.colors
    val small = frameText(13, FontWeight.Normal, -0.5f)
    FrameText(stringResource(label), Modifier.fillMaxWidth(), style = small, color = colors.textMuted, textAlign = TextAlign.Center)
    Spacer(Modifier.height(0.5.dp))
    // Long decimals step down so they stay on one line.
    val size = when {
        value.length <= 5 -> 56
        value.length <= 8 -> 40
        else -> 24
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 71.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
        NumberInput(stringResource(label), value, update, frameText(size, FontWeight.SemiBold), error, Modifier.weight(1f, fill = false).alignByBaseline())
        FrameText(unit, Modifier.alignByBaseline(), style = frameText(28, FontWeight.Medium), color = unitColor, maxLines = 1)
    }
    Spacer(Modifier.height(2.5.dp))
    if (error != null) {
        ErrorText(stringResource(error), TextAlign.Center)
    } else {
        val lead = stringResource(resultLabel)
        val strong = SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        val line = buildAnnotatedString {
            append("$lead ")
            withStyle(strong) { append(result) }
        }
        FrameText(line, Modifier.fillMaxWidth(), style = small, color = colors.textMuted, textAlign = TextAlign.Center)
    }
    below()
}

/** Unit beside a large number; a shade lighter than the muted text. */
private val unitColor: Color
    @Composable get() = if (isDarkTheme) Zinc550 else Slate550

@Composable
internal fun ErrorText(text: String, align: TextAlign) = FrameText(
    text, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, style = frameText(13, FontWeight.SemiBold, -0.4f),
    color = MaterialTheme.colorScheme.error, textAlign = align,
)

@Composable
private fun NumberInput(label: String, value: String, update: (String) -> Unit, style: TextStyle, error: Int?, modifier: Modifier = Modifier) {
    val message = error?.let { stringResource(it) }
    BasicTextField(
        value, update,
        modifier.then(FrameLine(style)).width(IntrinsicSize.Min).widthIn(min = 24.dp).semantics {
            contentDescription = label
            if (message != null) error(message)
        },
        textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface), singleLine = true,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        decorationBox = { field ->
            Box {
                if (value.isEmpty()) {
                    FrameText(stringResource(R.string.g2_stock_zero), style = style, color = Zinc550, maxLines = 1)
                }
                field()
            }
        },
    )
}

/** 1, 2, 5 and the whole lot, as the four amounts of Top up. */
@Composable
private fun QuickAmounts(quantity: BigDecimal, issued: BigDecimal?, number: NumberFormat, pick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(BigDecimal.ONE, BigDecimal(2), BigDecimal(5)).filter { it < quantity }.forEach { value ->
            StockChip(number.format(value), issued?.compareTo(value) == 0, { pick(value.toPlainString()) }, Modifier.weight(1f))
        }
        if (quantity.signum() > 0) {
            StockChip(stringResource(R.string.g2_stock_all), issued?.compareTo(quantity) == 0, { pick(quantity.toPlainString()) }, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun FieldLabel(text: String) {
    FrameText(text, style = frameText(13, FontWeight.Medium, -0.5f), color = figmaLabel)
    Gap(10)
}

/** Pill input: 52dp under a label as in S07, or 44dp with centred text as the note of S23. */
@Composable
internal fun StockInput(
    label: Int,
    value: String,
    update: (String) -> Unit,
    height: Dp,
    textSize: Int,
    centered: Boolean = false,
    placeholder: String = stringResource(label),
) {
    val name = stringResource(label)
    val style = frameText(textSize, FontWeight.Normal).copy(textAlign = if (centered) TextAlign.Center else TextAlign.Start)
    val ink = if (centered) GlueckTheme.colors.textSecondary else MaterialTheme.colorScheme.onSurface
    BasicTextField(
        value, update, Modifier.fillMaxWidth().semantics { contentDescription = name }, textStyle = style.copy(color = ink), singleLine = true,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { field ->
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder)) {
                Box(
                    Modifier.fillMaxWidth().heightIn(min = easyHeight(height)).padding(horizontal = 20.dp),
                    contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        FrameText(placeholder, Modifier.fillMaxWidth(), style = style, color = GlueckTheme.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    field()
                }
            }
        },
    )
}

/** Amount card of Transfer: the new threshold on the left, the current one on the right. */
@Composable
private fun ThresholdCard(value: String, unit: String, current: String?, update: (String) -> Unit) =
    FrameCard(padding = PaddingValues(horizontal = 16.dp, vertical = 13.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                NumberInput(
                    stringResource(R.string.g2_stock_threshold), value, update, frameText(if (value.length <= 5) 40 else 24, FontWeight.SemiBold), null,
                    Modifier.weight(1f, fill = false).alignByBaseline(),
                )
                FrameText(unit, Modifier.alignByBaseline(), style = frameText(24, FontWeight.Medium), color = unitColor, maxLines = 1)
            }
            Column(Modifier.padding(top = 7.5.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.8.dp)) {
                FrameText(stringResource(R.string.g2_stock_threshold_current), style = frameText(13, FontWeight.Normal, -0.48f), color = GlueckTheme.colors.textMuted)
                FrameText(recorded(current), style = frameText(15, FontWeight.SemiBold, -0.3f), color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }

/** The bordered note with the sparkle mark. */
@Composable
internal fun StockNote(title: String, body: String) = Surface(
    shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, if (isDarkTheme) Cyan600.copy(alpha = 0.35f) else Indigo100),
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(horizontal = 17.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).sparkleMesh(), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_sparkle), null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            FrameText(title, style = frameText(15, FontWeight.SemiBold, -0.33f), color = MaterialTheme.colorScheme.onSurface)
            FrameText(body, style = frameText(13, FontWeight.Normal, -0.45f), color = GlueckTheme.colors.textMuted)
        }
    }
}

// ───────────────────────────── lot choice ─────────────────────────────

/** The chosen lot on the raised row, one more, then "view all"; the open list holds every lot. */
@Composable
private fun LotCard(lots: List<StockLot>, selected: StockLot?, number: NumberFormat, onPick: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val sorted = listOfNotNull(selected) + lots.filter { it.lotId != selected?.lotId }
    // A single hidden lot would take the same row as the link to it.
    val folds = lots.size > LISTED_LOTS + 1
    FrameCard(padding = PaddingValues(6.dp)) {
        Column(Modifier.selectableGroup()) {
            (if (folds && !open) sorted.take(LISTED_LOTS) else sorted).forEach { lot ->
                key(lot.lotId) {
                    LotChoice(lot, lot.lotId == selected?.lotId, number) {
                        open = false
                        onPick(lot.lotId)
                    }
                }
            }
        }
        if (folds) {
            val state = stringResource(if (open) R.string.g2_stock_lots_shown else R.string.g2_stock_lots_hidden)
            val line = GlueckTheme.colors.borderStrong
            ChoiceRow(Modifier.semantics { role = Role.Button; stateDescription = state }, raised = false, onClick = { open = !open }) {
                Box(
                    Modifier.size(44.dp).drawBehind {
                        val stroke = 1.5.dp.toPx()
                        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                        drawRoundRect(
                            line, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke),
                            CornerRadius(13.25.dp.toPx()), Stroke(stroke, pathEffect = dash),
                        )
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    FrameText(stringResource(R.string.g2_stock_more, lots.size - LISTED_LOTS), style = frameText(13, FontWeight.Bold, -0.4f), color = figmaLabel, maxLines = 1)
                }
                FrameText(
                    pluralStringResource(R.plurals.g2_stock_all_lots, lots.size, lots.size), Modifier.weight(1f), style = frameText(15, FontWeight.SemiBold, -0.38f),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(18.dp).rotate(if (open) 180f else 0f), tint = unitColor)
            }
        }
    }
}

@Composable
private fun ChoiceRow(modifier: Modifier, raised: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Surface(
    onClick, modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = if (raised) GlueckTheme.colors.raisedSurface else Color.Transparent,
) {
    Row(
        // The 44dp tile leaves 12dp above and below; a smaller padding keeps pixel rounding from growing each row.
        Modifier.heightIn(min = 68.dp).padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

@Composable
private fun LotChoice(lot: StockLot, picked: Boolean, number: NumberFormat, onClick: () -> Unit) {
    val colors = GlueckTheme.colors
    val name = lot.product.displayName
    ChoiceRow(Modifier.semantics { role = Role.RadioButton; selected = picked }, picked, onClick) {
        val (tile, ink) = lotTile(name)
        Box(Modifier.size(44.dp).background(tile, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            FrameText(lotLetter(name), style = frameText(13, FontWeight.Bold), color = ink)
        }
        Column(Modifier.weight(1f)) {
            FrameText(name, style = frameText(15, FontWeight.SemiBold, -0.42f), color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FrameText(
                stringResource(R.string.g2_s05_lot_line, lot.batchCode ?: lot.lotId, number.format(lot.quantity), lot.unitLabel()),
                style = frameText(13, FontWeight.Normal, -0.4f), color = colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        // 22dp ring with a 7dp stroke when chosen, else 20dp with 2dp; both share a centre.
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            Box(
                if (picked) Modifier.size(22.dp).border(7.dp, colors.inverseCta, CircleShape)
                else Modifier.size(20.dp).border(2.dp, colors.borderStrong, CircleShape),
            )
        }
    }
}

// ───────────────────────────── lot details ─────────────────────────────

@Composable
internal fun StockLotPage(
    lot: StockLot,
    badge: Int,
    tone: FrameTone,
    number: NumberFormat,
    supply: String,
    callbacks: StockCallbacks?,
    onMode: (StockMode) -> Unit,
    receipt: EvidenceSource? = null,
    paper: PaperActions? = null,
    dismiss: () -> Unit,
) {
    val unit = lot.unitLabel()
    val allowed = StockMode.entries.filter { callbacks?.allows(it) == true && !callbacks.busy }
    val footer: @Composable RowScope.() -> Unit = {
        FrameOutlineButton(stringResource(StockMode.HISTORY.label), { onMode(StockMode.HISTORY) }, Modifier.weight(149.2f), 54.dp, 16)
        if (StockMode.ISSUE in allowed) {
            FrameCta(stringResource(StockMode.ISSUE.label), { onMode(StockMode.ISSUE) }, Modifier.weight(220.8f), 54.dp, 16, pinned = true)
        }
    }
    StockPage(
        dismiss,
        chips = {
            listOf(StockMode.TRANSFER, StockMode.STOCKTAKE).filter { it in allowed }.forEach { StockChip(stringResource(it.label), null, { onMode(it) }) }
        },
        footer = footer.takeIf { allowed.isNotEmpty() },
    ) {
        PageHero(
            stringResource(R.string.g2_stock_amount, number.format(lot.quantity), unit),
            stringResource(R.string.g2_stock_lot_title, lot.product.displayName, lot.batchCode ?: lot.lotId),
            stringResource(badge), if (tone == FrameTone.TEAL) FrameTone.SUCCESS else tone,
        )
        FactCard {
            LotFact(stringResource(R.string.g2_stock_supply), supply)
            LotFact(stringResource(R.string.g2_stock_expiry), g2Date(lot.expiresAtEpochMillis - 1))
            LotFact(stringResource(R.string.g2_stock_place), recorded(lot.location))
            HorizontalDivider(color = if (isDarkTheme) Charcoal800 else Slate100)
            LotFact(
                stringResource(R.string.g2_stock_threshold),
                recorded(lot.minQuantity?.let { stringResource(R.string.g2_stock_amount, number.format(it), unit) }),
            )
            LotFact(stringResource(R.string.g2_stock_unit), unit)
        }
        if (receipt != null && paper != null) {
            Gap(16)
            PaperCard(listOf(PaperRow(stringResource(receipt.type.paperTitle()), stringResource(R.string.g2_paper_receipt_note), receipt)), paper)
        }
    }
}

/** The pill mesh, a large title and a status over the facts of a lot or a dose. */
@Composable
internal fun PageHero(title: String, subtitle: String, badge: String, tone: FrameTone) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Gap(22)
        RingBadge(
            R.drawable.ic_nav_meds, { warmMesh() }, size = 72.dp, iconSize = 30.2.dp, cornerRadius = 23.dp,
            inner = if (isDarkTheme) Cyan600.copy(alpha = 0.18f) else Indigo25,
        )
        Gap(15)
        FrameText(
            title, Modifier.semantics { heading() },
            style = frameText(40, FontWeight.Bold, -1.89f), color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.3.dp))
        FrameText(subtitle, style = frameText(15, FontWeight.Normal, -0.3f), color = GlueckTheme.colors.textMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(11.7.dp))
        FrameBadge(badge, tone, height = 28.dp, radius = 14.dp, bordered = false, start = 10.dp, end = 10.dp, tracking = -0.5f)
        Gap(16)
    }
}

@Composable
internal fun FactCard(facts: @Composable ColumnScope.() -> Unit) =
    FrameCard(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 5.6.dp, bottom = 6.dp), content = facts)

/** Days left as saved doses say; anything else than a finished estimate is never shown as a number. */
@Composable
internal fun supplyText(supply: UiState<Map<String, SupplyEstimate>>, lotId: String): String {
    if (supply == UiState.Loading) return stringResource(R.string.state_loading)
    return when (val estimate = (supply as? UiState.Success)?.data?.get(lotId)) {
        is SupplyEstimate.Days ->
            pluralStringResource(if (estimate.wholeSchedule) R.plurals.g2_stock_supply_schedule else R.plurals.g2_stock_supply_days, estimate.days, estimate.days)
        SupplyEstimate.NotEnoughData, null -> stringResource(R.string.g2_stock_supply_unknown)
    }
}

@Composable
private fun LotFact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FrameText(label, Modifier.weight(1f), style = frameText(14, FontWeight.Normal, -0.5f), color = GlueckTheme.colors.textMuted)
        FrameText(value, style = frameText(14, FontWeight.SemiBold, -0.35f), color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End)
    }
}

// ───────────────────────────── history ─────────────────────────────

@Composable
internal fun StockHistoryPage(history: StockHistory, lots: List<StockLot>, number: NumberFormat, onLot: (String) -> Unit, dismiss: () -> Unit) {
    StockPage(dismiss, chips = {}, footer = null) {
        StockTitle(stringResource(R.string.g2_stock_history_title), stringResource(R.string.g2_stock_history_subtitle))
        LotCard(lots, lots.firstOrNull { it.lotId == history.lotId }, number, onLot)
        Gap(16)
        FrameCard(padding = PaddingValues(start = 10.dp, end = 10.dp, top = 21.dp, bottom = 10.dp)) {
            FrameTitle(stringResource(R.string.g2_stock_movements), modifier = Modifier.padding(horizontal = 10.dp))
            Gap(16)
            val empty = when {
                history.loading -> R.string.g2_stock_history_loading
                history.rows.isEmpty() -> R.string.g2_stock_history_empty
                else -> null
            }
            if (empty != null) {
                FrameText(
                    stringResource(empty), Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = frameText(14, FontWeight.Normal, -0.41f), color = GlueckTheme.colors.textMuted,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                history.rows.forEachIndexed { index, row -> MovementRow(row, history.rows.getOrNull(index + 1), number, raised = index == 0) }
            }
        }
    }
}

/** [previous] is the next older movement; the threshold is listed only when this one changed it. */
@Composable
private fun MovementRow(row: StockMovementRecord, previous: StockMovementRecord?, number: NumberFormat, raised: Boolean) {
    val label = when (row.type) {
        StockChangeType.ISSUE -> R.string.g2_stock_move_issue
        StockChangeType.TRANSFER -> R.string.g2_stock_move_transfer
        StockChangeType.STOCKTAKE -> R.string.g2_stock_move_count
        null -> if (row.reversal) R.string.g2_stock_move_intake_reversed else R.string.g2_stock_move_intake
    }
    val unit = stockUnitLabel(row.unit)
    val change = row.after - row.before
    val details = buildList {
        add(g2DateTime(row.changedAt))
        row.reason?.let { add(stringResource(R.string.g2_stock_move_reason, it)) }
        if (row.type == StockChangeType.TRANSFER && row.fromLocation != row.toLocation) {
            add(stringResource(R.string.g2_stock_move_places, recorded(row.fromLocation), recorded(row.toLocation)))
        }
        row.minQuantity?.takeIf { row.type != StockChangeType.ISSUE && previous?.minQuantity?.compareTo(it) != 0 }?.let { add(stringResource(R.string.g2_stock_threshold_value, number.format(it), unit)) }
    }
    Row(
        Modifier.fillMaxWidth().background(if (raised) GlueckTheme.colors.raisedSurface else Color.Transparent, RoundedCornerShape(22.dp))
            .semantics(mergeDescendants = true) {}.heightIn(min = 68.dp).padding(horizontal = 10.dp, vertical = 11.6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.2.dp)) {
            FrameText(stringResource(label), style = frameText(15, FontWeight.SemiBold, -0.41f), color = MaterialTheme.colorScheme.onSurface)
            details.forEach { FrameText(it, style = frameText(13, FontWeight.Normal, -0.45f), color = GlueckTheme.colors.textMuted) }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.7.dp)) {
            FrameText(
                stringResource(R.string.g2_stock_move_balance, number.format(row.before), number.format(row.after)),
                style = frameText(15, FontWeight.SemiBold, -0.33f), color = MaterialTheme.colorScheme.onSurface,
            )
            val tone = when (change.signum()) {
                -1 -> FrameTone.DANGER
                1 -> FrameTone.TEAL
                else -> FrameTone.NEUTRAL
            }
            FrameBadge(signed(change, unit, number), tone)
        }
    }
}
