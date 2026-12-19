package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.model.EmergencyCardUpdate
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.WidgetPreviewData
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository

private fun <T> unavailable(feature: String): Result<T> =
    Result.failure(ContractError.NotFound("$feature is not configured for this data mode"))

internal object UnavailableLocationShareContract : LocationShareContract {
    override suspend fun createSession(request: CreateLocationShareRequest): Result<LocationShareSession> =
        unavailable("C24 LocationShareContract")

    override suspend fun updatePoint(
        shareId: String,
        actorId: String,
        point: LocationPoint,
    ): Result<LocationShareSession> = unavailable("C24 LocationShareContract")

    override suspend fun stopSession(shareId: String, actorId: String): Result<Unit> =
        unavailable("C24 LocationShareContract")

    override suspend fun getVisibleSessions(
        actorId: String,
        profileId: String?,
        nowEpochMillis: Long?,
    ): Result<List<LocationShareSession>> = unavailable("C24 LocationShareContract")
}

internal object UnavailableEmergencyCardRepository : EmergencyCardRepository {
    override suspend fun loadEmergencyCard(
        actorId: String,
        profileId: String,
        simulateStale: Boolean,
    ): Result<EmergencyCardSnapshot> = unavailable("C12 EmergencyCardRepository")

    override suspend fun saveEmergencyCard(
        actorId: String,
        update: EmergencyCardUpdate,
    ): Result<EmergencyCardSnapshot> = unavailable("C12 EmergencyCardRepository")

    override suspend fun setLockScreenShareEnabled(
        actorId: String,
        profileId: String,
        enabled: Boolean,
    ): Result<EmergencyCardSnapshot> = unavailable("C12 EmergencyCardRepository")
}

internal object UnavailableFamilyHomeRepository : FamilyHomeRepository {
    override suspend fun loadHomeSnapshot(
        actorId: String,
        profileId: String,
        pendingSyncCount: Int,
        conflictCount: Int,
    ): Result<FamilyHomeSnapshot> = Result.success(
        // C13 has no cloud source yet: show an honest empty home (only real sync counters) instead of an error.
        FamilyHomeSnapshot(
            profileId = profileId,
            profileName = "",
            queue = emptyList(),
            widget = WidgetPreviewData(
                profileName = "",
                nextMedicationTitle = null,
                nextMedicationTime = null,
                pendingSyncCount = pendingSyncCount,
                conflictCount = conflictCount,
                activeLocationShareCount = 0,
            ),
        ),
    )
}

internal object UnavailableVietnameseAssistantRepository : VietnameseAssistantRepository {
    override suspend fun ask(
        actorId: String,
        profileId: String,
        query: String,
    ): Result<AssistantMessage> = unavailable("C14 VietnameseAssistantRepository")

    override suspend fun confirmAction(
        actorId: String,
        profileId: String,
        action: AssistantPendingAction,
    ): Result<String> = unavailable("C14 VietnameseAssistantRepository")
}

internal object UnavailableTrustedReadingRepository : TrustedReadingRepository {
    override suspend fun listArticles(
        topic: ReadingTopic,
        ageGroup: String?,
    ): Result<List<TrustedArticle>> = unavailable("C15 TrustedReadingRepository")
}
