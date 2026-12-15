package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.model.Mood
import com.glueck.app.features.g1_profile_comms.model.PrivateNote
import com.glueck.app.features.g1_profile_comms.model.PrivateSpaceRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest

/**
 * C16 for EMULATOR/FIREBASE: notes are written to app-private files, one per note, sealed with the
 * Keystore-backed [cipher]. Nothing here ever goes to the network or to C01/C06/AI/handoff.
 *
 * Notes are separated by account: the directory and the authenticated context both carry the UID,
 * so another account that signs in on the same device neither lists nor decrypts them. Sign-out
 * keeps them on the device for the owner's next sign-in; "delete all" removes them for good.
 */
class EncryptedPrivateSpaceRepository(
    private val auth: AuthRepository,
    private val cleanupRegistry: SessionCleanupRegistry,
    private val cipher: AesGcmCipher,
    private val root: File,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : PrivateSpaceRepository {

    override val requiresDeviceAuth: Boolean = true

    private val lock = Any()

    override suspend fun notes(): Result<List<PrivateNote>> = asAccount { uid ->
        synchronized(lock) {
            accountDir(uid).listFiles { f -> f.name.endsWith(NOTE_SUFFIX) }.orEmpty().mapNotNull { read(uid, it) }
        }.sortedWith(compareByDescending<PrivateNote> { it.updatedAtEpochMillis }.thenBy { it.noteId })
    }

    override suspend fun save(noteId: String, text: String, mood: Mood): Result<PrivateNote> = asAccount { uid ->
        if (noteId.isBlank() || text.isBlank()) throw ContractError.Conflict(message = "Blank input")
        val note = PrivateNote(noteId, text, mood, clock())
        val sealed = cipher.encrypt(encode(note), context(uid))
        synchronized(lock) {
            requireSameSession(uid)
            writeAtomically(File(accountDir(uid), fileName(noteId)), sealed)
        }
        note
    }

    override suspend fun delete(noteId: String): Result<Unit> = asAccount { uid ->
        synchronized(lock) {
            requireSameSession(uid)
            val file = File(accountDir(uid), fileName(noteId))
            // Already gone is fine; still there after delete() would bring the note back in the list.
            if (file.exists() && !file.delete() && file.exists()) throw ContractError.Retryable("Could not delete the note")
        }
        Unit
    }

    override suspend fun deleteAll(): Result<Unit> = asAccount { uid ->
        synchronized(lock) {
            requireSameSession(uid)
            val dir = accountDir(uid)
            // The account's own notes only; consent is a preference, not a note.
            dir.listFiles { f -> f.name.endsWith(NOTE_SUFFIX) || f.name.endsWith(TMP_SUFFIX) }.orEmpty()
                .forEach { if (!it.delete()) throw ContractError.Retryable("Could not delete a note") }
        }
        Unit
    }

    override suspend fun aiConsent(): Result<Boolean> = asAccount { uid ->
        synchronized(lock) { File(accountDir(uid), CONSENT_FILE).takeIf { it.exists() }?.readText() == "1" }
    }

    override suspend fun setAiConsent(granted: Boolean): Result<Unit> = asAccount { uid ->
        synchronized(lock) {
            requireSameSession(uid)
            writeAtomically(File(accountDir(uid), CONSENT_FILE), (if (granted) "1" else "0").toByteArray())
        }
    }

    private fun read(uid: String, file: File): PrivateNote? = try {
        decode(cipher.decrypt(file.readBytes(), context(uid)))
    } catch (e: GeneralSecurityException) {
        null // Not ours or damaged: skipped rather than shown.
    } catch (e: IOException) {
        null
    }

    private fun encode(note: PrivateNote): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use {
            it.writeByte(FORMAT)
            val id = note.noteId.toByteArray()
            it.writeInt(id.size); it.write(id)
            it.writeByte(note.mood.ordinal)
            it.writeLong(note.updatedAtEpochMillis)
            val text = note.text.toByteArray()
            it.writeInt(text.size); it.write(text)
        }
        return out.toByteArray()
    }

    private fun decode(bytes: ByteArray): PrivateNote? = DataInputStream(ByteArrayInputStream(bytes)).use {
        if (it.readByte().toInt() != FORMAT) return null
        val id = ByteArray(it.readInt()).also { b -> it.readFully(b) }
        val mood = Mood.entries.getOrNull(it.readByte().toInt()) ?: return null
        val at = it.readLong()
        val text = ByteArray(it.readInt()).also { b -> it.readFully(b) }
        PrivateNote(String(id), String(text), mood, at)
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + TMP_SUFFIX)
        tmp.writeBytes(bytes)
        // POSIX (Android) replaces atomically; a platform that refuses to overwrite needs the delete first.
        if (!tmp.renameTo(target) && !(target.delete() && tmp.renameTo(target))) {
            tmp.delete()
            throw ContractError.Retryable("Could not store the note")
        }
    }

    private fun accountDir(uid: String): File = File(root, hash(uid)).also { it.mkdirs() }

    private fun fileName(noteId: String) = hash(noteId) + NOTE_SUFFIX

    private fun context(uid: String) = "c16/$uid"

    private fun requireSameSession(uid: String) {
        if (cleanupRegistry.isTransitioning || auth.currentSession.value.uid != uid) {
            throw ContractError.Forbidden("Session is changing")
        }
    }

    private inline fun <T> asAccount(block: (String) -> T): Result<T> {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) return Result.failure(ContractError.Unauthenticated())
        if (cleanupRegistry.isTransitioning) return Result.failure(ContractError.Forbidden("Session is changing"))
        return try {
            Result.success(block(session.uid))
        } catch (e: ContractError) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(ContractError.Retryable("Storage error"))
        } catch (e: GeneralSecurityException) {
            Result.failure(ContractError.Retryable("Encryption error"))
        }
    }

    internal fun storedFiles(uid: String): List<File> = accountDir(uid).listFiles().orEmpty().toList()

    private companion object {
        const val FORMAT = 1
        const val NOTE_SUFFIX = ".note"
        const val TMP_SUFFIX = ".tmp"
        const val CONSENT_FILE = "consent"

        fun hash(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
