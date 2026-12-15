package com.glueck.app.features.g2_medication.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.data.DavCatalogDrug
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.ImportKind
import java.io.FileNotFoundException

internal data class ImportActions(
    val kind: (ImportKind) -> Unit = {},
    val name: (String) -> Unit = {},
    val ingredient: (String) -> Unit = {},
    val strength: (String) -> Unit = {},
    val form: (String) -> Unit = {},
    val search: (String) -> Unit = {},
    val retryDav: () -> Unit = {},
    val select: (DavCatalogDrug) -> Unit = {},
    val clearMatch: () -> Unit = {},
    val chooseLine: (Int) -> Unit = {},
    val editLine: (String) -> Unit = {},
    val skipLine: () -> Unit = {},
    val retryOcr: () -> Unit = {},
    val household: (String) -> Unit = {},
    val attach: (EvidenceInput?) -> Unit = {},
    val keepEvidence: (Boolean) -> Unit = {},
    val startCamera: () -> Uri? = { null },
    val cameraResult: (Boolean, String) -> Unit = { _, _ -> },
    val cameraFailed: () -> Unit = {},
    val pickerFailed: () -> Unit = {},
    val save: () -> Unit = {},
    val reset: () -> Unit = {},
)

@Composable
internal fun MedicationImportContent(form: ImportForm, actions: ImportActions, awaitingRetry: Boolean = false) {
    val canChange = !form.saving && !awaitingRetry
    val mayChoosePhoto = canChange && form.saved == null
    val editable = mayChoosePhoto && !form.scanning &&
        (form.lines.isEmpty() || form.currentLine?.status == C03ReviewStatus.REVIEW)
    val selected = form.selected
    G2Card {
        G2Heading(stringResource(R.string.g2_import_kind))
        Column(Modifier.selectableGroup()) {
            val canChangeKind = mayChoosePhoto && form.lines.none { it.status == C03ReviewStatus.CONFIRMED }
            ImportKind.entries.forEach { kind ->
                val label = if (kind == ImportKind.PRESCRIPTION) R.string.g2_prescription else R.string.g2_receipt
                Row(
                    Modifier.fillMaxWidth().heightIn(min = GlueckTheme.spacing.minTouchTarget)
                        .selectable(form.kind == kind, canChangeKind, Role.RadioButton) { actions.kind(kind) },
                    horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = form.kind == kind, onClick = null, enabled = canChangeKind)
                    Text(stringResource(label))
                }
            }
        }
        if (form.kind == ImportKind.RECEIPT) {
            G2Detail(stringResource(R.string.g2_receipt_hint))
            if (!form.demo) GlueckTextField(
                form.householdId, actions.household, stringResource(R.string.g2_household_id), enabled = mayChoosePhoto,
            )
        }
        C03PhotoPicker(actions, mayChoosePhoto)
        form.attachmentTitle?.let { title ->
            G2Detail(title)
            if (mayChoosePhoto) G2SecondaryButton(R.string.g2_remove_attachment, { actions.attach(null) })
        }
        form.preview?.let { image ->
            Image(image.asImageBitmap(), stringResource(R.string.g2_original_image),
                Modifier.fillMaxWidth().heightIn(max = 320.dp))
            if (mayChoosePhoto) {
                G2SecondaryButton(
                    if (form.keepEvidence) R.string.g2_photo_attachment_on else R.string.g2_photo_attachment_off,
                    { actions.keepEvidence(!form.keepEvidence) },
                )
            }
        }
        when (val state = form.ocr) {
            UiState.Loading -> G2Feedback(R.string.g2_ocr_loading)
            UiState.Empty -> G2Feedback(R.string.g2_ocr_empty)
            is UiState.Error -> state.messageResId?.let { G2Feedback(it, error = true) }
            else -> Unit
        }
        if (form.preview != null && (form.ocr == UiState.Empty || form.ocr is UiState.Error)) {
            G2SecondaryButton(R.string.g2_ocr_retry, actions.retryOcr, enabled = mayChoosePhoto)
        }
    }
    if (form.lines.isNotEmpty()) {
        G2Card {
            G2Heading(stringResource(R.string.g2_choose_ocr_line))
            if (form.moreLinesThanLimit) G2Feedback(R.string.g2_ocr_limit)
            form.lines.forEach { line ->
                when (line.status) {
                    C03ReviewStatus.CONFIRMED -> G2Detail(stringResource(R.string.g2_line_confirmed, line.text))
                    C03ReviewStatus.REVIEW, C03ReviewStatus.SKIPPED -> {
                        val label = if (line.status == C03ReviewStatus.SKIPPED)
                            stringResource(R.string.g2_line_skipped, line.text) else line.text
                        GlueckButton(label, { actions.chooseLine(line.number) }, Modifier.fillMaxWidth(),
                            enabled = canChange)
                    }
                }
            }
            form.currentLine?.takeIf { it.status == C03ReviewStatus.REVIEW }?.let { line ->
                G2Detail(stringResource(R.string.g2_ocr_source_text, line.originalText))
                GlueckTextField(line.text, actions.editLine, stringResource(R.string.g2_edit_ocr_line), enabled = editable)
                G2SecondaryButton(R.string.g2_skip_ocr_line, actions.skipLine, enabled = editable)
            }
        }
    }
    if (form.lines.isEmpty() || form.currentLine?.status == C03ReviewStatus.REVIEW) {
        G2Card {
            G2Heading(stringResource(R.string.g2_dav_lookup))
            GlueckTextField(
                value = form.query,
                onValueChange = actions.search,
                label = stringResource(R.string.g2_dav_search),
                modifier = Modifier.testTag("s03-dav-input"),
                enabled = editable && form.catalog is UiState.Success,
            )
            if (selected == null) {
                when (if (form.catalog is UiState.Success) form.lookup else form.catalog) {
                    UiState.Loading -> G2Feedback(R.string.state_loading)
                    UiState.Empty -> Column(Modifier.testTag("s03-dav-empty")) {
                        G2Feedback(R.string.g2_dav_no_matches)
                    }
                    is UiState.Error -> {
                        G2Feedback(R.string.g2_dav_source_error, error = true)
                        G2SecondaryButton(R.string.action_retry, actions.retryDav, enabled = editable)
                    }
                    else -> Unit
                }
                (form.lookup as? UiState.Success)?.data?.let { results ->
                    Column(Modifier.testTag("s03-dav-results"), verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                        if (results.size > 1) G2Feedback(R.string.g2_dav_review_variants)
                        results.forEach { drug ->
                            DavDetails(drug)
                            GlueckButton(
                                stringResource(R.string.g2_select_dav, drug.medicineName),
                                onClick = { actions.select(drug) },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = editable,
                            )
                        }
                    }
                }
            } else {
                GlueckStatusBadge(stringResource(R.string.g2_dav_selected), tone = GlueckBadgeTone.Success)
                DavDetails(selected)
                G2SecondaryButton(R.string.g2_clear_match, actions.clearMatch, enabled = editable)
            }
        }
        if (selected == null) {
            G2Card {
                G2Heading(stringResource(R.string.g2_manual_entry))
                GlueckTextField(form.name, actions.name, stringResource(R.string.g2_drug_name), enabled = editable)
                GlueckTextField(form.ingredient, actions.ingredient, stringResource(R.string.g2_ingredient), enabled = editable)
                GlueckTextField(form.strength, actions.strength, stringResource(R.string.g2_strength), enabled = editable)
                GlueckTextField(form.form, actions.form, stringResource(R.string.g2_dosage_form), enabled = editable)
            }
        }
    }
    if (form.errorRes != null || form.saved != null || form.lines.isEmpty() || editable) {
        G2Card {
            form.errorRes?.let { G2Feedback(it, error = true) }
            val saved = form.saved
            if (saved == null) {
                GlueckButton(
                    stringResource(if (selected == null) R.string.g2_confirm_manual_line else R.string.g2_confirm_import),
                    actions.save, Modifier.fillMaxWidth(),
                    enabled = form.canConfirm && !awaitingRetry, loading = form.saving,
                )
            } else {
                G2Feedback(if (saved.kind == ImportKind.RECEIPT) R.string.g2_receipt_saved else R.string.g2_prescription_saved)
                G2SecondaryButton(R.string.g2_new_entry, actions.reset)
            }
        }
    }
}

