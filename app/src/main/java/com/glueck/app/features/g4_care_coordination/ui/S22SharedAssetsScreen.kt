package com.glueck.app.features.g4_care_coordination.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTealIconBox
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g4_care_coordination.data.AssetReservationSlot
import com.glueck.app.features.g4_care_coordination.data.CareAssetItem
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus

/**
 * S22 · Mượn thiết bị bằng QR (Figma 2062:8151 Light / 2062:8459 Dark).
 * Combines the Figma QR custody pass with full reservation, QR check-in/return, and condition lock flows.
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
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val context = LocalContext.current
    var copiedNotice by remember { mutableStateOf(false) }

    val assetCodeDisplay = stringResource(R.string.g4_figma_s22_code_default)
    val borrowRecordDisplay = stringResource(R.string.g4_figma_s22_record_default)
    val primaryAsset = state.assets.firstOrNull()

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        copiedNotice = true
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 11.dp, bottom = spacing.md),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar: Back circle + "Chi tiết bàn giao" pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_chevron_left,
                    contentDescription = stringResource(R.string.g4_back_content_desc),
                    sizeDp = 44.dp,
                    bordered = false,
                    onClick = onNavigateBack,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_figma_s22_detail_pill),
                            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Centered Title & Subtitle matching Figma 2062:8151
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.g4_figma_s22_title),
                    style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.g4_figma_s22_subtitle),
                    style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                    textAlign = TextAlign.Center,
                )
            }

            if (copiedNotice) {
                G4FeedbackBanner(G4FeedbackMessage(R.string.g4_figma_s22_copied_msg))
            } else {
                G4FeedbackBanner(state.feedback)
            }

            // QR Display Card matching Figma
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.White,
                        border = if (!isDark) BorderStroke(1.dp, Color(0xFFEAECF0)) else null,
                        modifier = Modifier.size(220.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(18.dp),
                        ) {
                            S22QrCodeMatrix(modifier = Modifier.fillMaxSize())
                            GlueckTealIconBox(
                                iconRes = R.drawable.ic_nav_tracking,
                                sizeDp = 46,
                                iconSizeDp = 24,
                                cornerRadiusDp = 14.dp,
                                useBrandMark = true,
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = assetCodeDisplay,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.g4_figma_s22_code_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }
                }
            }

            // Asset Metadata Card (3 rows matching Figma)
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    S22MetaCopyRow(
                        label = stringResource(R.string.g4_figma_s22_row_code),
                        value = assetCodeDisplay,
                        onCopy = { copyToClipboard("asset_code", primaryAsset?.qrCode ?: assetCodeDisplay) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    S22MetaCopyRow(
                        label = stringResource(R.string.g4_figma_s22_row_record),
                        value = borrowRecordDisplay,
                        onCopy = { copyToClipboard("borrow_record", borrowRecordDisplay) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.g4_figma_s22_row_status),
                            style = MaterialTheme.typography.bodyMedium,
                            color = extended.textMuted,
                        )
                        Text(
                            text = stringResource(R.string.g4_figma_s22_status_waiting),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Below-the-fold mock QR input & asset inventory list from #52
            Spacer(modifier = Modifier.height(10.dp))

            GlueckCard(border = null) {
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
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxWidth(),
            )

            state.assets.forEach { asset ->
                GlueckCard(border = null) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = asset.name,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            GlueckStatusBadge(
                                text = careAssetStatusLabel(asset.status),
                                tone = when (asset.status) {
                                    CareAssetStatus.AVAILABLE -> GlueckBadgeTone.Success
                                    CareAssetStatus.RESERVED -> GlueckBadgeTone.Info
                                    CareAssetStatus.IN_USE, CareAssetStatus.NEEDS_CHECK -> GlueckBadgeTone.Warning
                                    CareAssetStatus.OUT_OF_SERVICE -> GlueckBadgeTone.Danger
                                },
                            )
                        }
                        Text(
                            text = "QR: ${asset.qrCode} · ${asset.conditionNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textMuted,
                        )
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

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom Dual Pill CTA Row matching Figma ("Quét mã" | "Chia sẻ mã")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                onClick = {
                    val code = state.qrInput.ifBlank { primaryAsset?.qrCode ?: "GLUECK-ASSET-BP01" }
                    onQrChanged(code)
                    onCheckInQr()
                },
                modifier = Modifier
                    .weight(0.45f)
                    .heightIn(min = 54.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.g4_figma_s22_btn_scan),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Button(
                onClick = { copyToClipboard("asset_qr", primaryAsset?.qrCode ?: assetCodeDisplay) },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.saveCtaSurface,
                    contentColor = extended.onSaveCta,
                ),
                modifier = Modifier
                    .weight(0.55f)
                    .heightIn(min = 54.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_share),
                        contentDescription = null,
                        tint = extended.onSaveCta,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.g4_figma_s22_btn_share),
                        style = MaterialTheme.typography.titleMedium,
                        color = extended.onSaveCta,
                    )
                }
            }
        }
    }
}

@Composable
private fun S22MetaCopyRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    val extended = GlueckTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = extended.textMuted,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = value,
                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = CircleShape,
                color = extended.raisedSurface,
                onClick = onCopy,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = null,
                        tint = extended.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Renders a deterministic 21×21 QR finder/data pattern matching the Figma S22 visual matrix.
 */
