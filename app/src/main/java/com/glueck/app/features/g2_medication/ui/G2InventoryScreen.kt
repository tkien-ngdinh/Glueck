package com.glueck.app.features.g2_medication.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.Cyan300
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.Emerald200
import com.glueck.app.core.designsystem.Emerald300
import com.glueck.app.core.designsystem.Orange25
import com.glueck.app.core.designsystem.Orange400
import com.glueck.app.core.designsystem.Orange500
import com.glueck.app.core.designsystem.Orange700
import com.glueck.app.core.designsystem.Pink350
import com.glueck.app.core.designsystem.Pink500
import com.glueck.app.core.designsystem.Pink700
import com.glueck.app.core.designsystem.Pink75
import com.glueck.app.core.designsystem.Teal125
import com.glueck.app.core.designsystem.Teal180
import com.glueck.app.core.designsystem.Teal200
import com.glueck.app.core.designsystem.Teal50
import com.glueck.app.core.designsystem.Teal500
import com.glueck.app.core.designsystem.Teal750
import com.glueck.app.core.designsystem.Yellow200
import com.glueck.app.core.designsystem.Yellow400
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.LocalGlueckEasyMode
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.RoundButton
import com.glueck.app.features.g1_profile_comms.ui.common.figmaLabel
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import com.glueck.app.features.g2_medication.data.G2_TABLET_UNIT
import com.glueck.app.features.g2_medication.data.NEAR_EXPIRY_DAYS
import com.glueck.app.features.g2_medication.data.NEAR_EXPIRY_MILLIS
import com.glueck.app.features.g2_medication.data.StockAlert
import com.glueck.app.features.g2_medication.data.StockAlertKind
import com.glueck.app.features.g2_medication.data.stockAlerts
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.StockMovement
import com.glueck.app.features.g2_medication.data.demoWatchedLots
import java.math.BigDecimal
import java.text.NumberFormat
import kotlinx.coroutines.launch

/*
 * S05 (Figma 2062:3659 / 3991, 412x1531). Lots always come from the stock state. The weekly movement and
 * the profile shortcuts have no API behind them, so they are only drawn for the FAKE household.
 */

/** Threshold for lots the household has not given one (C05 #108 lets each lot set its own). */
private val LOW_STOCK = BigDecimal(2)
private const val WATCHED = 3

/** Page shell of S05: title on the left, receipt shortcut and portrait on the right. */
@Composable
internal fun InventoryPage(demo: Boolean, onReceipt: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    FigmaPage(bottom = 218.5.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FrameText(stringResource(R.string.g2_s05_title), Modifier.weight(1f).semantics { heading() },
                style = frameText(34, FontWeight.Bold, -1.18f), color = MaterialTheme.colorScheme.onBackground)
            if (onReceipt != null) RoundButton(R.drawable.ic_receipt, stringResource(R.string.g2_s05_receipt), onReceipt, size = 44.dp)
            // The portrait only exists for the FAKE demo profile.
            if (demo) FramePortrait(R.drawable.avatar_minh_anh)
        }
        Gap(16)
        content()
    }
}

private enum class LotState { EXPIRED, OUT, NEAR, LOW, VALID }

private fun StockLot.state(now: Long) = when {
    expiresAtEpochMillis <= now -> LotState.EXPIRED
    quantity.signum() == 0 -> LotState.OUT
    expiresAtEpochMillis - now <= NEAR_EXPIRY_MILLIS -> LotState.NEAR
    quantity <= (minQuantity ?: LOW_STOCK) -> LotState.LOW
    else -> LotState.VALID
}

