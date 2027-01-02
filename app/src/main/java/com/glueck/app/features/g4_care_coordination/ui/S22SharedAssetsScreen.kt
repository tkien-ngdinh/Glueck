package com.glueck.app.features.g4_care_coordination.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ZoomIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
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
import com.glueck.app.features.g4_care_coordination.data.C22ConditionPhotoLogic
import com.glueck.app.features.g4_care_coordination.data.C22QrCodec
import com.glueck.app.features.g4_care_coordination.data.CareAssetItem
import com.glueck.app.features.g4_care_coordination.data.CareAssetStatus
import com.glueck.app.features.g4_care_coordination.data.ConditionReportItem
import com.glueck.app.features.g4_care_coordination.data.ConditionReportPhase
import com.glueck.app.features.g4_care_coordination.data.DevicePairTokenItem
import com.glueck.app.features.g4_care_coordination.data.DevicePairTokenStatus
import com.glueck.app.features.g4_care_coordination.data.PairedDeviceItem
import com.glueck.app.features.g4_care_coordination.data.PairedDeviceStatus
import java.io.ByteArrayOutputStream

/**
 * S22 · Thiết bị chăm sóc dùng chung, QR động & Ảnh tình trạng `ConditionReport`
 * (Figma `2062:8151`/`8459`, `S22 · CONDITION PHOTO · C22`, `S22 · SCANNER · C22`, `S22 · SHEET · C22`).
 */
