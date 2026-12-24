package com.glueck.app.features.g4_care_coordination.ui

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.glueck.app.R
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.MintTintDark
import com.glueck.app.core.designsystem.Slate300
import com.glueck.app.core.designsystem.Slate900
import com.glueck.app.core.designsystem.Slate950
import com.glueck.app.core.designsystem.Teal300
import com.glueck.app.core.designsystem.Teal50
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.features.g4_care_coordination.data.C22QrCodec
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * C22 real QR rendering & CameraX + ML Kit on-device barcode scanning components (#114).
 * Matches Figma frames `S22 · SCANNER · C22 · Sáng / Tối`.
 */

/**
 * Draws a real, scannable ISO/IEC 18004 QR code encoded via ZXing (`ErrorCorrectionLevel.H`)
 * so physical Android cameras can scan the pairing or asset payload directly off the screen.
 *
 * @param payload Non-blank QR payload string to encode.
 * @param modifier Layout modifier (should be square).
 */
@Composable
fun C22QrCodeCanvas(
    payload: String,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(payload) {
        C22QrCodec.encodeQrMatrix(payload) ?: C22QrCodec.encodeQrMatrix("GLUECK-ASSET-BP01")
    }
    val ink = Slate900

    Canvas(modifier = modifier) {
        val qr = matrix ?: return@Canvas
        val side = size.minDimension
        val cell = side / qr.size.toFloat()
        val offsetX = (size.width - side) / 2f
        val offsetY = (size.height - side) / 2f

        for (y in 0 until qr.size) {
            for (x in 0 until qr.size) {
                if (qr.isDark(x, y)) {
                    drawRect(
                        color = ink,
                        topLeft = Offset(offsetX + x * cell, offsetY + y * cell),
                        size = Size(cell + 0.5f, cell + 0.5f),
                    )
                }
            }
        }
    }
}

/**
 * Full-screen modal QR scanner backed by CameraX [Preview] + [ImageAnalysis] and on-device
 * ML Kit [BarcodeScanning] (free, zero cloud quota), paired with a manual code fallback sheet
 * so emulators without physical cameras can complete the exact same pairing/check-in flow.
 *
 * @param initialManualCode Optional pre-filled manual code text.
 * @param onDismiss Called when the user closes the scanner without submitting.
 * @param onCodeDetected Called once with a non-blank QR payload or manually submitted code.
 */
@Composable
fun C22QrScannerDialog(
    initialManualCode: String = "",
    onDismiss: () -> Unit,
    onCodeDetected: (String) -> Unit,
) {
    val context = LocalContext.current
    val isDark = GlueckTheme.isDark
    val extended = GlueckTheme.colors

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var torchEnabled by rememberSaveable { mutableStateOf(false) }
    var manualCode by rememberSaveable(initialManualCode) { mutableStateOf(initialManualCode) }
    var cameraUnavailable by remember { mutableStateOf(false) }
    val detectedOnce = remember { AtomicBoolean(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Slate950)
                .imePadding(),
        ) {
            // Top CameraX viewport with dark vignette, controls & teal reticle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (hasCameraPermission && !cameraUnavailable) {
                    C22CameraXQrPreview(
                        torchEnabled = torchEnabled,
                        onQrDecoded = { raw ->
                            if (detectedOnce.compareAndSet(false, true)) {
                                onCodeDetected(raw)
                            }
                        },
                        onCameraError = { cameraUnavailable = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Scrim for legible white controls over live camera feed
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xAA0A1019),
                                    Color(0x440A1019),
                                    Color(0xCC0A1019),
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Top bar: Back circle + Title + Flashlight toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                            onClick = onDismiss,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_left),
                                    contentDescription = stringResource(R.string.g4_back_content_desc),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.g4_c22_scanner_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )

                        Surface(
                            shape = CircleShape,
                            color = if (torchEnabled) Teal300.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                            onClick = { if (hasCameraPermission && !cameraUnavailable) torchEnabled = !torchEnabled },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                    contentDescription = stringResource(R.string.g4_c22_scanner_flash_desc),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // Center 232dp QR reticle or camera permission request card
                    if (hasCameraPermission && !cameraUnavailable) {
                        C22ScannerReticle(modifier = Modifier.size(228.dp))
                    } else {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, Teal300.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth(0.84f),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.g4_c22_scanner_perm_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )
                                if (!hasCameraPermission) {
                                    G4TealPrimaryPillButton(
                                        text = stringResource(R.string.g4_c22_scanner_perm_btn),
                                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = stringResource(R.string.g4_c22_scanner_guide_line1),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.g4_c22_scanner_guide_line2),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = Color(0xFFB4B4BB),
                        textAlign = TextAlign.Center,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, Teal300.copy(alpha = 0.40f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Teal300),
                            )
                            Text(
                                text = stringResource(R.string.g4_c22_scanner_status_live),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = Color(0xFFE6F8F8),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))
                }
            }

            // Bottom manual code fallback sheet matching Figma S22 · SCANNER · C22
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = 40.dp, height = 4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (isDark) Color(0xFF475467) else Slate300),
                    )
                    Text(
                        text = stringResource(R.string.g4_c22_scanner_manual_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.g4_c22_scanner_manual_sub),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                    G4FilledInputBox(
                        value = manualCode,
                        onValueChange = { manualCode = it },
                        placeholder = stringResource(R.string.g4_c22_scanner_manual_hint),
                    )
                    G4TealPrimaryPillButton(
                        text = stringResource(R.string.g4_c22_scanner_confirm_btn),
                        enabled = manualCode.trim().isNotEmpty(),
                        onClick = {
                            val trimmed = manualCode.trim()
                            if (trimmed.isNotEmpty() && detectedOnce.compareAndSet(false, true)) {
                                onCodeDetected(trimmed)
                            }
                        },
                    )
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) MintTintDark else Teal50,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (isDark) Teal300 else Cyan700),
                            )
                            Text(
                                text = stringResource(R.string.g4_c22_scanner_scope_note),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = if (isDark) Teal300 else Cyan700,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun C22ScannerReticle(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val corner = 24.dp.toPx()
        val arm = 34.dp.toPx()
        val strokePx = 4.dp.toPx()

        drawRoundRect(
            color = Color.White.copy(alpha = 0.05f),
            cornerRadius = CornerRadius(corner, corner),
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.22f),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = 1.dp.toPx()),
        )

        val bracketStroke = Stroke(width = strokePx, cap = StrokeCap.Round)
        val corners = listOf(
            Path().apply {
                moveTo(0f, arm)
                lineTo(0f, corner)
                quadraticTo(0f, 0f, corner, 0f)
                lineTo(arm, 0f)
            },
            Path().apply {
                moveTo(w - arm, 0f)
                lineTo(w - corner, 0f)
                quadraticTo(w, 0f, w, corner)
                lineTo(w, arm)
            },
            Path().apply {
                moveTo(0f, h - arm)
                lineTo(0f, h - corner)
                quadraticTo(0f, h, corner, h)
                lineTo(arm, h)
            },
            Path().apply {
                moveTo(w - arm, h)
                lineTo(w - corner, h)
                quadraticTo(w, h, w, h - corner)
                lineTo(w, h - arm)
            },
        )
        corners.forEach { path ->
            drawPath(path = path, color = Teal300, style = bracketStroke)
        }

        // Centered teal scan beam
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Teal300, Color.Transparent),
            ),
            topLeft = Offset(14.dp.toPx(), h / 2f - 1.5.dp.toPx()),
            size = Size(w - 28.dp.toPx(), 3.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )
    }
}

