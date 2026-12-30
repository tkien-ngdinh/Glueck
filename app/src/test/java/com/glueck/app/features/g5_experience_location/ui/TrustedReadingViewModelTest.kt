package com.glueck.app.features.g5_experience_location.ui

import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g5_experience_location.data.InsufficientArticleContentException
import com.glueck.app.features.g5_experience_location.model.AiConsentRequiredException
import com.glueck.app.features.g5_experience_location.model.ArticleAiSummary
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustedReadingViewModelTest : G5ViewModelFixture() {

    @Test
    fun filteringByTopicReturnsVerifiedArticlesAndTogglesDetail() = runTest(dispatcher) {
        val vm = readingViewModel()
        val all = vm.state.value.data<List<TrustedArticle>>()
        assertTrue(all.isNotEmpty())
        assertTrue(all.all { it.sourceOrganization.isNotBlank() && it.referenceCode.isNotBlank() })

        vm.selectTopic(ReadingTopic.MEDICATION_SAFETY)
        val filtered = vm.state.value.data<List<TrustedArticle>>()
        assertTrue(filtered.isNotEmpty())
        assertTrue(filtered.all { it.topic == ReadingTopic.MEDICATION_SAFETY })

        val targetId = filtered.first().articleId
        vm.toggleArticle(targetId)
        assertEquals(targetId, vm.expandedArticleId.value)
        vm.toggleArticle(targetId)
        assertEquals(null, vm.expandedArticleId.value)
    }

    @Test
    fun saveSourceAndTtsStateWorkForC15Acceptance() = runTest(dispatcher) {
        val vm = readingViewModel()
        val firstArticle = vm.state.value.data<List<TrustedArticle>>().first()

        // Save & filter saved-only
        vm.toggleSaveArticle(firstArticle.articleId)
        assertTrue(firstArticle.articleId in vm.savedArticleIds.value)
        vm.toggleSavedOnly()
        val savedList = vm.state.value.data<List<TrustedArticle>>()
        assertEquals(listOf(firstArticle.articleId), savedList.map { it.articleId })
        vm.toggleSavedOnly()

        // Open & close source
        vm.openArticleSource(firstArticle)
        assertEquals(firstArticle.articleId, vm.selectedSourceArticle.value?.articleId)
        vm.closeArticleSource()
        assertEquals(null, vm.selectedSourceArticle.value)

        // Start & stop TTS
        vm.toggleSpeakArticle(firstArticle.articleId)
        assertEquals(firstArticle.articleId, vm.speakingArticleId.value)
        vm.toggleSpeakArticle(firstArticle.articleId)
        assertEquals(null, vm.speakingArticleId.value)

        // Stale utteranceId from another article does not stop active TTS
        val secondArticle = vm.state.value.data<List<TrustedArticle>>()[1]
        vm.toggleSpeakArticle(secondArticle.articleId)
        vm.stopSpeaking(firstArticle.articleId)
        assertEquals(secondArticle.articleId, vm.speakingArticleId.value)
        vm.stopSpeaking(secondArticle.articleId)
        assertEquals(null, vm.speakingArticleId.value)
    }

    @Test
    fun expandingArticleMarksReadAndAgeGroupFiltersList() = runTest(dispatcher) {
        val vm = readingViewModel()
        val initial = vm.state.value.data<List<TrustedArticle>>()
        val target = initial.first()

        vm.toggleArticle(target.articleId)
        val afterRead = vm.state.value.data<List<TrustedArticle>>()
        assertTrue(afterRead.first { it.articleId == target.articleId }.isRead)

        vm.selectAgeGroup("ELDERLY")
        val elderlyOnly = vm.state.value.data<List<TrustedArticle>>()
        assertTrue(elderlyOnly.all { it.targetAgeGroup == "ELDERLY" || it.targetAgeGroup == "ALL" })
    }

    @Test
    fun bookmarkScrollAndHiddenTopicPersistAcrossViewModelRecreationAndResetOnAccountSwitch() = runTest(dispatcher) {
        signIn(com.glueck.app.core.auth.CareRole.OWNER)
        val vm1 = readingViewModel()
        val firstArticle = vm1.state.value.data<List<TrustedArticle>>().first()
        vm1.toggleSaveArticle(firstArticle.articleId)
        vm1.saveScrollPosition(
            articleId = com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingViewModel.FEED_SCROLL_KEY,
            itemIndex = 0,
            offsetPx = 420,
        )
        vm1.hideTopic(ReadingTopic.FALL_PREVENTION, "Theo phản hồi của bạn")

        // Simulate killing and reopening S15 with a fresh ViewModel backed by the same repository
        val vm2 = readingViewModel()
        assertTrue(firstArticle.articleId in vm2.savedArticleIds.value)
        assertEquals(
            420,
            vm2.scrollPositions.value[com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingViewModel.FEED_SCROLL_KEY]?.scrollOffsetPx,
        )
        assertTrue(vm2.topicPreferences.value[ReadingTopic.FALL_PREVENTION]?.hidden == true)
        val visibleAfterHide = vm2.state.value.data<List<TrustedArticle>>()
        assertTrue(visibleAfterHide.none { it.topic == ReadingTopic.FALL_PREVENTION })

        // Restoring the hidden topic brings those articles back
        vm2.restoreTopic(ReadingTopic.FALL_PREVENTION)
        val visibleAfterRestore = vm2.state.value.data<List<TrustedArticle>>()
        assertTrue(visibleAfterRestore.any { it.topic == ReadingTopic.FALL_PREVENTION })

        // Switching account clears in-memory state when repository is wiped on logout
        readingRepo.setBookmarked(firstArticle.articleId, false)
        auth.signOut()
        assertTrue(vm2.savedArticleIds.value.isEmpty())
    }

    @Test
    fun duplicateSaveScrollPositionSkipsRedundantRepositoryWrites() = runTest(dispatcher) {
        var saveCalls = 0
        val countingRepo = object : com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository by readingRepo {
            override suspend fun saveScrollPosition(articleId: String, itemIndex: Int, offsetPx: Int): Result<Unit> {
                saveCalls++
                return readingRepo.saveScrollPosition(articleId, itemIndex, offsetPx)
            }
        }
        val vm = com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingViewModel(auth, countingRepo)
        val key = com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingViewModel.FEED_SCROLL_KEY

        vm.saveScrollPosition(key, 0, 250)
        vm.saveScrollPosition(key, 0, 250)
        vm.saveScrollPosition(key, -1, 250) // coerces to (0, 250) -> still duplicate
        assertEquals(1, saveCalls)

        vm.saveScrollPosition(key, 0, 480)
        assertEquals(2, saveCalls)
    }

    @Test
    fun expandingArticleLoadsCachedAiSummaryOffline() = runTest(dispatcher) {
        val sampleSummary = ArticleAiSummary(
            articleId = "art-01",
            version = "v1",
            language = "vi",
            contentHash = "abc",
            summaryText = "Tóm tắt đã lưu ngoại tuyến.",
            fromCache = true,
            model = "gemini",
            generatedAtEpochMs = 1_760_000_000_000L,
        )
        val cachedRepo = object : TrustedReadingRepository by readingRepo {
            override suspend fun getCachedSummary(article: TrustedArticle, language: String): ArticleAiSummary? =
                if (article.articleId == "art-01") sampleSummary else null
        }
        val vm = TrustedReadingViewModel(auth, cachedRepo)
        vm.toggleArticle("art-01")
        assertEquals("Tóm tắt đã lưu ngoại tuyến.", vm.aiSummaries.value["art-01"]?.summaryText)
        assertTrue(vm.aiSummaries.value["art-01"]?.fromCache == true)
    }

    @Test
    fun requestAiSummaryHandlesSuccessAndTypedFallbacks() = runTest(dispatcher) {
        val articles = readingRepo.listArticles().getOrThrow()
        val art = articles.first()
        var nextResult: Result<ArticleAiSummary> = Result.success(
            ArticleAiSummary(
                articleId = art.articleId,
                version = "v1",
                language = "vi",
                contentHash = "hash1",
                summaryText = "Điểm chính bài đọc.",
                fromCache = false,
                model = "gemini",
                generatedAtEpochMs = 1_760_000_000_000L,
            ),
        )
        val repo = object : TrustedReadingRepository by readingRepo {
            override suspend fun summarizeArticle(
                article: TrustedArticle,
                language: String,
                forceRefresh: Boolean,
            ): Result<ArticleAiSummary> = nextResult
        }
        val vm = TrustedReadingViewModel(auth, repo)

        vm.requestAiSummary(art, language = "vi")
        assertEquals("Điểm chính bài đọc.", vm.aiSummaries.value[art.articleId]?.summaryText)
        assertFalse(art.articleId in vm.summarizingIds.value)

        nextResult = Result.failure(AiConsentRequiredException())
        vm.requestAiSummary(art, language = "vi", forceRefresh = true)
        assertEquals(R.string.g5_s15_ai_consent_required, vm.summaryErrorRes.value[art.articleId])
        assertTrue(art.articleId in vm.summaryConsentMissingIds.value)

        nextResult = Result.failure(InsufficientArticleContentException("too short"))
        vm.requestAiSummary(art, language = "vi", forceRefresh = true)
        assertEquals(R.string.g5_s15_ai_insufficient_content, vm.summaryErrorRes.value[art.articleId])
        assertFalse(art.articleId in vm.summaryConsentMissingIds.value)

        nextResult = Result.failure(ContractError.Network("offline"))
        vm.requestAiSummary(art, language = "vi", forceRefresh = true)
        assertEquals(R.string.g5_s15_ai_fallback_notice, vm.summaryErrorRes.value[art.articleId])
    }
}
