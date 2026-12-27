package com.glueck.app.features.g5_experience_location.location

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.glueck.app.core.contracts.LocationPoint
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

object LocationHelpers {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isGpsEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    fun isNetworkProviderEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
    }

    /**
     * Fetches a single best-effort GPS point for starting a session or SNAPSHOT mode.
     * Returns null safely if permission is missing, GPS is off, or location lookup fails.
     */
    suspend fun getCurrentPointOrNull(
        context: Context,
        sequence: Long,
        highAccuracy: Boolean = false,
    ): LocationPoint? {
        if (!hasLocationPermission(context)) return null
        val cts = CancellationTokenSource()
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            // Always prefer HIGH_ACCURACY for a one-shot start fix when requested or when network location is off.
            val priority = if (highAccuracy || !isNetworkProviderEnabled(context)) {
                Priority.PRIORITY_HIGH_ACCURACY
            } else {
                Priority.PRIORITY_BALANCED_POWER_ACCURACY
            }
            // 1) Prefer a fresh location fix so updated GPS / emulator locations take effect immediately
            val fresh = withTimeoutOrNull(6_000L) {
                client.getCurrentLocation(priority, cts.token).await()
            }
            val location = fresh ?: withTimeoutOrNull(1_500L) {
                client.lastLocation.await()
            }
            location?.let {
                LocationPoint(
                    latitude = it.latitude,
                    longitude = it.longitude,
                    accuracyMeters = it.accuracy.coerceAtLeast(0f),
                    capturedAtEpochMillis = it.time.takeIf { t -> t > 0L } ?: System.currentTimeMillis(),
                    sequence = sequence,
                )
            }
        } catch (ce: CancellationException) {
            cts.cancel()
            throw ce
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            cts.cancel()
        }
    }

    /** Returns true only when coordinates are finite and within valid WGS-84 bounds. */
    fun isValidCoordinates(latitude: Double, longitude: Double): Boolean =
        latitude.isFinite() &&
            longitude.isFinite() &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0

    /**
     * Opens turn-by-turn navigation in an external maps app via Google Maps URI Intent
     * (no paid Google Maps SDK key required), falling back to a browser URI if no app handles `geo:`.
     */
    fun openExternalNavigation(
        context: Context,
        latitude: Double,
        longitude: Double,
        label: String? = null,
    ): Boolean {
        if (!isValidCoordinates(latitude, longitude)) return false
        val encodedLabel = Uri.encode(label?.takeIf { it.isNotBlank() } ?: "Glueck")
        val geoUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)")
        val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(geoIntent)
            true
        } catch (_: ActivityNotFoundException) {
            val webUri = Uri.parse(
                "https://www.google.com/maps/dir/?api=1&destination=$latitude,$longitude",
            )
            val webIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(webIntent)
                true
            }.getOrDefault(false)
        }
    }

    /**
     * Shares a static Google Maps URL via the Android Sharesheet (not a live Glueck session).
     */
    fun shareExternalLocationLink(
        context: Context,
        latitude: Double,
        longitude: Double,
        label: String? = null,
    ): Boolean {
        if (!isValidCoordinates(latitude, longitude)) return false
        val url = "https://www.google.com/maps/search/?api=1&query=$latitude,$longitude"
        val shareBody = if (!label.isNullOrBlank()) "$label: $url" else url
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareBody)
        }
        val chooser = Intent.createChooser(intent, label?.takeIf { it.isNotBlank() } ?: "Glueck").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun openLocationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
