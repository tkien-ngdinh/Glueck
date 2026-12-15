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
 * - A new pack is built in a separate "staging" directory and replaces the working one only after every
 *   part has passed its checksum, so an interrupted replacement never costs the user the pack that opens.
 * - Sign-out and account switch wipe every pack on the device (the pack holds medical documents). The
 *   handler is registered when this class is created, which the application does at start-up.
 * - Nothing is written while T01 is changing session ([SessionCleanupRegistry.isTransitioning]).
 * - Download runs in the caller's coroutine (S19 view model). [scheduleResume] also queues a WorkManager
 *   job ([OfflinePackDownloadWorker]) that calls [resume], so a download cut off by leaving the screen,
 *   a lost network or a killed process continues from the checkpoint once the network is back.
 */
class FileOfflinePackRepository(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val documents: DocumentRepository,
    private val cipher: AesGcmCipher,
    private val cleanupRegistry: SessionCleanupRegistry,
    private val root: File,
    private val io: CoroutineDispatcher,
    /** Asked to keep a download going in the background; WorkManager in the app, nothing in tests. */
    private val scheduleResume: (String) -> Unit = {},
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

    override fun observePack(profileId: String): Flow<OfflinePack?> = observe(profileId) { active, staging -> active ?: staging }

    override fun observeReplacement(profileId: String): Flow<OfflinePack?> =
        observe(profileId) { active, staging -> staging.takeIf { active != null } }

    private fun observe(profileId: String, pick: (OfflinePack?, OfflinePack?) -> OfflinePack?): Flow<OfflinePack?> = flow {
        val uid = auth.currentSession.value.uid
        if (uid.isNotBlank()) loadAll(uid, profileId)
        emitAll(
            combine(cache, auth.currentSession) { all, session ->
                if (session.isSignedIn) {
                    pick(all[key(session.uid, profileId, ACTIVE)], all[key(session.uid, profileId, STAGING)])
                } else {
                    null
                }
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
                    if (auth.currentSession.value.uid != owner || cleanupRegistry.isTransitioning) {
                        throw ContractError.Forbidden("Session changed")
                    }
                    // Only an unfinished earlier attempt is dropped; the working pack stays until replaced.
                    slotDir(owner, profileId, STAGING).deleteRecursively()
                    cache.update { it - key(owner, profileId, STAGING) }
                    store(OfflinePack(profileId, owner, clock(), items, PackStatus.DOWNLOADING), STAGING)
                }
            }
            scheduleResume(profileId)
            download(profileId)
        }
    }

    override suspend fun resume(profileId: String): Result<Unit> = guarded {
        downloadLock.withLock {
            val owner = ownerId(profileId)
            withContext(io) { loadAll(owner, profileId) }
            // Files of two source versions are never mixed in one pack.
            if (refreshStale(owner, profileId)) throw ContractError.Conflict(message = "Source documents changed")
            scheduleResume(profileId)
            download(profileId)
        }
    }

    override suspend fun checkFreshness(profileId: String): Result<Unit> = guarded {
        val owner = ownerId(profileId)
        withContext(io) { loadAll(owner, profileId) }
        refreshStale(owner, profileId)
        Unit
    }

    override suspend fun openItem(profileId: String, item: PackItem): Result<ByteArray> = guarded {
        // Opening works offline: it relies on the session and the files, not on C01 or C02.
        val uid = signedInUid()
        withContext(io) {
            loadAll(uid, profileId)
            synchronized(storeLock) {
                // Exactly the part the user chose (document + revision + checksum); never a different version.
                val plain = listOf(STAGING, ACTIVE).firstNotNullOfOrNull { slot ->
                    val pack = cache.value[key(uid, profileId, slot)] ?: return@firstNotNullOfOrNull null
                    val stored = pack.items.firstOrNull {
                        it.documentId == item.documentId && it.revision == item.revision &&
                            it.checksumSha256 == item.checksumSha256 && it.status == PackItemStatus.VERIFIED
                    } ?: return@firstNotNullOfOrNull null
                    val file = partFile(uid, profileId, item.documentId, slot)
                    if (!file.exists()) return@firstNotNullOfOrNull null
                    try {
                        cipher.decrypt(file.readBytes(), partContext(uid, profileId, item.documentId))
                            .takeIf { sha256(it) == stored.checksumSha256 }
                    } catch (e: GeneralSecurityException) {
                        null
                    }
                }
                plain ?: throw ContractError.NotFound()
            }
        }
    }

    override suspend fun delete(profileId: String): Result<Unit> = guarded {
        val uid = signedInUid()
        withContext(io) {
            synchronized(storeLock) {
                packDir(uid, profileId).deleteRecursively()
                cache.update { it - key(uid, profileId, ACTIVE) - key(uid, profileId, STAGING) }
            }
        }
    }

    /** Fills in the parts of the pack being worked on; the staging pack when there is one. */
    private suspend fun download(profileId: String) {
        val uid = signedInUid()
        val started = withContext(io) { loadAll(uid, profileId) } ?: throw ContractError.NotFound()
        val slot = slotOf(uid, profileId, started)
        setStatus(profileId, started, slot, PackStatus.DOWNLOADING)
        // A part lost to a network or Storage hiccup is not the same as a part that failed its checksum:
        // the first makes this run fail with a retryable error so callers (WorkManager) try again.
        var transient: ContractError? = null
        try {
            for (item in started.items.filter { it.status != PackItemStatus.VERIFIED }) {
                if (!mark(profileId, started, slot, item.documentId, PackItemStatus.DOWNLOADING)) return
                val fetched = withContext(io) { read(item) }
                val bytes = fetched.bytes
                if (fetched.error?.retryable == true && transient == null) transient = fetched.error
                val stored = withContext(io) {
                    synchronized(storeLock) {
                        if (!isCurrent(profileId, started, slot)) return@synchronized false
                        if (bytes != null) writePart(uid, profileId, item.documentId, bytes, slot)
                        true
                    }
                }
                if (!stored) return
                mark(
                    profileId, started, slot, item.documentId,
                    if (bytes != null) PackItemStatus.VERIFIED else PackItemStatus.FAILED,
                )
            }
        } finally {
            // Also runs when the download is cancelled, so no part stays "downloading".
            withContext(NonCancellable + io) {
                synchronized(storeLock) {
                    val pack = cache.value[key(uid, profileId, slot)]
                    if (pack != null && isCurrent(profileId, started, slot)) {
                        val items = pack.items.map {
                            if (it.status == PackItemStatus.DOWNLOADING) it.copy(status = PackItemStatus.PENDING) else it
                        }
                        val ready = items.all { it.status == PackItemStatus.VERIFIED }
                        val next = pack.copy(items = items, status = if (ready) PackStatus.READY else PackStatus.INCOMPLETE)
                        store(next, slot)
                        if (ready && slot == STAGING) {
                            try {
                                promote(uid, profileId)
                            } catch (e: IOException) {
                                // Stays a verified replacement beside the old pack; the next load retries the switch.
                            }
                        }
                    }
                }
            }
        }
        transient?.let { throw it }
    }

    /**
     * Makes the fully verified staging pack the working one. The old pack is never touched until the new
     * one is in place: the directory is renamed to its own name, the `current` pointer is replaced in one
     * step, and only then is the old directory removed. Any failure leaves the old pack and the staging
     * pack as they were. Call under [storeLock].
     */
    private fun promote(uid: String, profileId: String) {
        val staging = cache.value[key(uid, profileId, STAGING)] ?: return
        val dir = packDir(uid, profileId)
        val oldName = activeName(uid, profileId)
        var newName = "gen-${staging.createdAtEpochMillis}"
        var attempt = 0
        while (File(dir, newName).exists()) newName = "gen-${staging.createdAtEpochMillis}-${++attempt}"
        val stagingDir = slotDir(uid, profileId, STAGING)
        val target = File(dir, newName)
        // The marker survives a killed process: [recoverSwitch] finishes or abandons the switch on the next load.
        writeAtomically(File(dir, SWITCH), newName.toByteArray())
        if (!stagingDir.renameTo(target)) {
            File(dir, SWITCH).delete()
            throw IOException("Pack could not be switched")
        }
        try {
            writeAtomically(File(dir, POINTER), newName.toByteArray())
        } catch (e: Exception) {
            target.renameTo(stagingDir)
            File(dir, SWITCH).delete()
            throw e
        }
        File(dir, SWITCH).delete()
        cache.update { it - key(uid, profileId, STAGING) - key(uid, profileId, ACTIVE) + (key(uid, profileId, ACTIVE) to staging) }
        sweep(dir, keep = setOf(newName, STAGING, POINTER, SWITCH))
        if (oldName != newName) File(dir, oldName).deleteRecursively()
    }

    /**
     * A process that died inside [promote] left a `switching` marker. If the new generation directory was
     * already renamed into place, finish by pointing `current` at it; otherwise the staging pack is
     * still where it was and nothing needs doing. Either way the marker goes.
     */
    private fun recoverSwitch(uid: String, profileId: String) {
        val dir = packDir(uid, profileId)
        val marker = File(dir, SWITCH)
        if (!marker.exists()) return
        val name = marker.readText()
        if (name.isNotBlank() && File(dir, name).isDirectory) {
            try {
                writeAtomically(File(dir, POINTER), name.toByteArray())
            } catch (e: IOException) {
                return // Out of space or similar: the working pack and the marker stay; the next load retries.
            } catch (e: ContractError) {
                return
            }
            cache.update { it - key(uid, profileId, ACTIVE) - key(uid, profileId, STAGING) }
            sweep(dir, keep = setOf(name, STAGING, POINTER, SWITCH))
        }
        marker.delete()
    }

    /** Removes what an interrupted switch left behind. */
    private fun sweep(dir: File, keep: Set<String>) {
        dir.listFiles().orEmpty().filter { it.name !in keep && !it.name.endsWith(".tmp") }.forEach { it.deleteRecursively() }
    }

    private fun slotOf(uid: String, profileId: String, pack: OfflinePack) =
        if (cache.value[key(uid, profileId, STAGING)]?.createdAtEpochMillis == pack.createdAtEpochMillis) STAGING else ACTIVE

    private class Fetched(val bytes: ByteArray?, val error: ContractError? = null)

    /** No bytes when the part cannot be read or does not match the manifest; [Fetched.error] says why if it was an error. */
    private suspend fun read(item: PackItem): Fetched {
        val bytes = try {
            val opened = documents.openContent(item.documentId, item.revision)
            opened.exceptionOrNull()?.let { return Fetched(null, it as? ContractError ?: ContractError.Retryable()) }
            opened.getOrThrow().use { it.readBytes() }
        } catch (e: IOException) {
            return Fetched(null, ContractError.Network("Download interrupted"))
        }
        return if (sha256(bytes) == item.checksumSha256) Fetched(bytes) else Fetched(null)
    }

    private suspend fun refreshStale(uid: String, profileId: String): Boolean {
        val pack = cache.value[key(uid, profileId, STAGING)] ?: cache.value[key(uid, profileId, ACTIVE)] ?: return false
        val latest = documents.documents(DocumentQuery(profileId)).getOrThrow().associate { it.documentId to it.revision }
        val stale = pack.items.any { latest[it.documentId] != it.revision }
        if (stale) setStatus(profileId, pack, slotOf(uid, profileId, pack), PackStatus.STALE)
        return stale
    }

    private fun setStatus(profileId: String, of: OfflinePack, slot: String, status: PackStatus) = synchronized(storeLock) {
        val pack = cache.value[key(of.ownerAccountId, profileId, slot)]
        if (pack != null && pack.createdAtEpochMillis == of.createdAtEpochMillis && !cleanupRegistry.isTransitioning) {
            store(pack.copy(status = status), slot)
        }
    }

    private fun mark(profileId: String, of: OfflinePack, slot: String, documentId: String, status: PackItemStatus): Boolean =
        synchronized(storeLock) {
            val pack = cache.value[key(of.ownerAccountId, profileId, slot)]
            if (pack == null || !isCurrent(profileId, of, slot)) return@synchronized false
            store(pack.copy(items = pack.items.map { if (it.documentId == documentId) it.copy(status = status) else it }), slot)
            true
        }

    /** False once the pack was deleted, replaced or wiped, or while T01 is closing the session. */
    private fun isCurrent(profileId: String, of: OfflinePack, slot: String): Boolean =
        !cleanupRegistry.isTransitioning && cache.value[key(of.ownerAccountId, profileId, slot)]?.let {
            it.createdAtEpochMillis == of.createdAtEpochMillis && auth.currentSession.value.uid == of.ownerAccountId
        } == true

    /** Writes the manifest (checkpoint) and publishes the pack. Call under [storeLock]. */
    private fun store(pack: OfflinePack, slot: String) {
        val bytes = cipher.encrypt(encode(pack), manifestContext(pack.ownerAccountId, pack.profileId))
        writeAtomically(manifestFile(pack.ownerAccountId, pack.profileId, slot), bytes)
        cache.update { it + (key(pack.ownerAccountId, pack.profileId, slot) to pack) }
    }

    /** Loads both packs of the profile and returns the one to show (staging first). */
    private fun loadAll(uid: String, profileId: String): OfflinePack? = synchronized(storeLock) {
        recoverSwitch(uid, profileId)
        val staging = loadFromDisk(uid, profileId, STAGING)
        val active = loadFromDisk(uid, profileId, ACTIVE)
        // A restart right after the last part was verified: finish the switch.
        if (staging != null && staging.status == PackStatus.READY && !cleanupRegistry.isTransitioning) {
            // If the switch fails the verified staging pack and the old one both stay usable.
            try {
                promote(uid, profileId)
                return cache.value[key(uid, profileId, ACTIVE)]
            } catch (e: IOException) {
                return active ?: staging
            }
        }
        staging ?: active
    }

    /**
     * Brings one pack into [cache] after a restart. A part that was still downloading when the process
     * died goes back to PENDING; a verified part whose file is gone too.
     */
    private fun loadFromDisk(uid: String, profileId: String, slot: String): OfflinePack? = synchronized(storeLock) {
        cache.value[key(uid, profileId, slot)]?.let { return it }
        val file = manifestFile(uid, profileId, slot)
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
                it.status == PackItemStatus.VERIFIED && !partFile(uid, profileId, it.documentId, slot).exists() ->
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
        pack.copy(items = items, status = status).also { cache.update { all -> all + (key(uid, profileId, slot) to it) } }
    }

    private fun writePart(uid: String, profileId: String, documentId: String, bytes: ByteArray, slot: String) {
        val sealed = cipher.encrypt(bytes, partContext(uid, profileId, documentId))
        writeAtomically(partFile(uid, profileId, documentId, slot), sealed)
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
            if (e.retryable && withContext(io) { hasStoredPack(uid, profileId) }) return uid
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
    /** Directory name of the working pack: what `current` points to, or the first-generation name. */
    private fun activeName(uid: String, profileId: String): String =
        File(packDir(uid, profileId), POINTER).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() } ?: ACTIVE

    private fun slotDir(uid: String, profileId: String, slot: String) =
        File(packDir(uid, profileId), if (slot == ACTIVE) activeName(uid, profileId) else slot)
    private fun manifestFile(uid: String, profileId: String, slot: String) = File(slotDir(uid, profileId, slot), "manifest")
    private fun partFile(uid: String, profileId: String, documentId: String, slot: String) =
        File(slotDir(uid, profileId, slot), hash(documentId) + ".part")
    private fun hasStoredPack(uid: String, profileId: String) =
        manifestFile(uid, profileId, ACTIVE).exists() || manifestFile(uid, profileId, STAGING).exists()

    private fun manifestContext(uid: String, profileId: String) = "c19/manifest/$uid/$profileId"
    private fun partContext(uid: String, profileId: String, documentId: String) = "c19/part/$uid/$profileId/$documentId"
    private fun key(uid: String, profileId: String, slot: String) = "$uid/$profileId/$slot"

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
        const val ACTIVE = "active"
        const val STAGING = "staging"
        const val POINTER = "current"
        const val SWITCH = "switching"

        fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).toHex()

        fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}
