package com.glueck.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.PushEventRouter
import com.glueck.app.core.contracts.PushRouteResult
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.data.EasyModeManager
import com.glueck.app.core.data.LanguageManager
import com.glueck.app.core.data.ThemeModeManager
import com.glueck.app.core.notification.PendingPushOpen
import com.glueck.app.core.notification.OpenedReminder
import com.glueck.app.core.notification.ReminderNotifications
import com.glueck.app.core.notification.ReminderReconcileDispatcher
import com.glueck.app.core.notification.openPushEvent
import com.glueck.app.core.notification.openReminder
import com.glueck.app.features.g2_medication.data.G2ReminderSessions
import com.glueck.app.features.g2_medication.data.G2ReminderTarget
import com.glueck.app.features.g5_experience_location.widget.PendingWidgetOpen
import com.glueck.app.features.g5_experience_location.widget.WidgetDeepLinkVerifier
import com.glueck.app.features.g5_experience_location.widget.WidgetVerifiedRoute
import com.glueck.app.features.g5_experience_location.widget.openWidgetTarget
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Single Activity entry point hosting Compose UI, locale sync, EasyMode state,
 * and tap-time verification for local reminders (T02a) and push events (T02b).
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

    @Inject
    lateinit var pushEventRouter: PushEventRouter

    @Inject internal lateinit var reminderSessions: G2ReminderSessions
    @Inject lateinit var reminderReconcile: ReminderReconcileDispatcher

    @Inject internal lateinit var reminderNotifications: ReminderNotifications
    @Inject lateinit var widgetDeepLinkVerifier: WidgetDeepLinkVerifier

    private val openedAlarm = MutableStateFlow<OpenedReminder?>(null)
    private val reminderTarget = MutableStateFlow<G2ReminderTarget?>(null)
    private val openedPush = MutableStateFlow<PendingPushOpen?>(null)
    private val pushTarget = MutableStateFlow<PushRouteResult?>(null)
    private val openedWidget = MutableStateFlow<PendingWidgetOpen?>(null)
    private val widgetTarget = MutableStateFlow<WidgetVerifiedRoute?>(null)
    private var restoreJob: Job? = null
    private var handledReminder: String? = null
    private var handledPushEvent: String? = null
    private var handledWidgetKey: String? = null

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
        val opened = intent.openReminder(packageName)
        if (opened != null) {
            setIntent(intent)
            reminderNotifications.dismiss(opened.alarm)
            openedAlarm.value = opened
            return
        }
        val push = intent.openPushEvent(packageName)
        if (push != null) {
            setIntent(intent)
            openedPush.value = push
            return
        }
        val widget = intent.openWidgetTarget(packageName) ?: return
        setIntent(intent)
        openedWidget.value = widget
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        languageManager.syncOnLaunch()
        easyModeManager.syncOnLaunch()
        themeModeManager.syncOnLaunch()
        handledReminder = savedInstanceState?.getString(HANDLED_REMINDER)
        handledPushEvent = savedInstanceState?.getString(HANDLED_PUSH_EVENT)
        handledWidgetKey = savedInstanceState?.getString(HANDLED_WIDGET_KEY)
        openedAlarm.value = intent.openReminder(packageName)?.takeUnless { it.key() == handledReminder }
            ?.also { reminderNotifications.dismiss(it.alarm) }
        openedPush.value = intent.openPushEvent(packageName)?.takeUnless { it.eventId == handledPushEvent }
        openedWidget.value = intent.openWidgetTarget(packageName)?.takeUnless { it.key() == handledWidgetKey }

        lifecycleScope.launch {
            combine(openedAlarm, reminderSessions.session) { opened, session -> opened to session }
                .collectLatest { (opened, session) ->
                    if (opened == null) return@collectLatest
                    if (!session.isSignedIn) {
                        reminderTarget.value = G2ReminderTarget("", "")
                    } else {
                        val target = reminderSessions.target(opened.alarm)?.copy(action = opened.action)
                        if (openedAlarm.value == opened) {
                            handledReminder = opened.key()
                            reminderTarget.value = target
                            openedAlarm.value = null
                        }
                    }
                }
        }

        // Re-verify C02 access at tap time before navigating to any T02b push deep-link.
        lifecycleScope.launch {
            combine(openedPush, authRepository.currentSession) { push, session -> push to session }
                .collectLatest { (push, session) ->
                    if (push == null || !session.isSignedIn) return@collectLatest
                    val routed = if (push.rawData.isNotEmpty()) {
                        withTimeoutOrNull(8_000L) { pushEventRouter.routeRawData(push.rawData) }
                    } else {
                        null
                    }
                    if (openedPush.value == push) {
                        handledPushEvent = push.eventId
                        openedPush.value = null
                        routed?.onSuccess { result -> pushTarget.value = result }
                    }
                }
        }

        // Re-verify session identity and C02 access at tap time before navigating from a Glance widget.
        lifecycleScope.launch {
            combine(openedWidget, authRepository.currentSession) { widget, session -> widget to session }
                .collectLatest { (widget, session) ->
                    if (widget == null || !session.isSignedIn) return@collectLatest
                    val verified = withTimeoutOrNull(8_000L) { widgetDeepLinkVerifier.verify(widget) }
                    if (openedWidget.value == widget) {
                        handledWidgetKey = widget.key()
                        openedWidget.value = null
                        if (verified != null) widgetTarget.value = verified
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
                pushTarget = pushTarget,
                onPushOpened = { pushTarget.compareAndSet(it, null) },
                widgetTarget = widgetTarget,
                onWidgetOpened = { widgetTarget.compareAndSet(it, null) },
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(HANDLED_REMINDER, handledReminder)
        outState.putString(HANDLED_PUSH_EVENT, handledPushEvent)
        outState.putString(HANDLED_WIDGET_KEY, handledWidgetKey)
        super.onSaveInstanceState(outState)
    }

    private fun OpenedReminder.key() = with(alarm) { "$scheduleId\u0000$occurrenceId\u0000$scheduleVersion\u0000$triggerAtEpochMillis" }
    private fun PendingWidgetOpen.key() = "$appWidgetId\u0000$accountId\u0000$profileId\u0000$screenId"

    private companion object {
        const val HANDLED_REMINDER = "handledReminder"
        const val HANDLED_PUSH_EVENT = "handledPushEvent"
        const val HANDLED_WIDGET_KEY = "handledWidgetKey"
    }
}
