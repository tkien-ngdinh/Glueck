package com.glueck.app.core.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {
    @Inject lateinit var runner: ReminderReconcileRunner

    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action
        if (!ReminderReceiverKind.BOOT.accepts(action)) return
        val pendingResult = goAsync()
        runner.dispatch(ReminderReceiverKind.BOOT, action) { pendingResult.finish() }
    }
}
