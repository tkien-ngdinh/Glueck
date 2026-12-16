package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.firestore.Source
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

internal data class CareHandoffSummaryItem(
    val itemId: String,
    val label: String,
    val value: String,
    val sourceNote: String,
)

internal interface CareHandoffSummaryProvider {
    suspend fun listCareSummaries(profileId: String): Result<List<CareHandoffSummaryItem>>
}

@Singleton
internal class FakeCareHandoffSummaryProvider @Inject constructor(
    private val authRepository: AuthRepository,
    private val accessChecker: AccessChecker,
) : CareHandoffSummaryProvider {

    override suspend fun listCareSummaries(profileId: String): Result<List<CareHandoffSummaryItem>> = g3Result {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        if (profileId.isBlank()) throw ContractError.Conflict(message = "Blank profile ID")
        if (session.activeProfileId != profileId) throw ContractError.Forbidden()

        accessChecker.checkAccess(session.uid, profileId, CareScope.CARE_TASKS_HANDOFF, CareAction.READ).getOrThrow()

        val current = authRepository.currentSession.value
        if (!current.isSignedIn || current.uid != session.uid || current.activeProfileId != profileId) {
            throw ContractError.Forbidden()
        }

        if (profileId != G3_DEMO_PROFILE) {
            emptyList()
        } else {
            listOf(
                CareHandoffSummaryItem(
                    itemId = "c09-task:task-demo-01",
                    label = "Việc chăm sóc · Nhắc đo huyết áp buổi sáng",
                    value = "DONE · Chị Mai (07:30)",
                    sourceNote = "C09 · CareTask",
                ),
                CareHandoffSummaryItem(
                    itemId = "c09-handoff:handoff-demo-01",
                    label = "Bàn giao ca · Anh Hùng",
                    value = "Đã uống thuốc sáng đầy đủ, ăn sáng nhẹ trước khi tái khám. (Đã xác nhận: Chị Mai)",
                    sourceNote = "C09 · Handoff",
                ),
            )
        }
    }
}

@Singleton
internal class LiveCareHandoffSummaryProvider @Inject constructor(
    private val firebase: G4FirebaseClients,
    private val access: G3Access,
) : CareHandoffSummaryProvider {

    override suspend fun listCareSummaries(profileId: String): Result<List<CareHandoffSummaryItem>> = g3Result {
        val target = access.currentTarget(profileId)
        access.require(target, CareScope.CARE_TASKS_HANDOFF, CareAction.READ)

        val profileDoc = firebase.firestore.collection("profiles").document(profileId)
        val tasksSnap = profileDoc.collection("care_tasks").get(Source.SERVER).await()
        val handoffsSnap = profileDoc.collection("handoffs").get(Source.SERVER).await()
        access.assertCurrent(target)

        val taskItems = tasksSnap.documents.mapNotNull { doc ->
            val title = doc.getString("title") ?: return@mapNotNull null
            val status = doc.getString("status").orEmpty().ifBlank { "PENDING" }
            val assignee = doc.getString("assigneeName").orEmpty().ifBlank { "—" }
            val timeLabel = doc.getString("scheduledTimeLabel").orEmpty()
            val sourceLabel = doc.getString("sourceLabel").orEmpty().ifBlank { "C09" }
            val timePart = if (timeLabel.isNotBlank()) " ($timeLabel)" else ""
            CareHandoffSummaryItem(
                itemId = "c09-task:${doc.id}",
                label = "Việc chăm sóc · $title",
                value = "$status · $assignee$timePart",
                sourceNote = "C09 · $sourceLabel",
            )
        }

        val handoffItems = handoffsSnap.documents.mapNotNull { doc ->
            val summary = doc.getString("summary") ?: return@mapNotNull null
            val author = doc.getString("authorName").orEmpty()
                .ifBlank { doc.getString("authorAccountId").orEmpty() }
                .ifBlank { "C09" }
            val status = doc.getString("status").orEmpty().ifBlank { "SENT" }
            val ackBy = doc.getString("acknowledgedBy")?.takeIf { it.isNotBlank() }
            val ackText = ackBy?.let { " · Đã xác nhận: $it" }.orEmpty()
            val sourceRef = doc.getString("sourceReference").orEmpty().ifBlank { "C09" }
            CareHandoffSummaryItem(
                itemId = "c09-handoff:${doc.id}",
                label = "Bàn giao ca · $author ($status)",
                value = "$summary$ackText",
                sourceNote = "C09 · $sourceRef",
            )
        }

        (taskItems + handoffItems).sortedBy { it.itemId }
    }
}
