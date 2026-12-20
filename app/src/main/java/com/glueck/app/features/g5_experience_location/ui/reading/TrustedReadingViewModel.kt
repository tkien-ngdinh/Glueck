package com.glueck.app.features.g5_experience_location.ui.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.glueck.app.features.g5_experience_location.ui.common.g5ErrorMessageRes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class TrustedReadingViewModel @Inject constructor(
    private val repository: TrustedReadingRepository,
) : ViewModel() {

    private val reload = MutableStateFlow(0)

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

    private val _allArticles = MutableStateFlow<List<TrustedArticle>?>(null)
    private val _loadError = MutableStateFlow<Int?>(null)

    private val _state = MutableStateFlow<UiState<List<TrustedArticle>>>(UiState.Loading)
    val state: StateFlow<UiState<List<TrustedArticle>>> = _state.asStateFlow()

    init {
        // Remote fetch runs only on initial load and explicit retry().
        viewModelScope.launch {
            reload.collectLatest {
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
            ) { values ->
                val loaded = @Suppress("UNCHECKED_CAST") (values[0] as List<TrustedArticle>?)
                val errorRes = values[1] as Int?
                val topic = values[2] as ReadingTopic
                val ageGroup = values[3] as String?
                val query = values[4] as String
                val savedIds = @Suppress("UNCHECKED_CAST") (values[5] as Set<String>)
                val savedOnly = values[6] as Boolean
                FilterState(loaded, errorRes, topic, ageGroup, query, savedIds, savedOnly)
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
                    val matchesTopic = f.topic == ReadingTopic.ALL || article.topic == f.topic
                    val matchesAge = normalizedAge == null ||
                        article.targetAgeGroup.equals("ALL", ignoreCase = true) ||
                        article.targetAgeGroup.equals(normalizedAge, ignoreCase = true)
                    val matchesSaved = !f.savedOnly || article.articleId in f.savedIds
                    val matchesQuery = query.isEmpty() ||
                        article.title.lowercase().contains(query) ||
                        article.summary.lowercase().contains(query) ||
                        article.sourceOrganization.lowercase().contains(query)
                    matchesTopic && matchesAge && matchesSaved && matchesQuery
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
            viewModelScope.launch {
                repository.markArticleRead(articleId)
                _allArticles.update { list ->
                    list?.map { art ->
                        if (art.articleId == articleId) art.copy(isRead = true) else art
                    }
                }
            }
        }
    }

    fun toggleSaveArticle(articleId: String) {
        _savedArticleIds.update { current ->
            if (articleId in current) current - articleId else current + articleId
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
    )
}
