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
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * C19 for FAKE mode: bytes come from C01, are checked against the manifest SHA-256 and kept
 * encrypted in memory. No WorkManager and no files, so a pack does not survive the process.
 */
@Singleton
class FakeOfflinePackRepository internal constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val documents: DocumentRepository,
    private val cipher: AesGcmCipher,
    cleanupRegistry: SessionCleanupRegistry,
    private val clock: () -> Long,
    /** Makes progress visible on screen. */
    private val stepDelayMillis: Long,
) : OfflinePackRepository {

    @Inject
    constructor(
        auth: AuthRepository,
        access: AccessChecker,
        documents: DocumentRepository,
        cipher: AesGcmCipher,
        cleanupRegistry: SessionCleanupRegistry,
    ) : this(auth, access, documents, cipher, cleanupRegistry, { System.currentTimeMillis() }, 600L)

    private val packs = MutableStateFlow<Map<String, OfflinePack>>(emptyMap())
    private val contents = HashMap<Pair<String, String>, ByteArray>()

    /** One download or replacement at a time. */
    private val downloadLock = Mutex()

    /** Guards [packs] writes and [contents] against sign-out cleanup and delete. */
    private val storeLock = Any()
    private val failNext = AtomicBoolean(false)

    init {
        cleanupRegistry.register("c19-offline-packs") {
            synchronized(storeLock) {
                contents.clear()
                packs.value = emptyMap()
            }
        }
    }

    fun failNextDownload() = failNext.set(true)

    override fun observePack(profileId: String): Flow<OfflinePack?> =
        combine(packs, auth.currentSession) { all, session ->
            all[profileId]?.takeIf { session.isSignedIn && it.ownerAccountId == session.uid }
        }.distinctUntilChanged()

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
            synchronized(storeLock) {
                if (auth.currentSession.value.uid != owner) throw ContractError.Forbidden("Session changed")
                contents.keys.removeAll { it.first == profileId }
                val pack = OfflinePack(profileId, owner, clock(), items, PackStatus.DOWNLOADING)
                packs.update { it + (profileId to pack) }
            }
            download(profileId)
        }
    }

    override suspend fun resume(profileId: String): Result<Unit> = guarded {
        downloadLock.withLock {
            ownerId(profileId)
            // Files of two source versions are never mixed in one pack.
            if (refreshStale(profileId)) throw ContractError.Conflict(message = "Source documents changed")
            download(profileId)
        }
    }

    override suspend fun checkFreshness(profileId: String): Result<Unit> = guarded {
        ownerId(profileId)
        refreshStale(profileId)
        Unit
    }

    override suspend fun openItem(profileId: String, item: PackItem): Result<ByteArray> = guarded {
        val documentId = item.documentId
        // Opening works offline: it relies on the session and the pack, not on C01 or C02.
        val uid = auth.currentSession.value.uid
        val (pack, sealed) = synchronized(storeLock) {
            packs.value[profileId] to contents[profileId to documentId]
        }
        if (pack == null || pack.ownerAccountId != uid) throw ContractError.Forbidden()
        val stored = pack.items.firstOrNull {
            it.documentId == documentId && it.revision == item.revision && it.checksumSha256 == item.checksumSha256 &&
                it.status == PackItemStatus.VERIFIED
        }
        if (stored == null || sealed == null) throw ContractError.NotFound()
        cipher.decrypt(sealed, "$uid/$profileId/$documentId")
    }

    override suspend fun delete(profileId: String): Result<Unit> = guarded {
        val uid = auth.currentSession.value.uid
        synchronized(storeLock) {
            val pack = packs.value[profileId]
            if (pack != null) {
                if (pack.ownerAccountId != uid) throw ContractError.Forbidden()
                contents.keys.removeAll { it.first == profileId }
                packs.update { it - profileId }
            }
        }
    }

    private suspend fun download(profileId: String) {
        val started = packs.value[profileId] ?: throw ContractError.NotFound()
        setStatus(profileId, started.createdAtEpochMillis, PackStatus.DOWNLOADING)
        try {
            for (item in started.items.filter { it.status != PackItemStatus.VERIFIED }) {
                if (!mark(profileId, started, item.documentId, PackItemStatus.DOWNLOADING)) return
                delay(stepDelayMillis)
                val bytes = if (failNext.getAndSet(false)) null else read(item)
                val stored = synchronized(storeLock) {
                    if (!isCurrent(profileId, started)) return@synchronized false
                    if (bytes != null) {
                        contents[profileId to item.documentId] =
                            cipher.encrypt(bytes, "${started.ownerAccountId}/$profileId/${item.documentId}")
                    }
                    true
                }
                if (!stored) return
                mark(profileId, started, item.documentId, if (bytes != null) PackItemStatus.VERIFIED else PackItemStatus.FAILED)
            }
        } finally {
            // Also runs when the download is cancelled, so no part stays "downloading".
            synchronized(storeLock) {
                val pack = packs.value[profileId]
                if (pack != null && isCurrent(profileId, started)) {
                    val items = pack.items.map {
                        if (it.status == PackItemStatus.DOWNLOADING) it.copy(status = PackItemStatus.PENDING) else it
                    }
                    val ready = items.all { it.status == PackItemStatus.VERIFIED }
                    val next = pack.copy(items = items, status = if (ready) PackStatus.READY else PackStatus.INCOMPLETE)
                    packs.update { it + (profileId to next) }
                }
            }
        }
    }

    /** Null when the part cannot be read or does not match the manifest. */
    private suspend fun read(item: PackItem): ByteArray? {
        val bytes = documents.openContent(item.documentId, item.revision).getOrNull()?.use { it.readBytes() }
        return bytes?.takeIf { sha256(it) == item.checksumSha256 }
    }

    private suspend fun refreshStale(profileId: String): Boolean {
        val pack = packs.value[profileId] ?: return false
        val latest = documents.documents(DocumentQuery(profileId)).getOrThrow().associate { it.documentId to it.revision }
        val stale = pack.items.any { latest[it.documentId] != it.revision }
        if (stale) setStatus(profileId, pack.createdAtEpochMillis, PackStatus.STALE)
        return stale
    }

    private fun setStatus(profileId: String, createdAt: Long, status: PackStatus) = synchronized(storeLock) {
        val pack = packs.value[profileId]
        if (pack != null && pack.createdAtEpochMillis == createdAt) {
            packs.update { it + (profileId to pack.copy(status = status)) }
        }
    }

    private fun mark(profileId: String, of: OfflinePack, documentId: String, status: PackItemStatus): Boolean =
        synchronized(storeLock) {
            val pack = packs.value[profileId]
            if (pack == null || !isCurrent(profileId, of)) return@synchronized false
            val items = pack.items.map { if (it.documentId == documentId) it.copy(status = status) else it }
            packs.update { it + (profileId to pack.copy(items = items)) }
            true
        }

    /** False once the pack was deleted, replaced or cleared by sign-out. */
    private fun isCurrent(profileId: String, of: OfflinePack): Boolean = packs.value[profileId]?.let {
        it.ownerAccountId == of.ownerAccountId && it.createdAtEpochMillis == of.createdAtEpochMillis &&
            auth.currentSession.value.uid == of.ownerAccountId
    } == true

    /** Only the owner may take a profile offline: access shared with others could not be revoked there. */
    private suspend fun ownerId(profileId: String): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        val owns = access.listVisibleProfiles(session.uid, CareScope.PROFILE_CORE).getOrThrow().any {
            it.profileId == profileId && it.role == CareRole.OWNER && it.ownerAccountId == session.uid
        }
        if (!owns) throw ContractError.Forbidden("Only the profile owner can prepare an offline pack")
        return session.uid
    }

    private inline fun <T> guarded(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: ContractError) {
            Result.failure(e)
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
