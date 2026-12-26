package com.glueck.app.features.g5_experience_location.ui.emergency

import android.content.ClipData
import android.content.Intent
import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckSwitch
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.model.EmergencyContact
import com.glueck.app.features.g5_experience_location.model.ShortEmergencyCard
import com.glueck.app.features.g5_experience_location.ui.common.G5ActionRow
import com.glueck.app.features.g5_experience_location.ui.common.G5BodyText
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.ui.common.G5WarningCard
import androidx.core.content.FileProvider
import com.glueck.app.core.contracts.RenderedPdfReport
import com.glueck.app.features.g5_experience_location.ui.common.g5FormatTime
import java.io.File

@Composable
fun EmergencyCardRoute(
    onBack: () -> Unit,
    viewModel: EmergencyCardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val simulateStale by viewModel.simulateStale.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val allergiesShared by viewModel.allergiesShared.collectAsStateWithLifecycle()
    val medsShared by viewModel.medsShared.collectAsStateWithLifecycle()
    val minimalShare by viewModel.minimalShare.collectAsStateWithLifecycle()
    val showSourceDialog by viewModel.showSourceDialog.collectAsStateWithLifecycle()
    val showEditDialog by viewModel.showEditDialog.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val shortCardPreview by viewModel.shortCardPreview.collectAsStateWithLifecycle()
    val renderedPdf by viewModel.renderedPdf.collectAsStateWithLifecycle()
    val isExportingPdf by viewModel.isExportingPdf.collectAsStateWithLifecycle()

    EmergencyCardScreen(
        state = state,
        simulateStale = simulateStale,
        messageRes = message,
        allergiesShared = allergiesShared,
        medsShared = medsShared,
        minimalShare = minimalShare,
        showSourceDialog = showSourceDialog,
        showEditDialog = showEditDialog,
        isSaving = isSaving,
        shortCardPreview = shortCardPreview,
        renderedPdf = renderedPdf,
        isExportingPdf = isExportingPdf,
        onBack = onBack,
        onRetry = viewModel::retry,
        onToggleSimulateStale = viewModel::toggleSimulateStale,
        onCall115 = viewModel::triggerEmergencyCall115,
        onToggleAllergiesShared = viewModel::setAllergiesShared,
        onToggleMedsShared = viewModel::setMedsShared,
        onToggleMinimalShare = viewModel::setMinimalShare,
        onToggleLockScreenShare = viewModel::setLockScreenShareEnabled,
        onOpenEditDialog = viewModel::openEditDialog,
        onCloseEditDialog = viewModel::closeEditDialog,
        onSaveCardEdits = viewModel::saveCardEdits,
        onOpenSource = viewModel::openSource,
        onCloseSource = viewModel::closeSource,
        onExportShortCard = viewModel::exportAndOpenShortCard,
        onCloseShortCardPreview = viewModel::closeShortCardPreview,
        onSharePdfFailed = viewModel::reportSharePdfError,
    )
}

