package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.features.g2_medication.data.G2_TABLET_UNIT
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.StockPosting
import java.text.NumberFormat
import kotlinx.coroutines.delay

@Composable
internal fun MedicationTodayContent(
    schedule: DaySchedule,
    action: G2ActionState,
    onConfirm: (MedicationOccurrence) -> Unit,
    onSnooze: (MedicationOccurrence) -> Unit,
    onInventory: (() -> Unit)?,
    now: Long? = null,
    focusedOccurrence: String? = null,
    onRevise: (MedicationOccurrence, Long?, String?) -> Unit = { _, _, _ -> },
) {
    val currentTime by produceState(now ?: System.currentTimeMillis(), now, schedule.rows) {
        if (now != null) {
            value = now
            return@produceState
        }
        while (true) {
            val tick = System.currentTimeMillis()
            value = tick
            val nextDueAt = schedule.rows.asSequence()
                .map { it.occurrence }
                .filter { it.isOpen() && it.dueAtEpochMillis > tick }
                .minOfOrNull { it.dueAtEpochMillis } ?: break
            delay(nextDueAt - tick)
        }
    }
    action.errorRes?.let { G2Feedback(it, error = true) }
    schedule.rows.sortedBy { it.occurrence.occurrenceId != focusedOccurrence }.forEach { row ->
        val intake = row.occurrence
        key(intake.occurrenceId) {
            com.glueck.app.core.ui.GlueckCard(border = null) {
                val recorded = intake.status == MedicationOccurrenceStatus.RECORDED
                val status = when {
                    intake.status == MedicationOccurrenceStatus.CANCELED -> R.string.g2_schedule_canceled
                    recorded -> R.string.g2_status_recorded
                    intake.status == MedicationOccurrenceStatus.SNOOZED -> R.string.g2_status_snoozed
                    intake.dueAtEpochMillis <= currentTime -> R.string.g2_status_unconfirmed
                    else -> R.string.g2_status_scheduled
                }
                GlueckStatusBadge(
                    stringResource(status),
                    tone = when {
                        recorded -> GlueckBadgeTone.Success
                        intake.isOpen() && intake.dueAtEpochMillis <= currentTime -> GlueckBadgeTone.Warning
                        else -> GlueckBadgeTone.Info
                    },
                )
                if (intake.occurrenceId == focusedOccurrence) G2Feedback(R.string.g2_reminder_opened)
                G2Heading(intake.product.displayName)
                G2Detail(stringResource(
                    R.string.g2_due_time,
                    g2Date(intake.dueAtEpochMillis, intake.scheduleZoneId),
                    g2Time(intake.dueAtEpochMillis, intake.scheduleZoneId),
                ))
                if (intake.scheduledAtEpochMillis != intake.dueAtEpochMillis) {
                    G2Detail(stringResource(
                        R.string.g2_original_schedule_time,
                        g2Date(intake.scheduledAtEpochMillis, intake.scheduleZoneId),
                        g2Time(intake.scheduledAtEpochMillis, intake.scheduleZoneId),
                    ))
                }
                G2Detail(intake.doseText ?: stringResource(R.string.g2_dose_missing))
                when (row.stockPosting) {
                    StockPosting.POSTED -> G2Feedback(R.string.g2_lot_deducted)
                    StockPosting.PENDING -> G2Feedback(R.string.g2_lot_pending)
                    StockPosting.UNLINKED -> G2Feedback(R.string.g2_stock_unlinked)
                    null -> row.stockDeducted?.let {
                        G2Feedback(if (it) R.string.g2_lot_deducted else R.string.g2_lot_pending)
                    }
                }
                if (intake.isOpen() && schedule.mayConfirm) {
                    GlueckButton(
                        stringResource(R.string.g2_confirm_intake),
                        { onConfirm(intake) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = action.busyId == null,
                    )
                    G2SecondaryButton(R.string.g2_snooze, { onSnooze(intake) }, enabled = action.busyId == null)
                }
                if (intake.isOpen() && schedule.maySchedule) {
                    ScheduleEditor(intake, action.busyId == null, onRevise)
                }
            }
        }
    }
    onInventory?.let { G2SecondaryButton(R.string.screen_s05_title, it) }
}

private fun MedicationOccurrence.isOpen() =
    status == MedicationOccurrenceStatus.SCHEDULED || status == MedicationOccurrenceStatus.SNOOZED

@Composable
private fun ScheduleEditor(
    row: MedicationOccurrence,
    enabled: Boolean,
    revise: (MedicationOccurrence, Long?, String?) -> Unit,
) {
    var editing by remember(row.scheduleVersion) { mutableStateOf(false) }
    var canceling by remember(row.scheduleVersion) { mutableStateOf(false) }
    if (editing) {
        var proposedAt by remember(row.scheduleVersion) { mutableStateOf(row.scheduledAtEpochMillis) }
        var dose by remember(row.scheduleVersion) { mutableStateOf(row.doseText.orEmpty()) }
        G2DateChooser(R.string.g2_choose_intake_time, proposedAt, withTime = true) { proposedAt = it }
        G2Field(R.string.g2_enter_dose, dose) { dose = it }
        G2SecondaryButton(R.string.g2_save_schedule_change, { revise(row, proposedAt, dose) },
            enabled = enabled && proposedAt > System.currentTimeMillis())
        G2SecondaryButton(R.string.g2_keep_schedule, { editing = false }, enabled = enabled)
    } else {
        G2SecondaryButton(R.string.g2_edit_schedule, { editing = true }, enabled = enabled)
        G2SecondaryButton(R.string.g2_cancel_schedule, { canceling = true }, enabled = enabled)
    }
    if (canceling) {
        AlertDialog(
            onDismissRequest = { canceling = false },
            title = { Text(stringResource(R.string.g2_cancel_schedule)) },
            text = { Text(stringResource(R.string.g2_cancel_schedule_prompt, row.product.displayName)) },
            confirmButton = {
                TextButton(onClick = { canceling = false; revise(row, null, null) }, enabled = enabled) {
                    Text(stringResource(R.string.g2_cancel_schedule))
                }
            },
            dismissButton = {
                TextButton(onClick = { canceling = false }) { Text(stringResource(R.string.g2_keep_schedule)) }
            },
        )
    }
}

@Composable
internal fun HouseholdInventoryContent(lots: List<StockLot>, now: Long = System.currentTimeMillis()) {
    val number = NumberFormat.getNumberInstance(g2Locale()).apply { maximumFractionDigits = 6 }
    lots.forEach { lot ->
        key(lot.lotId) {
            G2Card {
                G2Heading(lot.product.displayName)
                lot.batchCode?.let { G2Detail(stringResource(R.string.g2_batch_code, it)) }
                G2Detail(stringResource(R.string.g2_lot, lot.lotId))
                val unit = if (lot.unit == G2_TABLET_UNIT) stringResource(R.string.g2_tablet) else lot.unit
                G2Detail(stringResource(R.string.g2_stock_quantity, number.format(lot.quantity), unit))
                G2Detail(stringResource(R.string.g2_expiry, g2Date(lot.expiresAtEpochMillis - 1)))
                when {
                    lot.expiresAtEpochMillis <= now -> GlueckStatusBadge(
                        stringResource(R.string.g2_expired), tone = GlueckBadgeTone.Warning,
                    )
                    lot.quantity.signum() == 0 -> GlueckStatusBadge(
                        stringResource(R.string.g2_out_of_stock), tone = GlueckBadgeTone.Warning,
                    )
                }
            }
        }
    }
}
