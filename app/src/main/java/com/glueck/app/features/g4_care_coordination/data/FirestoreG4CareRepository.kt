package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.ContractError
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cloud Firestore implementation of [G4CareRepository] for C09 (S09 Care Tasks & Append-Only
 * Handoffs) and C10 (S10 Support Engagements with Two-Party Confirmation, Atomic Transaction
 * Shift Lock with Cross-Day & Cross-Family Overlap Prevention, and C02-Scoped Community Events).
 */
@Singleton
class FirestoreG4CareRepository @Inject constructor(
    private val clients: G4FirebaseClients,
    private val authRepository: AuthRepository,
    private val deviceRevokeClient: C22DeviceRevokeClient,
    private val closureBackendClient: C10ClosureBackendClient,
) : G4CareRepository {

    internal constructor(
        clients: G4FirebaseClients,
        authRepository: AuthRepository,
    ) : this(clients, authRepository, NoOpC22DeviceRevokeClient, NoOpC10ClosureBackendClient)

    private val firestore: FirebaseFirestore
        get() = clients.firestore

    // ========================================================================
    // S09: Care Tasks & Append-Only Handoffs (C09)
    // ========================================================================

    override fun observeTasks(profileId: String): Flow<List<CareTaskItem>> = callbackFlow {
        if (profileId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read care tasks"))
            return@callbackFlow
        }

        val registration = firestore
            .collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_CARE_TASKS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                val tasks = snapshot?.documents
                    ?.mapNotNull { it.toCareTaskItem(profileId) }
                    ?.sortedWith(compareByDescending<Pair<Long, CareTaskItem>> { it.first }.thenBy { it.second.taskId })
                    ?.map { it.second }
                    .orEmpty()
                trySend(tasks)
            }
        awaitClose { registration.remove() }
    }

    override fun observeHandoffs(profileId: String): Flow<List<CareHandoffItem>> = callbackFlow {
        if (profileId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read handoffs"))
            return@callbackFlow
        }

        val lock = Any()
        var baseHandoffs: List<Pair<Long, CareHandoffItem>> = emptyList()
        val addendumsByHandoff = linkedMapOf<String, List<HandoffAddendum>>()
        val addendumRegistrations = linkedMapOf<String, ListenerRegistration>()

        fun emitMergedLocked() {
            val merged = baseHandoffs
                .sortedByDescending { it.first }
                .map { (_, handoff) ->
                    handoff.copy(addendums = addendumsByHandoff[handoff.handoffId].orEmpty())
                }
            trySend(merged)
        }

        val handoffsRef = firestore
            .collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_HANDOFFS)

        val parentReg = handoffsRef.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(mapFirestoreError(error))
                return@addSnapshotListener
            }
            val parsed = snapshot?.documents?.mapNotNull { it.toCareHandoffItem(profileId) }.orEmpty()
            val activeIds = parsed.map { it.second.handoffId }.toSet()

            synchronized(lock) {
                baseHandoffs = parsed
                val removedIds = addendumRegistrations.keys.filter { it !in activeIds }
                for (removed in removedIds) {
                    addendumRegistrations.remove(removed)?.remove()
                    addendumsByHandoff.remove(removed)
                }
                for ((_, handoff) in parsed) {
                    val hId = handoff.handoffId
                    if (hId !in addendumRegistrations) {
                        val subReg = handoffsRef
                            .document(hId)
                            .collection(COLLECTION_ADDENDUMS)
                            .addSnapshotListener { subSnap, subErr ->
                                if (subErr != null) {
                                    close(mapFirestoreError(subErr))
                                    return@addSnapshotListener
                                }
                                val list = subSnap?.documents
                                    ?.mapNotNull { it.toHandoffAddendum() }
                                    ?.sortedBy { it.first }
                                    ?.map { it.second }
                                    .orEmpty()
                                synchronized(lock) {
                                    addendumsByHandoff[hId] = list
                                    emitMergedLocked()
                                }
                            }
                        addendumRegistrations[hId] = subReg
                    }
                }
                emitMergedLocked()
            }
        }

        awaitClose {
            parentReg.remove()
            synchronized(lock) {
                addendumRegistrations.values.forEach { it.remove() }
                addendumRegistrations.clear()
            }
        }
    }

    override suspend fun createTask(
        profileId: String,
        title: String,
        assigneeName: String,
        scheduledTimeLabel: String,
        sourceLabel: String,
    ): Result<CareTaskItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedTitle = title.trim()
        if (profileId.isBlank() || trimmedTitle.isEmpty()) {
            throw ContractError.Forbidden("Profile ID and task title must not be blank")
        }
        val taskId = "task-${UUID.randomUUID()}"
        val resolvedAssignee = assigneeName.trim().ifBlank { "—" }
        val resolvedTime = scheduledTimeLabel.trim().ifBlank { currentTimeLabel() }
        val resolvedSource = sourceLabel.trim().ifBlank { "C09" }

        firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_CARE_TASKS)
            .document(taskId)
            .set(
                mapOf(
                    "taskId" to taskId,
                    "profileId" to profileId,
                    "title" to trimmedTitle,
                    "assigneeName" to resolvedAssignee,
                    "scheduledTimeLabel" to resolvedTime,
                    "sourceLabel" to resolvedSource,
                    "status" to CareTaskStatus.PENDING.name,
                    "createdByAccountId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        CareTaskItem(
            taskId = taskId,
            profileId = profileId,
            title = trimmedTitle,
            assigneeName = resolvedAssignee,
            scheduledTimeLabel = resolvedTime,
            sourceLabel = resolvedSource,
            status = CareTaskStatus.PENDING,
        )
    }

    /**
     * Atomically advances a C09 care task inside a Firestore transaction to prevent concurrent
     * double-claim or stale transition races (#132).
     */
    override suspend fun advanceTaskStatus(
        taskId: String,
        actorName: String,
        profileId: String,
    ): Result<CareTaskItem> = runFirestoreOp {
        requireSignedInUid()
        val ref = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_CARE_TASKS)
            .document(taskId)
        firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) {
                throw ContractError.NotFound("Task not found: $taskId")
            }
            val existing = snap.toCareTaskItem(profileId)?.second
                ?: throw ContractError.NotFound("Invalid task document: $taskId")
            if (existing.status == CareTaskStatus.DONE) {
                return@runTransaction existing
            }
            val nextStatus = when (existing.status) {
                CareTaskStatus.PENDING -> CareTaskStatus.CLAIMED
                CareTaskStatus.CLAIMED -> CareTaskStatus.IN_PROGRESS
                CareTaskStatus.IN_PROGRESS -> CareTaskStatus.DONE
                CareTaskStatus.DONE -> CareTaskStatus.DONE
            }
            val nextAssignee = if (existing.status == CareTaskStatus.PENDING) {
                actorName.trim().ifBlank { existing.assigneeName }
            } else {
                existing.assigneeName
            }
            val nextRevision = (snap.getLong("revision") ?: 1L) + 1L
            tx.update(
                ref,
                mapOf(
                    "status" to nextStatus.name,
                    "assigneeName" to nextAssignee,
                    "revision" to nextRevision,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            existing.copy(status = nextStatus, assigneeName = nextAssignee)
        }.await()
    }

    override suspend fun createAndSendHandoff(
        profileId: String,
        authorName: String,
        summary: String,
        sourceReference: String,
    ): Result<CareHandoffItem> = createAndSendHandoff(
        profileId = profileId,
        authorName = authorName,
        summary = summary,
        sourceReference = sourceReference,
        attachedSourceIds = emptyList(),
    )

    override suspend fun createAndSendHandoff(
        profileId: String,
        authorName: String,
        summary: String,
        sourceReference: String,
        attachedSourceIds: List<String>,
    ): Result<CareHandoffItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedSummary = summary.trim()
        if (profileId.isBlank() || trimmedSummary.isEmpty()) {
            throw ContractError.Forbidden("Profile ID and handoff summary must not be blank")
        }
        val handoffId = "handoff-${UUID.randomUUID()}"
        val resolvedAuthor = authorName.trim().ifBlank { uid }
        val resolvedSource = sourceReference.trim().ifBlank { "C09" }
        val cleanSourceIds = attachedSourceIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_HANDOFFS)
            .document(handoffId)
            .set(
                mapOf(
                    "handoffId" to handoffId,
                    "profileId" to profileId,
                    "authorAccountId" to uid,
                    "authorName" to resolvedAuthor,
                    "summary" to trimmedSummary,
                    "sourceReference" to resolvedSource,
                    "attachedSourceIds" to cleanSourceIds,
                    "status" to HandoffStatus.SENT.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        CareHandoffItem(
            handoffId = handoffId,
            profileId = profileId,
            authorName = resolvedAuthor,
            summary = trimmedSummary,
            sourceReference = resolvedSource,
            status = HandoffStatus.SENT,
            createdAtEpochMillis = System.currentTimeMillis(),
            attachedSourceIds = cleanSourceIds,
        )
    }

    /**
     * Atomically acknowledges a C09 handoff inside a Firestore transaction.
     * Idempotent: once acknowledged, subsequent calls preserve the first receiver (#132).
     */
    override suspend fun acknowledgeHandoff(
        handoffId: String,
        receiverName: String,
        profileId: String,
    ): Result<CareHandoffItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val ref = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_HANDOFFS)
            .document(handoffId)
        val resolvedReceiver = receiverName.trim().ifBlank { uid }

        firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) {
                throw ContractError.NotFound("Handoff not found: $handoffId")
            }
            val existing = snap.toCareHandoffItem(profileId)?.second
                ?: throw ContractError.NotFound("Invalid handoff document: $handoffId")
            if (existing.status == HandoffStatus.ACKNOWLEDGED && !existing.acknowledgedBy.isNullOrBlank()) {
                return@runTransaction existing
            }
            tx.update(
                ref,
                mapOf(
                    "status" to HandoffStatus.ACKNOWLEDGED.name,
                    "acknowledgedBy" to resolvedReceiver,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            existing.copy(status = HandoffStatus.ACKNOWLEDGED, acknowledgedBy = resolvedReceiver)
        }.await()
    }

    override suspend fun appendHandoffAddendum(
        handoffId: String,
        authorName: String,
        note: String,
        profileId: String,
    ): Result<CareHandoffItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedNote = note.trim()
        if (trimmedNote.isEmpty()) {
            throw ContractError.Forbidden("Addendum note must not be blank")
        }
        val handoffRef = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_HANDOFFS)
            .document(handoffId)
        val snap = handoffRef.get(Source.SERVER).await()
        if (!snap.exists()) {
            throw ContractError.NotFound("Handoff not found: $handoffId")
        }
        val existing = snap.toCareHandoffItem(profileId)?.second
            ?: throw ContractError.NotFound("Invalid handoff document: $handoffId")

        val addendumId = "add-${UUID.randomUUID()}"
        val resolvedAuthor = authorName.trim().ifBlank { uid }
        val timeLabel = currentTimeLabel()

        handoffRef.collection(COLLECTION_ADDENDUMS)
            .document(addendumId)
            .set(
                mapOf(
                    "addendumId" to addendumId,
                    "authorAccountId" to uid,
                    "authorName" to resolvedAuthor,
                    "note" to trimmedNote,
                    "createdAtLabel" to timeLabel,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        existing.copy(
            addendums = existing.addendums + HandoffAddendum(
                addendumId = addendumId,
                authorName = resolvedAuthor,
                note = trimmedNote,
                createdAtLabel = timeLabel,
            ),
        )
    }

    override fun observeContactAttempts(profileId: String): Flow<List<ContactAttemptItem>> = callbackFlow {
        if (profileId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read contact attempts"))
            return@callbackFlow
        }
        val reg = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection("contact_attempts")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents?.mapNotNull { doc ->
                    val summary = doc.getString("summary")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val createdMs = doc.readEpochMillis("createdAt") ?: 0L
                    val channel = runCatching {
                        ContactAttemptChannel.valueOf(doc.getString("channel").orEmpty())
                    }.getOrDefault(ContactAttemptChannel.PHONE_CALL)
                    val outcome = runCatching {
                        ContactAttemptOutcome.valueOf(doc.getString("outcome").orEmpty())
                    }.getOrDefault(ContactAttemptOutcome.CONNECTED)
                    createdMs to ContactAttemptItem(
                        attemptId = doc.getString("attemptId") ?: doc.id,
                        profileId = profileId,
                        channel = channel,
                        outcome = outcome,
                        contactedName = doc.getString("contactedName").orEmpty().ifBlank { "Người thân" },
                        summary = summary,
                        actorName = doc.getString("actorName").orEmpty().ifBlank { "—" },
                        recordedAtLabel = doc.getString("recordedAtLabel")
                            ?.takeIf { it.isNotBlank() }
                            ?: if (createdMs > 0L) formatTimeLabel(createdMs) else "--:--",
                        recordedAtEpochMillis = createdMs,
                        isSystemMetadata = doc.getBoolean("isSystemMetadata") ?: false,
                    )
                }?.sortedByDescending { it.first }?.map { it.second }.orEmpty()
                trySend(items)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun recordContactAttempt(
        profileId: String,
        channel: ContactAttemptChannel,
        outcome: ContactAttemptOutcome,
        contactedName: String,
        summary: String,
        actorName: String,
        isSystemMetadata: Boolean,
    ): Result<ContactAttemptItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedSummary = summary.trim().take(500)
        if (profileId.isBlank() || trimmedSummary.isEmpty()) {
            throw ContractError.Forbidden("Profile ID and contact summary must not be blank")
        }
        val attemptId = "contact-${UUID.randomUUID()}"
        val resolvedContacted = contactedName.trim().ifBlank { "Người thân" }
        val resolvedActor = actorName.trim().ifBlank { currentActorDisplayName(uid) }
        val timeLabel = currentTimeLabel()
        firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection("contact_attempts")
            .document(attemptId)
            .set(
                mapOf(
                    "attemptId" to attemptId,
                    "profileId" to profileId,
                    "channel" to channel.name,
                    "outcome" to outcome.name,
                    "contactedName" to resolvedContacted,
                    "summary" to trimmedSummary,
                    "authorAccountId" to uid,
                    "actorName" to resolvedActor,
                    "recordedAtLabel" to timeLabel,
                    "isSystemMetadata" to isSystemMetadata,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()
        ContactAttemptItem(
            attemptId = attemptId,
            profileId = profileId,
            channel = channel,
            outcome = outcome,
            contactedName = resolvedContacted,
            summary = trimmedSummary,
            actorName = resolvedActor,
            recordedAtLabel = timeLabel,
            recordedAtEpochMillis = System.currentTimeMillis(),
            isSystemMetadata = isSystemMetadata,
        )
    }

    override fun observeFollowUpEvents(profileId: String): Flow<List<FollowUpEventItem>> = callbackFlow {
        if (profileId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read follow-up events"))
            return@callbackFlow
        }
        val reg = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection("follow_up_events")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    val taskId = doc.getString("taskId")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val createdMs = doc.readEpochMillis("createdAt") ?: 0L
                    createdMs to FollowUpEventItem(
                        eventId = doc.getString("eventId") ?: doc.id,
                        profileId = profileId,
                        taskId = taskId,
                        taskTitle = doc.getString("taskTitle").orEmpty(),
                        assigneeName = doc.getString("assigneeName").orEmpty(),
                        overdueMinutes = doc.getLong("overdueMinutes") ?: 0L,
                        triggeredByAccountId = doc.getString("triggeredByAccountId").orEmpty(),
                        createdAtEpochMillis = createdMs,
                    )
                }?.sortedByDescending { it.first }?.map { it.second }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun recordTaskFollowUpEvent(
        profileId: String,
        taskId: String,
        taskTitle: String,
        assigneeName: String,
        overdueMinutes: Long,
        eventId: String,
    ): Result<FollowUpRecordResult> = runFirestoreOp {
        val uid = requireSignedInUid()
        if (profileId.isBlank() || taskId.isBlank() || eventId.isBlank()) {
            throw ContractError.Forbidden("Invalid follow-up event parameters")
        }
        val ref = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection("follow_up_events")
            .document(eventId)
        firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (snap.exists()) {
                val existing = FollowUpEventItem(
                    eventId = snap.getString("eventId") ?: eventId,
                    profileId = profileId,
                    taskId = snap.getString("taskId") ?: taskId,
                    taskTitle = snap.getString("taskTitle") ?: taskTitle,
                    assigneeName = snap.getString("assigneeName") ?: assigneeName,
                    overdueMinutes = snap.getLong("overdueMinutes") ?: overdueMinutes,
                    triggeredByAccountId = snap.getString("triggeredByAccountId") ?: uid,
                    createdAtEpochMillis = snap.readEpochMillis("createdAt") ?: System.currentTimeMillis(),
                )
                return@runTransaction FollowUpRecordResult(event = existing, newlyCreated = false)
            }
            val safeOverdue = overdueMinutes.coerceAtLeast(0L)
            tx.set(
                ref,
                mapOf(
                    "eventId" to eventId,
                    "profileId" to profileId,
                    "taskId" to taskId,
                    "taskTitle" to taskTitle.trim().take(160),
                    "assigneeName" to assigneeName.trim().ifBlank { "—" },
                    "overdueMinutes" to safeOverdue,
                    "triggeredByAccountId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            val created = FollowUpEventItem(
                eventId = eventId,
                profileId = profileId,
                taskId = taskId,
                taskTitle = taskTitle.trim().take(160),
                assigneeName = assigneeName.trim().ifBlank { "—" },
                overdueMinutes = safeOverdue,
                triggeredByAccountId = uid,
                createdAtEpochMillis = System.currentTimeMillis(),
            )
            FollowUpRecordResult(event = created, newlyCreated = true)
        }.await()
    }

    // ========================================================================
    // S10 / C10: Support Engagements, Atomic Shift Lock & Community Events (#109)
    // ========================================================================

    override fun observeEngagements(
        profileId: String,
        scopedEngagementId: String?,
    ): Flow<List<SupportEngagementItem>> = callbackFlow {
        if (profileId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read support engagements"))
            return@callbackFlow
        }

        // Engagement-scoped helpers observe only their single permitted engagement document.
        if (!scopedEngagementId.isNullOrBlank()) {
            val reg = engagementRef(profileId, scopedEngagementId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(mapFirestoreError(error))
                        return@addSnapshotListener
                    }
                    val item = snapshot?.takeIf { it.exists() }?.toSupportEngagementItem(profileId)
                    trySend(listOfNotNull(item))
                }
            awaitClose { reg.remove() }
            return@callbackFlow
        }

        // Item 3 (#129): check caller's grant first so unbound EXTERNAL_HELPER queries only
        // `status == "PROPOSED"` (avoiding PERMISSION_DENIED on unfiltered collection reads).
        val grantDoc = runCatching {
            firestore.collection(COLLECTION_PROFILE_GRANTS)
                .document("PROFILE__${profileId}__${session.uid}")
                .get(Source.SERVER)
                .await()
        }.getOrNull()

        val grantRole = grantDoc?.takeIf { it.exists() }?.getString("role")
        val boundEngagementId = grantDoc?.takeIf { it.exists() }?.getString("engagementId")
            ?.trim()?.takeIf { it.isNotEmpty() }

        if (grantRole == CareRole.EXTERNAL_HELPER.name && boundEngagementId != null) {
            val reg = engagementRef(profileId, boundEngagementId)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        close(mapFirestoreError(error))
                        return@addSnapshotListener
                    }
                    val item = snapshot?.takeIf { it.exists() }?.toSupportEngagementItem(profileId)
                    trySend(listOfNotNull(item))
                }
            awaitClose { reg.remove() }
            return@callbackFlow
        }

        val engagementsCol = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_ENGAGEMENTS)
        val query = if (grantRole == CareRole.EXTERNAL_HELPER.name) {
            engagementsCol.whereEqualTo("status", EngagementStatus.PROPOSED.name)
        } else {
            engagementsCol
        }

        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(mapFirestoreError(error))
                return@addSnapshotListener
            }
            val list = snapshot?.documents
                ?.mapNotNull { doc ->
                    val item = doc.toSupportEngagementItem(profileId) ?: return@mapNotNull null
                    val ts = doc.readEpochMillis("updatedAt") ?: doc.readEpochMillis("createdAt") ?: 0L
                    ts to item
                }
                ?.sortedWith(compareByDescending<Pair<Long, SupportEngagementItem>> { it.first }.thenBy { it.second.engagementId })
                ?.map { it.second }
                .orEmpty()
            trySend(list)
        }
        awaitClose { registration.remove() }
    }

    override fun observeEngagement(
        engagementId: String,
        profileId: String,
    ): Flow<SupportEngagementItem?> = callbackFlow {
        if (profileId.isBlank() || engagementId.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read support engagement"))
            return@callbackFlow
        }

        val registration = engagementRef(profileId, engagementId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    trySend(null)
                } else {
                    trySend(snapshot.toSupportEngagementItem(profileId))
                }
            }
        awaitClose { registration.remove() }
    }

    override fun observeShifts(
        engagementId: String,
        profileId: String,
    ): Flow<List<SupportShiftItem>> = callbackFlow {
        if (profileId.isBlank() || engagementId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read support shifts"))
            return@callbackFlow
        }

        val registration = engagementRef(profileId, engagementId)
            .collection(COLLECTION_SHIFTS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                val shifts = snapshot?.documents
                    ?.mapNotNull { it.toSupportShiftItem(engagementId, profileId) }
                    ?.sortedWith(compareBy<SupportShiftItem>({ it.dayLabel }, { it.startHour }, { it.shiftId }))
                    .orEmpty()
                trySend(shifts)
            }
        awaitClose { registration.remove() }
    }

    override suspend fun createEngagement(
        engagementId: String,
        helperName: String,
        scopeSummary: String,
        periodLabel: String,
        profileId: String,
    ): Result<SupportEngagementItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val actorName = currentActorDisplayName(uid)
        val trimmedHelper = helperName.trim()
        val trimmedScope = scopeSummary.trim()
        val trimmedPeriod = periodLabel.trim()
        if (profileId.isBlank() || engagementId.isBlank() ||
            trimmedHelper.isEmpty() || trimmedScope.isEmpty() || trimmedPeriod.isEmpty()
        ) {
            throw ContractError.Forbidden("Engagement ID, helper name, scope, and period must not be blank")
        }

        val profileDocRef = firestore.collection(COLLECTION_PROFILES).document(profileId)
        val engRef = engagementRef(profileId, engagementId)

        firestore.runTransaction { tx ->
            val profileSnap = tx.get(profileDocRef)
            val ownerAccountId = profileSnap.getString("ownerAccountId")?.takeIf { it.isNotBlank() }
                ?: throw ContractError.NotFound("Profile not found: $profileId")
            val existingSnap = tx.get(engRef)
            if (existingSnap.exists()) {
                throw ContractError.Conflict(message = "Engagement already exists: $engagementId")
            }
            val actorSide = resolveActorSideInTx(tx, profileId, uid, ownerAccountId)

            tx.set(
                engRef,
                linkedMapOf<String, Any?>(
                    "engagementId" to engagementId,
                    "profileId" to profileId,
                    "ownerAccountId" to ownerAccountId,
                    "createdByAccountId" to uid,
                    "helperUid" to if (actorSide == "HELPER_SIDE") uid else null,
                    "lastProposedByAccountId" to uid,
                    "lastProposedSide" to actorSide,
                    "acceptedByAccountId" to null,
                    "pendingScopeSummary" to null,
                    "helperName" to trimmedHelper,
                    "scopeSummary" to trimmedScope,
                    "periodLabel" to trimmedPeriod,
                    "status" to EngagementStatus.PROPOSED.name,
                    "proposalRevision" to 1L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "closedAt" to null,
                ),
            )
            appendEventInTransaction(
                tx = tx,
                profileId = profileId,
                engagementId = engagementId,
                eventType = SupportEventType.ENGAGEMENT_CREATED,
                title = "Tạo đợt hỗ trợ cho $trimmedHelper",
                detail = "$trimmedPeriod · $trimmedScope",
                actorUid = uid,
                actorName = actorName,
            )

            SupportEngagementItem(
                engagementId = engagementId,
                helperName = trimmedHelper,
                scopeSummary = trimmedScope,
                periodLabel = trimmedPeriod,
                proposalRevision = 1L,
                status = EngagementStatus.PROPOSED,
                profileId = profileId,
                ownerAccountId = ownerAccountId,
                lastProposedByAccountId = uid,
                lastProposedSide = actorSide,
                acceptedByAccountId = null,
                pendingScopeSummary = null,
            )
        }.await()
    }

    override suspend fun acceptEngagementProposal(
        engagementId: String,
        expectedRevision: Long,
        profileId: String,
        actorUid: String?,
        actorSide: String?,
    ): Result<SupportEngagementItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val actorName = currentActorDisplayName(uid)
        val engRef = engagementRef(profileId, engagementId)

        firestore.runTransaction { tx ->
            val snap = tx.get(engRef)
            if (!snap.exists()) throw ContractError.NotFound("Engagement not found: $engagementId")
            val existing = snap.toSupportEngagementItem(profileId)
                ?: throw ContractError.NotFound("Invalid engagement document: $engagementId")
            if (existing.status == EngagementStatus.CLOSED) {
                throw ContractError.Forbidden("Engagement is already closed")
            }
            if (existing.proposalRevision != expectedRevision) {
                throw ContractError.Conflict(
                    serverRevision = existing.proposalRevision,
                    message = "Stale proposal revision",
                )
            }
            val resolvedSide = resolveActorSideInTx(tx, profileId, uid, existing.ownerAccountId)
            if (existing.lastProposedByAccountId.isNotBlank() && existing.lastProposedByAccountId == uid) {
                throw ContractError.Forbidden("Proposer cannot self-approve their own proposal")
            }
            if (existing.lastProposedSide.isNotBlank() && existing.lastProposedSide == resolvedSide) {
                throw ContractError.Forbidden("Same side cannot self-approve; opposite party must confirm")
            }

            val helperUid = when {
                uid != existing.ownerAccountId -> uid
                existing.lastProposedByAccountId.isNotBlank() && existing.lastProposedByAccountId != existing.ownerAccountId ->
                    existing.lastProposedByAccountId
                else -> snap.getString("helperUid").orEmpty()
            }.takeIf { it.isNotBlank() && it != existing.ownerAccountId }

            // Pre-read helper's grant & call policy BEFORE any writes so we can safely bind engagementId
            // without ever overwriting a pre-existing active FAMILY_CAREGIVER grant (C10 step 3 · #129).
            val helperGrantRef = helperUid?.let {
                firestore.collection(COLLECTION_PROFILE_GRANTS).document("PROFILE__${profileId}__${it}")
            }
            val helperCallPolicyRef = helperUid?.let {
                firestore.collection("call_policies").document("CALL__${profileId}__${it}__${existing.ownerAccountId}")
            }
            val helperGrantSnap = helperGrantRef?.let { tx.get(it) }
            val helperCallPolicySnap = if (uid == existing.ownerAccountId || uid == helperUid) {
                helperCallPolicyRef?.let { tx.get(it) }
            } else {
                null
            }

            val nextRevision = existing.proposalRevision + 1L
            val promotedScope = existing.pendingScopeSummary?.takeIf { it.isNotBlank() } ?: existing.scopeSummary
            val engUpdate = linkedMapOf<String, Any?>(
                "status" to EngagementStatus.ACTIVE.name,
                "scopeSummary" to promotedScope,
                "pendingScopeSummary" to null,
                "acceptedByAccountId" to uid,
                "proposalRevision" to nextRevision,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (helperUid != null) {
                engUpdate["helperUid"] = helperUid
            }
            tx.update(engRef, engUpdate)

            if (helperUid != null && helperGrantRef != null) {
                val existingStatus = helperGrantSnap?.getString("status")
                val existingRole = helperGrantSnap?.getString("role")
                val existingEng = helperGrantSnap?.getString("engagementId")
                val isPreExistingFamilyGrant = helperGrantSnap?.exists() == true &&
                    existingStatus == "ACTIVE" &&
                    existingRole == CareRole.FAMILY_CAREGIVER.name &&
                    existingEng.isNullOrBlank()

                if (!isPreExistingFamilyGrant) {
                    val defaultEngagementScopes = linkedMapOf<String, List<String>>(
                        "PROFILE_CORE" to listOf("READ"),
                        "SUPPORT_SHIFTS" to listOf("READ", "WRITE"),
                        "CARE_TASKS_HANDOFF" to listOf("READ", "WRITE"),
                        "CARE_CHAT" to listOf("READ", "WRITE"),
                    )
                    if (uid == existing.ownerAccountId) {
                        if (helperGrantSnap == null || !helperGrantSnap.exists()) {
                            tx.set(
                                helperGrantRef,
                                linkedMapOf<String, Any?>(
                                    "targetType" to "PROFILE",
                                    "profileId" to profileId,
                                    "ownerAccountId" to existing.ownerAccountId,
                                    "granteeAccountId" to helperUid,
                                    "role" to CareRole.EXTERNAL_HELPER.name,
                                    "purpose" to promotedScope,
                                    "status" to "ACTIVE",
                                    "engagementId" to engagementId,
                                    "scopes" to defaultEngagementScopes,
                                    "effectiveFrom" to FieldValue.serverTimestamp(),
                                    "expiresAt" to null,
                                    "revision" to 1L,
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                        } else if (existingStatus != "ACTIVE") {
                            val prevRev = helperGrantSnap.getLong("revision") ?: 1L
                            tx.update(
                                helperGrantRef,
                                linkedMapOf<String, Any?>(
                                    "role" to CareRole.EXTERNAL_HELPER.name,
                                    "purpose" to promotedScope,
                                    "status" to "ACTIVE",
                                    "engagementId" to engagementId,
                                    "scopes" to defaultEngagementScopes,
                                    "effectiveFrom" to FieldValue.serverTimestamp(),
                                    "revision" to (prevRev + 1L),
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                        } else if (existingEng.isNullOrBlank() || existingEng == engagementId) {
                            val prevRev = helperGrantSnap.getLong("revision") ?: 1L
                            val mergedScopes = linkedMapOf<String, List<String>>()
                            (helperGrantSnap.get("scopes") as? Map<*, *>)?.forEach { (k, v) ->
                                val key = k as? String ?: return@forEach
                                val actions = (v as? List<*>)?.mapNotNull { it as? String } ?: return@forEach
                                if (actions.isNotEmpty()) mergedScopes[key] = actions
                            }
                            mergedScopes.putIfAbsent("PROFILE_CORE", listOf("READ"))
                            mergedScopes["SUPPORT_SHIFTS"] = listOf("READ", "WRITE")
                            tx.update(
                                helperGrantRef,
                                linkedMapOf<String, Any?>(
                                    "engagementId" to engagementId,
                                    "scopes" to mergedScopes,
                                    "revision" to (prevRev + 1L),
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                        }

                        if (helperCallPolicyRef != null) {
                            if (helperCallPolicySnap == null || !helperCallPolicySnap.exists()) {
                                tx.set(
                                    helperCallPolicyRef,
                                    linkedMapOf<String, Any?>(
                                        "ownerAccountId" to existing.ownerAccountId,
                                        "profileId" to profileId,
                                        "callerAccountId" to helperUid,
                                        "calleeAccountId" to existing.ownerAccountId,
                                        "engagementId" to engagementId,
                                        "allowedAudio" to true,
                                        "allowedVideo" to true,
                                        "canInitiate" to true,
                                        "canReceive" to true,
                                        "isRevoked" to false,
                                        "effectiveFrom" to FieldValue.serverTimestamp(),
                                        "expiresAt" to null,
                                        "updatedAt" to FieldValue.serverTimestamp(),
                                    ),
                                )
                            } else {
                                val existingPolicyEng = helperCallPolicySnap.getString("engagementId")
                                if (existingPolicyEng.isNullOrBlank() || existingPolicyEng == engagementId) {
                                    tx.update(
                                        helperCallPolicyRef,
                                        linkedMapOf<String, Any?>(
                                            "engagementId" to engagementId,
                                            "isRevoked" to false,
                                            "updatedAt" to FieldValue.serverTimestamp(),
                                        ),
                                    )
                                }
                            }
                        }
                    } else if (
                        uid == helperUid &&
                        helperGrantSnap?.exists() == true &&
                        existingStatus == "ACTIVE" &&
                        existingRole == CareRole.EXTERNAL_HELPER.name &&
                        existingEng.isNullOrBlank()
                    ) {
                        val prevRev = helperGrantSnap.getLong("revision") ?: 1L
                        tx.update(
                            helperGrantRef,
                            linkedMapOf<String, Any?>(
                                "engagementId" to engagementId,
                                "revision" to (prevRev + 1L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                        if (helperCallPolicyRef != null &&
                            helperCallPolicySnap?.exists() == true &&
                            helperCallPolicySnap.getString("engagementId").isNullOrBlank()
                        ) {
                            tx.update(
                                helperCallPolicyRef,
                                linkedMapOf<String, Any?>(
                                    "engagementId" to engagementId,
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                        }
                    }
                }
            }
            appendEventInTransaction(
                tx = tx,
                profileId = profileId,
                engagementId = engagementId,
                eventType = SupportEventType.PROPOSAL_ACCEPTED,
                title = "Đã chấp nhận đề xuất đợt hỗ trợ",
                detail = "Kích hoạt phiên bản #$nextRevision",
                actorUid = uid,
                actorName = actorName,
            )

            existing.copy(
                scopeSummary = promotedScope,
                pendingScopeSummary = null,
                status = EngagementStatus.ACTIVE,
                proposalRevision = nextRevision,
                acceptedByAccountId = uid,
            )
        }.await()
    }

    override suspend fun counterProposeEngagement(
        engagementId: String,
        updatedScopeSummary: String,
        profileId: String,
        expectedRevision: Long?,
        actorUid: String?,
        actorSide: String?,
    ): Result<SupportEngagementItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val actorName = currentActorDisplayName(uid)
        val trimmed = updatedScopeSummary.trim()
        if (trimmed.isEmpty()) {
            throw ContractError.Forbidden("Proposal summary must not be blank")
        }
        val engRef = engagementRef(profileId, engagementId)

        firestore.runTransaction { tx ->
            val snap = tx.get(engRef)
            if (!snap.exists()) throw ContractError.NotFound("Engagement not found: $engagementId")
            val existing = snap.toSupportEngagementItem(profileId)
                ?: throw ContractError.NotFound("Invalid engagement document: $engagementId")
            if (existing.status == EngagementStatus.CLOSED) {
                throw ContractError.Forbidden("Cannot propose on closed engagement")
            }
            if (expectedRevision != null && existing.proposalRevision != expectedRevision) {
                throw ContractError.Conflict(
                    serverRevision = existing.proposalRevision,
                    message = "Stale proposal revision",
                )
            }
            val resolvedSide = resolveActorSideInTx(tx, profileId, uid, existing.ownerAccountId)
            val nextRevision = existing.proposalRevision + 1L

            if (existing.status == EngagementStatus.ACTIVE) {
                // Spec step 6: keep active terms running while pendingScopeSummary awaits confirmation
                tx.update(
                    engRef,
                    linkedMapOf<String, Any?>(
                        "status" to EngagementStatus.ACTIVE.name,
                        "pendingScopeSummary" to trimmed,
                        "lastProposedByAccountId" to uid,
                        "lastProposedSide" to resolvedSide,
                        "proposalRevision" to nextRevision,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            } else {
                tx.update(
                    engRef,
                    linkedMapOf<String, Any?>(
                        "scopeSummary" to trimmed,
                        "pendingScopeSummary" to null,
                        "status" to EngagementStatus.PROPOSED.name,
                        "lastProposedByAccountId" to uid,
                        "lastProposedSide" to resolvedSide,
                        "acceptedByAccountId" to null,
                        "proposalRevision" to nextRevision,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            appendEventInTransaction(
                tx = tx,
                profileId = profileId,
                engagementId = engagementId,
                eventType = SupportEventType.PROPOSAL_UPDATED,
                title = "Cập nhật đề xuất phiên bản #$nextRevision",
                detail = trimmed,
                actorUid = uid,
                actorName = actorName,
            )

            if (existing.status == EngagementStatus.ACTIVE) {
                existing.copy(
                    pendingScopeSummary = trimmed,
                    proposalRevision = nextRevision,
                    lastProposedByAccountId = uid,
                    lastProposedSide = resolvedSide,
                )
            } else {
                existing.copy(
                    scopeSummary = trimmed,
                    pendingScopeSummary = null,
                    status = EngagementStatus.PROPOSED,
                    proposalRevision = nextRevision,
                    lastProposedByAccountId = uid,
                    lastProposedSide = resolvedSide,
                    acceptedByAccountId = null,
                )
            }
        }.await()
    }

    override suspend fun isHouseholdOwner(householdId: String): Boolean {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank() || householdId.isBlank()) return false
        return runCatching {
            val snap = householdRef(householdId.trim()).get(Source.SERVER).await()
            snap.exists() && snap.getString("ownerAccountId") == session.uid
        }.getOrDefault(false)
    }

    override suspend fun isProfileOwner(profileId: String): Boolean {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank() || profileId.isBlank()) return false
        return runCatching {
            val snap = firestore.collection(COLLECTION_PROFILES).document(profileId.trim()).get(Source.SERVER).await()
            snap.exists() && snap.getString("ownerAccountId") == session.uid
        }.getOrDefault(false)
    }

    override suspend fun closeEngagement(
        engagementId: String,
        profileId: String,
    ): Result<SupportEngagementItem> =
        closeOrCancelEngagement(engagementId, profileId, EngagementClosureMode.COMPLETED)
            .map { it.engagement }

    override suspend fun closeOrCancelEngagement(
        engagementId: String,
        profileId: String,
        mode: EngagementClosureMode,
    ): Result<EngagementClosureResult> = runFirestoreOp {
        val uid = requireSignedInUid()
        val actorName = currentActorDisplayName(uid)
        val engRef = engagementRef(profileId, engagementId)
        val shiftRefs = engRef.collection(COLLECTION_SHIFTS)
            .get(Source.SERVER)
            .await()
            .documents
            .map { it.reference }

        // Fail loudly on network errors (Item 2): never close an engagement if grant/policy queries fail.
        val grantRefs = linkedMapOf<String, com.google.firebase.firestore.DocumentReference>()
        listOf(
            firestore.collection(COLLECTION_PROFILE_GRANTS)
                .whereEqualTo("profileId", profileId)
                .whereEqualTo("ownerAccountId", uid)
                .whereEqualTo("engagementId", engagementId),
            firestore.collection(COLLECTION_PROFILE_GRANTS)
                .whereEqualTo("profileId", profileId)
                .whereEqualTo("granteeAccountId", uid)
                .whereEqualTo("engagementId", engagementId),
        ).forEach { q ->
            q.get(Source.SERVER).await().documents.forEach { doc ->
                grantRefs[doc.id] = doc.reference
            }
        }

        val callPolicyRefs = linkedMapOf<String, com.google.firebase.firestore.DocumentReference>()
        listOf(
            firestore.collection("call_policies")
                .whereEqualTo("profileId", profileId)
                .whereEqualTo("ownerAccountId", uid)
                .whereEqualTo("engagementId", engagementId),
            firestore.collection("call_policies")
                .whereEqualTo("profileId", profileId)
                .whereEqualTo("callerAccountId", uid)
                .whereEqualTo("engagementId", engagementId),
            firestore.collection("call_policies")
                .whereEqualTo("profileId", profileId)
                .whereEqualTo("calleeAccountId", uid)
                .whereEqualTo("engagementId", engagementId),
        ).forEach { q ->
            q.get(Source.SERVER).await().documents.forEach { doc ->
                callPolicyRefs[doc.id] = doc.reference
            }
        }

        // Return immediately after atomic Firestore commit (Item 3); C11 disconnect & pushes run in app-scoped coordinator.
        firestore.runTransaction { tx ->
            val engSnap = tx.get(engRef)
            if (!engSnap.exists()) throw ContractError.NotFound("Engagement not found: $engagementId")
            val existing = engSnap.toSupportEngagementItem(profileId)
                ?: throw ContractError.NotFound("Invalid engagement document: $engagementId")
            val alreadyClosed = existing.status == EngagementStatus.CLOSED

            // Always read all shifts, engagement grants, and call policies before any write (supports idempotent retry on CLOSED).
            val shiftSnapshots = shiftRefs.map { tx.get(it) }
            val grantSnapshots = grantRefs.values.map { tx.get(it) }
            val callPolicySnapshots = callPolicyRefs.values.map { tx.get(it) }

            val grantsToRevoke = grantSnapshots.filter { gSnap ->
                if (!gSnap.exists()) return@filter false
                val gStatus = gSnap.getString("status")
                val gOwner = gSnap.getString("ownerAccountId")
                val gGrantee = gSnap.getString("granteeAccountId").orEmpty()
                (gOwner == uid || gGrantee == uid) && gStatus != "REVOKED"
            }
            val policiesToRevoke = callPolicySnapshots.filter { pSnap ->
                if (!pSnap.exists()) return@filter false
                val isParticipant = pSnap.getString("ownerAccountId") == uid ||
                    pSnap.getString("callerAccountId") == uid ||
                    pSnap.getString("calleeAccountId") == uid
                isParticipant && pSnap.getBoolean("isRevoked") != true
            }

            val hoursToReleaseByHelperDay = linkedMapOf<Pair<String, Long>, MutableSet<String>>()
            var canceledShifts = 0
            for (shiftSnap in shiftSnapshots) {
                val shift = shiftSnap.toSupportShiftItem(engagementId, profileId) ?: continue
                val helperUid = shift.assignedHelperUid
                if (shift.status == ShiftStatus.OPEN || shift.status == ShiftStatus.CLAIMED) {
                    canceledShifts++
                }
                if (shift.status == ShiftStatus.CLAIMED && !helperUid.isNullOrBlank()) {
                    val slices = C10ShiftLockLogic.dayHourKeysForShift(
                        shift.dayLabel,
                        shift.startHour,
                        shift.endHour,
                    ).orEmpty()
                    for ((epochDay, keys) in slices) {
                        hoursToReleaseByHelperDay.getOrPut(helperUid to epochDay) { linkedSetOf() }.addAll(keys)
                    }
                }
            }

            if (alreadyClosed && grantsToRevoke.isEmpty() && policiesToRevoke.isEmpty() && canceledShifts == 0) {
                return@runTransaction EngagementClosureResult(engagement = existing, mode = mode)
            }

            val nextRevision = if (alreadyClosed) existing.proposalRevision else existing.proposalRevision + 1L
            if (!alreadyClosed) {
                tx.update(
                    engRef,
                    mapOf(
                        "status" to EngagementStatus.CLOSED.name,
                        "closureReason" to mode.name,
                        "proposalRevision" to nextRevision,
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "closedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            for (shiftSnap in shiftSnapshots) {
                val shift = shiftSnap.toSupportShiftItem(engagementId, profileId) ?: continue
                if (shift.status == ShiftStatus.OPEN || shift.status == ShiftStatus.CLAIMED) {
                    tx.update(
                        shiftSnap.reference,
                        mapOf(
                            "status" to ShiftStatus.CANCELED.name,
                            "lockVersion" to (shift.lockVersion + 1L),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }

            for ((helperAndDay, hourKeys) in hoursToReleaseByHelperDay) {
                val (helperUid, epochDay) = helperAndDay
                val lockRef = userShiftDayLocksCol(helperUid).document(epochDay.toString())
                val releasePayload = linkedMapOf<String, Any?>(
                    "releaseProfileId" to profileId,
                    "releaseEngagementId" to engagementId,
                    "releaseShiftId" to null,
                    "releaseReplacementId" to FieldValue.delete(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                for (hKey in hourKeys) {
                    releasePayload[hKey] = FieldValue.delete()
                }
                tx.update(lockRef, releasePayload)
            }

            // C10-T06: Atomically revoke C02 grants scoped to this engagement so helpers immediately lose access
            val revokedHelpers = linkedSetOf<String>()
            for (gSnap in grantsToRevoke) {
                val gGrantee = gSnap.getString("granteeAccountId").orEmpty()
                val prevRev = gSnap.getLong("revision") ?: 1L
                tx.update(
                    gSnap.reference,
                    mapOf(
                        "status" to "REVOKED",
                        "scopes" to emptyMap<String, List<String>>(),
                        "revision" to (prevRev + 1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                if (gGrantee.isNotBlank()) revokedHelpers.add(gGrantee)
            }

            // C10-T06: Revoke CallPolicies bound to this engagement (owner OR self-revoking helper)
            for (pSnap in policiesToRevoke) {
                tx.update(
                    pSnap.reference,
                    mapOf(
                        "isRevoked" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            if (!alreadyClosed) {
                // Append immutable Zero-PHI AccessAudit record for engagement closure
                val auditId = "audit-c10-${UUID.randomUUID()}"
                val auditRef = firestore.collection("access_audits").document(auditId)
                tx.set(
                    auditRef,
                    linkedMapOf<String, Any>(
                        "auditId" to auditId,
                        "ownerAccountId" to existing.ownerAccountId.ifBlank { uid },
                        "actorId" to uid,
                        "targetType" to "PROFILE",
                        "targetId" to profileId,
                        "engagementId" to engagementId,
                        "action" to AccessAuditAction.ENGAGEMENT_CLOSED.name,
                        "scopes" to listOf("SUPPORT_SHIFTS"),
                        "occurredAt" to FieldValue.serverTimestamp(),
                    ),
                )

                val title = if (mode == EngagementClosureMode.CANCELED) {
                    "Đã hủy đợt hỗ trợ"
                } else {
                    "Đã kết thúc đợt hỗ trợ"
                }
                appendEventInTransaction(
                    tx = tx,
                    profileId = profileId,
                    engagementId = engagementId,
                    eventType = SupportEventType.ENGAGEMENT_CLOSED,
                    title = title,
                    detail = "Thu hồi quyền C02 theo đợt, hủy các ca chưa hoàn tất và ngắt phiên gọi C11 liên quan.",
                    actorUid = uid,
                    actorName = actorName,
                )
            }

            EngagementClosureResult(
                engagement = existing.copy(status = EngagementStatus.CLOSED, proposalRevision = nextRevision),
                mode = mode,
                canceledShiftCount = canceledShifts,
                revokedHelperUids = revokedHelpers.toList(),
            )
        }.await()
    }

    override suspend fun createShift(
        engagementId: String,
        dayLabel: String,
        startHour: Int,
        endHour: Int,
        profileId: String,
    ): Result<SupportShiftItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val actorName = currentActorDisplayName(uid)
        val trimmedDay = dayLabel.trim()
        if (trimmedDay.isEmpty() || !C10ShiftLockLogic.isValidShiftWindow(startHour, endHour)) {
            throw ContractError.Forbidden("Invalid shift schedule window")
        }
        val engRef = engagementRef(profileId, engagementId)
        val shiftId = "shift-${UUID.randomUUID()}"
        val shiftRef = engRef.collection(COLLECTION_SHIFTS).document(shiftId)

        firestore.runTransaction { tx ->
            val engSnap = tx.get(engRef)
            if (!engSnap.exists()) throw ContractError.NotFound("Engagement not found: $engagementId")
            val eng = engSnap.toSupportEngagementItem(profileId)
                ?: throw ContractError.NotFound("Invalid engagement document: $engagementId")
            if (eng.status == EngagementStatus.CLOSED) {
                throw ContractError.Forbidden("Cannot add shift to closed engagement")
            }

            tx.set(
                shiftRef,
                mapOf(
                    "shiftId" to shiftId,
                    "engagementId" to engagementId,
                    "profileId" to profileId,
                    "dayLabel" to trimmedDay,
                    "startHour" to startHour,
                    "endHour" to endHour,
                    "status" to ShiftStatus.OPEN.name,
                    "assignedHelperUid" to null,
                    "assignedHelperName" to null,
                    "claimedAt" to null,
                    "lockVersion" to 1L,
                    "createdByAccountId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            val created = SupportShiftItem(
                shiftId = shiftId,
                engagementId = engagementId,
                dayLabel = trimmedDay,
                startHour = startHour,
                endHour = endHour,
                assignedHelperName = null,
                status = ShiftStatus.OPEN,
                assignedHelperUid = null,
                lockVersion = 1L,
                profileId = profileId,
            )
            appendEventInTransaction(
                tx = tx,
                profileId = profileId,
                engagementId = engagementId,
                eventType = SupportEventType.SHIFT_CREATED,
                title = "Mở ca hỗ trợ mới ($trimmedDay)",
                detail = created.timeWindowLabel(),
                actorUid = uid,
                actorName = actorName,
            )
            created
        }.await()
    }

    /**
     * Atomically locks and claims an OPEN shift inside a Firestore Transaction using deterministic
     * per-user/per-day lock documents (`users/{uid}/shift_day_locks/{epochDay}`) read and written
     * strictly inside the transaction to prevent concurrent multi-device, overnight, cross-engagement,
     * and cross-family double-booking (C10-T07).
     */
    override suspend fun claimShift(
        shiftId: String,
        helperName: String,
        engagementId: String,
        profileId: String,
    ): Result<SupportShiftItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val resolvedHelper = helperName.trim().ifBlank { currentActorDisplayName(uid) }
        val engRef = engagementRef(profileId, engagementId)
        val targetRef = engRef.collection(COLLECTION_SHIFTS).document(shiftId)
        val lockToken = C10ShiftLockLogic.buildShiftLockToken(profileId, engagementId, shiftId)

        firestore.runTransaction { tx ->
            val engSnap = tx.get(engRef)
            if (!engSnap.exists()) throw ContractError.NotFound("Engagement not found: $engagementId")
            val engagement = engSnap.toSupportEngagementItem(profileId)
                ?: throw ContractError.NotFound("Invalid engagement document: $engagementId")
            if (engagement.status == EngagementStatus.CLOSED) {
                throw ContractError.Forbidden("Cannot claim a shift on a closed engagement")
            }

            val targetSnap = tx.get(targetRef)
            if (!targetSnap.exists()) throw ContractError.NotFound("Shift not found: $shiftId")
            val target = targetSnap.toSupportShiftItem(engagementId, profileId)
                ?: throw ContractError.NotFound("Invalid shift document: $shiftId")
            if (target.status != ShiftStatus.OPEN || !target.assignedHelperUid.isNullOrBlank()) {
                throw ContractError.Conflict(message = C10ShiftLockLogic.CONFLICT_ALREADY_CLAIMED)
            }

            val daySlices = C10ShiftLockLogic.dayHourKeysForShift(
                target.dayLabel,
                target.startHour,
                target.endHour,
            ) ?: throw ContractError.Forbidden("Invalid shift schedule window")

            // Read deterministic per-day lock documents INSIDE the transaction before any write
            val lockWrites = daySlices.map { (epochDay, hourKeys) ->
                val lockRef = userShiftDayLocksCol(uid).document(epochDay.toString())
                val lockSnap = tx.get(lockRef)
                if (lockSnap.exists()) {
                    val hasOverlap = hourKeys.any { hKey -> !lockSnap.getString(hKey).isNullOrBlank() }
                    if (hasOverlap) {
                        throw ContractError.Conflict(message = C10ShiftLockLogic.CONFLICT_OVERLAP)
                    }
                }
                Triple(epochDay, hourKeys, lockRef to lockSnap.exists())
            }

            val nextLockVersion = target.lockVersion + 1L
            tx.update(
                targetRef,
                mapOf(
                    "status" to ShiftStatus.CLAIMED.name,
                    "assignedHelperUid" to uid,
                    "assignedHelperName" to resolvedHelper,
                    "claimedAt" to FieldValue.serverTimestamp(),
                    "lockVersion" to nextLockVersion,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )

            for ((epochDay, hourKeys, refAndExists) in lockWrites) {
                val (lockRef, exists) = refAndExists
                if (!exists) {
                    val createPayload = linkedMapOf<String, Any?>(
                        "uid" to uid,
                        "epochDay" to epochDay,
                        "lastClaimToken" to lockToken,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    for (hKey in hourKeys) createPayload[hKey] = lockToken
                    tx.set(lockRef, createPayload)
                } else {
                    val updatePayload = linkedMapOf<String, Any?>(
                        "lastClaimToken" to lockToken,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    for (hKey in hourKeys) updatePayload[hKey] = lockToken
                    tx.update(lockRef, updatePayload)
                }
            }

            val claimed = target.copy(
                assignedHelperUid = uid,
                assignedHelperName = resolvedHelper,
                status = ShiftStatus.CLAIMED,
                lockVersion = nextLockVersion,
            )
            appendEventInTransaction(
                tx = tx,
                profileId = profileId,
                engagementId = engagementId,
                eventType = SupportEventType.SHIFT_CLAIMED,
                title = "$resolvedHelper đã nhận ca ${claimed.timeWindowLabel()}",
                detail = "Ngày ${claimed.dayLabel}",
                actorUid = uid,
                actorName = resolvedHelper,
            )
            claimed
        }.await()
    }

    override fun observeSupportEvents(
        profileId: String,
        engagementId: String?,
    ): Flow<List<SupportEventItem>> = callbackFlow {
        if (profileId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read support events"))
            return@callbackFlow
        }

        val colRef = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_SUPPORT_EVENTS)
        val query = if (!engagementId.isNullOrBlank()) {
            colRef.whereEqualTo("engagementId", engagementId)
        } else {
            colRef
        }

        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(mapFirestoreError(error))
                return@addSnapshotListener
            }
            val items = snapshot?.documents
                ?.mapNotNull { it.toSupportEventItem(profileId) }
                ?.sortedWith(compareByDescending<Pair<Long, SupportEventItem>> { it.first }.thenBy { it.second.eventId })
                ?.map { it.second }
                .orEmpty()
            trySend(items)
        }
        awaitClose { registration.remove() }
    }

    override suspend fun postSupportEvent(
        profileId: String,
        engagementId: String?,
        eventType: SupportEventType,
        title: String,
        detail: String,
        actorName: String,
    ): Result<SupportEventItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedTitle = title.trim().take(160)
        if (profileId.isBlank() || trimmedTitle.isEmpty()) {
            throw ContractError.Forbidden("Profile ID and event title must not be blank")
        }
        val trimmedDetail = detail.trim().take(500)
        val resolvedActor = actorName.trim().ifBlank { currentActorDisplayName(uid) }
        val eventId = "ev-${UUID.randomUUID()}"

        firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_SUPPORT_EVENTS)
            .document(eventId)
            .set(
                linkedMapOf<String, Any?>(
                    "eventId" to eventId,
                    "profileId" to profileId,
                    "engagementId" to engagementId,
                    "eventType" to eventType.name,
                    "title" to trimmedTitle,
                    "detail" to trimmedDetail,
                    "actorAccountId" to uid,
                    "actorName" to resolvedActor,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        SupportEventItem(
            eventId = eventId,
            profileId = profileId,
            engagementId = engagementId,
            eventType = eventType,
            title = trimmedTitle,
            detail = trimmedDetail,
            actorAccountId = uid,
            actorName = resolvedActor,
            createdAtLabel = currentTimeLabel(),
        )
    }

    // ========================================================================
    // S22 / C22: Shared Care Assets, Single-Use QR Device Pairing & Revocation (#114)
    // ========================================================================

    override fun observeAssets(householdId: String): Flow<List<CareAssetItem>> = callbackFlow {
        if (householdId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read shared care assets"))
            return@callbackFlow
        }
        val reg = householdRef(householdId)
            .collection(COLLECTION_SHARED_ASSETS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                val list = snapshot?.documents
                    ?.mapNotNull { it.toCareAssetItem(householdId) }
                    ?.sortedBy { it.name }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun reserveAsset(
        assetId: String,
        borrowerName: String,
        startHour: Int,
        endHour: Int,
    ): Result<CareAssetItem> = reserveAsset(
        assetId = assetId,
        borrowerName = borrowerName,
        startHour = startHour,
        endHour = endHour,
        householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
    )

    override suspend fun reserveAsset(
        assetId: String,
        borrowerName: String,
        startHour: Int,
        endHour: Int,
        householdId: String,
    ): Result<CareAssetItem> = runFirestoreOp {
        requireSignedInUid()
        if (householdId.isBlank() || assetId.isBlank() || startHour !in 0..23 || endHour !in 1..24 || startHour >= endHour) {
            throw ContractError.Forbidden("Invalid reservation hour window")
        }
        val trimmedBorrower = borrowerName.trim().ifBlank { currentActorDisplayName(requireSignedInUid()) }
        val assetRef = householdRef(householdId).collection(COLLECTION_SHARED_ASSETS).document(assetId)

        firestore.runTransaction { tx ->
            val snap = tx.get(assetRef)
            if (!snap.exists()) throw ContractError.NotFound("Asset not found: $assetId")
            val existing = snap.toCareAssetItem(householdId)
                ?: throw ContractError.NotFound("Invalid asset document: $assetId")
            if (existing.status == CareAssetStatus.OUT_OF_SERVICE || existing.status == CareAssetStatus.NEEDS_CHECK) {
                throw ContractError.Busy("Asset is unavailable for reservation")
            }
            val overlaps = existing.reservations.any { slot ->
                C10ShiftLockLogic.intervalsOverlap(slot.startHour, slot.endHour, startHour, endHour)
            }
            if (overlaps) {
                throw ContractError.Conflict(message = "Asset reservation time overlaps")
            }
            val newSlot = AssetReservationSlot(
                reservationId = "res-${UUID.randomUUID()}",
                borrowerName = trimmedBorrower,
                startHour = startHour,
                endHour = endHour,
            )
            val nextStatus = if (existing.status == CareAssetStatus.AVAILABLE) {
                CareAssetStatus.RESERVED
            } else {
                existing.status
            }
            val updatedReservations = existing.reservations + newSlot
            tx.update(
                assetRef,
                mapOf(
                    "status" to nextStatus.name,
                    "reservations" to updatedReservations.map { it.toFirestoreMap() },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            existing.copy(status = nextStatus, reservations = updatedReservations)
        }.await()
    }

    override suspend fun checkInAssetByQr(
        qrCode: String,
        borrowerName: String,
    ): Result<CareAssetItem> = checkInAssetByQr(
        qrCode = qrCode,
        borrowerName = borrowerName,
        householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
    )

    override suspend fun checkInAssetByQr(
        qrCode: String,
        borrowerName: String,
        householdId: String,
    ): Result<CareAssetItem> = checkInAssetByQr(
        qrCode = qrCode,
        borrowerName = borrowerName,
        householdId = householdId,
        conditionNote = "",
        photoDocumentId = null,
        photoChecksumSha256 = null,
    )

    override suspend fun checkInAssetByQr(
        qrCode: String,
        borrowerName: String,
        householdId: String,
        conditionNote: String,
        photoDocumentId: String?,
        photoChecksumSha256: String?,
    ): Result<CareAssetItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedCode = qrCode.trim()
        val trimmedBorrower = borrowerName.trim().ifBlank { currentActorDisplayName(uid) }
        if (householdId.isBlank() || trimmedCode.isEmpty()) {
            throw ContractError.Forbidden("Household ID and QR code must not be blank")
        }
        val assetDocRef = findAssetRefByQr(householdId, trimmedCode)
            ?: throw ContractError.NotFound("Unknown asset QR code: $trimmedCode")

        val now = System.currentTimeMillis()
        val timeLabel = currentTimeLabel()
        val custodyId = "M-${UUID.randomUUID().toString().take(8).uppercase()}"
        val reportId = "cr-${UUID.randomUUID().toString().take(12)}"

        firestore.runTransaction { tx ->
            val snap = tx.get(assetDocRef)
            val existing = snap.toCareAssetItem(householdId)
                ?: throw ContractError.NotFound("Asset not found")
            if (existing.status == CareAssetStatus.OUT_OF_SERVICE || existing.status == CareAssetStatus.NEEDS_CHECK) {
                throw ContractError.Busy("Asset cannot be checked in while ${existing.status}")
            }
            if (existing.status == CareAssetStatus.IN_USE) {
                throw ContractError.Conflict(message = "Asset is already in use")
            }
            val nextNote = conditionNote.trim().ifEmpty { existing.conditionNote }
            val report = ConditionReportItem(
                reportId = reportId,
                assetId = existing.assetId,
                phase = ConditionReportPhase.CHECK_IN,
                conditionNote = nextNote,
                photoDocumentId = photoDocumentId?.takeIf { it.isNotBlank() },
                photoChecksumSha256 = photoChecksumSha256?.takeIf { it.isNotBlank() },
                actorName = trimmedBorrower,
                actorAccountId = uid,
                recordedAtLabel = timeLabel,
                recordedAtEpochMillis = now,
            )
            val updatedReports = (existing.conditionReports + report).takeLast(20)
            tx.update(
                assetDocRef,
                linkedMapOf<String, Any?>(
                    "status" to CareAssetStatus.IN_USE.name,
                    "currentHolderName" to trimmedBorrower,
                    "conditionNote" to nextNote,
                    "activeCustodyRecordId" to custodyId,
                    "conditionReports" to updatedReports.map { it.toFirestoreMap() },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            existing.copy(
                status = CareAssetStatus.IN_USE,
                currentHolderName = trimmedBorrower,
                conditionNote = nextNote,
                conditionReports = updatedReports,
                activeCustodyRecordId = custodyId,
            )
        }.await()
    }

    override suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
    ): Result<CareAssetItem> = returnAssetByQr(
        qrCode = qrCode,
        conditionNote = conditionNote,
        needsCheck = needsCheck,
        outOfService = outOfService,
        householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID,
        photoDocumentId = null,
        photoChecksumSha256 = null,
    )

    override suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
        householdId: String,
    ): Result<CareAssetItem> = returnAssetByQr(
        qrCode = qrCode,
        conditionNote = conditionNote,
        needsCheck = needsCheck,
        outOfService = outOfService,
        householdId = householdId,
        photoDocumentId = null,
        photoChecksumSha256 = null,
    )

    override suspend fun returnAssetByQr(
        qrCode: String,
        conditionNote: String,
        needsCheck: Boolean,
        outOfService: Boolean,
        householdId: String,
        photoDocumentId: String?,
        photoChecksumSha256: String?,
    ): Result<CareAssetItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val actorName = currentActorDisplayName(uid)
        val trimmedCode = qrCode.trim()
        if (householdId.isBlank() || trimmedCode.isEmpty()) {
            throw ContractError.Forbidden("Household ID and QR code must not be blank")
        }
        val assetDocRef = findAssetRefByQr(householdId, trimmedCode)
            ?: throw ContractError.NotFound("Unknown asset QR code: $trimmedCode")

        val now = System.currentTimeMillis()
        val timeLabel = currentTimeLabel()
        val reportId = "cr-${UUID.randomUUID().toString().take(12)}"

        firestore.runTransaction { tx ->
            val snap = tx.get(assetDocRef)
            val existing = snap.toCareAssetItem(householdId)
                ?: throw ContractError.NotFound("Asset not found")
            val canReturnOrReport = if (outOfService) {
                existing.status == CareAssetStatus.IN_USE || existing.status == CareAssetStatus.AVAILABLE
            } else {
                existing.status == CareAssetStatus.IN_USE
            }
            if (!canReturnOrReport) {
                throw ContractError.Conflict(message = "Asset ${existing.assetId} is not IN_USE (${existing.status})")
            }
            val nextStatus = when {
                outOfService -> CareAssetStatus.OUT_OF_SERVICE
                needsCheck -> CareAssetStatus.NEEDS_CHECK
                else -> CareAssetStatus.AVAILABLE
            }
            val nextNote = conditionNote.trim().ifEmpty { existing.conditionNote }
            val report = ConditionReportItem(
                reportId = reportId,
                assetId = existing.assetId,
                phase = ConditionReportPhase.RETURN,
                conditionNote = nextNote,
                photoDocumentId = photoDocumentId?.takeIf { it.isNotBlank() },
                photoChecksumSha256 = photoChecksumSha256?.takeIf { it.isNotBlank() },
                actorName = actorName,
                actorAccountId = uid,
                recordedAtLabel = timeLabel,
                recordedAtEpochMillis = now,
            )
            val updatedReports = (existing.conditionReports + report).takeLast(20)
            tx.update(
                assetDocRef,
                linkedMapOf<String, Any?>(
                    "status" to nextStatus.name,
                    "currentHolderName" to null,
                    "conditionNote" to nextNote,
                    "activeCustodyRecordId" to null,
                    "conditionReports" to updatedReports.map { it.toFirestoreMap() },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            existing.copy(
                status = nextStatus,
                currentHolderName = null,
                conditionNote = nextNote,
                conditionReports = updatedReports,
                activeCustodyRecordId = null,
            )
        }.await()
    }

    override fun observeActivePairToken(householdId: String): Flow<DevicePairTokenItem?> = callbackFlow {
        if (householdId.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to observe pairing token"))
            return@callbackFlow
        }
        val reg = householdRef(householdId)
            .collection(COLLECTION_DEVICE_PAIR_TOKENS)
            .whereEqualTo("status", DevicePairTokenStatus.ACTIVE.name)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    // Paired non-owner helpers do not list household pair tokens; emit null gracefully.
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        trySend(null)
                        return@addSnapshotListener
                    }
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                val now = System.currentTimeMillis()
                val latest = snapshot?.documents
                    ?.mapNotNull { it.toDevicePairTokenItem(householdId) }
                    ?.filter { it.status == DevicePairTokenStatus.ACTIVE && it.expiresAtEpochMillis > now }
                    ?.maxByOrNull { it.expiresAtEpochMillis }
                trySend(latest)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun createPairToken(
        householdId: String,
        ttlMinutes: Int,
    ): Result<DevicePairTokenItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val hId = householdId.trim()
        if (hId.isEmpty() || ttlMinutes !in 1..60) {
            throw ContractError.Forbidden("Invalid household ID or token TTL")
        }
        val hhRef = householdRef(hId)
        val hhSnap = hhRef.get(Source.SERVER).await()
        val ownerAccountId = hhSnap.getString("ownerAccountId")?.takeIf { it.isNotBlank() }
            ?: throw ContractError.NotFound("Household not found: $hId")
        if (ownerAccountId != uid) {
            throw ContractError.Forbidden("Only the household owner can generate pairing tokens")
        }

        val tokensCol = hhRef.collection(COLLECTION_DEVICE_PAIR_TOKENS)
        val existingActive = runCatching {
            tokensCol
                .whereEqualTo("status", DevicePairTokenStatus.ACTIVE.name)
                .get(Source.SERVER)
                .await()
                .documents
        }.getOrDefault(emptyList())

        val tokenId = "tok-${UUID.randomUUID()}"
        val pairCode = C22QrCodec.generatePairCode()
        val expiresAtMillis = System.currentTimeMillis() + ttlMinutes * 60_000L
        val expiresTimestamp = Timestamp(Date(expiresAtMillis))

        val batch = firestore.batch()
        // Revoke any lingering ACTIVE tokens so only the newly minted QR remains valid (matches FAKE).
        existingActive.forEach { oldDoc ->
            batch.update(
                oldDoc.reference,
                mapOf(
                    "status" to DevicePairTokenStatus.REVOKED.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }
        batch.set(
            tokensCol.document(tokenId),
            linkedMapOf<String, Any?>(
                "tokenId" to tokenId,
                "householdId" to hId,
                "ownerAccountId" to ownerAccountId,
                "createdByAccountId" to uid,
                "pairCode" to pairCode,
                "status" to DevicePairTokenStatus.ACTIVE.name,
                "expiresAt" to expiresTimestamp,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "consumedByAccountId" to null,
                "consumedDeviceId" to null,
            ),
        )
        batch.commit().await()

        DevicePairTokenItem(
            tokenId = tokenId,
            householdId = hId,
            pairCode = pairCode,
            qrPayload = C22QrCodec.encodePairPayload(hId, tokenId, pairCode),
            status = DevicePairTokenStatus.ACTIVE,
            expiresAtEpochMillis = expiresAtMillis,
            expiresAtLabel = formatTimeLabel(expiresAtMillis),
        )
    }

    override fun observePairedDevices(householdId: String): Flow<List<PairedDeviceItem>> = callbackFlow {
        if (householdId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to observe paired devices"))
            return@callbackFlow
        }

        val devicesCol = householdRef(householdId).collection(COLLECTION_DEVICES)
        var fallbackReg: ListenerRegistration? = null

        val primaryReg = devicesCol.addSnapshotListener { snapshot, error ->
            if (error != null) {
                if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && fallbackReg == null) {
                    // Paired non-owner device without SHARED_ASSETS grant listens strictly to its own records.
                    fallbackReg = devicesCol
                        .whereEqualTo("pairedAccountId", session.uid)
                        .addSnapshotListener { selfSnap, selfErr ->
                            if (selfErr != null) {
                                close(mapFirestoreError(selfErr))
                                return@addSnapshotListener
                            }
                            val ownDevices = selfSnap?.documents
                                ?.mapNotNull { it.toPairedDeviceItem(householdId) }
                                ?.sortedWith(compareByDescending<Pair<Long, PairedDeviceItem>> { it.first }.thenBy { it.second.deviceId })
                                ?.map { it.second }
                                .orEmpty()
                            trySend(ownDevices)
                        }
                    return@addSnapshotListener
                }
                close(mapFirestoreError(error))
                return@addSnapshotListener
            }
            val allDevices = snapshot?.documents
                ?.mapNotNull { it.toPairedDeviceItem(householdId) }
                ?.sortedWith(compareByDescending<Pair<Long, PairedDeviceItem>> { it.first }.thenBy { it.second.deviceId })
                ?.map { it.second }
                .orEmpty()
            trySend(allDevices)
        }

        awaitClose {
            primaryReg.remove()
            fallbackReg?.remove()
        }
    }

    override suspend fun pairDeviceByQr(
        rawQrPayload: String,
        deviceName: String,
        pairedDisplayName: String,
        fallbackHouseholdId: String,
    ): Result<PairedDeviceItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedDevice = deviceName.trim().take(80).ifBlank { "Android Device" }
        val trimmedDisplay = pairedDisplayName.trim().take(80).ifBlank { currentActorDisplayName(uid) }

        val parsed = C22QrCodec.parseQrCode(rawQrPayload)
        if (parsed is C22ScannedCode.ManualPairCode) {
            val hId = fallbackHouseholdId.trim()
            if (hId.isEmpty()) throw ContractError.Forbidden("Household ID is required for manual code")
            // Brand-new accounts (0 grants) cannot list device_pair_tokens directly; route manual code via backend.
            when (
                val remote = deviceRevokeClient.pairDevice(
                    householdId = hId,
                    tokenId = null,
                    pairCode = parsed.pairCode,
                    deviceName = trimmedDevice,
                    pairedDisplayName = trimmedDisplay,
                )
            ) {
                is RemoteDevicePairResult.Paired -> {
                    return@runFirestoreOp PairedDeviceItem(
                        deviceId = remote.deviceId,
                        householdId = remote.householdId,
                        ownerAccountId = remote.ownerAccountId,
                        deviceName = remote.deviceName,
                        pairedAccountId = remote.pairedAccountId.ifBlank { uid },
                        pairedDisplayName = remote.pairedDisplayName,
                        pairTokenId = remote.pairTokenId,
                        status = PairedDeviceStatus.ACTIVE,
                        pairedAtLabel = currentTimeLabel(),
                    )
                }
                is RemoteDevicePairResult.Failed -> throw remote.error
                RemoteDevicePairResult.NotConfigured -> {
                    throw ContractError.Forbidden("Manual pairing requires backend; please scan the QR code directly")
                }
            }
        }

        val pairToken = parsed as? C22ScannedCode.PairToken
            ?: throw ContractError.Forbidden("QR code is not a valid Glueck pairing token")

        val targetHouseholdId = pairToken.householdId
        val tokenId = pairToken.tokenId
        val expectedCode = pairToken.pairCode
        val hhRef = householdRef(targetHouseholdId)
        val tokenRef = hhRef.collection(COLLECTION_DEVICE_PAIR_TOKENS).document(tokenId)
        val deviceId = "dev-${UUID.randomUUID()}"
        val deviceRef = hhRef.collection(COLLECTION_DEVICES).document(deviceId)
        val grantId = "HOUSEHOLD__${targetHouseholdId}__${uid}"
        val grantRef = firestore.collection(COLLECTION_PROFILE_GRANTS).document(grantId)

        // Zero-grant safe transaction: reads ONLY the token + caller's own household grant slot
        // (NEVER reads households/{id}) and atomically grants HOUSEHOLD/SHARED_ASSETS bound to deviceId.
        firestore.runTransaction { tx ->
            val tokSnap = tx.get(tokenRef)
            if (!tokSnap.exists()) throw ContractError.NotFound("Pairing token not found")
            val ownerAccountId = tokSnap.getString("ownerAccountId")?.takeIf { it.isNotBlank() }
                ?: throw ContractError.NotFound("Pairing token is missing household owner metadata")
            val status = tokSnap.getString("status")
            if (status != DevicePairTokenStatus.ACTIVE.name) {
                throw ContractError.Conflict(message = "Pairing token has already been used or revoked")
            }
            val storedCode = tokSnap.getString("pairCode").orEmpty()
            if (!storedCode.equals(expectedCode, ignoreCase = true)) {
                throw ContractError.Forbidden("Pairing verification code mismatch")
            }
            val expiresAtMillis = tokSnap.readEpochMillis("expiresAt") ?: 0L
            if (System.currentTimeMillis() >= expiresAtMillis) {
                throw ContractError.Expired("Pairing token has expired")
            }

            val grantSnap = if (uid != ownerAccountId) tx.get(grantRef) else null

            tx.update(
                tokenRef,
                mapOf(
                    "status" to DevicePairTokenStatus.USED.name,
                    "consumedByAccountId" to uid,
                    "consumedDeviceId" to deviceId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            tx.set(
                deviceRef,
                linkedMapOf<String, Any?>(
                    "deviceId" to deviceId,
                    "householdId" to targetHouseholdId,
                    "ownerAccountId" to ownerAccountId,
                    "deviceName" to trimmedDevice,
                    "platform" to "android",
                    "pairedAccountId" to uid,
                    "pairedDisplayName" to trimmedDisplay,
                    "pairTokenId" to tokenId,
                    "status" to PairedDeviceStatus.ACTIVE.name,
                    "pairedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "revokedAt" to null,
                    "revokedByAccountId" to null,
                ),
            )

            if (uid != ownerAccountId && grantSnap != null) {
                val prevRev = if (grantSnap.exists()) grantSnap.getLong("revision") ?: 1L else 0L
                val prevExpiresTs = if (grantSnap.exists()) grantSnap.getTimestamp("expiresAt") else null
                val nowMs = System.currentTimeMillis()
                val isExistingActive = grantSnap.exists() &&
                    grantSnap.getString("status") == "ACTIVE" &&
                    (prevExpiresTs == null || prevExpiresTs.toDate().time > nowMs)

                val mergedScopes = linkedMapOf<String, List<String>>()
                if (isExistingActive) {
                    val rawScopes = grantSnap.get("scopes") as? Map<*, *>
                    rawScopes?.forEach { (k, v) ->
                        val key = k as? String ?: return@forEach
                        val actions = (v as? List<*>)?.mapNotNull { it as? String } ?: return@forEach
                        mergedScopes[key] = actions
                    }
                }
                val priorSharedActions: List<String> = if (isExistingActive) {
                    val existingSnap = (grantSnap.get("pairedPreviousSharedAssetsActions") as? List<*>)
                        ?.mapNotNull { it as? String }
                    existingSnap ?: mergedScopes["SHARED_ASSETS"].orEmpty()
                } else {
                    emptyList()
                }
                mergedScopes["SHARED_ASSETS"] = listOf("READ", "WRITE")

                val grantPayload = linkedMapOf<String, Any?>(
                    "targetType" to "HOUSEHOLD",
                    "profileId" to targetHouseholdId,
                    "ownerAccountId" to ownerAccountId,
                    "granteeAccountId" to uid,
                    "role" to (if (isExistingActive) grantSnap.getString("role") ?: "EXTERNAL_HELPER" else "EXTERNAL_HELPER"),
                    "status" to "ACTIVE",
                    "pairedDeviceId" to deviceId,
                    "pairedPreviousSharedAssetsActions" to priorSharedActions,
                    "effectiveFrom" to (if (isExistingActive) grantSnap.getTimestamp("effectiveFrom") ?: FieldValue.serverTimestamp() else FieldValue.serverTimestamp()),
                    "expiresAt" to (if (isExistingActive) prevExpiresTs else null),
                    "scopes" to mergedScopes,
                    "revision" to (prevRev + 1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (isExistingActive) {
                    grantSnap.getString("purpose")?.let { grantPayload["purpose"] = it }
                    grantSnap.getString("engagementId")?.let { grantPayload["engagementId"] = it }
                }
                if (grantSnap.exists()) {
                    tx.update(grantRef, grantPayload)
                } else {
                    tx.set(grantRef, grantPayload)
                }
            }

            PairedDeviceItem(
                deviceId = deviceId,
                householdId = targetHouseholdId,
                ownerAccountId = ownerAccountId,
                deviceName = trimmedDevice,
                pairedAccountId = uid,
                pairedDisplayName = trimmedDisplay,
                pairTokenId = tokenId,
                status = PairedDeviceStatus.ACTIVE,
                pairedAtLabel = currentTimeLabel(),
            )
        }.await()
    }

    override suspend fun revokePairedDevice(
        householdId: String,
        deviceId: String,
        reason: String,
    ): Result<PairedDeviceItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val hId = householdId.trim()
        val dId = deviceId.trim()
        if (hId.isEmpty() || dId.isEmpty()) {
            throw ContractError.Forbidden("Household ID and device ID must not be blank")
        }
        val cleanReason = reason.trim().take(160).ifEmpty { null }
        val deviceRef = householdRef(hId).collection(COLLECTION_DEVICES).document(dId)

        // Primary path: Render/Emulator standalone server POST /devices/revoke (atomic device + grant revoke,
        // self-healing on retry, device-scoped by default so other devices of same account remain signed in).
        var backendFailure: ContractError? = null
        when (val remote = deviceRevokeClient.revokeDevice(hId, dId, cleanReason, revokeAuthTokens = false)) {
            is RemoteDeviceRevokeResult.Revoked -> {
                val snap = deviceRef.get(Source.SERVER).await()
                return@runFirestoreOp snap.toPairedDeviceItem(hId)?.second
                    ?: PairedDeviceItem(
                        deviceId = dId,
                        householdId = hId,
                        ownerAccountId = uid,
                        deviceName = dId,
                        pairedAccountId = "",
                        pairedDisplayName = "",
                        pairTokenId = "",
                        status = PairedDeviceStatus.REVOKED,
                        pairedAtLabel = "--:--",
                        revokedAtLabel = currentTimeLabel(),
                        revocationReason = cleanReason,
                    )
            }
            is RemoteDeviceRevokeResult.Failed -> {
                if (remote.error is ContractError.Unauthenticated || remote.error is ContractError.Forbidden) {
                    throw remote.error
                }
                backendFailure = remote.error
            }
            RemoteDeviceRevokeResult.NotConfigured -> Unit
        }

        // Atomic self-healing fallback: household owner revokes BOTH device AND paired HOUSEHOLD grant
        // in one transaction. Non-owners cannot revoke grants directly -> fail explicitly instead of faking success.
        firestore.runTransaction { tx ->
            val devSnap = tx.get(deviceRef)
            if (!devSnap.exists()) throw ContractError.NotFound("Paired device not found: $dId")
            val existing = devSnap.toPairedDeviceItem(hId)?.second
                ?: throw ContractError.NotFound("Invalid paired device document: $dId")

            val isOwner = existing.ownerAccountId == uid
            val needsGrantRevoke = existing.pairedAccountId.isNotBlank() &&
                existing.pairedAccountId != existing.ownerAccountId

            if (needsGrantRevoke && !isOwner) {
                throw backendFailure ?: ContractError.Retryable("Device revocation server unavailable; please retry")
            }

            val grantRef = if (needsGrantRevoke) {
                firestore.collection(COLLECTION_PROFILE_GRANTS)
                    .document("HOUSEHOLD__${hId}__${existing.pairedAccountId}")
            } else {
                null
            }
            val grantSnap = grantRef?.let { tx.get(it) }

            if (existing.status != PairedDeviceStatus.REVOKED) {
                tx.update(
                    deviceRef,
                    linkedMapOf<String, Any?>(
                        "status" to PairedDeviceStatus.REVOKED.name,
                        "revokedAt" to FieldValue.serverTimestamp(),
                        "revokedByAccountId" to uid,
                        "revocationReason" to cleanReason,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            if (grantRef != null && grantSnap != null && grantSnap.exists()) {
                val grantStatus = grantSnap.getString("status")
                val boundDevice = grantSnap.getString("pairedDeviceId")
                val tiedToThisDevice = !boundDevice.isNullOrBlank() && boundDevice == dId
                if (tiedToThisDevice && grantStatus != "REVOKED" && grantStatus != "EXPIRED") {
                    val prevRev = grantSnap.getLong("revision") ?: 1L
                    val restoredScopes = linkedMapOf<String, List<String>>()
                    val rawScopes = grantSnap.get("scopes") as? Map<*, *>
                    rawScopes?.forEach { (k, v) ->
                        val key = k as? String ?: return@forEach
                        val actions = (v as? List<*>)?.mapNotNull { it as? String } ?: return@forEach
                        restoredScopes[key] = actions
                    }
                    val priorShared = (grantSnap.get("pairedPreviousSharedAssetsActions") as? List<*>)
                        ?.mapNotNull { it as? String }
                        .orEmpty()
                    if (priorShared.isNotEmpty()) {
                        restoredScopes["SHARED_ASSETS"] = priorShared
                    } else {
                        restoredScopes.remove("SHARED_ASSETS")
                    }

                    if (restoredScopes.isNotEmpty()) {
                        tx.update(
                            grantRef,
                            linkedMapOf<String, Any?>(
                                "scopes" to restoredScopes,
                                "pairedDeviceId" to null,
                                "pairedPreviousSharedAssetsActions" to null,
                                "revision" to (prevRev + 1L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    } else {
                        tx.update(
                            grantRef,
                            mapOf(
                                "status" to "REVOKED",
                                "revision" to (prevRev + 1L),
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                }
            }

            existing.copy(
                status = PairedDeviceStatus.REVOKED,
                revokedAtLabel = existing.revokedAtLabel ?: currentTimeLabel(),
                revocationReason = cleanReason ?: existing.revocationReason,
            )
        }.await()
    }

    // ========================================================================
    // S23 / C23: Two-Party Shift Replacements & Atomic C10 Shift Handover (#114)
    // ========================================================================

    override fun observeReplacements(
        profileId: String,
        scopedEngagementId: String?,
    ): Flow<List<ShiftReplacementItem>> = callbackFlow {
        if (profileId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read shift replacements"))
            return@callbackFlow
        }
        val col = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_SHIFT_REPLACEMENTS)
        val query = if (!scopedEngagementId.isNullOrBlank()) {
            col.whereEqualTo("engagementId", scopedEngagementId)
        } else {
            col
        }
        val reg = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(mapFirestoreError(error))
                return@addSnapshotListener
            }
            val items = snapshot?.documents
                ?.mapNotNull { it.toShiftReplacementItem(profileId) }
                ?.sortedWith(compareByDescending<Pair<Long, ShiftReplacementItem>> { it.first }.thenBy { it.second.requestId })
                ?.map { it.second }
                .orEmpty()
            trySend(items)
        }
        awaitClose { reg.remove() }
    }

    override fun observeReplacement(requestId: String): Flow<ShiftReplacementItem?> =
        observeReplacement(requestId, FakeAccessChecker.DEFAULT_PROFILE_ID)

    override fun observeReplacement(
        requestId: String,
        profileId: String,
    ): Flow<ShiftReplacementItem?> = callbackFlow {
        if (profileId.isBlank() || requestId.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            close(ContractError.Unauthenticated("Sign in required to read shift replacement"))
            return@callbackFlow
        }
        val reg = replacementRef(profileId, requestId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(mapFirestoreError(error))
                return@addSnapshotListener
            }
            if (snapshot == null || !snapshot.exists()) {
                trySend(null)
            } else {
                trySend(snapshot.toShiftReplacementItem(profileId)?.second)
            }
        }
        awaitClose { reg.remove() }
    }

    override suspend fun createReplacementRequest(
        profileId: String,
        engagementId: String?,
        shiftId: String,
        shiftTimeLabel: String,
        originalHelperName: String,
        reason: String,
        handoffNote: String,
        scopePreview: String,
        pendingTasksCount: Int,
        candidates: List<ReplacementCandidate>,
        shiftDayLabel: String,
        shiftStartHour: Int,
        shiftEndHour: Int,
        originalHelperUid: String,
    ): Result<ShiftReplacementItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedShift = shiftId.trim()
        val trimmedTime = shiftTimeLabel.trim()
        val trimmedOriginal = originalHelperName.trim()
        val candidateAccountIds = candidates.mapNotNull { it.accountId.trim().takeIf { id -> id.isNotEmpty() } }.distinct()
        if (profileId.isBlank() || trimmedShift.isEmpty() || trimmedTime.isEmpty() || trimmedOriginal.isEmpty()) {
            throw ContractError.Forbidden("Missing required shift replacement fields")
        }
        if (candidates.isEmpty() || candidateAccountIds.isEmpty()) {
            throw ContractError.Forbidden("At least one replacement candidate with a verified account is required")
        }
        val requestId = "shift-req-${UUID.randomUUID()}"
        val trimmedReason = reason.trim()
        val trimmedNote = handoffNote.trim()
        val trimmedScope = scopePreview.trim()
        val safePending = pendingTasksCount.coerceAtLeast(0)
        val cleanOrigUid = originalHelperUid.trim().ifBlank { null }
        val cleanDay = shiftDayLabel.trim()

        replacementRef(profileId, requestId)
            .set(
                linkedMapOf<String, Any?>(
                    "requestId" to requestId,
                    "profileId" to profileId,
                    "engagementId" to engagementId,
                    "shiftId" to trimmedShift,
                    "shiftTimeLabel" to trimmedTime,
                    "shiftDayLabel" to cleanDay,
                    "shiftStartHour" to shiftStartHour,
                    "shiftEndHour" to shiftEndHour,
                    "originalHelperUid" to cleanOrigUid,
                    "originalHelperName" to trimmedOriginal,
                    "reason" to trimmedReason,
                    "handoffNote" to trimmedNote,
                    "scopePreview" to trimmedScope,
                    "pendingTasksCount" to safePending,
                    "status" to ReplacementStatus.OPEN.name,
                    "revision" to 1L,
                    "candidates" to candidates.map { it.toFirestoreMap() },
                    "candidateAccountIds" to candidateAccountIds,
                    "offeredCandidateId" to null,
                    "offeredCandidateUid" to null,
                    "offeredCandidateName" to null,
                    "confirmedReplacementUid" to null,
                    "confirmedReplacementName" to null,
                    "createdByAccountId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        ShiftReplacementItem(
            requestId = requestId,
            shiftId = trimmedShift,
            shiftTimeLabel = trimmedTime,
            originalHelperName = trimmedOriginal,
            reason = trimmedReason,
            handoffNote = trimmedNote,
            scopePreview = trimmedScope,
            pendingTasksCount = safePending,
            revision = 1L,
            status = ReplacementStatus.OPEN,
            candidates = candidates,
            confirmedReplacementName = null,
            profileId = profileId,
            engagementId = engagementId,
            shiftDayLabel = cleanDay,
            shiftStartHour = shiftStartHour,
            shiftEndHour = shiftEndHour,
            originalHelperUid = cleanOrigUid.orEmpty(),
            createdByAccountId = uid,
        )
    }

    override suspend fun inviteCandidate(
        requestId: String,
        candidateId: String,
        handoffNote: String,
        profileId: String,
    ): Result<ShiftReplacementItem> = runFirestoreOp {
        requireSignedInUid()
        val ref = replacementRef(profileId, requestId)
        firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) throw ContractError.NotFound("Replacement request not found: $requestId")
            val existing = snap.toShiftReplacementItem(profileId)?.second
                ?: throw ContractError.NotFound("Invalid replacement document: $requestId")
            if (existing.status != ReplacementStatus.OPEN) {
                throw ContractError.Forbidden("Can only invite candidates while request is OPEN")
            }
            val candidate = existing.candidates.firstOrNull { it.candidateId == candidateId }
                ?: throw ContractError.NotFound("Candidate not found: $candidateId")
            if (candidate.hasOverlapConflict) {
                throw ContractError.Conflict(message = "Candidate has a shift overlap")
            }
            val nextNote = handoffNote.trim().ifEmpty { existing.handoffNote }
            val nextCandidates = existing.candidates.map {
                if (it.candidateId == candidateId) it.copy(invited = true) else it
            }
            val nextRevision = existing.revision + 1L
            tx.update(
                ref,
                linkedMapOf<String, Any?>(
                    "status" to ReplacementStatus.OPEN.name,
                    "handoffNote" to nextNote,
                    "candidates" to nextCandidates.map { it.toFirestoreMap() },
                    "offeredCandidateId" to null,
                    "offeredCandidateUid" to null,
                    "offeredCandidateName" to null,
                    "revision" to nextRevision,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            existing.copy(
                handoffNote = nextNote,
                candidates = nextCandidates,
                revision = nextRevision,
            )
        }.await()
    }

    override suspend fun recordCandidateOffer(
        requestId: String,
        candidateId: String,
    ): Result<ShiftReplacementItem> = recordCandidateOffer(
        requestId = requestId,
        candidateId = candidateId,
        handoffNote = "",
        profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
    )

    override suspend fun recordCandidateOffer(
        requestId: String,
        candidateId: String,
        handoffNote: String,
    ): Result<ShiftReplacementItem> = recordCandidateOffer(
        requestId = requestId,
        candidateId = candidateId,
        handoffNote = handoffNote,
        profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
    )

    override suspend fun recordCandidateOffer(
        requestId: String,
        candidateId: String,
        handoffNote: String,
        profileId: String,
    ): Result<ShiftReplacementItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val ref = replacementRef(profileId, requestId)
        firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) throw ContractError.NotFound("Replacement request not found: $requestId")
            val existing = snap.toShiftReplacementItem(profileId)?.second
                ?: throw ContractError.NotFound("Invalid replacement document: $requestId")
            if (existing.status != ReplacementStatus.OPEN) {
                throw ContractError.Forbidden("Replacement request is not open for offers")
            }
            val candidate = existing.candidates.firstOrNull { it.candidateId == candidateId }
                ?: throw ContractError.NotFound("Candidate not found: $candidateId")
            if (candidate.accountId.isBlank() || candidate.accountId != uid) {
                throw ContractError.Forbidden("Only the invited candidate account may accept this replacement offer")
            }
            if (uid == existing.createdByAccountId || uid == existing.originalHelperUid) {
                throw ContractError.Forbidden("Requester or original shift holder cannot accept on candidate's behalf")
            }
            if (candidate.hasOverlapConflict) {
                throw ContractError.Conflict(message = "Candidate has a shift overlap")
            }

            // Atomically reserve candidate's per-day shift lock slots when backed by a real C10 shift.
            val engId = existing.engagementId?.takeIf { it.isNotBlank() }
            val shiftRef = engId?.let { engagementRef(profileId, it).collection(COLLECTION_SHIFTS).document(existing.shiftId) }
            val shiftSnap = shiftRef?.let { tx.get(it) }
            val dayLabel = shiftSnap?.getString("dayLabel")?.takeIf { it.isNotBlank() } ?: existing.shiftDayLabel
            val startHour = shiftSnap?.getLong("startHour")?.toInt() ?: existing.shiftStartHour
            val endHour = shiftSnap?.getLong("endHour")?.toInt() ?: existing.shiftEndHour

            if (engId != null && shiftSnap != null && shiftSnap.exists() && dayLabel.isNotBlank()) {
                val slices = buildShiftLockSlices(dayLabel, startHour, endHour)
                val lockToken = "${profileId}/${engId}/${existing.shiftId}"
                val offerClaimToken = "${lockToken}/${existing.requestId}"
                val lockRefsAndSnaps = slices.map { slice ->
                    val lockRef = userShiftDayLocksCol(uid).document(slice.epochDay.toString())
                    Triple(slice, lockRef, tx.get(lockRef))
                }
                lockRefsAndSnaps.forEach { (slice, _, lockSnap) ->
                    if (lockSnap.exists()) {
                        slice.hours.forEach { hour ->
                            if (!lockSnap.getString("h$hour").isNullOrBlank()) {
                                throw ContractError.Conflict(message = "Candidate already has a shift at hour $hour")
                            }
                        }
                    }
                }
                lockRefsAndSnaps.forEach { (slice, lockRef, lockSnap) ->
                    val payload = linkedMapOf<String, Any>(
                        "uid" to uid,
                        "epochDay" to slice.epochDay,
                        "lastClaimToken" to offerClaimToken,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    slice.hours.forEach { hour -> payload["h$hour"] = lockToken }
                    if (lockSnap.exists()) {
                        tx.update(lockRef, payload)
                    } else {
                        tx.set(lockRef, payload)
                    }
                }
            }

            val nextNote = handoffNote.trim().ifEmpty { existing.handoffNote }
            val nextCandidates = existing.candidates.map {
                if (it.candidateId == candidateId) it.copy(offered = true, invited = true) else it.copy(offered = false)
            }
            val nextRevision = existing.revision + 1L
            tx.update(
                ref,
                linkedMapOf<String, Any?>(
                    "status" to ReplacementStatus.OFFER_RECEIVED.name,
                    "handoffNote" to nextNote,
                    "candidates" to nextCandidates.map { it.toFirestoreMap() },
                    "offeredCandidateId" to candidate.candidateId,
                    "offeredCandidateUid" to uid,
                    "offeredCandidateName" to candidate.displayName,
                    "revision" to nextRevision,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            existing.copy(
                status = ReplacementStatus.OFFER_RECEIVED,
                handoffNote = nextNote,
                candidates = nextCandidates,
                offeredCandidateId = candidate.candidateId,
                offeredCandidateUid = uid,
                offeredCandidateName = candidate.displayName,
                revision = nextRevision,
            )
        }.await()
    }

    override suspend fun declineCandidateOffer(
        requestId: String,
        candidateId: String,
        profileId: String,
    ): Result<ShiftReplacementItem> = runFirestoreOp {
        requireSignedInUid()
        val ref = replacementRef(profileId, requestId)
        firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) throw ContractError.NotFound("Replacement request not found: $requestId")
            val existing = snap.toShiftReplacementItem(profileId)?.second
                ?: throw ContractError.NotFound("Invalid replacement document: $requestId")
            if (existing.status != ReplacementStatus.OFFER_RECEIVED) {
                throw ContractError.Forbidden("No active candidate offer to decline")
            }
            if (existing.candidates.none { it.candidateId == candidateId }) {
                throw ContractError.NotFound("Candidate not found: $candidateId")
            }

            val engId = existing.engagementId?.takeIf { it.isNotBlank() }
            val offeredUid = existing.offeredCandidateUid?.takeIf { it.isNotBlank() }
            val shiftRef = engId?.let { engagementRef(profileId, it).collection(COLLECTION_SHIFTS).document(existing.shiftId) }
            val shiftSnap = shiftRef?.let { tx.get(it) }
            val dayLabel = shiftSnap?.getString("dayLabel")?.takeIf { it.isNotBlank() } ?: existing.shiftDayLabel
            val startHour = shiftSnap?.getLong("startHour")?.toInt() ?: existing.shiftStartHour
            val endHour = shiftSnap?.getLong("endHour")?.toInt() ?: existing.shiftEndHour

            val nextCandidates = existing.candidates.map {
                if (it.candidateId == candidateId) it.copy(offered = false) else it
            }
            val nextRevision = existing.revision + 1L
            tx.update(
                ref,
                linkedMapOf<String, Any?>(
                    "status" to ReplacementStatus.OPEN.name,
                    "candidates" to nextCandidates.map { it.toFirestoreMap() },
                    "offeredCandidateId" to null,
                    "offeredCandidateUid" to null,
                    "offeredCandidateName" to null,
                    "revision" to nextRevision,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )

            if (engId != null && offeredUid != null && dayLabel.isNotBlank()) {
                buildShiftLockSlices(dayLabel, startHour, endHour).forEach { slice ->
                    val lockRef = userShiftDayLocksCol(offeredUid).document(slice.epochDay.toString())
                    val releaseMap = linkedMapOf<String, Any>(
                        "releaseProfileId" to profileId,
                        "releaseEngagementId" to engId,
                        "releaseShiftId" to existing.shiftId,
                        "releaseReplacementId" to existing.requestId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    slice.hours.forEach { hour -> releaseMap["h$hour"] = FieldValue.delete() }
                    tx.update(lockRef, releaseMap)
                }
            }

            existing.copy(
                status = ReplacementStatus.OPEN,
                candidates = nextCandidates,
                offeredCandidateId = null,
                offeredCandidateUid = null,
                offeredCandidateName = null,
                revision = nextRevision,
            )
        }.await()
    }

    override suspend fun confirmReplacement(
        requestId: String,
        candidateId: String,
        expectedRevision: Long,
    ): Result<ShiftReplacementItem> = confirmReplacement(
        requestId = requestId,
        candidateId = candidateId,
        expectedRevision = expectedRevision,
        profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
    )

    override suspend fun confirmReplacement(
        requestId: String,
        candidateId: String,
        expectedRevision: Long,
        profileId: String,
    ): Result<ShiftReplacementItem> = confirmReplacement(
        requestId = requestId,
        candidateId = candidateId,
        expectedRevision = expectedRevision,
        profileId = profileId,
        pendingTaskTitles = emptyList(),
    )

    override suspend fun confirmReplacement(
        requestId: String,
        candidateId: String,
        expectedRevision: Long,
        profileId: String,
        pendingTaskTitles: List<String>,
    ): Result<ShiftReplacementItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val actorName = currentActorDisplayName(uid)
        val ref = replacementRef(profileId, requestId)

        val confirmed = firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) throw ContractError.NotFound("Replacement request not found: $requestId")
            val existing = snap.toShiftReplacementItem(profileId)?.second
                ?: throw ContractError.NotFound("Invalid replacement document: $requestId")
            if (existing.status == ReplacementStatus.REPLACED || existing.status == ReplacementStatus.CANCELED) {
                throw ContractError.Forbidden("Replacement already finalized")
            }
            if (existing.revision != expectedRevision) {
                throw ContractError.Conflict(
                    serverRevision = existing.revision,
                    message = "Stale replacement revision",
                )
            }
            val candidate = existing.candidates.firstOrNull { it.candidateId == candidateId }
                ?: throw ContractError.NotFound("Candidate not found: $candidateId")
            if (!candidate.offered || existing.offeredCandidateUid.isNullOrBlank()) {
                throw ContractError.Forbidden("Candidate must accept offer before commit")
            }
            if (candidate.accountId != existing.offeredCandidateUid || uid == existing.offeredCandidateUid) {
                throw ContractError.Forbidden("Only the requester/owner may confirm the accepted candidate")
            }
            if (candidate.hasOverlapConflict) {
                throw ContractError.Conflict(message = "Candidate has a shift overlap")
            }

            val engId = existing.engagementId?.takeIf { it.isNotBlank() }
            val shiftRef = engId?.let { engagementRef(profileId, it).collection(COLLECTION_SHIFTS).document(existing.shiftId) }
            val shiftSnap = shiftRef?.let { tx.get(it) }

            val nextRevision = existing.revision + 1L
            tx.update(
                ref,
                linkedMapOf<String, Any?>(
                    "status" to ReplacementStatus.REPLACED.name,
                    "confirmedReplacementUid" to existing.offeredCandidateUid,
                    "confirmedReplacementName" to existing.offeredCandidateName,
                    "revision" to nextRevision,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )

            // Atomically transfer C10 shift ownership & release old helper's per-day hour locks.
            if (engId != null && shiftRef != null && shiftSnap != null && shiftSnap.exists()) {
                val oldHelperUid = shiftSnap.getString("assignedHelperUid")?.takeIf { it.isNotBlank() }
                val prevLockVersion = shiftSnap.getLong("lockVersion") ?: 1L
                val dayLabel = shiftSnap.getString("dayLabel").orEmpty()
                val startHour = shiftSnap.getLong("startHour")?.toInt() ?: existing.shiftStartHour
                val endHour = shiftSnap.getLong("endHour")?.toInt() ?: existing.shiftEndHour

                tx.update(
                    shiftRef,
                    linkedMapOf<String, Any?>(
                        "status" to ShiftStatus.CLAIMED.name,
                        "assignedHelperUid" to existing.offeredCandidateUid,
                        "assignedHelperName" to existing.offeredCandidateName,
                        "replacementRequestId" to existing.requestId,
                        "claimedAt" to FieldValue.serverTimestamp(),
                        "lockVersion" to (prevLockVersion + 1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )

                if (oldHelperUid != null && oldHelperUid != existing.offeredCandidateUid && dayLabel.isNotBlank()) {
                    buildShiftLockSlices(dayLabel, startHour, endHour).forEach { slice ->
                        val oldLockRef = userShiftDayLocksCol(oldHelperUid).document(slice.epochDay.toString())
                        val releaseMap = linkedMapOf<String, Any>(
                            "releaseProfileId" to profileId,
                            "releaseEngagementId" to engId,
                            "releaseShiftId" to existing.shiftId,
                            "releaseReplacementId" to existing.requestId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                        slice.hours.forEach { hour -> releaseMap["h$hour"] = FieldValue.delete() }
                        tx.update(oldLockRef, releaseMap)
                    }
                }
            }

            existing.copy(
                status = ReplacementStatus.REPLACED,
                confirmedReplacementUid = existing.offeredCandidateUid,
                confirmedReplacementName = existing.offeredCandidateName,
                revision = nextRevision,
            )
        }.await()

        // Sync append-only C23 shift handover log (with unfinished C09 tasks) into S09 handoffs.
        val summary = C23ShiftReplacementLogic.buildReplacementHandoffSummary(
            shiftTimeLabel = confirmed.shiftTimeLabel,
            originalHelperName = confirmed.originalHelperName,
            replacementHelperName = confirmed.confirmedReplacementName.orEmpty(),
            handoffNote = confirmed.handoffNote,
            pendingTaskTitles = pendingTaskTitles,
        )
        val handoffResult = createAndSendHandoff(
            profileId = profileId,
            authorName = actorName,
            summary = summary,
            sourceReference = "C23 · ${confirmed.shiftId}",
            attachedSourceIds = listOf("c23:${confirmed.requestId}"),
        )

        confirmed.copy(handoffSyncWarning = handoffResult.isFailure)
    }

    override suspend fun markReplacementUnfilled(requestId: String): Result<ShiftReplacementItem> =
        markReplacementUnfilled(requestId, FakeAccessChecker.DEFAULT_PROFILE_ID)

    override suspend fun markReplacementUnfilled(
        requestId: String,
        profileId: String,
    ): Result<ShiftReplacementItem> =
        transitionReplacementReleasingOfferLock(requestId, profileId, ReplacementStatus.UNFILLED)

    override suspend fun cancelReplacement(requestId: String): Result<ShiftReplacementItem> =
        cancelReplacement(requestId, FakeAccessChecker.DEFAULT_PROFILE_ID)

    override suspend fun cancelReplacement(
        requestId: String,
        profileId: String,
    ): Result<ShiftReplacementItem> =
        transitionReplacementReleasingOfferLock(requestId, profileId, ReplacementStatus.CANCELED)

    /**
     * Transitions a non-finalized replacement request to [targetStatus] (UNFILLED or CANCELED),
     * atomically releasing any pending candidate day-lock reservation when leaving OFFER_RECEIVED.
     */
    private suspend fun transitionReplacementReleasingOfferLock(
        requestId: String,
        profileId: String,
        targetStatus: ReplacementStatus,
    ): Result<ShiftReplacementItem> = runFirestoreOp {
        requireSignedInUid()
        val ref = replacementRef(profileId, requestId)
        firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) throw ContractError.NotFound("Replacement request not found: $requestId")
            val existing = snap.toShiftReplacementItem(profileId)?.second
                ?: throw ContractError.NotFound("Invalid replacement document: $requestId")
            if (existing.status == ReplacementStatus.REPLACED || existing.status == ReplacementStatus.CANCELED) {
                throw ContractError.Forbidden("Replacement already finalized")
            }

            val hadOffer = existing.status == ReplacementStatus.OFFER_RECEIVED
            val engId = existing.engagementId?.takeIf { it.isNotBlank() }
            val offeredUid = existing.offeredCandidateUid?.takeIf { it.isNotBlank() }
            val shiftRef = if (hadOffer && engId != null) {
                engagementRef(profileId, engId).collection(COLLECTION_SHIFTS).document(existing.shiftId)
            } else {
                null
            }
            val shiftSnap = shiftRef?.let { tx.get(it) }
            val dayLabel = shiftSnap?.getString("dayLabel")?.takeIf { it.isNotBlank() } ?: existing.shiftDayLabel
            val startHour = shiftSnap?.getLong("startHour")?.toInt() ?: existing.shiftStartHour
            val endHour = shiftSnap?.getLong("endHour")?.toInt() ?: existing.shiftEndHour

            val nextCandidates = if (hadOffer) {
                existing.candidates.map { it.copy(offered = false) }
            } else {
                existing.candidates
            }
            val nextRevision = existing.revision + 1L
            val updatePayload = linkedMapOf<String, Any?>(
                "status" to targetStatus.name,
                "revision" to nextRevision,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (hadOffer) {
                updatePayload["candidates"] = nextCandidates.map { it.toFirestoreMap() }
                updatePayload["offeredCandidateId"] = null
                updatePayload["offeredCandidateUid"] = null
                updatePayload["offeredCandidateName"] = null
            }
            tx.update(ref, updatePayload)

            if (hadOffer && engId != null && offeredUid != null && dayLabel.isNotBlank()) {
                buildShiftLockSlices(dayLabel, startHour, endHour).forEach { slice ->
                    val lockRef = userShiftDayLocksCol(offeredUid).document(slice.epochDay.toString())
                    val releaseMap = linkedMapOf<String, Any>(
                        "releaseProfileId" to profileId,
                        "releaseEngagementId" to engId,
                        "releaseShiftId" to existing.shiftId,
                        "releaseReplacementId" to existing.requestId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    slice.hours.forEach { hour -> releaseMap["h$hour"] = FieldValue.delete() }
                    tx.update(lockRef, releaseMap)
                }
            }

            existing.copy(
                status = targetStatus,
                candidates = nextCandidates,
                offeredCandidateId = if (hadOffer) null else existing.offeredCandidateId,
                offeredCandidateUid = if (hadOffer) null else existing.offeredCandidateUid,
                offeredCandidateName = if (hadOffer) null else existing.offeredCandidateName,
                revision = nextRevision,
            )
        }.await()
    }

    private data class ShiftDayLockSlice(val epochDay: Long, val hours: List<Int>)

    private fun buildShiftLockSlices(dayLabel: String, startHour: Int, endHour: Int): List<ShiftDayLockSlice> {
        val parts = dayLabel.trim().split("-")
        if (parts.size != 3) return emptyList()
        val y = parts[0].toIntOrNull() ?: return emptyList()
        val m = parts[1].toIntOrNull() ?: return emptyList()
        val d = parts[2].toIntOrNull() ?: return emptyList()
        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(y, m - 1, d, 0, 0, 0)
        }
        val d0 = cal.timeInMillis / 86_400_000L
        val overnight = endHour <= startHour
        val day0End = if (overnight) 24 else endHour
        val slices = mutableListOf(ShiftDayLockSlice(d0, (startHour until day0End).toList()))
        if (overnight && endHour > 0) {
            slices.add(ShiftDayLockSlice(d0 + 1L, (0 until endHour).toList()))
        }
        return slices
    }

    private suspend fun findAssetRefByQr(householdId: String, qrCode: String): DocumentReference? {
        val snap = householdRef(householdId)
            .collection(COLLECTION_SHARED_ASSETS)
            .whereEqualTo("qrCode", qrCode)
            .limit(1)
            .get(Source.SERVER)
            .await()
        return snap.documents.firstOrNull()?.reference
    }

    private fun householdRef(householdId: String): DocumentReference =
        firestore.collection(COLLECTION_HOUSEHOLDS).document(householdId)

    private fun replacementRef(profileId: String, requestId: String): DocumentReference =
        firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_SHIFT_REPLACEMENTS)
            .document(requestId)

    private fun engagementRef(profileId: String, engagementId: String): DocumentReference =
        firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_ENGAGEMENTS)
            .document(engagementId)

    private fun userShiftDayLocksCol(uid: String) =
        firestore.collection(COLLECTION_USERS)
            .document(uid)
            .collection(COLLECTION_SHIFT_DAY_LOCKS)

    private fun resolveActorSideInTx(
        tx: Transaction,
        profileId: String,
        uid: String,
        ownerAccountId: String,
    ): String {
        if (uid == ownerAccountId) return C10ShiftLockLogic.SIDE_OWNER
        val grantId = "PROFILE__${profileId}__${uid}"
        val grantSnap = tx.get(firestore.collection(COLLECTION_PROFILE_GRANTS).document(grantId))
        return if (grantSnap.exists() && grantSnap.getString("role") == "EXTERNAL_HELPER") {
            C10ShiftLockLogic.SIDE_HELPER
        } else {
            C10ShiftLockLogic.SIDE_OWNER
        }
    }

    private fun appendEventInTransaction(
        tx: Transaction,
        profileId: String,
        engagementId: String?,
        eventType: SupportEventType,
        title: String,
        detail: String,
        actorUid: String,
        actorName: String,
    ) {
        val eventId = "ev-${UUID.randomUUID()}"
        val eventRef = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_SUPPORT_EVENTS)
            .document(eventId)
        tx.set(
            eventRef,
            linkedMapOf<String, Any?>(
                "eventId" to eventId,
                "profileId" to profileId,
                "engagementId" to engagementId,
                "eventType" to eventType.name,
                "title" to title.trim().take(160),
                "detail" to detail.trim().take(500),
                "actorAccountId" to actorUid,
                "actorName" to actorName.trim().ifBlank { actorUid },
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    private fun requireSignedInUid(): String {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            throw ContractError.Unauthenticated("Sign in required for care coordination")
        }
        return session.uid
    }

    private fun currentActorDisplayName(fallbackUid: String): String {
        val session = authRepository.currentSession.value
        return if (session.isSignedIn && session.displayName.isNotBlank()) session.displayName else fallbackUid
    }

    private inline fun <T> runFirestoreOp(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: ContractError) {
        Result.failure(error)
    } catch (error: FirebaseFirestoreException) {
        val causeContract = error.cause as? ContractError
        Result.failure(causeContract ?: mapFirestoreError(error))
    } catch (error: Exception) {
        val causeContract = error.cause as? ContractError
        Result.failure(causeContract ?: ContractError.Network(error.message ?: "Firestore care request failed"))
    }

    private fun mapFirestoreError(error: FirebaseFirestoreException): ContractError =
        when (error.code) {
            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                ContractError.Unauthenticated(error.message ?: "Unauthenticated")
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                ContractError.Forbidden(error.message ?: "Permission denied by Firestore Rules")
            FirebaseFirestoreException.Code.NOT_FOUND ->
                ContractError.NotFound(error.message ?: "Document not found")
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.FAILED_PRECONDITION,
                -> ContractError.Conflict(message = error.message ?: "Firestore conflict")
            else -> ContractError.Network(error.message ?: "Firestore network/service error")
        }

    private fun DocumentSnapshot.toCareTaskItem(profileId: String): Pair<Long, CareTaskItem>? {
        val title = getString("title") ?: return null
        val status = getString("status")?.let { raw -> CareTaskStatus.entries.firstOrNull { it.name == raw } }
            ?: CareTaskStatus.PENDING
        val createdAt = readEpochMillis("createdAt") ?: 0L
        return createdAt to CareTaskItem(
            taskId = id,
            profileId = getString("profileId") ?: profileId,
            title = title,
            assigneeName = getString("assigneeName").orEmpty().ifBlank { "—" },
            scheduledTimeLabel = getString("scheduledTimeLabel").orEmpty(),
            sourceLabel = getString("sourceLabel").orEmpty().ifBlank { "C09" },
            status = status,
        )
    }

    private fun DocumentSnapshot.toCareHandoffItem(profileId: String): Pair<Long, CareHandoffItem>? {
        val summary = getString("summary") ?: return null
        val status = getString("status")?.let { raw -> HandoffStatus.entries.firstOrNull { it.name == raw } }
            ?: HandoffStatus.SENT
        val createdAt = readEpochMillis("createdAt") ?: 0L
        return createdAt to CareHandoffItem(
            handoffId = id,
            profileId = getString("profileId") ?: profileId,
            authorName = getString("authorName").orEmpty().ifBlank { getString("authorAccountId").orEmpty() },
            summary = summary,
            sourceReference = getString("sourceReference").orEmpty().ifBlank { "C09" },
            status = status,
            acknowledgedBy = getString("acknowledgedBy"),
        )
    }

    private fun DocumentSnapshot.toHandoffAddendum(): Pair<Long, HandoffAddendum>? {
        val note = getString("note") ?: return null
        val createdAt = readEpochMillis("createdAt") ?: 0L
        return createdAt to HandoffAddendum(
            addendumId = id,
            authorName = getString("authorName").orEmpty().ifBlank { getString("authorAccountId").orEmpty() },
            note = note,
            createdAtLabel = getString("createdAtLabel").orEmpty().ifBlank { formatTimeLabel(createdAt) },
        )
    }

    private fun DocumentSnapshot.toSupportEngagementItem(profileId: String): SupportEngagementItem? {
        val helperName = getString("helperName") ?: return null
        val scopeSummary = getString("scopeSummary") ?: return null
        val periodLabel = getString("periodLabel") ?: return null
        val status = getString("status")?.let { raw -> EngagementStatus.entries.firstOrNull { it.name == raw } }
            ?: EngagementStatus.PROPOSED
        val revision = getLong("proposalRevision") ?: 1L
        return SupportEngagementItem(
            engagementId = getString("engagementId") ?: id,
            helperName = helperName,
            scopeSummary = scopeSummary,
            periodLabel = periodLabel,
            proposalRevision = revision,
            status = status,
            profileId = getString("profileId") ?: profileId,
            ownerAccountId = getString("ownerAccountId").orEmpty(),
            lastProposedByAccountId = getString("lastProposedByAccountId")
                ?: getString("createdByAccountId").orEmpty(),
            lastProposedSide = getString("lastProposedSide").orEmpty(),
            acceptedByAccountId = getString("acceptedByAccountId"),
            pendingScopeSummary = getString("pendingScopeSummary"),
        )
    }

    private fun DocumentSnapshot.toSupportShiftItem(
        engagementId: String,
        profileId: String,
    ): SupportShiftItem? {
        val dayLabel = getString("dayLabel") ?: return null
        val startHour = getLong("startHour")?.toInt() ?: return null
        val endHour = getLong("endHour")?.toInt() ?: return null
        val status = getString("status")?.let { raw -> ShiftStatus.entries.firstOrNull { it.name == raw } }
            ?: ShiftStatus.OPEN
        return SupportShiftItem(
            shiftId = getString("shiftId") ?: id,
            engagementId = getString("engagementId") ?: engagementId,
            dayLabel = dayLabel,
            startHour = startHour,
            endHour = endHour,
            assignedHelperName = getString("assignedHelperName"),
            status = status,
            assignedHelperUid = getString("assignedHelperUid"),
            lockVersion = getLong("lockVersion") ?: 1L,
            profileId = getString("profileId") ?: profileId,
        )
    }

    private fun DocumentSnapshot.toPersonalShiftClaim(): PersonalShiftClaim? {
        if (!exists() || getString("status") != "ACTIVE") return null
        val profileId = getString("profileId") ?: return null
        val engagementId = getString("engagementId") ?: return null
        val shiftId = getString("shiftId") ?: return null
        val dayLabel = getString("dayLabel") ?: return null
        val startHour = getLong("startHour")?.toInt() ?: return null
        val endHour = getLong("endHour")?.toInt() ?: return null
        val startEpochHour = getLong("startEpochHour") ?: return null
        val endEpochHour = getLong("endEpochHour") ?: return null
        return PersonalShiftClaim(
            claimId = getString("claimId") ?: id,
            profileId = profileId,
            engagementId = engagementId,
            shiftId = shiftId,
            dayLabel = dayLabel,
            startHour = startHour,
            endHour = endHour,
            startEpochHour = startEpochHour,
            endEpochHour = endEpochHour,
        )
    }

    private fun DocumentSnapshot.toSupportEventItem(profileId: String): Pair<Long, SupportEventItem>? {
        val title = getString("title") ?: return null
        val eventType = getString("eventType")?.let { raw ->
            SupportEventType.entries.firstOrNull { it.name == raw }
        } ?: SupportEventType.COMMUNITY_NOTE
        val createdAt = readEpochMillis("createdAt") ?: 0L
        return createdAt to SupportEventItem(
            eventId = getString("eventId") ?: id,
            profileId = getString("profileId") ?: profileId,
            engagementId = getString("engagementId"),
            eventType = eventType,
            title = title,
            detail = getString("detail").orEmpty(),
            actorAccountId = getString("actorAccountId").orEmpty(),
            actorName = getString("actorName").orEmpty().ifBlank { getString("actorAccountId").orEmpty() },
            createdAtLabel = formatTimeLabel(createdAt),
        )
    }

    private fun DocumentSnapshot.readEpochMillis(field: String): Long? =
        when (val raw = get(field)) {
            is Timestamp -> raw.toDate().time
            is Number -> raw.toLong()
            else -> null
        }

    private fun currentTimeLabel(): String = formatTimeLabel(System.currentTimeMillis())

    private fun formatTimeLabel(epochMillis: Long): String =
        if (epochMillis <= 0L) "--:--" else SimpleDateFormat("HH:mm", Locale.US).format(Date(epochMillis))

    private fun DocumentSnapshot.toCareAssetItem(householdId: String): CareAssetItem? {
        val name = getString("name") ?: return null
        val qrCode = getString("qrCode") ?: return null
        val status = getString("status")?.let { raw -> CareAssetStatus.entries.firstOrNull { it.name == raw } }
            ?: CareAssetStatus.AVAILABLE
        val reservations = (get("reservations") as? List<*>)
            ?.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val resId = map["reservationId"] as? String ?: return@mapNotNull null
                val borrower = map["borrowerName"] as? String ?: "—"
                val startH = (map["startHour"] as? Number)?.toInt() ?: return@mapNotNull null
                val endH = (map["endHour"] as? Number)?.toInt() ?: return@mapNotNull null
                AssetReservationSlot(resId, borrower, startH, endH)
            }
            .orEmpty()
        val assetIdVal = getString("assetId") ?: id
        val reports = (get("conditionReports") as? List<*>)
            ?.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val rId = map["reportId"] as? String ?: return@mapNotNull null
                val phase = (map["phase"] as? String)?.let { raw ->
                    ConditionReportPhase.entries.firstOrNull { it.name == raw }
                } ?: ConditionReportPhase.RETURN
                ConditionReportItem(
                    reportId = rId,
                    assetId = (map["assetId"] as? String) ?: assetIdVal,
                    phase = phase,
                    conditionNote = (map["conditionNote"] as? String).orEmpty(),
                    photoDocumentId = (map["photoDocumentId"] as? String)?.takeIf { it.isNotBlank() },
                    photoChecksumSha256 = (map["photoChecksumSha256"] as? String)?.takeIf { it.isNotBlank() },
                    actorName = (map["actorName"] as? String).orEmpty(),
                    actorAccountId = (map["actorAccountId"] as? String).orEmpty(),
                    recordedAtLabel = (map["recordedAtLabel"] as? String).orEmpty(),
                    recordedAtEpochMillis = (map["recordedAtEpochMillis"] as? Number)?.toLong() ?: 0L,
                )
            }
            .orEmpty()
        return CareAssetItem(
            assetId = assetIdVal,
            householdId = getString("householdId") ?: householdId,
            name = name,
            qrCode = qrCode,
            currentHolderName = getString("currentHolderName"),
            status = status,
            conditionNote = getString("conditionNote").orEmpty(),
            reservations = reservations,
            conditionReports = reports,
            activeCustodyRecordId = getString("activeCustodyRecordId")?.takeIf { it.isNotBlank() },
        )
    }

    private fun ConditionReportItem.toFirestoreMap(): Map<String, Any?> = linkedMapOf(
        "reportId" to reportId,
        "assetId" to assetId,
        "phase" to phase.name,
        "conditionNote" to conditionNote,
        "photoDocumentId" to photoDocumentId,
        "photoChecksumSha256" to photoChecksumSha256,
        "actorName" to actorName,
        "actorAccountId" to actorAccountId,
        "recordedAtLabel" to recordedAtLabel,
        "recordedAtEpochMillis" to recordedAtEpochMillis,
    )

    private fun DocumentSnapshot.toDevicePairTokenItem(householdId: String): DevicePairTokenItem? {
        val pairCode = getString("pairCode") ?: return null
        val tokenId = getString("tokenId") ?: id
        val hId = getString("householdId") ?: householdId
        val status = getString("status")?.let { raw -> DevicePairTokenStatus.entries.firstOrNull { it.name == raw } }
            ?: DevicePairTokenStatus.ACTIVE
        val expiresAt = readEpochMillis("expiresAt") ?: 0L
        return DevicePairTokenItem(
            tokenId = tokenId,
            householdId = hId,
            pairCode = pairCode,
            qrPayload = C22QrCodec.encodePairPayload(hId, tokenId, pairCode),
            status = status,
            expiresAtEpochMillis = expiresAt,
            expiresAtLabel = formatTimeLabel(expiresAt),
            consumedByAccountId = getString("consumedByAccountId"),
            consumedDeviceId = getString("consumedDeviceId"),
        )
    }

    private fun DocumentSnapshot.toPairedDeviceItem(householdId: String): Pair<Long, PairedDeviceItem>? {
        val deviceName = getString("deviceName") ?: return null
        val pairedAccountId = getString("pairedAccountId") ?: return null
        val status = getString("status")?.let { raw -> PairedDeviceStatus.entries.firstOrNull { it.name == raw } }
            ?: PairedDeviceStatus.ACTIVE
        val pairedAt = readEpochMillis("pairedAt") ?: 0L
        val revokedAt = readEpochMillis("revokedAt")
        return pairedAt to PairedDeviceItem(
            deviceId = getString("deviceId") ?: id,
            householdId = getString("householdId") ?: householdId,
            ownerAccountId = getString("ownerAccountId").orEmpty(),
            deviceName = deviceName,
            platform = getString("platform") ?: "android",
            pairedAccountId = pairedAccountId,
            pairedDisplayName = getString("pairedDisplayName").orEmpty().ifBlank { pairedAccountId },
            pairTokenId = getString("pairTokenId").orEmpty(),
            status = status,
            pairedAtLabel = formatTimeLabel(pairedAt),
            revokedAtLabel = revokedAt?.let { formatTimeLabel(it) },
            revocationReason = getString("revocationReason"),
        )
    }

    private fun DocumentSnapshot.toShiftReplacementItem(profileId: String): Pair<Long, ShiftReplacementItem>? {
        val shiftId = getString("shiftId") ?: return null
        val shiftTimeLabel = getString("shiftTimeLabel") ?: return null
        val originalHelperName = getString("originalHelperName") ?: return null
        val status = getString("status")?.let { raw -> ReplacementStatus.entries.firstOrNull { it.name == raw } }
            ?: ReplacementStatus.OPEN
        val updatedAt = readEpochMillis("updatedAt") ?: readEpochMillis("createdAt") ?: 0L
        val candidates = (get("candidates") as? List<*>)
            ?.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val cId = map["candidateId"] as? String ?: return@mapNotNull null
                val name = map["displayName"] as? String ?: return@mapNotNull null
                val overlap = map["hasOverlapConflict"] as? Boolean ?: false
                val offered = map["offered"] as? Boolean ?: false
                val accountId = (map["accountId"] as? String).orEmpty()
                val invited = map["invited"] as? Boolean ?: false
                ReplacementCandidate(cId, name, overlap, offered, accountId, invited)
            }
            .orEmpty()
        return updatedAt to ShiftReplacementItem(
            requestId = getString("requestId") ?: id,
            shiftId = shiftId,
            shiftTimeLabel = shiftTimeLabel,
            originalHelperName = originalHelperName,
            reason = getString("reason").orEmpty(),
            handoffNote = getString("handoffNote").orEmpty(),
            scopePreview = getString("scopePreview").orEmpty(),
            pendingTasksCount = getLong("pendingTasksCount")?.toInt() ?: 0,
            revision = getLong("revision") ?: 1L,
            status = status,
            candidates = candidates,
            confirmedReplacementName = getString("confirmedReplacementName"),
            profileId = getString("profileId") ?: profileId,
            engagementId = getString("engagementId"),
            shiftDayLabel = getString("shiftDayLabel").orEmpty(),
            shiftStartHour = getLong("shiftStartHour")?.toInt() ?: 14,
            shiftEndHour = getLong("shiftEndHour")?.toInt() ?: 18,
            originalHelperUid = getString("originalHelperUid").orEmpty(),
            createdByAccountId = getString("createdByAccountId").orEmpty(),
            offeredCandidateId = getString("offeredCandidateId"),
            offeredCandidateUid = getString("offeredCandidateUid"),
            offeredCandidateName = getString("offeredCandidateName"),
            confirmedReplacementUid = getString("confirmedReplacementUid"),
        )
    }

    private fun AssetReservationSlot.toFirestoreMap(): Map<String, Any> = mapOf(
        "reservationId" to reservationId,
        "borrowerName" to borrowerName,
        "startHour" to startHour,
        "endHour" to endHour,
    )

    private fun ReplacementCandidate.toFirestoreMap(): Map<String, Any> = mapOf(
        "candidateId" to candidateId,
        "displayName" to displayName,
        "hasOverlapConflict" to hasOverlapConflict,
        "offered" to offered,
        "accountId" to accountId,
        "invited" to invited,
    )

    private companion object {
        const val COLLECTION_HOUSEHOLDS = "households"
        const val COLLECTION_SHARED_ASSETS = "shared_assets"
        const val COLLECTION_DEVICE_PAIR_TOKENS = "device_pair_tokens"
        const val COLLECTION_DEVICES = "devices"
        const val COLLECTION_SHIFT_REPLACEMENTS = "shift_replacements"
        const val COLLECTION_PROFILES = "profiles"
        const val COLLECTION_USERS = "users"
        const val COLLECTION_CARE_TASKS = "care_tasks"
        const val COLLECTION_HANDOFFS = "handoffs"
        const val COLLECTION_ADDENDUMS = "addendums"
        const val COLLECTION_ENGAGEMENTS = "engagements"
        const val COLLECTION_SHIFTS = "shifts"
        const val COLLECTION_SUPPORT_EVENTS = "support_events"
        const val COLLECTION_SHIFT_DAY_LOCKS = "shift_day_locks"
        const val COLLECTION_PROFILE_GRANTS = "profile_grants"
    }
}
