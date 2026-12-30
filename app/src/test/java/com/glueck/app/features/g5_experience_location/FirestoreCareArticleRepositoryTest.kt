package com.glueck.app.features.g5_experience_location

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.database.ArticleAiSummaryEntity
import com.glueck.app.core.database.ArticleReadHistoryEntity
import com.glueck.app.core.database.ArticleReadingStateEntity
import com.glueck.app.core.database.CareArticleDao
import com.glueck.app.core.database.CareArticleEntity
import com.glueck.app.core.database.TopicPreferenceEntity
import com.glueck.app.features.g5_experience_location.data.CareArticleRemoteGateway
import com.glueck.app.features.g5_experience_location.data.FakeTrustedReadingRepository
import com.glueck.app.features.g5_experience_location.data.FirestoreCareArticleRepository
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TopicPreference
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreCareArticleRepositoryTest {

    private var nowMillis = 1_800_000_000_000L
    private val dao = InMemoryCareArticleDao()
    private val seedFallback = FakeTrustedReadingRepository()

    @Test
    fun liveFetchCachesArticlesFallsBackOfflineFiltersByAgeAndTracksReadHistory() = runTest {
        var online = true
        val remoteArticles = listOf(
            TrustedArticle(
                articleId = "live-1",
                title = "Phòng té ngã ban đêm",
                summary = "Hướng dẫn bố trí đèn ngủ",
                body = "Chi tiết nội dung",
                topic = ReadingTopic.FALL_PREVENTION,
                sourceOrganization = "Bộ Y tế",
                verifiedBy = "BS. Quân",
                publishedDateLabel = "19/12",
                referenceCode = "BYT-01",
                readMinutes = 3,
                sourceUrl = "https://moh.gov.vn/fall-prevention",
                targetAgeGroup = "ELDERLY",
            ),
            TrustedArticle(
                articleId = "live-2",
                title = "Đo huyết áp tại nhà",
                summary = "Quy trình chuẩn",
                body = "Chi tiết đo",
                topic = ReadingTopic.CHRONIC_CARE,
                sourceOrganization = "Hội Tim mạch",
                verifiedBy = "BS. Lan",
                publishedDateLabel = "19/12",
                referenceCode = "VNHA-02",
                readMinutes = 4,
                sourceUrl = "https://vnha.org.vn/bp",
                targetAgeGroup = "ADULT",
            ),
        )

        val remote = object : CareArticleRemoteGateway {
            override suspend fun fetchModeratedArticles(): Result<List<TrustedArticle>> =
                if (online) Result.success(remoteArticles) else Result.failure(ContractError.Network("Offline"))
        }

        val repo = FirestoreCareArticleRepository(
            careArticleDao = dao,
            remote = remote,
            seedFallback = seedFallback,
            clock = { nowMillis },
        )

        // 1. Live fetch & Room cache
        val all = repo.listArticles(ReadingTopic.ALL).getOrThrow()
        assertEquals(2, all.size)
        assertEquals("https://moh.gov.vn/fall-prevention", all.first { it.articleId == "live-1" }.sourceUrl)
        assertFalse(all.any { it.isRead })

        // 2. Mark read persists in Room
        repo.markArticleRead("live-1").getOrThrow()

        // 3. Offline fallback uses Room cache & keeps read state
        online = false
        val offlineElderly = repo.listArticles(ReadingTopic.ALL, ageGroup = "ELDERLY").getOrThrow()
        assertEquals(listOf("live-1"), offlineElderly.map { it.articleId })
        assertTrue(offlineElderly.first().isRead)
    }

    @Test
    fun offlineWithoutCacheUsesSeedFallback() = runTest {
        val remote = object : CareArticleRemoteGateway {
            override suspend fun fetchModeratedArticles(): Result<List<TrustedArticle>> =
                Result.failure(ContractError.Network("Offline"))
        }

        val repo = FirestoreCareArticleRepository(
            careArticleDao = dao,
            remote = remote,
            seedFallback = seedFallback,
            clock = { nowMillis },
        )

        val articles = repo.listArticles(ReadingTopic.ALL).getOrThrow()
        assertTrue(articles.isNotEmpty())
        assertTrue(articles.all { it.sourceUrl.isNotBlank() })
    }

    @Test
    fun forbiddenErrorIsPropagatedInsteadOfFallingBackToSeed() = runTest {
        val remote = object : CareArticleRemoteGateway {
            override suspend fun fetchModeratedArticles(): Result<List<TrustedArticle>> =
                Result.failure(ContractError.Forbidden("Permission denied"))
        }

        val repo = FirestoreCareArticleRepository(
            careArticleDao = dao,
            remote = remote,
            seedFallback = seedFallback,
            clock = { nowMillis },
        )

        val result = repo.listArticles(ReadingTopic.ALL)
        assertTrue(result.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun readingStateAndTopicPreferencesPersistInDao() = runTest {
        val remote = object : CareArticleRemoteGateway {
            override suspend fun fetchModeratedArticles(): Result<List<TrustedArticle>> =
                Result.success(emptyList())
        }
        val repo = FirestoreCareArticleRepository(
            careArticleDao = dao,
            remote = remote,
            seedFallback = seedFallback,
            clock = { nowMillis },
        )

        repo.setBookmarked("art-1", true).getOrThrow()
        repo.saveScrollPosition("art-1", itemIndex = 4, offsetPx = 120).getOrThrow()

        val states = repo.getReadingStates()
        assertTrue(states["art-1"]?.isBookmarked == true)
        assertEquals(4, states["art-1"]?.scrollItemIndex)
        assertEquals(120, states["art-1"]?.scrollOffsetPx)

        repo.setTopicPreference(
            TopicPreference(
                topic = ReadingTopic.FALL_PREVENTION,
                hidden = true,
                reducedFrequency = true,
                reasonLabel = "Theo phản hồi của bạn",
            ),
        ).getOrThrow()
        val prefs = repo.getTopicPreferences()
        assertTrue(prefs[ReadingTopic.FALL_PREVENTION]?.hidden == true)
        assertEquals("Theo phản hồi của bạn", prefs[ReadingTopic.FALL_PREVENTION]?.reasonLabel)

        repo.clearTopicPreference(ReadingTopic.FALL_PREVENTION).getOrThrow()
        assertFalse(repo.getTopicPreferences().containsKey(ReadingTopic.FALL_PREVENTION))
    }

    @Test
    fun articlesWithoutSourceOrganizationAreExcluded() = runTest {
        val remote = object : CareArticleRemoteGateway {
            override suspend fun fetchModeratedArticles(): Result<List<TrustedArticle>> =
                Result.success(
                    listOf(
                        TrustedArticle(
                            articleId = "no-src",
                            title = "Thiếu nguồn",
                            summary = "Không hợp lệ",
                            body = "Nội dung",
                            topic = ReadingTopic.ELDERLY_CARE,
                            sourceOrganization = "   ",
                            verifiedBy = "",
                            publishedDateLabel = "25/12",
                            referenceCode = "X",
                            readMinutes = 2,
                        ),
                        TrustedArticle(
                            articleId = "with-src",
                            title = "Có nguồn rõ ràng",
                            summary = "Hợp lệ",
                            body = "Nội dung",
                            topic = ReadingTopic.ELDERLY_CARE,
                            sourceOrganization = "Bộ Y tế",
                            verifiedBy = "BS. A",
                            publishedDateLabel = "25/12",
                            referenceCode = "BYT-1",
                            readMinutes = 3,
                        ),
                    ),
                )
        }
        val repo = FirestoreCareArticleRepository(
            careArticleDao = dao,
            remote = remote,
            seedFallback = seedFallback,
            clock = { nowMillis },
        )
        val result = repo.listArticles(ReadingTopic.ALL).getOrThrow()
        assertEquals(listOf("with-src"), result.map { it.articleId })
    }

    private class InMemoryCareArticleDao : CareArticleDao {
        private val articles = linkedMapOf<String, CareArticleEntity>()
        private val readIds = linkedSetOf<String>()
        private val readingStates = linkedMapOf<String, ArticleReadingStateEntity>()
        private val topicPrefs = linkedMapOf<String, TopicPreferenceEntity>()
        private val aiSummaries = linkedMapOf<String, ArticleAiSummaryEntity>()

        override suspend fun getAll(): List<CareArticleEntity> = articles.values.toList()

        override suspend fun getByTopic(topic: String): List<CareArticleEntity> =
            articles.values.filter { it.topic == topic }

        override suspend fun upsertAll(entities: List<CareArticleEntity>) {
            entities.forEach { articles[it.articleId] = it }
        }

        override suspend fun deleteAllArticles() {
            articles.clear()
        }

        override suspend fun getReadArticleIds(): List<String> = readIds.toList()

        override suspend fun markRead(entity: ArticleReadHistoryEntity) {
            readIds.add(entity.articleId)
        }

        override suspend fun clearReadHistory() {
            readIds.clear()
        }

        override suspend fun getReadingStates(): List<ArticleReadingStateEntity> =
            readingStates.values.toList()

        override suspend fun getReadingState(articleId: String): ArticleReadingStateEntity? =
            readingStates[articleId]

        override suspend fun upsertReadingState(entity: ArticleReadingStateEntity) {
            readingStates[entity.articleId] = entity
        }

        override suspend fun clearReadingStates() {
            readingStates.clear()
        }

        override suspend fun getTopicPreferences(): List<TopicPreferenceEntity> =
            topicPrefs.values.toList()

        override suspend fun upsertTopicPreference(entity: TopicPreferenceEntity) {
            topicPrefs[entity.topic] = entity
        }

        override suspend fun deleteTopicPreference(topic: String) {
            topicPrefs.remove(topic)
        }

        override suspend fun clearTopicPreferences() {
            topicPrefs.clear()
        }

        override suspend fun getAiSummary(
            articleId: String,
            version: String,
            language: String,
        ): ArticleAiSummaryEntity? = aiSummaries["$articleId::$version::$language"]

        override suspend fun getAllAiSummaries(): List<ArticleAiSummaryEntity> =
            aiSummaries.values.toList()

        override suspend fun upsertAiSummary(entity: ArticleAiSummaryEntity) {
            aiSummaries[entity.cacheKey] = entity
        }

        override suspend fun deleteAiSummariesForArticle(articleId: String) {
            aiSummaries.entries.removeAll { it.value.articleId == articleId }
        }

        override suspend fun clearAiSummaries(): Int {
            val count = aiSummaries.size
            aiSummaries.clear()
            return count
        }
    }
}
