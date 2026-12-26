package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.notification.ReminderAction
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g2_medication.data.DayIntake
import com.glueck.app.features.g2_medication.data.IntakeCorrection
import com.glueck.app.features.g2_medication.data.MAX_CORRECTIONS
import com.glueck.app.features.g2_medication.data.MAX_CORRECTION_REASON
import com.glueck.app.features.g2_medication.data.StockPosting
import com.glueck.app.features.g2_medication.data.StockReversal
import com.glueck.app.features.g2_medication.data.heldMovementId
import kotlinx.coroutines.delay

/*
 * One dose of S04 (#126), agreed on the drafts in docs/reviews/issue-126 (412x915):
 *  - dose: S17 (Figma 2062:6651 / 6743) as S05 uses it for a lot, with the note of Loopra 46 Top up (51:99845 / 110073)
 *    and the list card of S04 (2062:645 / 928) for the corrections;
 *  - correction: Loopra 68 Transfer (51:102809 / 113125), with the input of S07 (2062:1215 / 1300).
 */

/** How a dose was opened from a reminder; [action] is null when the body of the notification was tapped. */
internal data class OpenedFromReminder(val action: ReminderAction?)

internal class IntakeCallbacks(
    val confirm: (MedicationOccurrence) -> Unit,
    val snooze: (MedicationOccurrence) -> Unit,
    val correct: (MedicationOccurrence, reason: String) -> Unit,
    val revise: (MedicationOccurrence, at: Long?, dose: String?) -> Unit,
)

