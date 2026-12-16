package com.glueck.app.features.g3_tracking_chat.data

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.util.zip.GZIPInputStream
import kotlin.io.encoding.Base64
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

internal enum class GrowthSex { BOYS, GIRLS }
internal enum class MeasurementPosition { LYING, STANDING }
internal enum class GrowthMetric { WEIGHT, LENGTH_HEIGHT }

internal data class GrowthMeasurement(
    val birthDay: Long?,
    val measuredDay: Long,
    val sex: GrowthSex?,
    val weightKg: Double,
    val lengthOrHeightCm: Double,
    val position: MeasurementPosition?,
) {
    val ageDays: Long? get() = birthDay?.let { measuredDay - it }
    val isValid: Boolean
        get() = measuredDay in -36_525..100_000 &&
            (birthDay == null || birthDay in -36_525..measuredDay) &&
            weightKg in 0.1..150.0 && lengthOrHeightCm in 10.0..250.0

    fun value(metric: GrowthMetric): Double = if (metric == GrowthMetric.WEIGHT) weightKg else lengthOrHeightCm

    fun comparableValue(metric: GrowthMetric): Double? {
        if (metric == GrowthMetric.WEIGHT) return weightKg
        val age = ageDays ?: return null
        return when (position) {
            MeasurementPosition.STANDING -> lengthOrHeightCm + if (age < 731) 0.7 else 0.0
            MeasurementPosition.LYING -> lengthOrHeightCm - if (age >= 731) 0.7 else 0.0
            null -> null
        }
    }
}

internal object WhoGrowth {
    const val VERSION = "WHO 2006"
    const val MAX_AGE_DAYS = 1826

    private data class Lms(val l: Double, val m: Double, val s: Double) {
        fun measurement(z: Double): Double =
            if (l == 0.0) m * exp(s * z) else m * (1 + l * s * z).pow(1 / l)

        fun zScore(value: Double): Double {
            val raw = if (l == 0.0) ln(value / m) / s else ((value / m).pow(l) - 1) / (l * s)
            // WHO extends the distance between the second and third SD beyond the ±3 SD lines.
            return when {
                raw > 3 -> 3 + (value - measurement(3.0)) / (measurement(3.0) - measurement(2.0))
                raw < -3 -> -3 + (value - measurement(-3.0)) / (measurement(-2.0) - measurement(-3.0))
                else -> raw
            }
        }
    }

    private val weight by lazy { decode(WhoLmsData.weight) }
    private val lengthHeight by lazy { decode(WhoLmsData.lengthHeight) }

    fun percentile(reading: GrowthMeasurement, metric: GrowthMetric): Double? {
        if (!reading.isValid) return null
        val sex = reading.sex ?: return null
        val age = reading.ageDays ?: return null
        val lms = row(sex, metric, age) ?: return null
        val value = reading.comparableValue(metric) ?: return null
        val z = lms.zScore(value)
        if (z == 0.0) return 50.0
        // Normal CDF approximation with an absolute error below 0.00001 percentile points.
        val x = abs(z)
        val t = 1 / (1 + 0.2316419 * x)
        val tail = 0.3989422804 * exp(-x * x / 2) * t *
            (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))))
        return 100 * if (z < 0) tail else 1 - tail
    }

    fun reference(sex: GrowthSex, metric: GrowthMetric, ageDays: Long, z: Double): Double? =
        row(sex, metric, ageDays)?.measurement(z)

    private fun row(sex: GrowthSex, metric: GrowthMetric, ageDays: Long): Lms? {
        if (ageDays !in 0L..MAX_AGE_DAYS.toLong()) return null
        val table = if (metric == GrowthMetric.WEIGHT) weight else lengthHeight
        val offset = (sex.ordinal * (MAX_AGE_DAYS + 1) + ageDays.toInt()) * 3
        return Lms(table[offset].toDouble(), table[offset + 1].toDouble(), table[offset + 2].toDouble())
    }

    private fun decode(encoded: String): FloatArray =
        DataInputStream(GZIPInputStream(ByteArrayInputStream(Base64.decode(encoded)))).use { data ->
            FloatArray(GrowthSex.entries.size * (MAX_AGE_DAYS + 1) * 3) { data.readFloat() }
        }
}
