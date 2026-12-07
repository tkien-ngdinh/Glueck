package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.SyncAdapter
import com.glueck.app.core.contracts.SyncBatchSummary
import com.glueck.app.core.contracts.SyncConflictItem
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncEngine
import com.glueck.app.core.contracts.SyncEnqueueOutcome
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncOutboxItem
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.contracts.SyncResult
import com.glueck.app.core.database.SyncOutboxDao
import com.glueck.app.core.database.SyncOutboxEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

interface SyncOutboxStore {
    fun observeAll(): Flow<List<SyncOutboxEntity>>
    fun observeByAccount(accountId: String): Flow<List<SyncOutboxEntity>>
    suspend fun insertIfAbsent(entity: SyncOutboxEntity): Boolean
    suspend fun getByOperationId(operationId: String): SyncOutboxEntity?
    suspend fun getByStatus(status: SyncOutboxStatus): List<SyncOutboxEntity>
    suspend fun getByAccountAndStatus(accountId: String, status: SyncOutboxStatus): List<SyncOutboxEntity>
    suspend fun update(entity: SyncOutboxEntity)
    suspend fun deleteByAccountId(accountId: String)
}

@Singleton
class RoomSyncOutboxStore @Inject constructor(
    private val dao: SyncOutboxDao,
) : SyncOutboxStore {
    override fun observeAll(): Flow<List<SyncOutboxEntity>> = dao.observeAll()

    override fun observeByAccount(accountId: String): Flow<List<SyncOutboxEntity>> =
        dao.observeByAccount(accountId)

    override suspend fun insertIfAbsent(entity: SyncOutboxEntity): Boolean =
        dao.insertIfAbsent(entity) != -1L

    override suspend fun getByOperationId(operationId: String): SyncOutboxEntity? =
        dao.getByOperationId(operationId)

    override suspend fun getByStatus(status: SyncOutboxStatus): List<SyncOutboxEntity> =
        dao.getByStatus(status.name)

    override suspend fun getByAccountAndStatus(
        accountId: String,
        status: SyncOutboxStatus,
    ): List<SyncOutboxEntity> = dao.getByAccountAndStatus(accountId, status.name)

    override suspend fun update(entity: SyncOutboxEntity) {
        dao.update(entity)
    }

    override suspend fun deleteByAccountId(accountId: String) {
        dao.deleteByAccountId(accountId)
    }
}

class InMemorySyncOutboxStore : SyncOutboxStore {
    private val items = linkedMapOf<String, SyncOutboxEntity>()
    private val state = MutableStateFlow<List<SyncOutboxEntity>>(emptyList())

    override fun observeAll(): Flow<List<SyncOutboxEntity>> = state

    override fun observeByAccount(accountId: String): Flow<List<SyncOutboxEntity>> =
        state.map { list -> list.filter { it.accountId == accountId } }

    override suspend fun insertIfAbsent(entity: SyncOutboxEntity): Boolean {
        if (items.containsKey(entity.operationId)) return false
        items[entity.operationId] = entity
        emit()
        return true
    }

    override suspend fun getByOperationId(operationId: String): SyncOutboxEntity? =
        items[operationId]

    override suspend fun getByStatus(status: SyncOutboxStatus): List<SyncOutboxEntity> =
        items.values.filter { it.status == status.name }.sortedBy { it.createdAtEpochMs }

    override suspend fun getByAccountAndStatus(
        accountId: String,
        status: SyncOutboxStatus,
    ): List<SyncOutboxEntity> =
        items.values
            .filter { it.accountId == accountId && it.status == status.name }
            .sortedBy { it.createdAtEpochMs }

    override suspend fun update(entity: SyncOutboxEntity) {
        if (items.containsKey(entity.operationId)) {
            items[entity.operationId] = entity
            emit()
        }
    }

    override suspend fun deleteByAccountId(accountId: String) {
        val removed = items.entries.removeAll { it.value.accountId == accountId }
        if (removed) {
            emit()
        }
    }

    private fun emit() {
        state.value = items.values.sortedBy { it.createdAtEpochMs }
    }
}

/**
 * Fake / Week-1 implementation of [SyncEngine] backed by [SyncOutboxStore].
 * Enforces idempotent operationId queuing, preserves Conflict/Forbidden items
 * for explicit user review, and delegates entity pushes to registered [SyncAdapter]s.
 */
