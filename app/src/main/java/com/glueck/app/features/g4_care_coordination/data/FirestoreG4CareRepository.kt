package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.ContractError
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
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
 * Cloud Firestore implementation of [G4CareRepository] for C09 (S09 Care Tasks & Append-Only Handoffs).
 *
 * Security invariants:
 * - Every read/write enforces backend Firestore Security Rules (`CARE_TASKS_HANDOFF` scope or profile owner).
 * - Handoffs are strictly append-only: updates only touch `status`, `acknowledgedBy`, `updatedAt`,
 *   and follow-up notes are written as immutable documents in `handoffs/{id}/addendums`.
 * - Out-of-scope S10/S22/S23 methods fail closed until their dedicated real-data tasks.
 */
@Singleton
class FirestoreG4CareRepository @Inject constructor(
    private val clients: G4FirebaseClients,
    private val authRepository: AuthRepository,
) : G4CareRepository {

    private val firestore: FirebaseFirestore
        get() = clients.firestore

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
                // Clean up addendum listeners for any handoff no longer present
                val removedIds = addendumRegistrations.keys.filter { it !in activeIds }
                for (removed in removedIds) {
                    addendumRegistrations.remove(removed)?.remove()
                    addendumsByHandoff.remove(removed)
                }
                // Attach addendum listener for each new handoff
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

        // Matches firestore.rules: authorAccountId == currentUid() && createdAt == request.time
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

        // Matches firestore.rules: affectedKeys().hasOnly(['status', 'acknowledgedBy', 'updatedAt'])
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

        // Strictly append-only subcollection document; original handoff summary is never mutated.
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

    // --- Out-of-scope for #78 (S10/S22/S23 fail closed in EMULATOR/FIREBASE) ---

    override fun observeEngagement(engagementId: String): Flow<SupportEngagementItem?> = flowOf(null)
    override fun observeShifts(engagementId: String): Flow<List<SupportShiftItem>> = emptyFlow()
    override suspend fun acceptEngagementProposal(engagementId: String, expectedRevision: Long): Result<SupportEngagementItem> = notConfigured()
    override suspend fun counterProposeEngagement(engagementId: String, updatedScopeSummary: String): Result<SupportEngagementItem> = notConfigured()
    override suspend fun closeEngagement(engagementId: String): Result<SupportEngagementItem> = notConfigured()
    override suspend fun claimShift(shiftId: String, helperName: String): Result<SupportShiftItem> = notConfigured()

    override fun observeAssets(householdId: String): Flow<List<CareAssetItem>> = emptyFlow()
    override suspend fun reserveAsset(assetId: String, borrowerName: String, startHour: Int, endHour: Int): Result<CareAssetItem> = notConfigured()
    override suspend fun checkInAssetByQr(qrCode: String, borrowerName: String): Result<CareAssetItem> = notConfigured()
    override suspend fun returnAssetByQr(qrCode: String, conditionNote: String, needsCheck: Boolean, outOfService: Boolean): Result<CareAssetItem> = notConfigured()

    override fun observeReplacement(requestId: String): Flow<ShiftReplacementItem?> = flowOf(null)
    override suspend fun recordCandidateOffer(requestId: String, candidateId: String): Result<ShiftReplacementItem> = notConfigured()
    override suspend fun confirmReplacement(requestId: String, candidateId: String, expectedRevision: Long): Result<ShiftReplacementItem> = notConfigured()
    override suspend fun markReplacementUnfilled(requestId: String): Result<ShiftReplacementItem> = notConfigured()
    override suspend fun cancelReplacement(requestId: String): Result<ShiftReplacementItem> = notConfigured()

    private fun <T> notConfigured(): Result<T> =
        Result.failure(ContractError.NotFound("Feature is outside #78 C02/C09 Firestore scope"))

    private fun requireSignedInUid(): String {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            throw ContractError.Unauthenticated("Sign in required for C09 care coordination")
        }
        return session.uid
    }

    private inline fun <T> runFirestoreOp(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: ContractError) {
        Result.failure(error)
    } catch (error: FirebaseFirestoreException) {
        Result.failure(mapFirestoreError(error))
    } catch (error: Exception) {
        Result.failure(ContractError.Network(error.message ?: "Firestore C09 request failed"))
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
        const val COLLECTION_CARE_TASKS = "care_tasks"
        const val COLLECTION_HANDOFFS = "handoffs"
        const val COLLECTION_ADDENDUMS = "addendums"
    }
}
