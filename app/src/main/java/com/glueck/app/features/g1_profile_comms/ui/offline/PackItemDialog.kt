package com.glueck.app.features.g1_profile_comms.ui.offline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.features.g1_profile_comms.ui.common.demoText
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_PIXELS = 1600
private const val MAX_PDF_PAGES = 10

/** Shows a verified pack part from its bytes: text, image or PDF pages. Works with the network off. */
@Composable
fun PackItemDialog(view: OfflineItemView, lines: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val pages by produceState<List<Bitmap>?>(null, view) {
        value = withContext(Dispatchers.IO) { renderPages(context, view.item.mimeType, view.bytes) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(demoText(view.item.documentId, view.item.title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                val rendered = pages
                when {
                    view.text != null -> Text(demoText(view.item.documentId, view.text), style = MaterialTheme.typography.bodyMedium)
                    rendered == null && isRenderable(view.item.mimeType) -> Text(stringResource(R.string.g1_s19_rendering))
                    rendered.isNullOrEmpty() ->
                        Text(stringResource(R.string.g1_no_preview, view.item.mimeType), style = MaterialTheme.typography.bodyMedium)
                    else -> rendered.forEach {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = view.item.title,
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.FillWidth,
                        )
                    }
                }
                lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { GlueckButton(text = stringResource(R.string.action_close), onClick = onDismiss) },
    )
}

private fun isRenderable(mime: String) = mime.startsWith("image/") || mime == "application/pdf"

/** Empty when the type cannot be shown or the bytes are damaged; never throws. */
private fun renderPages(context: Context, mime: String, bytes: ByteArray?): List<Bitmap> {
    if (bytes == null) return emptyList()
    return try {
        when {
            mime.startsWith("image/") -> listOfNotNull(decodeImage(bytes))
            mime == "application/pdf" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> renderPdf(context, bytes)
            else -> emptyList()
        }
    } catch (e: IOException) {
        emptyList()
    } catch (e: SecurityException) {
        emptyList()
    } catch (e: IllegalStateException) {
        emptyList()
    }
}

private fun decodeImage(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > MAX_PIXELS || bounds.outHeight / sample > MAX_PIXELS) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/**
 * PdfRenderer needs a seekable descriptor. A proxy descriptor serves it straight from memory, so the
 * plain PDF is never written to disk (no file survives a killed process). Android 7 has no proxy
 * descriptors; there the PDF is not previewed rather than written out.
 */
@RequiresApi(Build.VERSION_CODES.O)
private fun renderPdf(context: Context, bytes: ByteArray): List<Bitmap> {
    val thread = HandlerThread("c19-pdf").apply { start() }
    try {
        val storage = context.getSystemService(StorageManager::class.java)
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = bytes.size.toLong()

            override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                if (offset >= bytes.size) return 0
                val count = minOf(size.toLong(), bytes.size - offset).toInt()
                System.arraycopy(bytes, offset.toInt(), data, 0, count)
                return count
            }

            override fun onRelease() = Unit
        }
        storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper)).use { fd ->
            PdfRenderer(fd).use { renderer ->
                return List(minOf(renderer.pageCount, MAX_PDF_PAGES)) { index ->
                    renderer.openPage(index).use { page ->
                        val scale = MAX_PIXELS.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(
                            (page.width * scale).toInt().coerceAtLeast(1),
                            (page.height * scale).toInt().coerceAtLeast(1),
                            Bitmap.Config.ARGB_8888,
                        )
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }
    } finally {
        thread.quitSafely()
    }
}
