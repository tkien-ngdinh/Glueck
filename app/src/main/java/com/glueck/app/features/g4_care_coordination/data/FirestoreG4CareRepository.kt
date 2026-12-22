package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.auth.AuthRepository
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
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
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
) : G4CareRepository {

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
        val snap = ref.get(Source.SERVER).await()
        if (!snap.exists()) {
            throw ContractError.NotFound("Task not found: $taskId")
        }
        val existing = snap.toCareTaskItem(profileId)?.second
            ?: throw ContractError.NotFound("Invalid task document: $taskId")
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

        ref.update(
            mapOf(
                "status" to nextStatus.name,
                "assigneeName" to nextAssignee,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        existing.copy(status = nextStatus, assigneeName = nextAssignee)
    }

    override suspend fun createAndSendHandoff(
        profileId: String,
        authorName: String,
        summary: String,
        sourceReference: String,
    ): Result<CareHandoffItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val trimmedSummary = summary.trim()
        if (profileId.isBlank() || trimmedSummary.isEmpty()) {
            throw ContractError.Forbidden("Profile ID and handoff summary must not be blank")
        }
        val handoffId = "handoff-${UUID.randomUUID()}"
        val resolvedAuthor = authorName.trim().ifBlank { uid }
        val resolvedSource = sourceReference.trim().ifBlank { "C09" }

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
        )
    }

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
        val snap = ref.get(Source.SERVER).await()
        if (!snap.exists()) {
            throw ContractError.NotFound("Handoff not found: $handoffId")
        }
        val existing = snap.toCareHandoffItem(profileId)?.second
            ?: throw ContractError.NotFound("Invalid handoff document: $handoffId")
        val resolvedReceiver = receiverName.trim().ifBlank { uid }

        ref.update(
            mapOf(
                "status" to HandoffStatus.ACKNOWLEDGED.name,
                "acknowledgedBy" to resolvedReceiver,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()

        existing.copy(status = HandoffStatus.ACKNOWLEDGED, acknowledgedBy = resolvedReceiver)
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

        val registration = firestore.collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_ENGAGEMENTS)
            .addSnapshotListener { snapshot, error ->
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

            val nextRevision = existing.proposalRevision + 1L
            val promotedScope = existing.pendingScopeSummary?.takeIf { it.isNotBlank() } ?: existing.scopeSummary
            tx.update(
                engRef,
                linkedMapOf<String, Any?>(
                    "status" to EngagementStatus.ACTIVE.name,
                    "scopeSummary" to promotedScope,
                    "pendingScopeSummary" to null,
                    "acceptedByAccountId" to uid,
                    "proposalRevision" to nextRevision,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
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

    override suspend fun closeEngagement(
        engagementId: String,
        profileId: String,
    ): Result<SupportEngagementItem> = runFirestoreOp {
        val uid = requireSignedInUid()
        val actorName = currentActorDisplayName(uid)
        val engRef = engagementRef(profileId, engagementId)
        val shiftRefs = engRef.collection(COLLECTION_SHIFTS)
            .get(Source.SERVER)
            .await()
            .documents
            .map { it.reference }

        firestore.runTransaction { tx ->
            val engSnap = tx.get(engRef)
            if (!engSnap.exists()) throw ContractError.NotFound("Engagement not found: $engagementId")
            val existing = engSnap.toSupportEngagementItem(profileId)
                ?: throw ContractError.NotFound("Invalid engagement document: $engagementId")
            if (existing.status == EngagementStatus.CLOSED) {
                return@runTransaction existing
            }

            // Read all shift snapshots before any write (owner does NOT read private helper day locks)
            val shiftSnapshots = shiftRefs.map { tx.get(it) }
            val hoursToReleaseByHelperDay = linkedMapOf<Pair<String, Long>, MutableSet<String>>()
            for (shiftSnap in shiftSnapshots) {
                val shift = shiftSnap.toSupportShiftItem(engagementId, profileId) ?: continue
                val helperUid = shift.assignedHelperUid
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

            val nextRevision = existing.proposalRevision + 1L
            tx.update(
                engRef,
                mapOf(
                    "status" to EngagementStatus.CLOSED.name,
                    "proposalRevision" to nextRevision,
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "closedAt" to FieldValue.serverTimestamp(),
                ),
            )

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

            // Atomically release every claimed helper's per-day hour slots belonging to this engagement
            for ((helperAndDay, hourKeys) in hoursToReleaseByHelperDay) {
                val (helperUid, epochDay) = helperAndDay
                val lockRef = userShiftDayLocksCol(helperUid).document(epochDay.toString())
                val releasePayload = linkedMapOf<String, Any?>(
                    "releaseProfileId" to profileId,
                    "releaseEngagementId" to engagementId,
                    "releaseShiftId" to null,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                for (hKey in hourKeys) {
                    releasePayload[hKey] = FieldValue.delete()
                }
                tx.update(lockRef, releasePayload)
            }

            appendEventInTransaction(
                tx = tx,
                profileId = profileId,
                engagementId = engagementId,
                eventType = SupportEventType.ENGAGEMENT_CLOSED,
                title = "Đã kết thúc đợt hỗ trợ",
                detail = "Hủy tự động các ca chưa hoàn tất và giải phóng lịch ca.",
                actorUid = uid,
                actorName = actorName,
            )

            existing.copy(status = EngagementStatus.CLOSED, proposalRevision = nextRevision)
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

    // --- Out-of-scope until #114 (S22/S23 fail closed in EMULATOR/FIREBASE) ---

    override fun observeAssets(householdId: String): Flow<List<CareAssetItem>> = emptyFlow()
    override suspend fun reserveAsset(assetId: String, borrowerName: String, startHour: Int, endHour: Int): Result<CareAssetItem> = notConfigured()
    override suspend fun checkInAssetByQr(qrCode: String, borrowerName: String): Result<CareAssetItem> = notConfigured()
    override suspend fun returnAssetByQr(qrCode: String, conditionNote: String, needsCheck: Boolean, outOfService: Boolean): Result<CareAssetItem> = notConfigured()

    override fun observeReplacement(requestId: String): Flow<ShiftReplacementItem?> = flowOf(null)
    override suspend fun recordCandidateOffer(requestId: String, candidateId: String): Result<ShiftReplacementItem> = notConfigured()
    override suspend fun confirmReplacement(requestId: String, candidateId: String, expectedRevision: Long): Result<ShiftReplacementItem> = notConfigured()
    override suspend fun markReplacementUnfilled(requestId: String): Result<ShiftReplacementItem> = notConfigured()
    override suspend fun cancelReplacement(requestId: String): Result<ShiftReplacementItem> = notConfigured()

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

    private fun <T> notConfigured(): Result<T> =
        Result.failure(ContractError.NotFound("Feature is outside C02/C09/C10 Firestore scope (scheduled in #114)"))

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

    private companion object {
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
