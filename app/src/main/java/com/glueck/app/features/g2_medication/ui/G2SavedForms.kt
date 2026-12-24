package com.glueck.app.features.g2_medication.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g2_medication.data.CertificatePreview
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.IntakeAllocation
import com.glueck.app.features.g2_medication.data.PurchaseDraft
import com.glueck.app.features.g2_medication.data.SavedVaccination
import com.glueck.app.features.g2_medication.data.VaccinationDraft
import com.glueck.app.features.g2_medication.data.MERGED
import com.glueck.app.features.g2_medication.data.VaccinationDuplicate
import com.glueck.app.features.g2_medication.data.vaccinationDuplicates
import com.glueck.app.features.g2_medication.data.demoDay
import com.glueck.app.features.g2_medication.data.parseG2Quantity
import java.util.Calendar
import java.util.UUID

@Composable
internal fun ScheduleFromPrescription(schedule: DaySchedule, action: G2ActionState, viewModel: MedicationTodayViewModel) {
    var selected by remember { mutableStateOf<String?>(null) }
    var dueAt by remember(selected) { mutableStateOf<Long?>(null) }
    var dose by remember(selected) { mutableStateOf("") }
    var household by remember(selected) { mutableStateOf("") }
    var lot by remember(selected) { mutableStateOf("") }
    var quantity by remember(selected) { mutableStateOf("") }
    var unit by remember(selected) { mutableStateOf("") }
    if (schedule.prescriptions.isEmpty()) {
        G2Feedback(R.string.g2_save_prescription_first)
        return
    }
    G2Card {
        G2Heading(stringResource(R.string.g2_schedule_from_prescription))
        schedule.prescriptions.forEach { prescription ->
            GlueckButton(prescription.product.displayName, { selected = prescription.id }, Modifier.fillMaxWidth())
        }
        val prescription = schedule.prescriptions.find { it.id == selected }
        if (prescription != null) {
            G2Heading(prescription.product.displayName)
            G2DateChooser(R.string.g2_choose_intake_time, dueAt, withTime = true) { dueAt = it }
            G2Field(R.string.g2_enter_dose, dose) { dose = it }
            G2Detail(stringResource(R.string.g2_stock_link_optional))
            G2Field(R.string.g2_household_id, household) { household = it }
            G2Field(R.string.g2_enter_lot, lot) { lot = it }
            G2Field(R.string.g2_enter_stock_amount, quantity) { quantity = it }
            G2Field(R.string.g2_enter_stock_unit, unit) { unit = it }
            val amount = parseG2Quantity(quantity)
            if (quantity.isNotBlank() && amount == null) G2Feedback(R.string.g2_stock_decimal_invalid, error = true)
            val hasAllocation = listOf(household, lot, quantity, unit).any { it.isNotBlank() }
            val allocation = if (amount != null && household.isNotBlank() && lot.isNotBlank() && unit.isNotBlank()) {
                IntakeAllocation(household.trim(), lot.trim(), amount, unit.trim())
            } else null
            val time = dueAt
            G2SecondaryButton(
                R.string.g2_confirm_schedule,
                { if (time != null) viewModel.createSchedule(prescription.id, time, dose, allocation) },
                enabled = time != null && time > System.currentTimeMillis() &&
                    (!hasAllocation || allocation != null) && action.busyId == null,
            )
        }
    }
}

@Composable
internal fun PurchaseDraftForm(
    draft: PurchaseDraft,
    action: G2ActionState,
    post: (PurchaseDraft, String, String, String, Long) -> Unit,
) {
    var quantity by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var batch by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf<Long?>(null) }
    G2Card {
        G2Heading(stringResource(R.string.g2_purchase_draft, draft.product.displayName))
        draft.product.strengthText?.let { G2Detail(stringResource(R.string.g2_strength_value, it)) }
        draft.product.dosageForm?.let { G2Detail(stringResource(R.string.g2_form_value, it)) }
        G2Field(R.string.g2_enter_batch_code, batch) { batch = it }
        G2Field(R.string.g2_enter_stock_amount, quantity) { quantity = it }
        G2Field(R.string.g2_enter_stock_unit, unit) { unit = it }
        val amount = parseG2Quantity(quantity)
        if (quantity.isNotBlank() && amount == null) G2Feedback(R.string.g2_stock_decimal_invalid, error = true)
        G2DateChooser(R.string.g2_choose_expiry, expiry) { expiry = it }
        val expiresAt = expiry?.let { demoDay(it, 1).timeInMillis }
        if (expiresAt != null && expiresAt <= System.currentTimeMillis()) {
            G2Feedback(R.string.g2_expired, error = true)
        }
        G2SecondaryButton(
            R.string.g2_post_purchase,
            { if (expiresAt != null) post(draft, quantity, unit, batch, expiresAt) },
            enabled = expiresAt != null && expiresAt > System.currentTimeMillis() && unit.isNotBlank() &&
                batch.trim().length in 1..80 && amount != null && action.busyId == null,
        )
    }
}