@Composable
private fun S22QrCodeMatrix(modifier: Modifier = Modifier) {
    val ink = Color(0xFF0F172A)
    Canvas(modifier = modifier) {
        val cells = 21
        val cell = size.minDimension / cells
        val radius = CornerRadius(cell * 0.28f, cell * 0.28f)

        fun drawFinder(ox: Int, oy: Int) {
            for (y in 0 until 7) {
                for (x in 0 until 7) {
                    val isBorder = x == 0 || x == 6 || y == 0 || y == 6
                    val isCore = x in 2..4 && y in 2..4
                    if (isBorder || isCore) {
                        drawRoundRect(
                            color = ink,
                            topLeft = Offset((ox + x) * cell, (oy + y) * cell),
                            size = Size(cell * 0.92f, cell * 0.92f),
                            cornerRadius = radius,
                        )
                    }
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(cells - 7, 0)
        drawFinder(0, cells - 7)

        for (y in 0 until cells) {
            for (x in 0 until cells) {
                val inFinder = (x < 8 && y < 8) || (x >= cells - 8 && y < 8) || (x < 8 && y >= cells - 8)
                val inCenterLogo = x in 8..12 && y in 8..12
                if (inFinder || inCenterLogo) continue
                val hash = (x * 31 + y * 17 + x * y * 7) % 11
                if (hash in setOf(0, 2, 3, 5, 7, 9)) {
                    drawRoundRect(
                        color = ink,
                        topLeft = Offset(x * cell, y * cell),
                        size = Size(cell * 0.88f, cell * 0.88f),
                        cornerRadius = radius,
                    )
                }
            }
        }
    }
}

private const val S22_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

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

@Preview(name = "S22 Light VI", showBackground = true, device = S22_PREVIEW_DEVICE)
@Composable
private fun PreviewS22Light() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        S22SharedAssetsContent(previewS22State(), {}, {}, {}, {}, {}, {}, { _, _, _ -> })
    }
}

@Preview(name = "S22 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = S22_PREVIEW_DEVICE)
@Composable
private fun PreviewS22Dark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        S22SharedAssetsContent(previewS22State(), {}, {}, {}, {}, {}, {}, { _, _, _ -> })
    }
}

@Preview(name = "S22 Light EasyMode", showBackground = true, device = S22_PREVIEW_DEVICE)
@Composable
private fun PreviewS22Easy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        S22SharedAssetsContent(previewS22State(), {}, {}, {}, {}, {}, {}, { _, _, _ -> })
    }
}
