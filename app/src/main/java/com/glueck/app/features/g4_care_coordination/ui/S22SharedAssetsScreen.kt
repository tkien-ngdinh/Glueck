package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g4_care_coordination.data.AssetReservationSlot
import com.glueck.app.features.g4_care_coordination.data.CareAssetItem
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus

/**
 * S22 Shared Care Assets & Mock QR Custody screen (C22).
 * Demonstrates interval reservation, overlap blocking, mock QR check-in/return, and condition lock.
 */
@Composable
fun S22SharedAssetsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: S22SharedAssetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    S22SharedAssetsContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onQrChanged = viewModel::onQrInputChanged,
        onConditionChanged = viewModel::onConditionNoteChanged,
        onCheckInQr = { viewModel.checkInByQr() },
        onReturnGood = { viewModel.returnByQr(needsCheck = false, outOfService = false) },
        onReportBroken = { viewModel.returnByQr(needsCheck = false, outOfService = true) },
        onReserve = { assetId, start, end -> viewModel.reserveAsset(assetId, "Quỳnh", start, end) },
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun S22SharedAssetsContent(
    state: S22UiState,
    onNavigateBack: () -> Unit,
    onQrChanged: (String) -> Unit,
    onConditionChanged: (String) -> Unit,
    onCheckInQr: () -> Unit,
    onReturnGood: () -> Unit,
    onReportBroken: () -> Unit,
    onReserve: (String, Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        G4ScreenHeader(
            title = stringResource(R.string.g4_s22_title),
            onNavigateBack = onNavigateBack,
        )

        G4FeedbackBanner(state.feedback)

        // Mock QR Check-In / Return Card (CameraX is Week 3 scope)
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Text(
                    text = stringResource(R.string.g4_s22_qr_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                GlueckTextField(
                    value = state.qrInput,
                    onValueChange = onQrChanged,
                    label = stringResource(R.string.g4_s22_qr_input_label),
                    placeholder = stringResource(R.string.g4_s22_qr_input_placeholder),
                )
                GlueckTextField(
                    value = state.conditionNoteInput,
                    onValueChange = onConditionChanged,
                    label = stringResource(R.string.g4_s22_condition_label),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    GlueckButton(
                        text = stringResource(R.string.g4_s22_btn_checkin),
                        onClick = onCheckInQr,
                        leadingIcon = Icons.Rounded.QrCodeScanner,
                    )
                    GlueckButton(
                        text = stringResource(R.string.g4_s22_btn_return_ok),
                        onClick = onReturnGood,
                        variant = GlueckButtonVariant.Secondary,
                    )
                    GlueckButton(
                        text = stringResource(R.string.g4_s22_btn_report_broken),
                        onClick = onReportBroken,
                        variant = GlueckButtonVariant.Danger,
                        leadingIcon = Icons.Rounded.ReportProblem,
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.g4_s22_assets_section, state.assets.size),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        state.assets.forEach { asset ->
            val tone = when (asset.status) {
                CareAssetStatus.AVAILABLE -> GlueckBadgeTone.Success
                CareAssetStatus.RESERVED -> GlueckBadgeTone.Info
                CareAssetStatus.IN_USE -> GlueckBadgeTone.Warning
                CareAssetStatus.NEEDS_CHECK -> GlueckBadgeTone.Warning
                CareAssetStatus.OUT_OF_SERVICE -> GlueckBadgeTone.Danger
            }
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = asset.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckStatusBadge(text = careAssetStatusLabel(asset.status), tone = tone)
                    }
                    Text(
                        text = "QR: ${asset.qrCode} · ${asset.conditionNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (asset.currentHolderName != null) {
                            stringResource(R.string.g4_s22_holder, asset.currentHolderName)
                        } else {
                            stringResource(R.string.g4_s22_holder_none)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (asset.reservations.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            asset.reservations.forEach { slot ->
                                GlueckStatusBadge(
                                    text = "${slot.borrowerName} (${slot.windowLabel()})",
                                    tone = GlueckBadgeTone.Neutral,
                                )
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        GlueckButton(
                            text = stringResource(R.string.g4_s22_btn_reserve_slot),
                            onClick = { onReserve(asset.assetId, 10, 12) },
                            variant = GlueckButtonVariant.Secondary,
                        )
                        GlueckButton(
                            text = stringResource(R.string.g4_s22_btn_reserve_conflict),
                            onClick = { onReserve(asset.assetId, 9, 11) },
                            variant = GlueckButtonVariant.Secondary,
                        )
                    }
                }
            }
        }

        DisclaimerBanner()
    }
}

private fun previewS22State(): S22UiState = S22UiState(
    assets = listOf(
        CareAssetItem(
            assetId = "a-1",
            householdId = "household-demo-001",
            name = "Omron HEM-7120",
            qrCode = "GLUECK-ASSET-BP01",
            currentHolderName = "Phòng Ông Nội",
            status = CareAssetStatus.AVAILABLE,
            conditionNote = "OK · Battery 100%",
            reservations = listOf(AssetReservationSlot("r-1", "Chị Lan", 8, 10)),
        ),
    ),
)

@Preview(name = "S22 Light VI", showBackground = true)
@Composable
private fun PreviewS22Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S22SharedAssetsContent(previewS22State(), {}, {}, {}, {}, {}, {}, { _, _, _ -> })
    }
}

@Preview(name = "S22 Light EN", locale = "en", showBackground = true)
@Composable
private fun PreviewS22LightEn() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S22SharedAssetsContent(previewS22State(), {}, {}, {}, {}, {}, {}, { _, _, _ -> })
    }
}

@Preview(name = "S22 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS22DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) {
        S22SharedAssetsContent(previewS22State(), {}, {}, {}, {}, {}, {}, { _, _, _ -> })
    }
}
