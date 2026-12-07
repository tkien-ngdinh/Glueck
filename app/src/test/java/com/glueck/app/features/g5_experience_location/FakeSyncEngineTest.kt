package com.glueck.app.features.g5_experience_location

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.SyncAdapter
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncEnqueueOutcome
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.contracts.SyncResult
import com.glueck.app.core.database.SyncOutboxEntity
import com.glueck.app.features.g5_experience_location.data.FakeSyncEngine
import com.glueck.app.features.g5_experience_location.data.InMemorySyncOutboxStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeSyncEngineTest {
    private var now = 10_000L

    private fun sampleOp(
        operationId: String = "op-001",
        accountId: String = "acc-user-a",
        profileId: String? = "profile-1",
        entityType: String = "medication_intake",
        entityId: String = "intake-42",
        baseRevision: Long = 3L,
        payloadJson: String = """{"status":"TAKEN"}""",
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

    @Test
    fun duplicateOperationId_enqueuesOnlyOnceAcrossConcurrentCalls() = runTest {
        val store = InMemorySyncOutboxStore()
        var pushCount = 0
        val adapter = object : SyncAdapter {
            override val entityType = "medication_intake"
            override suspend fun push(operation: SyncOperation): SyncResult {
                pushCount++
                return SyncResult.Accepted(newRevision = operation.baseRevision + 1L, syncedAtEpochMs = now)
            }
        }
        val engine = FakeSyncEngine(store, mapOf(adapter.entityType to adapter)) { now }

        val outcomes = List(8) { async { engine.enqueue(sampleOp()).getOrThrow() } }.awaitAll()

        assertEquals(1, outcomes.count { it == SyncEnqueueOutcome.ENQUEUED })
        assertEquals(7, outcomes.count { it == SyncEnqueueOutcome.ALREADY_EXISTS })
        assertEquals(1, engine.observeOutbox().first().size)

        val summary = engine.syncPending().getOrThrow()
        assertEquals(1, summary.acceptedCount)
        assertEquals(1, pushCount)
        assertEquals(SyncOutboxStatus.SYNCED, engine.observeOutbox().first().single().status)
    }

    @Test
    fun conflictResult_keepsOperationAwaitingReviewAndExposesConflictItem() = runTest {
        val store = InMemorySyncOutboxStore()
        val adapter = object : SyncAdapter {
            override val entityType = "medication_intake"
            override suspend fun push(operation: SyncOperation): SyncResult =
                SyncResult.Conflict(
                    base = """{"status":"PENDING"}""",
                    local = operation.payloadJson,
                    server = """{"status":"SKIPPED"}""",
                    serverRevision = 5L,
                )
        }
        val engine = FakeSyncEngine(store, mapOf(adapter.entityType to adapter)) { now }

        engine.enqueue(sampleOp()).getOrThrow()
        val summary = engine.syncPending().getOrThrow()

        assertEquals(1, summary.conflictCount)
        assertEquals(0, summary.acceptedCount)
        assertEquals(false, summary.shouldScheduleRetry)

        val outboxItem = engine.observeOutbox().first().single()
        assertEquals(SyncOutboxStatus.CONFLICT, outboxItem.status)

        val conflict = engine.observeConflicts().first().single()
        assertEquals("op-001", conflict.operationId)
        assertEquals("""{"status":"PENDING"}""", conflict.basePayloadJson)
        assertEquals("""{"status":"TAKEN"}""", conflict.localPayloadJson)
        assertEquals("""{"status":"SKIPPED"}""", conflict.serverPayloadJson)
        assertEquals(5L, conflict.serverRevision)
    }

    @Test
    fun resolveConflict_keepLocalRequeuesWithServerRevisionAndSyncs() = runTest {
        val store = InMemorySyncOutboxStore()
        var shouldConflict = true
        val pushedRevisions = mutableListOf<Long>()
        val adapter = object : SyncAdapter {
            override val entityType = "medication_intake"
            override suspend fun push(operation: SyncOperation): SyncResult {
                pushedRevisions += operation.baseRevision
                return if (shouldConflict) {
                    SyncResult.Conflict(
                        base = """{"status":"PENDING"}""",
                        local = operation.payloadJson,
                        server = """{"status":"SKIPPED"}""",
                        serverRevision = 5L,
                    )
                } else {
                    SyncResult.Accepted(newRevision = 6L, syncedAtEpochMs = now)
                }
            }
        }
        val engine = FakeSyncEngine(store, mapOf(adapter.entityType to adapter)) { now }

        engine.enqueue(sampleOp(baseRevision = 3L)).getOrThrow()
        engine.syncPending().getOrThrow()

        shouldConflict = false
        engine.resolveConflict("op-001", SyncConflictResolution.KEEP_LOCAL).getOrThrow()

        val summary = engine.syncPending().getOrThrow()
        assertEquals(1, summary.acceptedCount)
        assertEquals(listOf(3L, 5L), pushedRevisions)
        assertEquals(SyncOutboxStatus.SYNCED, engine.observeOutbox().first().single().status)
        assertTrue(engine.observeConflicts().first().isEmpty())
    }

    @Test
    fun resolveConflict_keepServerAcceptsServerPayloadAndMarksSynced() = runTest {
        val store = InMemorySyncOutboxStore()
        var acceptedServerPayload: String? = null
        val adapter = object : SyncAdapter {
            override val entityType = "medication_intake"
            override suspend fun push(operation: SyncOperation): SyncResult =
                SyncResult.Conflict(
                    base = """{"status":"PENDING"}""",
                    local = operation.payloadJson,
                    server = """{"status":"SKIPPED"}""",
                    serverRevision = 5L,
                )

            override suspend fun acceptServerVersion(
                entityId: String,
                serverPayloadJson: String,
                serverRevision: Long?,
            ): Result<Unit> {
                acceptedServerPayload = serverPayloadJson
                return Result.success(Unit)
            }
        }
        val engine = FakeSyncEngine(store, mapOf(adapter.entityType to adapter)) { now }

        engine.enqueue(sampleOp()).getOrThrow()
        engine.syncPending().getOrThrow()
        engine.resolveConflict("op-001", SyncConflictResolution.KEEP_SERVER).getOrThrow()

        assertEquals("""{"status":"SKIPPED"}""", acceptedServerPayload)
        val item = engine.observeOutbox().first().single()
        assertEquals(SyncOutboxStatus.SYNCED, item.status)
        assertEquals(5L, item.baseRevision)
        assertEquals("""{"status":"SKIPPED"}""", item.payloadJson)
    }

    @Test
    fun forbiddenResult_keepsOperationInForbiddenStateWithoutRetry() = runTest {
        val store = InMemorySyncOutboxStore()
        var pushCount = 0
        val adapter = object : SyncAdapter {
            override val entityType = "medication_intake"
            override suspend fun push(operation: SyncOperation): SyncResult {
                pushCount++
                return SyncResult.Forbidden("Access revoked by C02")
            }
        }
        val engine = FakeSyncEngine(store, mapOf(adapter.entityType to adapter)) { now }

        engine.enqueue(sampleOp()).getOrThrow()
        val firstBatch = engine.syncPending().getOrThrow()
        val secondBatch = engine.syncPending().getOrThrow()

        assertEquals(1, firstBatch.forbiddenCount)
        assertEquals(false, firstBatch.shouldScheduleRetry)
        assertEquals(0, secondBatch.forbiddenCount)
        assertEquals(1, pushCount)

        val item = engine.observeOutbox().first().single()
        assertEquals(SyncOutboxStatus.FORBIDDEN, item.status)
        assertEquals("Access revoked by C02", item.lastError)
    }

    @Test
    fun retryableResult_incrementsRetryCountAndRequestsWorkerRetry() = runTest {
        val store = InMemorySyncOutboxStore()
        val adapter = object : SyncAdapter {
            override val entityType = "medication_intake"
            override suspend fun push(operation: SyncOperation): SyncResult =
                SyncResult.Retryable("Offline", ContractError.Network())
        }
        val engine = FakeSyncEngine(store, mapOf(adapter.entityType to adapter)) { now }

        engine.enqueue(sampleOp()).getOrThrow()
        val summary = engine.syncPending().getOrThrow()

        assertEquals(1, summary.retryableCount)
        assertTrue(summary.shouldScheduleRetry)

        val item = engine.observeOutbox().first().single()
        assertEquals(SyncOutboxStatus.PENDING, item.status)
        assertEquals(1, item.retryCount)
    }

    @Test
    fun accountIsolation_filtersByAccountAndClearsOnAccountSwitch() = runTest {
        val store = InMemorySyncOutboxStore()
        val adapter = object : SyncAdapter {
            override val entityType = "medication_intake"
            override suspend fun push(operation: SyncOperation): SyncResult =
                if (operation.accountId == "acc-a") {
                    SyncResult.Conflict(
                        base = """{"v":1}""",
                        local = operation.payloadJson,
                        server = """{"v":2}""",
                        serverRevision = 2L,
                    )
                } else {
                    SyncResult.Accepted(newRevision = operation.baseRevision + 1L, syncedAtEpochMs = now)
                }
        }
        val engine = FakeSyncEngine(store, mapOf(adapter.entityType to adapter)) { now }

        engine.enqueue(sampleOp(operationId = "op-a", accountId = "acc-a")).getOrThrow()
        engine.enqueue(sampleOp(operationId = "op-b", accountId = "acc-b", profileId = null)).getOrThrow()

        val summaryB = engine.syncPending(accountId = "acc-b").getOrThrow()
        assertEquals(1, summaryB.acceptedCount)
        assertEquals(0, summaryB.conflictCount)
        assertEquals(SyncOutboxStatus.PENDING, engine.observeOutboxForAccount("acc-a").first().single().status)

        engine.syncPending(accountId = "acc-a").getOrThrow()
        assertEquals(1, engine.observeConflictsForAccount("acc-a").first().size)
        assertTrue(engine.observeConflictsForAccount("acc-b").first().isEmpty())

        engine.clearAccountOutbox("acc-a").getOrThrow()
        assertTrue(engine.observeOutboxForAccount("acc-a").first().isEmpty())
        assertEquals(1, engine.observeOutboxForAccount("acc-b").first().size)
    }

    @Test
    fun syncPending_recoversStuckInFlightAndIsolatesAdapterExceptions() = runTest {
        val store = InMemorySyncOutboxStore()
        store.insertIfAbsent(
            SyncOutboxEntity(
                operationId = "op-stuck",
                accountId = "acc-user-a",
                profileId = "profile-1",
                entityType = "medication_intake",
                entityId = "dose-stuck",
                baseRevision = 1L,
                payloadJson = """{"status":"TAKEN"}""",
                status = SyncOutboxStatus.IN_FLIGHT.name,
                createdAtEpochMs = 1_000L,
            ),
        )
        val adapter = object : SyncAdapter {
            override val entityType = "medication_intake"
            override suspend fun push(operation: SyncOperation): SyncResult {
                if (operation.operationId == "op-boom") {
                    throw IllegalStateException("Adapter crash")
                }
                return SyncResult.Accepted(newRevision = operation.baseRevision + 1L, syncedAtEpochMs = now)
            }
        }
        val engine = FakeSyncEngine(store, mapOf(adapter.entityType to adapter)) { now }
        engine.enqueue(sampleOp(operationId = "op-boom")).getOrThrow()

        val summary = engine.syncPending().getOrThrow()
        assertEquals(1, summary.acceptedCount)
        assertEquals(1, summary.retryableCount)
        assertTrue(summary.shouldScheduleRetry)

        val items = engine.observeOutbox().first().associateBy { it.operationId }
        assertEquals(SyncOutboxStatus.SYNCED, items.getValue("op-stuck").status)
        assertEquals(SyncOutboxStatus.PENDING, items.getValue("op-boom").status)
        assertEquals(1, items.getValue("op-boom").retryCount)
        assertEquals("Adapter crash", items.getValue("op-boom").lastError)
    }
}
