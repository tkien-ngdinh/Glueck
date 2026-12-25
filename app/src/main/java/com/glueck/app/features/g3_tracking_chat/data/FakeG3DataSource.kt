package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.R
import com.glueck.app.core.contracts.LocationShareCardRef
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal const val G3_DEMO_PROFILE = "profile-self-001"
internal const val G3_CHILD_PROFILE = "profile-child-01"
internal const val G3_DEMO_OWNER = "fake-owner-001"
internal const val G3_DEMO_CAREGIVER = "fake-family_caregiver-001"
internal const val DAY_MILLIS = 86_400_000L

internal enum class HealthMetric(val label: Int, val unit: Int, val seed: List<Double>) {
    Weight(R.string.g3_weight, R.string.g3_unit_kg, listOf(62.8, 62.5, 62.7, 62.3, 62.6, 62.2, 62.4)),
    Steps(R.string.g3_steps, R.string.g3_unit_steps, listOf(3680.0, 4750.0, 4150.0, 5630.0, 5190.0, 6420.0, 5120.0)),
    Sleep(R.string.g3_sleep, R.string.g3_unit_hours, listOf(6.5, 7.2, 6.8, 7.5, 7.1, 7.6, 7.3)),
    Water(R.string.g3_water, R.string.g3_unit_ml, emptyList()),
    BloodPressureSystolic(R.string.g3_systolic, R.string.g3_unit_mmhg, listOf(118.0, 120.0, 117.0, 121.0, 119.0, 120.0, 120.0)),
    BloodPressureDiastolic(R.string.g3_diastolic, R.string.g3_unit_mmhg, listOf(78.0, 80.0, 77.0, 81.0, 79.0, 80.0, 80.0)),
}

internal data class HealthReading(
    val metric: HealthMetric,
    val value: Double,
    val at: Long,
    val manuallyAdded: Boolean = false,
    val id: String? = null,
    val startedAt: Long? = null,
)

internal data class ChildMeasurement(
    val ageMonths: Int,
    val weightKg: Double,
    val heightCm: Double,
    val demoWeightPercentile: Int? = null,
    val demoHeightPercentile: Int? = null,
)

internal data class GoalVersion(val target: Int, val effectiveWeek: Long)

internal data class GoalDay(val day: Long, val steps: Int?)

internal data class GoalWeek(val version: GoalVersion, val days: List<GoalDay>)

internal data class DemoChannel(val id: String, val name: Int)

internal sealed interface ChatItem {
    val clientMessageId: String
    val at: Long

    data class Text(
        override val clientMessageId: String,
        override val at: Long,
        val outgoing: Boolean,
        val text: String = "",
        val sampleText: Int? = null,
    ) : ChatItem

    data class Call(val callId: String, override val at: Long) : ChatItem {
        override val clientMessageId: String = "call:$callId"
    }

    data class Location(
        override val clientMessageId: String,
        override val at: Long,
        val share: LocationShareCardRef,
    ) : ChatItem
}

@Singleton
class FakeG3DataSource internal constructor(internal val today: Long) {
    @Inject constructor() : this(TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis()))

    // Epoch day zero was a Thursday. The weekly demo always starts on Monday (UTC).
    internal val thisWeek = today - (today + 3) % 7
    internal val channels = listOf(
        DemoChannel("channel-family-01", R.string.g3_family_channel),
        DemoChannel("channel-care-01", R.string.g3_care_channel),
    )
    internal val measurements = listOf(
        ChildMeasurement(24, 11.8, 86.4),
        ChildMeasurement(27, 12.3, 89.1),
        ChildMeasurement(30, 12.9, 91.0),
        ChildMeasurement(33, 13.3, 93.0),
        // These two illustrative percentiles are supplied by assets/mock/who_maternal_child.json.
        ChildMeasurement(36, 13.9, 95.1, demoWeightPercentile = 50, demoHeightPercentile = 52),
    )

    private val _health = MutableStateFlow(
        HealthMetric.entries.flatMap { metric ->
            (0..13).mapNotNull { i ->
                val day = today - 13 + i
                val skippedStepDay = metric == HealthMetric.Steps && day < thisWeek && (day + 3) % 7 == 3L
                if (skippedStepDay || metric.seed.isEmpty()) null
                else HealthReading(metric, metric.seed[i % metric.seed.size], day * DAY_MILLIS + 28_800_000)
            }
        },
    )
    internal val health = _health.asStateFlow()
    private val _symptoms = MutableStateFlow<List<SymptomEvent>>(emptyList())
    internal val symptoms = _symptoms.asStateFlow()

    internal fun addSymptom(event: SymptomEvent) {
        _symptoms.update { events -> if (events.any { it.id == event.id }) events else events + event }
    }

    private val _goalVersions = MutableStateFlow(
        listOf(GoalVersion(4500, thisWeek - 7), GoalVersion(5000, thisWeek)),
    )
    internal val goalVersions = _goalVersions.asStateFlow()

    private val recentMessageTime = today * DAY_MILLIS + 29_520_000
    private val _messages = MutableStateFlow<Map<String, List<ChatItem>>>(
        mapOf(
            channels[0].id to listOf(
                ChatItem.Text("family-1", recentMessageTime - 660_000, false, sampleText = R.string.g3_chat_family_intro),
                ChatItem.Text("family-2", recentMessageTime - 300_000, true, sampleText = R.string.g3_chat_family_reply),
                ChatItem.Text("family-3", recentMessageTime, false, sampleText = R.string.g3_chat_family_followup),
            ),
            channels[1].id to listOf(
                ChatItem.Text("care-1", recentMessageTime, false, sampleText = R.string.g3_chat_care_intro),
            ),
        ),
    )
    internal val messages = _messages.asStateFlow()

    fun sampleChannelCount(): Int = channels.size

    internal fun addReading(metric: HealthMetric, value: Double, at: Long) {
        _health.update { it + HealthReading(metric, value, at, manuallyAdded = true) }
    }

    internal fun addBloodPressure(systolic: Int, diastolic: Int, at: Long) {
        _health.update { readings ->
            readings + HealthReading(HealthMetric.BloodPressureSystolic, systolic.toDouble(), at, manuallyAdded = true) +
                HealthReading(HealthMetric.BloodPressureDiastolic, diastolic.toDouble(), at, manuallyAdded = true)
        }
    }

    internal fun scheduleTarget(target: Int) {
        require(target in 1..100_000)
        val effectiveWeek = thisWeek + 7
        _goalVersions.update { versions ->
            versions.filterNot { it.effectiveWeek == effectiveWeek } + GoalVersion(target, effectiveWeek)
        }
    }

    internal fun goalWeek(week: Long, versions: List<GoalVersion>, readings: List<HealthReading>): GoalWeek {
        val version = versions.last { it.effectiveWeek <= week }
        val dailySteps = readings.filter { it.metric == HealthMetric.Steps }
            .groupBy { it.at / DAY_MILLIS }
        return GoalWeek(version, List(7) { index ->
            val day = week + index
            val lastReading = dailySteps[day]?.maxByOrNull { it.at }
            GoalDay(day, lastReading?.value?.toInt())
        })
    }

    internal fun append(channelId: String, message: ChatItem) {
        _messages.update { channels ->
            val existing = channels[channelId] ?: return@update channels
            if (existing.any { it.clientMessageId == message.clientMessageId }) channels
            else channels + (channelId to (existing + message))
        }
    }
}
