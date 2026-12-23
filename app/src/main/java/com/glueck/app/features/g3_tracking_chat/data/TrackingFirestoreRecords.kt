package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.ContractError
import com.google.firebase.firestore.FieldValue

internal fun MaternalChildPayload.firestoreFields(): Map<String, Any?> = when (this) {
    is Pregnancy -> mapOf(
        "type" to "PREGNANCY",
        "occurredAtEpochMillis" to occurredAt,
        "gestationalWeek" to gestationalWeek,
        "visitAtEpochMillis" to visitAt,
        "weightKg" to weightKg,
    )
    is BabyCareEvent -> mapOf(
        "type" to kind.name,
        "occurredAtEpochMillis" to occurredAt,
        "durationMinutes" to durationMinutes,
        "note" to note,
        "diaperCondition" to diaperCondition?.name,
        "measurementTimeEpochMillis" to measurementTime,
        "birthEpochDay" to measurement?.birthDay,
        "measuredEpochDay" to measurement?.measuredDay,
        "sex" to measurement?.sex?.name,
        "weightKg" to measurement?.weightKg,
        "lengthOrHeightCm" to measurement?.lengthOrHeightCm,
        "position" to measurement?.position?.name,
    )
}

internal fun maternalRecordRow(target: G3Target, id: String, fields: Map<String, Any?>): MaternalRecordRow? {
    if (fields["deleted"] == true) return null
    val kind = fields["type"] as? String ?: return null
    val measuredDay = (fields["measuredEpochDay"] as? Number)?.toLong()
    val occurredAt = (fields["occurredAtEpochMillis"] as? Number)?.toLong()
        ?: measuredDay?.takeIf { kind == BabyCareKind.CHILD_MEASUREMENT.name && it in -36_525..100_000 }?.times(DAY_MILLIS)
        ?: return null
    return MaternalRecordRow(
        accountId = target.accountId,
        profileId = target.profileId,
        id = id,
        revision = (fields["revision"] as? Number)?.toLong() ?: 1L,
        kind = kind,
        occurredAt = occurredAt,
        gestationalWeek = (fields["gestationalWeek"] as? Number)?.toInt(),
        visitAt = (fields["visitAtEpochMillis"] as? Number)?.toLong(),
        weightKg = (fields["weightKg"] as? Number)?.toDouble(),
        durationMinutes = (fields["durationMinutes"] as? Number)?.toInt(),
        birthDay = (fields["birthEpochDay"] as? Number)?.toLong(),
        measuredDay = measuredDay,
        sex = fields["sex"] as? String,
        lengthOrHeightCm = (fields["lengthOrHeightCm"] as? Number)?.toDouble(),
        position = fields["position"] as? String,
        note = fields["note"] as? String,
        diaperCondition = fields["diaperCondition"] as? String,
        measurementTime = (fields["measurementTimeEpochMillis"] as? Number)?.toLong(),

    ).takeIf { it.toRecord() != null }
}

internal fun MaternalRecordRow.toRecord(): MaternalChildRecord? {
    val payload = if (kind == "PREGNANCY") {
        Pregnancy(occurredAt, gestationalWeek ?: return null, visitAt, weightKg)
    } else {
        val eventKind = BabyCareKind.entries.firstOrNull { it.name == kind } ?: return null
        val measurement = if (eventKind == BabyCareKind.CHILD_MEASUREMENT) {
            GrowthMeasurement(
                birthDay,
                measuredDay ?: return null,
                GrowthSex.entries.firstOrNull { it.name == sex },
                weightKg ?: return null,
                lengthOrHeightCm ?: return null,
                MeasurementPosition.entries.firstOrNull { it.name == position },
            )
        } else null
        BabyCareEvent(occurredAt, eventKind, durationMinutes, measurement, note,
            DiaperCondition.entries.firstOrNull { it.name == diaperCondition }, measurementTime)
    }
    if (revision < 1 || !payload.isValid()) return null
    return MaternalChildRecord(id, revision, payload)
}

internal fun maternalWriteFields(
    target: G3Target,
    id: String,
    current: Map<String, Any?>?,
    expected: Long?,
    payload: MaternalChildPayload?,
): Map<String, Any?>? {
    val existing = current?.let {
        MaternalRevision((it["revision"] as? Number)?.toLong() ?: 1L, it["deleted"] == true)
    }
    val currentPayload = current?.let { maternalRecordRow(target, id, it)?.toRecord()?.payload }
    if (payload != null && currentPayload == payload &&
        existing?.revision == (expected ?: 0L) + 1L
    ) return null
    if (current != null && existing?.deleted == false && currentPayload == null) {
        throw ContractError.Conflict(message = "Invalid maternal record")
    }
    if (currentPayload != null && payload != null &&
        currentPayload.firestoreFields()["type"] != payload.firestoreFields()["type"]
    ) {
        throw ContractError.Conflict(message = "Maternal record type changed")
    }
    val revision = nextMaternalRevision(existing, expected, payload == null) ?: return null
    val audit = mapOf(
        "revision" to revision,
        "recordedByAccountId" to target.accountId,
        "recordedAt" to FieldValue.serverTimestamp(),
    )
    if (payload == null) return audit + mapOf("type" to current?.get("type"), "deleted" to true)
    return payload.firestoreFields() + audit
}

internal fun thresholdRow(target: G3Target, id: String, fields: Map<String, Any?>): ThresholdRow? {
    val metric = HealthMetric.entries.firstOrNull { it.name == id } ?: return null
    val threshold = UserThreshold(
        metric,
        (fields["lower"] as? Number)?.toDouble(),
        (fields["upper"] as? Number)?.toDouble(),
        (fields["effectiveAtEpochMillis"] as? Number)?.toLong() ?: return null,
        (fields["setByAccountId"] as? String)?.takeIf(String::isNotBlank) ?: return null,
    )
    if (!threshold.isValid) return null
    return ThresholdRow(
        target.accountId, target.profileId, id, threshold.lower, threshold.upper, threshold.effectiveAt, threshold.setBy,
    )
}
