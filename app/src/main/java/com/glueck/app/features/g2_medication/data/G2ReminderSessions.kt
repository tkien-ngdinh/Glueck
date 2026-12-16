package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import javax.inject.Provider
import com.glueck.app.core.notification.ReminderAlarm
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    private val store: LocalReminderStore,
    private val backend: Provider<FirestoreG2Store>,
    @param:G2SessionScope private val scope: CoroutineScope,
) {
    val session = auth.currentSession

    private var observer: kotlinx.coroutines.Job? = null
    private var grants: kotlinx.coroutines.Job? = null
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
        if (!access.demo) grants = scope.launch {
            access.updates.collect {
                if (!session.value.isSignedIn) return@collect
                g2Result {
                    val schedules = store.currentSchedules().getOrThrow().mapNotNull {
                        S04ReminderScope.parse(it.scheduleId)
                    }.groupBy { it.profileId to it.vaccination }
                    for ((target, owned) in schedules) {
                        val (profileId, vaccination) = target
                        val scope = if (vaccination) CareScope.VACCINATION else CareScope.MEDICATION
                        val error = g2Result { access.requireReminderAccess(profileId, scope) }.exceptionOrNull()
                        if (error is ContractError.Forbidden || error is ContractError.Expired) {
                            owned.forEach { scheduler.revokeSharing(it.scheduleId) }
                        }
                    }
                }.onFailure { com.glueck.app.core.notification.logReminderFailure(it) }
            }
        }
    }

    @Synchronized
    fun stop() {
        grants?.cancel()
        grants = null
        observer?.cancel()
        observer = null
        unregister?.invoke()
        unregister = null
    }

    suspend fun target(alarm: ReminderAlarm): G2ReminderTarget? = g2Result {
        val scope = S04ReminderScope.parse(alarm.scheduleId) ?: return@g2Result null
        val occurrence = scope.originalId(alarm.occurrenceId) ?: return@g2Result null
        if (!owner.canOpen(alarm, scope.profileId)) return@g2Result null
        val careScope = if (scope.vaccination) CareScope.VACCINATION else CareScope.MEDICATION
        access.require(scope.profileId, careScope, CareAction.READ)
        if (!access.demo) {
            val remote = backend.get()
            val valid = if (scope.vaccination) {
                remote.vaccinations(scope.profileId).any {
                    it.draft.id == occurrence && it.draft.planned && it.status == "ACTIVE" && it.version == alarm.scheduleVersion &&
                        it.reminderAt == alarm.triggerAtEpochMillis
                }
            } else {
                val item = remote.intake(scope.profileId, occurrence).occurrence
                item.status in setOf(MedicationOccurrenceStatus.SCHEDULED, MedicationOccurrenceStatus.SNOOZED) &&
                    scope.scheduleId.endsWith("/" + item.scheduleId) &&
                    item.scheduleVersion == alarm.scheduleVersion && item.dueAtEpochMillis == alarm.triggerAtEpochMillis
            }
            if (!valid) return@g2Result null
        }
        G2ReminderTarget(scope.profileId, occurrence, scope.vaccination).takeIf { scheduler.isOpenable(alarm) && owner.canOpen(alarm, scope.profileId) }
    }.getOrNull()
}
