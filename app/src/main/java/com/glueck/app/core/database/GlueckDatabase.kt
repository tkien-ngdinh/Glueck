package com.glueck.app.core.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Starter Room outbox entity for T03 Sync Core (owned by G5 Diệp).
 * Keeps offline writes idempotent via operationId and baseRevision.
 */
@Entity(tableName = "sync_outbox")
data class SyncOutboxEntity(
    @PrimaryKey val operationId: String,
    val entityType: String,
    val entityId: String,
    val baseRevision: Long,
    val payloadJson: String,
    val retryCount: Int = 0,
    val status: String = "PENDING",
    val createdAtEpochMs: Long,
)

@Dao
interface SyncOutboxDao {
    @Query("SELECT * FROM sync_outbox ORDER BY createdAtEpochMs ASC")
    fun observeAll(): Flow<List<SyncOutboxEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(entity: SyncOutboxEntity)
}

@Database(
    entities = [SyncOutboxEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class GlueckDatabase : RoomDatabase() {
    abstract fun syncOutboxDao(): SyncOutboxDao
}
