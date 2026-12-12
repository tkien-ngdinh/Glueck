package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.notification.ReminderAlarm
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
internal class G2ReminderSessions @Inject constructor(
    auth: AuthRepository,
    private val registry: SessionCleanupRegistry,
    private val owner: G2ReminderOwner,
    private val scheduler: AndroidLocalReminderScheduler,
    private val access: G2Access,
    @param:G2SessionScope private val scope: CoroutineScope,
) {
    val session = auth.currentSession

    private var observer: kotlinx.coroutines.Job? = null
    private var unregister: (() -> Unit)? = null

    @Synchronized
    fun start() {
        if (observer?.isActive == true) return
        unregister = registry.register("s04-local-reminders") {
            try {
                withContext(Dispatchers.IO) { owner.revoke() }
                scheduler.revokeDisallowed()
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                com.glueck.app.core.notification.logReminderFailure(error)
                throw error
            }
        }
        observer = scope.launch {
            session.collect { current ->
                g2Result {
                    if (current.isSignedIn) {
                        owner.revokeIfDifferent(current)
                    }
                    owner.retryRevocation()
                    scheduler.revokeDisallowed()
                }.onFailure { com.glueck.app.core.notification.logReminderFailure(it) }
            }
        }
    }

    @Synchronized
    fun stop() {
        observer?.cancel()
        observer = null
        unregister?.invoke()
        unregister = null
    }

    suspend fun target(alarm: ReminderAlarm): Pair<String, String>? = g2Result {
        val scope = S04ReminderScope.parse(alarm.scheduleId) ?: return@g2Result null
        val occurrence = scope.originalId(alarm.occurrenceId) ?: return@g2Result null
        if (!owner.canOpen(alarm, scope.profileId)) return@g2Result null
        access.require(scope.profileId, CareScope.MEDICATION, CareAction.READ)
        (scope.profileId to occurrence).takeIf { scheduler.isOpenable(alarm) && owner.canOpen(alarm, scope.profileId) }
    }.getOrNull()
}
