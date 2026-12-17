package com.glueck.app

import android.os.Bundle
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import com.glueck.app.core.notification.ReminderAlarm
import com.glueck.app.core.notification.ReminderReconcileDispatcher
import com.glueck.app.core.notification.openReminder
import com.glueck.app.features.g2_medication.data.G2ReminderSessions
import com.glueck.app.features.g2_medication.data.G2ReminderTarget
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
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.data.ThemeModeManager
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

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var dataSourceMode: DataSourceMode

    @Inject
    lateinit var themeModeManager: ThemeModeManager

    @Inject internal lateinit var reminderSessions: G2ReminderSessions
    @Inject lateinit var reminderReconcile: ReminderReconcileDispatcher

    private val openedAlarm = MutableStateFlow<ReminderAlarm?>(null)
    private val reminderTarget = MutableStateFlow<G2ReminderTarget?>(null)
    private var restoreJob: Job? = null
    private var handledReminder: String? = null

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
        val alarm = intent.openReminder(packageName) ?: return
        setIntent(intent)
        openedAlarm.value = alarm
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        languageManager.syncOnLaunch()
        easyModeManager.syncOnLaunch()
        themeModeManager.syncOnLaunch()
        handledReminder = savedInstanceState?.getString(HANDLED_REMINDER)
        openedAlarm.value = intent.openReminder(packageName)?.takeUnless { it.key() == handledReminder }
        lifecycleScope.launch {
            combine(openedAlarm, reminderSessions.session) { alarm, session -> alarm to session }
                .collectLatest { (alarm, session) ->
                    if (alarm == null) return@collectLatest
                    if (!session.isSignedIn) {
                        reminderTarget.value = G2ReminderTarget("", "")
                    } else {
                        val target = reminderSessions.target(alarm)
                        if (openedAlarm.value == alarm) {
                            handledReminder = alarm.key()
                            reminderTarget.value = target
                            openedAlarm.value = null
                        }
                    }
                }
        }
        setContent {
            GlueckApp(
                languageManager = languageManager,
                easyModeManager = easyModeManager,
                authRepository = authRepository,
                dataSourceMode = dataSourceMode,
                themeModeManager = themeModeManager,
                reminderTarget = reminderTarget,
                onReminderOpened = { reminderTarget.compareAndSet(it, null) },
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(HANDLED_REMINDER, handledReminder)
        super.onSaveInstanceState(outState)
    }

    private fun ReminderAlarm.key() = "$scheduleId\u0000$occurrenceId\u0000$scheduleVersion\u0000$triggerAtEpochMillis"

    private companion object {
        const val HANDLED_REMINDER = "handledReminder"
    }
}