@Composable
internal fun SavedVaccinations(
    data: VaccinationScreenData,
    action: G2ActionState,
    focusedId: String?,
    onAdd: (VaccinationDraft, EvidenceInput?) -> Unit,
    onRemind: (SavedVaccination, Long?) -> Unit,
    onOpen: (String, DocumentRevisionRef) -> Unit,
    onChange: (SavedVaccination, Long?, Long?, Boolean) -> Unit,
    onReview: (VaccinationDuplicate, Boolean) -> Unit = { _, _ -> },
) {
    action.errorRes?.let { G2Feedback(it, error = true) }
    if (data.reminderError) G2Feedback(R.string.g2_saved_reminder_error, error = true)
    if (data.mayAttach && focusedId == null) {
        vaccinationDuplicates(data.saved).forEach { pair ->
            key("review-" + pair.duplicate.draft.id) { DuplicateReviewCard(pair, action.busyId != null, onReview) }
        }
    }
    if (data.mayAttach && focusedId == null) VaccinationForm(data.saved, action, onAdd)
    // Merged entries stay in Firestore with their history but are no longer listed.
    data.saved.filter { it.status != MERGED }
        .sortedWith(compareBy<SavedVaccination> { it.draft.id != focusedId }.thenByDescending { it.draft.date })
        .forEach { item ->
            key(item.draft.id) {
                G2Card {
                    val draft = item.draft
                    val heading = when (item.status) {
                        "CANCELED" -> R.string.g2_vax_canceled
                        "COMPLETED" -> R.string.g2_vax_completed
                        else -> when {
                            draft.planned -> R.string.g2_vax_planned
                            item.certificate == null -> R.string.g2_vax_completed
                            else -> R.string.g2_vax_reported
                        }
                    }
                    G2Detail(stringResource(heading))
                    if (draft.id == focusedId) G2Feedback(R.string.g2_vax_reminder_opened)
                    G2Heading(draft.name)
                    G2Detail(stringResource(
                        if (draft.planned) R.string.g2_vax_planned_date else R.string.g2_vax_date,
                        g2Date(if (draft.planned) item.appointmentAt else draft.date),
                    ))
                    item.performedAt?.let { G2Detail(stringResource(R.string.g2_vax_performed_on, g2Date(it))) }
                    draft.lot?.let { G2Detail(stringResource(R.string.g2_lot, it)) }
                    item.certificate?.let { ref ->
                        G2SecondaryButton(R.string.g2_open_certificate, { onOpen(draft.id, ref) })
                    }
                    if (item.certificate == null) G2Detail(stringResource(R.string.g2_vax_no_certificate))
                    if (draft.planned && item.status == "ACTIVE" && data.mayAttach) {
                        VaccinationPlanEditor(item, action.busyId != null, onChange)
                        var next by remember(item.version) {
                            mutableStateOf(item.reminderAt ?: item.appointmentAt.takeIf { it > System.currentTimeMillis() })
                        }
                        G2DateChooser(R.string.g2_choose_reminder, next, withTime = true) { next = it }
                        val selected = next
                        G2SecondaryButton(
                            if (item.reminderAt == null) R.string.g2_set_vax_reminder else R.string.g2_update_vax_reminder,
                            { onRemind(item, selected) },
                            enabled = selected != null && selected > System.currentTimeMillis() && action.busyId == null,
                        )
                        if (item.reminderAt != null) {
                            G2SecondaryButton(R.string.g2_cancel_vax_reminder, { onRemind(item, null) },
                                enabled = action.busyId == null)
                        }
                    }
                }
            }
        }
}

