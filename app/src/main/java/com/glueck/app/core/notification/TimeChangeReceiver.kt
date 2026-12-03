package com.glueck.app.core.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class TimeChangeReceiver : BroadcastReceiver() {
    @Inject lateinit var runner: ReminderReconcileRunner

    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action
        if (!ReminderReceiverKind.TIME_CHANGE.accepts(action)) return
        val pendingResult = goAsync()
        runner.dispatch(ReminderReceiverKind.TIME_CHANGE, action) { pendingResult.finish() }
    }
}
