package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.VisitSummary
import com.glueck.app.core.contracts.VisitSummaryProvider
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeG3HealthReadApi internal constructor(
    private val authRepository: AuthRepository,
    private val accessChecker: AccessChecker,
    fixtureTime: Long,
) : VisitSummaryProvider, HealthTimelineQuery {
    @Inject
    constructor(authRepository: AuthRepository, accessChecker: AccessChecker) :
        this(authRepository, accessChecker, System.currentTimeMillis())

    private val demoVisit = VisitSummary(
        profileId = DEMO_PROFILE_ID,
        visitId = "visit-01",
        title = "Tái khám định kỳ (mẫu)",
        scheduledAtEpochMillis = fixtureTime + DAY_MILLIS,
        recordedAtEpochMillis = fixtureTime,
        revision = 1,
    )
    private val demoTimeline = listOf(
        HealthTimelineEntry(
            source = SourceRef(SourceType.HEALTH_LOG, "health-log-weight-01"),
            occurredAtEpochMillis = fixtureTime - 2 * DAY_MILLIS,
            recordedAtEpochMillis = fixtureTime - 2 * DAY_MILLIS,
            label = "Cân nặng",
            recordedValue = "62",
            unit = "kg",
        ),
        HealthTimelineEntry(
            source = SourceRef(SourceType.HEALTH_LOG, "health-log-walk-01"),
            occurredAtEpochMillis = fixtureTime - DAY_MILLIS,
            recordedAtEpochMillis = fixtureTime - DAY_MILLIS,
            label = "Đi bộ",
            recordedValue = "25",
            unit = "min",
        ),
        HealthTimelineEntry(
            source = SourceRef(SourceType.HEALTH_LOG, "health-log-sleep-01"),
            occurredAtEpochMillis = fixtureTime - DAY_MILLIS,
            recordedAtEpochMillis = fixtureTime - DAY_MILLIS + 300_000L,
            label = "Giấc ngủ",
            recordedValue = "7",
            unit = "h",
        ),
    )
    private val demoTimelineUpdatedAt = demoTimeline.maxOf(HealthTimelineEntry::recordedAtEpochMillis)

    override suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary> =
        read(profileId, CareScope.VISITS_REPORTS) {
            when {
                visitId.isBlank() -> Result.failure(ContractError.Conflict(message = "Blank visit ID"))
                profileId == demoVisit.profileId && visitId == demoVisit.visitId -> Result.success(demoVisit)
                else -> Result.failure(ContractError.NotFound("Visit not found on this profile"))
            }
        }

    override suspend fun healthTimeline(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<HealthTimelineSnapshot> = read(profileId, CareScope.HEALTH_TRACKING) {
        if (fromInclusiveEpochMillis > untilExclusiveEpochMillis) {
            return@read Result.failure(ContractError.Conflict(message = "Reversed health timeline range"))
        }

        val hasDemoTimeline = profileId == DEMO_PROFILE_ID
        val entries = if (hasDemoTimeline) {
            demoTimeline.filter { it.occurredAtEpochMillis in fromInclusiveEpochMillis until untilExclusiveEpochMillis }
                .sortedWith(compareByDescending(HealthTimelineEntry::occurredAtEpochMillis).thenBy { it.source.sourceId })
        } else {
            emptyList()
        }
        Result.success(
            HealthTimelineSnapshot(
                profileId = profileId,
                fromInclusiveEpochMillis = fromInclusiveEpochMillis,
                untilExclusiveEpochMillis = untilExclusiveEpochMillis,
                entries = entries,
                revision = if (hasDemoTimeline) 1L else null,
                updatedAtEpochMillis = if (hasDemoTimeline) demoTimelineUpdatedAt else null,
            ),
        )
    }

    private suspend fun <T> read(
        profileId: String,
        scope: CareScope,
        load: () -> Result<T>,
    ): Result<T> {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) return Result.failure(ContractError.Unauthenticated())
        if (profileId.isBlank()) return Result.failure(ContractError.Conflict(message = "Blank profile ID"))
        if (session.activeProfileId != profileId) return Result.failure(ContractError.Forbidden())

        val access = accessChecker.checkAccess(session.uid, profileId, scope, CareAction.READ)
        access.exceptionOrNull()?.let { return Result.failure(it) }

        val current = authRepository.currentSession.value
        if (!current.isSignedIn || current.uid.isBlank()) return Result.failure(ContractError.Unauthenticated())
        if (current.uid != session.uid || current.activeProfileId != profileId) {
            return Result.failure(ContractError.Forbidden())
        }
        return load()
    }

    private companion object {
        // Shared demo profile ID used by the T01 and C02 fixtures.
        const val DEMO_PROFILE_ID = "profile-self-001"
        const val DAY_MILLIS = 86_400_000L
    }
}