@Composable
private fun C22CameraXQrPreview(
    torchEnabled: Boolean,
    onQrDecoded: (String) -> Unit,
    onCameraError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching { boundCamera?.cameraControl?.enableTorch(torchEnabled) }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { boundProvider?.unbindAll() }
            runCatching { barcodeScanner.close() }
            cameraExecutor.shutdown()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                scaleType = PreviewView.ScaleType.FILL_CENTER

                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener(
                    {
                        runCatching {
                            val provider = providerFuture.get()
                            boundProvider = provider

                            val previewUseCase = Preview.Builder().build().also {
                                it.surfaceProvider = surfaceProvider
                            }
                            val analysisUseCase = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { analysis ->
                                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                        processQrImageProxy(
                                            imageProxy = imageProxy,
                                            scanner = barcodeScanner,
                                            onDecoded = { raw ->
                                                ContextCompat.getMainExecutor(ctx).execute {
                                                    onQrDecoded(raw)
                                                }
                                            },
                                        )
                                    }
                                }

                            val selector = when {
                                provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) ->
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) ->
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                else -> {
                                    onCameraError()
                                    return@runCatching
                                }
                            }

                            provider.unbindAll()
                            boundCamera = provider.bindToLifecycle(
                                lifecycleOwner,
                                selector,
                                previewUseCase,
                                analysisUseCase,
                            )
                        }.onFailure {
                            onCameraError()
                        }
                    },
                    ContextCompat.getMainExecutor(ctx),
                )
            }
        },
    )
}

@OptIn(ExperimentalGetImage::class)
private fun processQrImageProxy(
    imageProxy: ImageProxy,
    scanner: BarcodeScanner,
    onDecoded: (String) -> Unit,
) {
    val mediaImage = imageProxy.image
    if (mediaImage == null) {
        imageProxy.close()
        return
    }
    val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
    scanner.process(inputImage)
        .addOnSuccessListener { barcodes ->
            val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue?.trim()
            if (!raw.isNullOrEmpty()) {
                onDecoded(raw)
            }
        }
        .addOnCompleteListener {
            imageProxy.close()
        }
}
