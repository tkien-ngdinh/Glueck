package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelinePage
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal
import com.glueck.app.core.contracts.VisitSummary
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.features.g5_experience_location.model.QueueCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveFamilyHomeRepositoryTest {

    private val now = 1_800_000_000_000L
    private val actorId = "user-owner"
    private val profileId = "profile-grandpa"

    @Test
    fun prioritizesConflictThenOverdueMedThenSosLocationThenVisitThenVitals() = runTest {
        val repo = LiveFamilyHomeRepository(
            profileRepository = fakeProfiles(
                listOf(
                    Profile(profileId, "hh-1", "Ông An", 1950, 1L, actorId, now),
                    Profile("profile-self", "hh-1", "Minh Anh", 1998, 1L, actorId, now),
                ),
            ),
            accessChecker = allowAllAccess(),
            medicationProvider = fakeMeds(
                listOf(
                    occurrence("occ-overdue", "Metformin", now - 30 * 60_000L),
                    occurrence("occ-soon", "Amlodipine", now + 20 * 60_000L),
                ),
            ),
            visitSummaryProvider = fakeVisits(
                VisitSummary(profileId, "visit-1", "Tái khám Tim mạch", now + 6 * 3_600_000L, now, 1L),
            ),
            timelineAdapter = fakeTimeline(
                listOf(
                    TimelineItem(
                        itemId = "tl-1",
                        event = TimelineEvent(
                            targetId = profileId,
                            scope = CareScope.VISITS_REPORTS,
                            source = SourceRef(SourceType.VISIT, "visit-1"),
                            sourceRevision = 1L,
                            timestampUtcEpochMillis = now + 6 * 3_600_000L,
                        ),
                        publishedByAccountId = actorId,
                        createdByAccountId = actorId,
                    ),
                ),
            ),
            healthTimelineQuery = fakeHealthTimeline(
                listOf(
                    HealthTimelineEntry(
                        source = SourceRef(SourceType.HEALTH_LOG, "log-1"),
                        occurredAtEpochMillis = now - 3_600_000L,
                        recordedAtEpochMillis = now - 3_600_000L,
                        label = "Huyết áp",
                        recordedValue = "120/80",
                        unit = "mmHg",
                    ),
                ),
            ),
            locationShareContract = fakeLocations(
                listOf(
                    LocationShareSession(
                        shareId = "loc-1",
                        ownerAccountId = actorId,
                        profileId = profileId,
                        deviceId = "dev-1",
                        mode = LocationShareMode.LIVE,
                        ttl = LocationShareTtl.MINUTES_30,
                        status = LocationShareStatus.ACTIVE,
                        createdAtEpochMillis = now - 60_000L,
                        expiresAtEpochMillis = now + 29 * 60_000L,
                        isEmergencySos = true,
                    ),
                ),
            ),
            clock = { now },
        )

        val snapshot = repo.loadHomeSnapshot(actorId, profileId, pendingSyncCount = 2, conflictCount = 1).getOrThrow()
        assertEquals("Ông An", snapshot.profileName)
        assertEquals(2, snapshot.availableProfiles.size)

        val ids = snapshot.queue.map { it.id }
        assertEquals(
            listOf(
                "queue-sync-conflict",
                "queue-location-active-$profileId",
                "queue-med-occ-overdue",
                "queue-med-occ-soon",
                "queue-visit-visit-1",
                "queue-health-log-1",
            ),
            ids,
        )
        assertTrue(snapshot.queue.first().category == QueueCategory.SYNC)
        assertTrue(snapshot.queue.all { !it.priorityReason.isNullOrBlank() })
    }

    @Test
    fun respectsDeniedMedicationScopeWithoutFailingHomeSnapshot() = runTest {
        val repo = LiveFamilyHomeRepository(
            profileRepository = fakeProfiles(
                listOf(Profile(profileId, "hh-1", "Ông An", 1950, 1L, actorId, now)),
            ),
            accessChecker = fakeAccessChecker(deniedScopes = setOf(CareScope.MEDICATION)),
            medicationProvider = fakeMeds(listOf(occurrence("occ-secret", "SecretMed", now))),
            visitSummaryProvider = fakeVisits(null),
            timelineAdapter = fakeTimeline(emptyList()),
            healthTimelineQuery = fakeHealthTimeline(emptyList()),
            locationShareContract = fakeLocations(emptyList()),
            clock = { now },
        )

        val snapshot = repo.loadHomeSnapshot(actorId, profileId, pendingSyncCount = 0, conflictCount = 0).getOrThrow()
        assertTrue(snapshot.queue.none { it.category == QueueCategory.MEDICATION })
    }

    @Test
    fun blankActorIdReturnsUnauthenticated() = runTest {
        val repo = LiveFamilyHomeRepository(
            profileRepository = fakeProfiles(emptyList()),
            accessChecker = allowAllAccess(),
            medicationProvider = fakeMeds(emptyList()),
            visitSummaryProvider = fakeVisits(null),
            timelineAdapter = fakeTimeline(emptyList()),
            healthTimelineQuery = fakeHealthTimeline(emptyList()),
            locationShareContract = fakeLocations(emptyList()),
            clock = { now },
        )
        val result = repo.loadHomeSnapshot("", profileId, 0, 0)
        assertTrue(result.exceptionOrNull() is ContractError.Unauthenticated)
    }

    @Test
    fun sortsDescendingVisitTimelineAscendingAndPicksLatestVitalByOccurredAt() = runTest {
        val nearestVisit = VisitSummary(profileId, "visit-near", "Khám gấp", now + 2 * 3_600_000L, now, 1L)
        val midVisit = VisitSummary(profileId, "visit-mid", "Khám định kỳ", now + 36 * 3_600_000L, now, 1L)
        val farVisit = VisitSummary(profileId, "visit-far", "Khám tuần sau", now + 6 * 24 * 3_600_000L, now, 1L)
        val visitsById = mapOf(
            "visit-near" to nearestVisit,
            "visit-mid" to midVisit,
            "visit-far" to farVisit,
        )
        val repo = LiveFamilyHomeRepository(
            profileRepository = fakeProfiles(listOf(Profile(profileId, "hh-1", "Ông An", 1950, 1L, actorId, now))),
            accessChecker = allowAllAccess(),
            medicationProvider = fakeMeds(emptyList()),
            visitSummaryProvider = object : VisitSummaryProvider {
                override suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary> =
                    visitsById[visitId]?.let { Result.success(it) } ?: Result.failure(ContractError.NotFound())
            },
            // Descending order (furthest first), matching real C01 TimelineAdapter
            timelineAdapter = fakeTimeline(
                listOf(farVisit, midVisit, nearestVisit).map { v ->
                    TimelineItem(
                        itemId = "tl-${v.visitId}",
                        event = TimelineEvent(
                            targetId = profileId,
                            scope = CareScope.VISITS_REPORTS,
                            source = SourceRef(SourceType.VISIT, v.visitId),
                            sourceRevision = 1L,
                            timestampUtcEpochMillis = v.scheduledAtEpochMillis,
                        ),
                        publishedByAccountId = actorId,
                        createdByAccountId = actorId,
                    )
                },
            ),
            healthTimelineQuery = fakeHealthTimeline(
                listOf(
                    HealthTimelineEntry(
                        source = SourceRef(SourceType.HEALTH_LOG, "log-older"),
                        occurredAtEpochMillis = now - 5 * 3_600_000L,
                        recordedAtEpochMillis = now - 5 * 3_600_000L,
                        label = "Huyết áp",
                        recordedValue = "110/70",
                        unit = "mmHg",
                    ),
                    HealthTimelineEntry(
                        source = SourceRef(SourceType.HEALTH_LOG, "log-newest"),
                        occurredAtEpochMillis = now - 30 * 60_000L,
                        recordedAtEpochMillis = now - 30 * 60_000L,
                        label = "Huyết áp",
                        recordedValue = "135/85",
                        unit = "mmHg",
                    ),
                ),
            ),
            locationShareContract = fakeLocations(emptyList()),
            clock = { now },
        )

        val snapshot = repo.loadHomeSnapshot(actorId, profileId, 0, 0).getOrThrow()
        val visitIds = snapshot.queue.filter { it.id.startsWith("queue-visit-") }.map { it.id }
        assertEquals(listOf("queue-visit-visit-near", "queue-visit-visit-mid"), visitIds)
        assertTrue(snapshot.queue.any { it.id == "queue-health-log-newest" && it.title.contains("135/85") })
        assertTrue(snapshot.queue.none { it.id == "queue-health-log-older" })
    }

    @Test
    fun propagatesVisibleProfilesFailureInsteadOfReturningEmptySuccess() = runTest {
        val repo = LiveFamilyHomeRepository(
            profileRepository = object : ProfileRepository {
                override suspend fun visibleProfiles(): Result<List<Profile>> =
                    Result.failure(ContractError.Network("Offline"))
                override suspend fun profile(profileId: String): Result<Profile> =
                    Result.failure(ContractError.Network("Offline"))
                override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate) =
                    Result.failure<Profile>(ContractError.Forbidden())
                override suspend fun healthHistory(profileId: String) = Result.success(emptyList<HealthHistoryEntry>())
                override suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?) =
                    Result.failure<HealthHistoryEntry>(ContractError.Forbidden())
                override suspend fun healthHistoryRevisions(profileId: String, entryId: String) =
                    Result.success(emptyList<HealthHistoryEntry>())
            },
            accessChecker = allowAllAccess(),
            medicationProvider = fakeMeds(emptyList()),
            visitSummaryProvider = fakeVisits(null),
            timelineAdapter = fakeTimeline(emptyList()),
            healthTimelineQuery = fakeHealthTimeline(emptyList()),
            locationShareContract = fakeLocations(emptyList()),
            clock = { now },
        )

        val result = repo.loadHomeSnapshot(actorId, profileId, 0, 0)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ContractError.Network)
    }

    @Test
    fun blankProfileIdResolvesFirstVisibleProfileWithoutCallingSingleProfileLookup() = runTest {
        var singleProfileCalls = 0
        val repo = LiveFamilyHomeRepository(
            profileRepository = object : ProfileRepository {
                override suspend fun visibleProfiles(): Result<List<Profile>> = Result.success(
                    listOf(Profile(profileId, "hh-1", "Ông An", 1950, 1L, actorId, now)),
                )
                override suspend fun profile(profileId: String): Result<Profile> {
                    singleProfileCalls++
                    return Result.failure(ContractError.Forbidden("Must not query blank profile"))
                }
                override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate) =
                    Result.failure<Profile>(ContractError.Forbidden())
                override suspend fun healthHistory(profileId: String) = Result.success(emptyList<HealthHistoryEntry>())
                override suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?) =
                    Result.failure<HealthHistoryEntry>(ContractError.Forbidden())
                override suspend fun healthHistoryRevisions(profileId: String, entryId: String) =
                    Result.success(emptyList<HealthHistoryEntry>())
            },
            accessChecker = allowAllAccess(),
            medicationProvider = fakeMeds(emptyList()),
            visitSummaryProvider = fakeVisits(null),
            timelineAdapter = fakeTimeline(emptyList()),
            healthTimelineQuery = fakeHealthTimeline(emptyList()),
            locationShareContract = fakeLocations(emptyList()),
            clock = { now },
        )

        val snapshot = repo.loadHomeSnapshot(actorId, "", 0, 0).getOrThrow()
        assertEquals(0, singleProfileCalls)
        assertEquals(profileId, snapshot.profileId)
    }

    private fun occurrence(id: String, name: String, dueAt: Long) = MedicationOccurrence(
        occurrenceId = id,
        scheduleId = "sched-$id",
        scheduleVersion = 1L,
        medicationId = "med-$id",
        product = MedicationProduct(name, "500mg", "Tablet", null),
        doseText = "1 viên",
        scheduledAtEpochMillis = dueAt,
        dueAtEpochMillis = dueAt,
        scheduleZoneId = "Asia/Ho_Chi_Minh",
        status = MedicationOccurrenceStatus.SCHEDULED,
        source = MedicationUseSource(MedicationUseSourceKind.USER_DECLARED, "src-$id", dueAt),
    )

    private fun allowAllAccess() = fakeAccessChecker(deniedScopes = emptySet())

    private fun fakeAccessChecker(deniedScopes: Set<CareScope>) = object : AccessChecker {
        override suspend fun checkAccess(
            actorId: String,
            profileId: String,
            scope: CareScope,
            action: CareAction,
            engagementId: String?,
            serverNowEpochMillis: Long?,
        ): Result<AccessDecision> =
            if (scope in deniedScopes) {
                Result.failure(ContractError.Forbidden("Scope denied: $scope"))
            } else {
                Result.success(
                    AccessDecision(
                        grantId = "grant-1",
                        actorId = actorId,
                        profileId = profileId,
                        role = CareRole.OWNER,
                        scope = scope,
                        action = action,
                        evaluatedAtEpochMillis = now,
                        grantRevision = 1L,
                    ),
                )
            }

        override suspend fun listVisibleProfiles(
            actorId: String,
            requiredScope: CareScope?,
            serverNowEpochMillis: Long?,
        ): Result<List<ProfileGrant>> = Result.success(emptyList())

        override suspend fun canCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden())

        override suspend fun canReceiveCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden())

        override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = emptyFlow()
    }

    private fun fakeProfiles(list: List<Profile>) = object : ProfileRepository {
        override suspend fun visibleProfiles(): Result<List<Profile>> = Result.success(list)
        override suspend fun profile(profileId: String): Result<Profile> =
            list.firstOrNull { it.profileId == profileId }?.let { Result.success(it) }
                ?: Result.failure(ContractError.NotFound())
        override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate): Result<Profile> =
            Result.failure(ContractError.Forbidden())
        override suspend fun healthHistory(profileId: String): Result<List<HealthHistoryEntry>> =
            Result.success(emptyList())
        override suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?): Result<HealthHistoryEntry> =
            Result.failure(ContractError.Forbidden())
        override suspend fun healthHistoryRevisions(profileId: String, entryId: String): Result<List<HealthHistoryEntry>> =
            Result.success(emptyList())
    }

    private fun fakeMeds(items: List<MedicationOccurrence>) = object : MedicationSummaryProvider {
        override suspend fun currentMedications(profileId: String) =
            Result.success(MedicationSnapshot(profileId, emptyList<com.glueck.app.core.contracts.ActiveMedication>(), 1L, now))
        override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) =
            Result.success(MedicationSnapshot(profileId, items, 1L, now))
        override suspend fun openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
            Result.success(MedicationSnapshot(profileId, items, 1L, now))
    }

    private fun fakeVisits(summary: VisitSummary?) = object : VisitSummaryProvider {
        override suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary> =
            if (summary != null && summary.visitId == visitId) Result.success(summary)
            else Result.failure(ContractError.NotFound())
    }

    private fun fakeTimeline(items: List<TimelineItem>) = object : TimelineAdapter {
        override suspend fun publish(event: TimelineEvent): Result<TimelineItem> = Result.failure(ContractError.Forbidden())
        override suspend fun withdraw(withdrawal: TimelineWithdrawal): Result<Unit> = Result.failure(ContractError.Forbidden())
        override suspend fun timeline(query: TimelineQuery): Result<TimelinePage> = Result.success(TimelinePage(items, null))
    }

    private fun fakeHealthTimeline(entries: List<HealthTimelineEntry>) = object : HealthTimelineQuery {
        override suspend fun healthTimeline(
            profileId: String,
            fromInclusiveEpochMillis: Long,
            untilExclusiveEpochMillis: Long,
        ): Result<HealthTimelineSnapshot> = Result.success(
            HealthTimelineSnapshot(profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis, entries, 1L, now),
        )
    }

    private fun fakeLocations(sessions: List<LocationShareSession>) = object : LocationShareContract {
        override suspend fun createSession(request: CreateLocationShareRequest): Result<LocationShareSession> =
            Result.failure(ContractError.Forbidden())
        override suspend fun updatePoint(shareId: String, actorId: String, point: LocationPoint): Result<LocationShareSession> =
            Result.failure(ContractError.Forbidden())
        override suspend fun stopSession(shareId: String, actorId: String): Result<Unit> = Result.success(Unit)
        override suspend fun getVisibleSessions(actorId: String, profileId: String?, nowEpochMillis: Long?) =
            Result.success(sessions)
    }
}