/** C21 DuplicateReview on the S21 list card (Figma 2062:7581 / 2062:7865): the kept entry on the raised row, then the one to merge. */
@Composable
private fun DuplicateReviewCard(pair: VaccinationDuplicate, busy: Boolean, review: (VaccinationDuplicate, Boolean) -> Unit) {
    fun day(item: SavedVaccination) = item.performedAt ?: if (item.draft.planned) item.appointmentAt else item.draft.date
    FrameCard(padding = PaddingValues(horizontal = 10.dp, vertical = 20.dp)) {
        val inset = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
        FrameTitle(stringResource(R.string.g2_vax_review_title), GlueckTheme.colors.sectionAccentNext, inset)
        Gap(10)
        FrameText(stringResource(R.string.g2_vax_review_body, pair.primary.draft.name, g2Date(day(pair.primary))), inset,
            style = frameText(13, FontWeight.Normal, -0.45f), color = GlueckTheme.colors.textMuted)
        Gap(10)
        listOf(pair.primary, pair.duplicate).forEachIndexed { index, item ->
            val kept = index == 0
            if (!kept) Gap(4)
            FrameRow(
                R.drawable.ic_vaccination_kit, item.draft.name,
                stringResource(R.string.g2_vax_review_lot, recorded(item.draft.lot),
                    stringResource(if (item.certificate != null) R.string.g2_vax_reported else R.string.g2_vax_no_certificate)),
                dayMonth(day(item)),
                stringResource(if (kept) R.string.g2_vax_review_kept else R.string.g2_vax_review_other),
                if (kept) FrameTone.TEAL else FrameTone.NEUTRAL, 0.dp, upNext = kept, highlighted = kept, onClick = null,
            )
        }
        Gap(10)
        FrameOutlineButton(stringResource(R.string.g2_vax_review_merge), { review(pair, true) }, inset, enabled = !busy)
        Gap(8)
        FrameOutlineButton(stringResource(R.string.g2_vax_review_keep), { review(pair, false) }, inset, enabled = !busy)
    }
    Gap(16)
}

@Composable
private fun VaccinationForm(saved: List<SavedVaccination>, action: G2ActionState, save: (VaccinationDraft, EvidenceInput?) -> Unit) {
    var requestId by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var name by remember { mutableStateOf("") }
    var lot by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<Long?>(null) }
    var planned by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf<EvidenceInput?>(null) }
    var keepDuplicate by remember(name, lot, date, planned) { mutableStateOf(false) }
    G2Card {
        G2Heading(stringResource(if (planned) R.string.g2_add_appointment else R.string.g2_add_vax_record))
        G2SecondaryButton(if (planned) R.string.g2_add_vax_record else R.string.g2_add_appointment,
            { planned = !planned; date = null; input = null })
        G2Field(R.string.g2_vax_name, name) { name = it }
        G2Field(R.string.g2_enter_lot, lot) { lot = it }
        G2DateChooser(if (planned) R.string.g2_vax_appointment_date else R.string.g2_vax_performed_date, date, withTime = planned) { date = it }
        G2EvidencePicker(R.string.g2_attach_certificate, { input = it }, enabled = action.busyId == null)
        input?.let { G2Detail(it.title) }
        val at = date
        val duplicate = at != null && saved.any {
            val item = it.draft
            val isPlan = item.planned && it.status != "COMPLETED"
            val sourceDate = it.performedAt ?: if (item.planned) it.appointmentAt else item.date
            isPlan == planned && item.name.equals(name.trim(), ignoreCase = true) &&
                demoDay(sourceDate).timeInMillis == demoDay(at).timeInMillis &&
                (lot.isBlank() || item.lot == null || item.lot.equals(lot.trim(), ignoreCase = true))
        }
        if (duplicate) {
            G2Feedback(R.string.g2_vax_duplicate)
            if (!keepDuplicate) G2SecondaryButton(R.string.g2_vax_keep_separate, { keepDuplicate = true })
        }
        G2SecondaryButton(R.string.g2_vax_confirm_save, {
            if (at != null) save(
                VaccinationDraft(requestId, name.trim(), at, lot.trim().ifBlank { null }, planned),
                input,
            )
        }, enabled = name.isNotBlank() && at != null && (planned || at <= System.currentTimeMillis()) &&
            (!duplicate || keepDuplicate) && action.busyId == null)
        G2SecondaryButton(R.string.g2_vax_new_entry, {
            requestId = UUID.randomUUID().toString()
            name = ""; lot = ""; date = null; input = null
        }, enabled = action.busyId == null)
    }
}

