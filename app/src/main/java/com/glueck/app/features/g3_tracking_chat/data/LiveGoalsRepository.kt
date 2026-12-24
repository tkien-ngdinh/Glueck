package com.glueck.app.features.g3_tracking_chat.data

import androidx.room.withTransaction
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.firestore.FieldValue
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

internal enum class GoalStatus { ACTIVE, PAUSED, ENDED }

internal val goalMetrics = listOf(HealthMetric.Steps, HealthMetric.Water, HealthMetric.Sleep)

internal data class SelfCareGoal(
    val id: String,
    val metric: HealthMetric,
    val dailyTarget: Double,
    val effectiveDay: Long,
    val status: GoalStatus,
    val createdAt: Long,
    val phaseChange: Boolean = true,
)

internal data class GoalProgressDay(
    val day: Long,
    val goal: SelfCareGoal?,
    val amount: Double?,
    val evidence: List<HealthReading>,
)

internal fun goalProgress(
    metric: HealthMetric,
    startDay: Long,
    goals: List<SelfCareGoal>,
    readings: List<HealthReading>,
    zone: TimeZone,
): List<GoalProgressDay> {
    val versions = goals.filter { it.metric == metric }
    val sources = readings.filter { it.metric == metric }.distinctBy { it.id ?: it }
    return (startDay until startDay + 7).map { day ->
        val start = startOfGoalDay(day, zone)
        val end = startOfGoalDay(day + 1, zone)
        val dailySources = sources.filter { reading ->
            val beganAt = reading.startedAt
            if (metric == HealthMetric.Sleep && beganAt != null) {
                beganAt < end && reading.at > start
            } else {
                reading.at in start until end
            }
        }
        // Sensor sessions are additive. A manual step reading is a daily total.
        val evidence = if (metric == HealthMetric.Steps) {
            dailySources.filterNot(HealthReading::manuallyAdded)
                .ifEmpty { listOfNotNull(dailySources.maxByOrNull(HealthReading::at)) }
        } else dailySources
        val amount = evidence.takeIf { it.isNotEmpty() }?.sumOf { reading ->
            val beganAt = reading.startedAt
            if (metric == HealthMetric.Sleep && beganAt != null) {
                (minOf(reading.at, end) - maxOf(beganAt, start)) / 3_600_000.0
            } else reading.value
        }
        GoalProgressDay(day, effectiveGoal(versions, day), amount, evidence)
    }
}

private val goalVersionOrder = compareBy(SelfCareGoal::effectiveDay, SelfCareGoal::createdAt, SelfCareGoal::id)

internal fun effectiveGoal(versions: List<SelfCareGoal>, day: Long): SelfCareGoal? {
    val applicable = versions.filter { it.effectiveDay <= day }
    val target = applicable.maxWithOrNull(goalVersionOrder) ?: return null
    val phase = applicable.filter(SelfCareGoal::phaseChange).maxWithOrNull(goalVersionOrder) ?: return null
    return target.copy(status = phase.status)
}

internal fun startOfGoalDay(day: Long, zone: TimeZone): Long {
    val utc = GregorianCalendar(TimeZone.getTimeZone("UTC"))
    utc.timeInMillis = day * DAY_MILLIS
    return GregorianCalendar(zone).apply {
        clear()
        set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

internal fun localGoalDay(at: Long, zone: TimeZone): Long =
    Math.floorDiv(at + zone.getOffset(at), DAY_MILLIS)

@Singleton
internal class LiveGoalsRepository @Inject constructor(
    private val firebase: G4FirebaseClients,
    private val access: G3Access,
    private val database: G3TrackingDatabase,
    cleanup: SessionCleanupRegistry,
) {
    private val dao = database.records()

    init {
        cleanup.register("g3-goals-room") { dao.clearAllGoalVersions() }
    }

    fun versions(target: G3Target) = access.observe(
        target, CareScope.HEALTH_TRACKING,
        onReadDenied = { dao.clearGoalVersions(target.accountId, target.profileId) },
    ) {
        goals(target).serverSnapshots().map { snapshot ->
            val rows = if (snapshot == null) {
                dao.goalVersions(target.accountId, target.profileId)
            } else database.withTransaction {
                access.assertCurrent(target)
                val confirmed = snapshot.documents.mapNotNull { doc ->
                    val metric = goalMetrics.firstOrNull { it.name == doc.get("metric") } ?: return@mapNotNull null
                    val dailyTarget = (doc.get("dailyTarget") as? Number)?.toDouble() ?: return@mapNotNull null
                    val effectiveDay = doc.getLong("effectiveDay") ?: return@mapNotNull null
                    val status = GoalStatus.entries.firstOrNull { it.name == doc.get("status") } ?: return@mapNotNull null
                    val createdAt = doc.getTimestamp("createdAt")?.toDate()?.time ?: return@mapNotNull null
                    if (dailyTarget <= 0 || !validReading(metric, dailyTarget)) return@mapNotNull null
                    val phaseChange = doc.getBoolean("phaseChange") ?: return@mapNotNull null
                    GoalVersionRow(
                        target.accountId, target.profileId, doc.id, metric.name, dailyTarget, effectiveDay,
                        createdAt, status.name, phaseChange,
                    )
                }
                dao.clearGoalVersions(target.accountId, target.profileId)
                dao.insertGoalVersions(confirmed)
                confirmed
            }
            UiState.Success(rows.map { row ->
                SelfCareGoal(
                    row.id, HealthMetric.valueOf(row.metric), row.dailyTarget, row.effectiveDay,
                    GoalStatus.valueOf(row.status), row.createdAt, row.phaseChange,
                )
            })
        }
    }

    suspend fun save(
        target: G3Target,
        operationId: UUID,
        metric: HealthMetric,
        dailyTarget: Double,
        effectiveDay: Long,
        status: GoalStatus,
        zone: TimeZone,
    ): Result<Unit> = g3Result {
        val today = localGoalDay(System.currentTimeMillis(), zone)
        if (metric !in goalMetrics || dailyTarget <= 0 || !validReading(metric, dailyTarget) ||
            effectiveDay !in today..(today + 7)
        ) throw ContractError.Conflict(message = "Invalid goal version")
        access.require(target, CareScope.HEALTH_TRACKING, CareAction.WRITE)
        val reference = goals(target).document(operationId.toString())
        val version = mapOf(
            "metric" to metric.name,
            "dailyTarget" to dailyTarget,
            "effectiveDay" to effectiveDay,
            "status" to status.name,
            "phaseChange" to (effectiveDay == today),
            "recordedByAccountId" to target.accountId,
        )
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            val existing = transaction.get(reference)
            if (!existing.exists()) {
                transaction.set(reference, version + ("createdAt" to FieldValue.serverTimestamp()))
            } else if (version.any { (key, value) ->
                    val stored = existing.get(key)
                    if (stored is Number && value is Number) stored.toDouble() != value.toDouble() else stored != value
                }
            ) throw ContractError.Conflict(message = "Goal version ID already used")
        }.await()
        access.assertCurrent(target)
    }

    private fun goals(target: G3Target) =
        firebase.firestore.collection("profiles").document(target.profileId).collection("goals")
}
