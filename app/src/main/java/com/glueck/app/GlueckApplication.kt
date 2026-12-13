package com.glueck.app

import android.app.Application
import com.glueck.app.features.g2_medication.data.G2ReminderSessions
import javax.inject.Inject
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class GlueckApplication : Application() {
    @Inject internal lateinit var reminderSessions: G2ReminderSessions

    @Inject internal lateinit var notifications: com.glueck.app.core.notification.ReminderNotifications

    override fun onCreate() {
        super.onCreate()
        notifications.createChannel()
        reminderSessions.start()
    }
}
