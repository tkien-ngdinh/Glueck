package com.glueck.app.features.g2_medication.ui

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
    val ocr: () -> Unit = {},
    val attach: (EvidenceInput?) -> Unit = {},
    val save: () -> Unit = {},
    val reset: () -> Unit = {},
)

@Composable
internal fun MedicationImportContent(form: ImportForm, actions: ImportActions) {
    val editable = !form.saving && form.saved == null
    val selected = form.selected
    G2Card {
        G2Heading(stringResource(R.string.g2_import_kind))
        Column(Modifier.selectableGroup()) {
            ImportKind.entries.forEach { kind ->
                val label = if (kind == ImportKind.PRESCRIPTION) R.string.g2_prescription else R.string.g2_receipt
                Row(
                    Modifier.fillMaxWidth().heightIn(min = GlueckTheme.spacing.minTouchTarget)
                        .selectable(form.kind == kind, editable, Role.RadioButton) { actions.kind(kind) },
                    horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = form.kind == kind, onClick = null, enabled = editable)
                    Text(stringResource(label))
                }
            }
        }
        if (form.kind == ImportKind.RECEIPT) G2Detail(stringResource(R.string.g2_receipt_hint))
        G2SecondaryButton(R.string.g2_simulate_ocr, actions.ocr, enabled = editable)
        if (form.simulatedOcr) G2Feedback(R.string.g2_ocr_result)
    }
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
            when (val state = if (form.catalog is UiState.Success) form.lookup else form.catalog) {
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
    G2Card {
        G2Heading(stringResource(R.string.g2_evidence))
        G2EvidencePicker(R.string.g2_attach_image, actions.attach, editable, imagesOnly = true)
        form.attachmentTitle?.let { title ->
            G2Detail(title)
            if (editable) G2SecondaryButton(R.string.g2_remove_attachment, { actions.attach(null) })
        }
        form.errorRes?.let { G2Feedback(it, error = true) }
        if (form.saved == null) {
            GlueckButton(
                stringResource(R.string.g2_save_draft),
                actions.save,
                Modifier.fillMaxWidth(),
                enabled = form.product().displayName.isNotBlank(),
                loading = form.saving,
            )
        } else {
            G2Feedback(
                if (form.saved.kind == ImportKind.RECEIPT) R.string.g2_receipt_saved else R.string.g2_prescription_saved,
            )
            G2SecondaryButton(R.string.g2_new_entry, actions.reset)
        }
    }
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
