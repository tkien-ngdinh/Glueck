package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.model.Mood
import com.glueck.app.features.g1_profile_comms.model.PrivateNote
import com.glueck.app.features.g1_profile_comms.model.PrivateSpaceRepository
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** C16 for FAKE mode: only ciphertext is kept, per account, in memory. */
@Singleton
class FakePrivateSpaceRepository internal constructor(
    private val auth: AuthRepository,
    private val cipher: AesGcmCipher,
    private val clock: () -> Long,
) : PrivateSpaceRepository {

    @Inject
    constructor(auth: AuthRepository, cipher: AesGcmCipher) : this(auth, cipher, { System.currentTimeMillis() })

    internal class SealedNote(val body: ByteArray, val mood: Mood, val updatedAt: Long)

    private val notesByAccount = ConcurrentHashMap<String, ConcurrentHashMap<String, SealedNote>>()
    private val consentByAccount = ConcurrentHashMap<String, Boolean>()

    override suspend fun notes(): Result<List<PrivateNote>> = asAccount { uid ->
        notesByAccount[uid].orEmpty()
            .map { (noteId, note) ->
                val text = String(cipher.decrypt(note.body, "$uid/$noteId"))
                PrivateNote(noteId, text, note.mood, note.updatedAt)
            }
            .sortedWith(compareByDescending<PrivateNote> { it.updatedAtEpochMillis }.thenBy { it.noteId })
    }

    override suspend fun save(noteId: String, text: String, mood: Mood): Result<PrivateNote> = asAccount { uid ->
        if (noteId.isBlank() || text.isBlank()) throw ContractError.Conflict(message = "Blank input")
        val now = clock()
        val body = cipher.encrypt(text.toByteArray(), "$uid/$noteId")
        notesByAccount.getOrPut(uid) { ConcurrentHashMap() }[noteId] = SealedNote(body, mood, now)
        PrivateNote(noteId, text, mood, now)
    }

    override suspend fun delete(noteId: String): Result<Unit> = asAccount { uid ->
        notesByAccount[uid]?.remove(noteId)
        Unit
    }

    override suspend fun deleteAll(): Result<Unit> = asAccount { uid ->
        notesByAccount.remove(uid)
        Unit
    }

    override suspend fun aiConsent(): Result<Boolean> = asAccount { uid -> consentByAccount[uid] ?: false }

    override suspend fun setAiConsent(granted: Boolean): Result<Unit> = asAccount { uid ->
        consentByAccount[uid] = granted
    }

    /** What is actually stored, so tests can check that no plain text is kept. */
    internal fun storedBodies(uid: String): List<ByteArray> = notesByAccount[uid].orEmpty().values.map { it.body }

    private inline fun <T> asAccount(block: (String) -> T): Result<T> {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) return Result.failure(ContractError.Unauthenticated())
        return try {
            Result.success(block(session.uid))
        } catch (e: ContractError) {
            Result.failure(e)
        }
    }
}
