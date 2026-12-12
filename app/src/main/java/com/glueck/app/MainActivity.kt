package com.glueck.app

import android.os.Bundle
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import com.glueck.app.core.notification.ReminderAlarm
import com.glueck.app.core.notification.ReminderReconcileDispatcher
import com.glueck.app.core.notification.openReminder
import com.glueck.app.features.g2_medication.data.G2ReminderSessions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.glueck.app.core.data.EasyModeManager
import com.glueck.app.core.data.LanguageManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single Activity entry point hosting Compose UI, locale sync, and EasyMode state.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var languageManager: LanguageManager

    @Inject
    lateinit var easyModeManager: EasyModeManager

    @Inject internal lateinit var reminderSessions: G2ReminderSessions
    @Inject lateinit var reminderReconcile: ReminderReconcileDispatcher

    private val openedAlarm = MutableStateFlow<ReminderAlarm?>(null)
    private val reminderTarget = MutableStateFlow<Pair<String, String>?>(null)
    private var restoreJob: Job? = null

    override fun onResume() {
        super.onResume()
        restoreJob?.cancel()
        restoreJob = lifecycleScope.launch {
            val result = withTimeoutOrNull(8_000L) { reminderReconcile.reconcileLocal() }
            if (result == null) com.glueck.app.core.notification.logReminderFailure(null)
            else result.onFailure { com.glueck.app.core.notification.logReminderFailure(it) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openedAlarm.value = intent.openReminder(packageName)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        languageManager.syncOnLaunch()
        easyModeManager.syncOnLaunch()
        if (savedInstanceState == null) openedAlarm.value = intent.openReminder(packageName)
        lifecycleScope.launch {
            combine(openedAlarm, reminderSessions.session) { alarm, session -> alarm to session }
                .collectLatest { (alarm, session) ->
                    if (alarm == null) return@collectLatest
                    if (!session.isSignedIn) {
                        reminderTarget.value = "" to ""
                    } else {
                        reminderTarget.value = reminderSessions.target(alarm)
                        openedAlarm.value = null
                    }
                }
        }
        setContent {
            GlueckApp(
                languageManager = languageManager,
                easyModeManager = easyModeManager,
                reminderTarget = reminderTarget,
                onReminderOpened = { reminderTarget.value = null },
            )
        }
    }
}
