package com.glueck.app.features.g3_tracking_chat.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.glueck.app.features.g3_tracking_chat.data.ChildMeasurement
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.FakeG3DataSource
import com.glueck.app.features.g3_tracking_chat.data.GoalWeek
import com.glueck.app.features.g3_tracking_chat.data.HealthMetric
import com.glueck.app.features.g3_tracking_chat.data.HealthReading
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

internal data class TrackingState(
    val metric: HealthMetric,
    val days: Int,
    val readings: List<HealthReading>,
)

@HiltViewModel
class HealthJournalViewModel @Inject constructor(private val data: FakeG3DataSource) : ViewModel() {
    private val metric = MutableStateFlow(HealthMetric.Weight)
    private val period = MutableStateFlow(7)
    internal val state = combine(metric, period, data.health, ::filtered)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), filtered(metric.value, period.value, data.health.value))

    private fun filtered(metric: HealthMetric, days: Int, readings: List<HealthReading>): TrackingState {
        val from = (data.today - days + 1) * DAY_MILLIS
        return TrackingState(
            metric, days, readings.filter { it.metric == metric && it.at >= from }.sortedBy { it.at },
        )
    }

    internal fun select(metric: HealthMetric) { this.metric.value = metric }

    internal fun setPeriod(days: Int) { period.value = days }

    internal fun add(metric: HealthMetric, value: Double): Boolean {
        val valid = when (metric) {
            HealthMetric.Weight -> value in 0.1..500.0
            HealthMetric.Steps -> value in 0.0..100_000.0 && value % 1.0 == 0.0
            HealthMetric.Sleep -> value in 0.0..24.0
        }
        if (!valid) return false
        data.addReading(metric, value, System.currentTimeMillis())
        return true
    }
}

@HiltViewModel
class MaternalChildViewModel @Inject constructor(data: FakeG3DataSource) : ViewModel() {
    internal val measurements: List<ChildMeasurement> = data.measurements
    private val _showHeight = MutableStateFlow(false)
    internal val showHeight = _showHeight.asStateFlow()

    internal fun showHeight(show: Boolean) { _showHeight.value = show }
}

internal data class GoalsState(val offset: Int, val week: GoalWeek, val nextWeek: Long)

@HiltViewModel
class GoalsViewModel @Inject constructor(private val data: FakeG3DataSource) : ViewModel() {
    private val offset = MutableStateFlow(0)
    internal val state = combine(offset, data.goalVersions, data.health) { offset, versions, readings ->
        GoalsState(offset, data.goalWeek(data.thisWeek + offset * 7, versions, readings), data.thisWeek + 7)
    }.stateIn(
        viewModelScope, SharingStarted.Eagerly,
        GoalsState(0, data.goalWeek(data.thisWeek, data.goalVersions.value, data.health.value), data.thisWeek + 7),
    )

    internal fun selectWeek(offset: Int) { this.offset.value = offset.coerceIn(-1, 1) }

    internal fun scheduleTarget(target: Int) {
        data.scheduleTarget(target)
        selectWeek(1)
    }
}
