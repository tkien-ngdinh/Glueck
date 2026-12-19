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

    private val _state = MutableStateFlow<UiState<List<TrustedArticle>>>(UiState.Loading)
    val state: StateFlow<UiState<List<TrustedArticle>>> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                _selectedTopic,
                _selectedAgeGroup,
                _searchQuery,
                _savedArticleIds,
                _showSavedOnly,
                reload,
            ) { values ->
                FilterParams(
                    topic = values[0] as ReadingTopic,
                    ageGroup = values[1] as String?,
                    query = values[2] as String,
                    savedIds = @Suppress("UNCHECKED_CAST") (values[3] as Set<String>),
                    savedOnly = values[4] as Boolean,
                )
            }.collectLatest { params ->
                load(params)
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
                _state.update { current ->
                    if (current is UiState.Success) {
                        UiState.Success(
                            current.data.map { art ->
                                if (art.articleId == articleId) art.copy(isRead = true) else art
                            },
                        )
                    } else {
                        current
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

    private suspend fun load(params: FilterParams) {
        repository.listArticles(params.topic, params.ageGroup)
            .onSuccess { list ->
                val query = params.query.trim().lowercase()
                val filtered = list.filter { article ->
                    val matchesSaved = !params.savedOnly || article.articleId in params.savedIds
                    val matchesQuery = query.isEmpty() ||
                        article.title.lowercase().contains(query) ||
                        article.summary.lowercase().contains(query) ||
                        article.sourceOrganization.lowercase().contains(query)
                    matchesSaved && matchesQuery
                }
                _state.value = if (filtered.isEmpty()) UiState.Empty else UiState.Success(filtered)
            }
            .onFailure { _state.value = UiState.Error(g5ErrorMessageRes(it)) }
    }

    private data class FilterParams(
        val topic: ReadingTopic,
        val ageGroup: String?,
        val query: String,
        val savedIds: Set<String>,
        val savedOnly: Boolean,
    )
}
