package com.glueck.app

import android.app.Application
import com.glueck.app.features.g2_medication.data.C03CameraFiles
import com.glueck.app.features.g2_medication.data.G2PendingWrites
import com.glueck.app.features.g2_medication.data.G2ReminderSessions
import javax.inject.Inject
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class GlueckApplication : Application() {
    @Inject internal lateinit var reminderSessions: G2ReminderSessions

    // Register T01 cleanup at startup, including sign-out before a G2 screen opens.
    @Inject internal lateinit var pendingG2Writes: G2PendingWrites
    @Inject internal lateinit var cameraFiles: C03CameraFiles

    @Inject internal lateinit var notifications: com.glueck.app.core.notification.ReminderNotifications

    override fun onCreate() {
        super.onCreate()
        notifications.createChannel()
        reminderSessions.start()
    }
}
