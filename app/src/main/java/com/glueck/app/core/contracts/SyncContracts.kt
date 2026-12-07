package com.glueck.app.core.contracts

import kotlinx.coroutines.flow.Flow

/**
 * T03 Sync Core contracts (owned by G5 Diệp).
 * Provides a single Room-backed offline outbox queue so G1–G4 never run
 * competing Room and Firestore offline queues on the same entity.
 */
interface SyncEngine {
    fun observeOutbox(): Flow<List<SyncOutboxItem>>

    fun observeOutboxForAccount(accountId: String): Flow<List<SyncOutboxItem>>

    fun observeConflicts(): Flow<List<SyncConflictItem>>

    fun observeConflictsForAccount(accountId: String): Flow<List<SyncConflictItem>>

    /**
     * Enqueues an offline write operation idempotently by [SyncOperation.operationId].
     * Retrying with the same operationId must never create a second write.
     */
    suspend fun enqueue(operation: SyncOperation): Result<SyncEnqueueOutcome>

    /**
     * Flushes pending operations through registered [SyncAdapter]s.
     * When [accountId] is provided, only operations belonging to that account are synced.
     * Operations returning Conflict or Forbidden remain in the outbox awaiting review.
     */
    suspend fun syncPending(accountId: String? = null): Result<SyncBatchSummary>

    /**
     * Resolves a Conflict item using the user's explicit choice (local vs server).
     */
    suspend fun resolveConflict(
        operationId: String,
        resolution: SyncConflictResolution,
    ): Result<Unit>

    /**
     * Re-queues a Forbidden or Conflict item for another sync attempt after user action.
     */
    suspend fun retryOperation(operationId: String): Result<Unit>

    /**
     * Removes all outbox entries belonging to [accountId] (e.g., on logout/account switch).
     */
    suspend fun clearAccountOutbox(accountId: String): Result<Unit>
}

/**
 * Domain adapter implemented by G1–G4 in Week 2 (W2-9) for each [entityType].
 */
interface SyncAdapter {
    val entityType: String

    suspend fun push(operation: SyncOperation): SyncResult

    suspend fun acceptServerVersion(
        entityId: String,
        serverPayloadJson: String,
        serverRevision: Long?,
    ): Result<Unit> = Result.success(Unit)
}

data class SyncOperation(
    val operationId: String,
    val accountId: String,
    val profileId: String? = null, // null for household-level data such as C05 inventory / C22 equipment
    val entityType: String,
    val entityId: String,
    val baseRevision: Long,
    val payloadJson: String,
    val createdAtEpochMs: Long,
)

enum class SyncOutboxStatus {
    PENDING,
    IN_FLIGHT,
    CONFLICT,
    FORBIDDEN,
    SYNCED,
}

enum class SyncEnqueueOutcome {
    ENQUEUED,
    ALREADY_EXISTS,
}

enum class SyncConflictResolution {
    KEEP_LOCAL,
    KEEP_SERVER,
}

sealed interface SyncResult {
    data class Accepted(
        val newRevision: Long,
        val syncedAtEpochMs: Long = 0L,
    ) : SyncResult

    data class Conflict(
        val base: String?,
        val local: String,
        val server: String,
        val serverRevision: Long? = null,
    ) : SyncResult

    data class Forbidden(
        val reason: String = "Forbidden",
        val error: ContractError? = null,
    ) : SyncResult

    data class Retryable(
        val reason: String,
        val error: ContractError? = null,
    ) : SyncResult
}

data class SyncOutboxItem(
    val operationId: String,
    val accountId: String,
    val profileId: String? = null,
    val entityType: String,
    val entityId: String,
    val baseRevision: Long,
    val payloadJson: String,
    val status: SyncOutboxStatus,
    val retryCount: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val lastError: String? = null,
)

data class SyncConflictItem(
    val operationId: String,
    val accountId: String,
    val profileId: String? = null,
    val entityType: String,
    val entityId: String,
    val baseRevision: Long,
    val serverRevision: Long?,
    val basePayloadJson: String?,
    val localPayloadJson: String,
    val serverPayloadJson: String,
    val detectedAtEpochMs: Long,
)

data class SyncBatchSummary(
    val acceptedCount: Int = 0,
    val conflictCount: Int = 0,
    val forbiddenCount: Int = 0,
    val retryableCount: Int = 0,
) {
    val shouldScheduleRetry: Boolean
        get() = retryableCount > 0
}
