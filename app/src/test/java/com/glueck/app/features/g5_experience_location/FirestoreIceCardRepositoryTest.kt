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
