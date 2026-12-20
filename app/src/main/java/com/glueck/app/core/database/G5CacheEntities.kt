package com.glueck.app.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction

/**
 * Room offline cache for C12 Emergency Card (ICE).
 */
@Entity(tableName = "ice_cards")
data class IceCardEntity(
    @PrimaryKey val profileId: String,
    val displayName: String,
    val bloodType: String,
    val allergiesJson: String,
    val conditionsJson: String,
    val activeMedicationsJson: String,
    val latestVitalsSummary: String?,
    val contactsJson: String,
    val lockScreenShareEnabled: Boolean,
    val sourceUpdatedAtEpochMs: Long,
    val cachedAtEpochMs: Long,
)

/**
 * Room offline cache for C15 Care Articles.
 */
@Entity(tableName = "care_articles")
data class CareArticleEntity(
    @PrimaryKey val articleId: String,
    val title: String,
    val summary: String,
    val body: String,
    val topic: String,
    val sourceOrganization: String,
    val sourceUrl: String,
    val verifiedBy: String,
    val publishedDateLabel: String,
    val referenceCode: String,
    val readMinutes: Int,
    val targetAgeGroup: String,
    val cachedAtEpochMs: Long,
)

/**
 * Room local reading history for C15 Care Articles.
 */
@Entity(tableName = "care_article_read_history")
data class ArticleReadHistoryEntity(
    @PrimaryKey val articleId: String,
    val readAtEpochMs: Long,
)

@Dao
interface IceCardDao {
    @Query("SELECT * FROM ice_cards WHERE profileId = :profileId LIMIT 1")
    suspend fun getByProfileId(profileId: String): IceCardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: IceCardEntity)

    @Query("DELETE FROM ice_cards WHERE profileId = :profileId")
    suspend fun deleteByProfileId(profileId: String)

    @Query("DELETE FROM ice_cards")
    suspend fun deleteAll()
}

@Dao
interface CareArticleDao {
    @Query("SELECT * FROM care_articles ORDER BY publishedDateLabel DESC, articleId ASC")
    suspend fun getAll(): List<CareArticleEntity>

    @Query("SELECT * FROM care_articles WHERE topic = :topic ORDER BY publishedDateLabel DESC, articleId ASC")
    suspend fun getByTopic(topic: String): List<CareArticleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CareArticleEntity>)

    @Query("DELETE FROM care_articles")
    suspend fun deleteAllArticles()

    @Transaction
    suspend fun replaceAllArticles(entities: List<CareArticleEntity>) {
        deleteAllArticles()
        if (entities.isNotEmpty()) {
            upsertAll(entities)
        }
    }

    @Query("SELECT articleId FROM care_article_read_history")
    suspend fun getReadArticleIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markRead(entity: ArticleReadHistoryEntity)

    @Query("DELETE FROM care_article_read_history")
    suspend fun clearReadHistory()
}
