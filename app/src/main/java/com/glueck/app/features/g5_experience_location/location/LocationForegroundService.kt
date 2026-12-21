package com.glueck.app.features.g5_experience_location.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.AndroidEntryPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Android 14+ compliant foreground service (`foregroundServiceType="location"`) for C24.
 *
 * Publishes periodic GPS fixes via [FusedLocationProviderClient] while TTL is valid,
 * uses battery-conscious intervals (higher frequency only when `isEmergencySos` is true),
 * and stops itself immediately on TTL expiry, user stop action, or C02 revocation.
 */
@AndroidEntryPoint
class LocationForegroundService : Service() {

    @Inject
    lateinit var locationShareContract: LocationShareContract

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var fusedClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var ttlJob: Job? = null

    private var activeShareId: String? = null
    private var activeActorId: String? = null
    private var activeExpiresAtMillis: Long = 0L
    private var activeIsSos: Boolean = false
    private val sequenceCounter = AtomicLong(1L)

    override fun onCreate() {
        super.onCreate()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val shareId = intent.getStringExtra(EXTRA_SHARE_ID) ?: activeShareId
                val actorId = intent.getStringExtra(EXTRA_ACTOR_ID) ?: activeActorId
                stopAndTeardown(shareId = shareId, actorId = actorId, notifyRemoteStop = true)
                return START_NOT_STICKY
            }

