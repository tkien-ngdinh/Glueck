package com.glueck.app.features.g2_medication.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import com.glueck.app.core.contracts.ContractError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class CertificatePreview(val bitmap: Bitmap, val page: Int, val pageCount: Int)

/** Decodes one page of a C01 image or PDF for S03, S05, S17 and S21. */
internal fun interface CertificateRenderer {
    suspend fun render(input: EvidenceInput, page: Int): CertificatePreview
}

internal class AndroidCertificateRenderer @Inject constructor(@ApplicationContext context: Context) : CertificateRenderer {
    private val cacheDirectory = context.cacheDir
    override suspend fun render(input: EvidenceInput, page: Int): CertificatePreview = withContext(Dispatchers.IO) {
        when {
            input.mimeType.startsWith("image/") -> {
                val image = decodeEvidenceImage(input) ?: throw ContractError.Conflict()
                CertificatePreview(image, 0, 1)
            }
            input.mimeType == "application/pdf" -> pdf(input, page)
            else -> throw ContractError.Conflict()
        }
    }

    private fun pdf(input: EvidenceInput, index: Int): CertificatePreview {
        val file = File.createTempFile("g2-c01-", ".pdf", cacheDirectory)
        try {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_WRITE)
            val renderer = try {
                // Unlink before writing any bytes. The descriptor remains seekable for PdfRenderer.
                if (!file.delete()) throw ContractError.Retryable()
                val writable = ParcelFileDescriptor.dup(fd.fileDescriptor)
                ParcelFileDescriptor.AutoCloseOutputStream(writable).use { output ->
                    input.content.open().use { source -> source.copyTo(output) }
                }
                Os.lseek(fd.fileDescriptor, 0L, OsConstants.SEEK_SET)
                PdfRenderer(fd)
            } catch (error: Exception) {
                fd.close()
                throw error
            }
            renderer.use {
                it.openPage(index).use { page ->
                    val scale = 1400f / maxOf(page.width, page.height)
                    val bitmap = Bitmap.createBitmap(
                        (page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    )
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return CertificatePreview(bitmap, index, it.pageCount)
                }
            }
        } finally {
            file.delete()
        }
    }
}

private fun decodeEvidenceImage(input: EvidenceInput): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    input.content.open().use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return input.content.open().use { BitmapFactory.decodeStream(it, null, options) }
}
