package com.glueck.app.features.g3_tracking_chat.data

import android.content.Context
import androidx.room.withTransaction
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendPushDispatcher
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await

@Singleton
internal class LiveTrackingRepository @Inject constructor(
    private val firebase: G4FirebaseClients,
    private val access: G3Access,
    private val database: G3TrackingDatabase,
    private val push: GlueckBackendPushDispatcher,
    private val serverTime: ServerTimeProvider,
    cleanup: SessionCleanupRegistry,
    @param:ApplicationContext private val context: Context,
) : HealthTimelineQuery {
    private val dao = database.records()

    init {
        cleanup.register("g3-tracking-room") {
            database.withTransaction {
                dao.clearAllJournal()
                dao.clearAllGrowth()
                dao.clearAllThresholds()
                dao.clearAllMaternalRecords()
            }
        }
    }

    fun journal(target: G3Target) = access.observe(
        target, CareScope.HEALTH_TRACKING,
        onReadDenied = { withContext(NonCancellable) { dao.clearJournal(target.accountId, target.profileId) } },
    ) {
        val snapshots = collection(target, "health_logs").serverSnapshots()
        snapshots.map { snapshot ->
            val rows = if (snapshot == null) dao.journal(target.accountId, target.profileId)
            else cacheJournal(target, snapshot.documents)
            UiState.Success(TrackingSnapshot(rows.mapNotNull { row ->
                HealthMetric.entries.firstOrNull { it.name == row.metric }?.let { metric ->
                    HealthReading(metric, row.value, row.occurredAt, row.source != "SENSOR", row.id, row.startedAt)
                }
            }, fromCache = snapshot == null))
        }
    }

    fun growth(target: G3Target) = access.observe(
        target, CareScope.MATERNAL_CHILD,
        onReadDenied = { withContext(NonCancellable) { dao.clearGrowth(target.accountId, target.profileId) } },
    ) {
        collection(target, "maternal_child").serverSnapshots().map { snapshot ->
            val records = if (snapshot == null) dao.growth(target.accountId, target.profileId)
            else {
                val rows = snapshot.documents.mapNotNull { it.growthRow(target) }
                database.withTransaction {
                    access.assertCurrent(target)
                    dao.clearGrowth(target.accountId, target.profileId)
                    dao.insertGrowth(rows)
                    dao.growth(target.accountId, target.profileId)
                }
            }
            UiState.Success(TrackingSnapshot(records.map { it.measurement() }, fromCache = snapshot == null))
        }
    }

    fun thresholds(target: G3Target) = access.observe(
        target, CareScope.HEALTH_TRACKING,
        onReadDenied = { withContext(NonCancellable) { dao.clearThresholds(target.accountId, target.profileId) } },
    ) {
        collection(target, "health_thresholds").serverSnapshots().map { snapshot ->
            val rows = if (snapshot == null) dao.thresholds(target.accountId, target.profileId)
            else database.withTransaction {
                access.assertCurrent(target)
                val confirmed = snapshot.documents.mapNotNull { thresholdRow(target, it.id, it.data.orEmpty()) }
                dao.clearThresholds(target.accountId, target.profileId)
                dao.insertThresholds(confirmed)
                confirmed
            }
            UiState.Success(rows.mapNotNull(ThresholdRow::toThreshold))
        }
    }

    suspend fun setThreshold(target: G3Target, metric: HealthMetric, lower: Double?, upper: Double?): Result<Unit> =
        g3Result {
            val threshold = UserThreshold(metric, lower, upper, System.currentTimeMillis(), target.accountId)
            if (!threshold.isValid) throw ContractError.Conflict(message = "Invalid threshold")
            access.require(target, CareScope.HEALTH_TRACKING, CareAction.WRITE)
            val ref = collection(target, "health_thresholds").document(metric.name)
            firebase.firestore.runTransaction { transaction ->
                access.assertCurrent(target)
                val previous = thresholdRow(target, metric.name, transaction.get(ref).data.orEmpty())
                if (previous?.lower != lower || previous?.upper != upper || previous?.setBy != target.accountId) {
                    transaction.set(ref, mapOf(
                        "lower" to lower,
                        "upper" to upper,
                        "effectiveAtEpochMillis" to threshold.effectiveAt,
                        "setByAccountId" to threshold.setBy,
                        "recordedAt" to FieldValue.serverTimestamp(),
                    ))
                }
            }.await()
            access.assertCurrent(target)
        }

    fun maternalRecords(target: G3Target) = access.observe(
        target, CareScope.MATERNAL_CHILD,
        onReadDenied = {
            withContext(NonCancellable) { dao.clearMaternalRecords(target.accountId, target.profileId) }
        },
    ) {
        collection(target, "maternal_child").serverSnapshots().map { snapshot ->
            val rows = if (snapshot == null) dao.maternalRecords(target.accountId, target.profileId)
            else database.withTransaction {
                access.assertCurrent(target)
                val confirmed = snapshot.documents.mapNotNull { maternalRecordRow(target, it.id, it.data.orEmpty()) }
                dao.clearMaternalRecords(target.accountId, target.profileId)
                dao.insertMaternalRecords(confirmed)
                dao.maternalRecords(target.accountId, target.profileId)
            }
            UiState.Success(MaternalRecordSnapshot(rows.mapNotNull(MaternalRecordRow::toRecord), fromCache = snapshot == null))
        }
    }

    /** Retain the same draft ID and expected revision on retry. */
    suspend fun saveMaternalRecord(
        target: G3Target, id: String, expectedRevision: Long?, payload: MaternalChildPayload,
    ): Result<Unit> = g3Result {
        if (!payload.isValid()) throw ContractError.Conflict(message = "Invalid maternal record")
        mutateMaternalRecord(target, id, expectedRevision, payload)
    }

    suspend fun deleteMaternalRecord(target: G3Target, id: String, expectedRevision: Long): Result<Unit> =
        g3Result { mutateMaternalRecord(target, id, expectedRevision, null) }

    private suspend fun mutateMaternalRecord(
        target: G3Target, id: String, expectedRevision: Long?, payload: MaternalChildPayload?,
    ) {
        if (id.isBlank() || '/' in id || id == "." || id == "..") {
            throw ContractError.Conflict(message = "Invalid maternal record ID")
        }
        access.require(target, CareScope.MATERNAL_CHILD, CareAction.WRITE)
        val ref = collection(target, "maternal_child").document(id)
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            val next = maternalWriteFields(target, id, transaction.get(ref).data, expectedRevision, payload)
            if (next != null) {
                if (payload == null) transaction.set(ref, next, SetOptions.merge())
                else transaction.set(ref, next)
            }
        }.await()
        access.assertCurrent(target)
    }

    suspend fun recordStepSession(target: G3Target, sessionId: UUID, steps: Int, endedAt: Long): Result<Unit> =
        g3Result {
            if (steps !in 1..100_000 || endedAt < 0) throw ContractError.Conflict(message = "Invalid step session")
            storeReadings(target, listOf(HealthReading(HealthMetric.Steps, steps.toDouble(), endedAt, id = "steps-$sessionId")))
        }
    suspend fun addJournal(
        target: G3Target,
        metric: HealthMetric,
        value: Double,
        occurredAtEpochMillis: Long = System.currentTimeMillis(),
        startedAtEpochMillis: Long? = null,
    ): Result<Unit> =
        g3Result {
            if (!validReading(metric, value)) throw ContractError.Conflict(message = "Invalid health reading")
            if (startedAtEpochMillis != null &&
                (metric != HealthMetric.Sleep || startedAtEpochMillis !in 1 until occurredAtEpochMillis ||
                    occurredAtEpochMillis - startedAtEpochMillis != kotlin.math.round(value * 3_600_000).toLong())
            ) throw ContractError.Conflict(message = "Invalid sleep interval")
            storeReadings(target, listOf(
                HealthReading(metric, value, occurredAtEpochMillis, true, UUID.randomUUID().toString(), startedAtEpochMillis),
            ))
        }
    suspend fun addBloodPressure(
        target: G3Target,
        systolic: Int,
        diastolic: Int,
        occurredAtEpochMillis: Long,
    ): Result<Unit> = g3Result {
        if (!validReading(HealthMetric.BloodPressureSystolic, systolic.toDouble()) ||
            !validReading(HealthMetric.BloodPressureDiastolic, diastolic.toDouble())
        ) throw ContractError.Conflict(message = "Invalid blood pressure reading")
        storeReadings(target, listOf(
            HealthReading(HealthMetric.BloodPressureSystolic, systolic.toDouble(), occurredAtEpochMillis, true, UUID.randomUUID().toString()),
            HealthReading(HealthMetric.BloodPressureDiastolic, diastolic.toDouble(), occurredAtEpochMillis, true, UUID.randomUUID().toString()),
        ))
    }
    fun symptoms(target: G3Target) = access.observe(target, CareScope.HEALTH_TRACKING) {
        collection(target, "symptom_events").orderBy("occurredAtEpochMillis").serverSnapshots().map { snapshot ->
            if (snapshot == null) return@map UiState.Loading
            UiState.Success(snapshot.documents.mapNotNull { doc ->
                val description = doc.getString("description") ?: return@mapNotNull null
                val occurredAt = doc.getLong("occurredAtEpochMillis") ?: return@mapNotNull null
                SymptomEvent(doc.id, description, occurredAt)
            })
        }
    }

    suspend fun currentSymptomTimeMillis(target: G3Target): Long =
        (serverTime.currentServerTimeMillis(target.accountId) ?: System.currentTimeMillis()).coerceAtLeast(1L)

    suspend fun recordSymptom(target: G3Target, event: SymptomEvent): Result<Unit> = g3Result {
        val description = event.description.trim()
        val referenceNow = currentSymptomTimeMillis(target)
        if (!isValidSymptomEvent(event, referenceNow)) throw ContractError.Conflict(message = "Invalid symptom")
        access.require(target, CareScope.HEALTH_TRACKING, CareAction.WRITE)
        val reference = collection(target, "symptom_events").document(event.id)
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            val existing = transaction.get(reference)
            if (!existing.exists()) {
                transaction.set(reference, mapOf(
                    "description" to description,
                    "occurredAtEpochMillis" to event.occurredAt,
                    "recordedByAccountId" to target.accountId,
                    "recordedAt" to FieldValue.serverTimestamp(),
                ))
            } else if (existing.getString("description") != description ||
                existing.getLong("occurredAtEpochMillis") != event.occurredAt ||
                existing.getString("recordedByAccountId") != target.accountId
            ) throw ContractError.Conflict(message = "Symptom ID already used")
        }.await()
        access.assertCurrent(target)
    }

    suspend fun addGrowth(target: G3Target, reading: GrowthMeasurement): Result<Unit> = g3Result {
        if (!reading.isValid) throw ContractError.Conflict(message = "Invalid growth measurement")
        val payload = BabyCareEvent(reading.measuredDay * DAY_MILLIS, BabyCareKind.CHILD_MEASUREMENT, measurement = reading)
        mutateMaternalRecord(target, UUID.randomUUID().toString(), null, payload)
    }

    private suspend fun storeReadings(target: G3Target, readings: List<HealthReading>) {
        access.require(target, CareScope.HEALTH_TRACKING, CareAction.WRITE)
        val logs = collection(target, "health_logs")
        val thresholds = collection(target, "health_thresholds")
        val pending = firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            val writes = readings.mapNotNull { reading ->
                val id = requireNotNull(reading.id)
                val reference = logs.document(id)
                val current = transaction.get(reference)
                val source = if (reading.manuallyAdded) "MANUAL" else "SENSOR"
                if (current.exists()) {
                    if (current.getString("metric") != reading.metric.name ||
                        current.getString("source") != source ||
                        (current.get("value") as? Number)?.toDouble() != reading.value ||
                        current.getLong("occurredAtEpochMillis") != reading.at ||
                        current.getLong("startedAtEpochMillis") != reading.startedAt ||
                        current.getString("recordedByAccountId") != target.accountId
                    ) throw ContractError.Conflict(message = "Health reading ID already used")
                    return@mapNotNull null
                }
                val threshold = transaction.get(thresholds.document(reading.metric.name))
                val exceeds = thresholdRow(target, threshold.id, threshold.data.orEmpty())
                    ?.toThreshold()?.exceededBy(reading) == true
                reference to (mapOf(
                    "metric" to reading.metric.name,
                    "value" to reading.value,
                    "occurredAtEpochMillis" to reading.at,
                    "source" to source,
                    "recordedByAccountId" to target.accountId,
                    "recordedAt" to FieldValue.serverTimestamp(),
                    "thresholdPushPending" to exceeds,
                ) + listOfNotNull(reading.startedAt?.let { "startedAtEpochMillis" to it }).toMap())
            }
            writes.forEach { (reference, fields) -> transaction.set(reference, fields) }
            writes.filter { (_, fields) -> fields["thresholdPushPending"] == true }.map { (reference, _) -> reference.id }
        }.await()
        access.assertCurrent(target)
        pending.forEach { id -> sendThresholdPush(target, id) }
    }

    suspend fun retryThresholdPushes(target: G3Target): Result<Unit> = g3Result {
        access.require(target, CareScope.HEALTH_TRACKING, CareAction.WRITE)
        val pending = collection(target, "health_logs").whereEqualTo("thresholdPushPending", true)
            .whereEqualTo("recordedByAccountId", target.accountId).limit(20)
            .get(Source.SERVER).await()
        pending.documents.forEach { sendThresholdPush(target, it.id) }
    }

    private suspend fun sendThresholdPush(target: G3Target, id: String) {
        g3Result {
            access.assertCurrent(target)
            val log = collection(target, "health_logs").document(id).get(Source.SERVER).await()
            if (log.getBoolean("thresholdPushPending") != true ||
                log.getString("recordedByAccountId") != target.accountId
            ) return@g3Result
            val recordedAt = log.getTimestamp("recordedAt") ?: return@g3Result
            val delivery = push.dispatchPushEvent(
                listOf(target.accountId),
                PushEventPayload(
                    eventId = "c07-${log.id}",
                    type = PushEventType.HEALTH_THRESHOLD_EXCEEDED,
                    targetRouteId = target.profileId,
                    genericTitleKey = PushGenericTitleKey.HEALTH_THRESHOLD,
                    occurredAtEpochMillis = recordedAt.toDate().time,
                    profileId = target.profileId,
                ),
            ).getOrThrow()
            access.assertCurrent(target)
            if (delivery.fcmSentCount > 0 || delivery.deduplicatedCount > 0) {
                log.reference.update("thresholdPushPending", false).await()
            }
        }
    }
    override suspend fun healthTimeline(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<HealthTimelineSnapshot> = readLiveHealthTimeline(
        access, profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis,
    ) { target ->
        val snapshot = collection(target, "health_logs").get(Source.SERVER).await()
        journalRows(target, snapshot.documents).map { row ->
            val metric = HealthMetric.valueOf(row.metric)
            HealthTimelineEntry(
                SourceRef(SourceType.HEALTH_LOG, row.id), row.occurredAt, row.recordedAt,
                context.getString(metric.label), row.value.toString(), context.getString(metric.unit),
            )
        }
    }

    private fun collection(target: G3Target, collection: String) =
        firebase.firestore.collection("profiles").document(target.profileId).collection(collection)

    private fun journalRows(target: G3Target, documents: List<DocumentSnapshot>): List<JournalRow> =
        documents.mapNotNull { doc ->
            val metric = HealthMetric.entries.firstOrNull { it.name == doc.get("metric") } ?: return@mapNotNull null
            val value = (doc.get("value") as? Number)?.toDouble()?.takeIf { validReading(metric, it) }
                ?: return@mapNotNull null
            val at = doc.get("occurredAtEpochMillis") as? Long ?: return@mapNotNull null
            val recordedAt = (doc.get("recordedAt") as? com.google.firebase.Timestamp)?.toDate()?.time
                ?: return@mapNotNull null
            val source = if (doc.get("source") == "SENSOR") "SENSOR" else "MANUAL"
            JournalRow(
                target.accountId, target.profileId, doc.id, metric.name, value, at, recordedAt, source,
                doc.getLong("startedAtEpochMillis")?.takeIf { metric == HealthMetric.Sleep && it in 1 until at },
            )
        }

    private suspend fun cacheJournal(target: G3Target, documents: List<DocumentSnapshot>): List<JournalRow> {
        val rows = journalRows(target, documents)
        return database.withTransaction {
            access.assertCurrent(target)
            dao.clearJournal(target.accountId, target.profileId)
            dao.insertJournal(rows)
            dao.journal(target.accountId, target.profileId)
        }
    }

    private fun DocumentSnapshot.growthRow(target: G3Target): GrowthRow? {
        if (get("type") != "CHILD_MEASUREMENT" || get("deleted") == true) return null
        val birthDay = get("birthEpochDay") as? Long
        val measuredDay = get("measuredEpochDay") as? Long ?: return null
        val sex = GrowthSex.entries.firstOrNull { it.name == get("sex") }
        val position = MeasurementPosition.entries.firstOrNull { it.name == get("position") }
        val kg = (get("weightKg") as? Number)?.toDouble() ?: return null
        val cm = (get("lengthOrHeightCm") as? Number)?.toDouble() ?: return null
        val row = GrowthRow(target.accountId, target.profileId, id, birthDay, measuredDay, sex?.name, kg, cm, position?.name)
        return row.takeIf { it.measurement().isValid }
    }

    private fun GrowthRow.measurement() = GrowthMeasurement(
        birthDay, measuredDay, sex?.let(GrowthSex::valueOf), weightKg, lengthOrHeightCm, position?.let(MeasurementPosition::valueOf),
    )
}

internal const val SYMPTOM_CLOCK_SKEW_MILLIS = 60_000L

internal fun isValidSymptomEvent(event: SymptomEvent, nowEpochMillis: Long): Boolean {
    val description = event.description.trim()
    return description.isNotEmpty() &&
        description.length <= 500 &&
        event.id.isNotBlank() &&
        '/' !in event.id &&
        event.id != "." &&
        event.id != ".." &&
        event.occurredAt in 1..(nowEpochMillis + SYMPTOM_CLOCK_SKEW_MILLIS)
}

internal fun validReading(metric: HealthMetric, value: Double): Boolean = when (metric) {
    HealthMetric.Weight -> value in 0.1..500.0
    HealthMetric.Steps -> value in 0.0..100_000.0 && value % 1.0 == 0.0
    HealthMetric.Sleep -> value in 0.0..24.0
    HealthMetric.Water -> value in 1.0..20_000.0 && value % 1.0 == 0.0
    HealthMetric.BloodPressureSystolic -> value in 40.0..250.0 && value % 1.0 == 0.0
    HealthMetric.BloodPressureDiastolic -> value in 20.0..150.0 && value % 1.0 == 0.0
}
