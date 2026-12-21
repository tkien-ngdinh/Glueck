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
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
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
                    HealthReading(metric, row.value, row.occurredAt, row.source != "SENSOR")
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
            val ref = collection(target, "health_logs").document("steps-$sessionId")
            access.require(target, CareScope.HEALTH_TRACKING, CareAction.WRITE)
            firebase.firestore.runTransaction { transaction ->
                access.assertCurrent(target)
                val previous = transaction.get(ref)
                if (previous.exists()) {
                    if (previous.get("metric") != HealthMetric.Steps.name || previous.get("source") != "SENSOR" ||
                        (previous.get("value") as? Number)?.toInt() != steps ||
                        previous.getLong("occurredAtEpochMillis") != endedAt ||
                        previous.getString("recordedByAccountId") != target.accountId
                    ) throw ContractError.Conflict(message = "Step session already recorded")
                } else transaction.set(ref, mapOf(
                    "metric" to HealthMetric.Steps.name,
                    "value" to steps,
                    "occurredAtEpochMillis" to endedAt,
                    "source" to "SENSOR",
                    "recordedByAccountId" to target.accountId,
                    "recordedAt" to FieldValue.serverTimestamp(),
                ))
            }.await()
            access.assertCurrent(target)
        }

    suspend fun addJournal(
        target: G3Target,
        metric: HealthMetric,
        value: Double,
        occurredAtEpochMillis: Long = System.currentTimeMillis(),
    ): Result<Unit> =
        g3Result {
            if (!validReading(metric, value)) throw ContractError.Conflict(message = "Invalid health reading")
            add(target, CareScope.HEALTH_TRACKING, "health_logs", mapOf(
                "metric" to metric.name,
                "value" to value,
                "occurredAtEpochMillis" to occurredAtEpochMillis,
                "source" to "MANUAL",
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
        access.require(target, CareScope.HEALTH_TRACKING, CareAction.WRITE)
        val records = collection(target, "health_logs")
        val common = mapOf("occurredAtEpochMillis" to occurredAtEpochMillis, "source" to "MANUAL")
        val batch = firebase.firestore.batch()
        batch.set(records.document(UUID.randomUUID().toString()), common + mapOf(
            "metric" to HealthMetric.BloodPressureSystolic.name,
            "value" to systolic,
        ))
        batch.set(records.document(UUID.randomUUID().toString()), common + mapOf(
            "metric" to HealthMetric.BloodPressureDiastolic.name,
            "value" to diastolic,
        ))
        batch.commit().await()
        access.assertCurrent(target)
    }

    suspend fun addGrowth(target: G3Target, reading: GrowthMeasurement): Result<Unit> = g3Result {
        if (!reading.isValid) throw ContractError.Conflict(message = "Invalid growth measurement")
        val payload = BabyCareEvent(reading.measuredDay * DAY_MILLIS, BabyCareKind.CHILD_MEASUREMENT, measurement = reading)
        mutateMaternalRecord(target, UUID.randomUUID().toString(), null, payload)
    }

    private suspend fun add(target: G3Target, scope: CareScope, collection: String, values: Map<String, Any?>) {
        val reference = collection(target, collection).document(UUID.randomUUID().toString())
        access.require(target, scope, CareAction.WRITE)
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            transaction.set(reference, values + mapOf(
                "recordedByAccountId" to target.accountId,
                "recordedAt" to FieldValue.serverTimestamp(),
            ))
        }.await()
        access.assertCurrent(target)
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
            JournalRow(target.accountId, target.profileId, doc.id, metric.name, value, at, recordedAt, source)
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

internal fun validReading(metric: HealthMetric, value: Double): Boolean = when (metric) {
    HealthMetric.Weight -> value in 0.1..500.0
    HealthMetric.Steps -> value in 0.0..100_000.0 && value % 1.0 == 0.0
    HealthMetric.Sleep -> value in 0.0..24.0
    HealthMetric.BloodPressureSystolic -> value in 40.0..250.0 && value % 1.0 == 0.0
    HealthMetric.BloodPressureDiastolic -> value in 20.0..150.0 && value % 1.0 == 0.0
}
