package com.glueck.app.features.g5_experience_location.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GlueckHomeWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = GlueckHomeAppWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetWorkScheduler.enqueuePeriodicRefresh(context.applicationContext)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetWorkScheduler.enqueueImmediateRefresh(context.applicationContext)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val entry = EntryPointAccessors.fromApplication(
            context.applicationContext,
            WidgetGlanceEntryPoint::class.java,
        )
        val store = entry.configStore()
        appWidgetIds.forEach { store.deleteWidget(it) }
        super.onDeleted(context, appWidgetIds)
    }

    override fun onDisabled(context: Context) {
        WidgetWorkScheduler.cancelRefresh(context.applicationContext)
        super.onDisabled(context)
    }
}

/**
 * Receives the launcher callback from [AppWidgetManager.requestPinAppWidget] so the configuration
 * chosen in [GlueckWidgetConfigActivity] (`isPinMode`) is persisted against the newly allocated ID.
 */
class GlueckWidgetPinResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_WIDGET_PINNED) return
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val accountId = intent.getStringExtra(EXTRA_PIN_ACCOUNT_ID)?.takeIf { it.isNotBlank() } ?: return
        val profileId = intent.getStringExtra(EXTRA_PIN_PROFILE_ID)?.takeIf { it.isNotBlank() } ?: return
        val profileName = intent.getStringExtra(EXTRA_PIN_PROFILE_NAME).orEmpty()
        val styleName = intent.getStringExtra(EXTRA_PIN_LAYOUT_STYLE)
        val layoutStyle = WidgetLayoutStyle.entries.firstOrNull { it.name == styleName }
            ?: WidgetLayoutStyle.WIDE
        val hideSensitive = intent.getBooleanExtra(EXTRA_PIN_HIDE_SENSITIVE, true)
        val showEmergency = intent.getBooleanExtra(EXTRA_PIN_SHOW_EMERGENCY, true)

        val appContext = context.applicationContext
        val entry = EntryPointAccessors.fromApplication(
            appContext,
            WidgetGlanceEntryPoint::class.java,
        )
        val session = entry.authRepository().currentSession.value
        if (!session.isSignedIn || session.uid != accountId) return

        entry.configStore().saveConfiguration(
            WidgetConfiguration(
                appWidgetId = appWidgetId,
                accountId = accountId,
                profileId = profileId,
                profileDisplayName = profileName,
                layoutStyle = layoutStyle,
                hideSensitiveDetails = hideSensitive,
                showEmergencyContactButton = showEmergency,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
        entry.refreshScheduler().enqueuePeriodic()

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching { entry.widgetCoordinator().refreshAllWidgets() }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_PINNED = "com.glueck.app.action.WIDGET_PINNED"
        private const val EXTRA_PIN_ACCOUNT_ID = "com.glueck.app.extra.PIN_ACCOUNT_ID"
        private const val EXTRA_PIN_PROFILE_ID = "com.glueck.app.extra.PIN_PROFILE_ID"
        private const val EXTRA_PIN_PROFILE_NAME = "com.glueck.app.extra.PIN_PROFILE_NAME"
        private const val EXTRA_PIN_LAYOUT_STYLE = "com.glueck.app.extra.PIN_LAYOUT_STYLE"
        private const val EXTRA_PIN_HIDE_SENSITIVE = "com.glueck.app.extra.PIN_HIDE_SENSITIVE"
        private const val EXTRA_PIN_SHOW_EMERGENCY = "com.glueck.app.extra.PIN_SHOW_EMERGENCY"

        fun buildPinCallbackIntent(
            context: Context,
            accountId: String,
            profileId: String,
            profileDisplayName: String,
            layoutStyle: WidgetLayoutStyle,
            hideSensitiveDetails: Boolean,
            showEmergencyContactButton: Boolean,
        ): Intent = Intent(context, GlueckWidgetPinResultReceiver::class.java).apply {
            action = ACTION_WIDGET_PINNED
            putExtra(EXTRA_PIN_ACCOUNT_ID, accountId)
            putExtra(EXTRA_PIN_PROFILE_ID, profileId)
            putExtra(EXTRA_PIN_PROFILE_NAME, profileDisplayName)
            putExtra(EXTRA_PIN_LAYOUT_STYLE, layoutStyle.name)
            putExtra(EXTRA_PIN_HIDE_SENSITIVE, hideSensitiveDetails)
            putExtra(EXTRA_PIN_SHOW_EMERGENCY, showEmergencyContactButton)
        }
    }
}
