package com.glueck.app.core.notification

import com.glueck.app.core.contracts.LocalReminderScheduleSource
import com.glueck.app.core.contracts.LocalReminderScheduler
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield

/** Pure action filtering so JVM tests exercise the same dispatch decision as both receivers. */
enum class ReminderReceiverKind {
    BOOT,
    TIME_CHANGE;

    fun accepts(action: String?): Boolean = when (this) {
        BOOT -> action == "android.intent.action.BOOT_COMPLETED"
        TIME_CHANGE -> action == "android.intent.action.TIME_SET" || action == "android.intent.action.TIMEZONE_CHANGED"
    }
}

class ReminderReconcileDispatcher @Inject constructor(
    private val source: LocalReminderScheduleSource,
    private val scheduler: LocalReminderScheduler,
) {
    suspend fun dispatch(kind: ReminderReceiverKind, action: String?): Result<Unit> {
        if (!kind.accepts(action)) return Result.success(Unit)
        currentCoroutineContext().ensureActive()
        val snapshots = source.currentSchedules().getOrElse { return Result.failure(it) }
        for (snapshot in snapshots) {
            yield()
            scheduler.reconcile(snapshot).getOrElse { return Result.failure(it) }
        }
        return Result.success(Unit)
    }
}