            ACTION_START -> {
                if (!LocationHelpers.hasLocationPermission(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val shareId = intent.getStringExtra(EXTRA_SHARE_ID).orEmpty()
                val actorId = intent.getStringExtra(EXTRA_ACTOR_ID).orEmpty()
                val expiresAt = intent.getLongExtra(EXTRA_EXPIRES_AT_MILLIS, 0L)
                val initialSeq = intent.getLongExtra(EXTRA_INITIAL_SEQUENCE, 1L)
                val isSos = intent.getBooleanExtra(EXTRA_IS_EMERGENCY_SOS, false)

                if (shareId.isBlank() || actorId.isBlank() || expiresAt <= System.currentTimeMillis()) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                activeShareId = shareId
                activeActorId = actorId
                activeExpiresAtMillis = expiresAt
                activeIsSos = isSos
                sequenceCounter.set(initialSeq.coerceAtLeast(1L))

                val notification = buildNotification(
                    shareId = shareId,
                    actorId = actorId,
                    expiresAtMillis = expiresAt,
                    isSos = isSos,
                )
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        notification,
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                        } else {
                            0
                        },
                    )
                } catch (_: SecurityException) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                startLocationUpdates(isSos = isSos)
                scheduleTtlStop(shareId = shareId, actorId = actorId, expiresAtMillis = expiresAt)
                return START_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        removeLocationUpdates()
        ttlJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startLocationUpdates(isSos: Boolean) {
        removeLocationUpdates()
        val request = LocationRequest.Builder(
            if (isSos) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            if (isSos) SOS_INTERVAL_MS else NORMAL_INTERVAL_MS,
        )
            .setMinUpdateIntervalMillis(if (isSos) SOS_MIN_INTERVAL_MS else NORMAL_MIN_INTERVAL_MS)
            .setMinUpdateDistanceMeters(if (isSos) SOS_MIN_DISTANCE_M else NORMAL_MIN_DISTANCE_M)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                val shareId = activeShareId ?: return
                val actorId = activeActorId ?: return
                val now = System.currentTimeMillis()
                if (now >= activeExpiresAtMillis) {
                    stopAndTeardown(shareId = shareId, actorId = actorId, notifyRemoteStop = true)
                    return
                }
                val point = LocationPoint(
                    latitude = loc.latitude,
                    longitude = loc.longitude,
                    accuracyMeters = loc.accuracy.coerceAtLeast(0f),
                    capturedAtEpochMillis = loc.time.takeIf { it > 0L } ?: now,
                    sequence = sequenceCounter.incrementAndGet(),
                )
                serviceScope.launch {
                    locationShareContract.updatePoint(
                        shareId = shareId,
                        actorId = actorId,
                        point = point,
                    ).onFailure { err ->
                        if (err is ContractError.Expired || err is ContractError.Forbidden) {
                            stopAndTeardown(
                                shareId = shareId,
                                actorId = actorId,
                                notifyRemoteStop = false,
                            )
                        }
                    }
                }
            }
        }
        locationCallback = callback
        try {
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            stopAndTeardown(
                shareId = activeShareId,
                actorId = activeActorId,
                notifyRemoteStop = true,
            )
        }
    }

    private fun scheduleTtlStop(shareId: String, actorId: String, expiresAtMillis: Long) {
        ttlJob?.cancel()
        ttlJob = serviceScope.launch {
            val remaining = (expiresAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
            if (remaining > 0L) delay(remaining)
            stopAndTeardown(shareId = shareId, actorId = actorId, notifyRemoteStop = true)
        }
    }

    private fun stopAndTeardown(
        shareId: String?,
        actorId: String?,
        notifyRemoteStop: Boolean,
    ) {
        removeLocationUpdates()
        ttlJob?.cancel()
        if (notifyRemoteStop && !shareId.isNullOrBlank() && !actorId.isNullOrBlank()) {
            serviceScope.launch {
                runCatching { locationShareContract.stopSession(shareId, actorId) }
                ServiceCompat.stopForeground(this@LocationForegroundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        } else {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun removeLocationUpdates() {
        locationCallback?.let { cb ->
            runCatching { fusedClient.removeLocationUpdates(cb) }
        }
        locationCallback = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.g5_s24_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.g5_s24_notif_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        shareId: String,
        actorId: String,
        expiresAtMillis: Long,
        isSos: Boolean,
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, LocationForegroundService::class.java).apply {
            action = ACTION_STOP
            putExtra(EXTRA_SHARE_ID, shareId)
            putExtra(EXTRA_ACTOR_ID, actorId)
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val endTimeText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(expiresAtMillis))
        val title = getString(
            if (isSos) R.string.g5_s24_notif_title_sos else R.string.g5_s24_notif_title_live,
        )
        val body = getString(R.string.g5_s24_notif_body, endTimeText)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_outline)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (isSos) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_LOCATION_SHARING)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.g5_s24_btn_stop), stopPending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "glueck_location_sharing"
        private const val NOTIFICATION_ID = 2401
        private const val ACTION_START = "com.glueck.app.action.LOCATION_START"
        private const val ACTION_STOP = "com.glueck.app.action.LOCATION_STOP"
        private const val EXTRA_SHARE_ID = "extra_share_id"
        private const val EXTRA_ACTOR_ID = "extra_actor_id"
        private const val EXTRA_EXPIRES_AT_MILLIS = "extra_expires_at_millis"
        private const val EXTRA_INITIAL_SEQUENCE = "extra_initial_sequence"
        private const val EXTRA_IS_EMERGENCY_SOS = "extra_is_emergency_sos"

        private const val NORMAL_INTERVAL_MS = 15_000L
        private const val NORMAL_MIN_INTERVAL_MS = 8_000L
        private const val NORMAL_MIN_DISTANCE_M = 15f

        private const val SOS_INTERVAL_MS = 5_000L
        private const val SOS_MIN_INTERVAL_MS = 2_500L
        private const val SOS_MIN_DISTANCE_M = 5f

        fun start(
            context: Context,
            shareId: String,
            actorId: String,
            expiresAtEpochMillis: Long,
            initialSequence: Long,
            isEmergencySos: Boolean,
        ) {
            if (!LocationHelpers.hasLocationPermission(context)) return
            val intent = Intent(context, LocationForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SHARE_ID, shareId)
                putExtra(EXTRA_ACTOR_ID, actorId)
                putExtra(EXTRA_EXPIRES_AT_MILLIS, expiresAtEpochMillis)
                putExtra(EXTRA_INITIAL_SEQUENCE, initialSequence)
                putExtra(EXTRA_IS_EMERGENCY_SOS, isEmergencySos)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(
            context: Context,
            shareId: String? = null,
            actorId: String? = null,
        ) {
            val intent = Intent(context, LocationForegroundService::class.java).apply {
                action = ACTION_STOP
                shareId?.let { putExtra(EXTRA_SHARE_ID, it) }
                actorId?.let { putExtra(EXTRA_ACTOR_ID, it) }
            }
            runCatching { context.startService(intent) }
        }
    }
}
