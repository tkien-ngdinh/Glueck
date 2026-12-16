package com.glueck.app.features.g5_experience_location

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.SyncAdapter
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncEnqueueOutcome
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.contracts.SyncResult
import com.glueck.app.core.database.SyncOutboxEntity
import com.glueck.app.features.g5_experience_location.data.FirestoreEmergencyCardSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FirestoreReceiptFallbackSyncAdapter
import com.glueck.app.features.g5_experience_location.data.InMemorySyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.RoomWorkManagerSyncEngine
import com.glueck.app.features.g5_experience_location.data.SyncRemoteGateway
import com.glueck.app.features.g5_experience_location.sync.OutboxSyncScheduler
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomWorkManagerSyncEngineTest {

    private var now = 20_000L

    private class RecordingScheduler : OutboxSyncScheduler {
        var scheduleCalls = 0
        var cancelCalls = 0

        override fun scheduleSync() {
            scheduleCalls++
        }

        override fun cancelPendingSync() {
            cancelCalls++
        }
    }

    private fun sampleOp(
        operationId: String = "op-real-001",
        accountId: String = "fake-owner-001",
        profileId: String? = "profile-self-001",
        entityType: String = "emergency_card",
        entityId: String = "ice-card-01",
        baseRevision: Long = 1L,
        payloadJson: String = """{"bloodType":"O+"}""",
    ) = SyncOperation(
        operationId = operationId,
        accountId = accountId,
        profileId = profileId,
        entityType = entityType,
        entityId = entityId,
        baseRevision = baseRevision,
        payloadJson = payloadJson,
        createdAtEpochMs = now,
    )

    private fun createEngine(
        store: InMemorySyncOutboxStore = InMemorySyncOutboxStore(),
        scheduler: RecordingScheduler = RecordingScheduler(),
        cleanupRegistry: SessionCleanupRegistry = SessionCleanupRegistry(),
        authRepository: FakeAuthRepository = FakeAuthRepository(cleanupRegistry),
        adapters: Map<String, SyncAdapter> = emptyMap(),
        fallbackPush: suspend (SyncOperation) -> SyncResult = {
            SyncResult.Accepted(newRevision = it.baseRevision + 1L, syncedAtEpochMs = now)
        },
    ): RoomWorkManagerSyncEngine = RoomWorkManagerSyncEngine(
        store = store,
        scheduler = scheduler,
        cleanupRegistry = cleanupRegistry,
        authRepository = authRepository,
        adapters = adapters,
        fallbackPush = fallbackPush,
        clock = { now },
    )

    @Test
    fun offlineEnqueue_schedulesWorkAndIsIdempotentAcrossRetries() = runTest {
        val store = InMemorySyncOutboxStore()
        val scheduler = RecordingScheduler()
        var pushCount = 0
        val adapter = object : SyncAdapter {
            override val entityType = "emergency_card"
            override suspend fun push(operation: SyncOperation): SyncResult {
                pushCount++
                return SyncResult.Accepted(newRevision = operation.baseRevision + 1L, syncedAtEpochMs = now)
            }
        }
        val engine = createEngine(
            store = store,
            scheduler = scheduler,
            adapters = mapOf(adapter.entityType to adapter),
        )

        val outcomes = List(5) { async { engine.enqueue(sampleOp()).getOrThrow() } }.awaitAll()

        assertEquals(1, outcomes.count { it == SyncEnqueueOutcome.ENQUEUED })
        assertEquals(4, outcomes.count { it == SyncEnqueueOutcome.ALREADY_EXISTS })
        assertTrue(scheduler.scheduleCalls >= 1)
        assertEquals(1, engine.observeOutbox().first().size)

        // Simulate reconnect: WorkManager drains outbox once
        val summary = engine.syncPending().getOrThrow()
        assertEquals(1, summary.acceptedCount)
        assertEquals(1, pushCount)
        assertEquals(SyncOutboxStatus.SYNCED, engine.observeOutbox().first().single().status)

        // Subsequent syncPending does not re-push SYNCED item
        val secondSummary = engine.syncPending().getOrThrow()
        assertEquals(0, secondSummary.acceptedCount)
        assertEquals(1, pushCount)
    }

    @Test
    fun retryableOfflineError_incrementsRetryCountAndRecoversOnReconnect() = runTest {
        val store = InMemorySyncOutboxStore()
        val scheduler = RecordingScheduler()
        var isOnline = false
        var pushAttempts = 0
        val adapter = object : SyncAdapter {
            override val entityType = "emergency_card"
            override suspend fun push(operation: SyncOperation): SyncResult {
                pushAttempts++
                return if (!isOnline) {
                    SyncResult.Retryable("Offline", ContractError.Network("No network"))
                } else {
                    SyncResult.Accepted(newRevision = operation.baseRevision + 1L, syncedAtEpochMs = now)
                }
            }
        }
        val engine = createEngine(
            store = store,
            scheduler = scheduler,
            adapters = mapOf(adapter.entityType to adapter),
        )

        engine.enqueue(sampleOp()).getOrThrow()

        val offlineSummary = engine.syncPending().getOrThrow()
        assertEquals(1, offlineSummary.retryableCount)
        assertTrue(offlineSummary.shouldScheduleRetry)

        val pendingAfterFail = engine.observeOutbox().first().single()
        assertEquals(SyncOutboxStatus.PENDING, pendingAfterFail.status)
        assertEquals(1, pendingAfterFail.retryCount)

        // Reconnect and retry with same operationId
        isOnline = true
        val onlineSummary = engine.syncPending().getOrThrow()
        assertEquals(1, onlineSummary.acceptedCount)
        assertEquals(false, onlineSummary.shouldScheduleRetry)
        assertEquals(2, pushAttempts)
        assertEquals(SyncOutboxStatus.SYNCED, engine.observeOutbox().first().single().status)
    }

    @Test
    fun baseRevisionConflict_staysAwaitingReviewAndResolvesKeepLocalOrKeepServer() = runTest {
        val store = InMemorySyncOutboxStore()
        val scheduler = RecordingScheduler()
        var forceConflict = true
        val pushedBaseRevisions = mutableListOf<Long>()
        var acceptedServerPayload: String? = null

        val adapter = object : SyncAdapter {
            override val entityType = "emergency_card"
            override suspend fun push(operation: SyncOperation): SyncResult {
                pushedBaseRevisions += operation.baseRevision
                return if (forceConflict) {
                    SyncResult.Conflict(
                        base = """{"bloodType":"O+"}""",
                        local = operation.payloadJson,
                        server = """{"bloodType":"O+","allergy":"Penicillin"}""",
                        serverRevision = 4L,
                    )
                } else {
                    SyncResult.Accepted(newRevision = 5L, syncedAtEpochMs = now)
                }
            }

            override suspend fun acceptServerVersion(
                entityId: String,
                serverPayloadJson: String,
                serverRevision: Long?,
            ): Result<Unit> {
                acceptedServerPayload = serverPayloadJson
                return Result.success(Unit)
            }
        }
        val engine = createEngine(
            store = store,
            scheduler = scheduler,
            adapters = mapOf(adapter.entityType to adapter),
        )

        engine.enqueue(sampleOp(operationId = "op-c1", baseRevision = 1L)).getOrThrow()
        val firstBatch = engine.syncPending().getOrThrow()
        assertEquals(1, firstBatch.conflictCount)
        assertEquals(false, firstBatch.shouldScheduleRetry)

        val conflictItem = engine.observeConflictsForAccount("fake-owner-001").first().single()
        assertEquals(4L, conflictItem.serverRevision)
        assertEquals("""{"bloodType":"O+","allergy":"Penicillin"}""", conflictItem.serverPayloadJson)

        // KEEP_LOCAL re-queues with serverRevision and triggers scheduler
        val scheduleBeforeResolve = scheduler.scheduleCalls
        forceConflict = false
        engine.resolveConflict("op-c1", SyncConflictResolution.KEEP_LOCAL).getOrThrow()
        assertEquals(scheduleBeforeResolve + 1, scheduler.scheduleCalls)

        val secondBatch = engine.syncPending().getOrThrow()
        assertEquals(1, secondBatch.acceptedCount)
        assertEquals(listOf(1L, 4L), pushedBaseRevisions)
        assertTrue(engine.observeConflicts().first().isEmpty())

        // KEEP_SERVER path
        forceConflict = true
        engine.enqueue(sampleOp(operationId = "op-c2", baseRevision = 1L)).getOrThrow()
        engine.syncPending().getOrThrow()
        engine.resolveConflict("op-c2", SyncConflictResolution.KEEP_SERVER).getOrThrow()
        assertEquals("""{"bloodType":"O+","allergy":"Penicillin"}""", acceptedServerPayload)
        assertEquals(
            SyncOutboxStatus.SYNCED,
            engine.observeOutbox().first().first { it.operationId == "op-c2" }.status,
        )
    }

    @Test
    fun forbiddenResult_remainsAwaitingReviewWithoutSilentOverwriteOrRetry() = runTest {
        val store = InMemorySyncOutboxStore()
        val scheduler = RecordingScheduler()
        val adapter = object : SyncAdapter {
            override val entityType = "emergency_card"
            override suspend fun push(operation: SyncOperation): SyncResult =
                SyncResult.Forbidden("Missing EMERGENCY_CARD WRITE grant", ContractError.Forbidden())
        }
        val engine = createEngine(
            store = store,
            scheduler = scheduler,
            adapters = mapOf(adapter.entityType to adapter),
        )

        engine.enqueue(sampleOp()).getOrThrow()
        val summary = engine.syncPending().getOrThrow()

        assertEquals(1, summary.forbiddenCount)
        assertEquals(false, summary.shouldScheduleRetry)
        assertEquals(SyncOutboxStatus.FORBIDDEN, engine.observeOutbox().first().single().status)

        // Subsequent syncPending does not touch FORBIDDEN items automatically
        val nextSummary = engine.syncPending().getOrThrow()
        assertEquals(0, nextSummary.forbiddenCount)
        assertEquals(SyncOutboxStatus.FORBIDDEN, engine.observeOutbox().first().single().status)
    }

    @Test
    fun stuckInFlightItem_isRecoveredToPendingAndSynced() = runTest {
        val store = InMemorySyncOutboxStore()
        store.insertIfAbsent(
            SyncOutboxEntity(
                operationId = "op-stuck",
                accountId = "fake-owner-001",
                profileId = "profile-self-001",
                entityType = "emergency_card",
                entityId = "ice-card-01",
                baseRevision = 2L,
                payloadJson = "{}",
                status = SyncOutboxStatus.IN_FLIGHT.name,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            ),
        )
        val engine = createEngine(store = store)

        val summary = engine.syncPending().getOrThrow()
        assertEquals(1, summary.acceptedCount)
        assertEquals(SyncOutboxStatus.SYNCED, engine.observeOutbox().first().single().status)
    }

    @Test
    fun sessionCleanupRegistry_clearsActiveAccountOutboxAndCancelsPendingWorkOnSignOut() = runTest {
        val store = InMemorySyncOutboxStore()
        val scheduler = RecordingScheduler()
        val cleanupRegistry = SessionCleanupRegistry()
        val authRepository = FakeAuthRepository(cleanupRegistry)
        val engine = createEngine(
            store = store,
            scheduler = scheduler,
            cleanupRegistry = cleanupRegistry,
            authRepository = authRepository,
        )

        assertTrue(RoomWorkManagerSyncEngine.CLEANUP_HANDLER_NAME in cleanupRegistry.registeredNames)

        authRepository.signInDemo(CareRole.OWNER).getOrThrow()
        engine.enqueue(sampleOp(operationId = "op-owner", accountId = "fake-owner-001")).getOrThrow()
        engine.enqueue(sampleOp(operationId = "op-other", accountId = "other-user-002")).getOrThrow()

        authRepository.signOut().getOrThrow()

        assertTrue(scheduler.cancelCalls >= 1)
        assertTrue(engine.observeOutboxForAccount("fake-owner-001").first().isEmpty())
        assertEquals(1, engine.observeOutboxForAccount("other-user-002").first().size)
    }

    @Test
    fun duringSessionTransition_enqueueAndSyncAreRejected() = runTest {
        val cleanupRegistry = SessionCleanupRegistry()
        val engine = createEngine(cleanupRegistry = cleanupRegistry)

        cleanupRegistry.duringTransition {
            val enqueueResult = engine.enqueue(sampleOp())
            val syncResult = engine.syncPending()
            assertTrue(enqueueResult.isFailure)
            assertTrue(syncResult.isFailure)
        }
    }

    @Test
    fun firestoreAdapters_validateProfileIdAndDelegateToGateway() = runTest {
        var emergencyCalls = 0
        var receiptCalls = 0
        val gateway = object : SyncRemoteGateway {
            override suspend fun pushEmergencyCard(
                uid: String,
                profileId: String,
                operation: SyncOperation,
            ): SyncResult {
                emergencyCalls++
                return SyncResult.Accepted(newRevision = operation.baseRevision + 1L)
            }

            override suspend fun recordSyncReceipt(
                uid: String,
                operation: SyncOperation,
            ): SyncResult {
                receiptCalls++
                return SyncResult.Accepted(newRevision = operation.baseRevision + 1L)
            }
        }

        val cardAdapter = FirestoreEmergencyCardSyncAdapter(gateway)
        val fallbackAdapter = FirestoreReceiptFallbackSyncAdapter(gateway)

        val missingProfileResult = cardAdapter.push(sampleOp(profileId = null))
        assertTrue(missingProfileResult is SyncResult.Forbidden)
        assertEquals(0, emergencyCalls)

        val validCardResult = cardAdapter.push(sampleOp(profileId = "profile-self-001"))
        assertTrue(validCardResult is SyncResult.Accepted)
        assertEquals(1, emergencyCalls)

        val fallbackResult = fallbackAdapter.push(sampleOp(entityType = "care_task"))
        assertTrue(fallbackResult is SyncResult.Accepted)
        assertEquals(1, receiptCalls)
    }
}
