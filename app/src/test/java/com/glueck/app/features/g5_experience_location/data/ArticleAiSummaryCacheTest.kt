package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.AiDataCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PrivacyConsentProvider
import com.glueck.app.core.database.ArticleAiSummaryEntity
import com.glueck.app.core.database.ArticleReadHistoryEntity
import com.glueck.app.core.database.ArticleReadingStateEntity
import com.glueck.app.core.database.CareArticleDao
import com.glueck.app.core.database.CareArticleEntity
import com.glueck.app.core.database.TopicPreferenceEntity
import com.glueck.app.features.g5_experience_location.model.AiConsentRequiredException
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleAiSummaryCacheTest {

    private var gatewayCalls = 0
    private var consentResult: Result<Boolean> = Result.success(true)
    private val dao = FakeSummaryDao()
    private val baseArticle = TrustedArticle(
        articleId = "art-01",
        title = "Chuẩn bị hồ sơ đi khám",
        summary = "Trích đoạn gốc an toàn.",
        body = "Mang theo toa thuốc hiện hành, sổ đo huyết áp 7 ngày gần nhất và thẻ bảo hiểm y tế khi đến phòng khám.",
        topic = ReadingTopic.ELDERLY_CARE,
        sourceOrganization = "Bộ Y tế",
        verifiedBy = "BS. Quân",
        publishedDateLabel = "18/12",
        referenceCode = "BYT-01",
        readMinutes = 4,
    )

    private var nextGatewayResult: (SummarizeArticleRequest) -> Result<SummarizeArticleResponse> = { req ->
        Result.success(
            SummarizeArticleResponse(
                articleId = req.articleId,
                version = req.version,
                contentHash = computeArticleBodySha256(req.body),
                summary = "Tóm tắt AI chuẩn xác từ bài viết.",
                isAiGenerated = true,
                cached = false,
                model = "gemini-2.5-flash",
                generatedAtUtc = "2026-12-30T10:00:00Z",
            ),
        )
    }

    private fun repo() = FirestoreCareArticleRepository(
        careArticleDao = dao,
        remote = object : CareArticleRemoteGateway {
            override suspend fun fetchModeratedArticles(): Result<List<TrustedArticle>> =
                Result.success(emptyList())
        },
        seedFallback = FakeTrustedReadingRepository(),
        aiGatewayClient = object : AiGatewayClient {
            override suspend fun requestAssistant(request: AssistantGatewayRequest) =
                Result.failure<AssistantGatewayResponse>(ContractError.NotFound())

            override suspend fun summarizeArticle(request: SummarizeArticleRequest): Result<SummarizeArticleResponse> {
                gatewayCalls++
                return nextGatewayResult(request)
            }
        },
        privacyConsentProvider = object : PrivacyConsentProvider {
            override suspend fun aiConsent(): Result<Boolean> = consentResult
        },
        clock = { 1_800_000_000_000L },
    )

    @Test
    fun cachesSummaryInRoomAndServesOfflineUntilBodyChanges() = runTest {
        val repository = repo()
        val online = repository.summarizeArticle(baseArticle, "vi").getOrThrow()
        assertFalse(online.fromCache)
        assertEquals(1, gatewayCalls)

        // Go offline: must serve cached summary without calling Render again
        nextGatewayResult = { Result.failure(ContractError.Network("Offline")) }
        val offline = repository.summarizeArticle(baseArticle, "vi").getOrThrow()
        assertTrue(offline.fromCache)
        assertEquals("Tóm tắt AI chuẩn xác từ bài viết.", offline.summaryText)
        assertEquals(1, gatewayCalls)

        // Body content changes -> cache automatically invalidated
        val edited = baseArticle.copy(body = baseArticle.body + " Bổ sung thêm hướng dẫn mới nhất từ bệnh viện.")
        assertNull(repository.getCachedSummary(edited, "vi"))
        assertTrue(repository.summarizeArticle(edited, "vi").exceptionOrNull() is ContractError.Network)
        assertEquals(2, gatewayCalls)
    }

    @Test
    fun rejectsShortArticlesAndMismatchedArticleIdWithoutCaching() = runTest {
        val repository = repo()
        val shortArticle = baseArticle.copy(body = "Bài quá ngắn dưới 80 ký tự.")
        assertTrue(repository.summarizeArticle(shortArticle, "vi").exceptionOrNull() is InsufficientArticleContentException)
        assertEquals(0, gatewayCalls)

        nextGatewayResult = { req ->
            Result.success(
                SummarizeArticleResponse(
                    articleId = "wrong-article-id",
                    version = req.version,
                    contentHash = computeArticleBodySha256(req.body),
                    summary = "Bị gắn nhầm mã bài",
                    isAiGenerated = true,
                    cached = false,
                    model = "gemini-2.5-flash",
                    generatedAtUtc = "2026-12-30T10:00:00Z",
                ),
            )
        }
        assertTrue(repository.summarizeArticle(baseArticle, "vi").exceptionOrNull() is ContractError.Conflict)
        assertNull(repository.getCachedSummary(baseArticle, "vi"))
    }

    @Test
    fun aiDataCleanupRegistryDeletesCachedSummariesAndReportsCount() = runTest {
        val repository = repo()
        repository.summarizeArticle(baseArticle, "vi").getOrThrow()
        assertNotNull(repository.getCachedSummary(baseArticle, "vi"))

        val registry = AiDataCleanupRegistry()
        registry.register("c15-ai-summaries") { dao.clearAiSummaries() }
        val report = registry.clearAll("u1")
        assertEquals(1, report.removedItems)
        assertNull(repository.getCachedSummary(baseArticle, "vi"))
    }

    @Test
    fun blocksRemoteSummaryWithAiConsentRequiredWhenConsentDisabledOrFailing() = runTest {
        val repository = repo()

        consentResult = Result.success(false)
        assertTrue(repository.summarizeArticle(baseArticle, "vi").exceptionOrNull() is AiConsentRequiredException)
        assertEquals(0, gatewayCalls)

        consentResult = Result.failure(IllegalStateException("boom"))
        assertTrue(repository.summarizeArticle(baseArticle, "vi").exceptionOrNull() is AiConsentRequiredException)
        assertEquals(0, gatewayCalls)

        consentResult = Result.success(true)
        val generated = repository.summarizeArticle(baseArticle, "vi").getOrThrow()
        assertFalse(generated.fromCache)
        assertEquals(1, gatewayCalls)

        consentResult = Result.success(false)
        val cached = repository.summarizeArticle(baseArticle, "vi", forceRefresh = false).getOrThrow()
        assertTrue(cached.fromCache)
        assertEquals(1, gatewayCalls)

        assertTrue(
            repository.summarizeArticle(baseArticle, "vi", forceRefresh = true).exceptionOrNull()
                is AiConsentRequiredException,
        )
        assertEquals(1, gatewayCalls)
    }

    private class FakeSummaryDao : CareArticleDao {
        private val summaries = linkedMapOf<String, ArticleAiSummaryEntity>()
        override suspend fun getAll(): List<CareArticleEntity> = emptyList()
        override suspend fun getByTopic(topic: String): List<CareArticleEntity> = emptyList()
        override suspend fun upsertAll(entities: List<CareArticleEntity>) = Unit
        override suspend fun deleteAllArticles() = Unit
        override suspend fun getReadArticleIds(): List<String> = emptyList()
        override suspend fun markRead(entity: ArticleReadHistoryEntity) = Unit
        override suspend fun clearReadHistory() = Unit
        override suspend fun getReadingStates(): List<ArticleReadingStateEntity> = emptyList()
        override suspend fun getReadingState(articleId: String): ArticleReadingStateEntity? = null
        override suspend fun upsertReadingState(entity: ArticleReadingStateEntity) = Unit
        override suspend fun clearReadingStates() = Unit
        override suspend fun getTopicPreferences(): List<TopicPreferenceEntity> = emptyList()
        override suspend fun upsertTopicPreference(entity: TopicPreferenceEntity) = Unit
        override suspend fun deleteTopicPreference(topic: String) = Unit
        override suspend fun clearTopicPreferences() = Unit
        override suspend fun getAiSummary(articleId: String, version: String, language: String) =
            summaries["$articleId::$version::$language"]
        override suspend fun getAllAiSummaries() = summaries.values.toList()
        override suspend fun upsertAiSummary(entity: ArticleAiSummaryEntity) {
            summaries[entity.cacheKey] = entity
        }
        override suspend fun deleteAiSummariesForArticle(articleId: String) {
            summaries.entries.removeAll { it.value.articleId == articleId }
        }
        override suspend fun clearAiSummaries(): Int {
            val count = summaries.size
            summaries.clear()
            return count
        }
    }
}
