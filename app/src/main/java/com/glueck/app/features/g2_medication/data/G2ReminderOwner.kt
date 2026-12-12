package com.glueck.app.features.g2_medication.data

import android.annotation.SuppressLint
import android.content.Context
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.notification.ReminderAlarm
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

internal data class S04ReminderScope(val scheduleId: String, val profileId: String) {
    fun occurrence(id: String): String = "$scheduleId/$id"

    fun originalId(id: String): String? =
        id.takeIf { it.startsWith("$scheduleId/") }?.removePrefix("$scheduleId/")?.takeIf(String::isNotBlank)

    companion object {
        fun parse(scheduleId: String): S04ReminderScope? {
            val parts = scheduleId.split('/', limit = 5)
            if (parts.size != 5 || parts[0] != "g2" || parts[1] != "s04" || parts.drop(2).any(String::isBlank)) return null
            return S04ReminderScope(scheduleId, parts[3])
        }
    }
}

internal interface ReminderOwnership {
    fun owns(scheduleId: String): Boolean
    fun allows(scheduleId: String): Boolean
    fun claim(profileId: String, baseScheduleId: String): S04ReminderScope = throw ContractError.Forbidden()
}

/** A persisted enrollment survives process death. Explicit logout invalidates its generation. */
@Singleton
internal class G2ReminderOwner @Inject constructor(
    @ApplicationContext context: Context,
    private val auth: AuthRepository,
) : ReminderOwnership {
    private val enrollment = context.getSharedPreferences("s04_reminder_owner", Context.MODE_PRIVATE)
    // Reference guard blocks re-enrollment while cleanup precedes an auth transition.
    // Durable generation deletion, not this process-local reference, protects the next process.
    private var revokedSession: UserSession? = null
    private var revocationPending = false

    @Synchronized
    override fun claim(profileId: String, baseScheduleId: String): S04ReminderScope {
        val session = auth.currentSession.value
        if (revocationPending || !session.isSignedIn || session === revokedSession || session.activeProfileId != profileId) {
            throw ContractError.Forbidden()
        }
        val existing = enrollment.getString(GENERATION, null)
        val token = if (existing != null && enrollment.getString(OWNER, null) == session.uid) {
            existing
        } else {
            UUID.randomUUID().toString().also {
                commitEnrollment(session.uid, it)
            }
        }
        return S04ReminderScope("g2/s04/$token/$profileId/$baseScheduleId", profileId)
    }

    override fun owns(scheduleId: String) = scheduleId.startsWith("g2/") || scheduleId == "schedule-demo-001"

    @Synchronized
    override fun allows(scheduleId: String): Boolean {
        if (S04ReminderScope.parse(scheduleId) == null) return false
        val token = enrollment.getString(GENERATION, null) ?: return false
        val current = auth.currentSession.value
        return !revocationPending && current !== revokedSession && scheduleId.startsWith("g2/s04/$token/") &&
            (!current.isSignedIn || current.uid == enrollment.getString(OWNER, null))
    }

    @Synchronized
    fun revoke() {
        revokedSession = auth.currentSession.value
        revocationPending = true
        retryRevocation()
    }

    @Synchronized
    fun revokeIfDifferent(session: UserSession): Boolean {
        val owner = enrollment.getString(OWNER, null) ?: return false
        if (!session.isSignedIn || session.uid == owner || session !== auth.currentSession.value) return false
        revocationPending = true
        retryRevocation()
        return true
    }

    @Synchronized
    fun retryRevocation() {
        if (revocationPending) {
            commitEnrollment(null, null)
            revocationPending = false
        }
    }

    @SuppressLint("UseKtx") // The synchronous commit result controls whether enrollment may change.
    private fun commitEnrollment(uid: String?, generation: String?) {
        if (!enrollment.edit().putString(OWNER, uid).putString(GENERATION, generation).commit()) {
            throw ContractError.Retryable("S04 reminder ownership could not be saved")
        }
    }

    fun canOpen(alarm: ReminderAlarm, profileId: String): Boolean {
        val session = auth.currentSession.value
        return session.isSignedIn && session.activeProfileId == profileId && allows(alarm.scheduleId)
    }

    private companion object {
        const val GENERATION = "generation"
        const val OWNER = "owner"
    }
}
