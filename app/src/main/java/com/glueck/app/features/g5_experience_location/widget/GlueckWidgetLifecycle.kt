package com.glueck.app.features.g5_experience_location.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction bridging [GlueckWidgetCoordinator] to the Glance AppWidget UI surface.
 * Phase 1 binds [NoOpWidgetSurfaceRefresher]; Phase 2 replaces it with `GlueckHomeAppWidget().updateAll(context)`
 * once the Figma-approved Glance composable layout is added.
 */
interface WidgetSurfaceRefresher {
    suspend fun pushUpdateToAllWidgets()
}

object NoOpWidgetSurfaceRefresher : WidgetSurfaceRefresher {
    override suspend fun pushUpdateToAllWidgets() = Unit
}

interface WidgetRefreshScheduler {
    fun enqueueImmediate()
    fun enqueuePeriodic()
    fun cancelAll()
}

@Singleton
class WorkManagerWidgetRefreshScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : WidgetRefreshScheduler {
    override fun enqueueImmediate() = WidgetWorkScheduler.enqueueImmediateRefresh(context)
    override fun enqueuePeriodic() = WidgetWorkScheduler.enqueuePeriodicRefresh(context)
    override fun cancelAll() = WidgetWorkScheduler.cancelRefresh(context)
}

@Singleton
class GlueckWidgetCoordinator @Inject constructor(
    private val authRepository: AuthRepository,
    private val configStore: WidgetConfigStore,
    private val snapshotBuilder: WidgetSnapshotBuilder,
    private val surfaceRefresher: WidgetSurfaceRefresher,
    private val scheduler: WidgetRefreshScheduler,
    private val cleanupRegistry: SessionCleanupRegistry,
) {
    private val started = AtomicBoolean(false)

    /**
     * Registers T01 session cleanup once per process start so signing out from any screen
     * immediately wipes widget snapshots and cancels scheduled refreshes.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        cleanupRegistry.register("g5_glance_widgets") {
            wipeAllWidgetsOnLogout()
        }
    }

    suspend fun refreshAllWidgets() {
        val session = authRepository.currentSession.value
        val configs = configStore.getAllConfigurations()
        for (config in configs) {
            val snapshot = snapshotBuilder.buildSnapshot(config, session)
            configStore.saveSnapshot(snapshot)
        }
        surfaceRefresher.pushUpdateToAllWidgets()
    }

    suspend fun wipeAllWidgetsOnLogout() {
        val configs = configStore.getAllConfigurations()
        for (config in configs) {
            configStore.saveSnapshot(
                snapshotBuilder.lockedSnapshot(
                    appWidgetId = config.appWidgetId,
                    layoutStyle = config.layoutStyle,
                    state = WidgetSnapshotState.LOCKED_SIGNED_OUT,
                ),
            )
        }
        configs.map { it.accountId }.distinct().forEach { configStore.clearAllForAccount(it) }
        scheduler.cancelAll()
        surfaceRefresher.pushUpdateToAllWidgets()
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetWorkerEntryPoint {
    fun widgetCoordinator(): GlueckWidgetCoordinator
}

class WidgetRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        val coordinator = EntryPointAccessors
            .fromApplication(applicationContext, WidgetWorkerEntryPoint::class.java)
            .widgetCoordinator()
        return runCatching {
            coordinator.refreshAllWidgets()
            Result.success()
        }.getOrElse { Result.retry() }
    }
}

object WidgetWorkScheduler {
    const val PERIODIC_WORK_NAME = "glueck_widget_periodic_refresh"
    const val IMMEDIATE_WORK_NAME = "glueck_widget_immediate_refresh"
    private const val PERIODIC_INTERVAL_MINUTES = 30L

    fun enqueuePeriodicRefresh(context: Context) {
        val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(
            PERIODIC_INTERVAL_MINUTES,
            TimeUnit.MINUTES,
        ).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun enqueueImmediateRefresh(context: Context) {
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancelRefresh(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(PERIODIC_WORK_NAME)
        wm.cancelUniqueWork(IMMEDIATE_WORK_NAME)
    }
}
