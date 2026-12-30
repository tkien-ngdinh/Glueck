package com.glueck.app.features.g5_experience_location.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import dagger.hilt.android.EntryPointAccessors

class GlueckHomeWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = GlueckHomeAppWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetWorkScheduler.enqueuePeriodicRefresh(context.applicationContext)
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
