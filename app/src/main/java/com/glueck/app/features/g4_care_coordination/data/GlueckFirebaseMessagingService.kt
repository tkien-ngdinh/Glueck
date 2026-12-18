package com.glueck.app.features.g4_care_coordination.data

import android.util.Log
import com.glueck.app.core.contracts.PushEventRouter
import com.glueck.app.core.contracts.PushRouteDirective
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.notification.PushNotifications
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Android FCM receiver service for T02b (#81).
 *
 * Receives data-only FCM messages on FCM's background thread, executes bounded synchronous
 * validation & C02 permission checks via [PushEventRouter] so the OS does not kill the service
 * before notification posting completes, and displays generic [PushNotifications] only when authorized.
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

    /**
     * Persists a refreshed FCM registration token for the currently signed-in account.
     * Runs with a short bounded timeout on FCM's worker thread.
     *
     * @param token Newly issued Android FCM registration token.
     */
    override fun onNewToken(token: String) {
        if (dataSourceMode == DataSourceMode.FAKE) return
        runBlocking(Dispatchers.IO) {
            val res = withTimeoutOrNull(TOKEN_TIMEOUT_MILLIS) {
                fcmTokenManager.registerToken(token)
            }
            if (res == null) {
                Log.w(TAG, "FCM token registration timed out")
            } else {
                res.onFailure {
                    Log.w(TAG, "Deferred FCM token registration: ${it.javaClass.simpleName}")
                }
            }
        }
    }

    /**
     * Validates and authorizes an incoming data-only FCM message before posting a generic alert.
     * Executes synchronously within an 8s budget on FCM's worker thread so Android does not
     * terminate the service prior to posting the notification.
     *
     * @param message Incoming Firebase Cloud Messaging remote message.
     */
    override fun onMessageReceived(message: RemoteMessage) {
        if (dataSourceMode == DataSourceMode.FAKE) return
        val data = message.data
        if (data.isEmpty()) return

        runBlocking(Dispatchers.IO) {
            val routed = withTimeoutOrNull(MESSAGE_TIMEOUT_MILLIS) {
                pushEventRouter.routeRawData(data)
            }
            if (routed == null) {
                Log.w(TAG, "Push routing timed out")
                return@runBlocking
            }
            routed.onSuccess { result ->
                if (result.directive != PushRouteDirective.TRIGGER_SYNC) {
                    pushNotifications.post(result, data)
                }
            }.onFailure { error ->
                // Silently drop unauthorized/malformed pushes; never log payload values.
                Log.w(TAG, "Dropped push event: ${error.javaClass.simpleName}")
            }
        }
    }

    private companion object {
        const val TAG = "GlueckFcmService"
        const val TOKEN_TIMEOUT_MILLIS = 5_000L
        const val MESSAGE_TIMEOUT_MILLIS = 8_000L
    }
}
