package com.glueck.app.features.g3_tracking_chat.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "journal", primaryKeys = ["accountId", "profileId", "id"])
internal data class JournalRow(
    val accountId: String,
    val profileId: String,
    val id: String,
    val metric: String,
    val value: Double,
    val occurredAt: Long,
    val recordedAt: Long,
    @ColumnInfo(defaultValue = "'MANUAL'") val source: String = "MANUAL",
    val startedAt: Long? = null,
)

@Entity(tableName = "goal_versions", primaryKeys = ["accountId", "profileId", "id"])
internal data class GoalVersionRow(
    val accountId: String,
    val profileId: String,
    val id: String,
    val metric: String,
    val dailyTarget: Double,
    val effectiveDay: Long,
    val createdAt: Long,
    val status: String,
    val phaseChange: Boolean,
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

@Entity(tableName = "thresholds", primaryKeys = ["accountId", "profileId", "metric"])
internal data class ThresholdRow(
    val accountId: String,
    val profileId: String,
    val metric: String,
    val lower: Double?,
    val upper: Double?,
    val effectiveAt: Long,
    val setBy: String,
) {
    fun toThreshold(): UserThreshold? = HealthMetric.entries.firstOrNull { it.name == metric }
        ?.let { UserThreshold(it, lower, upper, effectiveAt, setBy) }
        ?.takeIf(UserThreshold::isValid)
}

@Entity(tableName = "maternal_records", primaryKeys = ["accountId", "profileId", "id"])
internal data class MaternalRecordRow(
    val accountId: String,
    val profileId: String,
    val id: String,
    val revision: Long,
    val kind: String,
    val occurredAt: Long,
    val gestationalWeek: Int?,
    val visitAt: Long?,
    val weightKg: Double?,
    val durationMinutes: Int?,
    val birthDay: Long?,
    val measuredDay: Long?,
    val sex: String?,
    val lengthOrHeightCm: Double?,
    val position: String?,
    val note: String? = null,
    val diaperCondition: String? = null,
    val measurementTime: Long? = null,
)

@Dao
internal interface G3TrackingDao {
    @Query("SELECT * FROM goal_versions WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun goalVersions(accountId: String, profileId: String): List<GoalVersionRow>

    @Insert suspend fun insertGoalVersions(rows: List<GoalVersionRow>)

    @Query("DELETE FROM goal_versions WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun clearGoalVersions(accountId: String, profileId: String)

    @Query("DELETE FROM goal_versions")
    suspend fun clearAllGoalVersions()

    @Query("SELECT * FROM journal WHERE accountId = :accountId AND profileId = :profileId ORDER BY occurredAt, id")
    suspend fun journal(accountId: String, profileId: String): List<JournalRow>

    @Query("SELECT * FROM growth WHERE accountId = :accountId AND profileId = :profileId ORDER BY measuredDay, id")
    suspend fun growth(accountId: String, profileId: String): List<GrowthRow>

    @Query("SELECT * FROM thresholds WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun thresholds(accountId: String, profileId: String): List<ThresholdRow>

    @Query("SELECT * FROM maternal_records WHERE accountId = :accountId AND profileId = :profileId ORDER BY occurredAt DESC, id")
    suspend fun maternalRecords(accountId: String, profileId: String): List<MaternalRecordRow>

    @Insert suspend fun insertJournal(rows: List<JournalRow>)
    @Insert suspend fun insertGrowth(rows: List<GrowthRow>)
    @Insert suspend fun insertThresholds(rows: List<ThresholdRow>)
    @Insert suspend fun insertMaternalRecords(rows: List<MaternalRecordRow>)

    @Query("DELETE FROM journal WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun clearJournal(accountId: String, profileId: String)

    @Query("DELETE FROM growth WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun clearGrowth(accountId: String, profileId: String)

    @Query("DELETE FROM thresholds WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun clearThresholds(accountId: String, profileId: String)

    @Query("DELETE FROM maternal_records WHERE accountId = :accountId AND profileId = :profileId")
    suspend fun clearMaternalRecords(accountId: String, profileId: String)

    @Query("DELETE FROM journal") suspend fun clearAllJournal()
    @Query("DELETE FROM growth") suspend fun clearAllGrowth()
    @Query("DELETE FROM thresholds") suspend fun clearAllThresholds()
    @Query("DELETE FROM maternal_records") suspend fun clearAllMaternalRecords()
}

@Entity(tableName = "chat_outbox", primaryKeys = ["accountId", "clientMessageId"])
internal data class ChatOutboxRow(
    val accountId: String,
    val clientMessageId: String,
    val channelId: String,
    val type: String,
    val text: String?,
    val replyToMessageId: String?,
    val localMediaPath: String?,
    val mediaMimeType: String?,
    val mediaSizeBytes: Long?,
    val mediaDurationMs: Long?,
    val mediaDocumentId: String?,
    val sourceType: String?,
    val sourceId: String?,
    val sourceScope: String?,
    val sourceProfileId: String?,
    val locationShareId: String?,
    val callId: String?,
    val callStatus: String?,
    val callEndReason: String?,
    val callMediaType: String?,
    val status: String,
    val retryCount: Int,
    val errorHint: String?,
    val createdAt: Long,
)

@Entity(tableName = "chat_cached_messages", primaryKeys = ["accountId", "channelId", "messageId"])
internal data class ChatCachedMessageRow(
    val accountId: String,
    val channelId: String,
    val messageId: String,
    val clientMessageId: String,
    val senderAccountId: String,
    val type: String,
    val text: String?,
    val replyToMessageId: String?,
    val mediaDocumentId: String?,
    val mediaMimeType: String?,
    val mediaSizeBytes: Long?,
    val mediaDurationMs: Long?,
    val sourceType: String?,
    val sourceId: String?,
    val sourceScope: String?,
    val sourceProfileId: String?,
    val locationShareId: String?,
    val callId: String?,
    val callStatus: String?,
    val callEndReason: String?,
    val callMediaType: String?,
    val sentAtEpochMillis: Long,
)

@Dao
internal interface G3ChatDao {
    @Query("SELECT * FROM chat_outbox WHERE accountId = :accountId AND channelId = :channelId ORDER BY createdAt ASC")
    suspend fun outboxForChannel(accountId: String, channelId: String): List<ChatOutboxRow>

    @Query("SELECT * FROM chat_outbox WHERE accountId = :accountId AND channelId = :channelId ORDER BY createdAt ASC")
    fun observeOutboxForChannel(accountId: String, channelId: String): kotlinx.coroutines.flow.Flow<List<ChatOutboxRow>>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertOutbox(row: ChatOutboxRow)

    @Query("DELETE FROM chat_outbox WHERE accountId = :accountId AND clientMessageId = :clientMessageId")
    suspend fun deleteOutbox(accountId: String, clientMessageId: String)

    @Query("DELETE FROM chat_outbox WHERE accountId = :accountId AND channelId = :channelId")
    suspend fun clearOutboxForChannel(accountId: String, channelId: String)

    @Query("DELETE FROM chat_outbox")
    suspend fun clearAllOutbox()

    @Query("SELECT * FROM chat_cached_messages WHERE accountId = :accountId AND channelId = :channelId ORDER BY sentAtEpochMillis ASC")
    suspend fun cachedMessages(accountId: String, channelId: String): List<ChatCachedMessageRow>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertCachedMessages(rows: List<ChatCachedMessageRow>)

    @Query("DELETE FROM chat_cached_messages WHERE accountId = :accountId AND channelId = :channelId")
    suspend fun clearCachedChannel(accountId: String, channelId: String)

    @Query("DELETE FROM chat_cached_messages")
    suspend fun clearAllCachedMessages()
}

@Database(
    entities = [
        JournalRow::class,
        GrowthRow::class,
        ThresholdRow::class,
        MaternalRecordRow::class,
        GoalVersionRow::class,
        ChatOutboxRow::class,
        ChatCachedMessageRow::class,
    ],
    version = 5,
    exportSchema = false,
)
internal abstract class G3TrackingDatabase : RoomDatabase() {
    abstract fun records(): G3TrackingDao
    abstract fun chat(): G3ChatDao
}

internal val G3_TRACKING_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE journal ADD COLUMN source TEXT NOT NULL DEFAULT 'MANUAL'")
        db.execSQL(
            """
            CREATE TABLE thresholds (
                accountId TEXT NOT NULL, profileId TEXT NOT NULL, metric TEXT NOT NULL,
                lower REAL, upper REAL, effectiveAt INTEGER NOT NULL, setBy TEXT NOT NULL,
                PRIMARY KEY(accountId, profileId, metric)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE maternal_records (
                accountId TEXT NOT NULL, profileId TEXT NOT NULL, id TEXT NOT NULL,
                revision INTEGER NOT NULL, kind TEXT NOT NULL, occurredAt INTEGER NOT NULL,
                gestationalWeek INTEGER, visitAt INTEGER, weightKg REAL, durationMinutes INTEGER,
                birthDay INTEGER, measuredDay INTEGER, sex TEXT, lengthOrHeightCm REAL, position TEXT,
                PRIMARY KEY(accountId, profileId, id)
            )
            """.trimIndent(),
        )
    }
}

internal val G3_TRACKING_MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE maternal_records ADD COLUMN note TEXT")
        db.execSQL("ALTER TABLE maternal_records ADD COLUMN diaperCondition TEXT")
        db.execSQL("ALTER TABLE maternal_records ADD COLUMN measurementTime INTEGER")
    }
}

internal val G3_TRACKING_MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE journal ADD COLUMN startedAt INTEGER")
        db.execSQL(
            """
            CREATE TABLE goal_versions (
                accountId TEXT NOT NULL, profileId TEXT NOT NULL, id TEXT NOT NULL,
                metric TEXT NOT NULL, dailyTarget REAL NOT NULL, effectiveDay INTEGER NOT NULL,
                createdAt INTEGER NOT NULL, status TEXT NOT NULL, phaseChange INTEGER NOT NULL,
                PRIMARY KEY(accountId, profileId, id)
            )
            """.trimIndent(),
        )
    }
}

internal val G3_TRACKING_MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE chat_outbox (
                accountId TEXT NOT NULL, clientMessageId TEXT NOT NULL, channelId TEXT NOT NULL,
                type TEXT NOT NULL, text TEXT, replyToMessageId TEXT, localMediaPath TEXT,
                mediaMimeType TEXT, mediaSizeBytes INTEGER, mediaDurationMs INTEGER,
                mediaDocumentId TEXT, sourceType TEXT, sourceId TEXT, sourceScope TEXT,
                sourceProfileId TEXT, locationShareId TEXT, callId TEXT, callStatus TEXT,
                callEndReason TEXT, callMediaType TEXT, status TEXT NOT NULL,
                retryCount INTEGER NOT NULL, errorHint TEXT, createdAt INTEGER NOT NULL,
                PRIMARY KEY(accountId, clientMessageId)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE chat_cached_messages (
                accountId TEXT NOT NULL, channelId TEXT NOT NULL, messageId TEXT NOT NULL,
                clientMessageId TEXT NOT NULL, senderAccountId TEXT NOT NULL, type TEXT NOT NULL,
                text TEXT, replyToMessageId TEXT, mediaDocumentId TEXT, mediaMimeType TEXT,
                mediaSizeBytes INTEGER, mediaDurationMs INTEGER, sourceType TEXT, sourceId TEXT,
                sourceScope TEXT, sourceProfileId TEXT, locationShareId TEXT, callId TEXT,
                callStatus TEXT, callEndReason TEXT, callMediaType TEXT,
                sentAtEpochMillis INTEGER NOT NULL,
                PRIMARY KEY(accountId, channelId, messageId)
            )
            """.trimIndent(),
        )
    }
}
