package com.glueck.app.core.notification

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Reads Android capability only; it neither requests permission nor registers alarms. */
class AndroidExactAlarmPermission @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun hasExactAlarmPermission(): Boolean = try {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            true
        } else {
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
        }
    } catch (_: SecurityException) {
        false
    }
}
