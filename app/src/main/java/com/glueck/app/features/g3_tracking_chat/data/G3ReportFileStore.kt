package com.glueck.app.features.g3_tracking_chat.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.glueck.app.core.auth.SessionCleanupRegistry
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Exposes temporary C06 PDF report files strictly via scoped grants for user-initiated Sharesheet. */
internal class G3ReportFileProvider : FileProvider()

@Singleton
internal class G3ReportFileStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
    cleanup: SessionCleanupRegistry,
    @G3IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val directory = File(context.cacheDir, "c06-reports")

    init {
        cleanup.register("g3-c06-share-cache") {
            withContext(ioDispatcher) {
                clearAllSync()
            }
        }
    }

    suspend fun writeShareFile(fileName: String, pdfBytes: ByteArray): Uri = withContext(ioDispatcher) {
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("Cannot prepare C06 share directory")
        }
        val cutoff = System.currentTimeMillis() - 86_400_000L
        directory.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach(File::delete)
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "visit-report.pdf" }
        val target = File(directory, safeName)
        target.writeBytes(pdfBytes)
        FileProvider.getUriForFile(context, "${context.packageName}.c06.report", target)
    }

    private fun clearAllSync() {
        if (directory.exists()) {
            directory.listFiles()?.filter(File::isFile)?.forEach(File::delete)
        }
    }
}
