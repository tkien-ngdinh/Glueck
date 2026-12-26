package com.glueck.app.features.g4_care_coordination.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.Charcoal750
import com.glueck.app.core.designsystem.Charcoal800
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.MintTintDark
import com.glueck.app.core.designsystem.Red200
import com.glueck.app.core.designsystem.Red25
import com.glueck.app.core.designsystem.Red350
import com.glueck.app.core.designsystem.Red700
import com.glueck.app.core.designsystem.Red750
import com.glueck.app.core.designsystem.Slate200
import com.glueck.app.core.designsystem.Slate50
import com.glueck.app.core.designsystem.Teal300
import com.glueck.app.core.designsystem.Teal50
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTealIconBox
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g4_care_coordination.data.AssetReservationSlot
import com.glueck.app.features.g4_care_coordination.data.C22QrCodec
import com.glueck.app.features.g4_care_coordination.data.CareAssetItem
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus
import com.glueck.app.features.g4_care_coordination.data.DevicePairTokenItem
import com.glueck.app.features.g4_care_coordination.data.DevicePairTokenStatus
import com.glueck.app.features.g4_care_coordination.data.PairedDeviceItem
import com.glueck.app.features.g4_care_coordination.data.PairedDeviceStatus

/**
 * S22 · Mượn thiết bị & ghép cặp bằng QR thật (Figma `2062:8151`/`8459`, `S22 · SCANNER · C22`,
 * and `S22 · SHEET · C22`).
 *
 * Displays a scannable ZXing QR pass on the main screen, launches CameraX + ML Kit barcode
 * scanning from "Quét mã", and exposes paired device management + remote revocation inside the
 * "Chi tiết bàn giao" modal sheet.
 */
