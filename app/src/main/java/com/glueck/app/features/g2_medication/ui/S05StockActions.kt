package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g2_medication.data.StockChangeType
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.StockMovementRecord
import com.glueck.app.features.g2_medication.data.parseG2Count
import com.glueck.app.features.g2_medication.data.parseG2Quantity
import java.text.NumberFormat

/*
 * C05 commands of S05 (#108): issue to the active profile, transfer/threshold, stocktake and lot history.
 * The S05 frame has the four hero actions but no dialog, so the dialogs take the card shape, title and type of
 * that frame (FrameCard, FrameTitle) and the shared Glueck buttons and fields.
 */

internal enum class StockMode { ISSUE, TRANSFER, STOCKTAKE, HISTORY }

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

/** Dialog on the S05 card surface. The content scrolls while [actions] stay in view above the keyboard. */
@Composable
internal fun StockDialog(
    title: String,
    dismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GlueckTheme.spacing
    // The platform dialog measures its content against the whole screen, so a long form would slide under the
    // keyboard. A full-size window that reads the insets itself keeps the card between the status bar and the IME.
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().pointerInput(dismiss) { detectTapGestures { dismiss() } }
                .safeDrawingPadding().padding(horizontal = spacing.xxl, vertical = spacing.lg),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } },
                RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder),
            ) {
                Column(Modifier.padding(spacing.xl), verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
                    FrameTitle(title)
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(spacing.md), content = content,
                    )
                    // Side by side, so a field and its error fit above the keyboard in Easy mode.
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.sm), content = actions)
                }
            }
        }
    }
}

@Composable
internal fun StockActionDialog(
    mode: StockMode,
    lots: List<StockLot>,
    initialLot: String?,
    callbacks: StockCallbacks,
    number: NumberFormat,
    dismiss: () -> Unit,
) {
    var lotId by rememberSaveable(mode) { mutableStateOf(initialLot ?: lots.firstOrNull()?.lotId) }
    var amount by rememberSaveable(mode, lotId) { mutableStateOf("") }
    var location by rememberSaveable(mode, lotId) { mutableStateOf("") }
    var threshold by rememberSaveable(mode, lotId) { mutableStateOf("") }
    var reason by rememberSaveable(mode, lotId) { mutableStateOf("") }
    val lot = lots.firstOrNull { it.lotId == lotId }
    val title = when (mode) {
        StockMode.ISSUE -> R.string.g2_stock_issue_title
        StockMode.TRANSFER -> R.string.g2_stock_transfer_title
        StockMode.STOCKTAKE -> R.string.g2_stock_count_title
        StockMode.HISTORY -> R.string.g2_stock_history_title
    }
    val issued = parseG2Quantity(amount)
    val counted = parseG2Count(amount)
    val validThreshold = threshold.isBlank() || parseG2Quantity(threshold) != null
    val ready = lot != null && !callbacks.busy && validThreshold && when (mode) {
        StockMode.ISSUE -> callbacks.canIssue && issued != null && issued <= lot.quantity
        StockMode.TRANSFER -> location.isNotBlank() || threshold.isNotBlank()
        StockMode.STOCKTAKE -> counted != null && reason.isNotBlank()
        StockMode.HISTORY -> true
    }
    val thresholdError = R.string.g2_stock_decimal_invalid.takeIf { !validThreshold }
    StockDialog(
        stringResource(title), dismiss,
        actions = {
            val confirm = if (mode == StockMode.HISTORY) R.string.g2_stock_history_open else R.string.g2_stock_confirm
            GlueckButton(stringResource(android.R.string.cancel), dismiss, Modifier.weight(1f), GlueckButtonVariant.Secondary)
            GlueckButton(stringResource(confirm), {
                if (lot != null) {
                    when (mode) {
                        StockMode.ISSUE -> callbacks.issue(lot.lotId, amount)
                        StockMode.TRANSFER -> callbacks.transfer(lot.lotId, location, threshold)
                        StockMode.STOCKTAKE -> callbacks.stocktake(lot.lotId, amount, reason, threshold)
                        StockMode.HISTORY -> callbacks.history(lot.lotId)
                    }
                    dismiss()
                }
            }, Modifier.weight(1f), enabled = ready)
        },
    ) {
        LotPicker(lots, lot, number) { lotId = it }
        if (lot != null) {
            Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs)) {
                G2Detail(stringResource(R.string.g2_stock_quantity, number.format(lot.quantity), lot.unitLabel()))
                G2Detail(stringResource(R.string.g2_stock_location_value, recorded(lot.location)))
                lot.minQuantity?.let { G2Detail(stringResource(R.string.g2_stock_threshold_value, number.format(it), lot.unitLabel())) }
            }
        }
        when (mode) {
            StockMode.ISSUE -> {
                if (!callbacks.canIssue) G2Feedback(R.string.g2_stock_no_recipient, error = true)
                else G2Detail(stringResource(R.string.g2_stock_issue_recipient))
                StockField(R.string.g2_stock_issue_amount, amount, number = true, error = when {
                    amount.isNotBlank() && issued == null -> R.string.g2_stock_decimal_invalid
                    issued != null && lot != null && issued > lot.quantity -> R.string.g2_stock_exceeds
                    else -> null
                }) { amount = it }
            }
            StockMode.TRANSFER -> {
                StockField(R.string.g2_stock_location, location) { location = it }
                StockField(R.string.g2_stock_threshold, threshold, number = true, error = thresholdError, optional = true) { threshold = it }
            }
            StockMode.STOCKTAKE -> {
                StockField(R.string.g2_stock_counted, amount, number = true,
                    error = R.string.g2_stock_count_invalid.takeIf { amount.isNotBlank() && counted == null }) { amount = it }
                StockField(R.string.g2_stock_reason, reason) { reason = it }
                StockField(R.string.g2_stock_threshold, threshold, number = true, error = thresholdError, optional = true) { threshold = it }
            }
            StockMode.HISTORY -> Unit
        }
    }
}

