package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareSession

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
