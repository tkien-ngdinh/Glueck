package com.glueck.app.core.notification

import com.glueck.app.core.contracts.LocalReminderScheduleSource
import com.glueck.app.core.contracts.LocalReminderScheduler
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield

/** Pure action filtering so JVM tests exercise the same dispatch decision as both receivers. */
enum class ReminderReceiverKind {
    BOOT,
    TIME_CHANGE,
    EXACT_GRANTED;

    fun accepts(action: String?): Boolean = when (this) {
        BOOT -> action == "android.intent.action.BOOT_COMPLETED"
        TIME_CHANGE -> action == "android.intent.action.TIME_SET" || action == "android.intent.action.TIMEZONE_CHANGED"
        EXACT_GRANTED -> action == "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
    }
}

class ReminderReconcileDispatcher @Inject constructor(
    private val source: LocalReminderScheduleSource,
    private val scheduler: LocalReminderScheduler,
) {
    suspend fun dispatch(kind: ReminderReceiverKind, action: String?): Result<Unit> {
        if (!kind.accepts(action)) return Result.success(Unit)
        if (kind == ReminderReceiverKind.EXACT_GRANTED && !scheduler.hasExactAlarmPermission()) return Result.success(Unit)
        return reconcileLocal()
    }

    suspend fun reconcileLocal(): Result<Unit> {
        currentCoroutineContext().ensureActive()
        val snapshots = source.currentSchedules().getOrElse {
            if (it is CancellationException) throw it
            return Result.failure(it)
        }
        var firstFailure: Throwable? = null
        for (snapshot in snapshots) {
            yield()
            scheduler.reconcile(snapshot).exceptionOrNull()?.let { failure ->
                if (failure is CancellationException) throw failure
                val previous = firstFailure
                if (previous == null) {
                    firstFailure = failure
                } else if (previous !== failure) {
                    previous.addSuppressed(failure)
                }
            }
        }
        // A failed schedule must not prevent independent schedules from being restored.
        return firstFailure?.let { Result.failure(it) } ?: Result.success(Unit)
    }
}