@Singleton
class FakeSyncEngine(
    private val store: SyncOutboxStore,
    private val adapters: Map<String, SyncAdapter> = emptyMap(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : SyncEngine {

    @Inject
    constructor(store: SyncOutboxStore) : this(
        store = store,
        adapters = emptyMap(),
        clock = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()

    override fun observeOutbox(): Flow<List<SyncOutboxItem>> =
        store.observeAll().map { entities -> entities.map { it.toOutboxItem() } }

    override fun observeOutboxForAccount(accountId: String): Flow<List<SyncOutboxItem>> =
        store.observeByAccount(accountId).map { entities -> entities.map { it.toOutboxItem() } }

    override fun observeConflicts(): Flow<List<SyncConflictItem>> =
        store.observeAll().map { entities ->
            entities
                .filter { it.status == SyncOutboxStatus.CONFLICT.name }
                .mapNotNull { it.toConflictItem() }
        }

    override fun observeConflictsForAccount(accountId: String): Flow<List<SyncConflictItem>> =
        store.observeByAccount(accountId).map { entities ->
            entities
                .filter { it.status == SyncOutboxStatus.CONFLICT.name }
                .mapNotNull { it.toConflictItem() }
        }

    override suspend fun enqueue(operation: SyncOperation): Result<SyncEnqueueOutcome> =
        mutex.withLock {
            runCatching {
                require(operation.operationId.isNotBlank()) { "operationId must not be blank" }
                require(operation.accountId.isNotBlank()) { "accountId must not be blank" }
                require(operation.entityType.isNotBlank()) { "entityType must not be blank" }
                require(operation.entityId.isNotBlank()) { "entityId must not be blank" }
                require(operation.baseRevision >= 0L) { "baseRevision must be >= 0" }
                require(operation.createdAtEpochMs > 0L) { "createdAtEpochMs must be > 0" }

                val inserted = store.insertIfAbsent(
                    SyncOutboxEntity(
                        operationId = operation.operationId,
                        accountId = operation.accountId,
                        profileId = operation.profileId,
                        entityType = operation.entityType,
                        entityId = operation.entityId,
                        baseRevision = operation.baseRevision,
                        payloadJson = operation.payloadJson,
                        retryCount = 0,
                        status = SyncOutboxStatus.PENDING.name,
                        createdAtEpochMs = operation.createdAtEpochMs,
                        updatedAtEpochMs = operation.createdAtEpochMs,
                    ),
                )
                if (inserted) SyncEnqueueOutcome.ENQUEUED else SyncEnqueueOutcome.ALREADY_EXISTS
            }
        }

    override suspend fun syncPending(accountId: String?): Result<SyncBatchSummary> = mutex.withLock {
        runCatching {
            val recoveryTime = clock()
            val stuckInFlight = if (accountId != null) {
                store.getByAccountAndStatus(accountId, SyncOutboxStatus.IN_FLIGHT)
            } else {
                store.getByStatus(SyncOutboxStatus.IN_FLIGHT)
            }
            for (stuck in stuckInFlight) {
                store.update(
                    stuck.copy(
                        status = SyncOutboxStatus.PENDING.name,
                        updatedAtEpochMs = recoveryTime,
                    ),
                )
            }

            val pending = if (accountId != null) {
                store.getByAccountAndStatus(accountId, SyncOutboxStatus.PENDING)
            } else {
                store.getByStatus(SyncOutboxStatus.PENDING)
            }
            var accepted = 0
            var conflict = 0
            var forbidden = 0
            var retryable = 0

            for (entity in pending) {
                val now = clock()
                store.update(
                    entity.copy(
                        status = SyncOutboxStatus.IN_FLIGHT.name,
                        updatedAtEpochMs = now,
                    ),
                )

                val operation = entity.toOperation()
                val adapter = adapters[entity.entityType]
                val result = runCatching {
                    adapter?.push(operation)
                        ?: SyncResult.Accepted(
                            newRevision = entity.baseRevision + 1L,
                            syncedAtEpochMs = now,
                        )
                }.getOrElse { error ->
                    if (error is CancellationException) throw error
                    SyncResult.Retryable(
                        reason = error.message ?: "Unexpected adapter error",
                        error = error as? ContractError,
                    )
                }

                when (result) {
                    is SyncResult.Accepted -> {
                        store.update(
                            entity.copy(
                                baseRevision = result.newRevision,
                                status = SyncOutboxStatus.SYNCED.name,
                                lastError = null,
                                updatedAtEpochMs = clock(),
                            ),
                        )
                        accepted++
                    }

                    is SyncResult.Conflict -> {
                        store.update(
                            entity.copy(
                                status = SyncOutboxStatus.CONFLICT.name,
                                basePayloadJson = result.base,
                                payloadJson = result.local,
                                serverPayloadJson = result.server,
                                serverRevision = result.serverRevision,
                                lastError = "Version conflict (base=${entity.baseRevision}, server=${result.serverRevision})",
                                updatedAtEpochMs = clock(),
                            ),
                        )
                        conflict++
                    }

                    is SyncResult.Forbidden -> {
                        store.update(
                            entity.copy(
                                status = SyncOutboxStatus.FORBIDDEN.name,
                                lastError = result.reason,
                                updatedAtEpochMs = clock(),
                            ),
                        )
                        forbidden++
                    }

                    is SyncResult.Retryable -> {
                        store.update(
                            entity.copy(
                                status = SyncOutboxStatus.PENDING.name,
                                retryCount = entity.retryCount + 1,
                                lastError = result.reason,
                                updatedAtEpochMs = clock(),
                            ),
                        )
                        retryable++
                    }
                }
            }

            SyncBatchSummary(
                acceptedCount = accepted,
                conflictCount = conflict,
                forbiddenCount = forbidden,
                retryableCount = retryable,
            )
        }
    }

    override suspend fun resolveConflict(
        operationId: String,
        resolution: SyncConflictResolution,
    ): Result<Unit> = mutex.withLock {
        runCatching {
            val entity = store.getByOperationId(operationId)
                ?: throw ContractError.NotFound("Outbox operation not found: $operationId")
            if (entity.status != SyncOutboxStatus.CONFLICT.name) {
                throw IllegalStateException("Operation $operationId is in state ${entity.status}, not CONFLICT")
            }

            val now = clock()
            when (resolution) {
                SyncConflictResolution.KEEP_LOCAL -> {
                    store.update(
                        entity.copy(
                            baseRevision = entity.serverRevision ?: entity.baseRevision,
                            status = SyncOutboxStatus.PENDING.name,
                            basePayloadJson = null,
                            serverPayloadJson = null,
                            lastError = null,
                            updatedAtEpochMs = now,
                        ),
                    )
                }

                SyncConflictResolution.KEEP_SERVER -> {
                    val serverJson = entity.serverPayloadJson
                        ?: throw IllegalStateException("Missing server payload for conflict $operationId")
                    adapters[entity.entityType]
                        ?.acceptServerVersion(entity.entityId, serverJson, entity.serverRevision)
                        ?.getOrThrow()
                    store.update(
                        entity.copy(
                            payloadJson = serverJson,
                            baseRevision = entity.serverRevision ?: entity.baseRevision,
                            status = SyncOutboxStatus.SYNCED.name,
                            lastError = null,
                            updatedAtEpochMs = now,
                        ),
                    )
                }
            }
        }
    }

    override suspend fun retryOperation(operationId: String): Result<Unit> = mutex.withLock {
        runCatching {
            val entity = store.getByOperationId(operationId)
                ?: throw ContractError.NotFound("Outbox operation not found: $operationId")
            if (entity.status == SyncOutboxStatus.SYNCED.name) return@runCatching
            store.update(
                entity.copy(
                    status = SyncOutboxStatus.PENDING.name,
                    lastError = null,
                    updatedAtEpochMs = clock(),
                ),
            )
        }
    }

    override suspend fun clearAccountOutbox(accountId: String): Result<Unit> = mutex.withLock {
        runCatching {
            require(accountId.isNotBlank()) { "accountId must not be blank" }
            store.deleteByAccountId(accountId)
        }
    }
}

private fun SyncOutboxEntity.toOperation(): SyncOperation = SyncOperation(
    operationId = operationId,
    accountId = accountId,
    profileId = profileId,
    entityType = entityType,
    entityId = entityId,
    baseRevision = baseRevision,
    payloadJson = payloadJson,
    createdAtEpochMs = createdAtEpochMs,
)

private fun SyncOutboxEntity.toOutboxItem(): SyncOutboxItem = SyncOutboxItem(
    operationId = operationId,
    accountId = accountId,
    profileId = profileId,
    entityType = entityType,
    entityId = entityId,
    baseRevision = baseRevision,
    payloadJson = payloadJson,
    status = SyncOutboxStatus.entries.firstOrNull { it.name == status } ?: SyncOutboxStatus.PENDING,
    retryCount = retryCount,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    lastError = lastError,
)

private fun SyncOutboxEntity.toConflictItem(): SyncConflictItem? {
    val server = serverPayloadJson ?: return null
    return SyncConflictItem(
        operationId = operationId,
        accountId = accountId,
        profileId = profileId,
        entityType = entityType,
        entityId = entityId,
        baseRevision = baseRevision,
        serverRevision = serverRevision,
        basePayloadJson = basePayloadJson,
        localPayloadJson = payloadJson,
        serverPayloadJson = server,
        detectedAtEpochMs = updatedAtEpochMs,
    )
}
