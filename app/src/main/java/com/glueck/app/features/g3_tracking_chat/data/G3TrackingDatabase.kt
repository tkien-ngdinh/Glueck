package com.glueck.app.features.g3_tracking_chat.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "journal", primaryKeys = ["accountId", "profileId", "id"])
internal data class JournalRow(
    val accountId: String,
    val profileId: String,
    val id: String,
    val metric: String,
    val value: Double,
    val occurredAt: Long,
    val recordedAt: Long,
)

@Entity(tableName = "growth", primaryKeys = ["accountId", "profileId", "id"])
internal data class GrowthRow(
    val accountId: String,
    val profileId: String,
    val id: String,
    val birthDay: Long?,
    val measuredDay: Long,
    val sex: String?,
    val weightKg: Double,
    val lengthOrHeightCm: Double,
    val position: String?,
)

@Dao
internal interface G3TrackingDao {
    @Query("SELECT * FROM journal WHERE accountId = :accountId AND profileId = :profileId ORDER BY occurredAt, id")
    suspend fun journal(accountId: String, profileId: String): List<JournalRow>

    @Query("SELECT * FROM growth WHERE accountId = :accountId AND profileId = :profileId ORDER BY measuredDay, id")
    suspend fun growth(accountId: String, profileId: String): List<GrowthRow>

    @Insert suspend fun insertJournal(rows: List<JournalRow>)
    @Insert suspend fun insertGrowth(rows: List<GrowthRow>)

    @Query("DELETE FROM journal WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun clearJournal(accountId: String, profileId: String)

    @Query("DELETE FROM growth WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun clearGrowth(accountId: String, profileId: String)

    @Query("DELETE FROM journal") suspend fun clearAllJournal()
    @Query("DELETE FROM growth") suspend fun clearAllGrowth()
}

@Database(entities = [JournalRow::class, GrowthRow::class], version = 1, exportSchema = false)
internal abstract class G3TrackingDatabase : RoomDatabase() {
    abstract fun records(): G3TrackingDao
}
