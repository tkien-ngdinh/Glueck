package com.glueck.app.features.g2_medication.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.glueck.app.core.auth.SessionCleanupRegistry
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The external camera receives only a short-lived grant for one private cache file. */
internal class C03PhotoProvider : FileProvider()

@Singleton
internal class C03CameraFiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
    cleanup: SessionCleanupRegistry,
) {
    private val directory = File(context.cacheDir, "c03-capture")

    init {
        cleanup.register("g2-camera-capture") {
            withContext(Dispatchers.IO) {
                if (directory.exists()) {
                    val files = checkNotNull(directory.listFiles())
                    files.filter(File::isFile).forEach { check(it.delete() || !it.exists()) }
                }
            }
        }
    }

    fun create(): Pair<String, Uri> {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot open capture directory")
        val cutoff = System.currentTimeMillis() - 86_400_000L
        directory.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach(File::delete)
        val capture = File.createTempFile("c03-", ".jpg", directory)
        return try {
            capture.name to FileProvider.getUriForFile(context, "${context.packageName}.c03.photo", capture)
        } catch (error: Exception) {
            capture.delete()
            throw error
        }
    }

    fun input(token: String, title: String): EvidenceInput? =
        file(token)?.let { photo -> EvidenceInput(title, "image/jpeg", { photo.inputStream() }) }

    fun discard(token: String) {
        file(token)?.delete()
    }

    private fun file(token: String): File? =
        token.takeIf { it.matches(Regex("c03-[A-Za-z0-9-]+[.]jpg")) }?.let { File(directory, it) }
}
