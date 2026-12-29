package com.glueck.app.features.g1_profile_comms.ui.profile

import android.Manifest
import android.content.ContentResolver
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.features.g1_profile_comms.ui.common.decodeImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val PHOTO_MAX_PIXELS = 2560

/** The three ways to add evidence: camera, photo picker, file picker. */
@Composable
fun AddEvidenceButtons(onFile: (load: () -> PickedFile) -> Unit) {
    val context = LocalContext.current
    val resolver = context.applicationContext.contentResolver
    var cameraOpen by rememberSaveable { mutableStateOf(false) }
    var cameraDenied by rememberSaveable { mutableStateOf(false) }
    val photoName = stringResource(R.string.g1_s01_photo_name)

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onFile { readPickedFile(resolver, uri) }
    }
    val pickDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onFile { readPickedFile(resolver, uri) }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraOpen = granted
        cameraDenied = !granted
    }

    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
        GlueckButton(
            text = stringResource(R.string.g1_s01_take_photo),
            onClick = {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) cameraOpen = true else cameraPermission.launch(Manifest.permission.CAMERA)
            },
            modifier = Modifier.fillMaxWidth(),
        )
        GlueckButton(
            text = stringResource(R.string.g1_s01_pick_photo),
            onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            variant = GlueckButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth(),
        )
        GlueckButton(
            text = stringResource(R.string.g1_s01_pick_file),
            onClick = { pickDocument.launch(arrayOf("image/*", "application/pdf")) },
            variant = GlueckButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth(),
        )
        if (cameraDenied) {
            Text(stringResource(R.string.g1_s01_camera_denied), style = MaterialTheme.typography.bodySmall)
        }
    }

    if (cameraOpen) {
        CameraCaptureDialog(
            onCaptured = { jpeg ->
                cameraOpen = false
                val time = SimpleDateFormat("dd-MM HH-mm", Locale.US).format(Date())
                onFile { PickedFile("$photoName $time", "image/jpeg", jpeg()) }
            },
            onDismiss = { cameraOpen = false },
        )
    }
}

/**
 * Takes a photo into memory. The system camera app would need a plain file to write to, which would
 * leave a medical document unencrypted on disk.
 */
@Composable
private fun CameraCaptureDialog(onCaptured: (() -> ByteArray) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val capture = remember { ImageCapture.Builder().build() }
    val view = remember { PreviewView(context) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
        future.addListener(
            {
                if (disposed) return@addListener
                try {
                    provider = future.get().also {
                        it.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                    }
                } catch (e: Exception) {
                    failed = true // No back camera, or it is taken.
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            disposed = true
            provider?.unbind(preview, capture)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.g1_s01_take_photo)) },
        text = {
            if (failed) {
                Text(stringResource(R.string.g1_s01_camera_failed))
            } else {
                AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth().height(380.dp))
            }
        },
        confirmButton = {
            GlueckButton(
                text = stringResource(R.string.g1_s01_shutter),
                enabled = !failed,
                loading = busy,
                onClick = {
                    busy = true
                    capture.takePicture(
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val buffer = image.planes[0].buffer
                                val raw = ByteArray(buffer.remaining()).also { buffer.get(it) }
                                val rotation = image.imageInfo.rotationDegrees
                                image.close()
                                onCaptured { uprightJpeg(raw, rotation) }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                busy = false
                                failed = true
                            }
                        },
                    )
                },
            )
        },
        dismissButton = {
            GlueckButton(
                text = stringResource(R.string.g1_cancel),
                onClick = onDismiss,
                variant = GlueckButtonVariant.Secondary,
            )
        },
    )
}

/** Scaled and turned upright, so the stored JPEG needs no EXIF rotation and stays under the limit. */
private fun uprightJpeg(raw: ByteArray, rotationDegrees: Int): ByteArray {
    val decoded = decodeImage(raw, PHOTO_MAX_PIXELS) ?: throw IOException("Unreadable photo")
    // Android 9+ already applied the EXIF rotation while decoding.
    val needsTurn = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P && rotationDegrees != 0
    val upright = if (needsTurn) {
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    } else {
        decoded
    }
    return ByteArrayOutputStream().also { upright.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

/** Reads at most one byte over the limit, so an oversized file is refused without loading it all. */
private fun readPickedFile(resolver: ContentResolver, uri: Uri): PickedFile {
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment.orEmpty()
    val out = ByteArrayOutputStream()
    (resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (out.size() <= MAX_UPLOAD_BYTES) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
        }
    }
    return PickedFile(name, resolver.getType(uri).orEmpty(), out.toByteArray())
}