@Composable
private fun C03PhotoPicker(actions: ImportActions, enabled: Boolean) {
    if (LocalInspectionMode.current) return
    val resolver = LocalContext.current.contentResolver
    val title = stringResource(R.string.g2_original_image)
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            actions.attach(EvidenceInput(title, "image/*", {
                resolver.openInputStream(uri) ?: throw FileNotFoundException()
            }))
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        actions.cameraResult(saved, title)
    }
    G2SecondaryButton(R.string.g2_take_photo, {
        actions.startCamera()?.let { uri ->
            try {
                takePhoto.launch(uri)
            } catch (_: ActivityNotFoundException) {
                actions.cameraFailed()
            } catch (_: SecurityException) {
                actions.cameraFailed()
            }
        }
    }, enabled = enabled)
    G2SecondaryButton(R.string.g2_choose_photo, {
        try {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            actions.pickerFailed()
        } catch (_: SecurityException) {
            actions.pickerFailed()
        }
    }, enabled = enabled)
}

@Composable
private fun DavDetails(drug: DavCatalogDrug) {
    val missing = stringResource(R.string.g2_dav_missing)
    G2Heading(drug.medicineName)
    G2Detail(stringResource(R.string.g2_dav_registration, drug.registrationNumber))
    G2Detail(stringResource(R.string.g2_ingredient_value, drug.activeIngredientText ?: missing))
    G2Detail(stringResource(R.string.g2_strength_value, drug.strengthText ?: missing))
    G2Detail(stringResource(R.string.g2_form_value, drug.dosageForm ?: missing))
    G2Detail(stringResource(R.string.g2_manufacturer_value, drug.manufacturerName ?: missing))
}
