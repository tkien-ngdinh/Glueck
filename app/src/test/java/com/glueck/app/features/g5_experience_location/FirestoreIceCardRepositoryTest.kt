package com.glueck.app.features.g5_experience_location

import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.database.IceCardDao
import com.glueck.app.core.database.IceCardEntity
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g5_experience_location.data.FirestoreIceCardRepository
import com.glueck.app.features.g5_experience_location.data.IceCardRemoteGateway
import com.glueck.app.features.g5_experience_location.data.RemoteIceCard
import com.glueck.app.features.g5_experience_location.model.EmergencyCardUpdate
import com.glueck.app.features.g5_experience_location.model.EmergencyContact
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreIceCardRepositoryTest {

    private var nowMillis = 1_800_000_000_000L
    private val clock: () -> Long = { nowMillis }
    private val accessChecker = FakeAccessChecker(clock = clock, seedDefaults = true)
    private val dao = InMemoryIceCardDao()

    private val medsProvider = object : MedicationSummaryProvider {
        override suspend fun currentMedications(profileId: String) = Result.success(
            MedicationSnapshot(
                profileId = profileId,
                items = listOf(
                    ActiveMedication(
                        medicationId = "med-1",
                        product = MedicationProduct("Metformin", "500mg", "Viên", null),
                        doseText = "1 viên sáng",
                        source = MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "rx-1", nowMillis),
                        lastRecordedIntake = null,
                    ),
                ),
                revision = 1L,
                updatedAtEpochMillis = nowMillis,
            ),
        )

        override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) =
            Result.success(MedicationSnapshot<MedicationOccurrence>(profileId, emptyList(), 1L, nowMillis))

        override suspend fun openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
            Result.success(MedicationSnapshot<MedicationOccurrence>(profileId, emptyList(), 1L, nowMillis))
    }

    private val timelineQuery = object : HealthTimelineQuery {
        override suspend fun healthTimeline(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
            Result.success(
                HealthTimelineSnapshot(
                    profileId = profileId,
                    fromInclusiveEpochMillis = fromInclusiveEpochMillis,
                    untilExclusiveEpochMillis = untilExclusiveEpochMillis,
                    entries = listOf(
                        HealthTimelineEntry(
                            source = SourceRef(SourceType.HEALTH_LOG, "bp-1"),
                            occurredAtEpochMillis = nowMillis,
                            recordedAtEpochMillis = nowMillis,
                            label = "Huyết áp",
                            recordedValue = "124/78",
                            unit = "mmHg",
                        ),
                    ),
                    revision = 1L,
                    updatedAtEpochMillis = nowMillis,
                ),
            )
    }

    @Test
    fun liveLoadCachesToRoomAndOfflineLoadFallsBackToCache() = runTest {
        var online = true
        val remote = object : IceCardRemoteGateway {
            private var stored: RemoteIceCard? = RemoteIceCard(
                displayName = "Nguyễn Minh Anh",
                bloodType = "A+",
                allergies = listOf("Penicillin"),
                conditions = listOf("Tăng huyết áp"),
                contacts = listOf(EmergencyContact("Mẹ", "Gia đình", "0903112233")),
                lockScreenShareEnabled = true,
                updatedAtEpochMillis = nowMillis,
            )

            override suspend fun fetchCard(profileId: String): Result<RemoteIceCard?> =
                if (online) Result.success(stored) else Result.failure(ContractError.Network("Offline"))

            override suspend fun saveCard(uid: String, profileId: String, card: RemoteIceCard): Result<Long> {
                if (!online) return Result.failure(ContractError.Network("Offline"))
                stored = card
                return Result.success(card.updatedAtEpochMillis)
            }
        }

        val repo = FirestoreIceCardRepository(
            accessChecker = accessChecker,
            iceCardDao = dao,
            remote = remote,
            medicationProvider = medsProvider,
            healthTimelineQuery = timelineQuery,
            clock = clock,
        )

        // 1. Live load caches in Room
        val live = repo.loadEmergencyCard(FakeAccessChecker.ACTOR_OWNER, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow()
        assertEquals("A+", live.bloodType)
        assertTrue(live.lockScreenShareEnabled)
        assertFalse(live.isStaleSource)
        assertEquals("A+", dao.getByProfileId(FakeAccessChecker.DEFAULT_PROFILE_ID)?.bloodType)

        // 2. Offline fallback returns cached card marked stale
        online = false
        val offline = repo.loadEmergencyCard(FakeAccessChecker.ACTOR_OWNER, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow()
        assertEquals("A+", offline.bloodType)
        assertEquals(listOf("Penicillin"), offline.allergies)
        assertTrue(offline.isStaleSource)
    }

    @Test
    fun saveCardAndToggleLockScreenPersistAndEnforceAccess() = runTest {
        val remote = object : IceCardRemoteGateway {
            var stored: RemoteIceCard? = null
            override suspend fun fetchCard(profileId: String) = Result.success(stored)
            override suspend fun saveCard(uid: String, profileId: String, card: RemoteIceCard): Result<Long> {
                stored = card
                return Result.success(card.updatedAtEpochMillis)
            }
        }

        val repo = FirestoreIceCardRepository(
            accessChecker = accessChecker,
            iceCardDao = dao,
            remote = remote,
            medicationProvider = medsProvider,
            healthTimelineQuery = timelineQuery,
            clock = clock,
        )

        val saved = repo.saveEmergencyCard(
            actorId = FakeAccessChecker.ACTOR_OWNER,
            update = EmergencyCardUpdate(
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                displayName = "Ông Nội",
                bloodType = "AB+",
                allergies = listOf("Aspirin", "Hải sản"),
                conditions = listOf("Tiểu đường"),
                contacts = listOf(EmergencyContact("Hà", "Con gái", "0918445566")),
                lockScreenShareEnabled = false,
            ),
        ).getOrThrow()

        assertEquals("AB+", saved.bloodType)
        assertEquals(listOf("Aspirin", "Hải sản"), saved.allergies)
        assertFalse(saved.lockScreenShareEnabled)

        val toggled = repo.setLockScreenShareEnabled(
            actorId = FakeAccessChecker.ACTOR_OWNER,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            enabled = true,
        ).getOrThrow()
        assertTrue(toggled.lockScreenShareEnabled)
        assertTrue(remote.stored?.lockScreenShareEnabled == true)

        val forbidden = repo.loadEmergencyCard("uid-stranger", FakeAccessChecker.DEFAULT_PROFILE_ID)
        assertTrue(forbidden.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun forbiddenRemoteSaveDoesNotOverwriteRoomCache() = runTest {
        val remote = object : IceCardRemoteGateway {
            override suspend fun fetchCard(profileId: String) = Result.success<RemoteIceCard?>(null)
            override suspend fun saveCard(uid: String, profileId: String, card: RemoteIceCard): Result<Long> =
                Result.failure(ContractError.Forbidden("Denied by rules"))
        }

        val repo = FirestoreIceCardRepository(
            accessChecker = accessChecker,
            iceCardDao = dao,
            remote = remote,
            medicationProvider = medsProvider,
            healthTimelineQuery = timelineQuery,
            clock = clock,
        )

        val result = repo.saveEmergencyCard(
            actorId = FakeAccessChecker.ACTOR_OWNER,
            update = EmergencyCardUpdate(
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                displayName = "Bị từ chối",
                bloodType = "O-",
                allergies = emptyList(),
                conditions = emptyList(),
                contacts = emptyList(),
                lockScreenShareEnabled = true,
            ),
        )
        assertTrue(result.exceptionOrNull() is ContractError.Forbidden)
        assertEquals(null, dao.getByProfileId(FakeAccessChecker.DEFAULT_PROFILE_ID))
    }

    @Test
    fun upstreamMedicationAllergyOrTimelineUpdateMarksCardStaleUntilReviewedSave() = runTest {
        var medUpdatedAt = nowMillis - 10_000L
        var historyUpdatedAt = nowMillis - 10_000L
        var timelineUpdatedAt = nowMillis - 10_000L
        val cardSavedAt = nowMillis

        val remote = object : IceCardRemoteGateway {
            var stored: RemoteIceCard? = RemoteIceCard(
                displayName = "Nguyễn Minh Anh",
                bloodType = "O+",
                allergies = listOf("Penicillin"),
                conditions = emptyList(),
                contacts = listOf(EmergencyContact("Mẹ", "Gia đình", "0903112233")),
                lockScreenShareEnabled = false,
                updatedAtEpochMillis = cardSavedAt,
            )
            override suspend fun fetchCard(profileId: String) = Result.success(stored)
            override suspend fun saveCard(uid: String, profileId: String, card: RemoteIceCard): Result<Long> {
                stored = card
                return Result.success(card.updatedAtEpochMillis)
            }
        }
        val dynamicMeds = object : MedicationSummaryProvider {
            override suspend fun currentMedications(profileId: String) = Result.success(
                MedicationSnapshot(
                    profileId = profileId,
                    items = listOf(
                        ActiveMedication(
                            medicationId = "med-stale-1",
                            product = com.glueck.app.core.contracts.MedicationProduct("Metformin", "500mg", "Viên", null),
                            doseText = "1 viên",
                            source = com.glueck.app.core.contracts.MedicationUseSource(
                                com.glueck.app.core.contracts.MedicationUseSourceKind.CONFIRMED_PRESCRIPTION,
                                "rx-stale",
                                medUpdatedAt,
                            ),
                            lastRecordedIntake = null,
                        ),
                    ),
                    revision = 1L,
                    updatedAtEpochMillis = cardSavedAt + 999_999L, // query-time snapshot timestamp must NOT trigger false stale
                ),
            )
            override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) =
                Result.success(MedicationSnapshot<MedicationOccurrence>(profileId, emptyList(), 1L, medUpdatedAt))
            override suspend fun openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
                Result.success(MedicationSnapshot<MedicationOccurrence>(profileId, emptyList(), 1L, medUpdatedAt))
        }
        val dynamicTimeline = object : HealthTimelineQuery {
            override suspend fun healthTimeline(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
                Result.success(
                    HealthTimelineSnapshot(
                        profileId = profileId,
                        fromInclusiveEpochMillis = fromInclusiveEpochMillis,
                        untilExclusiveEpochMillis = untilExclusiveEpochMillis,
                        entries = listOf(
                            com.glueck.app.core.contracts.HealthTimelineEntry(
                                source = com.glueck.app.core.contracts.SourceRef(
                                    com.glueck.app.core.contracts.SourceType.HEALTH_LOG,
                                    "bp-old",
                                ),
                                occurredAtEpochMillis = timelineUpdatedAt - 1_000L,
                                recordedAtEpochMillis = timelineUpdatedAt - 1_000L,
                                label = "Huyết áp",
                                recordedValue = "120/80",
                                unit = "mmHg",
                            ),
                            com.glueck.app.core.contracts.HealthTimelineEntry(
                                source = com.glueck.app.core.contracts.SourceRef(
                                    com.glueck.app.core.contracts.SourceType.HEALTH_LOG,
                                    "bp-new",
                                ),
                                occurredAtEpochMillis = timelineUpdatedAt,
                                recordedAtEpochMillis = timelineUpdatedAt,
                                label = "Huyết áp",
                                recordedValue = "135/85",
                                unit = "mmHg",
                            ),
                        ),
                        revision = 1L,
                        updatedAtEpochMillis = cardSavedAt + 999_999L, // query-time snapshot timestamp must NOT trigger false stale
                    ),
                )
        }
        val dynamicProfiles = object : com.glueck.app.core.contracts.ProfileRepository {
            override suspend fun visibleProfiles() = Result.success(emptyList<com.glueck.app.core.contracts.Profile>())
            override suspend fun profile(profileId: String) = Result.failure<com.glueck.app.core.contracts.Profile>(ContractError.NotFound())
            override suspend fun updateProfile(profileId: String, baseRevision: Long, update: com.glueck.app.core.contracts.ProfileUpdate) =
                Result.failure<com.glueck.app.core.contracts.Profile>(ContractError.Forbidden())
            override suspend fun healthHistory(profileId: String) = Result.success(
                listOf(
                    com.glueck.app.core.contracts.HealthHistoryEntry(
                        profileId = profileId,
                        draft = com.glueck.app.core.contracts.HealthHistoryDraft(
                            entryId = "alg-1",
                            kind = com.glueck.app.core.contracts.HealthHistoryKind.ALLERGY,
                            text = "Hải sản",
                            sourceKind = com.glueck.app.core.contracts.RecordSourceKind.USER_DECLARED,
                        ),
                        revision = 1L,
                        recordedByAccountId = FakeAccessChecker.ACTOR_OWNER,
                        recordedAtEpochMillis = historyUpdatedAt,
                    ),
                ),
            )
            override suspend fun saveHealthHistory(
                profileId: String,
                draft: com.glueck.app.core.contracts.HealthHistoryDraft,
                baseRevision: Long?,
            ) = Result.failure<com.glueck.app.core.contracts.HealthHistoryEntry>(ContractError.Forbidden())
            override suspend fun healthHistoryRevisions(profileId: String, entryId: String) =
                Result.success(emptyList<com.glueck.app.core.contracts.HealthHistoryEntry>())
        }

        val repo = FirestoreIceCardRepository(
            accessChecker = accessChecker,
            iceCardDao = dao,
            remote = remote,
            medicationProvider = dynamicMeds,
            healthTimelineQuery = dynamicTimeline,
            clock = clock,
            profileRepository = dynamicProfiles,
        )

        // Fresh when all upstream timestamps <= cardSavedAt
        assertFalse(repo.loadEmergencyCard(FakeAccessChecker.ACTOR_OWNER, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow().isStaleSource)

        // (a) Newer G2 medication -> stale
        medUpdatedAt = cardSavedAt + 5_000L
        assertTrue(repo.loadEmergencyCard(FakeAccessChecker.ACTOR_OWNER, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow().isStaleSource)
        medUpdatedAt = cardSavedAt - 1_000L

        // (b) Newer C01 allergy -> stale
        historyUpdatedAt = cardSavedAt + 6_000L
        assertTrue(repo.loadEmergencyCard(FakeAccessChecker.ACTOR_OWNER, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow().isStaleSource)
        historyUpdatedAt = cardSavedAt - 1_000L

        // (c) Newer C07 timeline -> stale
        timelineUpdatedAt = cardSavedAt + 7_000L
        assertTrue(repo.loadEmergencyCard(FakeAccessChecker.ACTOR_OWNER, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow().isStaleSource)

        // (d) Saving/re-reviewing ICE card at newer clock resets isStaleSource to false
        nowMillis = cardSavedAt + 10_000L
        val saved = repo.saveEmergencyCard(
            actorId = FakeAccessChecker.ACTOR_OWNER,
            update = EmergencyCardUpdate(
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                displayName = "Nguyễn Minh Anh",
                bloodType = "O+",
                allergies = listOf("Penicillin", "Hải sản"),
                conditions = emptyList(),
                contacts = listOf(EmergencyContact("Mẹ", "Gia đình", "0903112233")),
                lockScreenShareEnabled = false,
            ),
        ).getOrThrow()
        assertFalse(saved.isStaleSource)
        assertFalse(repo.loadEmergencyCard(FakeAccessChecker.ACTOR_OWNER, FakeAccessChecker.DEFAULT_PROFILE_ID).getOrThrow().isStaleSource)
    }

    private class InMemoryIceCardDao : IceCardDao {
        private val map = mutableMapOf<String, IceCardEntity>()
        override suspend fun getByProfileId(profileId: String): IceCardEntity? = map[profileId]
        override suspend fun upsert(entity: IceCardEntity) {
            map[entity.profileId] = entity
        }
        override suspend fun deleteByProfileId(profileId: String) {
            map.remove(profileId)
        }
        override suspend fun deleteAll() {
            map.clear()
        }
    }
}
