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

    private val _expandedArticleId = MutableStateFlow<String?>(null)
    val expandedArticleId: StateFlow<String?> = _expandedArticleId.asStateFlow()

    private val _state = MutableStateFlow<UiState<List<TrustedArticle>>>(UiState.Loading)
    val state: StateFlow<UiState<List<TrustedArticle>>> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(_selectedTopic, reload) { topic, _ -> topic }.collectLatest { topic ->
                load(topic)
            }
        }
    }

    fun retry() = reload.update { it + 1 }

    fun selectTopic(topic: ReadingTopic) {
        _selectedTopic.value = topic
    }

    fun toggleArticle(articleId: String) {
        _expandedArticleId.value = if (_expandedArticleId.value == articleId) null else articleId
    }

    private suspend fun load(topic: ReadingTopic) {
        repository.listArticles(topic)
            .onSuccess { list ->
                _state.value = if (list.isEmpty()) UiState.Empty else UiState.Success(list)
            }
            .onFailure { _state.value = UiState.Error(g5ErrorMessageRes(it)) }
    }
}
