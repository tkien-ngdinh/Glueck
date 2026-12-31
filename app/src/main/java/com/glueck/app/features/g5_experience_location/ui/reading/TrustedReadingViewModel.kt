package com.glueck.app.features.g5_experience_location.ui.reading

import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.data.InsufficientArticleContentException
import com.glueck.app.features.g5_experience_location.model.AiConsentRequiredException
import com.glueck.app.features.g5_experience_location.model.ArticleAiSummary
import com.glueck.app.features.g5_experience_location.model.ArticleReadingState
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TopicPreference
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class TrustedReadingViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val repository: TrustedReadingRepository,
) : ViewModel() {

    private val reload = MutableStateFlow(0)
    private var lastAccountUid: String? = null

    private val _selectedTopic = MutableStateFlow(ReadingTopic.ALL)
    val selectedTopic: StateFlow<ReadingTopic> = _selectedTopic.asStateFlow()

    private val _selectedAgeGroup = MutableStateFlow<String?>(null)
    val selectedAgeGroup: StateFlow<String?> = _selectedAgeGroup.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _savedArticleIds = MutableStateFlow<Set<String>>(emptySet())
    val savedArticleIds: StateFlow<Set<String>> = _savedArticleIds.asStateFlow()

    private val _showSavedOnly = MutableStateFlow(false)
    val showSavedOnly: StateFlow<Boolean> = _showSavedOnly.asStateFlow()

    private val _expandedArticleId = MutableStateFlow<String?>(null)
    val expandedArticleId: StateFlow<String?> = _expandedArticleId.asStateFlow()

    private val _selectedSourceArticle = MutableStateFlow<TrustedArticle?>(null)
    val selectedSourceArticle: StateFlow<TrustedArticle?> = _selectedSourceArticle.asStateFlow()

    private val _speakingArticleId = MutableStateFlow<String?>(null)
    val speakingArticleId: StateFlow<String?> = _speakingArticleId.asStateFlow()

    private val _scrollPositions = MutableStateFlow<Map<String, ArticleReadingState>>(emptyMap())
    val scrollPositions: StateFlow<Map<String, ArticleReadingState>> = _scrollPositions.asStateFlow()

    private val _topicPreferences = MutableStateFlow<Map<ReadingTopic, TopicPreference>>(emptyMap())
    val topicPreferences: StateFlow<Map<ReadingTopic, TopicPreference>> = _topicPreferences.asStateFlow()

    private val _aiSummaries = MutableStateFlow<Map<String, ArticleAiSummary>>(emptyMap())
    val aiSummaries: StateFlow<Map<String, ArticleAiSummary>> = _aiSummaries.asStateFlow()

    private val _summarizingIds = MutableStateFlow<Set<String>>(emptySet())
    val summarizingIds: StateFlow<Set<String>> = _summarizingIds.asStateFlow()

    private val _summaryErrorRes = MutableStateFlow<Map<String, Int>>(emptyMap())
    val summaryErrorRes: StateFlow<Map<String, Int>> = _summaryErrorRes.asStateFlow()

    private val _summaryConsentMissingIds = MutableStateFlow<Set<String>>(emptySet())
    val summaryConsentMissingIds: StateFlow<Set<String>> = _summaryConsentMissingIds.asStateFlow()

    private val _allArticles = MutableStateFlow<List<TrustedArticle>?>(null)
    private val _loadError = MutableStateFlow<Int?>(null)

    private val _state = MutableStateFlow<UiState<List<TrustedArticle>>>(UiState.Loading)
    val state: StateFlow<UiState<List<TrustedArticle>>> = _state.asStateFlow()

    init {
        // Reload persisted state whenever the active account changes or user explicitly retries.
        viewModelScope.launch {
            combine(
                auth.currentSession.map { if (it.isSignedIn) it.uid else "" }.distinctUntilChanged(),
                reload,
            ) { uid, _ -> uid }.collectLatest { uid ->
                if (lastAccountUid != null && lastAccountUid != uid) {
                    _savedArticleIds.value = emptySet()
                    _scrollPositions.value = emptyMap()
                    _topicPreferences.value = emptyMap()
                    _expandedArticleId.value = null
                    _selectedSourceArticle.value = null
                    _speakingArticleId.value = null
                    _showSavedOnly.value = false
                    _aiSummaries.value = emptyMap()
                    _summarizingIds.value = emptySet()
                    _summaryErrorRes.value = emptyMap()
                    _summaryConsentMissingIds.value = emptySet()
                }
                lastAccountUid = uid
                fetchArticles()
            }
        }

        // Local filtering never hits Firestore again.
        viewModelScope.launch {
            combine(
                _allArticles,
                _loadError,
                _selectedTopic,
                _selectedAgeGroup,
                _searchQuery,
                _savedArticleIds,
                _showSavedOnly,
                _topicPreferences,
            ) { values ->
                val loaded = @Suppress("UNCHECKED_CAST") (values[0] as List<TrustedArticle>?)
                val errorRes = values[1] as Int?
                val topic = values[2] as ReadingTopic
                val ageGroup = values[3] as String?
                val query = values[4] as String
                val savedIds = @Suppress("UNCHECKED_CAST") (values[5] as Set<String>)
                val savedOnly = values[6] as Boolean
                val prefs = @Suppress("UNCHECKED_CAST") (values[7] as Map<ReadingTopic, TopicPreference>)
                FilterState(loaded, errorRes, topic, ageGroup, query, savedIds, savedOnly, prefs)
            }.collectLatest { f ->
                if (f.errorRes != null) {
                    _state.value = UiState.Error(f.errorRes)
                    return@collectLatest
                }
                val loaded = f.loaded ?: run {
                    _state.value = UiState.Loading
                    return@collectLatest
                }
                val normalizedAge = f.ageGroup?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "ALL" }
                val query = f.query.trim().lowercase()
                val filtered = loaded.filter { article ->
                    val isHiddenTopic = f.topicPreferences[article.topic]?.hidden == true &&
                        f.topic != article.topic &&
                        !f.savedOnly
                    val matchesTopic = f.topic == ReadingTopic.ALL || article.topic == f.topic
                    val matchesAge = normalizedAge == null ||
                        article.targetAgeGroup.equals("ALL", ignoreCase = true) ||
                        article.targetAgeGroup.equals(normalizedAge, ignoreCase = true)
                    val matchesSaved = !f.savedOnly || article.articleId in f.savedIds
                    val matchesQuery = query.isEmpty() ||
                        article.title.lowercase().contains(query) ||
                        article.summary.lowercase().contains(query) ||
                        article.sourceOrganization.lowercase().contains(query)
                    !isHiddenTopic && matchesTopic && matchesAge && matchesSaved && matchesQuery
                }
                _state.value = if (filtered.isEmpty()) UiState.Empty else UiState.Success(filtered)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun selectTopic(topic: ReadingTopic) {
        _selectedTopic.value = topic
    }

    fun selectAgeGroup(ageGroup: String?) {
        _selectedAgeGroup.value = ageGroup
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleArticle(articleId: String) {
        val expanding = _expandedArticleId.value != articleId
        _expandedArticleId.value = if (expanding) articleId else null
        if (expanding) {
            val article = _allArticles.value?.firstOrNull { it.articleId == articleId }
            viewModelScope.launch {
                repository.markArticleRead(articleId)
                _allArticles.update { list ->
                    list?.map { art ->
                        if (art.articleId == articleId) art.copy(isRead = true) else art
                    }
                }
                if (article != null && _aiSummaries.value[articleId] == null) {
                    val cached = repository.getCachedSummary(article, currentLanguage())
                    if (cached != null) {
                        _aiSummaries.update { it + (articleId to cached) }
                    }
                }
            }
        }
    }

    fun requestAiSummary(
        article: TrustedArticle,
        language: String = currentLanguage(),
        forceRefresh: Boolean = false,
    ) {
        val id = article.articleId
        if (id in _summarizingIds.value) return
        _expandedArticleId.value = id
        _summarizingIds.update { it + id }
        _summaryErrorRes.update { it - id }
        _summaryConsentMissingIds.update { it - id }

        viewModelScope.launch {
            try {
                repository.summarizeArticle(article, language, forceRefresh)
                    .onSuccess { summary ->
                        _aiSummaries.update { it + (id to summary) }
                    }
                    .onFailure { err ->
                        val errRes = when (err) {
                            is AiConsentRequiredException -> {
                                _summaryConsentMissingIds.update { it + id }
                                R.string.g5_s15_ai_consent_required
                            }
                            is InsufficientArticleContentException -> R.string.g5_s15_ai_insufficient_content
                            else -> R.string.g5_s15_ai_fallback_notice
                        }
                        _summaryErrorRes.update { it + (id to errRes) }
                    }
            } finally {
                _summarizingIds.update { it - id }
            }
        }
    }

    fun clearConsentErrors() {
        val missing = _summaryConsentMissingIds.value
        if (missing.isEmpty()) return
        _summaryConsentMissingIds.value = emptySet()
        _summaryErrorRes.update { current ->
            current.filterValues { it != R.string.g5_s15_ai_consent_required }
        }
    }

    private fun currentLanguage(): String {
        val appLocale = AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault()
        return if (appLocale.language.equals("en", ignoreCase = true)) "en" else "vi"
    }

    fun toggleSaveArticle(articleId: String) {
        val willSave = articleId !in _savedArticleIds.value
        _savedArticleIds.update { current ->
            if (willSave) current + articleId else current - articleId
        }
        viewModelScope.launch {
            repository.setBookmarked(articleId, willSave)
        }
    }

    fun saveScrollPosition(articleId: String, itemIndex: Int, offsetPx: Int) {
        val coercedIndex = itemIndex.coerceAtLeast(0)
        val coercedOffset = offsetPx.coerceAtLeast(0)
        val existing = _scrollPositions.value[articleId]
        if (existing != null &&
            existing.scrollItemIndex == coercedIndex &&
            existing.scrollOffsetPx == coercedOffset
        ) {
            return
        }
        val next = ArticleReadingState(
            articleId = articleId,
            isBookmarked = articleId in _savedArticleIds.value,
            scrollItemIndex = coercedIndex,
            scrollOffsetPx = coercedOffset,
        )
        _scrollPositions.update { it + (articleId to next) }
        viewModelScope.launch {
            repository.saveScrollPosition(articleId, coercedIndex, coercedOffset)
        }
    }

    fun hideTopic(topic: ReadingTopic, reasonLabel: String = "") {
        if (topic == ReadingTopic.ALL) return
        val pref = TopicPreference(
            topic = topic,
            hidden = true,
            reducedFrequency = true,
            reasonLabel = reasonLabel,
        )
        _topicPreferences.update { it + (topic to pref) }
        viewModelScope.launch {
            repository.setTopicPreference(pref)
        }
    }

    fun restoreTopic(topic: ReadingTopic) {
        _topicPreferences.update { it - topic }
        viewModelScope.launch {
            repository.clearTopicPreference(topic)
        }
    }

    fun toggleSavedOnly() {
        _showSavedOnly.update { !it }
    }

    fun openArticleSource(article: TrustedArticle) {
        _selectedSourceArticle.value = article
    }

    fun closeArticleSource() {
        _selectedSourceArticle.value = null
    }

    fun toggleSpeakArticle(articleId: String) {
        _speakingArticleId.update { current ->
            if (current == articleId) null else articleId
        }
    }

    fun stopSpeaking(utteranceId: String? = null) {
        _speakingArticleId.update { current ->
            if (utteranceId == null || current == utteranceId) null else current
        }
    }

    private suspend fun fetchArticles() {
        _loadError.value = null
        val readingStates = repository.getReadingStates()
        _scrollPositions.value = readingStates
        _savedArticleIds.value = readingStates.filterValues { it.isBookmarked }.keys
        _topicPreferences.value = repository.getTopicPreferences()
        repository.listArticles(ReadingTopic.ALL, ageGroup = null)
            .onSuccess { list ->
                _allArticles.value = list
            }
            .onFailure {
                _loadError.value = g5ErrorMessageRes(it)
            }
    }

    private data class FilterState(
        val loaded: List<TrustedArticle>?,
        val errorRes: Int?,
        val topic: ReadingTopic,
        val ageGroup: String?,
        val query: String,
        val savedIds: Set<String>,
        val savedOnly: Boolean,
        val topicPreferences: Map<ReadingTopic, TopicPreference>,
    )

    companion object {
        const val FEED_SCROLL_KEY = "__feed__"
    }
}
