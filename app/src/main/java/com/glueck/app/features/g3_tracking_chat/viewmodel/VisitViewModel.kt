package com.glueck.app.features.g3_tracking_chat.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.VisitGroup
import com.glueck.app.features.g3_tracking_chat.data.VisitPreview
import com.glueck.app.features.g3_tracking_chat.data.previewEntries
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private data class VisitRequest(val profileId: String, val visitId: String)

@HiltViewModel
class VisitViewModel @Inject constructor(
    private val visits: VisitSummaryProvider,
    private val timeline: HealthTimelineQuery,
) : ViewModel() {
    private val _state = MutableStateFlow<UiState<VisitPreview>>(UiState.Loading)
    internal val state = _state.asStateFlow()
    private val _period = MutableStateFlow(14)
    internal val period = _period.asStateFlow()
    private val _groups = MutableStateFlow(VisitGroup.entries.toSet())
    internal val groups = _groups.asStateFlow()
    private var request: VisitRequest? = null
    private var loadJob: Job? = null

    fun open(profileId: String, visitId: String) {
        request = VisitRequest(profileId, visitId)
        reload()
    }

    internal fun setPeriod(days: Int) {
        _period.value = days
        reload()
    }

    internal fun toggle(group: VisitGroup) {
        val current = _groups.value
        _groups.value = if (group in current) current - group else current + group
        reload()
    }

    internal fun reload() {
        val (profileId, visitId) = request ?: return
        val days = _period.value
        val includedGroups = _groups.value
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.value = UiState.Loading
            val result = visits.visitSummary(profileId, visitId).mapCatching { visit ->
                check(visit.profileId == profileId && visit.visitId == visitId)
                val until = (visit.scheduledAtEpochMillis / DAY_MILLIS + 1) * DAY_MILLIS
                val from = until - days * DAY_MILLIS
                val snapshot = timeline.healthTimeline(profileId, from, until).getOrThrow()
                VisitPreview(visit, from, until, snapshot.previewEntries(profileId, from, until, includedGroups))
            }
            _state.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    when (error) {
                        is ContractError.NotFound -> UiState.Empty
                        else -> UiState.Error(g3ErrorMessage(error))
                    }
                },
            )
        }
    }
}

internal fun g3ErrorMessage(error: Throwable): Int = when (error) {
    is ContractError.Forbidden, is ContractError.Unauthenticated -> R.string.g3_permission
    is ContractError.Expired -> R.string.g3_expired
    is ContractError.Busy -> R.string.g3_busy
    else -> R.string.state_error_generic
}