@Composable
fun S22SharedAssetsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: S22SharedAssetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(
        state.activePairToken?.tokenId,
        state.activePairToken?.expiresAtEpochMillis,
    ) {
        val expiresAt = state.activePairToken?.expiresAtEpochMillis ?: return@LaunchedEffect
        val remainingMs = expiresAt - System.currentTimeMillis()
        if (remainingMs > 0L) {
            kotlinx.coroutines.delay(remainingMs + 250L)
        }
        viewModel.refreshPairTokenExpiry()
    }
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
        onGeneratePairToken = viewModel::generatePairToken,
        onScanCodeSubmitted = viewModel::handleScannedOrManualCode,
        onRevokeDevice = { deviceId -> viewModel.revokeDevice(deviceId) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onGeneratePairToken: () -> Unit = {},
    onScanCodeSubmitted: (String) -> Unit = { code ->
        onQrChanged(code)
        onCheckInQr()
    },
    onRevokeDevice: (String) -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = GlueckTheme.isDark
    var showHandoverSheet by rememberSaveable { mutableStateOf(false) }
    var showQrScanner by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var copiedNotice by remember { mutableStateOf(false) }

    val primaryAsset = state.assets.firstOrNull()
    val activePairToken = state.activePairToken
    val qrPayloadToDisplay = activePairToken?.qrPayload
        ?: primaryAsset?.qrCode
        ?: "GLUECK-ASSET-BP01"
    val assetCodeDisplay = activePairToken?.pairCode ?: stringResource(R.string.g4_figma_s22_code_default)
    val borrowRecordDisplay = stringResource(R.string.g4_figma_s22_record_default)

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        copiedNotice = true
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 0.dp, bottom = spacing.md),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                    border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                    onClick = { showHandoverSheet = true },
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

            // Centered Title & Subtitle matching Figma 2062:8151 / 2062:8459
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

            if (state.isCurrentDeviceRevoked) {
                G4FeedbackBanner(
                    G4FeedbackMessage(R.string.g4_c22_banner_self_revoked, isError = true),
                )
            } else if (copiedNotice) {
                G4FeedbackBanner(G4FeedbackMessage(R.string.g4_figma_s22_copied_msg))
            } else {
                G4FeedbackBanner(state.feedback)
            }

            // Real Scannable ZXing QR Display Card matching Figma S22
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp, horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.White,
                        border = if (!isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                        modifier = Modifier.size(224.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(14.dp),
                        ) {
                            C22QrCodeCanvas(
                                payload = qrPayloadToDisplay,
                                modifier = Modifier.fillMaxSize(),
                            )
                            GlueckTealIconBox(
                                iconRes = R.drawable.ic_nav_tracking,
                                sizeDp = 42,
                                iconSizeDp = 22,
                                cornerRadiusDp = 12.dp,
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

            // Asset & Pairing Metadata Card (3 rows matching Figma)
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    S22MetaCopyRow(
                        label = stringResource(R.string.g4_figma_s22_row_code),
                        value = assetCodeDisplay,
                        onCopy = { copyToClipboard("glueck_qr_code", qrPayloadToDisplay) },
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
                            text = if (state.isCurrentDeviceRevoked) {
                                stringResource(R.string.g4_c22_badge_revoked)
                            } else {
                                stringResource(R.string.g4_figma_s22_status_waiting)
                            },
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = if (state.isCurrentDeviceRevoked) {
                                extended.danger
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom Dual Pill CTA Row matching Figma ("Quét mã" | "Chia sẻ mã")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                onClick = { showQrScanner = true },
                modifier = Modifier
                    .weight(0.42f)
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
                onClick = { copyToClipboard("glueck_pair_qr", qrPayloadToDisplay) },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.saveCtaSurface,
                    contentColor = extended.onSaveCta,
                ),
                modifier = Modifier
                    .weight(0.58f)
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

    if (showQrScanner) {
        C22QrScannerDialog(
            initialManualCode = state.qrInput,
            onDismiss = { showQrScanner = false },
            onCodeDetected = { raw ->
                showQrScanner = false
                copiedNotice = false
                onScanCodeSubmitted(raw)
            },
        )
    }

    if (showHandoverSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val headerPillBg = if (isDark) MintTintDark else Teal50
        val headerPillText = if (isDark) Teal300 else Cyan700
        val rowBg = if (isDark) Charcoal800 else Slate50
        val cardStroke = if (isDark) Charcoal750 else Slate200

        ModalBottomSheet(
            onDismissRequest = { showHandoverSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            contentWindowInsets = { WindowInsets.navigationBars.only(WindowInsetsSides.Bottom) },
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )
            },
            modifier = Modifier.padding(top = 92.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screenPadding, vertical = spacing.xs),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header: "Quản lý thiết bị & bàn giao" + "Tạo mã mới" pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.g4_c22_sheet_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.canCreatePairToken) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = headerPillBg,
                            onClick = onGeneratePairToken,
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.g4_c22_btn_new_pair_code),
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = headerPillText,
                                )
                            }
                        }
                    }
                }

                // Block 1: Active single-use QR pairing token
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = rowBg,
                    border = BorderStroke(1.dp, cardStroke),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (activePairToken != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.g4_c22_pair_token_title),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                GlueckStatusBadge(
                                    text = stringResource(R.string.g4_c22_pair_token_active),
                                    tone = GlueckBadgeTone.Success,
                                )
                            }
                            Text(
                                text = stringResource(
                                    R.string.g4_c22_pair_token_meta,
                                    activePairToken.pairCode,
                                    activePairToken.expiresAtLabel,
                                ),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.g4_c22_pair_token_empty),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                        }
                    }
                }

                // Block 2: Paired care devices list with remote revocation
                Text(
                    text = stringResource(R.string.g4_c22_account_scope_note),
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                )
                Text(
                    text = stringResource(R.string.g4_c22_devices_section, state.pairedDevices.size),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (state.pairedDevices.isEmpty()) {
                    Text(
                        text = stringResource(R.string.g4_c22_devices_empty),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                } else {
                    state.pairedDevices.forEach { device ->
                        S22PairedDeviceRow(
                            device = device,
                            onRevoke = { onRevokeDevice(device.deviceId) },
                        )
                    }
                }

                HorizontalDivider(color = cardStroke)

                // Block 3: Shared Care Assets
                Text(
                    text = stringResource(R.string.g4_c22_assets_section_clean, state.assets.size),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                state.assets.forEach { asset ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, cardStroke),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = asset.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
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
                                text = "${asset.qrCode} · ${asset.conditionNote}",
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                G4TealOutlinedPillButton(
                                    text = stringResource(R.string.g4_c22_btn_reserve_clean),
                                    onClick = { onReserve(asset.assetId, 10, 12) },
                                    modifier = Modifier.weight(1.15f),
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isDark) Color(0xFF2C1B1B) else Red25,
                                    border = BorderStroke(1.dp, if (isDark) Color(0xFF6B3533) else Red200),
                                    onClick = {
                                        onQrChanged(asset.qrCode)
                                        onReportBroken()
                                    },
                                    modifier = Modifier
                                        .weight(0.85f)
                                        .heightIn(min = spacing.minTouchTarget),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = stringResource(R.string.g4_s22_btn_report_broken),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isDark) Red350 else Red750,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Block 4: Quick Handover by Code
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, cardStroke),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_c22_quick_handover_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        G4FilledInputBox(
                            value = state.qrInput,
                            onValueChange = onQrChanged,
                            placeholder = stringResource(R.string.g4_c22_scanner_manual_hint),
                        )
                        G4FilledInputBox(
                            value = state.conditionNoteInput,
                            onValueChange = onConditionChanged,
                            placeholder = stringResource(R.string.g4_c22_condition_hint_clean),
                        )
                        G4TealPrimaryPillButton(
                            text = stringResource(R.string.g4_c22_btn_checkin_clean),
                            onClick = {
                                val target = state.qrInput.ifBlank { primaryAsset?.qrCode.orEmpty() }
                                onScanCodeSubmitted(target)
                            },
                        )
                        G4TealOutlinedPillButton(
                            text = stringResource(R.string.g4_c22_btn_return_ok_clean),
                            onClick = {
                                if (state.qrInput.isBlank() && primaryAsset != null) {
                                    onQrChanged(primaryAsset.qrCode)
                                }
                                onReturnGood()
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.lg))
            }
        }
    }
}

