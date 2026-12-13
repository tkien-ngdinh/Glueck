package com.glueck.app.features.g5_experience_location.ui

import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
}
