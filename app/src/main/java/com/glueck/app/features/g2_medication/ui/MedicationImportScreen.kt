package com.glueck.app.features.g2_medication.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.Charcoal800
import com.glueck.app.core.designsystem.Charcoal950
import com.glueck.app.core.designsystem.Cyan300
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.Slate100
import com.glueck.app.core.designsystem.Slate900
import com.glueck.app.core.designsystem.Teal125
import com.glueck.app.core.designsystem.Teal300
import com.glueck.app.core.designsystem.Teal50
import com.glueck.app.core.designsystem.Teal500
import com.glueck.app.core.designsystem.Teal750
import com.glueck.app.core.designsystem.Zinc150
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import com.glueck.app.features.g2_medication.data.DavCatalogDrug
import com.glueck.app.features.g2_medication.data.DavCatalogSample
import com.glueck.app.features.g2_medication.data.DavScope
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.ImportKind
import com.glueck.app.features.g2_medication.data.evidenceSource
import com.glueck.app.features.g2_medication.data.label
import java.io.FileNotFoundException

internal data class ImportActions(
    val kind: (ImportKind) -> Unit = {},
    val name: (String) -> Unit = {},
    val ingredient: (String) -> Unit = {},
    val strength: (String) -> Unit = {},
    val form: (String) -> Unit = {},
    val search: (String) -> Unit = {},
    val scope: (DavScope) -> Unit = {},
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

/**
 * S03 (Figma 2062:3219 / 3437, 412x915). The search, scan and results cards are always there; the
 * photo lines, manual entry and the confirm step appear once there is something to confirm.
 */
@Composable
internal fun MedicationImportContent(
    form: ImportForm,
    actions: ImportActions,
    awaitingRetry: Boolean = false,
    paper: PaperActions? = null,
    onBack: (() -> Unit)? = null,
) {
    val canChange = !form.saving && !awaitingRetry
    val mayChoosePhoto = canChange && form.saved == null
    val editable = mayChoosePhoto && !form.scanning &&
        (form.lines.isEmpty() || form.currentLine?.status == C03ReviewStatus.REVIEW)
    val showLookup = form.lines.isEmpty() || form.currentLine?.status == C03ReviewStatus.REVIEW
    var manualOpen by rememberSaveable { mutableStateOf(false) }
    val lookupFailed = form.catalog is UiState.Error || form.lookup is UiState.Error || form.lookup == UiState.Empty
    val confirming = manualOpen || lookupFailed || form.selected != null || form.lines.isNotEmpty() || form.preview != null ||
        form.attachmentTitle != null || form.errorRes != null || form.saved != null || form.kind == ImportKind.RECEIPT
    val photo = rememberC03PhotoActions(actions)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onBack != null) BackButton(onBack)
            if (showLookup) {
                S03Search(form.query, actions.search, editable && form.catalog is UiState.Success, Modifier.weight(1f).testTag("s03-dav-input"))
            }
        }
        Gap(9)
        S03Scopes(form.scope, editable, actions.scope)
        Gap(9)
        S03CatalogCard(form, mayChoosePhoto, photo.camera)
        if (form.preview != null || form.attachmentTitle != null || form.ocr != null) {
            Gap(14)
            S03PhotoCard(form, actions, mayChoosePhoto)
        }
        if (form.lines.isNotEmpty()) {
            Gap(14)
            S03LinesCard(form, actions, canChange, editable)
        }
        if (showLookup) {
            Gap(14)
            S03Results(form, actions, editable)
        }
        Gap(7)
        Row(verticalAlignment = Alignment.CenterVertically) {
            FrameText(stringResource(R.string.g2_s03_recent), style = frameText(13, FontWeight.SemiBold, -0.5f), color = GlueckTheme.colors.textMuted)
            Spacer(Modifier.width(4.dp))
            val manual = stringResource(R.string.g2_manual_entry)
            S03Chip(stringResource(R.string.g2_s03_by_name), 91.dp, 34.dp, enabled = mayChoosePhoto, modifier = Modifier.semantics { contentDescription = manual }) { manualOpen = !manualOpen }
            Spacer(Modifier.width(8.dp))
            S03Chip(stringResource(R.string.g2_choose_photo), 67.1.dp, 34.dp, enabled = mayChoosePhoto, onClick = photo.gallery)
        }
        if (confirming) {
            Gap(7)
            S03ConfirmCard(form, actions, mayChoosePhoto, editable, showLookup, awaitingRetry)
        }
        val saved = form.saved
        val photoSource = saved?.evidenceSource()
        if (paper != null && photoSource != null) {
            Gap(14)
            PaperCard(listOf(PaperRow(stringResource(photoSource.type.paperTitle()), saved.product.label(), photoSource)), paper)
        }
    }
}

