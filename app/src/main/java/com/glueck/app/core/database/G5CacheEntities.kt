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

/**
 * Room local reading state (bookmark + scroll position) for C15 Care Articles.
 */
@Entity(tableName = "care_article_reading_state")
data class ArticleReadingStateEntity(
    @PrimaryKey val articleId: String,
    val isBookmarked: Boolean = false,
    val scrollItemIndex: Int = 0,
    val scrollOffsetPx: Int = 0,
    val updatedAtEpochMs: Long,
)

/**
 * Room local topic preference ("Hide / Less like this" + recommendation reason) for C15.
 */
@Entity(tableName = "care_topic_preferences")
data class TopicPreferenceEntity(
    @PrimaryKey val topic: String,
    val hidden: Boolean = false,
    val reducedFrequency: Boolean = false,
    val reasonLabel: String = "",
    val updatedAtEpochMs: Long,
)

/**
 * Room offline cache for C15 AI article summaries (#133).
 * Keyed by `articleId::version::language` and verified against SHA-256 [contentHash] of the article body.
 */
@Entity(tableName = "care_article_ai_summaries")
data class ArticleAiSummaryEntity(
    @PrimaryKey val cacheKey: String,
    val articleId: String,
    val version: String,
    val language: String,
    val contentHash: String,
    val summaryText: String,
    val model: String,
    val generatedAtEpochMs: Long,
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

    @Query("SELECT * FROM care_article_reading_state")
    suspend fun getReadingStates(): List<ArticleReadingStateEntity>

    @Query("SELECT * FROM care_article_reading_state WHERE articleId = :articleId LIMIT 1")
    suspend fun getReadingState(articleId: String): ArticleReadingStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingState(entity: ArticleReadingStateEntity)

    @Query("DELETE FROM care_article_reading_state")
    suspend fun clearReadingStates()

    @Query("SELECT * FROM care_topic_preferences")
    suspend fun getTopicPreferences(): List<TopicPreferenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTopicPreference(entity: TopicPreferenceEntity)

    @Query("DELETE FROM care_topic_preferences WHERE topic = :topic")
    suspend fun deleteTopicPreference(topic: String)

    @Query("DELETE FROM care_topic_preferences")
    suspend fun clearTopicPreferences()

    @Query(
        "SELECT * FROM care_article_ai_summaries " +
            "WHERE articleId = :articleId AND version = :version AND language = :language LIMIT 1",
    )
    suspend fun getAiSummary(
        articleId: String,
        version: String,
        language: String,
    ): ArticleAiSummaryEntity?

    @Query("SELECT * FROM care_article_ai_summaries")
    suspend fun getAllAiSummaries(): List<ArticleAiSummaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAiSummary(entity: ArticleAiSummaryEntity)

    @Query("DELETE FROM care_article_ai_summaries WHERE articleId = :articleId")
    suspend fun deleteAiSummariesForArticle(articleId: String)

    @Query("DELETE FROM care_article_ai_summaries")
    suspend fun clearAiSummaries(): Int
}
