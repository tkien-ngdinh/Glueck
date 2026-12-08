package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ChannelAccessChecker
import com.glueck.app.core.contracts.ChannelItemRef
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRevisionRef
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
import com.glueck.app.core.contracts.TimelineWithdrawal
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * In-memory C01 implementation for FAKE mode. Data is synthetic and lost with the process.
 * Permissions come from the injected C02 [AccessChecker] and C25 [ChannelAccessChecker];
 * the actor from the T01 session.
 */
@Singleton
class FakeProfileDocumentStore internal constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val channels: ChannelAccessChecker,
    cleanupRegistry: SessionCleanupRegistry,
    private val clock: () -> Long,
    seedDefaults: Boolean,
) : ProfileRepository, DocumentRepository, TimelineAdapter {

    @Inject
    constructor(
        auth: AuthRepository,
        access: AccessChecker,
        channels: ChannelAccessChecker,
        cleanupRegistry: SessionCleanupRegistry,
    ) : this(auth, access, channels, cleanupRegistry, { System.currentTimeMillis() }, seedDefaults = true)

    private class StoredRevision(val metadata: MedicalDocument, val bytes: ByteArray)

    private class StoredDocument(
        val revisions: MutableList<StoredRevision>,
        val links: MutableSet<SourceRef> = linkedSetOf(),
    ) {
        fun latest(): MedicalDocument = revisions.last().metadata.copy(links = links.toSet())

        /** The uploader stays the creator even if an administrator later replaces the content. */
        fun channelItem(): ChannelItemRef = revisions.first().metadata.let {
            ChannelItemRef(SourceRef(SourceType.DOCUMENT, it.documentId), it.recordedByAccountId)
        }
    }

    /** What is remembered about a withdrawn item. [createdByAccountId] is null if it never existed. */
    private data class Tombstone(val revision: Long, val createdByAccountId: String?)

    private val mutex = Mutex()
    /** Bumped on sign-out and account switch, so writes started earlier can be dropped. */
    private val sessionGeneration = AtomicLong()
    /**
     * Held while invalidating a session and while checking it plus writing content, so a sign-out
     * on another thread cannot slip between the two. Separate from [mutex], which spans suspensions.
     */
    private val sessionLock = Any()
    private val profiles = linkedMapOf<String, Profile>()
    private val histories = linkedMapOf<Pair<String, String>, MutableList<HealthHistoryEntry>>()
    private val storedDocuments = linkedMapOf<String, StoredDocument>()
    private val timelineItems = linkedMapOf<Pair<String, SourceRef>, TimelineItem>()
    private val withdrawals = linkedMapOf<Pair<String, SourceRef>, Tombstone>()

    init {
        cleanupRegistry.register("c01-pending-writes") {
            synchronized(sessionLock) { sessionGeneration.incrementAndGet() }
        }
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
        val evidence = draft.sourceDocument
        if ((draft.sourceKind == RecordSourceKind.FROM_DOCUMENT) != (evidence != null)) {
            throw ContractError.Conflict(message = "Source document does not match source kind")
        }
        if (evidence != null) {
            val stored = readableDocument(actor, evidence.documentId)
            if (stored.latest().targetId != profileId) {
                throw ContractError.Conflict(message = "Source document belongs to another target")
            }
            if (stored.revisions.none { it.metadata.revision == evidence.revision }) throw ContractError.NotFound()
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
    ): Result<MedicalDocument> = writeContent(
        content,
        authorize = { actor ->
            requireInput(request.documentId, request.targetId, request.title, request.mimeType)
            if (request.scope !in request.type.allowedScopes) {
                throw ContractError.Conflict(message = "${request.type} cannot be stored under ${request.scope}")
            }
            require(actor, request.targetId, request.scope, CareAction.WRITE, request.engagementId)
            // A retry must also be allowed on what is already stored under this ID.
            storedDocuments[request.documentId]?.let { existing ->
                val first = existing.revisions.first().metadata
                require(actor, first.targetId, first.scope, CareAction.WRITE, first.engagementId, existing.channelItem())
            }
        },
    ) { actor, bytes, checksum ->
        val existing = storedDocuments[request.documentId]
        if (existing != null) {
            val first = existing.revisions.first().metadata
            val sameRequest = first.toRequest() == request && first.checksumSha256 == checksum
            if (!sameRequest) throw ContractError.Conflict(serverRevision = existing.latest().revision)
            return@writeContent existing.latest()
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
            engagementId = request.engagementId,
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
    ): Result<MedicalDocument> = writeContent(
        content,
        authorize = { actor ->
            requireInput(mimeType)
            writableDocument(actor, documentId)
        },
    ) { actor, bytes, checksum ->
        val stored = storedDocuments.getValue(documentId)
        val current = stored.latest()
        // A retried request must not create a duplicate revision.
        if (current.revision == baseRevision + 1 && current.checksumSha256 == checksum && current.mimeType == mimeType) {
            return@writeContent current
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
        requireAnyGrant(actor, query.targetId)
        storedDocuments.values
            .filter { it.latest().targetId == query.targetId }
            .filter {
                val metadata = it.latest()
                can(actor, metadata.targetId, metadata.scope, CareAction.READ, metadata.engagementId, it.channelItem())
            }
            .map { it.latest() }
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
        requireTimelineChange(actor, event.targetId, event.scope, event.source, event.engagementId)

        val key = event.targetId to event.source
        val tombstone = withdrawals[key]
        if (tombstone != null && event.sourceRevision <= tombstone.revision) {
            throw ContractError.Conflict(serverRevision = tombstone.revision)
        }
        val current = timelineItems[key]
        if (current != null) {
            // Relabelling an item needs write access to the scope it currently has.
            val old = current.event
            requireTimelineWrite(
                actor, old.targetId, old.scope, old.source.sourceType, old.engagementId, channelItem(current),
            )
            if (current.event == event) return@write current
            if (event.sourceRevision <= current.event.sourceRevision) {
                throw ContractError.Conflict(serverRevision = current.event.sourceRevision)
            }
        } else {
            requireWithdrawnOwner(actor, event.targetId, event.scope, event.source, event.engagementId, tombstone)
        }
        TimelineItem(
            itemId = "tl:${event.targetId}:${event.source.sourceType}:${event.source.sourceId}",
            event = event,
            publishedByAccountId = actor,
            createdByAccountId = current?.createdByAccountId ?: tombstone?.createdByAccountId ?: actor,
        ).also {
            timelineItems[key] = it
            withdrawals.remove(key)
        }
    }

    override suspend fun withdraw(withdrawal: TimelineWithdrawal): Result<Unit> = write { actor ->
        val (targetId, scope, source, revision, engagementId) = withdrawal
        requireTimelineChange(actor, targetId, scope, source, engagementId)
        val key = targetId to source
        val existing = timelineItems[key]
        val tombstone = withdrawals[key]
        if (existing == null) {
            requireWithdrawnOwner(actor, targetId, scope, source, engagementId, tombstone)
        } else {
            val current = existing.event
            requireTimelineWrite(
                actor, targetId, current.scope, source.sourceType, current.engagementId, channelItem(existing),
            )
            if (current.sourceRevision > revision) {
                throw ContractError.Conflict(serverRevision = current.sourceRevision)
            }
            timelineItems.remove(key)
        }
        withdrawals[key] = Tombstone(
            revision = maxOf(tombstone?.revision ?: revision, revision),
            createdByAccountId = existing?.createdByAccountId ?: tombstone?.createdByAccountId,
        )
    }

    override suspend fun timeline(query: TimelineQuery): Result<TimelinePage> = read { actor ->
        requireInput(query.targetId)
        if (query.limit <= 0) throw ContractError.Conflict(message = "limit must be positive")
        requireAnyGrant(actor, query.targetId)
        val after = query.after
        val matches = timelineItems.values
            .filter { it.event.targetId == query.targetId }
            .filter {
                can(actor, query.targetId, it.event.scope, CareAction.READ, it.event.engagementId, channelItem(it))
            }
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

    /**
     * Reads and hashes the content outside the locks, since both can be slow, then checks
     * permission and the session again. The last session check and [commit], which does not
     * suspend, run under [sessionLock].
     */
    private suspend fun <T> writeContent(
        content: DocumentContentSource,
        authorize: suspend (String) -> Unit,
        commit: (actor: String, bytes: ByteArray, checksum: String) -> T,
    ): Result<T> {
        var generation = 0L
        val actor = write { id ->
            generation = sessionGeneration.get()
            authorize(id)
            id
        }.getOrElse { return Result.failure(it) }
        val (bytes, checksum) = try {
            withContext(Dispatchers.IO) { readBytes(content).let { it to sha256(it) } }
        } catch (e: ContractError) {
            return Result.failure(e)
        }
        return write { current ->
            requireSameActor(actor, current)
            authorize(actor)
            synchronized(sessionLock) {
                requireSameActor(actor, actorId())
                // The same account may have signed out and back in while the content was read.
                if (sessionGeneration.get() != generation) throw ContractError.Forbidden("Session ended")
                commit(actor, bytes, checksum)
            }
        }
    }

    private fun requireSameActor(expected: String, current: String) {
        if (expected != current) throw ContractError.Forbidden("Session changed")
    }

    /** Like [write], but drops the result if the account changed while it was being built. */
    private suspend fun <T> read(block: suspend (String) -> T): Result<T> = write { actor ->
        block(actor).also { requireSameActor(actor, actorId()) }
    }

    private suspend fun require(
        actor: String,
        targetId: String,
        scope: CareScope,
        action: CareAction,
        engagementId: String? = null,
        item: ChannelItemRef? = null,
    ) {
        if (scope == CareScope.CARE_CHAT) {
            if (!channels.canAccess(targetId, actor, action, item)) {
                throw ContractError.Forbidden("Channel policy denies $action")
            }
            return
        }
        if (engagementId == null) {
            access.checkAccess(actor, targetId, scope, action).getOrThrow()
            if (action != CareAction.READ && !hasUnscopedGrant(actor, targetId, scope, action)) {
                throw ContractError.Forbidden("Engagement grants must write within their engagement")
            }
            return
        }
        val scoped = access.checkAccess(actor, targetId, scope, action, engagementId)
        if (scoped.isSuccess) return
        // Only a grant tied to no engagement may stand in; one for another engagement must not.
        if (!hasUnscopedGrant(actor, targetId, scope, action)) scoped.getOrThrow()
    }

    private suspend fun hasUnscopedGrant(
        actor: String,
        targetId: String,
        scope: CareScope,
        action: CareAction,
    ): Boolean = access.listVisibleProfiles(actor, scope).getOrThrow().any {
        it.profileId == targetId && it.engagementId == null && it.role != CareRole.EXTERNAL_HELPER &&
            action in it.scopes[scope].orEmpty()
    }

    private fun channelItem(item: TimelineItem): ChannelItemRef {
        val source = item.event.source
        val document = storedDocuments[source.sourceId].takeIf { source.sourceType == SourceType.DOCUMENT }
        return document?.channelItem() ?: ChannelItemRef(source, item.createdByAccountId)
    }

    /** A withdrawn item still belongs to its creator. */
    private suspend fun requireWithdrawnOwner(
        actor: String,
        targetId: String,
        scope: CareScope,
        source: SourceRef,
        engagementId: String?,
        tombstone: Tombstone?,
    ) {
        val creator = tombstone?.createdByAccountId ?: return
        requireTimelineWrite(
            actor, targetId, scope, source.sourceType, engagementId, ChannelItemRef(source, creator),
        )
    }

    private suspend fun can(
        actor: String,
        targetId: String,
        scope: CareScope,
        action: CareAction,
        engagementId: String? = null,
        item: ChannelItemRef? = null,
    ): Boolean = try {
        require(actor, targetId, scope, action, engagementId, item)
        true
    } catch (e: ContractError) {
        false
    }

    private suspend fun requireProfileAccess(actor: String, profileId: String, action: CareAction) {
        requireInput(profileId)
        require(actor, profileId, CareScope.PROFILE_CORE, action)
    }

    /** Tells "no access to this target" apart from "nothing readable here". */
    private suspend fun requireAnyGrant(actor: String, targetId: String) {
        if (channels.canAccess(targetId, actor, CareAction.READ, null)) return
        val grants = access.listVisibleProfiles(actor).getOrThrow()
        if (grants.none { it.profileId == targetId }) {
            require(actor, targetId, CareScope.PROFILE_CORE, CareAction.READ)
        }
    }

    /** Shared checks for publishing and withdrawing. */
    private suspend fun requireTimelineChange(
        actor: String,
        targetId: String,
        scope: CareScope,
        source: SourceRef,
        engagementId: String?,
    ) {
        requireInput(targetId, source.sourceId)
        if (scope !in source.sourceType.allowedScopes) {
            throw ContractError.Conflict(message = "${source.sourceType} cannot use $scope")
        }
        requireTimelineWrite(actor, targetId, scope, source.sourceType, engagementId)
        if (source.sourceType == SourceType.DOCUMENT) {
            val document = readableDocument(actor, source.sourceId).latest()
            if (document.targetId != targetId || document.scope != scope || document.engagementId != engagementId) {
                throw ContractError.Conflict(message = "Timeline item does not match its document")
            }
        }
    }

    /** Intake confirmers may add intake events without general medication write access. */
    private suspend fun requireTimelineWrite(
        actor: String,
        targetId: String,
        scope: CareScope,
        type: SourceType,
        engagementId: String?,
        item: ChannelItemRef? = null,
    ) {
        if (type == SourceType.MEDICATION_INTAKE && scope == CareScope.MEDICATION &&
            can(actor, targetId, scope, CareAction.CONFIRM_INTAKE, engagementId)
        ) {
            return
        }
        require(actor, targetId, scope, CareAction.WRITE, engagementId, item)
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
        require(actor, metadata.targetId, metadata.scope, action, metadata.engagementId, stored.channelItem())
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

    private fun MedicalDocument.toRequest() = NewDocument(documentId, targetId, scope, type, title, mimeType, engagementId)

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
            createdByAccountId = DEMO_OWNER_ID,
        )
        seedEvidence(now)
    }

    /** A second document and a fact taken from it, so S01 and S19 have something to show. */
    private fun seedEvidence(now: Long) {
        val bytes = "Glueck demo visit note: blood pressure follow-up".toByteArray()
        val note = MedicalDocument(
            documentId = DEMO_VISIT_NOTE_ID,
            targetId = DEMO_PROFILE_ID,
            scope = CareScope.VISITS_REPORTS,
            type = DocumentType.VISIT_NOTE,
            title = "Phiếu khám định kỳ mẫu",
            mimeType = "text/plain",
            sizeBytes = bytes.size.toLong(),
            checksumSha256 = sha256(bytes),
            status = DocumentStatus.AVAILABLE,
            revision = 1,
            recordedByAccountId = DEMO_OWNER_ID,
            recordedAtEpochMillis = now - 1,
        )
        storedDocuments[DEMO_VISIT_NOTE_ID] = StoredDocument(mutableListOf(StoredRevision(note, bytes)))

        val condition = HealthHistoryDraft(
            entryId = "history-demo-002",
            kind = HealthHistoryKind.CONDITION,
            text = "Theo dõi huyết áp (dữ liệu mẫu)",
            sourceKind = RecordSourceKind.FROM_DOCUMENT,
            sourceDocument = DocumentRevisionRef(DEMO_VISIT_NOTE_ID, 1),
        )
        histories[DEMO_PROFILE_ID to condition.entryId] =
            mutableListOf(HealthHistoryEntry(DEMO_PROFILE_ID, condition, 1, DEMO_OWNER_ID, now))
    }

    companion object {
        const val DEMO_PROFILE_ID = "profile-self-001"
        const val DEMO_DOCUMENT_ID = "doc-demo-001"
        const val DEMO_VISIT_NOTE_ID = "doc-demo-002"
        private const val DEMO_OWNER_ID = "fake-owner-001"
    }
}