@Composable
private fun S03Search(query: String, onQuery: (String) -> Unit, enabled: Boolean, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.heightIn(min = easyHeight(48.dp)).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(18.dp), tint = Cyan700)
            Spacer(Modifier.width(12.dp))
            val style = frameText(16, FontWeight.Medium)
            BasicTextField(
                value = query, onValueChange = onQuery, enabled = enabled, singleLine = true,
                textStyle = style.copy(color = ink), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.weight(1f),
                decorationBox = { field ->
                    Box(Modifier.heightIn(min = easyHeight(48.dp)), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            FrameText(stringResource(R.string.g2_s03_search), style = style, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        field()
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            // Voice search has no recognizer behind it yet: drawn as in the frame, announced as unavailable, not tappable.
            Box(Modifier.size(34.dp).background(if (isDarkTheme) Charcoal800 else Slate100, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_s03_mic), stringResource(R.string.g2_s03_mic_unavailable), Modifier.size(16.dp), tint = GlueckTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
private fun S03Scopes(scope: DavScope, enabled: Boolean, onScope: (DavScope) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        S03Chip(stringResource(R.string.g2_s03_scope_all), 50.3.dp, 38.dp, enabled, scope == DavScope.ALL) { onScope(DavScope.ALL) }
        S03Chip(stringResource(R.string.g2_s03_by_name), 111.4.dp, 38.dp, enabled, scope == DavScope.NAME) { onScope(DavScope.NAME) }
        S03Chip(stringResource(R.string.g2_s03_tile_reg), 77.1.dp, 38.dp, enabled, scope == DavScope.REGISTRATION) { onScope(DavScope.REGISTRATION) }
        // DAV has no batch numbers; lots belong to the household stock (S05).
        S03Chip(stringResource(R.string.g2_s03_scope_lot), 75.6.dp, 38.dp, enabled = false, selected = false) {}
    }
}

/** The visible pill keeps the frame size; the touch area around it is the full minimum target. [selected] null means a plain button. */
@Composable
private fun S03Chip(label: String, minWidth: Dp, height: Dp, enabled: Boolean, selected: Boolean? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val dark = isDarkTheme
    val on = selected == true
    val fill = if (!on) MaterialTheme.colorScheme.surface else if (dark) Zinc150 else Slate900
    val ink = if (!on) GlueckTheme.colors.textSecondary else if (dark) Charcoal950 else Color.White
    val tap = if (selected != null) Modifier.selectable(on, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    Box(modifier.heightIn(min = GlueckTheme.spacing.minTouchTarget).clip(CircleShape).then(tap), contentAlignment = Alignment.Center) {
        Surface(shape = CircleShape, color = fill, border = BorderStroke(1.dp, if (on) fill else GlueckTheme.colors.cardBorder)) {
            Box(Modifier.heightIn(min = height).widthIn(min = minWidth).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                FrameText(label, style = frameText(14, FontWeight.Medium, -0.48f), color = ink, maxLines = 1)
            }
        }
    }
}

@Composable
private fun S03Meds(modifier: Modifier, iconSize: Dp, radius: Dp) {
    Box(modifier.clip(RoundedCornerShape(radius)).medsTile(), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_s03_pill), null, tint = medsTileInk, modifier = Modifier.size(iconSize))
    }
}

private val ImportForm.showsSamples get() = demo && query.isBlank() && lines.isEmpty()

@Composable
private fun S03CatalogCard(form: ImportForm, mayChoosePhoto: Boolean, onScan: () -> Unit) {
    val selected = form.selected
    val best = selected != null || (form.lookup as? UiState.Success)?.data?.isNotEmpty() == true || form.showsSamples
    FrameCard(padding = PaddingValues(start = 14.dp, end = 14.dp, top = 16.6.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            S03Meds(Modifier.size(52.dp), 24.dp, 16.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (best) {
                    val ink = if (isDarkTheme) Teal300 else Cyan700
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(painterResource(R.drawable.ic_sparkle), null, tint = ink, modifier = Modifier.size(11.dp))
                        FrameText(stringResource(R.string.g2_s03_best_match), style = frameText(11, FontWeight.SemiBold, -0.56f), color = ink)
                    }
                    Gap(4)
                }
                FrameText(stringResource(R.string.g2_s03_dav_title), Modifier.semantics { heading() }, style = frameText(17, FontWeight.SemiBold, -0.25f),
                    color = MaterialTheme.colorScheme.onSurface)
                Gap(3)
                FrameText(stringResource(R.string.g2_s03_dav_sub), style = frameText(13, FontWeight.Normal, -0.48f), color = GlueckTheme.colors.textMuted)
            }
            Surface(shape = RoundedCornerShape(8.dp), color = if (isDarkTheme) Teal500.copy(alpha = 0.16f) else Teal50,
                border = BorderStroke(1.dp, if (isDarkTheme) Teal300 else Teal125)) {
                Row(Modifier.heightIn(min = 28.dp).widthIn(min = 57.7.dp).padding(start = 11.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ink = if (isDarkTheme) Cyan300 else Teal750
                    Icon(painterResource(R.drawable.ic_star), null, tint = ink, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    FrameText(stringResource(R.string.g2_s03_dav_badge), style = frameText(13, FontWeight.Bold), color = ink, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(14.4.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            S03Tile(stringResource(R.string.g2_drug_name), selected?.medicineName ?: stringResource(R.string.g2_s03_tile_name_value), Modifier.weight(1f))
            S03Tile(stringResource(R.string.g2_s03_tile_strength),
                if (selected == null) stringResource(R.string.g2_s03_tile_pack_value)
                else selected.strengthText ?: selected.dosageForm ?: stringResource(R.string.g2_dav_missing), Modifier.weight(1f))
            S03Tile(stringResource(R.string.g2_s03_tile_reg), selected?.registrationNumber ?: stringResource(R.string.g2_s03_view), Modifier.weight(1f))
        }
        Gap(12)
        FrameCta(stringResource(R.string.g2_take_photo), onScan, Modifier.fillMaxWidth(), height = 46.dp, textSize = 14, enabled = mayChoosePhoto)
    }
}

@Composable
private fun S03Tile(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.fillMaxHeight().heightIn(min = 116.dp).background(GlueckTheme.colors.raisedSurface, RoundedCornerShape(18.dp))
            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        S03Meds(Modifier.fillMaxWidth().height(44.dp), 21.dp, 12.dp)
        Spacer(Modifier.height(8.2.dp))
        FrameText(label, style = frameText(12, FontWeight.SemiBold, -0.59f), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Gap(11)
        FrameText(value, style = frameText(12, FontWeight.Normal, -0.4f), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun S03CardHeading(text: String) =
    FrameText(text, Modifier.semantics { heading() }, style = frameText(13, FontWeight.SemiBold, -0.55f), color = GlueckTheme.colors.textMuted)

@Composable
private fun S03Results(form: ImportForm, actions: ImportActions, editable: Boolean) {
    val selected = form.selected
    val state = if (form.catalog is UiState.Success) form.lookup else form.catalog
    val results = (form.lookup as? UiState.Success)?.data.orEmpty()
    var sourceOpen by rememberSaveable { mutableStateOf(false) }
    FrameCard(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 13.6.dp, bottom = 18.dp)) {
        S03CardHeading(stringResource(R.string.g2_s03_results))
        Spacer(Modifier.height(15.4.dp))
        when {
            selected != null -> {
                S03DrugRow(selected, if (selected in DavCatalogSample.frameEntries) frameLines(selected) else davLines(selected), null)
                Gap(10)
                FrameBadge(stringResource(R.string.g2_dav_selected), FrameTone.SUCCESS)
                Gap(6)
                G2SecondaryButton(R.string.g2_clear_match, actions.clearMatch, enabled = editable)
            }
            form.showsSamples && form.catalog !is UiState.Error -> Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                DavCatalogSample.frameEntries.forEach { drug ->
                    key(drug.sourceId) { S03DrugRow(drug, frameLines(drug), if (editable) ({ actions.select(drug) }) else null) }
                }
            }
            state == UiState.Loading -> G2Feedback(R.string.state_loading)
            state is UiState.Error -> {
                G2Feedback(R.string.g2_dav_source_error, error = true)
                Gap(8)
                G2SecondaryButton(R.string.action_retry, actions.retryDav, enabled = editable)
            }
            state == UiState.Empty -> Column(Modifier.testTag("s03-dav-empty")) { G2Feedback(R.string.g2_dav_no_matches) }
            form.lookup is UiState.Success -> Column(Modifier.testTag("s03-dav-results"), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                if (results.size > 1) G2Feedback(R.string.g2_dav_review_variants)
                results.forEach { drug ->
                    key(drug.sourceId) { S03DrugRow(drug, davLines(drug), if (editable) ({ actions.select(drug) }) else null) }
                }
            }
            else -> G2Feedback(R.string.g2_s03_hint)
        }
        Spacer(Modifier.height(18.5.dp))
        S03CardHeading(stringResource(R.string.g2_s03_source))
        Spacer(Modifier.height(14.5.dp))
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { sourceOpen = true },
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(if (isDarkTheme) Teal500.copy(alpha = 0.22f) else Teal125, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_map_pin), null, Modifier.size(22.dp), tint = if (isDarkTheme) Teal300 else Cyan700)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.2.dp)) {
                FrameText(stringResource(R.string.g2_s03_source_title), style = frameText(15, FontWeight.SemiBold, -0.36f), color = MaterialTheme.colorScheme.onSurface)
                FrameText(stringResource(R.string.g2_s03_source_sub), style = frameText(13, FontWeight.Normal, -0.44f), color = GlueckTheme.colors.textMuted)
            }
            FrameBadge(stringResource(R.string.g2_s03_open), FrameTone.SUCCESS, minWidth = 49.5.dp)
        }
    }
    if (sourceOpen) AlertDialog(
        onDismissRequest = { sourceOpen = false },
        title = { Text(stringResource(R.string.g2_s03_source_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                G2Detail(stringResource(R.string.g2_s03_source_body))
                if (selected == null) G2Detail(stringResource(R.string.g2_s03_source_none))
                else {
                    G2Heading(selected.medicineName)
                    davLines(selected).forEach { G2Detail(it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { sourceOpen = false }) { Text(stringResource(R.string.g2_back)) } },
    )
}

@Composable
private fun frameLines(drug: DavCatalogDrug): List<String> =
    if (drug == DavCatalogSample.frameEntries.first()) listOf(stringResource(R.string.g2_s03_row_a_1), stringResource(R.string.g2_s03_row_a_2))
    else listOf(stringResource(R.string.g2_s03_row_b))

@Composable
private fun davLines(drug: DavCatalogDrug): List<String> {
    val missing = stringResource(R.string.g2_dav_missing)
    return listOf(
        stringResource(R.string.g2_dav_registration, drug.registrationNumber),
        stringResource(R.string.g2_ingredient_value, drug.activeIngredientText ?: missing),
        stringResource(R.string.g2_strength_value, drug.strengthText ?: missing),
        stringResource(R.string.g2_form_value, drug.dosageForm ?: missing),
        stringResource(R.string.g2_manufacturer_value, drug.manufacturerName ?: missing),
    )
}

@Composable
private fun S03DrugRow(drug: DavCatalogDrug, lines: List<String>, onSelect: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = if (lines.size > 2) Alignment.Top else Alignment.CenterVertically) {
        S03Meds(Modifier.size(56.dp), 26.dp, 16.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            FrameText(drug.medicineName, style = frameText(15, FontWeight.SemiBold, -0.43f), color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.2.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { FrameText(it, style = frameText(13, FontWeight.Normal, -0.44f), color = GlueckTheme.colors.textMuted) }
            }
        }
        if (onSelect != null) {
            val label = stringResource(R.string.g2_select_dav, drug.medicineName)
            Box(Modifier.sizeIn(minWidth = GlueckTheme.spacing.minTouchTarget, minHeight = GlueckTheme.spacing.minTouchTarget)
                .clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onSelect), contentAlignment = Alignment.CenterEnd) {
                FrameText(stringResource(R.string.g2_s03_view), Modifier.clearAndSetSemantics { text = AnnotatedString(label) },
                    style = frameText(14, FontWeight.SemiBold, -0.22f), color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun S03PhotoCard(form: ImportForm, actions: ImportActions, mayChoosePhoto: Boolean) {
    FrameCard(padding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            form.attachmentTitle?.let { title ->
                G2Detail(title)
                if (mayChoosePhoto) G2SecondaryButton(R.string.g2_remove_attachment, { actions.attach(null) })
            }
            form.preview?.let { image ->
                Image(image.asImageBitmap(), stringResource(R.string.g2_original_image), Modifier.fillMaxWidth().heightIn(max = 320.dp))
                if (mayChoosePhoto) G2SecondaryButton(
                    if (form.keepEvidence) R.string.g2_photo_attachment_on else R.string.g2_photo_attachment_off,
                    { actions.keepEvidence(!form.keepEvidence) },
                )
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
    }
}

@Composable
private fun S03LinesCard(form: ImportForm, actions: ImportActions, canChange: Boolean, editable: Boolean) {
    FrameCard(padding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            G2Heading(stringResource(R.string.g2_choose_ocr_line))
            if (form.moreLinesThanLimit) G2Feedback(R.string.g2_ocr_limit)
            form.lines.forEach { line ->
                when (line.status) {
                    C03ReviewStatus.CONFIRMED -> G2Detail(stringResource(R.string.g2_line_confirmed, line.text))
                    C03ReviewStatus.REVIEW, C03ReviewStatus.SKIPPED -> {
                        val label = if (line.status == C03ReviewStatus.SKIPPED) stringResource(R.string.g2_line_skipped, line.text) else line.text
                        GlueckButton(label, { actions.chooseLine(line.number) }, Modifier.fillMaxWidth(), enabled = canChange)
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
}

/** Document type, manual fields and the confirm button; nothing is saved before this card is confirmed. */
@Composable
private fun S03ConfirmCard(form: ImportForm, actions: ImportActions, mayChoosePhoto: Boolean, editable: Boolean, showLookup: Boolean, awaitingRetry: Boolean) {
    val selected = form.selected
    val canChangeKind = mayChoosePhoto && form.lines.none { it.status == C03ReviewStatus.CONFIRMED }
    FrameCard(padding = PaddingValues(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            S03CardHeading(stringResource(R.string.g2_import_kind))
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImportKind.entries.forEach { kind ->
                    S03Chip(stringResource(if (kind == ImportKind.PRESCRIPTION) R.string.g2_prescription else R.string.g2_receipt), 100.dp, 38.dp,
                        canChangeKind, form.kind == kind) { actions.kind(kind) }
                }
            }
            if (form.kind == ImportKind.RECEIPT) {
                G2Detail(stringResource(R.string.g2_receipt_hint))
                if (!form.demo) GlueckTextField(form.householdId, actions.household, stringResource(R.string.g2_household_id), enabled = mayChoosePhoto)
            }
            if (showLookup && selected == null) {
                G2Heading(stringResource(R.string.g2_manual_entry))
                GlueckTextField(form.name, actions.name, stringResource(R.string.g2_drug_name), enabled = editable)
                GlueckTextField(form.ingredient, actions.ingredient, stringResource(R.string.g2_ingredient), enabled = editable)
                GlueckTextField(form.strength, actions.strength, stringResource(R.string.g2_strength), enabled = editable)
                GlueckTextField(form.form, actions.form, stringResource(R.string.g2_dosage_form), enabled = editable)
            }
            form.errorRes?.let { G2Feedback(it, error = true) }
            val saved = form.saved
            if (saved != null) {
                G2Feedback(if (saved.kind == ImportKind.RECEIPT) R.string.g2_receipt_saved else R.string.g2_prescription_saved)
                G2SecondaryButton(R.string.g2_new_entry, actions.reset)
            } else if (form.errorRes != null || form.lines.isEmpty() || editable) {
                GlueckButton(
                    stringResource(if (selected == null) R.string.g2_confirm_manual_line else R.string.g2_confirm_import),
                    actions.save, Modifier.fillMaxWidth(),
                    enabled = form.canConfirm && !awaitingRetry, loading = form.saving,
                )
            }
        }
    }
}

private class C03PhotoActions(val camera: () -> Unit, val gallery: () -> Unit)

@Composable
private fun rememberC03PhotoActions(actions: ImportActions): C03PhotoActions {
    if (LocalInspectionMode.current) return C03PhotoActions({}, {})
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
    return C03PhotoActions(
        camera = {
            actions.startCamera()?.let { uri ->
                try {
                    takePhoto.launch(uri)
                } catch (_: ActivityNotFoundException) {
                    actions.cameraFailed()
                } catch (_: SecurityException) {
                    actions.cameraFailed()
                }
            }
        },
        gallery = {
            try {
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } catch (_: ActivityNotFoundException) {
                actions.pickerFailed()
            } catch (_: SecurityException) {
                actions.pickerFailed()
            }
        },
    )
}
