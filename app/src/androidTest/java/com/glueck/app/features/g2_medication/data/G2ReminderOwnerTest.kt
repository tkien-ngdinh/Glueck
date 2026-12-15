package com.glueck.app.features.g2_medication.data

import android.content.Context
import android.content.ContextWrapper
import com.glueck.app.core.auth.*
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class G2ReminderOwnerTest {
    @Test fun sessionStartRetriesFailedCleanupAndStopUnregisters() = runBlocking<Unit> {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "session-test-" + UUID.randomUUID()
        val context = object : ContextWrapper(target) {
            override fun getSharedPreferences(ignored: String?, mode: Int) = target.getSharedPreferences(name, mode)
        }
        val registry = SessionCleanupRegistry()
        val auth = FakeAuthRepository(registry)
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val owner = G2ReminderOwner(context, auth)
        val id = owner.claim("profile-self-001", "test").scheduleId
        val file = java.io.File.createTempFile("sessions", ".state", target.cacheDir).apply { delete() }
        var failWrite = false
        val store = LocalReminderStore(file) { staged, dest ->
            if (failWrite) throw java.io.IOException("injected cleanup failure")
            android.system.Os.rename(staged.path, dest.path)
        }
        val alarms = object : com.glueck.app.core.notification.ReminderAlarmBackend {
            override fun hasExactAlarmPermission() = false
            override fun setExact(alarm: com.glueck.app.core.notification.ReminderAlarm) {}
            override fun setInexact(alarm: com.glueck.app.core.notification.ReminderAlarm) {}
            override fun cancel(scheduleId: String, occurrenceId: String) {}
        }
        val scheduler = AndroidLocalReminderScheduler(store, alarms, owner = owner)
        val now = System.currentTimeMillis()
        scheduler.schedule(id, 1, com.glueck.app.core.contracts.ReminderOccurrence("test", now + 60_000, now + 120_000, "demo")).getOrThrow()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
        val access = G2Access(com.glueck.app.core.data.DataSourceMode.FAKE, auth,
            com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker())
        val sessions = G2ReminderSessions(
            auth, registry, owner, scheduler, access, store, { error("Firebase used in FAKE") }, scope,
        )
        try {
            sessions.start()
            sessions.start()
            assertEquals(1, registry.registeredNames.count { it == "s04-local-reminders" })
            failWrite = true
            val report = registry.runAll(CleanupReason.SIGN_OUT)
            assertFalse(report.failed.isEmpty())
            assertFalse(owner.allows(id))
            sessions.stop()
            assertFalse("s04-local-reminders" in registry.registeredNames)
            failWrite = false
            sessions.start()
            kotlinx.coroutines.withTimeout(8_000) {
                while (scheduler.snapshot(id).getOrThrow()!!.reminders.isNotEmpty()) kotlinx.coroutines.delay(50)
            }
        } finally {
            sessions.stop()
            scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
            file.delete()
            target.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test fun enrollmentReopenRevocationAndNamespaceAreFailClosed() = runBlocking<Unit> {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "owner-test-" + UUID.randomUUID()
        var failCommit = false
        val realPrefs = target.getSharedPreferences(name, Context.MODE_PRIVATE)
        val prefs = object : android.content.SharedPreferences by realPrefs {
            override fun edit(): android.content.SharedPreferences.Editor {
                val editor = realPrefs.edit()
                return object : android.content.SharedPreferences.Editor by editor {
                    override fun putString(key: String?, value: String?): android.content.SharedPreferences.Editor {
                        editor.putString(key, value)
                        return this
                    }
                    override fun commit() = if (failCommit) false else editor.commit()
                }
            }
        }
        val context = object : ContextWrapper(target) {
            override fun getSharedPreferences(ignored: String?, mode: Int) = prefs
        }
        val auth = FakeAuthRepository(SessionCleanupRegistry())
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val owner = G2ReminderOwner(context, auth)
        val scope = owner.claim("profile-self-001", "demo")
        assertTrue(owner.allows(scope.scheduleId))
        val vaccination = owner.claim("profile-self-001", "vax-plan")
        assertTrue(vaccination.scheduleId.startsWith("g2/s21/"))
        assertTrue(owner.allows(vaccination.scheduleId))
        assertFalse(owner.allows(vaccination.scheduleId + "/invalid"))
        assertFalse(owner.allows("g2/unknown/domain"))
        assertFalse(owner.allows("g3/valid-domain"))
        assertFalse(owner.owns("g3/valid-domain")) // Generic T02a delegates this policy to its consumer.
        val nextProcessAuth = FakeAuthRepository(SessionCleanupRegistry())
        assertTrue(G2ReminderOwner(context, nextProcessAuth).allows(scope.scheduleId))
        failCommit = true
        try { owner.revoke(); fail("Expected persistence error") } catch (_: com.glueck.app.core.contracts.ContractError.Retryable) {}
        assertFalse(owner.allows(scope.scheduleId))
        assertFalse(owner.allows(vaccination.scheduleId))
        failCommit = false
        owner.retryRevocation()
        assertFalse(owner.allows(scope.scheduleId))
        try {
            owner.claim("profile-self-001", "demo")
            fail("The same auth session may not claim a new enrollment during cleanup")
        } catch (_: com.glueck.app.core.contracts.ContractError.Forbidden) {}
        auth.signOut()
        assertFalse(G2ReminderOwner(context, auth).allows(scope.scheduleId))
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val newScope = owner.claim("profile-self-001", "demo")
        assertNotEquals(scope.scheduleId, newScope.scheduleId)
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        assertFalse(owner.allows(newScope.scheduleId))
        owner.revokeIfDifferent(auth.currentSession.value)
        assertFalse(G2ReminderOwner(context, nextProcessAuth).allows(newScope.scheduleId))
        target.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
    }
}
