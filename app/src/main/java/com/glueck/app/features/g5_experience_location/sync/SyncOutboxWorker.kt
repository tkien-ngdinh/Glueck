package com.glueck.app.features.g5_experience_location.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.SyncEngine
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction over WorkManager scheduling so [RoomWorkManagerSyncEngine] can be
 * unit-tested on the JVM without requiring Android Context.
 */
interface OutboxSyncScheduler {
    fun scheduleSync()
    fun cancelPendingSync()
}

@Singleton
class WorkManagerOutboxSyncScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : OutboxSyncScheduler {
    override fun scheduleSync() {
        SyncWorkScheduler.enqueueSync(context)
    }

    override fun cancelPendingSync() {
        SyncWorkScheduler.cancelSync(context)
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SyncWorkerEntryPoint {
    fun syncEngine(): SyncEngine
}

/**
 * WorkManager skeleton for T03 Sync Core.
 * Drains Room's SyncOutboxDao via [SyncEngine.syncPending] with exponential backoff.
 * Conflict and Forbidden items remain in the outbox awaiting user review rather than
 * triggering infinite retries.
 */
class SyncOutboxWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val syncEngine = EntryPointAccessors
            .fromApplication(applicationContext, SyncWorkerEntryPoint::class.java)
            .syncEngine()

        val result = syncEngine.syncPending()
        return result.fold(
            onSuccess = { summary ->
                if (summary.shouldScheduleRetry) {
                    Result.retry()
                } else {
                    Result.success()
                }
            },
            onFailure = { error ->
                if (error is ContractError && error.retryable) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            },
        )
    }
}

object SyncWorkScheduler {
    const val UNIQUE_SYNC_WORK_NAME = "glueck_sync_outbox_work"
    private const val INITIAL_BACKOFF_SECONDS = 30L

    fun enqueueSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncOutboxWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                INITIAL_BACKOFF_SECONDS,
                TimeUnit.SECONDS,
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_SYNC_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun cancelSync(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_SYNC_WORK_NAME)
    }
}
