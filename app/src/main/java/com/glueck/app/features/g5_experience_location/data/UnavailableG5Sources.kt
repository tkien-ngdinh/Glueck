package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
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
