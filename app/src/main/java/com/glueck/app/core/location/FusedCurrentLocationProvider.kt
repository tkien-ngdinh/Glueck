package com.glueck.app.core.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.glueck.app.core.contracts.CurrentLocationProvider
import com.glueck.app.core.contracts.LocationPoint
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

private const val FIX_TIMEOUT_MILLIS = 6_000L

/** A fresh high-accuracy fix from Play services; nothing is stored or tracked. */
class FusedCurrentLocationProvider @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : CurrentLocationProvider {

    override suspend fun currentPoint(): LocationPoint? {
        val permitted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (!permitted) return null
        val cancel = CancellationTokenSource()
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val location = withTimeoutOrNull(FIX_TIMEOUT_MILLIS) {
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cancel.token).await()
            }
            location?.let {
                LocationPoint(
                    latitude = it.latitude,
                    longitude = it.longitude,
                    accuracyMeters = it.accuracy.coerceAtLeast(0f),
                    capturedAtEpochMillis = it.time.takeIf { time -> time > 0L } ?: System.currentTimeMillis(),
                    sequence = 1L,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } finally {
            cancel.cancel()
        }
    }
}
