package com.glueck.app.features.g1_profile_comms.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_PIXELS = 1600
private const val MAX_PDF_PAGES = 10

/**
 * Draws an image or the pages of a PDF straight from [bytes]; nothing is written to disk. Shared by
 * S01 evidence and S19 packs. Says so when the type cannot be shown or the bytes are damaged.
 */
@Composable
fun DocumentPreview(mimeType: String, bytes: ByteArray?, description: String) {
    val context = LocalContext.current
    val pages by produceState<List<Bitmap>?>(null, bytes, mimeType) {
        value = withContext(Dispatchers.IO) { renderPages(context, mimeType, bytes) }
    }
    val rendered = pages
    when {
        rendered == null -> Text(stringResource(R.string.g1_s19_rendering), style = MaterialTheme.typography.bodyMedium)
        rendered.isEmpty() && mimeType == "application/pdf" && Build.VERSION.SDK_INT < Build.VERSION_CODES.O ->
            Text(stringResource(R.string.g1_preview_pdf_android7), style = MaterialTheme.typography.bodyMedium)
        rendered.isEmpty() ->
            Text(stringResource(R.string.g1_no_preview, mimeType), style = MaterialTheme.typography.bodyMedium)
        else -> {
            rendered.forEach {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = description,
                    // A white page would run into the white dialog around it.
                    modifier = Modifier.fillMaxWidth().border(1.dp, GlueckTheme.colors.cardBorder),
                    contentScale = ContentScale.FillWidth,
                )
            }
            if (mimeType == "application/pdf" && rendered.size == MAX_PDF_PAGES) {
                Text(stringResource(R.string.g1_preview_first_pages, MAX_PDF_PAGES), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Empty when the type cannot be shown or the bytes are damaged; never throws. */
private fun renderPages(context: Context, mime: String, bytes: ByteArray?): List<Bitmap> {
    if (bytes == null) return emptyList()
    return try {
        when {
            mime.startsWith("image/") -> listOfNotNull(decodeImage(bytes, MAX_PIXELS))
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

/** At most [maxPixels] on the longer side, upright on Android 9+ (which applies the EXIF rotation). */
internal fun decodeImage(bytes: ByteArray, maxPixels: Int): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            var sample = 1
            while (info.size.width / sample > maxPixels || info.size.height / sample > maxPixels) sample *= 2
            decoder.setTargetSampleSize(sample)
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxPixels || bounds.outHeight / sample > maxPixels) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/**
 * PdfRenderer needs a seekable descriptor. A proxy descriptor serves it straight from memory, so the
 * plain PDF is never written to disk (no file survives a killed process). Android 7 has no proxy
 * descriptors; there the PDF is not previewed rather than written out.
 */
@RequiresApi(Build.VERSION_CODES.O)
private fun renderPdf(context: Context, bytes: ByteArray): List<Bitmap> {
    val thread = HandlerThread("g1-pdf").apply { start() }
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
