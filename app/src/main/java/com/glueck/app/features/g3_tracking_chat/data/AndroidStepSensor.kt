package com.glueck.app.features.g3_tracking_chat.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** One instance per explicit session. The hardware counter contains steps since reboot. */
internal class StepSessionAggregator {
    private var counter: Long? = null
    private var steps = 0L

    fun countSinceBoot(sample: Float): Int {
        if (!sample.isFinite() || sample < 0) return steps.toInt()
        val current = sample.toLong()
        val previous = counter
        counter = current
        if (previous != null && current >= previous) {
            steps += (current - previous).coerceAtMost(MAX_SESSION_STEPS - steps)
        }
        return steps.toInt()
    }

    fun detectStep(): Int {
        if (steps < MAX_SESSION_STEPS) steps++
        return steps.toInt()
    }

    companion object {
        private const val MAX_SESSION_STEPS = 100_000L
    }
}

internal class AndroidStepSensor @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val manager get() = context.getSystemService(SensorManager::class.java)
    private fun SensorManager.stepSensor() =
        getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)

    val available get() = manager?.stepSensor() != null
    val hasPermission: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED

    fun observeSession(): Flow<Int> = callbackFlow {
        val service = manager ?: error("Step sensor unavailable")
        val sensor = service.stepSensor() ?: error("Step sensor unavailable")
        val aggregator = StepSessionAggregator()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val sample = event.values.firstOrNull() ?: return
                val steps = if (sensor.type == Sensor.TYPE_STEP_COUNTER) {
                    aggregator.countSinceBoot(sample)
                } else if (sample == 1f) {
                    aggregator.detectStep()
                } else return
                trySend(steps)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        check(hasPermission)
        check(service.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL))
        trySend(0)
        awaitClose { service.unregisterListener(listener) }
    }
}
