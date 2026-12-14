package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.features.g1_profile_comms.model.OfflinePack
import com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository
import com.glueck.app.features.g1_profile_comms.model.PackItem
import com.glueck.app.features.g1_profile_comms.model.PackItemStatus
import com.glueck.app.features.g1_profile_comms.model.PackStatus
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * C19 for EMULATOR/FIREBASE. A pack is a directory of app-private files under the owner's UID hash:
 * an encrypted manifest (the checkpoint) plus one encrypted part per document.
 *
 * - A part is downloaded from C01, checked against the manifest SHA-256, sealed, written to a temp
 *   file and renamed, and only then marked VERIFIED in the manifest. A killed or cancelled download
 *   therefore leaves verified parts untouched and everything else PENDING, so [resume] only fetches
 *   what is missing and never repeats a verified part.
 * - [openItem] reads files and the session only: it works with the network off.
 * - Sign-out and account switch wipe every pack on the device (the pack holds medical documents).
 * - Download runs in the caller's coroutine (S19 view model); it is not a WorkManager job, so leaving
 *   the screen cancels it and the user resumes from the checkpoint.
 */
class FileOfflinePackRepository(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val documents: DocumentRepository,
    private val cipher: AesGcmCipher,
    cleanupRegistry: SessionCleanupRegistry,
    private val root: File,
    private val io: CoroutineDispatcher,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : OfflinePackRepository {

    private val cache = MutableStateFlow<Map<String, OfflinePack>>(emptyMap())

    /** One download or replacement at a time. */
    private val downloadLock = Mutex()

    /** Guards the files and [cache] against sign-out cleanup, delete and replacement. */
    private val storeLock = Any()

    init {
        cleanupRegistry.register("c19-offline-packs") {
            withContext(io) {
                synchronized(storeLock) {
                    cache.value = emptyMap()
                    if (root.exists() && !root.deleteRecursively()) {
                        throw IOException("Offline packs could not be removed")
                    }
                }
            }
        }
    }

    override fun observePack(profileId: String): Flow<OfflinePack?> = flow {
        val uid = auth.currentSession.value.uid
        if (uid.isNotBlank()) loadFromDisk(uid, profileId)
        emitAll(
            combine(cache, auth.currentSession) { all, session ->
                if (session.isSignedIn) all[key(session.uid, profileId)] else null
            }.distinctUntilChanged(),
        )
    }.flowOn(io)

    override suspend fun requireOwner(profileId: String): Result<Unit> = guarded { ownerId(profileId); Unit }

    override suspend fun create(profileId: String, documentIds: Set<String>): Result<Unit> = guarded {
        downloadLock.withLock {
            val owner = ownerId(profileId)
            val sources = documents.documents(DocumentQuery(profileId)).getOrThrow()
                .filter { it.documentId in documentIds }
            if (sources.isEmpty() || sources.size != documentIds.size) {
                throw ContractError.Conflict(message = "Selection no longer matches the documents")
            }
            if (sources.size > OfflinePackRepository.MAX_FILES ||
                sources.sumOf { it.sizeBytes } > OfflinePackRepository.MAX_BYTES
            ) {
                throw ContractError.Conflict(message = "Pack is too large")
            }
            val items = sources.map {
                PackItem(
                    it.documentId, it.title, it.mimeType, it.revision, it.sizeBytes, it.checksumSha256,
                    PackItemStatus.PENDING,
                )
            }
            withContext(io) {
                synchronized(storeLock) {
                    if (auth.currentSession.value.uid != owner) throw ContractError.Forbidden("Session changed")
                    packDir(owner, profileId).deleteRecursively()
                    store(OfflinePack(profileId, owner, clock(), items, PackStatus.DOWNLOADING))
                }
            }
            download(profileId)
        }
    }

    override suspend fun resume(profileId: String): Result<Unit> = guarded {
        downloadLock.withLock {
            val owner = ownerId(profileId)
            withContext(io) { loadFromDisk(owner, profileId) }
            // Files of two source versions are never mixed in one pack.
            if (refreshStale(owner, profileId)) throw ContractError.Conflict(message = "Source documents changed")
            download(profileId)
        }
    }

    override suspend fun checkFreshness(profileId: String): Result<Unit> = guarded {
        val owner = ownerId(profileId)
        withContext(io) { loadFromDisk(owner, profileId) }
        refreshStale(owner, profileId)
        Unit
    }

    override suspend fun openItem(profileId: String, documentId: String): Result<ByteArray> = guarded {
        // Opening works offline: it relies on the session and the files, not on C01 or C02.
        val uid = signedInUid()
        withContext(io) {
            loadFromDisk(uid, profileId)
            synchronized(storeLock) {
                val pack = cache.value[key(uid, profileId)] ?: throw ContractError.NotFound()
                val item = pack.items.firstOrNull { it.documentId == documentId && it.status == PackItemStatus.VERIFIED }
                    ?: throw ContractError.NotFound()
                val file = partFile(uid, profileId, documentId)
                if (!file.exists()) throw ContractError.NotFound()
                val plain = try {
                    cipher.decrypt(file.readBytes(), partContext(uid, profileId, documentId))
                } catch (e: GeneralSecurityException) {
                    throw ContractError.NotFound("Part is damaged")
                }
                if (sha256(plain) != item.checksumSha256) throw ContractError.NotFound("Part is damaged")
                plain
            }
        }
    }

    override suspend fun delete(profileId: String): Result<Unit> = guarded {
        val uid = signedInUid()
        withContext(io) {
            synchronized(storeLock) {
                packDir(uid, profileId).deleteRecursively()
                cache.update { it - key(uid, profileId) }
            }
        }
    }

    private suspend fun download(profileId: String) {
        val uid = signedInUid()
        val started = withContext(io) { loadFromDisk(uid, profileId) } ?: throw ContractError.NotFound()
        setStatus(profileId, started, PackStatus.DOWNLOADING)
        try {
            for (item in started.items.filter { it.status != PackItemStatus.VERIFIED }) {
                if (!mark(profileId, started, item.documentId, PackItemStatus.DOWNLOADING)) return
                val bytes = withContext(io) { read(item) }
                val stored = withContext(io) {
                    synchronized(storeLock) {
                        if (!isCurrent(profileId, started)) return@synchronized false
                        if (bytes != null) writePart(uid, profileId, item.documentId, bytes)
                        true
                    }
                }
                if (!stored) return
                mark(profileId, started, item.documentId, if (bytes != null) PackItemStatus.VERIFIED else PackItemStatus.FAILED)
            }
        } finally {
            // Also runs when the download is cancelled, so no part stays "downloading".
            withContext(NonCancellable + io) {
                synchronized(storeLock) {
                    val pack = cache.value[key(uid, profileId)]
                    if (pack != null && isCurrent(profileId, started)) {
                        val items = pack.items.map {
                            if (it.status == PackItemStatus.DOWNLOADING) it.copy(status = PackItemStatus.PENDING) else it
                        }
                        val ready = items.all { it.status == PackItemStatus.VERIFIED }
                        store(pack.copy(items = items, status = if (ready) PackStatus.READY else PackStatus.INCOMPLETE))
                    }
                }
            }
        }
    }

    /** Null when the part cannot be read or does not match the manifest. */
    private suspend fun read(item: PackItem): ByteArray? {
        val bytes = try {
            documents.openContent(item.documentId, item.revision).getOrNull()?.use { it.readBytes() }
        } catch (e: IOException) {
            null
        }
        return bytes?.takeIf { sha256(it) == item.checksumSha256 }
    }

    private suspend fun refreshStale(uid: String, profileId: String): Boolean {
        val pack = cache.value[key(uid, profileId)] ?: return false
        val latest = documents.documents(DocumentQuery(profileId)).getOrThrow().associate { it.documentId to it.revision }
        val stale = pack.items.any { latest[it.documentId] != it.revision }
        if (stale) setStatus(profileId, pack, PackStatus.STALE)
        return stale
    }

    private fun setStatus(profileId: String, of: OfflinePack, status: PackStatus) = synchronized(storeLock) {
        val pack = cache.value[key(of.ownerAccountId, profileId)]
        if (pack != null && pack.createdAtEpochMillis == of.createdAtEpochMillis) store(pack.copy(status = status))
    }

    private fun mark(profileId: String, of: OfflinePack, documentId: String, status: PackItemStatus): Boolean =
        synchronized(storeLock) {
            val pack = cache.value[key(of.ownerAccountId, profileId)]
            if (pack == null || !isCurrent(profileId, of)) return@synchronized false
            store(pack.copy(items = pack.items.map { if (it.documentId == documentId) it.copy(status = status) else it }))
            true
        }

    /** False once the pack was deleted, replaced or wiped by sign-out. */
    private fun isCurrent(profileId: String, of: OfflinePack): Boolean =
        cache.value[key(of.ownerAccountId, profileId)]?.let {
            it.createdAtEpochMillis == of.createdAtEpochMillis && auth.currentSession.value.uid == of.ownerAccountId
        } == true

    /** Writes the manifest (checkpoint) and publishes the pack. Call under [storeLock]. */
    private fun store(pack: OfflinePack) {
        val bytes = cipher.encrypt(encode(pack), manifestContext(pack.ownerAccountId, pack.profileId))
        writeAtomically(manifestFile(pack.ownerAccountId, pack.profileId), bytes)
        cache.update { it + (key(pack.ownerAccountId, pack.profileId) to pack) }
    }

    /**
     * Brings the pack of ([uid], [profileId]) into [cache] after a restart. A part that was still
     * downloading when the process died goes back to PENDING; a verified part whose file is gone too.
     */
    private fun loadFromDisk(uid: String, profileId: String): OfflinePack? = synchronized(storeLock) {
        cache.value[key(uid, profileId)]?.let { return it }
        val file = manifestFile(uid, profileId)
        if (!file.exists()) return null
        val pack = try {
            decode(cipher.decrypt(file.readBytes(), manifestContext(uid, profileId)), uid, profileId)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IOException) {
            null
        } ?: return null
        val items = pack.items.map {
            when {
                it.status == PackItemStatus.VERIFIED && !partFile(uid, profileId, it.documentId).exists() ->
                    it.copy(status = PackItemStatus.PENDING)
                it.status == PackItemStatus.DOWNLOADING -> it.copy(status = PackItemStatus.PENDING)
                else -> it
            }
        }
        val status = when {
            pack.status == PackStatus.STALE -> PackStatus.STALE
            items.all { it.status == PackItemStatus.VERIFIED } -> PackStatus.READY
            else -> PackStatus.INCOMPLETE
        }
        pack.copy(items = items, status = status).also { cache.update { all -> all + (key(uid, profileId) to it) } }
    }

    private fun writePart(uid: String, profileId: String, documentId: String, bytes: ByteArray) {
        val sealed = cipher.encrypt(bytes, partContext(uid, profileId, documentId))
        writeAtomically(partFile(uid, profileId, documentId), sealed)
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(bytes)
        // POSIX (Android) replaces atomically; a platform that refuses to overwrite needs the delete first.
        if (!tmp.renameTo(target) && !(target.delete() && tmp.renameTo(target))) {
            tmp.delete()
            throw ContractError.Retryable("Could not store the offline pack")
        }
    }

    private fun encode(pack: OfflinePack): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { o ->
            o.writeByte(FORMAT)
            o.writeLong(pack.createdAtEpochMillis)
            o.writeByte(pack.status.ordinal)
            o.writeInt(pack.items.size)
            pack.items.forEach {
                o.writeUTF(it.documentId); o.writeUTF(it.title); o.writeUTF(it.mimeType)
                o.writeLong(it.revision); o.writeLong(it.sizeBytes); o.writeUTF(it.checksumSha256)
                o.writeByte(it.status.ordinal)
            }
        }
        return out.toByteArray()
    }

    private fun decode(bytes: ByteArray, uid: String, profileId: String): OfflinePack? =
        DataInputStream(ByteArrayInputStream(bytes)).use { i ->
            if (i.readByte().toInt() != FORMAT) return null
            val createdAt = i.readLong()
            val status = PackStatus.entries.getOrNull(i.readByte().toInt()) ?: return null
            val items = List(i.readInt()) {
                PackItem(
                    i.readUTF(), i.readUTF(), i.readUTF(), i.readLong(), i.readLong(), i.readUTF(),
                    PackItemStatus.entries.getOrNull(i.readByte().toInt()) ?: return null,
                )
            }
            OfflinePack(profileId, uid, createdAt, items, status)
        }

    /** Only the owner may take a profile offline: access shared with others could not be revoked there. */
    private suspend fun ownerId(profileId: String): String {
        val uid = signedInUid()
        val owns = try {
            access.listVisibleProfiles(uid, CareScope.PROFILE_CORE).getOrThrow().any {
                it.profileId == profileId && it.role == CareRole.OWNER && it.ownerAccountId == uid
            }
        } catch (e: ContractError) {
            // No network: a pack that was only ever stored for this owner stays usable.
            if (e.retryable && withContext(io) { manifestFile(uid, profileId).exists() }) return uid
            throw e
        }
        if (!owns) throw ContractError.Forbidden("Only the profile owner can prepare an offline pack")
        return uid
    }

    private fun signedInUid(): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        return session.uid
    }

    private fun packDir(uid: String, profileId: String) = File(File(root, hash(uid)), hash(profileId))
    private fun manifestFile(uid: String, profileId: String) = File(packDir(uid, profileId), "manifest")
    private fun partFile(uid: String, profileId: String, documentId: String) =
        File(packDir(uid, profileId), hash(documentId) + ".part")

    private fun manifestContext(uid: String, profileId: String) = "c19/manifest/$uid/$profileId"
    private fun partContext(uid: String, profileId: String, documentId: String) = "c19/part/$uid/$profileId/$documentId"
    private fun key(uid: String, profileId: String) = "$uid/$profileId"

    private inline fun <T> guarded(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: ContractError) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(ContractError.Retryable("Storage error"))
        }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private companion object {
        const val FORMAT = 1

        fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).toHex()

        fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}
