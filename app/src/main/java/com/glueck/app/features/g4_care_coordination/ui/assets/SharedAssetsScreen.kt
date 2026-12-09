package com.glueck.app.features.g4_care_coordination.ui.assets

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.AssetCondition
import com.glueck.app.features.g4_care_coordination.model.AssetStatus
import com.glueck.app.features.g4_care_coordination.model.SharedAsset
import com.glueck.app.features.g4_care_coordination.ui.common.G4ActionRow
import com.glueck.app.features.g4_care_coordination.ui.common.G4BodyText
import com.glueck.app.features.g4_care_coordination.ui.common.G4CardColumn
import com.glueck.app.features.g4_care_coordination.ui.common.G4ChoiceChip
import com.glueck.app.features.g4_care_coordination.ui.common.G4HeroCard
import com.glueck.app.features.g4_care_coordination.ui.common.G4IconBox
import com.glueck.app.features.g4_care_coordination.ui.common.G4Notice
import com.glueck.app.features.g4_care_coordination.ui.common.G4Screen
import com.glueck.app.features.g4_care_coordination.ui.common.G4SectionTitleText
import com.glueck.app.features.g4_care_coordination.ui.common.G4StateHost
import com.glueck.app.features.g4_care_coordination.ui.common.g4AccountLabel

@Composable
fun SharedAssetsRoute(
    onBack: () -> Unit,
    viewModel: SharedAssetsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    SharedAssetsScreen(
        state = state,
        form = form,
        messageRes = message,
        onBack = onBack,
        onRetry = viewModel::retry,
        onUpdateForm = viewModel::updateForm,
        onReserveAsset = viewModel::reserveAsset,
        onSubmitQrHandover = viewModel::submitQrHandover,
    )
}

@Composable
fun SharedAssetsScreen(
    state: UiState<List<SharedAsset>>,
    form: QrHandoverFormState,
    messageRes: Int?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onUpdateForm: (String, AssetCondition, String) -> Unit,
    onReserveAsset: (String) -> Unit,
    onSubmitQrHandover: () -> Unit,
) {
    G4Screen(titleRes = GlueckScreen.S22SharedAssets.titleRes, onBack = onBack) {
        G4Notice(messageRes)

        G4StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g4_s22_empty) { assets ->
            G4HeroCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                ) {
                    Icon(imageVector = Icons.Rounded.QrCodeScanner, contentDescription = null)
                    Text(
                        text = stringResource(R.string.g4_s22_qr_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                G4ActionRow {
                    assets.forEach { asset ->
                        G4ChoiceChip(
                            label = asset.qrCode,
                            selected = form.qrCode.equals(asset.qrCode, ignoreCase = true),
                            onClick = { onUpdateForm(asset.qrCode, form.condition, form.note) },
                        )
                    }
                }

                GlueckTextField(
                    value = form.qrCode,
                    onValueChange = { onUpdateForm(it, form.condition, form.note) },
                    label = stringResource(R.string.g4_s22_qr_input_label),
                    enabled = !form.submitting,
                )

                G4ActionRow {
                    AssetCondition.entries.forEach { cond ->
                        val labelRes = when (cond) {
                            AssetCondition.GOOD -> R.string.g4_s22_cond_good
                            AssetCondition.FAIR -> R.string.g4_s22_cond_fair
                            AssetCondition.NEEDS_CHECK -> R.string.g4_s22_cond_needs_check
                        }
                        G4ChoiceChip(
                            label = stringResource(labelRes),
                            selected = form.condition == cond,
                            onClick = { onUpdateForm(form.qrCode, cond, form.note) },
                        )
                    }
                }

                GlueckTextField(
                    value = form.note,
                    onValueChange = { onUpdateForm(form.qrCode, form.condition, it) },
                    label = stringResource(R.string.g4_s22_qr_note_label),
                    enabled = !form.submitting,
                )

                GlueckButton(
                    text = stringResource(R.string.g4_s22_qr_submit),
                    onClick = onSubmitQrHandover,
                    enabled = form.qrCode.isNotBlank(),
                    loading = form.submitting,
                    leadingIcon = Icons.Rounded.QrCodeScanner,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            G4SectionTitleText(stringResource(R.string.g4_s22_assets_section, assets.size))
            assets.forEach { asset ->
                AssetCard(
                    asset = asset,
                    onReserve = { onReserveAsset(asset.assetId) },
                    onFillQr = { onUpdateForm(asset.qrCode, form.condition, form.note) },
                )
            }
        }
    }
}

@Composable
private fun AssetCard(
    asset: SharedAsset,
    onReserve: () -> Unit,
    onFillQr: () -> Unit,
) {
    val (statusRes, tone, icon) = when (asset.status) {
        AssetStatus.AVAILABLE -> Triple(R.string.g4_s22_status_available, GlueckBadgeTone.Success, Icons.Rounded.CheckCircle)
        AssetStatus.RESERVED -> Triple(R.string.g4_s22_status_reserved, GlueckBadgeTone.Warning, Icons.Rounded.Schedule)
        AssetStatus.CHECKED_OUT -> Triple(R.string.g4_s22_status_checked_out, GlueckBadgeTone.Info, Icons.Rounded.QrCode2)
        AssetStatus.MAINTENANCE -> Triple(R.string.g4_s22_status_maintenance, GlueckBadgeTone.Danger, Icons.Rounded.Warning)
    }

    G4CardColumn {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                modifier = Modifier.weight(1f),
            ) {
                G4IconBox(icon = Icons.Rounded.MedicalServices)
                Column {
                    Text(text = asset.name, style = MaterialTheme.typography.titleSmall)
                    G4BodyText("QR: ${asset.qrCode}", muted = true)
                }
            }
            GlueckStatusBadge(text = stringResource(statusRes), tone = tone, icon = icon)
        }

        asset.currentHolderId?.let { holder ->
            G4BodyText(stringResource(R.string.g4_s22_holder, g4AccountLabel(holder)), muted = true)
        }
        asset.reservedById?.let { reservedBy ->
            G4BodyText(stringResource(R.string.g4_s22_reserved_by, g4AccountLabel(reservedBy)), muted = true)
        }

        G4ActionRow {
            if (asset.status == AssetStatus.AVAILABLE) {
                GlueckButton(
                    text = stringResource(R.string.g4_s22_reserve),
                    onClick = onReserve,
                    variant = GlueckButtonVariant.Secondary,
                    leadingIcon = Icons.Rounded.BookmarkAdd,
                )
            }
            GlueckButton(
                text = stringResource(R.string.g4_s22_fill_qr),
                onClick = onFillQr,
                variant = GlueckButtonVariant.Secondary,
                leadingIcon = Icons.Rounded.QrCode2,
            )
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SharedAssetsScreenPreview() {
    GlueckTheme {
        SharedAssetsScreen(
            state = UiState.Success(
                listOf(
                    SharedAsset(
                        assetId = "asset-01",
                        householdId = "household-01",
                        name = "Máy đo huyết áp bắp tay Omron",
                        qrCode = "GLUECK-ASSET-01",
                        currentHolderId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                        reservedById = null,
                        condition = AssetCondition.GOOD,
                        status = AssetStatus.CHECKED_OUT,
                        custodyLog = emptyList(),
                    ),
                ),
            ),
            form = QrHandoverFormState(),
            messageRes = null,
            onBack = {},
            onRetry = {},
            onUpdateForm = { _, _, _ -> },
            onReserveAsset = {},
            onSubmitQrHandover = {},
        )
    }
}
