package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.VisitSummary
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

@Singleton
internal class LiveVisitRepository @Inject constructor(
    private val firebase: G4FirebaseClients,
    private val access: G3Access,
) : VisitRepository {

    override suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary> =
        getVisit(profileId, visitId).map { it.toSummary() }

    override suspend fun listVisits(profileId: String): Result<List<VisitDetail>> = g3Result {
        val target = access.currentTarget(profileId)
        access.require(target, CareScope.VISITS_REPORTS, CareAction.READ)
        val snapshot = collection(target).get(Source.SERVER).await()
        access.assertCurrent(target)
        snapshot.documents
            .mapNotNull { it.toVisitDetail(profileId) }
            .sortedByDescending { it.scheduledAtEpochMillis }
    }

    override suspend fun getVisit(profileId: String, visitId: String): Result<VisitDetail> = g3Result {
        val target = access.currentTarget(profileId)
        access.require(target, CareScope.VISITS_REPORTS, CareAction.READ)
        if (visitId.isBlank()) throw ContractError.Conflict(message = "Blank visit ID")
        val doc = collection(target).document(visitId).get(Source.SERVER).await()
        access.assertCurrent(target)
        if (!doc.exists()) throw ContractError.NotFound("Visit not found on this profile")
        doc.toVisitDetail(profileId) ?: throw ContractError.NotFound("Visit payload invalid")
    }

    override suspend fun createVisit(profileId: String, draft: VisitDraft): Result<VisitDetail> = g3Result {
        val target = access.currentTarget(profileId)
        access.require(target, CareScope.VISITS_REPORTS, CareAction.WRITE)
        val cleanId = draft.visitId.trim()
        val cleanTitle = draft.title.trim()
        if (cleanId.isBlank() || cleanTitle.isBlank()) {
            throw ContractError.Conflict(message = "Visit ID and title are required")
        }
        val ref = collection(target).document(cleanId)
        val created = firebase.firestore.runTransaction { tx ->
            access.assertCurrent(target)
            val existing = tx.get(ref)
            if (existing.exists()) {
                val parsed = existing.toVisitDetail(profileId)
                if (parsed != null && parsed.title == cleanTitle && parsed.scheduledAtEpochMillis == draft.scheduledAtEpochMillis) {
                    return@runTransaction parsed
                }
                throw ContractError.Conflict(parsed?.revision, "Visit already exists")
            }
            val payload = mapOf(
                "profileId" to profileId,
                "visitId" to cleanId,
                "title" to cleanTitle,
                "companionName" to draft.companionName?.trim()?.takeIf { it.isNotEmpty() },
                "scheduledAtEpochMillis" to draft.scheduledAtEpochMillis,
                "status" to VisitStatus.PLANNED.name,
                "revision" to 1L,
                "checklist" to draft.checklist.map { mapOf("id" to it.id, "label" to it.label, "checked" to it.checked) },
                "questions" to draft.questions.filter { it.isNotBlank() },
                "postVisitSummary" to null,
                "prescriptionChanged" to false,
                "savedReportDocIds" to emptyList<Map<String, Any>>(),
                "linkedNoteDocIds" to emptyList<Map<String, Any>>(),
                "recordedByAccountId" to target.accountId,
                "recordedAt" to FieldValue.serverTimestamp(),
            )
            tx.set(ref, payload)
            VisitDetail(
                profileId = profileId,
                visitId = cleanId,
                title = cleanTitle,
                companionName = draft.companionName?.trim()?.takeIf { it.isNotEmpty() },
                scheduledAtEpochMillis = draft.scheduledAtEpochMillis,
                recordedAtEpochMillis = System.currentTimeMillis(),
                status = VisitStatus.PLANNED,
                revision = 1L,
                checklist = draft.checklist,
                questions = draft.questions.filter { it.isNotBlank() },
            )
        }.await()
        access.assertCurrent(target)
        created
    }

    override suspend fun updatePreparation(
        profileId: String,
        visitId: String,
        baseRevision: Long,
        update: VisitPreparationUpdate,
    ): Result<VisitDetail> = updateVisit(profileId, visitId, baseRevision) { existing ->
        if (update.title.isBlank()) throw ContractError.Conflict(message = "Blank visit title")
        existing.copy(
            title = update.title.trim(),
            companionName = update.companionName?.trim()?.takeIf { it.isNotEmpty() },
            scheduledAtEpochMillis = update.scheduledAtEpochMillis,
            status = update.status,
            revision = existing.revision + 1L,
            checklist = update.checklist,
            questions = update.questions.filter { it.isNotBlank() },
        )
    }

    override suspend fun recordVisitOutcome(
        profileId: String,
        visitId: String,
        baseRevision: Long,
        update: VisitPostRecordUpdate,
    ): Result<VisitDetail> = updateVisit(profileId, visitId, baseRevision) { existing ->
        if (update.postVisitSummary.isBlank()) throw ContractError.Conflict(message = "Visit outcome required")
        val notes = if (update.linkedNoteDocRef != null && update.linkedNoteDocRef !in existing.linkedNoteDocIds) {
            existing.linkedNoteDocIds + update.linkedNoteDocRef
        } else {
            existing.linkedNoteDocIds
        }
        existing.copy(
            status = VisitStatus.COMPLETED,
            revision = existing.revision + 1L,
            postVisitSummary = update.postVisitSummary.trim(),
            prescriptionChanged = update.prescriptionChanged,
            linkedNoteDocIds = notes,
        )
    }

    override suspend fun attachReportDocument(
        profileId: String,
        visitId: String,
        docRef: DocumentRevisionRef,
    ): Result<VisitDetail> = g3Result {
        val target = access.currentTarget(profileId)
        access.require(target, CareScope.VISITS_REPORTS, CareAction.WRITE)
        if (visitId.isBlank()) throw ContractError.Conflict(message = "Blank visit ID")
        val ref = collection(target).document(visitId)
        val result = firebase.firestore.runTransaction { tx ->
            access.assertCurrent(target)
            val snap = tx.get(ref)
            if (!snap.exists()) throw ContractError.NotFound("Visit not found")
            val existing = snap.toVisitDetail(profileId) ?: throw ContractError.NotFound("Visit invalid")
            if (docRef in existing.savedReportDocIds) return@runTransaction existing
            val next = existing.copy(
                revision = existing.revision + 1L,
                savedReportDocIds = existing.savedReportDocIds + docRef,
            )
            tx.update(
                ref,
                mapOf(
                    "revision" to next.revision,
                    "savedReportDocIds" to next.savedReportDocIds.map { mapOf("documentId" to it.documentId, "revision" to it.revision) },
                    "recordedAt" to FieldValue.serverTimestamp(),
                ),
            )
            next
        }.await()
        access.assertCurrent(target)
        result
    }

    private suspend fun updateVisit(
        profileId: String,
        visitId: String,
        baseRevision: Long,
        transform: (VisitDetail) -> VisitDetail,
    ): Result<VisitDetail> = g3Result {
        val target = access.currentTarget(profileId)
        access.require(target, CareScope.VISITS_REPORTS, CareAction.WRITE)
        if (visitId.isBlank()) throw ContractError.Conflict(message = "Blank visit ID")
        val ref = collection(target).document(visitId)
        val updated = firebase.firestore.runTransaction { tx ->
            access.assertCurrent(target)
            val snap = tx.get(ref)
            if (!snap.exists()) throw ContractError.NotFound("Visit not found")
            val existing = snap.toVisitDetail(profileId) ?: throw ContractError.NotFound("Visit invalid")
            if (existing.revision != baseRevision) {
                throw ContractError.Conflict(existing.revision, "Visit revision mismatch")
            }
            val next = transform(existing)
            tx.update(
                ref,
                mapOf(
                    "title" to next.title,
                    "companionName" to next.companionName,
                    "scheduledAtEpochMillis" to next.scheduledAtEpochMillis,
                    "status" to next.status.name,
                    "revision" to next.revision,
                    "checklist" to next.checklist.map { mapOf("id" to it.id, "label" to it.label, "checked" to it.checked) },
                    "questions" to next.questions,
                    "postVisitSummary" to next.postVisitSummary,
                    "prescriptionChanged" to next.prescriptionChanged,
                    "savedReportDocIds" to next.savedReportDocIds.map { mapOf("documentId" to it.documentId, "revision" to it.revision) },
                    "linkedNoteDocIds" to next.linkedNoteDocIds.map { mapOf("documentId" to it.documentId, "revision" to it.revision) },
                    "recordedByAccountId" to target.accountId,
                    "recordedAt" to FieldValue.serverTimestamp(),
                ),
            )
            next
        }.await()
        access.assertCurrent(target)
        updated
    }

    private fun collection(target: G3Target) =
        firebase.firestore.collection("profiles").document(target.profileId).collection("visits")

    private fun DocumentSnapshot.toVisitDetail(profileId: String): VisitDetail? {
        val title = getString("title") ?: return null
        val scheduledAt = getLong("scheduledAtEpochMillis") ?: return null
        val recordedAt = (get("recordedAt") as? Timestamp)?.toDate()?.time ?: scheduledAt
        val status = VisitStatus.entries.firstOrNull { it.name == getString("status") } ?: VisitStatus.PLANNED
        val revision = getLong("revision") ?: 1L
        val checklistRaw = get("checklist") as? List<*>
        val checklist = checklistRaw.orEmpty().mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val itemId = map["id"] as? String ?: return@mapNotNull null
            val label = map["label"] as? String ?: return@mapNotNull null
            val checked = map["checked"] as? Boolean ?: false
            VisitChecklistItem(itemId, label, checked)
        }
        val questions = (get("questions") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val reports = parseDocRefs(get("savedReportDocIds"))
        val notes = parseDocRefs(get("linkedNoteDocIds"))
        return VisitDetail(
            profileId = profileId,
            visitId = id,
            title = title,
            companionName = getString("companionName"),
            scheduledAtEpochMillis = scheduledAt,
            recordedAtEpochMillis = recordedAt,
            status = status,
            revision = revision,
            checklist = checklist,
            questions = questions,
            postVisitSummary = getString("postVisitSummary"),
            prescriptionChanged = getBoolean("prescriptionChanged") ?: false,
            savedReportDocIds = reports,
            linkedNoteDocIds = notes,
        )
    }

    private fun parseDocRefs(raw: Any?): List<DocumentRevisionRef> =
        (raw as? List<*>).orEmpty().mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val docId = map["documentId"] as? String ?: return@mapNotNull null
            val rev = (map["revision"] as? Number)?.toLong() ?: return@mapNotNull null
            DocumentRevisionRef(docId, rev)
        }
}
