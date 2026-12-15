package com.glueck.app

import android.app.Application
import com.glueck.app.features.g2_medication.data.G2ReminderSessions
import javax.inject.Inject
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class GlueckApplication : Application() {
    @Inject internal lateinit var reminderSessions: G2ReminderSessions

    @Inject internal lateinit var notifications: com.glueck.app.core.notification.ReminderNotifications

    /**
     * Created here so the C19 pack cleanup is registered with T01 in every process start, not only
     * after S19 is opened: signing out from any screen must wipe the packs on disk.
     */
    @Inject internal lateinit var offlinePacks: com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository

    override fun onCreate() {
        super.onCreate()
        notifications.createChannel()
        reminderSessions.start()
    }
}