@Composable
private fun S22PairedDeviceRow(
    device: PairedDeviceItem,
    onRevoke: () -> Unit,
) {
    val isDark = GlueckTheme.isDark
    val extended = GlueckTheme.colors
    val isActive = device.status == PairedDeviceStatus.ACTIVE
    val rowBg = if (isDark) Charcoal800 else Slate50
    val dotOuter = when {
        isActive && isDark -> MintTintDark
        isActive -> Teal50
        isDark -> Color(0xFF2E2E32)
        else -> Slate200
    }
    val dotInner = when {
        isActive && isDark -> Teal300
        isActive -> Cyan700
        else -> extended.textMuted
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = rowBg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(dotOuter),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotInner),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${device.deviceName} · ${device.pairedDisplayName}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isActive) {
                        stringResource(R.string.g4_c22_device_active_meta, device.pairedAtLabel)
                    } else {
                        stringResource(R.string.g4_c22_device_revoked_meta, device.revokedAtLabel ?: device.pairedAtLabel)
                    },
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isActive) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isDark) Red750 else Red700,
                    onClick = onRevoke,
                    modifier = Modifier.heightIn(min = 34.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.g4_c22_btn_revoke_device),
                            style = GlueckTextStyles.label12Medium.copy(fontWeight = FontWeight.SemiBold).scaledForEasyMode(),
                            color = Color.White,
                        )
                    }
                }
            } else {
                GlueckStatusBadge(
                    text = stringResource(R.string.g4_c22_badge_revoked),
                    tone = GlueckBadgeTone.Danger,
                )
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
            .heightIn(min = 46.dp),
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

private const val S22_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

private fun previewS22State(): S22UiState = S22UiState(
    activePairToken = DevicePairTokenItem(
        tokenId = "tok-preview",
        householdId = "household-demo-001",
        pairCode = "GLK-PAIR-8492",
        qrPayload = C22QrCodec.encodePairPayload("household-demo-001", "tok-preview", "GLK-PAIR-8492"),
        status = DevicePairTokenStatus.ACTIVE,
        expiresAtEpochMillis = System.currentTimeMillis() + 900_000L,
        expiresAtLabel = "14:45",
    ),
    pairedDevices = listOf(
        PairedDeviceItem(
            deviceId = "dev-1",
            householdId = "household-demo-001",
            ownerAccountId = "owner",
            deviceName = "Pixel 8",
            pairedAccountId = "helper",
            pairedDisplayName = "Cô Mai",
            pairTokenId = "tok-0",
            status = PairedDeviceStatus.ACTIVE,
            pairedAtLabel = "14:20",
        ),
    ),
    assets = listOf(
        CareAssetItem(
            assetId = "a-1",
            householdId = "household-demo-001",
            name = "Máy đo huyết áp Omron",
            qrCode = "GLUECK-ASSET-BP01",
            currentHolderName = "Phòng Ông Nội",
            status = CareAssetStatus.AVAILABLE,
            conditionNote = "Pin 100%",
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
