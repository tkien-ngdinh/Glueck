package com.glueck.app.features.g4_care_coordination.data

import android.util.Log
import com.glueck.app.core.contracts.PushEventRouter
import com.glueck.app.core.contracts.PushRouteDirective
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.notification.PushNotifications
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Android FCM receiver service for T02b (#81).
 *
 * Receives data-only FCM messages, re-validates allowlist hygiene and C02 permissions via
 * [PushEventRouter], and posts generic [PushNotifications] only when authorized.
 * Never logs raw message payloads or tokens to protect user privacy.
 */
@AndroidEntryPoint
class GlueckFirebaseMessagingService : FirebaseMessagingService() {

    @Inject
    lateinit var pushEventRouter: PushEventRouter

    @Inject
    lateinit var fcmTokenManager: FcmTokenManager

    @Inject
    lateinit var pushNotifications: PushNotifications

    @Inject
    lateinit var dataSourceMode: DataSourceMode

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Persists a refreshed FCM registration token for the currently signed-in account.
     *
     * @param token Newly issued Android FCM registration token.
     */
    override fun onNewToken(token: String) {
        if (dataSourceMode == DataSourceMode.FAKE) return
        serviceScope.launch {
            fcmTokenManager.registerToken(token).onFailure {
                Log.w(TAG, "Deferred FCM token registration: ${it.javaClass.simpleName}")
            }
        }
    }

    /**
     * Validates and authorizes an incoming data-only FCM message before posting a generic alert.
     *
     * @param message Incoming Firebase Cloud Messaging remote message.
     */
    override fun onMessageReceived(message: RemoteMessage) {
        if (dataSourceMode == DataSourceMode.FAKE) return
        val data = message.data
        if (data.isEmpty()) return

        serviceScope.launch {
            val routed = pushEventRouter.routeRawData(data)
            routed.onSuccess { result ->
                if (result.directive != PushRouteDirective.TRIGGER_SYNC) {
                    pushNotifications.post(result)
                }
            }.onFailure { error ->
                // Silently drop unauthorized/malformed pushes; never log payload values.
                Log.w(TAG, "Dropped push event: ${error.javaClass.simpleName}")
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "GlueckFcmService"
    }
}