/** Opens on the dose and, for a recorded one, leads to the correction. Both close with [dismiss] or their back button. */
@Composable
internal fun IntakePage(
    row: DayIntake,
    schedule: DaySchedule,
    action: G2ActionState,
    opened: OpenedFromReminder?,
    callbacks: IntakeCallbacks,
    dismiss: () -> Unit,
) {
    val intake = row.occurrence
    // A saved change gives the dose a new version or status, which closes the form it came from. A failed one keeps it.
    val state = intake.scheduleVersion to intake.status
    var correcting by rememberSaveable(state) { mutableStateOf(false) }
    var editing by rememberSaveable(state) { mutableStateOf(false) }
    var canceling by rememberSaveable(state) { mutableStateOf(false) }
    // The reminder only explains the page until the person acts on it.
    var acted by rememberSaveable(intake.occurrenceId, opened?.action) { mutableStateOf(false) }
    val idle = action.busyId == null
    if (correcting) {
        CorrectionPage(row, intake.occurrenceId in schedule.returnsStock, action, { callbacks.correct(intake, it) }) { correcting = false }
        return
    }
    val recorded = intake.status == MedicationOccurrenceStatus.RECORDED
    val confirmFooter: @Composable RowScope.() -> Unit = {
        FrameOutlineButton(stringResource(R.string.g2_snooze), { acted = true; callbacks.snooze(intake) }, Modifier.weight(149.2f), 54.dp, 16, idle)
        FrameCta(stringResource(R.string.g2_confirm_intake), { acted = true; callbacks.confirm(intake) }, Modifier.weight(220.8f), 54.dp, 16, idle, pinned = true)
    }
    val correctFooter: @Composable RowScope.() -> Unit = {
        FrameOutlineButton(stringResource(R.string.g2_correction_title), { correcting = true }, Modifier.weight(1f), 54.dp, 16, idle)
    }
    StockPage(
        dismiss,
        chips = {
            if (intake.isOpen() && schedule.maySchedule && idle) {
                StockChip(stringResource(R.string.g2_edit_schedule), null, { editing = !editing })
                StockChip(stringResource(R.string.g2_cancel_schedule_short), null, { canceling = true })
            }
        },
        footer = when {
            !schedule.mayConfirm || editing -> null
            intake.isOpen() -> confirmFooter
            recorded && row.corrections.size < MAX_CORRECTIONS -> correctFooter
            else -> null
        },
    ) {
        val (status, tone) = intake.badge(currentTime(intake))
        PageHero(intake.product.displayName, intake.doseText ?: stringResource(R.string.g2_dose_missing), stringResource(status), tone)
        FactCard {
            val due = intakeTime(intake.dueAtEpochMillis, intake.scheduleZoneId)
            if (intake.scheduledAtEpochMillis == intake.dueAtEpochMillis) {
                IntakeFact(R.string.g2_intake_time, due)
            } else {
                IntakeFact(R.string.g2_intake_reminder_time, due)
                IntakeFact(R.string.g2_intake_planned_time, intakeTime(intake.scheduledAtEpochMillis, intake.scheduleZoneId))
            }
            row.stockLabel()?.let { IntakeFact(R.string.g2_intake_stock, stringResource(it)) }
        }
        if (opened != null && !acted && intake.isOpen()) {
            Gap(16)
            StockNote(
                when (opened.action) {
                    null -> stringResource(R.string.g2_reminder_opened)
                    ReminderAction.TAKEN -> stringResource(R.string.g2_reminder_chosen, stringResource(R.string.g2_reminder_action_taken))
                    ReminderAction.SNOOZE -> stringResource(R.string.g2_reminder_chosen, stringResource(R.string.g2_reminder_action_snooze))
                },
                stringResource(R.string.g2_reminder_not_recorded),
            )
        }
        action.errorRes?.let {
            Gap(16)
            ErrorText(stringResource(it), TextAlign.Center)
        }
        if (editing) {
            Gap(16)
            FrameCard(padding = PaddingValues(18.dp)) {
                ScheduleEditor(intake, idle, callbacks.revise) { editing = false }
            }
        }
        if (row.corrections.isNotEmpty()) {
            Gap(16)
            CorrectionHistory(row.corrections, intake.scheduleZoneId)
        }
    }
    if (canceling && row.corrections.heldMovementId != null) {
        // The server refuses it too: a canceled dose could never give its stock back.
        AlertDialog(
            onDismissRequest = { canceling = false },
            title = { Text(stringResource(R.string.g2_cancel_stock_held_title)) },
            text = { Text(stringResource(R.string.g2_cancel_stock_held, stringResource(R.string.g2_confirm_intake), stringResource(R.string.g2_correction_title))) },
            confirmButton = {
                TextButton(onClick = { canceling = false }) { Text(stringResource(R.string.g2_keep_schedule)) }
            },
        )
    } else if (canceling) {
        AlertDialog(
            onDismissRequest = { canceling = false },
            title = { Text(stringResource(R.string.g2_cancel_schedule)) },
            text = { Text(stringResource(R.string.g2_cancel_schedule_prompt, intake.product.displayName)) },
            confirmButton = {
                TextButton(onClick = { canceling = false; callbacks.revise(intake, null, null) }, enabled = idle) {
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
private fun CorrectionPage(row: DayIntake, returnsStock: Boolean, action: G2ActionState, save: (String) -> Unit, dismiss: () -> Unit) {
    val intake = row.occurrence
    var reason by rememberSaveable { mutableStateOf("") }
    StockPage(
        dismiss,
        chips = {},
        footer = {
            FrameCta(stringResource(R.string.g2_correction_save), { save(reason) }, Modifier.weight(1f), 54.dp, 16,
                enabled = reason.isNotBlank() && action.busyId == null, pinned = true)
        },
    ) {
        StockTitle(
            stringResource(R.string.g2_correction_title),
            stringResource(R.string.g2_due_time, intake.product.displayName, intakeTime(intake.dueAtEpochMillis, intake.scheduleZoneId)),
        )
        FieldLabel(stringResource(R.string.g2_correction_result))
        FactCard {
            IntakeFact(R.string.g2_correction_before, stringResource(R.string.g2_status_recorded))
            IntakeFact(R.string.g2_correction_after, stringResource(R.string.g2_status_unconfirmed))
        }
        Gap(16)
        FieldLabel(stringResource(R.string.g2_correction_reason))
        StockInput(R.string.g2_correction_reason, reason, { reason = it.take(MAX_CORRECTION_REASON) }, height = 52.dp, textSize = 16,
            placeholder = stringResource(R.string.g2_correction_reason_hint))
        Gap(16)
        StockNote(
            stringResource(when {
                !row.tookStock() -> R.string.g2_correction_stock_none
                returnsStock -> R.string.g2_correction_stock_returned
                else -> R.string.g2_correction_stock_waiting
            }),
            stringResource(if (row.tookStock() && returnsStock) R.string.g2_correction_kept_counted else R.string.g2_correction_kept),
        )
        action.errorRes?.let {
            Gap(16)
            ErrorText(stringResource(it), TextAlign.Center)
        }
    }
}

/** Newest first; each row keeps the time of the record it withdrew. */
@Composable
private fun CorrectionHistory(corrections: List<IntakeCorrection>, zone: String) =
    FrameCard(padding = PaddingValues(start = 10.dp, end = 10.dp, top = 21.dp, bottom = 10.dp)) {
        FrameTitle(stringResource(R.string.g2_correction_history), modifier = Modifier.padding(horizontal = 10.dp))
        Gap(16)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            corrections.asReversed().forEachIndexed { index, correction ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (index == 0) GlueckTheme.colors.raisedSurface else Color.Transparent, RoundedCornerShape(22.dp))
                        .semantics(mergeDescendants = true) {}.heightIn(min = 68.dp).padding(horizontal = 10.dp, vertical = 11.6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.2.dp)) {
                        FrameText(stringResource(R.string.g2_correction_title), style = frameText(15, FontWeight.SemiBold, -0.41f), color = MaterialTheme.colorScheme.onSurface)
                        listOf(
                            intakeTime(correction.correctedAt, zone),
                            stringResource(R.string.g2_stock_move_reason, correction.reason),
                            stringResource(R.string.g2_correction_original, intakeTime(correction.recordedAt, zone)),
                        ).forEach { FrameText(it, style = frameText(13, FontWeight.Normal, -0.45f), color = GlueckTheme.colors.textMuted) }
                    }
                    when (correction.reversal) {
                        StockReversal.POSTED -> FrameBadge(stringResource(R.string.g2_correction_returned), FrameTone.SUCCESS)
                        StockReversal.PENDING -> FrameBadge(stringResource(R.string.g2_correction_waiting), FrameTone.NEUTRAL)
                        StockReversal.COUNTED -> FrameBadge(stringResource(R.string.g2_correction_counted), FrameTone.NEUTRAL)
                        StockReversal.NONE -> Unit
                    }
                }
            }
        }
    }

@Composable
private fun IntakeFact(label: Int, value: String) {
    // The value may wrap; the short label keeps its share of the row.
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FrameText(stringResource(label), Modifier.weight(1f), style = frameText(14, FontWeight.Normal, -0.5f), color = GlueckTheme.colors.textMuted)
        FrameText(value, Modifier.weight(2.4f), style = frameText(14, FontWeight.SemiBold, -0.35f), color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End)
    }
}

