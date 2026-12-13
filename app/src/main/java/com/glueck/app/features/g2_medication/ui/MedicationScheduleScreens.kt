package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import java.text.NumberFormat
import kotlinx.coroutines.delay

@Composable
internal fun MedicationTodayContent(
    schedule: DaySchedule,
    action: G2ActionState,
    onConfirm: (MedicationOccurrence) -> Unit,
    onSnooze: (MedicationOccurrence) -> Unit,
    onInventory: () -> Unit,
    now: Long? = null,
    focusedOccurrence: String? = null,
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
                .filter { it.status != MedicationOccurrenceStatus.RECORDED && it.dueAtEpochMillis > tick }
                .minOfOrNull { it.dueAtEpochMillis } ?: break
            delay(nextDueAt - tick)
        }
    }
    action.errorRes?.let { G2Feedback(it, error = true) }
    schedule.rows.sortedBy { it.occurrence.occurrenceId != focusedOccurrence }.forEach { row ->
        val intake = row.occurrence
        key(intake.occurrenceId) {
            G2Card {
                val recorded = intake.status == MedicationOccurrenceStatus.RECORDED
                val status = when {
                    recorded -> R.string.g2_status_recorded
                    intake.status == MedicationOccurrenceStatus.SNOOZED -> R.string.g2_status_snoozed
                    intake.dueAtEpochMillis <= currentTime -> R.string.g2_status_unconfirmed
                    else -> R.string.g2_status_scheduled
                }
                GlueckStatusBadge(
                    stringResource(status),
                    tone = when {
                        recorded -> GlueckBadgeTone.Success
                        intake.dueAtEpochMillis <= currentTime -> GlueckBadgeTone.Warning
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
                G2Detail(intake.doseText ?: stringResource(R.string.g2_dose_missing))
                row.stockDeducted?.let {
                    G2Feedback(if (it) R.string.g2_lot_deducted else R.string.g2_lot_pending)
                }
                if (!recorded && schedule.mayConfirm) {
                    GlueckButton(
                        stringResource(R.string.g2_confirm_intake),
                        { onConfirm(intake) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = action.busyId == null,
                    )
                    G2SecondaryButton(R.string.g2_snooze, { onSnooze(intake) }, enabled = action.busyId == null)
                }
            }
        }
    }
    G2SecondaryButton(R.string.screen_s05_title, onInventory)
}

@Composable
internal fun HouseholdInventoryContent(lots: List<StockLot>, now: Long = System.currentTimeMillis()) {
    val number = NumberFormat.getNumberInstance(g2Locale())
    lots.forEach { lot ->
        key(lot.lotId) {
            G2Card {
                G2Heading(lot.product.displayName)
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
