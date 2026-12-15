package com.glueck.app.features.g1_profile_comms.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository
import com.glueck.app.features.g1_profile_comms.model.PackStatus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/** What a finished C19 resume attempt means for WorkManager. */
enum class PackResumeDecision { DONE, RETRY, GIVE_UP }

/**
 * Network or temporary errors, and a session that has not been restored yet after a process restart,
 * are retried a few times; anything else (no pack, not the owner, changed sources) ends the job and
 * the user decides on S19. A run that ends without error but leaves the pack incomplete (a part failed its
 * checksum) is not a success either: it stops and S19 shows what is missing.
 */
fun decidePackResume(result: Result<Unit>, attempt: Int, ready: Boolean = true): PackResumeDecision {
    val error = result.exceptionOrNull() ?: return if (ready) PackResumeDecision.DONE else PackResumeDecision.GIVE_UP
    val transient = (error as? ContractError)?.retryable == true || error is ContractError.Unauthenticated
    return if (transient && attempt < MAX_PACK_ATTEMPTS) PackResumeDecision.RETRY else PackResumeDecision.GIVE_UP
}

private const val MAX_PACK_ATTEMPTS = 6

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface OfflinePackWorkerEntryPoint {
    fun offlinePacks(): OfflinePackRepository
}

/**
 * Continues a C19 download after the S19 screen is gone or the process was killed. It only calls
 * [OfflinePackRepository.resume], so the checkpoint, checksum, owner and session rules are the same
 * as for a download started on screen; a part that is already verified is never fetched again.
 */
class OfflinePackDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val profileId = inputData.getString(KEY_PROFILE_ID) ?: return Result.failure()
        val packs = EntryPointAccessors.fromApplication(applicationContext, OfflinePackWorkerEntryPoint::class.java)
            .offlinePacks()
        val result = packs.resume(profileId)
        val shown = packs.observeReplacement(profileId).first() ?: packs.observePack(profileId).first()
        val ready = shown?.status == PackStatus.READY
        return when (decidePackResume(result, runAttemptCount, ready)) {
            PackResumeDecision.DONE -> Result.success()
            PackResumeDecision.RETRY -> Result.retry()
            PackResumeDecision.GIVE_UP -> Result.failure()
        }
    }

    companion object {
        const val KEY_PROFILE_ID = "profileId"

        /** One job per profile; a second request while one is queued or running is ignored. */
        fun enqueue(context: Context, profileId: String) {
            val request = OneTimeWorkRequestBuilder<OfflinePackDownloadWorker>()
                .setInputData(workDataOf(KEY_PROFILE_ID to profileId))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("c19-pack-$profileId", ExistingWorkPolicy.KEEP, request)
        }
    }
}
