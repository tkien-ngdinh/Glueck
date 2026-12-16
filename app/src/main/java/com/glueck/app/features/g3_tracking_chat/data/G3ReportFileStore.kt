package com.glueck.app.features.g3_tracking_chat.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.glueck.app.core.auth.SessionCleanupRegistry
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Exposes temporary C06 PDF report files strictly via scoped grants for user-initiated Sharesheet. */
internal class G3ReportFileProvider : FileProvider()

@Singleton
internal class G3ReportFileStore internal constructor(
    private val cacheRoot: File,
    cleanup: SessionCleanupRegistry,
    @G3IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val uriResolver: (File) -> Uri,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        cleanup: SessionCleanupRegistry,
        @G3IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(
        cacheRoot = context.cacheDir,
        cleanup = cleanup,
        ioDispatcher = ioDispatcher,
        uriResolver = { target ->
            FileProvider.getUriForFile(context, "${context.packageName}.c06.report", target)
        },
    )

    private val directory = File(cacheRoot, "c06-reports")

    init {
        cleanup.register("g3-c06-share-cache") {
            withContext(ioDispatcher) {
                clearAllSync()
            }
        }
    }

    suspend fun writeShareFile(fileName: String, pdfBytes: ByteArray): Uri =
        uriResolver(writeShareTargetFile(fileName, pdfBytes))

    internal suspend fun writeShareTargetFile(fileName: String, pdfBytes: ByteArray): File = withContext(ioDispatcher) {
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("Cannot prepare C06 share directory")
        }
        val cutoff = System.currentTimeMillis() - 86_400_000L
        directory.listFiles()?.forEach { child ->
            if (child.lastModified() < cutoff) {
                child.deleteRecursively()
            }
        }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "visit-report.pdf" }
        val isolatedDir = File(directory, UUID.randomUUID().toString())
        if (!isolatedDir.mkdirs()) {
            throw IOException("Cannot prepare unique C06 share folder")
        }
        val target = File(isolatedDir, safeName)
        target.writeBytes(pdfBytes)
        target
    }

    internal suspend fun clearShareCache() = withContext(ioDispatcher) {
        clearAllSync()
    }

    private fun clearAllSync() {
        if (directory.exists()) {
            directory.listFiles()?.forEach(File::deleteRecursively)
        }
    }
}