@Composable
internal fun HouseholdInventoryContent(
    lots: List<StockLot>,
    now: Long = System.currentTimeMillis(),
    movement: StockMovement? = null,
    onAddLot: (() -> Unit)? = null,
    onProfiles: (() -> Unit)? = null,
    stock: StockCallbacks? = null,
    history: StockHistory? = null,
    onCloseHistory: () -> Unit = {},
) {
    val number = NumberFormat.getNumberInstance(g2Locale()).apply { maximumFractionDigits = 6 }
    val states = lots.associate { it.lotId to it.state(now) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf<StockMode?>(null) }
    var modeLot by rememberSaveable { mutableStateOf<String?>(null) }
    val startAction: ((StockMode, String?) -> Unit)? = stock?.let { callbacks ->
        { picked, lotId ->
            opened = null
            if (picked == StockMode.HISTORY && lotId != null) callbacks.history(lotId)
            else { mode = picked; modeLot = lotId }
        }
    }
    val listPosition = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    // The most urgent lots first: expired, out of stock, near expiry, low, then the rest by expiry date.
    val sorted = lots.sortedWith(compareBy<StockLot> { states.getValue(it.lotId).ordinal }.thenBy { it.expiresAtEpochMillis })
    // The FAKE household lists the three lots of the frame first, in the frame's order.
    val pinned = if (movement == null) emptyList() else demoWatchedLots.mapNotNull { id -> lots.firstOrNull { it.lotId == id } }
    val ordered = pinned + (sorted - pinned.toSet())
    Column(Modifier.fillMaxWidth()) {
        S05Hero(lots.size, onAddLot, stock, { picked -> startAction?.invoke(picked, null) }) {
            expanded = !expanded
            if (expanded) scope.launch { listPosition.bringIntoView() }
        }
        Gap(16)
        S05Overview(states.values.toList(), movement, stockAlerts(lots, now, LOW_STOCK))
        if (onProfiles != null) {
            Gap(16)
            S05Shortcuts(onProfiles)
        }
        Gap(16)
        FrameCard(Modifier.bringIntoViewRequester(listPosition), PaddingValues(start = 10.dp, end = 10.dp, top = 21.dp, bottom = 20.dp)) {
            FrameTitle(stringResource(R.string.g2_s05_watch), GlueckTheme.colors.sectionAccentPast, modifier = Modifier.padding(horizontal = 10.dp))
            Gap(11)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ordered.take(if (expanded) ordered.size else WATCHED).forEachIndexed { index, lot ->
                    key(lot.lotId) { S05LotRow(lot, states.getValue(lot.lotId), number, index == 0) { opened = lot.lotId } }
                }
            }
            if (onAddLot != null) {
                Gap(10)
                FrameOutlineButton(stringResource(R.string.g2_s05_add_lot), onAddLot, Modifier.fillMaxWidth().padding(horizontal = 10.dp))
            }
        }
    }
    lots.firstOrNull { it.lotId == opened }?.let { lot ->
        AlertDialog(
            onDismissRequest = { opened = null },
            title = { Text(lot.product.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    G2Detail(stringResource(R.string.g2_lot, lot.batchCode ?: lot.lotId))
                    G2Detail(stringResource(R.string.g2_stock_quantity, number.format(lot.quantity), lot.unitLabel()))
                    G2Detail(stringResource(R.string.g2_expiry, g2Date(lot.expiresAtEpochMillis - 1)))
                    lot.location?.let { G2Detail(stringResource(R.string.g2_stock_location_value, it)) }
                    lot.minQuantity?.let { G2Detail(stringResource(R.string.g2_stock_threshold_value, number.format(it), lot.unitLabel())) }
                    if (stock != null && startAction != null) {
                        listOf(
                            StockMode.ISSUE to R.string.g2_s05_action_out, StockMode.TRANSFER to R.string.g2_stock_transfer_title,
                            StockMode.STOCKTAKE to R.string.g2_stock_count_title, StockMode.HISTORY to R.string.g2_s05_action_history,
                        ).filter { stock.allows(it.first) }.forEach { (action, label) ->
                            G2SecondaryButton(label, { startAction(action, lot.lotId) }, enabled = !stock.busy)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { opened = null }) { Text(stringResource(R.string.g2_back)) } },
        )
    }
    val callbacks = stock
    val chosen = mode
    if (callbacks != null && chosen != null && lots.isNotEmpty()) {
        StockActionDialog(chosen, lots, modeLot, callbacks, number) { mode = null; modeLot = null }
    }
    history?.let { StockHistoryDialog(it, lots.firstOrNull { lot -> lot.lotId == it.lotId }, number, onCloseHistory) }
}

@Composable
private fun StockLot.unitLabel() = if (unit == G2_TABLET_UNIT) stringResource(R.string.g2_tablet) else unit

@Composable
private fun S05Hero(count: Int, onAddLot: (() -> Unit)?, stock: StockCallbacks?, onStock: (StockMode) -> Unit, onView: () -> Unit) {
    val modes = mapOf(
        R.string.g2_s05_action_out to StockMode.ISSUE,
        R.string.g2_s05_action_history to StockMode.HISTORY,
        R.string.g2_s05_action_count to StockMode.STOCKTAKE,
        R.string.g2_s05_action_adjust to StockMode.TRANSFER,
    )
    val glass = if (isDarkTheme) 0.08f else 0.16f
    val actions = listOf(
        R.string.g2_s05_action_in to R.drawable.ic_plus,
        R.string.g2_s05_action_out to R.drawable.ic_arrow_up_right,
        R.string.g2_s05_action_history to R.drawable.ic_receipt,
        R.string.g2_s05_action_count to R.drawable.ic_arrow_down_left,
        R.string.g2_s05_action_adjust to R.drawable.ic_bank,
    )
    val shape = RoundedCornerShape(40.dp)
    Box(Modifier.fillMaxWidth().heightIn(min = 204.5.dp).clip(shape).stockMesh().border(1.dp, Color.White.copy(alpha = 0.2f), shape)) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 21.6.dp, bottom = 22.dp)) {
            FrameText(stringResource(R.string.g2_s05_household), style = frameText(13, FontWeight.Normal, -0.53f), color = Teal125)
            FrameText(stringResource(R.string.g2_s05_lots_count, count), style = frameText(40, FontWeight.Medium, -1.63f), color = Color.White)
            Spacer(Modifier.height(22.9.dp))
            // "Nhập lô" opens S03; the other four open the C05 dialogs when the route allows them, else stay inert.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                actions.forEach { (label, icon) ->
                    val stockMode = modes[label]?.takeIf { stock?.allows(it) == true && !stock.busy }
                    val tap = if (label == R.string.g2_s05_action_in) onAddLot else stockMode?.let { { onStock(it) } }
                    Column(
                        Modifier.width(48.dp).then(
                            if (tap != null) Modifier.clickable(role = Role.Button, onClick = tap)
                            else Modifier.semantics(mergeDescendants = true) { disabled() },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(48.dp).background(Color.White.copy(alpha = glass), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.height(8.2.dp))
                        FrameText(stringResource(label), Modifier.wrapContentWidth(unbounded = true), style = frameText(12, FontWeight.Medium, -0.57f),
                            color = Color.White, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 20.dp).heightIn(min = 48.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClick = onView),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.heightIn(min = 32.dp).widthIn(min = 79.1.dp).background(Color.White.copy(alpha = if (isDarkTheme) 0.08f else 0.18f), CircleShape)
                .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                FrameText(stringResource(R.string.g2_s05_view_stock), style = frameText(12, FontWeight.SemiBold, -0.43f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun S05Overview(states: List<LotState>, movement: StockMovement?, alerts: List<StockAlert>) {
    FrameCard(padding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 22.8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            FrameTitle(stringResource(R.string.showcase_s04_overview))
            if (movement != null) FramePill(stringResource(R.string.g2_s05_week_pill), 112.4.dp, onClick = null)
        }
        Gap(16)
        if (movement != null) {
            val week = stringResource(R.string.showcase_s04_vs_last_week)
            FrameStats(
                FrameStat(stringResource(R.string.g2_s05_received), "${movement.received} ${movement.unit}",
                    FrameTrend(stringResource(R.string.g2_percent, movement.receivedTrend), up = true), week),
                FrameStat(stringResource(R.string.g2_s05_issued), "${movement.issued} ${movement.unit}",
                    FrameTrend(stringResource(R.string.g2_percent, movement.issuedTrend), up = true, good = false), week),
                valueSize = 30, gap = 6.7.dp, chipGap = 5.7.dp, height = 158.dp,
            )
            Gap(18)
            S05Chart(movement.days)
        } else {
            val valid = states.count { it == LotState.VALID }
            FrameStats(
                FrameStat(stringResource(R.string.g2_s05_valid_lots), stringResource(R.string.g2_s05_lots_count, valid), null,
                    stringResource(R.string.g2_s05_of_total, states.size)),
                FrameStat(stringResource(R.string.g2_s05_attention_lots), stringResource(R.string.g2_s05_lots_count, states.size - valid), null,
                    stringResource(R.string.g2_s05_attention_note)),
                valueSize = 30, height = 120.dp,
            )
            Gap(14)
            // C05 warnings: near expiry within 30 days and at or under the lot threshold.
            val near = alerts.count { StockAlertKind.NEAR_EXPIRY in it.kinds }
            val low = alerts.count { StockAlertKind.LOW_STOCK in it.kinds }
            if (near + low > 0) {
                FrameText(stringResource(R.string.g2_stock_alerts, near, NEAR_EXPIRY_DAYS, low), style = frameText(13, FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.error)
                Gap(6)
            }
            FrameText(stringResource(R.string.g2_s05_week_none), style = frameText(13, FontWeight.Normal), color = GlueckTheme.colors.textMuted)
        }
    }
}

/** Paired bars, 100dp at the highest value; the busiest day is highlighted. */
@Composable
private fun S05Chart(days: List<Pair<Int, Int>>) {
    val dark = isDarkTheme
    val received = if (dark) Brush.verticalGradient(listOf(Emerald300.copy(alpha = 0.80f), Emerald300.copy(alpha = 0.28f))) else SolidColor(Emerald200)
    val issued = if (dark) Brush.verticalGradient(listOf(Teal180.copy(alpha = 0.80f), Teal180.copy(alpha = 0.26f))) else SolidColor(Teal200)
    val peak = if (dark) Brush.verticalGradient(listOf(Yellow200, Yellow400.copy(alpha = 0.45f))) else SolidColor(Cyan700)
    val labels = listOf(R.string.g2_s05_d1, R.string.g2_s05_d2, R.string.g2_s05_d3, R.string.g2_s05_d4, R.string.g2_s05_d5, R.string.g2_s05_d6, R.string.g2_s05_d7)
    val highest = days.maxOf { maxOf(it.first, it.second) }.coerceAtLeast(1)
    val description = stringResource(R.string.g2_s05_chart)
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).semantics { contentDescription = description }, horizontalArrangement = Arrangement.SpaceBetween) {
        days.forEachIndexed { index, (incoming, outgoing) ->
            val isPeak = maxOf(incoming, outgoing) == highest
            Column(Modifier.width(31.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.height(100.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf(incoming to received, outgoing to if (isPeak) peak else issued).forEach { (value, brush) ->
                        val height = 100f * value / highest
                        Box(Modifier.size(14.dp, height.dp).background(brush, RoundedCornerShape(minOf(6f, height / 2).dp)))
                    }
                }
                Spacer(Modifier.height(10.2.dp))
                FrameText(stringResource(labels[index % labels.size]), Modifier.wrapContentWidth(unbounded = true), softWrap = false,
                    style = frameText(12, if (!isPeak) FontWeight.Normal else if (dark) FontWeight.Bold else FontWeight.SemiBold),
                    color = if (!isPeak) GlueckTheme.colors.textMuted else if (dark) Yellow200 else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    Gap(21)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(R.string.g2_s05_legend_in to received,
            R.string.g2_s05_legend_out to issued).forEach { (label, fill) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).background(fill, RoundedCornerShape(3.dp)))
                FrameText(stringResource(label), style = frameText(12, FontWeight.Normal, -0.7f), color = figmaLabel)
            }
        }
    }
}

private class Shortcut(val name: Int, @param:DrawableRes val photo: Int?)

private val shortcuts = listOf(
    Shortcut(R.string.g2_s05_profile_ha, R.drawable.avatar_ha),
    Shortcut(R.string.g2_s05_profile_me, R.drawable.avatar_me),
    Shortcut(R.string.g2_s05_profile_linh, R.drawable.avatar_linh),
    Shortcut(R.string.g2_s05_profile_an, R.drawable.avatar_an),
    Shortcut(R.string.g2_s05_view_all, null),
)

/** FAKE family members of the frame; every entry leads to the profile tab. */
@Composable
private fun S05Shortcuts(onProfiles: () -> Unit) {
    FrameCard(padding = PaddingValues(start = 20.dp, end = 20.dp, top = 21.dp, bottom = 22.5.dp)) {
        FrameTitle(stringResource(R.string.g2_s05_shortcuts), GlueckTheme.colors.sectionAccentNext)
        Gap(17)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            shortcuts.forEach { item ->
                Column(Modifier.width(60.dp).clickable(role = Role.Button, onClick = onProfiles), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (item.photo != null) {
                        Image(painterResource(item.photo), null, Modifier.size(60.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    } else {
                        Surface(Modifier.size(60.dp), shape = CircleShape, color = Color.Transparent, border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_arrow_right), null, tint = GlueckTheme.colors.textSecondary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(9.5.dp))
                    FrameText(stringResource(item.name), Modifier.wrapContentWidth(unbounded = true), softWrap = false, textAlign = TextAlign.Center,
                        style = frameText(13, FontWeight.Medium, -0.55f), color = GlueckTheme.colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun S05LotRow(lot: StockLot, state: LotState, number: NumberFormat, highlighted: Boolean, onClick: () -> Unit) {
    val name = lot.product.displayName
    val dark = isDarkTheme
    val (tile, ink) = when (Math.floorMod((name.lastOrNull() ?: 'A').code - 'A'.code, 3)) {
        0 -> if (dark) Pink500.copy(alpha = 0.18f) to Pink350 else Pink75 to Pink700
        1 -> if (dark) Orange500.copy(alpha = 0.14f) to Orange400 else Orange25 to Orange700
        else -> if (dark) Teal500.copy(alpha = 0.16f) to Cyan300 else Teal50 to Teal750
    }
    val (badge, tone) = when (state) {
        LotState.EXPIRED -> R.string.g2_expired to FrameTone.DANGER
        LotState.OUT -> R.string.g2_out_of_stock to FrameTone.DANGER
        LotState.NEAR -> R.string.g2_s05_near_expiry to FrameTone.DANGER
        LotState.LOW -> R.string.g2_s05_low to FrameTone.NEUTRAL
        LotState.VALID -> R.string.g2_s05_valid_badge to FrameTone.TEAL
    }
    // "Mục thuốc A" is marked A; a real medicine name is marked with its first letter.
    val letter = name.substringAfterLast(' ').takeIf { it.length == 1 } ?: name.take(1)
    Surface(onClick, shape = RoundedCornerShape(22.dp), color = if (highlighted) GlueckTheme.colors.raisedSurface else Color.Transparent) {
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(10.dp)) {
            Box(Modifier.size(48.dp).background(tile, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                FrameText(letter.uppercase(), color = ink, style = frameText(12, FontWeight.Bold))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).padding(top = 4.3.dp), verticalArrangement = Arrangement.spacedBy(2.2.dp)) {
                FrameText(name, style = frameText(15, FontWeight.SemiBold, -0.45f), color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (LocalGlueckEasyMode.current) 2 else 1, overflow = TextOverflow.Ellipsis)
                FrameText(stringResource(R.string.g2_s05_lot_line, lot.batchCode ?: lot.lotId, number.format(lot.quantity), lot.unitLabel()),
                    style = frameText(13, FontWeight.Normal, -0.3f), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            FrameBadge(stringResource(badge), tone, tracking = -0.6f)
        }
    }
}
