package com.glueck.app.features.g2_medication.data

import android.os.SystemClock
import java.util.Locale
import kotlin.math.ceil

internal val DAV_BENCH_QUERIES = linkedMapOf(
    "cephalothin" to true,
    "amoxicillin" to true,
    "200mg" to true,
    "viên nén" to true,
    "traphaco" to true,
    "thuoc a" to true,
    "zzzxxyyqq" to false,
    "" to false,
)

internal inline fun measureDavMillis(block: () -> Unit): Double {
    val start = SystemClock.elapsedRealtimeNanos()
    block()
    return (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
}

internal fun davP95(samples: List<Double>): Double =
    samples.sorted()[ceil(samples.size * 0.95).toInt() - 1]

internal fun davStats(samples: List<Double>): String =
    String.format(Locale.US, "p95:%.3f,max:%.3f", davP95(samples), samples.max())
