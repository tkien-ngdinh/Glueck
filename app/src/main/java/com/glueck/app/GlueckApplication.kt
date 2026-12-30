package com.glueck.app

import android.app.Application
import com.glueck.app.core.notification.PushNotifications
import com.glueck.app.features.g2_medication.data.C03CameraFiles
import com.glueck.app.features.g2_medication.data.G2PendingWrites
import com.glueck.app.features.g2_medication.data.G2ReminderSessions
import com.glueck.app.features.g4_care_coordination.data.FcmTokenManager
import com.glueck.app.features.g5_experience_location.data.AssistantSessionStore
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.glueck.app.features.g5_experience_location.widget.GlueckWidgetCoordinator
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class GlueckApplication : Application() {
    @Inject internal lateinit var reminderSessions: G2ReminderSessions

    // Register T01 cleanup at startup, including sign-out before a G2 screen opens.
    @Inject internal lateinit var pendingG2Writes: G2PendingWrites
    @Inject internal lateinit var cameraFiles: C03CameraFiles

    @Inject internal lateinit var notifications: com.glueck.app.core.notification.ReminderNotifications
    @Inject internal lateinit var pushNotifications: PushNotifications
    @Inject internal lateinit var fcmTokenManager: FcmTokenManager

    // Register G5 C13 widget & C14/C15 AI cleanup at startup so sign-out from any screen wipes caches.
    @Inject internal lateinit var widgetCoordinator: GlueckWidgetCoordinator
    @Inject internal lateinit var assistantSessionStore: AssistantSessionStore
    @Inject internal lateinit var trustedReadingRepository: TrustedReadingRepository

    /**
     * Created here so the C19 pack cleanup is registered with T01 in every process start, not only
     * after S19 is opened: signing out from any screen must wipe the packs on disk.
     */
    @Inject internal lateinit var offlinePacks: com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository

    override fun onCreate() {
        super.onCreate()
        notifications.createChannel()
        pushNotifications.createChannel()
        reminderSessions.start()
        fcmTokenManager.start()
        widgetCoordinator.start()
    }
}