@Composable
private fun VaccinationPlanEditor(
    item: SavedVaccination,
    busy: Boolean,
    change: (SavedVaccination, Long?, Long?, Boolean) -> Unit,
) {
    var appointment by remember(item.version) { mutableStateOf<Long?>(null) }
    var performed by remember(item.version) { mutableStateOf<Long?>(null) }
    var cancel by remember { mutableStateOf(false) }
    G2DateChooser(R.string.g2_vax_edit_appointment, appointment, withTime = true) { appointment = it }
    appointment?.let { at ->
        G2SecondaryButton(R.string.g2_vax_confirm_appointment, { change(item, at, null, false) },
            enabled = !busy && at > System.currentTimeMillis())
    }
    G2DateChooser(R.string.g2_vax_performed_date, performed) { performed = it }
    performed?.let { at ->
        G2SecondaryButton(R.string.g2_vax_confirm_performed, { change(item, null, at, false) },
            enabled = !busy && at <= System.currentTimeMillis())
    }
    G2SecondaryButton(R.string.g2_vax_cancel_plan, { cancel = true }, enabled = !busy)
    if (cancel) AlertDialog(
        onDismissRequest = { cancel = false },
        title = { Text(stringResource(R.string.g2_vax_cancel_plan)) },
        text = { Text(stringResource(R.string.g2_vax_cancel_explanation)) },
        confirmButton = { TextButton(onClick = { change(item, null, null, true); cancel = false }) {
            Text(stringResource(R.string.g2_vax_cancel_plan))
        } },
        dismissButton = { TextButton(onClick = { cancel = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
internal fun CertificateDialog(
    preview: CertificatePreview,
    dismiss: () -> Unit,
    onPage: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.g2_open_certificate)) },
        text = {
            Image(
                preview.bitmap.asImageBitmap(), stringResource(R.string.g2_original_image),
                Modifier.fillMaxWidth().heightIn(max = 480.dp),
            )
        },
        confirmButton = {
            if (preview.page + 1 < preview.pageCount) {
                TextButton(onClick = { onPage(preview.page + 1) }) { Text(stringResource(R.string.g2_next_page)) }
            } else {
                TextButton(onClick = dismiss) { Text(stringResource(android.R.string.ok)) }
            }
        },
        dismissButton = {
            if (preview.page > 0) {
                TextButton(onClick = { onPage(preview.page - 1) }) { Text(stringResource(R.string.g2_previous_page)) }
            }
        },
    )
}

@Composable
internal fun G2Field(label: Int, value: String, update: (String) -> Unit) {
    GlueckTextField(value, update, stringResource(label), modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun G2DateChooser(label: Int, selected: Long?, withTime: Boolean = false, showSelected: Boolean = true, onPick: (Long) -> Unit) {
    val context = LocalContext.current
    val calendar = demoDay(selected ?: System.currentTimeMillis())
    if (showSelected && selected != null) {
        G2Detail(if (withTime) g2DateTime(selected) else g2Date(selected))
    }
    G2SecondaryButton(label, {
        DatePickerDialog(context, { _, year, month, day ->
            calendar.set(year, month, day)
            if (withTime) {
                val initial = demoDay(System.currentTimeMillis()).apply {
                    timeInMillis = selected ?: System.currentTimeMillis()
                }
                TimePickerDialog(context, { _, hour, minute ->
                    calendar.set(Calendar.HOUR_OF_DAY, hour)
                    calendar.set(Calendar.MINUTE, minute)
                    onPick(calendar.timeInMillis)
                }, initial.get(Calendar.HOUR_OF_DAY), initial.get(Calendar.MINUTE), true).show()
            } else onPick(calendar.timeInMillis)
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
    })
}
