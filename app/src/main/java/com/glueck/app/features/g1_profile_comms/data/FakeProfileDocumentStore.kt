package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineCursor
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelinePage
import com.glueck.app.core.contracts.TimelineQuery
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * In-memory C01 implementation for FAKE mode. Data is synthetic and lost with the process.
 * Permissions come from the injected C02 [AccessChecker]; the actor from the T01 session.
 */
@Singleton
class FakeProfileDocumentStore internal constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val clock: () -> Long,
    seedDefaults: Boolean,
) : ProfileRepository, DocumentRepository, TimelineAdapter {

    @Inject
    constructor(auth: AuthRepository, access: AccessChecker) :
        this(auth, access, { System.currentTimeMillis() }, seedDefaults = true)

    private class StoredRevision(val metadata: MedicalDocument, val bytes: ByteArray)

    private class StoredDocument(
        val revisions: MutableList<StoredRevision>,
        val links: MutableSet<SourceRef> = linkedSetOf(),
    ) {
        fun latest(): MedicalDocument = revisions.last().metadata.copy(links = links.toSet())
    }

    private val mutex = Mutex()
    private val profiles = linkedMapOf<String, Profile>()
    private val histories = linkedMapOf<Pair<String, String>, MutableList<HealthHistoryEntry>>()
    private val storedDocuments = linkedMapOf<String, StoredDocument>()
    private val timelineItems = linkedMapOf<Pair<String, SourceRef>, TimelineItem>()

    init {
        if (seedDefaults) seed()
    }

    // region Profile

    override suspend fun visibleProfiles(): Result<List<Profile>> = read { actor ->
        val grants = access.listVisibleProfiles(actor, CareScope.PROFILE_CORE).getOrThrow()
        grants.map { it.profileId }
            .distinct()
            .filter { can(actor, it, CareScope.PROFILE_CORE, CareAction.READ) }
            .mapNotNull { profiles[it] }
            .sortedBy { it.profileId }
    }

    override suspend fun profile(profileId: String): Result<Profile> = read { actor ->
        requireProfileAccess(actor, profileId, CareAction.READ)
        existingProfile(profileId)
    }

    override suspend fun updateProfile(
        profileId: String,
        baseRevision: Long,
        update: ProfileUpdate,
    ): Result<Profile> = write { actor ->
        requireProfileAccess(actor, profileId, CareAction.WRITE)
        requireInput(update.displayName)
        val current = existingProfile(profileId)
        requireRevision(current.revision, baseRevision)
        current.copy(
            displayName = update.displayName,
            birthYear = update.birthYear,
            revision = current.revision + 1,
            updatedByAccountId = actor,
            updatedAtEpochMillis = clock(),
        ).also { profiles[profileId] = it }
    }

    override suspend fun healthHistory(profileId: String): Result<List<HealthHistoryEntry>> = read { actor ->
        requireProfileAccess(actor, profileId, CareAction.READ)
        histories.filterKeys { it.first == profileId }.values.map { it.last() }.sortedBy { it.draft.entryId }
    }

    override suspend fun saveHealthHistory(
        profileId: String,
        draft: HealthHistoryDraft,
        baseRevision: Long?,
    ): Result<HealthHistoryEntry> = write { actor ->
        requireProfileAccess(actor, profileId, CareAction.WRITE)
        requireInput(draft.entryId, draft.text)
        existingProfile(profileId)
        if (draft.sourceKind == RecordSourceKind.FROM_DOCUMENT) {
            val documentId = draft.sourceDocumentId ?: throw ContractError.Conflict(message = "Missing source document")
            if (readableDocument(actor, documentId).latest().targetId != profileId) {
                throw ContractError.Conflict(message = "Source document belongs to another target")
            }
        }

        val key = profileId to draft.entryId
        val current = histories[key]?.last()
        // A retried request must not create a duplicate revision.
        if (current != null && current.draft == draft && baseRevision == current.revision.minus(1).takeIf { it > 0 }) {
            return@write current
        }
        if (current?.revision != baseRevision) throw ContractError.Conflict(serverRevision = current?.revision)
        HealthHistoryEntry(profileId, draft, (current?.revision ?: 0) + 1, actor, clock())
            .also { histories.getOrPut(key) { mutableListOf() }.add(it) }
    }

    override suspend fun healthHistoryRevisions(
        profileId: String,
        entryId: String,
    ): Result<List<HealthHistoryEntry>> = read { actor ->
        requireProfileAccess(actor, profileId, CareAction.READ)
        histories[profileId to entryId]?.toList() ?: throw ContractError.NotFound()
    }

    // endregion
    // region Document

    override suspend fun addDocument(
        request: NewDocument,
        content: DocumentContentSource,
    ): Result<MedicalDocument> = write { actor ->
        requireInput(request.documentId, request.targetId, request.title, request.mimeType)
        require(actor, request.targetId, request.scope, CareAction.WRITE)
        if (request.scope !in request.type.allowedScopes) {
            throw ContractError.Conflict(message = "${request.type} cannot be stored under ${request.scope}")
        }
        val bytes = readBytes(content)
        val checksum = sha256(bytes)

        val existing = storedDocuments[request.documentId]
        if (existing != null) {
            val first = existing.revisions.first().metadata
            require(actor, first.targetId, first.scope, CareAction.WRITE)
            val sameRequest = first.toRequest() == request && first.checksumSha256 == checksum
            if (!sameRequest) throw ContractError.Conflict(serverRevision = existing.latest().revision)
            return@write existing.latest()
        }

        val metadata = MedicalDocument(
            documentId = request.documentId,
            targetId = request.targetId,
            scope = request.scope,
            type = request.type,
            title = request.title,
            mimeType = request.mimeType,
            sizeBytes = bytes.size.toLong(),
            checksumSha256 = checksum,
            status = DocumentStatus.AVAILABLE,
            revision = 1,
            recordedByAccountId = actor,
            recordedAtEpochMillis = clock(),
        )
        StoredDocument(mutableListOf(StoredRevision(metadata, bytes)))
            .also { storedDocuments[request.documentId] = it }
            .latest()
    }

    override suspend fun replaceContent(
        documentId: String,
        baseRevision: Long,
        mimeType: String,
        content: DocumentContentSource,
    ): Result<MedicalDocument> = write { actor ->
        val stored = writableDocument(actor, documentId)
        requireInput(mimeType)
        val bytes = readBytes(content)
        val checksum = sha256(bytes)
        val current = stored.latest()
        // A retried request must not create a duplicate revision.
        if (current.revision == baseRevision + 1 && current.checksumSha256 == checksum && current.mimeType == mimeType) {
            return@write current
        }
        requireRevision(current.revision, baseRevision)
        val next = stored.revisions.last().metadata.copy(
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            checksumSha256 = checksum,
            revision = current.revision + 1,
            recordedByAccountId = actor,
            recordedAtEpochMillis = clock(),
        )
        stored.revisions.add(StoredRevision(next, bytes))
        stored.latest()
    }

    override suspend fun document(documentId: String): Result<MedicalDocument> = read { actor ->
        readableDocument(actor, documentId).latest()
    }

    override suspend fun documents(query: DocumentQuery): Result<List<MedicalDocument>> = read { actor ->
        requireInput(query.targetId)
        val readable = readableScopes(actor, query.targetId)
        storedDocuments.values
            .map { it.latest() }
            .filter { it.targetId == query.targetId && it.scope in readable }
            .filter { query.types.isEmpty() || it.type in query.types }
            .filter { query.linkedTo == null || query.linkedTo in it.links }
            .sortedWith(compareByDescending<MedicalDocument> { it.recordedAtEpochMillis }.thenBy { it.documentId })
    }

    override suspend fun revisions(documentId: String): Result<List<MedicalDocument>> = read { actor ->
        val stored = readableDocument(actor, documentId)
        stored.revisions.map { it.metadata.copy(links = stored.links.toSet()) }
    }

    override suspend fun openContent(documentId: String, revision: Long?): Result<InputStream> = read { actor ->
        val stored = readableDocument(actor, documentId)
        val match = if (revision == null) {
            stored.revisions.last()
        } else {
            stored.revisions.firstOrNull { it.metadata.revision == revision } ?: throw ContractError.NotFound()
        }
        ByteArrayInputStream(match.bytes.copyOf())
    }

    override suspend fun link(documentId: String, source: SourceRef): Result<MedicalDocument> = write { actor ->
        val stored = writableDocument(actor, documentId)
        requireInput(source.sourceId)
        stored.links.add(source)
        stored.latest()
    }

    override suspend fun unlink(documentId: String, source: SourceRef): Result<MedicalDocument> = write { actor ->
        val stored = writableDocument(actor, documentId)
        stored.links.remove(source)
        stored.latest()
    }

    // endregion
    // region Timeline

    override suspend fun publish(event: TimelineEvent): Result<TimelineItem> = write { actor ->
        requireInput(event.targetId, event.source.sourceId)
        requireTimelineWrite(actor, event.targetId, event.scope, event.source.sourceType)
        if (event.scope !in event.source.sourceType.allowedScopes) {
            throw ContractError.Conflict(message = "${event.source.sourceType} cannot use ${event.scope}")
        }
        if (event.source.sourceType == SourceType.DOCUMENT) {
            val document = readableDocument(actor, event.source.sourceId).latest()
            if (document.targetId != event.targetId || document.scope != event.scope) {
                throw ContractError.Conflict(message = "Timeline item does not match its document")
            }
        }

        val key = event.targetId to event.source
        val current = timelineItems[key]
        if (current != null) {
            // Relabelling an item needs write access to the scope it currently has.
            requireTimelineWrite(actor, event.targetId, current.event.scope, event.source.sourceType)
            if (current.event == event) return@write current
            if (event.sourceRevision <= current.event.sourceRevision) {
                throw ContractError.Conflict(serverRevision = current.event.sourceRevision)
            }
        }
        TimelineItem(
            itemId = "tl:${event.targetId}:${event.source.sourceType}:${event.source.sourceId}",
            event = event,
            publishedByAccountId = actor,
        ).also { timelineItems[key] = it }
    }

    override suspend fun withdraw(targetId: String, source: SourceRef): Result<Unit> = write { actor ->
        requireInput(targetId, source.sourceId)
        val key = targetId to source
        val current = timelineItems[key]
        if (current == null) {
            requireAnyGrant(actor, targetId)
        } else {
            requireTimelineWrite(actor, targetId, current.event.scope, source.sourceType)
            timelineItems.remove(key)
        }
        Unit
    }

    override suspend fun timeline(query: TimelineQuery): Result<TimelinePage> = read { actor ->
        requireInput(query.targetId)
        if (query.limit <= 0) throw ContractError.Conflict(message = "limit must be positive")
        val readable = readableScopes(actor, query.targetId)
        val after = query.after
        val matches = timelineItems.values
            .filter { it.event.targetId == query.targetId && it.event.scope in readable }
            .filter { query.sourceTypes.isEmpty() || it.event.source.sourceType in query.sourceTypes }
            .filter { item ->
                val time = item.event.timestampUtcEpochMillis
                (query.fromInclusiveEpochMillis == null || time >= query.fromInclusiveEpochMillis) &&
                    (query.untilExclusiveEpochMillis == null || time < query.untilExclusiveEpochMillis) &&
                    (after == null || time < after.timestampUtcEpochMillis ||
                        (time == after.timestampUtcEpochMillis && item.itemId > after.itemId))
            }
            .sortedWith(
                compareByDescending<TimelineItem> { it.event.timestampUtcEpochMillis }.thenBy { it.itemId },
            )
        val page = matches.take(query.limit)
        val next = page.lastOrNull()
            ?.takeIf { matches.size > page.size }
            ?.let { TimelineCursor(it.event.timestampUtcEpochMillis, it.itemId) }
        TimelinePage(page, next)
    }

    // endregion
    // region Guards

    private fun actorId(): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        return session.uid
    }

    private suspend fun <T> write(block: suspend (String) -> T): Result<T> =
        try {
            Result.success(mutex.withLock { block(actorId()) })
        } catch (e: ContractError) {
            Result.failure(e)
        }

    /** Like [write], but drops the result if the account changed while it was being built. */
    private suspend fun <T> read(block: suspend (String) -> T): Result<T> = write { actor ->
        block(actor).also { if (actorId() != actor) throw ContractError.Forbidden("Session changed") }
    }

    private suspend fun require(actor: String, targetId: String, scope: CareScope, action: CareAction) {
        access.checkAccess(actor, targetId, scope, action).getOrThrow()
    }

    private suspend fun can(actor: String, targetId: String, scope: CareScope, action: CareAction): Boolean =
        access.checkAccess(actor, targetId, scope, action).isSuccess

    private suspend fun requireProfileAccess(actor: String, profileId: String, action: CareAction) {
        requireInput(profileId)
        require(actor, profileId, CareScope.PROFILE_CORE, action)
    }

    /** Tells "no access to this target" apart from "nothing readable here". */
    private suspend fun requireAnyGrant(actor: String, targetId: String) {
        val grants = access.listVisibleProfiles(actor).getOrThrow()
        if (grants.none { it.profileId == targetId }) {
            require(actor, targetId, CareScope.PROFILE_CORE, CareAction.READ)
        }
    }

    private suspend fun readableScopes(actor: String, targetId: String): Set<CareScope> {
        requireAnyGrant(actor, targetId)
        return CareScope.entries.filter { can(actor, targetId, it, CareAction.READ) }.toSet()
    }

    /** Intake confirmers may add intake events without general medication write access. */
    private suspend fun requireTimelineWrite(actor: String, targetId: String, scope: CareScope, type: SourceType) {
        if (type == SourceType.MEDICATION_INTAKE && scope == CareScope.MEDICATION &&
            can(actor, targetId, scope, CareAction.CONFIRM_INTAKE)
        ) {
            return
        }
        require(actor, targetId, scope, CareAction.WRITE)
    }

    private suspend fun readableDocument(actor: String, documentId: String): StoredDocument =
        authorizedDocument(actor, documentId, CareAction.READ)

    private suspend fun writableDocument(actor: String, documentId: String): StoredDocument =
        authorizedDocument(actor, documentId, CareAction.WRITE)

    private suspend fun authorizedDocument(actor: String, documentId: String, action: CareAction): StoredDocument {
        requireInput(documentId)
        // Same error for unknown IDs so callers cannot probe which documents exist.
        val stored = storedDocuments[documentId] ?: throw ContractError.Forbidden()
        val metadata = stored.latest()
        require(actor, metadata.targetId, metadata.scope, action)
        return stored
    }

    private fun existingProfile(profileId: String): Profile = profiles[profileId] ?: throw ContractError.NotFound()

    private fun requireInput(vararg values: String) {
        if (values.any { it.isBlank() }) throw ContractError.Conflict(message = "Blank input")
    }

    private fun requireRevision(current: Long, base: Long) {
        if (current != base) throw ContractError.Conflict(serverRevision = current)
    }

    private fun readBytes(content: DocumentContentSource): ByteArray {
        val bytes = try {
            content.open().use { it.readBytes() }
        } catch (e: IOException) {
            throw ContractError.Retryable("Cannot read document content")
        }
        if (bytes.isEmpty()) throw ContractError.Conflict(message = "Empty content")
        return bytes
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun MedicalDocument.toRequest() = NewDocument(documentId, targetId, scope, type, title, mimeType)

    // endregion

    private fun seed() {
        val now = clock()
        profiles[DEMO_PROFILE_ID] = Profile(
            profileId = DEMO_PROFILE_ID,
            householdId = "household-demo-001",
            displayName = "Hồ sơ demo",
            birthYear = 1990,
            revision = 1,
            updatedByAccountId = DEMO_OWNER_ID,
            updatedAtEpochMillis = now,
        )
        val allergy = HealthHistoryDraft(
            entryId = "history-demo-001",
            kind = HealthHistoryKind.ALLERGY,
            text = "Penicillin (dữ liệu mẫu)",
            sourceKind = RecordSourceKind.USER_DECLARED,
        )
        histories[DEMO_PROFILE_ID to allergy.entryId] =
            mutableListOf(HealthHistoryEntry(DEMO_PROFILE_ID, allergy, 1, DEMO_OWNER_ID, now))

        val bytes = "Glueck demo prescription".toByteArray()
        val document = MedicalDocument(
            documentId = DEMO_DOCUMENT_ID,
            targetId = DEMO_PROFILE_ID,
            scope = CareScope.MEDICATION,
            type = DocumentType.PRESCRIPTION,
            title = "Đơn thuốc mẫu",
            mimeType = "text/plain",
            sizeBytes = bytes.size.toLong(),
            checksumSha256 = sha256(bytes),
            status = DocumentStatus.AVAILABLE,
            revision = 1,
            recordedByAccountId = DEMO_OWNER_ID,
            recordedAtEpochMillis = now,
        )
        storedDocuments[DEMO_DOCUMENT_ID] = StoredDocument(mutableListOf(StoredRevision(document, bytes)))

        val source = SourceRef(SourceType.DOCUMENT, DEMO_DOCUMENT_ID)
        timelineItems[DEMO_PROFILE_ID to source] = TimelineItem(
            itemId = "tl:$DEMO_PROFILE_ID:${source.sourceType}:${source.sourceId}",
            event = TimelineEvent(DEMO_PROFILE_ID, CareScope.MEDICATION, source, 1, now, "Lưu đơn thuốc mẫu"),
            publishedByAccountId = DEMO_OWNER_ID,
        )
    }

    companion object {
        const val DEMO_PROFILE_ID = "profile-self-001"
        const val DEMO_DOCUMENT_ID = "doc-demo-001"
        private const val DEMO_OWNER_ID = "fake-owner-001"
    }
}
