package com.glueck.app.core.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Room outbox entity for T03 Sync Core (owned by G5 Diệp).
 * Keeps offline writes idempotent via [operationId] and tracks conflicts via [baseRevision].
 */
@Entity(tableName = "sync_outbox")
data class SyncOutboxEntity(
    @PrimaryKey val operationId: String,
    val accountId: String,
    val profileId: String? = null,
    val entityType: String,
    val entityId: String,
    val baseRevision: Long,
    val payloadJson: String,
    val retryCount: Int = 0,
    val status: String = "PENDING",
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long = createdAtEpochMs,
    val basePayloadJson: String? = null,
    val serverPayloadJson: String? = null,
    val serverRevision: Long? = null,
    val lastError: String? = null,
)

@Dao
interface SyncOutboxDao {
    @Query("SELECT * FROM sync_outbox ORDER BY createdAtEpochMs ASC")
    fun observeAll(): Flow<List<SyncOutboxEntity>>

    @Query("SELECT * FROM sync_outbox WHERE accountId = :accountId ORDER BY createdAtEpochMs ASC")
    fun observeByAccount(accountId: String): Flow<List<SyncOutboxEntity>>

    @Query("SELECT * FROM sync_outbox WHERE status = :status ORDER BY updatedAtEpochMs ASC")
    fun observeByStatus(status: String): Flow<List<SyncOutboxEntity>>

    @Query("SELECT * FROM sync_outbox WHERE status = :status ORDER BY createdAtEpochMs ASC")
    suspend fun getByStatus(status: String): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_outbox WHERE accountId = :accountId AND status = :status ORDER BY createdAtEpochMs ASC")
    suspend fun getByAccountAndStatus(accountId: String, status: String): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_outbox WHERE operationId = :operationId LIMIT 1")
    suspend fun getByOperationId(operationId: String): SyncOutboxEntity?

    /** Returns -1L if [SyncOutboxEntity.operationId] already exists (idempotent enqueue). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: SyncOutboxEntity): Long

    @Update
    suspend fun update(entity: SyncOutboxEntity)

    @Query("DELETE FROM sync_outbox WHERE operationId = :operationId")
    suspend fun deleteByOperationId(operationId: String)

    @Query("DELETE FROM sync_outbox WHERE accountId = :accountId")
    suspend fun deleteByAccountId(accountId: String)
}

@Database(
    entities = [
        SyncOutboxEntity::class,
        IceCardEntity::class,
        CareArticleEntity::class,
        ArticleReadHistoryEntity::class,
        ArticleReadingStateEntity::class,
        TopicPreferenceEntity::class,
        ArticleAiSummaryEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class GlueckDatabase : RoomDatabase() {
    abstract fun syncOutboxDao(): SyncOutboxDao
    abstract fun iceCardDao(): IceCardDao
    abstract fun careArticleDao(): CareArticleDao
}