@Composable
fun EmergencyCardScreen(
    state: UiState<EmergencyCardSnapshot>,
    simulateStale: Boolean,
    messageRes: Int?,
    allergiesShared: Boolean = true,
    medsShared: Boolean = true,
    minimalShare: Boolean = false,
    showSourceDialog: Boolean = false,
    showEditDialog: Boolean = false,
    isSaving: Boolean = false,
    shortCardPreview: ShortEmergencyCard? = null,
    renderedPdf: RenderedPdfReport? = null,
    isExportingPdf: Boolean = false,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleSimulateStale: () -> Unit,
    onCall115: () -> Unit,
    onToggleAllergiesShared: (Boolean) -> Unit = {},
    onToggleMedsShared: (Boolean) -> Unit = {},
    onToggleMinimalShare: (Boolean) -> Unit = {},
    onToggleLockScreenShare: (Boolean) -> Unit = {},
    onOpenEditDialog: () -> Unit = {},
    onCloseEditDialog: () -> Unit = {},
    onSaveCardEdits: (String, String, String, String, String, String) -> Unit = { _, _, _, _, _, _ -> },
    onOpenSource: () -> Unit = {},
    onCloseSource: () -> Unit = {},
    onExportShortCard: () -> Unit = {},
    onCloseShortCardPreview: () -> Unit = {},
    onSharePdfFailed: () -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = spacing.screenPadding,
                end = spacing.screenPadding,
                top = 11.dp,
                bottom = spacing.screenPadding,
            ),
    ) {
        // Back button -> y=52..96
        GlueckCircleIconButton(
            iconRes = R.drawable.ic_chevron_left,
            contentDescription = stringResource(R.string.nav_back),
            onClick = onBack,
            sizeDp = 48.dp,
            bordered = false,
        )

        Spacer(modifier = Modifier.height(7.dp))

        // Title -> y=114..154
        Text(
            text = stringResource(R.string.showcase_s12_title),
            style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.88).sp),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )

        Spacer(modifier = Modifier.height(10.dp))

        G5Notice(messageRes)

        G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s12_empty) { card ->
            Column {
            val updatedFormatted = g5FormatTime(card.sourceUpdatedAtEpochMillis)

            // ICE Card matching Figma 2062:1389 / 2062:1500 (380x98, red/pink 1dp border)
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (isDark) Color(0xFF7F413E) else Color(0xFFFECDCA)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 98.dp)
                    .clickable(onClick = onOpenSource),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.cardPadding, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.lg),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFEE4E2)),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFD92D20)),
                        ) {
                            Text(
                                text = stringResource(R.string.showcase_s12_sos_label),
                                style = GlueckTextStyles.label14Bold.scaledForEasyMode(),
                                color = Color.White,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = card.displayName,
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.showcase_s12_sos_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                        Text(
                            text = if (card.isStaleSource) {
                                stringResource(R.string.g5_s12_stale_warning, updatedFormatted)
                            } else {
                                stringResource(R.string.showcase_s12_ice_updated)
                            },
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = if (card.isStaleSource) extended.danger else extended.textMuted,
                        )
                    }
                }
            }

            if (card.isStaleSource) {
                Spacer(modifier = Modifier.height(10.dp))
                G5WarningCard(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = extended.danger,
                        )
                        Text(
                            text = stringResource(R.string.g5_s12_stale_warning, updatedFormatted),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(17.dp))

            Text(
                text = stringResource(R.string.showcase_s12_trusted_title),
                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                color = extended.textMuted,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .semantics { heading() },
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Contact card -> natural height so 1 contact has no empty gap (2 contacts ~= 148dp)
            GlueckCard(
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                border = null,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    card.contacts.forEachIndexed { index, contact ->
                        EmergencyContactRow(
                            contact = contact,
                            avatarRes = if (index == 0) R.drawable.avatar_me else R.drawable.avatar_ha,
                            showAddAction = index > 0,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(17.dp))

            Text(
                text = stringResource(R.string.showcase_s12_medical_section),
                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                color = extended.textMuted,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .semantics { heading() },
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Share card -> y=520..743 (223dp, borderless, exact 21dp row spacing)
            GlueckCard(
                modifier = Modifier.heightIn(min = 223.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(start = 18.dp, end = 21.dp, top = 18.dp, bottom = 19.dp),
                border = null,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(21.dp)) {
                    S12ToggleRow(
                        iconRes = R.drawable.ic_shield_check,
                        iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                        title = stringResource(R.string.showcase_s12_row_1_title),
                        subtitle = stringResource(R.string.showcase_s12_row_1_sub),
                        checked = allergiesShared,
                        onCheckedChange = onToggleAllergiesShared,
                        onRowClick = onOpenSource,
                    )
                    S12ToggleRow(
                        iconRes = R.drawable.ic_lock,
                        iconBg = if (isDark) Color(0xFF182D2F) else Color(0xFFEAF8F5),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                        title = stringResource(R.string.showcase_s12_row_2_title),
                        subtitle = stringResource(R.string.showcase_s12_row_2_sub),
                        checked = medsShared,
                        onCheckedChange = onToggleMedsShared,
                        onRowClick = onOpenSource,
                    )
                    S12ToggleRow(
                        iconRes = R.drawable.ic_nav_profiles,
                        iconBg = if (isDark) Color(0xFF392234) else Color(0xFFFDF2FA),
                        iconTint = if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777),
                        title = stringResource(R.string.showcase_s12_row_3_title),
                        subtitle = stringResource(R.string.showcase_s12_row_3_sub),
                        checked = minimalShare,
                        onCheckedChange = onToggleMinimalShare,
                    )
                    S12ToggleRow(
                        iconRes = R.drawable.ic_lock,
                        iconBg = if (isDark) Color(0xFF182D2F) else Color(0xFFEAF8F5),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                        title = stringResource(R.string.g5_s12_lockscreen_title),
                        subtitle = stringResource(R.string.g5_s12_lockscreen_sub),
                        checked = card.lockScreenShareEnabled,
                        onCheckedChange = onToggleLockScreenShare,
                    )
                }
            }

            // Keep initial 915dp viewport matching Figma S12 cleanly while exposing C12 acceptance actions on scroll
            Spacer(modifier = Modifier.height(180.dp))

            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                G5ActionRow {
                    G5ChoiceChip(
                        label = stringResource(R.string.g5_s12_edit_card),
                        selected = showEditDialog,
                        onClick = onOpenEditDialog,
                    )
                    G5ChoiceChip(
                        label = stringResource(R.string.g5_s12_open_source),
                        selected = false,
                        onClick = onOpenSource,
                    )
                    G5ChoiceChip(
                        label = stringResource(
                            if (isExportingPdf) R.string.g5_s12_exporting_pdf else R.string.g5_s12_export_short,
                        ),
                        selected = shortCardPreview != null || isExportingPdf,
                        onClick = { if (!isExportingPdf) onExportShortCard() },
                    )
                    G5ChoiceChip(
                        label = stringResource(R.string.g5_s12_toggle_stale),
                        selected = simulateStale,
                        onClick = onToggleSimulateStale,
                    )
                }

                GlueckButton(
                    text = stringResource(R.string.g5_s12_call_115),
                    onClick = onCall115,
                    variant = GlueckButtonVariant.Danger,
                    leadingIcon = Icons.Rounded.Call,
                    modifier = Modifier.fillMaxWidth(),
                )

                G5BodyText(text = stringResource(R.string.g5_s12_not_medical_emergency), muted = true)
            }

            if (showEditDialog) {
                var editName by rememberSaveable(card) { mutableStateOf(card.displayName) }
                var editBlood by rememberSaveable(card) { mutableStateOf(card.bloodType) }
                var editAllergies by rememberSaveable(card) { mutableStateOf(card.allergies.joinToString(", ")) }
                var editConditions by rememberSaveable(card) { mutableStateOf(card.conditions.joinToString(", ")) }
                var editContactName by rememberSaveable(card) { mutableStateOf(card.contacts.firstOrNull()?.name.orEmpty()) }
                var editContactPhone by rememberSaveable(card) { mutableStateOf(card.contacts.firstOrNull()?.phone.orEmpty()) }

                AlertDialog(
                    onDismissRequest = onCloseEditDialog,
                    title = { Text(stringResource(R.string.g5_s12_edit_title)) },
                    text = {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            OutlinedTextField(
                                value = editName,
                                onValueChange = { editName = it },
                                label = { Text(stringResource(R.string.g5_s12_field_name)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = editBlood,
                                onValueChange = { editBlood = it },
                                label = { Text(stringResource(R.string.g5_s12_field_blood)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = editAllergies,
                                onValueChange = { editAllergies = it },
                                label = { Text(stringResource(R.string.g5_s12_field_allergies)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = editConditions,
                                onValueChange = { editConditions = it },
                                label = { Text(stringResource(R.string.g5_s12_field_conditions)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = editContactName,
                                onValueChange = { editContactName = it },
                                label = { Text(stringResource(R.string.g5_s12_field_contact_name)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = editContactPhone,
                                onValueChange = { editContactPhone = it },
                                label = { Text(stringResource(R.string.g5_s12_field_contact_phone)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = !isSaving,
                            onClick = {
                                onSaveCardEdits(
                                    editName,
                                    editBlood,
                                    editAllergies,
                                    editConditions,
                                    editContactName,
                                    editContactPhone,
                                )
                            },
                        ) {
                            Text(stringResource(R.string.g5_s12_save))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = onCloseEditDialog) {
                            Text(stringResource(R.string.g5_s12_close))
                        }
                    },
                )
            }

            if (showSourceDialog) {
                AlertDialog(
                    onDismissRequest = onCloseSource,
                    icon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                    title = { Text(stringResource(R.string.g5_s12_source_dialog_title)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            G5BodyText("${card.displayName} (${card.profileId})")
                            G5BodyText(stringResource(R.string.g5_s12_blood_type, card.bloodType))
                            G5BodyText("${stringResource(R.string.g5_s12_allergies)}: ${card.allergies.joinToString(", ")}")
                            G5BodyText("${stringResource(R.string.g5_s12_conditions)}: ${card.conditions.joinToString(", ")}")
                            G5BodyText("${stringResource(R.string.g5_s12_medications)}: ${card.activeMedications.joinToString("; ")}")
                            card.latestVitalsSummary?.let {
                                G5BodyText("${stringResource(R.string.g5_s12_latest_vitals)}: $it")
                            }
                            G5BodyText(
                                text = stringResource(R.string.g5_s12_source_fresh, updatedFormatted),
                                muted = true,
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = onCloseSource) {
                            Text(stringResource(R.string.g5_s12_close))
                        }
                    },
                )
            }

            if (shortCardPreview != null) {
                val staleBadgeText = stringResource(R.string.g5_s12_short_card_stale_badge)
                val exportTitle = stringResource(R.string.g5_s12_short_card_export_open)
                var isSharingPdf by remember(shortCardPreview) { mutableStateOf(false) }
                AlertDialog(
                    onDismissRequest = onCloseShortCardPreview,
                    icon = { Icon(Icons.Rounded.IosShare, contentDescription = null) },
                    title = { Text(stringResource(R.string.g5_s12_short_card_title)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            if (shortCardPreview.isStaleSource) {
                                GlueckStatusBadge(
                                    text = staleBadgeText,
                                    tone = GlueckBadgeTone.Danger,
                                )
                            }
                            G5BodyText(shortCardPreview.subtitle, muted = true)
                            shortCardPreview.summaryLines.forEach { line ->
                                G5BodyText("• $line")
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = renderedPdf != null && !isSharingPdf,
                            onClick = {
                                if (isSharingPdf) return@TextButton
                                val pdf = renderedPdf ?: run {
                                    onSharePdfFailed()
                                    onCloseShortCardPreview()
                                    return@TextButton
                                }
                                val subject = shortCardPreview.title
                                isSharingPdf = true
                                scope.launch {
                                    try {
                                        val shareIntent = withContext(Dispatchers.IO) {
                                            runCatching {
                                                val dir = File(context.cacheDir, "c12-reports").apply { mkdirs() }
                                                // Prune previous exported PDFs to avoid accumulating PHI copies in cache.
                                                dir.listFiles()?.forEach { old -> old.delete() }
                                                val safeName = pdf.fileName
                                                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                                    .ifBlank { "ice_card.pdf" }
                                                val pdfFile = File(dir, safeName)
                                                val canonicalDir = dir.canonicalPath + File.separator
                                                check(pdfFile.canonicalPath.startsWith(canonicalDir)) {
                                                    "Invalid PDF output path"
                                                }
                                                pdfFile.writeBytes(pdf.pdfBytes)
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.c12.report",
                                                    pdfFile,
                                                )
                                                Intent(Intent.ACTION_SEND).apply {
                                                    type = "application/pdf"
                                                    putExtra(Intent.EXTRA_SUBJECT, subject)
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    clipData = ClipData.newRawUri("", uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                            }.getOrNull()
                                        }
                                        if (shareIntent == null) {
                                            onSharePdfFailed()
                                        } else {
                                            val launched = runCatching {
                                                context.startActivity(
                                                    Intent.createChooser(shareIntent, exportTitle),
                                                )
                                            }.isSuccess
                                            if (!launched) {
                                                onSharePdfFailed()
                                            }
                                        }
                                        onCloseShortCardPreview()
                                    } finally {
                                        isSharingPdf = false
                                    }
                                }
                            },
                        ) {
                            Text(exportTitle)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = onCloseShortCardPreview) {
                            Text(stringResource(R.string.g5_s12_close))
                        }
                    },
                )
            }
            }
        }
    }
}

@Composable
private fun EmergencyContactRow(
    contact: EmergencyContact,
    @DrawableRes avatarRes: Int,
    showAddAction: Boolean,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val initials = contact.name.split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        GlueckAvatar(
            initials = initials.ifEmpty { "LH" },
            avatarRes = avatarRes,
            sizeDp = 44.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.name,
                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = contact.relation,
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
        }
        if (showAddAction) {
            Text(
                text = stringResource(R.string.showcase_s12_add_contact),
                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = extended.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun S12ToggleRow(
    @DrawableRes iconRes: Int,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onRowClick: (() -> Unit)? = null,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onRowClick != null) Modifier.clickable(onClick = onRowClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = iconBg,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
        }
        GlueckSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Preview(showBackground = true, locale = "vi")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "vi")
@Composable
private fun EmergencyCardScreenPreview() {
    GlueckTheme {
        EmergencyCardScreen(
            state = UiState.Success(
                EmergencyCardSnapshot(
                    profileId = "profile-self-001",
                    displayName = "Nguyễn Minh Anh",
                    bloodType = "O+",
                    allergies = listOf("Penicillin", "Hải sản có vỏ"),
                    conditions = listOf("Tăng huyết áp", "Đái tháo đường type 2"),
                    activeMedications = listOf("Metformin 500mg - 1 viên sau ăn sáng"),
                    latestVitalsSummary = "Huyết áp: 128/78 mmHg",
                    contacts = listOf(
                        EmergencyContact("Mẹ", "Liên hệ gia đình", "0903 112 233"),
                        EmergencyContact("Nguyễn Thu Hà", "Người chăm sóc", "0918 445 566"),
                    ),
                    sourceUpdatedAtEpochMillis = 1_760_000_000_000L,
                    isStaleSource = false,
                ),
            ),
            simulateStale = false,
            messageRes = null,
            onBack = {},
            onRetry = {},
            onToggleSimulateStale = {},
            onCall115 = {},
        )
    }
}