@Composable
private fun StockField(
    label: Int,
    value: String,
    number: Boolean = false,
    error: Int? = null,
    optional: Boolean = false,
    update: (String) -> Unit,
) {
    GlueckTextField(
        value, update, stringResource(label), errorMessage = error?.let { stringResource(it) },
        supportingText = if (optional) stringResource(R.string.g2_stock_optional) else null,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
    )
}

/** The chosen lot; tapping it unfolds the other lots in place. */
@Composable
private fun LotPicker(lots: List<StockLot>, selected: StockLot?, number: NumberFormat, onPick: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val state = stringResource(if (open) R.string.g2_stock_lots_shown else R.string.g2_stock_lots_hidden)
    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
        G2Detail(stringResource(R.string.g2_stock_choose_lot))
        LotChoice(
            selected?.label(number) ?: stringResource(R.string.g2_stock_choose_lot), picked = false, { open = !open },
            Modifier.semantics { role = Role.DropdownList; stateDescription = state },
        ) {
            Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(20.dp).rotate(if (open) 180f else 0f))
        }
        if (open) lots.forEach { lot ->
            val picked = lot.lotId == selected?.lotId
            LotChoice(lot.label(number), picked, { onPick(lot.lotId); open = false }, Modifier.semantics {
                role = Role.RadioButton
                this.selected = picked
            }) {
                if (picked) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun LotChoice(
    text: String,
    picked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick, modifier.fillMaxWidth().heightIn(min = spacing.minTouchTarget), shape = MaterialTheme.shapes.small,
        color = if (picked) colors.primaryContainer else colors.surfaceVariant,
        contentColor = if (picked) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (picked) colors.primary else colors.outlineVariant),
    ) {
        Row(
            Modifier.padding(horizontal = spacing.lg, vertical = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            trailing()
        }
    }
}

@Composable
private fun StockLot.label(number: NumberFormat) =
    stringResource(R.string.g2_stock_lot_label, product.displayName, batchCode ?: lotId, number.format(quantity), unitLabel())

@Composable
internal fun StockHistoryDialog(history: StockHistory, lot: StockLot?, number: NumberFormat, dismiss: () -> Unit) {
    StockDialog(
        stringResource(R.string.g2_stock_history_title), dismiss,
        actions = { G2SecondaryButton(R.string.g2_back, dismiss) },
    ) {
        lot?.let { G2Heading(stringResource(R.string.g2_stock_lot_title, it.product.displayName, it.batchCode ?: it.lotId)) }
        when {
            history.loading -> G2Detail(stringResource(R.string.g2_stock_history_loading))
            history.rows.isEmpty() -> G2Detail(stringResource(R.string.g2_stock_history_empty))
        }
        history.rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StockMovementRow(row, number)
        }
    }
}

@Composable
private fun StockMovementRow(row: StockMovementRecord, number: NumberFormat) {
    val label = when (row.type) {
        StockChangeType.ISSUE -> R.string.g2_stock_move_issue
        StockChangeType.TRANSFER -> R.string.g2_stock_move_transfer
        StockChangeType.STOCKTAKE -> R.string.g2_stock_move_count
        null -> R.string.g2_stock_move_intake
    }
    val unit = stockUnitLabel(row.unit)
    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs)) {
        G2Heading(stringResource(label))
        G2Detail(stringResource(R.string.g2_stock_move_line, number.format(row.before), number.format(row.after), unit,
            g2DateTime(row.changedAt)))
        row.reason?.let { G2Detail(stringResource(R.string.g2_stock_move_reason, it)) }
        if (row.type == StockChangeType.TRANSFER && row.fromLocation != row.toLocation) {
            G2Detail(stringResource(R.string.g2_stock_move_places, recorded(row.fromLocation), recorded(row.toLocation)))
        }
        row.minQuantity?.takeIf { row.type != StockChangeType.ISSUE }?.let {
            G2Detail(stringResource(R.string.g2_stock_threshold_value, number.format(it), unit))
        }
    }
}
