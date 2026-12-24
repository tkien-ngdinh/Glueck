package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g4_care_coordination.data.GrantTargetType
import com.google.firebase.firestore.FieldValue
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

internal data class ProfileLink(val childProfileId: String, val birthEpochDay: Long)

internal data class DueDatePreview(
    val original: Long?,
    val proposed: Long,
    val originalPregnancyStart: Long?,
    val proposedPregnancyStart: Long,
)

internal fun previewDueDate(original: Long?, proposed: Long): DueDatePreview =
    DueDatePreview(original, proposed, original?.minus(280), proposed - 280)

internal class LiveMaternalLinks @Inject constructor(
    private val firebase: G4FirebaseClients,
    private val access: G3Access,
    private val checker: AccessChecker,
) {
    fun links(target: G3Target) = access.observe(target, CareScope.MATERNAL_CHILD) {
        records(target, "child_profile_links").serverSnapshots().map { snapshot ->
            if (snapshot == null) return@map UiState.Loading
            val links = snapshot.documents.mapNotNull { doc ->
                val day = doc.getLong("birthDay") ?: return@mapNotNull null
                if (checker.checkAccess(target.accountId, doc.id, CareScope.PROFILE_CORE, CareAction.READ).isFailure) {
                    return@mapNotNull null
                }
                ProfileLink(doc.id, day)
            }
            UiState.Success(links)
        }
    }

    suspend fun linkExisting(target: G3Target, link: ProfileLink): Result<Unit> = g3Result {
        val childId = link.childProfileId
        val today = localGoalDay(System.currentTimeMillis(), TimeZone.getDefault())
        if (childId.isBlank() || '/' in childId || childId == target.profileId || link.birthEpochDay !in -36_525..today) {
            throw ContractError.Conflict(message = "Invalid child profile link")
        }
        access.require(target, CareScope.MATERNAL_CHILD, CareAction.WRITE)
        checker.checkAccess(target.accountId, childId, CareScope.PROFILE_CORE, CareAction.WRITE).getOrThrow()
        val reference = records(target, "child_profile_links").document(childId)
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            val current = transaction.get(reference)
            val birthDay = link.birthEpochDay
            if (!current.exists()) {
                transaction.set(reference, mapOf(
                    "birthDay" to birthDay,
                    "recordedByAccountId" to target.accountId,
                    "createdAt" to FieldValue.serverTimestamp(),
                ))
            } else if (current.getLong("birthDay") != birthDay) {
                throw ContractError.Conflict(message = "Child profile already linked")
            }
        }.await()
        access.assertCurrent(target)
    }

    suspend fun createAndLink(
        target: G3Target,
        operationId: UUID,
        name: String,
        birthDay: Long,
    ): Result<Unit> = g3Result {
        val displayName = name.trim()
        val today = localGoalDay(System.currentTimeMillis(), TimeZone.getDefault())
        if (displayName.isEmpty() || displayName.length > 80 || birthDay !in -36_525..today) {
            throw ContractError.Conflict(message = "Invalid child profile")
        }
        access.require(target, CareScope.MATERNAL_CHILD, CareAction.WRITE)
        val profileId = "child-$operationId"
        val profile = firebase.firestore.collection("profiles").document(profileId)
        val link = records(target, "child_profile_links").document(profileId)
        val year = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = birthDay * DAY_MILLIS
        }.get(Calendar.YEAR)
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            val existing = transaction.get(profile)
            if (!existing.exists()) {
                transaction.set(profile, mapOf(
                    "ownerAccountId" to target.accountId,
                    "displayName" to displayName,
                    "birthYear" to year,
                    "revision" to 1L,
                    "updatedByAccountId" to target.accountId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ))
                transaction.set(link, mapOf(
                    "birthDay" to birthDay,
                    "recordedByAccountId" to target.accountId,
                    "createdAt" to FieldValue.serverTimestamp(),
                ))
            } else if (existing.getString("ownerAccountId") != target.accountId ||
                existing.getString("displayName") != displayName ||
                transaction.get(link).getLong("birthDay") != birthDay
            ) throw ContractError.Conflict(message = "Child profile operation already used")
        }.await()
        // C02 verifies ownership of the committed profile before creating its owner grant.
        // Repeating the same operation resumes here after an interrupted grant write.
        val grantId = GrantTargetType.buildGrantDocId(GrantTargetType.PROFILE, profileId, target.accountId)
        val grant = firebase.firestore.collection("profile_grants").document(grantId)
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            if (!transaction.get(grant).exists()) {
                transaction.set(grant, mapOf(
                    "targetType" to GrantTargetType.PROFILE.name,
                    "profileId" to profileId,
                    "ownerAccountId" to target.accountId,
                    "granteeAccountId" to target.accountId,
                    "role" to CareRole.OWNER.name,
                    "purpose" to "Child profile owner",
                    "status" to "ACTIVE",
                    "scopes" to CareScope.entries.filter { GrantTargetType.forScope(it) == GrantTargetType.PROFILE }
                        .associate { it.name to CareAction.entries.map(CareAction::name) },
                    "revision" to 1L,
                    "effectiveFrom" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ))
            }
        }.await()
        access.assertCurrent(target)
    }

    fun dueDate(target: G3Target) = access.observe(target, CareScope.MATERNAL_CHILD) {
        records(target, "pregnancy_settings").serverSnapshots().map { snapshot ->
            if (snapshot == null) return@map UiState.Loading
            val day = snapshot.documents.firstOrNull { it.id == "current" }?.getLong("dueDay")
            if (day == null) UiState.Empty else UiState.Success(day)
        }
    }

    suspend fun confirmDueDate(target: G3Target, preview: DueDatePreview): Result<Unit> = g3Result {
        access.require(target, CareScope.MATERNAL_CHILD, CareAction.WRITE)
        val reference = records(target, "pregnancy_settings").document("current")
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            val current = transaction.get(reference).getLong("dueDay")
            val proposed = preview.proposed
            if (current != proposed) {
                if (current != preview.original) {
                    throw ContractError.Conflict(message = "Due date changed after preview")
                }
                transaction.set(reference, mapOf(
                    "dueDay" to proposed,
                    "recordedByAccountId" to target.accountId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ))
            }
        }.await()
        access.assertCurrent(target)
    }

    private fun records(target: G3Target, collection: String) =
        firebase.firestore.collection("profiles").document(target.profileId).collection(collection)
}
