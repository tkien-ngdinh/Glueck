package com.glueck.app.features.g2_medication.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

internal data class G2WriteScope(val uid: String, val targetId: String, val scope: CareScope)
internal data class G2PendingWrite(val id: String, val kind: G2WriteKind, val payload: ByteArray)

internal interface G2PendingStore {
    fun list(scope: G2WriteScope, kinds: Set<G2WriteKind>): List<G2PendingWrite>
    fun put(scope: G2WriteScope, write: G2PendingWrite)
    fun remove(scope: G2WriteScope, write: G2PendingWrite)
    fun clear()
}

/** User-confirmed requests awaiting acknowledgment. No Firestore projection is cached here. */
@Singleton
internal class EncryptedG2PendingStore @Inject constructor(
    @ApplicationContext context: Context,
    private val mode: DataSourceMode,
) : G2PendingStore {
    private val directory = File(context.noBackupFilesDir, "g2-confirmed-requests")

    override fun list(scope: G2WriteScope, kinds: Set<G2WriteKind>): List<G2PendingWrite> = storage {
        val prefix = prefix(scope)
        val prefixes = kinds.map { "$prefix-${it.name}-" }
        val files = if (directory.exists()) checkNotNull(directory.list()) else emptyArray()
        files.map { it.removeSuffix(".bak") }
            .filter { name -> name.endsWith(".g2") && prefixes.any(name::startsWith) }
            .distinct().sorted().mapNotNull { name -> read(name) }
    }

    override fun put(scope: G2WriteScope, write: G2PendingWrite) = storage {
        if (!directory.isDirectory && !directory.mkdirs()) throw ContractError.Retryable()
        val name = filename(scope, write)
        val encoded = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeUTF(write.kind.name)
                out.writeUTF(write.id)
                out.write(write.payload)
            }
        }.toByteArray()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(name.toByteArray())
        val file = AtomicFile(File(directory, name))
        val output = file.startWrite()
        try {
            output.write(cipher.iv)
            output.write(cipher.doFinal(encoded))
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    override fun remove(scope: G2WriteScope, write: G2PendingWrite) = storage {
        erase(filename(scope, write))
    }

    override fun clear() = storage {
        // Rotate the key first so even an incomplete filesystem cleanup cannot reveal old requests.
        keyStore().deleteEntry(KEY_ALIAS)
        if (directory.exists()) {
            val files = checkNotNull(directory.list())
            files.filter { it.endsWith(".g2") || it.endsWith(".g2.bak") || it.endsWith(".g2.new") }
                .map { it.removeSuffix(".bak").removeSuffix(".new") }.distinct().forEach(::erase)
        }
    }

    private fun erase(name: String) {
        val file = File(directory, name)
        AtomicFile(file).delete()
        if (file.exists() || File(directory, "$name.bak").exists() || File(directory, "$name.new").exists()) {
            throw ContractError.Retryable("G2 request cleanup failed")
        }
    }

    private fun read(name: String): G2PendingWrite? {
        val ciphertext = try {
            AtomicFile(File(directory, name)).readFully()
        } catch (_: FileNotFoundException) {
            return null
        }
        if (ciphertext.size <= IV_BYTES) throw ContractError.Retryable()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, ciphertext, 0, IV_BYTES))
        cipher.updateAAD(name.toByteArray())
        val bytes = cipher.doFinal(ciphertext, IV_BYTES, ciphertext.size - IV_BYTES)
        return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val kind = G2WriteKind.valueOf(input.readUTF())
            G2PendingWrite(input.readUTF(), kind, input.readBytes())
        }
    }

    private fun filename(scope: G2WriteScope, write: G2PendingWrite) =
        "${prefix(scope)}-${write.kind.name}-${digest(write.id)}.g2"

    private fun prefix(scope: G2WriteScope) = digest("${mode.name}\u0000${scope.uid}\u0000${scope.targetId}\u0000${scope.scope.name}")

    private fun digest(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey {
        (keyStore().getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private inline fun <T> storage(work: () -> T): T = try {
        work()
    } catch (error: ContractError) {
        throw error
    } catch (_: Exception) {
        throw ContractError.Retryable("G2 local request storage is unavailable")
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_ALIAS = "glueck.g2.pending-requests.v1"
        const val IV_BYTES = 12
    }
}
