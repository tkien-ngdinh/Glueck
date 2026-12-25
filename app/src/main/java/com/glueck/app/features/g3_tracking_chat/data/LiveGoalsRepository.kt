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
import kotlinx.coroutines.flow.Flow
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
                beganAt in 1 until reading.at && beganAt < end && reading.at > start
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
            if (metric == HealthMetric.Sleep && beganAt != null && beganAt in 1 until reading.at) {
                ((minOf(reading.at, end) - maxOf(beganAt, start)) / 3_600_000.0).coerceAtLeast(0.0)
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

internal interface GoalVersionCache {
    suspend fun goalVersions(accountId: String, profileId: String): List<GoalVersionRow>
    suspend fun replaceGoalVersions(target: G3Target, rows: List<GoalVersionRow>)
    suspend fun clearGoalVersions(accountId: String, profileId: String)
    suspend fun clearAllGoalVersions()
}

internal interface GoalRemoteSource {
    fun observeServerVersions(target: G3Target): Flow<List<GoalVersionRow>?>
    suspend fun saveVersion(target: G3Target, id: String, version: Map<String, Any>)
}

@Singleton
internal class LiveGoalsRepository internal constructor(
    private val access: G3Access,
    cleanup: SessionCleanupRegistry,
    private val cache: GoalVersionCache,
    private val remote: GoalRemoteSource,
) {
    @Inject
    constructor(
        firebase: G4FirebaseClients,
        access: G3Access,
        database: G3TrackingDatabase,
        cleanup: SessionCleanupRegistry,
    ) : this(
        access = access,
        cleanup = cleanup,
        cache = RoomGoalVersionCache(database, access),
        remote = FirestoreGoalRemoteSource(firebase, access),
    )

    init {
        cleanup.register("g3-goals-room") { cache.clearAllGoalVersions() }
    }

    fun versions(target: G3Target) = access.observe(
        target, CareScope.HEALTH_TRACKING,
        onReadDenied = { cache.clearGoalVersions(target.accountId, target.profileId) },
    ) {
        remote.observeServerVersions(target).map { serverRows ->
            val rows = if (serverRows == null) {
                cache.goalVersions(target.accountId, target.profileId)
            } else {
                cache.replaceGoalVersions(target, serverRows)
                serverRows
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
        val version: Map<String, Any> = mapOf(
            "metric" to metric.name,
            "dailyTarget" to dailyTarget,
            "effectiveDay" to effectiveDay,
            "status" to status.name,
            "phaseChange" to (effectiveDay == today),
            "recordedByAccountId" to target.accountId,
        )
        remote.saveVersion(target, operationId.toString(), version)
        access.assertCurrent(target)
    }
}

private class RoomGoalVersionCache(
    private val database: G3TrackingDatabase,
    private val access: G3Access,
) : GoalVersionCache {
    private val dao = database.records()

    override suspend fun goalVersions(accountId: String, profileId: String): List<GoalVersionRow> =
        dao.goalVersions(accountId, profileId)

    override suspend fun replaceGoalVersions(target: G3Target, rows: List<GoalVersionRow>) {
        database.withTransaction {
            access.assertCurrent(target)
            dao.clearGoalVersions(target.accountId, target.profileId)
            dao.insertGoalVersions(rows)
        }
    }

    override suspend fun clearGoalVersions(accountId: String, profileId: String) {
        dao.clearGoalVersions(accountId, profileId)
    }

    override suspend fun clearAllGoalVersions() {
        dao.clearAllGoalVersions()
    }
}

private class FirestoreGoalRemoteSource(
    private val firebase: G4FirebaseClients,
    private val access: G3Access,
) : GoalRemoteSource {
    override fun observeServerVersions(target: G3Target): Flow<List<GoalVersionRow>?> =
        goals(target).serverSnapshots().map { snapshot ->
            snapshot?.documents?.mapNotNull { doc ->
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
        }

    override suspend fun saveVersion(target: G3Target, id: String, version: Map<String, Any>) {
        val reference = goals(target).document(id)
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
    }

    private fun goals(target: G3Target) =
        firebase.firestore.collection("profiles").document(target.profileId).collection("goals")
}
