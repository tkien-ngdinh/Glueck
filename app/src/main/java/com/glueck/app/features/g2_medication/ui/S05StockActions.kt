package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.features.g2_medication.data.StockChangeType
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.StockMovementRecord
import com.glueck.app.features.g2_medication.data.parseG2Quantity
import java.text.NumberFormat

/*
 * C05 commands of S05 (#108): issue to the active profile, transfer/threshold, stocktake and lot history.
 * The frame has the four hero actions but no dialog design yet, so the dialogs reuse the G2 form components.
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
    val counted = amount.trim().let { if (it == "0") java.math.BigDecimal.ZERO else parseG2Quantity(it) }
    val validThreshold = threshold.isBlank() || parseG2Quantity(threshold) != null
    val ready = lot != null && !callbacks.busy && validThreshold && when (mode) {
        StockMode.ISSUE -> callbacks.canIssue && parseG2Quantity(amount)?.let { it <= lot.quantity } == true
        StockMode.TRANSFER -> location.isNotBlank() || threshold.isNotBlank()
        StockMode.STOCKTAKE -> counted != null && reason.isNotBlank()
        StockMode.HISTORY -> true
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LotPicker(lots, lot, number) { lotId = it }
                if (lot != null) {
                    G2Detail(stringResource(R.string.g2_stock_quantity, number.format(lot.quantity), lot.unit))
                    G2Detail(stringResource(R.string.g2_stock_location_value, lot.location ?: "—"))
                    lot.minQuantity?.let { G2Detail(stringResource(R.string.g2_stock_threshold_value, number.format(it), lot.unit)) }
                }
                when (mode) {
                    StockMode.ISSUE -> {
                        if (!callbacks.canIssue) G2Feedback(R.string.g2_stock_no_recipient, error = true)
                        else G2Detail(stringResource(R.string.g2_stock_issue_recipient))
                        G2Field(R.string.g2_stock_issue_amount, amount) { amount = it }
                        val issued = parseG2Quantity(amount)
                        if (amount.isNotBlank() && issued == null) G2Feedback(R.string.g2_stock_decimal_invalid, error = true)
                        if (issued != null && lot != null && issued > lot.quantity) G2Feedback(R.string.g2_stock_exceeds, error = true)
                    }
                    StockMode.TRANSFER -> {
                        G2Field(R.string.g2_stock_location, location) { location = it }
                        G2Field(R.string.g2_stock_threshold, threshold) { threshold = it }
                    }
                    StockMode.STOCKTAKE -> {
                        G2Field(R.string.g2_stock_counted, amount) { amount = it }
                        if (amount.isNotBlank() && counted == null) G2Feedback(R.string.g2_stock_decimal_invalid, error = true)
                        G2Field(R.string.g2_stock_reason, reason) { reason = it }
                        G2Field(R.string.g2_stock_threshold, threshold) { threshold = it }
                    }
                    StockMode.HISTORY -> Unit
                }
                if (!validThreshold) G2Feedback(R.string.g2_stock_decimal_invalid, error = true)
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = {
                val id = lot?.lotId ?: return@TextButton
                when (mode) {
                    StockMode.ISSUE -> callbacks.issue(id, amount)
                    StockMode.TRANSFER -> callbacks.transfer(id, location, threshold)
                    StockMode.STOCKTAKE -> callbacks.stocktake(id, amount, reason, threshold)
                    StockMode.HISTORY -> callbacks.history(id)
                }
                dismiss()
            }) { Text(stringResource(if (mode == StockMode.HISTORY) R.string.g2_stock_history_open else R.string.g2_stock_confirm)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun LotPicker(lots: List<StockLot>, selected: StockLot?, number: NumberFormat, onPick: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    fun StockLot.label() = "${product.displayName} · ${batchCode ?: lotId} · ${number.format(quantity)} $unit"
    Box {
        G2SecondaryButtonText(selected?.label() ?: "", stringResource(R.string.g2_stock_choose_lot)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            lots.forEach { lot -> DropdownMenuItem(text = { Text(lot.label()) }, onClick = { onPick(lot.lotId); open = false }) }
        }
    }
}

@Composable
private fun G2SecondaryButtonText(value: String, label: String, onClick: () -> Unit) {
    Column {
        G2Detail(label)
        TextButton(onClick = onClick) { Text(value.ifBlank { label }) }
    }
}

@Composable
internal fun StockHistoryDialog(history: StockHistory, lot: StockLot?, number: NumberFormat, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.g2_stock_history_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                lot?.let { G2Heading("${it.product.displayName} · ${it.batchCode ?: it.lotId}") }
                when {
                    history.loading -> G2Detail(stringResource(R.string.g2_stock_history_loading))
                    history.rows.isEmpty() -> G2Detail(stringResource(R.string.g2_stock_history_empty))
                }
                history.rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider()
                    StockMovementRow(row, number)
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.g2_back)) } },
    )
}

@Composable
private fun StockMovementRow(row: StockMovementRecord, number: NumberFormat) {
    val label = when (row.type) {
        StockChangeType.ISSUE -> R.string.g2_stock_move_issue
        StockChangeType.TRANSFER -> R.string.g2_stock_move_transfer
        StockChangeType.STOCKTAKE -> R.string.g2_stock_move_count
        null -> R.string.g2_stock_move_intake
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        G2Heading(stringResource(label))
        G2Detail(stringResource(R.string.g2_stock_move_line, number.format(row.before), number.format(row.after), row.unit,
            g2Date(row.changedAt) + " " + g2Time(row.changedAt)))
        row.reason?.let { G2Detail(stringResource(R.string.g2_stock_move_reason, it)) }
        if (row.type == StockChangeType.TRANSFER && row.fromLocation != row.toLocation) {
            G2Detail(stringResource(R.string.g2_stock_move_places, row.fromLocation ?: "—", row.toLocation ?: "—"))
        }
        row.minQuantity?.takeIf { row.type != StockChangeType.ISSUE }?.let {
            G2Detail(stringResource(R.string.g2_stock_threshold_value, number.format(it), row.unit))
        }
    }
}
