package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ChannelAccessChecker
import com.glueck.app.core.contracts.ChannelItemRef
import com.glueck.app.features.g4_care_coordination.data.GrantTargetType
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentRevisionRef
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
import com.glueck.app.features.g1_profile_comms.di.G1IoDispatcher
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.StorageReference
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * C01 profile and document store for EMULATOR / FIREBASE (#55). Same contract as
 * [FakeProfileDocumentStore]: the actor is the T01 session, permission comes from C02
 * [AccessChecker] on the document's own scope, and nothing but [openContent] hands out bytes.
 *
 * Two layers decide every call. This class checks C02 (scope, action, engagement) and the session;
 * Firestore and Storage Rules check the same grant again on the server with the caller's token, so a
 * revoked or signed-out caller is refused even if a client check raced.
 *
 * All seven C01 scopes are stored (#130). `HOUSEHOLD_INVENTORY` and `SHARED_ASSETS` belong to a
 * household and are checked against its C02 grant; `CARE_CHAT` belongs to a channel and is checked
 * per item by [ChannelAccessChecker], never by a profile grant.
 */
@Singleton
class FirestoreProfileDocumentRepository @Inject constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val channels: ChannelAccessChecker,
    private val remote: ProfileDocumentRemote,
    private val serverTime: ServerTimeProvider,
    private val cleanupRegistry: SessionCleanupRegistry,
    @G1IoDispatcher private val io: CoroutineDispatcher,
) : ProfileRepository, DocumentRepository {

    /** Bumped on sign-out and account switch, so a write started earlier is dropped, even for the same uid. */
    private val sessionGeneration = AtomicLong()

    /** Parent of the work of the current session; sign-out and account switch cancel it. */
    @Volatile
    private var sessionJob = Job()

    /** How long sign-out waits for sent writes; a test lowers it. */
    @Volatile
    internal var drainTimeoutMs = DRAIN_TIMEOUT_MS

    /** Remote writes that have been sent and not yet answered; sign-out waits for them to finish. */
    private val inFlightWrites = MutableStateFlow(0)

    init {
        cleanupRegistry.register(CLEANUP_NAME) {
            sessionGeneration.incrementAndGet()
            val ended = sessionJob
            sessionJob = Job()
            ended.cancel(CancellationException("Session ended"))
            // T01 closes the Firebase session only after this returns, so a commit that has already
            // left is acknowledged first and none can start afterwards (see [committing]).
            val drained = withTimeoutOrNull(drainTimeoutMs) { inFlightWrites.first { it == 0 } }
            // Not acknowledged in time (e.g. offline): the commit may still reach the server. Say so in
            // the cleanup report instead of claiming a clean close; T01 still closes the session.
            checkNotNull(drained) { "$inFlightWrites write(s) not acknowledged after $drainTimeoutMs ms" }
        }
    }

    // region Profile

    override suspend fun ensurePrimaryProfile(displayName: String): Result<Profile> = guarded { actor, generation ->
        requireInput(displayName)
        committing {
            remote.ensurePrimaryProfile(actor, displayName.trim()) { ensureSession(actor, generation) }
        }
    }

    override suspend fun visibleProfiles(): Result<List<Profile>> = guarded { actor, _ ->
        access.listVisibleProfiles(actor, CareScope.PROFILE_CORE).getOrThrow()
            .map { it.profileId }
            .distinct()
            .filter { can(actor, it, CareScope.PROFILE_CORE, CareAction.READ) }
            .mapNotNull { id ->
                try {
                    remote.readProfile(id)
                } catch (_: ContractError.Forbidden) {
                    null
                }
            }
            .sortedBy { it.profileId }
    }

    override suspend fun profile(profileId: String): Result<Profile> = guarded { actor, _ ->
        requireProfileAccess(actor, profileId, CareAction.READ)
        remote.readProfile(profileId) ?: throw ContractError.NotFound()
    }

    override suspend fun updateProfile(
        profileId: String,
        baseRevision: Long,
        update: ProfileUpdate,
    ): Result<Profile> = guarded { actor, generation ->
        requireProfileAccess(actor, profileId, CareAction.WRITE)
        requireInput(update.displayName)
        ensureSession(actor, generation)
        committing { remote.updateProfile(profileId) { current ->
            ensureSession(actor, generation)
            requireRevision(current.revision, baseRevision)
            current.copy(
                displayName = update.displayName,
                birthYear = update.birthYear,
                revision = current.revision + 1,
                updatedByAccountId = actor,
            )
        }
        }
    }

    override suspend fun healthHistory(profileId: String): Result<List<HealthHistoryEntry>> = guarded { actor, _ ->
        requireProfileAccess(actor, profileId, CareAction.READ)
        remote.readHealth(profileId).mapNotNull { it.lastOrNull() }.sortedBy { it.draft.entryId }
    }

    override suspend fun saveHealthHistory(
        profileId: String,
        draft: HealthHistoryDraft,
        baseRevision: Long?,
    ): Result<HealthHistoryEntry> = guarded { actor, generation ->
        requireProfileAccess(actor, profileId, CareAction.WRITE)
        requireInput(draft.entryId, draft.text)
        remote.readProfile(profileId) ?: throw ContractError.NotFound()
        val evidence = draft.sourceDocument
        if ((draft.sourceKind == RecordSourceKind.FROM_DOCUMENT) != (evidence != null)) {
            throw ContractError.Conflict(message = "Source document does not match source kind")
        }
        if (evidence != null) {
            val stored = authorizedDocument(actor, evidence.documentId, CareAction.READ)
            if (stored.first.targetId != profileId) {
                throw ContractError.Conflict(message = "Source document belongs to another target")
            }
            if (stored.revision(evidence.revision) == null) throw ContractError.NotFound()
        }
        val now = serverNow(actor)
        ensureSession(actor, generation)
        committing { remote.updateHealthEntry(profileId, draft.entryId) { revisions ->
            ensureSession(actor, generation)
            val current = revisions?.lastOrNull()
            // A retried request must not create a duplicate revision.
            if (current != null && current.draft == draft &&
                baseRevision == current.revision.minus(1).takeIf { it > 0 }
            ) {
                return@updateHealthEntry revisions
            }
            if (current?.revision != baseRevision) throw ContractError.Conflict(serverRevision = current?.revision)
            revisions.orEmpty() + HealthHistoryEntry(profileId, draft, (current?.revision ?: 0) + 1, actor, now)
        } }.last()
    }

    override suspend fun healthHistoryRevisions(
        profileId: String,
        entryId: String,
    ): Result<List<HealthHistoryEntry>> = guarded { actor, _ ->
        requireProfileAccess(actor, profileId, CareAction.READ)
        remote.readHealthEntry(profileId, entryId) ?: throw ContractError.NotFound()
    }

    // endregion
    // region Document

    override suspend fun addDocument(
        request: NewDocument,
        content: DocumentContentSource,
    ): Result<MedicalDocument> = guarded { actor, generation ->
        requireInput(request.documentId, request.targetId, request.title, request.mimeType)
        if (!DOCUMENT_ID.matches(request.documentId)) throw ContractError.Conflict(message = "Invalid document ID")
        if (request.scope !in request.type.allowedScopes) {
            throw ContractError.Conflict(message = "${request.type} cannot be stored under ${request.scope}")
        }
        requireAllowedMime(request.mimeType, request.scope)
        require(actor, request.targetId, request.scope, CareAction.WRITE, request.engagementId)

        val bytes = readBytes(content, maxBytesFor(request.scope, request.mimeType))
        val checksum = sha256(bytes)
        val now = serverNow(actor)
        ensureSession(actor, generation)

        val existing = existingDocument(request.documentId)
        if (existing != null) {
            val first = existing.first
            require(actor, first.targetId, first.scope, CareAction.WRITE, first.engagementId, existing.channelItem())
            return@guarded resumeOrReturn(actor, generation, existing, first.toRequest() == request, checksum, bytes)
        }

        val owner = ownerOf(actor, request.targetId, request.scope)
        val created = StoredDocument(
            ownerAccountId = owner,
            revisions = listOf(
                MedicalDocument(
                    documentId = request.documentId,
                    targetId = request.targetId,
                    scope = request.scope,
                    type = request.type,
                    title = request.title,
                    mimeType = request.mimeType,
                    sizeBytes = bytes.size.toLong(),
                    checksumSha256 = checksum,
                    status = DocumentStatus.UPLOADING,
                    revision = 1,
                    recordedByAccountId = actor,
                    recordedAtEpochMillis = now,
                    engagementId = request.engagementId,
                ),
            ),
        )
        ensureSession(actor, generation)
        try {
            committing { remote.createDocument(created) { ensureSession(actor, generation) } }
        } catch (_: ContractError.Conflict) {
            // Lost a race with a retry of the same request: judge it like any other existing document.
            val raced = existingDocument(request.documentId) ?: throw ContractError.Forbidden()
            return@guarded resumeOrReturn(actor, generation, raced, raced.first.toRequest() == request, checksum, bytes)
        }
        upload(actor, generation, created.latest, bytes)
    }

    override suspend fun replaceContent(
        documentId: String,
        baseRevision: Long,
        mimeType: String,
        content: DocumentContentSource,
    ): Result<MedicalDocument> = guarded { actor, generation ->
        requireInput(mimeType)
        val existingDoc = authorizedDocument(actor, documentId, CareAction.WRITE)
        requireAllowedMime(mimeType, existingDoc.first.scope)

        val bytes = readBytes(content, maxBytesFor(existingDoc.first.scope, mimeType))
        val checksum = sha256(bytes)
        val now = serverNow(actor)
        ensureSession(actor, generation)

        val current = authorizedDocument(actor, documentId, CareAction.WRITE).latest
        // A retried request must not create a duplicate revision.
        if (current.revision == baseRevision + 1 && current.checksumSha256 == checksum && current.mimeType == mimeType) {
            return@guarded if (current.status == DocumentStatus.AVAILABLE) current else upload(actor, generation, current, bytes)
        }
        requireRevision(current.revision, baseRevision)
        if (current.status == DocumentStatus.UPLOADING) {
            // The earlier upload may still be running: wait for it, unless it was abandoned long ago.
            if (now - current.recordedAtEpochMillis < STALE_UPLOAD_MS) throw ContractError.Busy("The previous upload is still running")
            setStatus(actor, generation, current, DocumentStatus.FAILED)
        }
        ensureSession(actor, generation)
        val appended = committing { remote.updateDocument(documentId) { stored ->
            ensureSession(actor, generation)
            requireRevision(stored.latest.revision, baseRevision)
            if (stored.latest.status == DocumentStatus.UPLOADING) throw ContractError.Busy("The previous upload is still running")
            stored.copy(
                revisions = stored.revisions + stored.revisions.last().copy(
                    mimeType = mimeType,
                    sizeBytes = bytes.size.toLong(),
                    checksumSha256 = checksum,
                    status = DocumentStatus.UPLOADING,
                    revision = stored.latest.revision + 1,
                    recordedByAccountId = actor,
                    recordedAtEpochMillis = now,
                ),
            )
        } }
        upload(actor, generation, appended.latest, bytes)
    }

    override suspend fun document(documentId: String): Result<MedicalDocument> = guarded { actor, _ ->
        authorizedDocument(actor, documentId, CareAction.READ).latest
    }

    override suspend fun documents(query: DocumentQuery): Result<List<MedicalDocument>> = guarded { actor, _ ->
        requireInput(query.targetId)
        val grants = access.listVisibleProfiles(actor).getOrThrow().filter { it.profileId == query.targetId }
        if (grants.isEmpty()) {
            if (channels.canAccess(query.targetId, actor, CareAction.READ, null)) return@guarded channelDocuments(actor, query)
            require(actor, query.targetId, CareScope.PROFILE_CORE, CareAction.READ)
        }
        // The rules prove a list only when the query pins scope and engagement (see DocumentListFilter).
        val filters = grants.flatMap { grant ->
            grant.scopes.filterValues { CareAction.READ in it }.keys.filter { it in DOCUMENT_SCOPES }.flatMap { scope ->
                when {
                    grant.engagementId == null && grant.role != CareRole.EXTERNAL_HELPER ->
                        listOf(DocumentListFilter(scope, anyEngagement = true))
                    grant.engagementId == null -> listOf(DocumentListFilter(scope, false, null))
                    else -> listOf(
                        DocumentListFilter(scope, false, grant.engagementId),
                        DocumentListFilter(scope, false, null),
                    )
                }
            }
        }.toSet()
        remote.listDocuments(query.targetId, filters)
            .map { it.latest }
            .filter { can(actor, it.targetId, it.scope, CareAction.READ, it.engagementId) }
            .matching(query)
    }

    /**
     * Attachments of a channel that [actor] added. Whether someone else's attachment may be seen
     * depends on when its message was sent, which the rules can only prove one document at a time:
     * those are opened by the ID in the message ([document]), not listed.
     */
    private suspend fun channelDocuments(actor: String, query: DocumentQuery): List<MedicalDocument> =
        remote.listDocuments(query.targetId, setOf(DocumentListFilter(CareScope.CARE_CHAT, true, createdByAccountId = actor)))
            .filter { can(actor, it.first.targetId, it.first.scope, CareAction.READ, item = it.channelItem()) }
            .map { it.latest }
            .matching(query)

    private fun List<MedicalDocument>.matching(query: DocumentQuery): List<MedicalDocument> =
        filter { query.types.isEmpty() || it.type in query.types }
            .filter { query.linkedTo == null || query.linkedTo in it.links }
            .sortedWith(compareByDescending<MedicalDocument> { it.recordedAtEpochMillis }.thenBy { it.documentId })

    override suspend fun revisions(documentId: String): Result<List<MedicalDocument>> = guarded { actor, _ ->
        val stored = authorizedDocument(actor, documentId, CareAction.READ)
        stored.revisions.map { it.copy(links = stored.links) }
    }

    override suspend fun openContent(documentId: String, revision: Long?): Result<InputStream> = guarded { actor, _ ->
        val stored = authorizedDocument(actor, documentId, CareAction.READ)
        val target = if (revision == null) {
            stored.revisions.lastOrNull { it.status == DocumentStatus.AVAILABLE } ?: throw ContractError.NotFound()
        } else {
            stored.revision(revision) ?: throw ContractError.NotFound()
        }
        if (target.status != DocumentStatus.AVAILABLE) throw ContractError.Retryable("Content is not uploaded yet")
        val bytes = remote.readContent(target)
        if (sha256(bytes) != target.checksumSha256) throw ContractError.Retryable("Content failed its integrity check")
        ByteArrayInputStream(bytes)
    }

    override suspend fun link(documentId: String, source: SourceRef): Result<MedicalDocument> =
        guarded { actor, generation ->
            requireInput(documentId, source.sourceId)
            authorizedDocument(actor, documentId, CareAction.WRITE)
            ensureSession(actor, generation)
            committing { remote.updateDocument(documentId) { ensureSession(actor, generation); it.copy(links = it.links + source) } }.latest
        }

    override suspend fun unlink(documentId: String, source: SourceRef): Result<MedicalDocument> =
        guarded { actor, generation ->
            requireInput(documentId)
            authorizedDocument(actor, documentId, CareAction.WRITE)
            ensureSession(actor, generation)
            committing { remote.updateDocument(documentId) { ensureSession(actor, generation); it.copy(links = it.links - source) } }.latest
        }

    // endregion
    // region Upload

    /** Same request and content as stored: hand it back, finishing an interrupted upload first. */
    private suspend fun resumeOrReturn(
        actor: String,
        generation: Long,
        existing: StoredDocument,
        sameRequest: Boolean,
        checksum: String,
        bytes: ByteArray,
    ): MedicalDocument {
        val first = existing.first
        if (!sameRequest || first.checksumSha256 != checksum) {
            throw ContractError.Conflict(serverRevision = existing.latest.revision)
        }
        val latest = existing.latest
        // Only the first upload can be resumed from the bytes of this request.
        return if (latest.status == DocumentStatus.AVAILABLE || latest.revision != first.revision) {
            latest
        } else {
            upload(actor, generation, latest, bytes)
        }
    }

    /**
     * Stores the bytes of [document], then flips that revision to AVAILABLE. A revision's object is
     * never overwritten: one already stored (the app died before the status changed) is accepted only
     * if its SHA-256 matches, and then just the metadata is completed. A failure marks the revision
     * FAILED unless the session ended, in which case nothing more is written.
     */
    private suspend fun upload(actor: String, generation: Long, document: MedicalDocument, bytes: ByteArray): MedicalDocument {
        try {
            ensureSession(actor, generation)
            val stored = storedContent(document)
            if (stored == null) {
                committing(cancellable = true) { remote.putContent(document, bytes) }
            } else if (sha256(stored) != document.checksumSha256) {
                throw ContractError.Retryable("Stored content of revision ${document.revision} differs")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ContractError) {
            runCatching { setStatus(actor, generation, document, DocumentStatus.FAILED) }
            throw e
        }
        return setStatus(actor, generation, document, DocumentStatus.AVAILABLE)
    }

    /** The bytes already stored for [document], or null if there are none (or none this caller may see). */
    private suspend fun storedContent(document: MedicalDocument): ByteArray? =
        try {
            remote.readContent(document)
        } catch (_: ContractError.NotFound) {
            null
        } catch (_: ContractError.Forbidden) {
            null
        }

    private suspend fun setStatus(
        actor: String,
        generation: Long,
        document: MedicalDocument,
        status: DocumentStatus,
    ): MedicalDocument {
        ensureSession(actor, generation)
        return committing {
            remote.updateDocument(document.documentId) { stored ->
                ensureSession(actor, generation)
                stored.copy(
                    revisions = stored.revisions.map { if (it.revision == document.revision) it.copy(status = status) else it },
                )
            }
        }.latest
    }

    // endregion
    // region Guards

    /**
     * Runs [block] for the signed-in actor. Ending the session cancels the work at its next
     * suspension (an in-flight Firebase call may still finish, but nothing is started afterwards, and
     * the server refuses new calls without the old token); the result is dropped if the session changed.
     */
    private suspend fun <T> guarded(block: suspend (actor: String, generation: Long) -> T): Result<T> {
        // While T01 changes the session nothing new starts, not even a read through the old UID.
        if (cleanupRegistry.isTransitioning) return Result.failure(ContractError.Forbidden("Session is changing"))
        val session = sessionJob
        val generation = sessionGeneration.get()
        return try {
            val actor = actorId()
            val value = coroutineScope {
                val work = async { block(actor, generation) }
                val registration = session.invokeOnCompletion { work.cancel(CancellationException("Session ended")) }
                try {
                    work.await()
                } finally {
                    registration.dispose()
                }
            }
            ensureSession(actor, generation)
            Result.success(value)
        } catch (e: CancellationException) {
            // The caller going away is a real cancellation; the session ending is a refusal.
            if (currentCoroutineContext().isActive && sessionGeneration.get() != generation) {
                Result.failure(ContractError.Forbidden("Session ended"))
            } else {
                throw e
            }
        } catch (e: ContractError) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(ContractError.Retryable(e.message ?: "Unexpected failure"))
        }
    }

    private fun actorId(): String {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        return session.uid
    }

    /**
     * Sends one remote write. It counts itself in before it looks at the transition flag, and T01 sets
     * the flag before it runs the cleanup that waits for the count to reach zero: so a write is either
     * seen and waited for, or refused. A Firestore commit cannot be recalled once sent, so it is not
     * cancelled; an upload ([cancellable]) is, and the call returns only when its task has stopped.
     */
    private suspend fun <T> committing(cancellable: Boolean = false, block: suspend () -> T): T {
        inFlightWrites.update { it + 1 }
        try {
            if (cleanupRegistry.isTransitioning) throw ContractError.Forbidden("Session is changing")
            return if (cancellable) block() else withContext(NonCancellable) { block() }
        } finally {
            inFlightWrites.update { it - 1 }
        }
    }

    private fun ensureSession(actor: String, generation: Long) {
        if (cleanupRegistry.isTransitioning) throw ContractError.Forbidden("Session is changing")
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid != actor || sessionGeneration.get() != generation) {
            throw ContractError.Forbidden("Session changed")
        }
    }

    private suspend fun serverNow(actor: String): Long =
        serverTime.currentServerTimeMillis(actor) ?: throw ContractError.Network("Server time unavailable")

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

    /**
     * The owner of the profile or household [targetId], read from the caller's grant on [scope] (the
     * scope fixes the grant's namespace, so a household grant never answers for a profile of the same
     * ID). A channel has no owner in C01: its attachment belongs to whoever adds it.
     */
    private suspend fun ownerOf(actor: String, targetId: String, scope: CareScope): String =
        if (scope == CareScope.CARE_CHAT) actor else access.listVisibleProfiles(actor, scope).getOrThrow().firstOrNull { it.profileId == targetId }?.ownerAccountId
            ?: throw ContractError.Forbidden()

    private suspend fun hasUnscopedGrant(
        actor: String,
        targetId: String,
        scope: CareScope,
        action: CareAction,
    ): Boolean = access.listVisibleProfiles(actor, scope).getOrThrow().any {
        it.profileId == targetId && it.engagementId == null && it.role != CareRole.EXTERNAL_HELPER &&
            action in it.scopes[scope].orEmpty()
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
    } catch (_: ContractError.Forbidden) {
        false
    } catch (_: ContractError.Expired) {
        false
    }

    private suspend fun requireProfileAccess(actor: String, profileId: String, action: CareAction) {
        requireInput(profileId)
        require(actor, profileId, CareScope.PROFILE_CORE, action)
    }

    private suspend fun authorizedDocument(actor: String, documentId: String, action: CareAction): StoredDocument {
        requireInput(documentId)
        // Same error for unknown IDs so callers cannot probe which documents exist.
        val stored = existingDocument(documentId) ?: throw ContractError.Forbidden()
        val first = stored.first
        require(actor, first.targetId, first.scope, action, first.engagementId, stored.channelItem())
        return stored
    }

    /** The server answers an unknown ID and a forbidden one the same way; both mean "not usable". */
    private suspend fun existingDocument(documentId: String): StoredDocument? =
        try {
            remote.readDocument(documentId)
        } catch (_: ContractError.Forbidden) {
            null
        }

    private fun requireAllowedMime(mimeType: String, scope: CareScope) {
        val allowed = ALLOWED_MIME.matches(mimeType) ||
            (scope == CareScope.CARE_CHAT && mimeType.lowercase() in CHAT_MEDIA_MIMES)
        if (!allowed || !remote.acceptsMime(mimeType.lowercase())) {
            throw ContractError.Conflict(message = "MIME type $mimeType is not accepted")
        }
    }

    private fun maxBytesFor(scope: CareScope, mimeType: String): Int =
        if (scope == CareScope.CARE_CHAT && mimeType.equals("video/mp4", ignoreCase = true)) {
            MAX_CHAT_VIDEO_BYTES
        } else {
            MAX_CONTENT_BYTES
        }

    private fun requireInput(vararg values: String) {
        if (values.any { it.isBlank() }) throw ContractError.Conflict(message = "Blank input")
    }

    private fun requireRevision(current: Long, base: Long) {
        if (current != base) throw ContractError.Conflict(serverRevision = current)
    }

    private suspend fun readBytes(content: DocumentContentSource, maxBytes: Int = MAX_CONTENT_BYTES): ByteArray {
        val bytes = try {
            withContext(io) { content.open().use { it.readBytes() } }
        } catch (_: IOException) {
            throw ContractError.Retryable("Cannot read document content")
        }
        if (bytes.isEmpty()) throw ContractError.Conflict(message = "Empty content")
        if (bytes.size > maxBytes) throw ContractError.Conflict(message = "Content exceeds ${maxBytes / (1024 * 1024)} MiB")
        return bytes
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun MedicalDocument.toRequest() = NewDocument(documentId, targetId, scope, type, title, mimeType, engagementId)

    // endregion

    companion object {
        const val CLEANUP_NAME = "c01-pending-writes"
        private const val MAX_CONTENT_BYTES = 10 * 1024 * 1024
        private const val MAX_CHAT_VIDEO_BYTES = 20 * 1024 * 1024

        /** An upload older than this is taken as abandoned and may be marked FAILED so a new revision can follow. */
        private const val DRAIN_TIMEOUT_MS = 15_000L
        private const val STALE_UPLOAD_MS = 10 * 60 * 1000L
        private val DOCUMENT_ID = Regex("[A-Za-z0-9_-]{1,100}")
        private val ALLOWED_MIME = Regex("image/.+|application/pdf|text/plain")
        private val CHAT_MEDIA_MIMES = setOf("video/mp4", "audio/mp4", "audio/m4a", "audio/aac")

        /** Every scope a [DocumentType] may use, except CARE_CHAT, which no C02 grant opens. */
        private val DOCUMENT_SCOPES =
            DocumentType.entries.flatMap { it.allowedScopes }.toSet() - CareScope.CARE_CHAT
    }
}

/** A document with every content revision (oldest first) and its links. Revisions carry no links. */
data class StoredDocument(
    val revisions: List<MedicalDocument>,
    val links: Set<SourceRef> = emptySet(),
    /** Owner of the profile or household (the uploader for a channel), fixed at creation; Storage Rules decide from it with a single read. */
    val ownerAccountId: String = "",
) {
    val first: MedicalDocument get() = revisions.first()

    /** Latest revision, whatever its upload state. */
    val latest: MedicalDocument get() = revisions.last().copy(links = links)

    fun revision(number: Long): MedicalDocument? = revisions.firstOrNull { it.revision == number }

    /** How C25 knows this document. */
    fun channelItem() = ChannelItemRef(SourceRef(SourceType.DOCUMENT, first.documentId), first.recordedByAccountId)
}

/**
 * One list query. The rules prove a read only when the query pins what they look at, so the
 * app asks per scope and per engagement the caller may see: [anyEngagement] for an unscoped grant,
 * otherwise exactly [engagementId] (null = the shared documents of the profile).
 */
data class DocumentListFilter(
    val scope: CareScope,
    val anyEngagement: Boolean,
    val engagementId: String? = null,
    /** Only documents this account added; the one list a channel member may ask for. */
    val createdByAccountId: String? = null,
)

/**
 * Storage behind C01 for EMULATOR / FIREBASE: Firestore metadata and Storage bytes. It stores and
 * retrieves; every permission decision belongs to [FirestoreProfileDocumentRepository].
 *
 * Errors surface as [com.glueck.app.core.contracts.ContractError]. The `update*` calls run the
 * `change` function against the stored value atomically; `change` may throw a ContractError to abort.
 */
interface ProfileDocumentRemote {
    suspend fun ensurePrimaryProfile(actor: String, displayName: String, guard: () -> Unit): Profile =
        throw ContractError.Forbidden()

    suspend fun readProfile(profileId: String): Profile?

    /** Fails with NotFound when the profile does not exist. */
    suspend fun updateProfile(profileId: String, change: (Profile) -> Profile): Profile

    /** Every entry as its full revision list, oldest first. */
    suspend fun readHealth(profileId: String): List<List<HealthHistoryEntry>>

    suspend fun readHealthEntry(profileId: String, entryId: String): List<HealthHistoryEntry>?

    /** [change] receives null for a new entry and returns the full revision list to store. */
    suspend fun updateHealthEntry(
        profileId: String,
        entryId: String,
        change: (List<HealthHistoryEntry>?) -> List<HealthHistoryEntry>,
    ): List<HealthHistoryEntry>

    /** Null for an unknown ID; rejected as Forbidden when the caller may not read it. */
    suspend fun readDocument(documentId: String): StoredDocument?

    /** Documents of [targetId] whose scope is in [scopes]. */
    suspend fun listDocuments(targetId: String, filters: Set<DocumentListFilter>): List<StoredDocument>

    /** Fails with Conflict when [document] already exists. [guard] runs right before the commit and may throw to abort it. */
    suspend fun createDocument(document: StoredDocument, guard: () -> Unit)

    /** Fails with Forbidden when the document is unknown or not writable. */
    suspend fun updateDocument(documentId: String, change: (StoredDocument) -> StoredDocument): StoredDocument

    /** False when the byte store refuses [mimeType], so nothing is recorded for a file it cannot take. */
    fun acceptsMime(mimeType: String): Boolean = true

    /** Cancelling the caller cancels the upload itself. */
    suspend fun putContent(document: MedicalDocument, bytes: ByteArray)

    suspend fun readContent(document: MedicalDocument): ByteArray
}

/**
 * [ProfileDocumentRemote] on Cloud Firestore and Cloud Storage (emulator or project).
 *
 * Layout, matching `firebase/firestore.rules` and `firebase/storage.rules`:
 * - `profiles/{id}`: declared profile (owned by C02's `ownerAccountId`).
 * - `profiles/{id}/health_history/{entryId}`: all revisions of one entry in `revisions`.
 * - `profiles/{id}/documents/{documentId}`: metadata and every content revision in `revisions`.
 * - `households/{id}/documents/{documentId}` and `care_chat_channels/{id}/documents/{documentId}`:
 *   the same for household and channel documents (#130).
 * - `document_index/{documentId}`: target and scope, so a document is found by ID alone.
 * - Storage `profiles/{id}/document_files/{documentId}@{revision}`: the bytes, read through the
 *   SDK with the signed-in user's token. No download URL is ever requested.
 *
 * Reads use [Source.SERVER]: a cached copy must never outlive a revoked grant.
 */
@Singleton
class FirebaseProfileDocumentRemote @Inject constructor(
    private val clients: G4FirebaseClients,
) : ProfileDocumentRemote {
    private val firestore get() = clients.firestore
    private val storage get() = clients.storage

    override suspend fun ensurePrimaryProfile(actor: String, displayName: String, guard: () -> Unit): Profile = call {
        val owned = firestore.collection("profiles").whereEqualTo("ownerAccountId", actor)
            .get(Source.SERVER).await().documents
        val existing = owned.firstOrNull { it.id == actor } ?: owned.minByOrNull { it.id }
        guard()
        val ref = profileRef(existing?.id ?: actor)
        if (existing == null) {
            firestore.runTransaction { tx ->
                guard()
                if (!tx.get(ref).exists()) {
                    tx.set(ref, mapOf(
                        "ownerAccountId" to actor,
                        "displayName" to displayName,
                        "revision" to 1L,
                        "updatedByAccountId" to actor,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ))
                }
            }.await()
        }
        val grantId = GrantTargetType.buildGrantDocId(GrantTargetType.PROFILE, ref.id, actor)
        val grant = firestore.collection("profile_grants").document(grantId)
        // Profile creation must be acknowledged before Rules permit the owner to create a grant.
        // If the second write fails, the next attempt finds the same profile and resumes here.
        firestore.runTransaction { tx ->
            guard()
            if (!tx.get(grant).exists()) {
                tx.set(grant, mapOf(
                    "targetType" to GrantTargetType.PROFILE.name,
                    "profileId" to ref.id,
                    "ownerAccountId" to actor,
                    "granteeAccountId" to actor,
                    "role" to CareRole.OWNER.name,
                    "purpose" to "Primary profile",
                    "status" to "ACTIVE",
                    "scopes" to CareScope.entries
                        .filter { GrantTargetType.forScope(it) == GrantTargetType.PROFILE }
                        .associate { it.name to CareAction.entries.map(CareAction::name) },
                    "revision" to 1L,
                    "effectiveFrom" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ))
            }
        }.await()
        guard()
        ref.get(Source.SERVER).await().toProfile()
    }

    override suspend fun readProfile(profileId: String): Profile? = call {
        val snapshot = profileRef(profileId).get(Source.SERVER).await()
        if (snapshot.exists()) snapshot.toProfile() else null
    }

    override suspend fun updateProfile(profileId: String, change: (Profile) -> Profile): Profile = call {
        val ref = profileRef(profileId)
        firestore.runTransaction { tx ->
            val snapshot = tx.get(ref)
            if (!snapshot.exists()) throw ContractError.NotFound()
            val next = change(snapshot.toProfile())
            tx.update(
                ref,
                mapOf(
                    "displayName" to next.displayName,
                    "birthYear" to next.birthYear,
                    "revision" to next.revision,
                    "updatedByAccountId" to next.updatedByAccountId,
                    // The rules require the server time on every profile write.
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }.await()
        ref.get(Source.SERVER).await().toProfile()
    }

    override suspend fun readHealth(profileId: String): List<List<HealthHistoryEntry>> = call {
        firestore.collection("profiles").document(profileId).collection(HEALTH).get(Source.SERVER).await()
            .documents.mapNotNull { it.toHealthRevisions() }
    }

    override suspend fun readHealthEntry(profileId: String, entryId: String): List<HealthHistoryEntry>? = call {
        val snapshot = healthRef(profileId, entryId).get(Source.SERVER).await()
        if (snapshot.exists()) snapshot.toHealthRevisions() else null
    }

    override suspend fun updateHealthEntry(
        profileId: String,
        entryId: String,
        change: (List<HealthHistoryEntry>?) -> List<HealthHistoryEntry>,
    ): List<HealthHistoryEntry> = call {
        val ref = healthRef(profileId, entryId)
        firestore.runTransaction { tx ->
            val snapshot = tx.get(ref)
            val current = if (snapshot.exists()) snapshot.toHealthRevisions() else null
            val next = change(current)
            // An identical retry stores nothing; the rules accept only an append of one revision.
            if (next != current) {
                tx.set(
                    ref,
                    mapOf(
                        "profileId" to profileId,
                        "entryId" to entryId,
                        "revisions" to next.map { it.toMap() },
                    ),
                )
            }
            next
        }.await()
    }

    override suspend fun readDocument(documentId: String): StoredDocument? = call {
        val index = firestore.collection(INDEX).document(documentId).get(Source.SERVER).await()
        val snapshot = (index.indexedDocument() ?: return@call null).get(Source.SERVER).await()
        if (snapshot.exists()) snapshot.toStoredDocument() else null
    }

    override suspend fun listDocuments(targetId: String, filters: Set<DocumentListFilter>): List<StoredDocument> = call {
        filters.flatMap { filter ->
            val base = documentsOf(filter.scope, targetId).whereEqualTo("scope", filter.scope.name)
                .let { if (filter.createdByAccountId == null) it else it.whereEqualTo("createdByAccountId", filter.createdByAccountId) }
            val query = if (filter.anyEngagement) base else base.whereEqualTo("engagementId", filter.engagementId)
            query.get(Source.SERVER).await().documents.mapNotNull { it.toStoredDocument() }
        }.distinctBy { it.first.documentId }
    }

    override suspend fun createDocument(document: StoredDocument, guard: () -> Unit) = call {
        val first = document.first
        val ref = documentsOf(first.scope, first.targetId).document(first.documentId)
        val index = firestore.collection(INDEX).document(first.documentId)
        firestore.runTransaction { tx ->
            if (tx.get(ref).exists()) {
                throw ContractError.Conflict(message = "Document ${first.documentId} already exists")
            }
            // The last look at the session before the commit leaves this device.
            guard()
            tx.set(ref, document.toMap())
            tx.set(
                index,
                mapOf(
                    "targetId" to first.targetId,
                    "scope" to first.scope.name,
                    "engagementId" to first.engagementId,
                    "createdByAccountId" to first.recordedByAccountId,
                ),
            )
        }.await()
        Unit
    }

    override suspend fun updateDocument(
        documentId: String,
        change: (StoredDocument) -> StoredDocument,
    ): StoredDocument = call {
        val index = firestore.collection(INDEX).document(documentId).get(Source.SERVER).await()
        val ref = index.indexedDocument() ?: throw ContractError.Forbidden()
        firestore.runTransaction { tx ->
            val snapshot = tx.get(ref)
            val current = snapshot.toStoredDocument() ?: throw ContractError.Forbidden()
            val next = change(current)
            if (next != current) tx.set(ref, next.toMap())
            next
        }.await()
    }

    override suspend fun putContent(document: MedicalDocument, bytes: ByteArray) = call {
        val metadata = StorageMetadata.Builder().setContentType(document.mimeType).build()
        val task = blobRef(document).putBytes(bytes, metadata)
        try {
            task.await()
        } catch (e: CancellationException) {
            // Awaiting alone would only stop waiting: stop the upload itself.
            task.cancel()
            withContext(NonCancellable) { runCatching { task.await() } }
            throw e
        }
        Unit
    }

    override suspend fun readContent(document: MedicalDocument): ByteArray = call {
        val maxBytes = if (document.scope == CareScope.CARE_CHAT && document.mimeType.equals("video/mp4", ignoreCase = true)) {
            MAX_CHAT_VIDEO_BYTES
        } else {
            MAX_CONTENT_BYTES
        }
        blobRef(document).getBytes(maxBytes).await()
    }

    // region Mapping

    private fun profileRef(profileId: String) = firestore.collection("profiles").document(profileId)

    private fun healthRef(profileId: String, entryId: String) = profileRef(profileId).collection(HEALTH).document(entryId)

    private fun documentsOf(scope: CareScope, targetId: String): CollectionReference =
        firestore.collection(targetCollection(scope)).document(targetId).collection(DOCUMENTS)

    /** Where the document of this index entry lives; null when the entry is missing or malformed. */
    private fun DocumentSnapshot.indexedDocument(): DocumentReference? {
        val targetId = getString("targetId") ?: return null
        val scope = CareScope.entries.firstOrNull { it.name == getString("scope") } ?: return null
        return documentsOf(scope, targetId).document(id)
    }

    private fun targetCollection(scope: CareScope): String = when {
        scope == CareScope.CARE_CHAT -> "care_chat_channels"
        GrantTargetType.forScope(scope) == GrantTargetType.HOUSEHOLD -> "households"
        else -> "profiles"
    }

    private fun blobRef(document: MedicalDocument): StorageReference =
        storage.reference.child("${targetCollection(document.scope)}/${document.targetId}/$FILES/${document.documentId}@${document.revision}")

    private fun DocumentSnapshot.toProfile() = Profile(
        profileId = id,
        householdId = getString("householdId"),
        displayName = getString("displayName").orEmpty(),
        birthYear = getLong("birthYear")?.toInt(),
        revision = getLong("revision") ?: 1L,
        updatedByAccountId = getString("updatedByAccountId").orEmpty(),
        updatedAtEpochMillis = getTimestamp("updatedAt")?.toDate()?.time ?: 0L,
    )

    private fun HealthHistoryEntry.toMap(): Map<String, Any?> = mapOf(
        "revision" to revision,
        "kind" to draft.kind.name,
        "text" to draft.text,
        "sourceKind" to draft.sourceKind.name,
        "sourceDocumentId" to draft.sourceDocument?.documentId,
        "sourceDocumentRevision" to draft.sourceDocument?.revision,
        "isActive" to draft.isActive,
        "recordedByAccountId" to recordedByAccountId,
        "recordedAtEpochMillis" to recordedAtEpochMillis,
    )

    private fun DocumentSnapshot.toHealthRevisions(): List<HealthHistoryEntry>? {
        val profileId = getString("profileId") ?: return null
        val entryId = getString("entryId") ?: return null
        val raw = get("revisions") as? List<*> ?: return null
        return raw.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val sourceId = map["sourceDocumentId"] as? String
            val sourceRevision = (map["sourceDocumentRevision"] as? Number)?.toLong()
            HealthHistoryEntry(
                profileId = profileId,
                draft = HealthHistoryDraft(
                    entryId = entryId,
                    kind = HealthHistoryKind.valueOf(map["kind"] as String),
                    text = map["text"] as String,
                    sourceKind = RecordSourceKind.valueOf(map["sourceKind"] as String),
                    sourceDocument = if (sourceId != null && sourceRevision != null) {
                        DocumentRevisionRef(sourceId, sourceRevision)
                    } else {
                        null
                    },
                    isActive = map["isActive"] as? Boolean ?: true,
                ),
                revision = (map["revision"] as Number).toLong(),
                recordedByAccountId = map["recordedByAccountId"] as String,
                recordedAtEpochMillis = (map["recordedAtEpochMillis"] as Number).toLong(),
            )
        }.sortedBy { it.revision }
    }

    private fun StoredDocument.toMap(): Map<String, Any?> {
        val first = first
        return mapOf(
            "documentId" to first.documentId,
            "targetId" to first.targetId,
            "scope" to first.scope.name,
            "type" to first.type.name,
            "title" to first.title,
            "engagementId" to first.engagementId,
            "createdByAccountId" to first.recordedByAccountId,
            "ownerAccountId" to ownerAccountId,
            "links" to links.map { "${it.sourceType.name}|${it.sourceId}" },
            "revisions" to revisions.map {
                mapOf(
                    "revision" to it.revision,
                    "mimeType" to it.mimeType,
                    "sizeBytes" to it.sizeBytes,
                    "checksumSha256" to it.checksumSha256,
                    "status" to it.status.name,
                    "recordedByAccountId" to it.recordedByAccountId,
                    "recordedAtEpochMillis" to it.recordedAtEpochMillis,
                )
            },
        )
    }

    private fun DocumentSnapshot.toStoredDocument(): StoredDocument? {
        val documentId = getString("documentId") ?: return null
        val targetId = getString("targetId") ?: return null
        val scope = CareScope.entries.firstOrNull { it.name == getString("scope") } ?: return null
        val type = DocumentType.entries.firstOrNull { it.name == getString("type") } ?: return null
        val title = getString("title").orEmpty()
        val engagementId = getString("engagementId")
        val raw = get("revisions") as? List<*> ?: return null
        val revisions = raw.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            MedicalDocument(
                documentId = documentId,
                targetId = targetId,
                scope = scope,
                type = type,
                title = title,
                mimeType = map["mimeType"] as String,
                sizeBytes = (map["sizeBytes"] as Number).toLong(),
                checksumSha256 = map["checksumSha256"] as String,
                status = DocumentStatus.valueOf(map["status"] as String),
                revision = (map["revision"] as Number).toLong(),
                recordedByAccountId = map["recordedByAccountId"] as String,
                recordedAtEpochMillis = (map["recordedAtEpochMillis"] as Number).toLong(),
                engagementId = engagementId,
            )
        }.sortedBy { it.revision }
        if (revisions.isEmpty()) return null
        val links = (get("links") as? List<*>).orEmpty().mapNotNull { raw ->
            val parts = (raw as? String)?.split('|', limit = 2) ?: return@mapNotNull null
            val sourceType = SourceType.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
            SourceRef(sourceType, parts.getOrElse(1) { "" })
        }.toSet()
        return StoredDocument(revisions, links, getString("ownerAccountId").orEmpty())
    }

    // endregion

    private suspend inline fun <T> call(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        throw mapError(e)
    }

    /** The transaction API may wrap what the callback threw, so look through the causes. */
    private fun mapError(error: Throwable): ContractError {
        generateSequence(error) { it.cause }.take(MAX_CAUSE_DEPTH).forEach { cause ->
            when (cause) {
                is ContractError -> return cause
                is FirebaseFirestoreException -> return cause.toContractError()
                is StorageException -> return cause.toContractError()
            }
        }
        return ContractError.Retryable(error.message ?: "Remote call failed")
    }

    private fun FirebaseFirestoreException.toContractError(): ContractError = when (code) {
        FirebaseFirestoreException.Code.UNAUTHENTICATED -> ContractError.Unauthenticated(message.orEmpty())
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> ContractError.Forbidden()
        FirebaseFirestoreException.Code.NOT_FOUND -> ContractError.NotFound()
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> ContractError.Network()
        else -> ContractError.Retryable(message.orEmpty())
    }

    private fun StorageException.toContractError(): ContractError = when (errorCode) {
        StorageException.ERROR_NOT_AUTHENTICATED -> ContractError.Unauthenticated(message.orEmpty())
        StorageException.ERROR_NOT_AUTHORIZED -> ContractError.Forbidden()
        StorageException.ERROR_OBJECT_NOT_FOUND -> ContractError.NotFound()
        StorageException.ERROR_RETRY_LIMIT_EXCEEDED,
        StorageException.ERROR_CANCELED -> ContractError.Network()
        else -> ContractError.Retryable(message.orEmpty())
    }

    private companion object {
        const val HEALTH = "health_history"
        const val DOCUMENTS = "documents"
        const val INDEX = "document_index"
        const val FILES = "document_files"
        const val MAX_CONTENT_BYTES = 10L * 1024 * 1024
        const val MAX_CHAT_VIDEO_BYTES = 20L * 1024 * 1024
        const val MAX_CAUSE_DEPTH = 6
    }
}