@Composable
fun S22SharedAssetsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: S22SharedAssetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(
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
        onReserve = { assetId, start, end -> viewModel.reserveAsset(assetId = assetId, startHour = start, endHour = end) },
        modifier = modifier,
        onGeneratePairToken = viewModel::generatePairToken,
        onScanCodeSubmitted = viewModel::handleScannedOrManualCode,
        onRevokeDevice = { deviceId -> viewModel.revokeDevice(deviceId) },
        onSelectAsset = viewModel::selectAsset,
        onAttachConditionPhoto = viewModel::attachPendingConditionPhoto,
        onClearPendingPhoto = viewModel::clearPendingConditionPhoto,
        onLoadConditionPhoto = viewModel::loadConditionPhoto,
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
    onSelectAsset: (String) -> Unit = {},
    onAttachConditionPhoto: (ByteArray, String) -> Unit = { _, _ -> },
    onClearPendingPhoto: () -> Unit = {},
    onLoadConditionPhoto: (String) -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = GlueckTheme.isDark
    var showHandoverSheet by rememberSaveable { mutableStateOf(false) }
    var showQrScanner by rememberSaveable { mutableStateOf(false) }
    var showPairingQrMode by rememberSaveable { mutableStateOf(false) }
    var expandedReportId by rememberSaveable { mutableStateOf<String?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    val context = LocalContext.current
    var copiedNotice by remember { mutableStateOf(false) }

    val selectedAsset = state.selectedAsset
    val activePairToken = state.activePairToken

    // Auto-load persisted condition photos from C01 DocumentRepository when opening/switching assets
    LaunchedEffect(selectedAsset?.assetId, selectedAsset?.conditionReports) {
        selectedAsset?.conditionReports
            ?.mapNotNull { it.photoDocumentId }
            ?.forEach(onLoadConditionPhoto)
        if (expandedReportId == null) {
            expandedReportId = selectedAsset?.conditionReports?.lastOrNull { it.photoDocumentId != null }?.reportId
        }
    }

    val ioScope = rememberCoroutineScope()
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { captured ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (captured && file != null) {
            ioScope.launch(Dispatchers.IO) {
                val compressed = try {
                    decodeAndScaleJpegFromFile(file, maxDimPx = 1600, quality = 82)
                } finally {
                    runCatching { file.delete() }
                }
                if (compressed != null && compressed.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        onAttachConditionPhoto(compressed, "image/jpeg")
                    }
                }
            }
        } else if (file != null) {
            runCatching { file.delete() }
        }
    }

    val launchCameraCapture = {
        runCatching {
            val dir = File(context.cacheDir, "c03-capture").apply { mkdirs() }
            val tempFile = File.createTempFile("c22_cond_", ".jpg", dir)
            pendingCameraFile = tempFile
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.c03.photo", tempFile)
            cameraLauncher.launch(uri)
        }
        Unit
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            ioScope.launch(Dispatchers.IO) {
                val detectedMime = context.contentResolver.getType(uri)?.lowercase()?.trim()
                val allowedMimes = setOf("image/jpeg", "image/png", "image/webp")
                val result = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val raw = stream.readBytes()
                        if (raw.size > 1_200_000) {
                            val compressed = decodeAndScaleJpegFromBytes(raw, maxDimPx = 1600, quality = 80)
                            if (compressed != null) {
                                compressed to "image/jpeg"
                            } else {
                                raw to (detectedMime?.takeIf { it in allowedMimes } ?: "image/jpeg")
                            }
                        } else {
                            raw to (detectedMime?.takeIf { it in allowedMimes } ?: "image/jpeg")
                        }
                    }
                }.getOrNull()
                if (result != null && result.first.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        onAttachConditionPhoto(result.first, result.second)
                    }
                }
            }
        }
    }

    val showingPairToken = showPairingQrMode && activePairToken != null
    val qrPayloadToDisplay = when {
        showingPairToken -> activePairToken!!.qrPayload
        selectedAsset != null -> selectedAsset.qrCode
        activePairToken != null -> activePairToken.qrPayload
        else -> ""
    }
    val assetCodeDisplay = when {
        showingPairToken -> activePairToken!!.pairCode
        selectedAsset != null -> C22ConditionPhotoLogic.shortAssetCode(selectedAsset.qrCode)
        activePairToken != null -> activePairToken.pairCode
        else -> stringResource(R.string.g4_c22_empty_code)
    }
    val assetSubtitleDisplay = when {
        showingPairToken -> stringResource(
            R.string.g4_c22_pair_token_meta,
            activePairToken!!.pairCode,
            activePairToken.expiresAtLabel,
        )
        selectedAsset != null -> "${selectedAsset.name} · ${selectedAsset.qrCode}"
        else -> stringResource(R.string.g4_c22_no_assets_yet)
    }
    val borrowRecordDisplay = when {
        showingPairToken -> activePairToken!!.tokenId.uppercase()
        selectedAsset != null -> C22ConditionPhotoLogic.borrowRecordDisplay(selectedAsset)
        else -> "—"
    }
    val statusDisplayText = when {
        state.isCurrentDeviceRevoked -> stringResource(R.string.g4_c22_badge_revoked)
        showingPairToken -> stringResource(R.string.g4_c22_pair_token_active)
        selectedAsset != null -> careAssetStatusLabel(selectedAsset.status)
        else -> "—"
    }

    fun copyToClipboard(label: String, text: String) {
        if (text.isBlank()) return
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        copiedNotice = true
    }

    val uploadedReports = selectedAsset?.conditionReports.orEmpty()
    val expandedReport = uploadedReports.firstOrNull { it.reportId == expandedReportId }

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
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

            // Dynamic Asset Selector Strip matching Figma S22 · CONDITION PHOTO · C22
            if (state.assets.isNotEmpty() || activePairToken != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .testTag("s22_asset_selector_strip"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.assets.forEach { asset ->
                        val isSelected = !showingPairToken && asset.assetId == selectedAsset?.assetId
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = if (!isSelected) BorderStroke(1.dp, extended.cardBorder) else null,
                            onClick = {
                                showPairingQrMode = false
                                expandedReportId = asset.conditionReports.lastOrNull { it.photoDocumentId != null }?.reportId
                                onSelectAsset(asset.assetId)
                            },
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .testTag("s22_chip_${asset.assetId}"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = C22ConditionPhotoLogic.chipLabel(asset),
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    if (activePairToken != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (showingPairToken) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = if (!showingPairToken) BorderStroke(1.dp, extended.cardBorder) else null,
                            onClick = { showPairingQrMode = true },
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = activePairToken.pairCode,
                                    style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                    color = if (showingPairToken) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            if (selectedAsset != null && !showingPairToken) {
                Text(
                    text = stringResource(
                        R.string.g4_c22_dynamic_qr_caption,
                        selectedAsset.qrCode,
                        careAssetStatusLabel(selectedAsset.status),
                    ),
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                    modifier = Modifier.fillMaxWidth(),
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

            // Dynamic Scannable ZXing QR Card (zero hardcoded code)
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp, horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (qrPayloadToDisplay.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color.White,
                            border = if (!isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                            modifier = Modifier.size(204.dp),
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
                                    sizeDp = 40,
                                    iconSizeDp = 20,
                                    cornerRadiusDp = 12.dp,
                                    useBrandMark = true,
                                )
                            }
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
                            modifier = Modifier.testTag("s22_dynamic_asset_code"),
                        )
                        Text(
                            text = assetSubtitleDisplay,
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            // Dynamic Metadata Card (Mã thiết bị / Hồ sơ mượn / Tình trạng)
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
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
                            text = statusDisplayText,
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = if (state.isCurrentDeviceRevoked || selectedAsset?.status == CareAssetStatus.OUT_OF_SERVICE) {
                                extended.danger
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.testTag("s22_dynamic_asset_status"),
                        )
                    }
                }
            }

            // Condition Photo Card matching Figma S22 · CONDITION PHOTO · C22 (Light & Dark)
            if (selectedAsset != null) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = if (isDark) BorderStroke(1.dp, extended.cardBorder) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("s22_condition_photo_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.g4_c22_photo_section_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            GlueckStatusBadge(
                                text = careAssetStatusLabel(selectedAsset.status),
                                tone = when (selectedAsset.status) {
                                    CareAssetStatus.AVAILABLE -> GlueckBadgeTone.Success
                                    CareAssetStatus.RESERVED -> GlueckBadgeTone.Info
                                    CareAssetStatus.IN_USE, CareAssetStatus.NEEDS_CHECK -> GlueckBadgeTone.Warning
                                    CareAssetStatus.OUT_OF_SERVICE -> GlueckBadgeTone.Danger
                                },
                            )
                        }

                        if (state.canWrite) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isDark) MintTintDark else Teal50,
                                    border = BorderStroke(1.dp, if (isDark) Teal300.copy(alpha = 0.45f) else Cyan700.copy(alpha = 0.35f)),
                                    onClick = { launchCameraCapture() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CameraAlt,
                                            contentDescription = null,
                                            tint = if (isDark) Teal300 else Cyan700,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(
                                            text = stringResource(R.string.g4_c22_btn_take_photo),
                                            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                            color = if (isDark) Teal300 else Cyan700,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = extended.raisedSurface,
                                    border = BorderStroke(1.dp, extended.cardBorder),
                                    onClick = { galleryLauncher.launch("image/*") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PhotoLibrary,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text(
                                            text = stringResource(R.string.g4_c22_btn_pick_gallery),
                                            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            G4FilledInputBox(
                                value = state.conditionNoteInput,
                                onValueChange = onConditionChanged,
                                placeholder = selectedAsset.conditionNote.ifBlank {
                                    stringResource(R.string.g4_c22_condition_hint_clean)
                                },
                            )

                            if (state.pendingPhotoBytes != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isDark) MintTintDark else Teal50,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.g4_c22_pending_photo_ready,
                                                (state.pendingPhotoBytes.size / 1024).coerceAtLeast(1),
                                            ),
                                            style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                                            color = if (isDark) Teal300 else Cyan700,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surface,
                                            onClick = onClearPendingPhoto,
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Uploaded Condition Reports (Lúc nhận / Lúc trả)
                        Text(
                            text = stringResource(R.string.g4_c22_uploaded_photos_header, uploadedReports.size),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (uploadedReports.isEmpty()) {
                            Text(
                                text = stringResource(R.string.g4_c22_uploaded_photos_empty),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                uploadedReports.forEach { report ->
                                    val isViewing = report.reportId == expandedReport?.reportId
                                    val photoBytes = report.photoDocumentId?.let { state.loadedPhotos[it] }
                                    val phaseLabel = if (report.phase == ConditionReportPhase.CHECK_IN) {
                                        stringResource(R.string.g4_c22_phase_checkin)
                                    } else {
                                        stringResource(R.string.g4_c22_phase_return)
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = extended.raisedSurface,
                                        border = BorderStroke(
                                            width = if (isViewing) 1.5.dp else 1.dp,
                                            color = if (isViewing) MaterialTheme.colorScheme.primary else extended.cardBorder,
                                        ),
                                        onClick = {
                                            expandedReportId = report.reportId
                                            zoomScale = 1f
                                            report.photoDocumentId?.let(onLoadConditionPhoto)
                                        },
                                        modifier = Modifier
                                            .size(width = 148.dp, height = 112.dp)
                                            .testTag("s22_report_thumb_${report.reportId}"),
                                    ) {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            if (photoBytes != null) {
                                                val bmp = rememberDecodedImageBitmap(photoBytes, maxDimPx = 360)
                                                if (bmp != null) {
                                                    Image(
                                                        bitmap = bmp,
                                                        contentDescription = phaseLabel,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            }
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = if (photoBytes != null) 0.32f else 0f))
                                                    .padding(8.dp),
                                                verticalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                                    ) {
                                                        Text(
                                                            text = phaseLabel,
                                                            style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                        )
                                                    }
                                                    Icon(
                                                        imageVector = Icons.Rounded.ZoomIn,
                                                        contentDescription = null,
                                                        tint = if (photoBytes != null) Color.White else MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                                Text(
                                                    text = "${report.recordedAtLabel.ifBlank { "--:--" }} · ${if (isViewing) stringResource(R.string.g4_c22_photo_viewing) else stringResource(R.string.g4_c22_photo_uploaded)}",
                                                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                                    color = if (photoBytes != null) Color.White else extended.textMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Expanded Zoom Viewer matching Figma S22 · CONDITION PHOTO · C22
                        if (expandedReport != null) {
                            val expandedBytes = expandedReport.photoDocumentId?.let { state.loadedPhotos[it] }
                            val phaseTitle = if (expandedReport.phase == ConditionReportPhase.CHECK_IN) {
                                stringResource(R.string.g4_c22_phase_checkin)
                            } else {
                                stringResource(R.string.g4_c22_phase_return)
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = extended.heroGradientStart,
                                border = BorderStroke(1.dp, Teal300.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("s22_photo_zoom_panel"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.g4_c22_zoom_header,
                                                phaseTitle,
                                                expandedReport.recordedAtLabel.ifBlank { "--:--" },
                                            ),
                                            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                            color = Color.White,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.White.copy(alpha = 0.14f),
                                            onClick = { expandedReportId = null },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }

                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(148.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(extended.heroGradientStart.copy(alpha = 0.85f))
                                            .clickable { zoomScale = if (zoomScale > 1.1f) 1f else 1.5f },
                                    ) {
                                        if (expandedBytes != null) {
                                            val bmp = rememberDecodedImageBitmap(expandedBytes, maxDimPx = 1600)
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp,
                                                    contentDescription = phaseTitle,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale),
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = expandedReport.conditionNote.ifBlank {
                                                    stringResource(R.string.g4_c22_photo_evidence_saved_no_image)
                                                },
                                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                                color = Color.White.copy(alpha = 0.85f),
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(16.dp),
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = Color.Black.copy(alpha = 0.55f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(8.dp),
                                        ) {
                                            Text(
                                                text = stringResource(if (zoomScale > 1.1f) R.string.g4_c22_zoom_clear else R.string.g4_c22_zoom_normal),
                                                style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }

                                    Text(
                                        text = stringResource(
                                            R.string.g4_c22_zoom_footer,
                                            C22ConditionPhotoLogic.shortAssetCode(selectedAsset.qrCode),
                                            expandedReport.conditionNote.ifBlank { stringResource(R.string.g4_c22_evidence_stored) },
                                        ),
                                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                        color = Color.White.copy(alpha = 0.8f),
                                    )
                                }
                            }
                        }

                        if (state.canWrite) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                G4TealOutlinedPillButton(
                                    text = stringResource(R.string.g4_c22_btn_confirm_checkin_short),
                                    onClick = {
                                        onQrChanged(selectedAsset.qrCode)
                                        onCheckInQr()
                                    },
                                    enabled = !state.isUploadingPhoto,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("s22_confirm_checkin_btn"),
                                )
                                G4TealPrimaryPillButton(
                                    text = stringResource(R.string.g4_c22_btn_confirm_return_short),
                                    onClick = {
                                        onQrChanged(selectedAsset.qrCode)
                                        onReturnGood()
                                    },
                                    enabled = !state.isUploadingPhoto && selectedAsset.status == CareAssetStatus.IN_USE,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("s22_confirm_return_btn"),
                                )
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom Dual Pill CTA Row ("Quét mã" | "Chia sẻ mã")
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
                enabled = qrPayloadToDisplay.isNotBlank(),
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
                            if (state.canWrite) {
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
                }

                // Block 4: Quick Handover by Code
                if (state.canWrite) {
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
                                    val target = state.qrInput.ifBlank { selectedAsset?.qrCode.orEmpty() }
                                    onScanCodeSubmitted(target)
                                },
                            )
                            G4TealOutlinedPillButton(
                                text = stringResource(R.string.g4_c22_btn_return_ok_clean),
                                onClick = {
                                    if (state.qrInput.isBlank() && selectedAsset != null) {
                                        onQrChanged(selectedAsset.qrCode)
                                    }
                                    onReturnGood()
                                },
                            )
                        }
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
    selectedAssetId = "a-1",
    activePairToken = DevicePairTokenItem(
        tokenId = "tok-preview",
        householdId = "household-preview",
        pairCode = "GLK-PAIR-8492",
        qrPayload = C22QrCodec.encodePairPayload("household-preview", "tok-preview", "GLK-PAIR-8492"),
        status = DevicePairTokenStatus.ACTIVE,
        expiresAtEpochMillis = System.currentTimeMillis() + 900_000L,
        expiresAtLabel = "14:45",
    ),
    pairedDevices = listOf(
        PairedDeviceItem(
            deviceId = "dev-1",
            householdId = "household-preview",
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
            householdId = "household-preview",
            name = "Omron HEM-7120",
            qrCode = "GLUECK-ASSET-BP01",
            currentHolderName = "Chị Lan",
            status = CareAssetStatus.IN_USE,
            conditionNote = "Máy hoạt động tốt, màn hình rõ, pin 95%.",
            reservations = listOf(AssetReservationSlot("r-1", "Chị Lan", 8, 10)),
            activeCustodyRecordId = "M-BP01-01",
            conditionReports = listOf(
                ConditionReportItem("cr-1", "a-1", ConditionReportPhase.CHECK_IN, "Pin 95%, vỏ nguyên vẹn", null, null, "Chị Lan", "u-1", "08:15", 1L),
                ConditionReportItem("cr-2", "a-1", ConditionReportPhase.RETURN, "Đã lau sạch, hoạt động tốt", null, null, "Chị Lan", "u-1", "14:20", 2L),
            ),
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


@Composable
private fun rememberDecodedImageBitmap(
    bytes: ByteArray?,
    maxDimPx: Int,
): ImageBitmap? {
    val state = produceState<ImageBitmap?>(initialValue = null, key1 = bytes, key2 = maxDimPx) {
        value = if (bytes == null || bytes.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                decodeDownsampledBitmap(bytes, maxDimPx)?.asImageBitmap()
            }
        }
    }
    return state.value
}

private fun decodeDownsampledBitmap(bytes: ByteArray, maxDimPx: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}.getOrNull()

private fun decodeAndScaleJpegFromFile(file: File, maxDimPx: Int, quality: Int): ByteArray? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
    val decoded = BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: return@runCatching null
    scaleAndCompressBitmapToJpeg(decoded, maxDimPx, quality)
}.getOrNull()

private fun decodeAndScaleJpegFromBytes(raw: ByteArray, maxDimPx: Int, quality: Int): ByteArray? = runCatching {
    val decoded = decodeDownsampledBitmap(raw, maxDimPx) ?: return@runCatching null
    scaleAndCompressBitmapToJpeg(decoded, maxDimPx, quality)
}.getOrNull()

private fun scaleAndCompressBitmapToJpeg(source: Bitmap, maxDimPx: Int, quality: Int): ByteArray {
    val maxSide = maxOf(source.width, source.height)
    val scaled = if (maxSide > maxDimPx && maxSide > 0) {
        val ratio = maxDimPx.toFloat() / maxSide.toFloat()
        Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).toInt().coerceAtLeast(1),
            (source.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    } else {
        source
    }
    return try {
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        out.toByteArray()
    } finally {
        if (scaled !== source) scaled.recycle()
        source.recycle()
    }
}

private fun computeInSampleSize(width: Int, height: Int, maxDimPx: Int): Int {
    if (width <= 0 || height <= 0 || maxDimPx <= 0) return 1
    var sample = 1
    val maxSide = maxOf(width, height)
    while (maxSide / (sample * 2) >= maxDimPx) {
        sample *= 2
    }
    return sample
}
