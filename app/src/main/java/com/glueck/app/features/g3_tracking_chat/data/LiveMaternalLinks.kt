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
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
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

internal interface MaternalLinksRemote {
    suspend fun isProfileOwner(profileId: String, accountId: String): Boolean
    fun observeRawChildLinks(profileId: String): Flow<List<ProfileLink>?>
    suspend fun writeExistingLink(target: G3Target, link: ProfileLink)
    suspend fun writeNewChildAndOwnerGrant(
        target: G3Target,
        operationId: UUID,
        displayName: String,
        birthDay: Long,
        birthYear: Int,
    )
    fun observeDueDate(profileId: String): Flow<UiState<Long>>
    suspend fun writeDueDate(target: G3Target, preview: DueDatePreview)
}

internal class LiveMaternalLinks internal constructor(
    private val access: G3Access,
    private val checker: AccessChecker,
    private val remote: MaternalLinksRemote,
) {
    @Inject
    constructor(
        firebase: G4FirebaseClients,
        access: G3Access,
        checker: AccessChecker,
    ) : this(
        access = access,
        checker = checker,
        remote = FirestoreMaternalLinksRemote(firebase, access),
    )

    fun links(target: G3Target) = access.observe(target, CareScope.MATERNAL_CHILD) {
        flow {
            val decision = access.require(target, CareScope.MATERNAL_CHILD, CareAction.READ)
            if (decision.role != CareRole.OWNER || !remote.isProfileOwner(target.profileId, target.accountId)) {
                emit(UiState.Empty)
                return@flow
            }
            remote.observeRawChildLinks(target.profileId)
                .map { raw ->
                    if (raw == null) return@map UiState.Loading
                    val visible = raw.filter { link ->
                        checker.checkAccess(target.accountId, link.childProfileId, CareScope.PROFILE_CORE, CareAction.READ).isSuccess
                    }
                    UiState.Success(visible)
                }
                .catch { error ->
                    if (error is FirebaseFirestoreException &&
                        error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                        checker.checkAccess(target.accountId, target.profileId, CareScope.MATERNAL_CHILD, CareAction.READ).isSuccess &&
                        !remote.isProfileOwner(target.profileId, target.accountId)
                    ) {
                        emit(UiState.Empty)
                    } else {
                        throw error
                    }
                }
                .collect { emit(it) }
        }
    }

    suspend fun canEditDueDate(target: G3Target): Boolean =
        g3Result { access.require(target, CareScope.MATERNAL_CHILD, CareAction.WRITE) }.isSuccess

    suspend fun ownedProfileIds(target: G3Target): Set<String> =
        checker.listVisibleProfiles(target.accountId, CareScope.PROFILE_CORE)
            .getOrDefault(emptyList())
            .filter { it.role == CareRole.OWNER && it.ownerAccountId == target.accountId }
            .mapTo(mutableSetOf()) { it.profileId }

    suspend fun linkExisting(target: G3Target, link: ProfileLink): Result<Unit> = g3Result {
        val childId = link.childProfileId
        val today = localGoalDay(System.currentTimeMillis(), TimeZone.getDefault())
        if (childId.isBlank() || '/' in childId || childId == target.profileId || link.birthEpochDay !in -36_525..today) {
            throw ContractError.Conflict(message = "Invalid child profile link")
        }
        val motherDecision = access.require(target, CareScope.MATERNAL_CHILD, CareAction.WRITE)
        if (motherDecision.role != CareRole.OWNER) {
            throw ContractError.Forbidden("Only profile owner can link child profiles")
        }
        val childDecision = checker.checkAccess(target.accountId, childId, CareScope.PROFILE_CORE, CareAction.WRITE).getOrThrow()
        if (childDecision.role != CareRole.OWNER) {
            throw ContractError.Forbidden("Only child profile owner can link child profile")
        }
        remote.writeExistingLink(target, link)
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
        val motherDecision = access.require(target, CareScope.MATERNAL_CHILD, CareAction.WRITE)
        if (motherDecision.role != CareRole.OWNER) {
            throw ContractError.Forbidden("Only profile owner can create and link child profiles")
        }
        val year = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = birthDay * DAY_MILLIS
        }.get(Calendar.YEAR)
        remote.writeNewChildAndOwnerGrant(target, operationId, displayName, birthDay, year)
        access.assertCurrent(target)
    }

    fun dueDate(target: G3Target) = access.observe(target, CareScope.MATERNAL_CHILD) {
        remote.observeDueDate(target.profileId)
    }

    suspend fun confirmDueDate(target: G3Target, preview: DueDatePreview): Result<Unit> = g3Result {
        access.require(target, CareScope.MATERNAL_CHILD, CareAction.WRITE)
        remote.writeDueDate(target, preview)
        access.assertCurrent(target)
    }
}

private class FirestoreMaternalLinksRemote(
    private val firebase: G4FirebaseClients,
    private val access: G3Access,
) : MaternalLinksRemote {
    override suspend fun isProfileOwner(profileId: String, accountId: String): Boolean = try {
        firebase.firestore.collection("profiles").document(profileId)
            .get(Source.SERVER).await().getString("ownerAccountId") == accountId
    } catch (error: FirebaseFirestoreException) {
        if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) false else throw error
    }

    override fun observeRawChildLinks(profileId: String): Flow<List<ProfileLink>?> =
        records(profileId, "child_profile_links").serverSnapshots().map { snapshot ->
            snapshot?.documents?.mapNotNull { doc ->
                doc.getLong("birthDay")?.let { ProfileLink(doc.id, it) }
            }
        }

    override suspend fun writeExistingLink(target: G3Target, link: ProfileLink) {
        val motherProfile = firebase.firestore.collection("profiles").document(target.profileId)
        val childProfile = firebase.firestore.collection("profiles").document(link.childProfileId)
        val reference = records(target.profileId, "child_profile_links").document(link.childProfileId)
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            if (transaction.get(motherProfile).getString("ownerAccountId") != target.accountId ||
                transaction.get(childProfile).getString("ownerAccountId") != target.accountId
            ) {
                throw ContractError.Forbidden("Only profile owner can link child profiles")
            }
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
    }

    override suspend fun writeNewChildAndOwnerGrant(
        target: G3Target,
        operationId: UUID,
        displayName: String,
        birthDay: Long,
        birthYear: Int,
    ) {
        val profileId = "child-$operationId"
        val motherProfile = firebase.firestore.collection("profiles").document(target.profileId)
        val profile = firebase.firestore.collection("profiles").document(profileId)
        val link = records(target.profileId, "child_profile_links").document(profileId)
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            if (transaction.get(motherProfile).getString("ownerAccountId") != target.accountId) {
                throw ContractError.Forbidden("Only profile owner can create and link child profiles")
            }
            val existing = transaction.get(profile)
            if (!existing.exists()) {
                transaction.set(profile, mapOf(
                    "ownerAccountId" to target.accountId,
                    "displayName" to displayName,
                    "birthYear" to birthYear,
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
    }

    override fun observeDueDate(profileId: String): Flow<UiState<Long>> =
        records(profileId, "pregnancy_settings").serverSnapshots().map { snapshot ->
            if (snapshot == null) return@map UiState.Loading
            val day = snapshot.documents.firstOrNull { it.id == "current" }?.getLong("dueDay")
            if (day == null) UiState.Empty else UiState.Success(day)
        }

    override suspend fun writeDueDate(target: G3Target, preview: DueDatePreview) {
        val reference = records(target.profileId, "pregnancy_settings").document("current")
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
    }

    private fun records(profileId: String, collection: String) =
        firebase.firestore.collection("profiles").document(profileId).collection(collection)
}