@Composable
private fun intakeTime(at: Long, zone: String) = stringResource(R.string.g2_due_time, g2Date(at, zone), g2Time(at, zone))

/** The clock of the page, which moves on when the dose becomes due. */
@Composable
private fun currentTime(intake: MedicationOccurrence): Long {
    val fixed = LocalG2ReviewTime.current
    val time by produceState(fixed ?: System.currentTimeMillis(), fixed, intake.dueAtEpochMillis) {
        value = fixed ?: System.currentTimeMillis()
        if (fixed == null && intake.dueAtEpochMillis > value) {
            delay(intake.dueAtEpochMillis - value)
            value = System.currentTimeMillis()
        }
    }
    return time
}

private fun MedicationOccurrence.badge(now: Long): Pair<Int, FrameTone> = when {
    status == MedicationOccurrenceStatus.CANCELED -> R.string.g2_schedule_canceled to FrameTone.NEUTRAL
    status == MedicationOccurrenceStatus.RECORDED -> R.string.g2_status_recorded to FrameTone.SUCCESS
    dueAtEpochMillis <= now -> R.string.g2_status_unconfirmed to FrameTone.WARNING
    status == MedicationOccurrenceStatus.SNOOZED -> R.string.g2_status_snoozed to FrameTone.TEAL
    else -> R.string.g2_status_scheduled to FrameTone.TEAL
}

private fun MedicationOccurrence.isOpen() =
    status == MedicationOccurrenceStatus.SCHEDULED || status == MedicationOccurrenceStatus.SNOOZED

/** Saved doses have a posting; FAKE ones only say whether the lot was reduced. */
internal fun DayIntake.tookStock() = if (stockPosting != null) stockPosting == StockPosting.POSTED else stockDeducted == true

private fun DayIntake.stockLabel(): Int? = when (stockPosting) {
    StockPosting.POSTED -> R.string.g2_lot_deducted
    StockPosting.PENDING -> R.string.g2_lot_pending
    StockPosting.UNLINKED -> R.string.g2_stock_unlinked
    null -> stockDeducted?.let { if (it) R.string.g2_lot_deducted else R.string.g2_lot_pending }
}

@Composable
private fun ScheduleEditor(row: MedicationOccurrence, enabled: Boolean, revise: (MedicationOccurrence, Long?, String?) -> Unit, close: () -> Unit) {
    var proposedAt by rememberSaveable { mutableLongStateOf(row.scheduledAtEpochMillis) }
    var dose by rememberSaveable { mutableStateOf(row.doseText.orEmpty()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        G2DateChooser(R.string.g2_choose_intake_time, proposedAt, withTime = true) { proposedAt = it }
        G2Field(R.string.g2_enter_dose, dose) { dose = it }
        G2SecondaryButton(R.string.g2_save_schedule_change, { revise(row, proposedAt, dose) },
            enabled = enabled && proposedAt > System.currentTimeMillis())
        G2SecondaryButton(R.string.g2_keep_schedule, close, enabled = enabled)
    }
}
