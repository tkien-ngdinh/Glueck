package com.glueck.app

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.CleanupReason
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthSessionLifecycleTest {
    private val registry = SessionCleanupRegistry()
    private val repo = FakeAuthRepository(registry)
    private val calls = mutableListOf<String>()

    private fun registerAll() {
        listOf("C16-notes", "C19-offline", "T03-room").forEach { name ->
            registry.register(name) { reason -> calls += "$name:$reason" }
        }
    }

    @Test
    fun signOut_runsAllRegisteredHandlers() = runTest {
        registerAll()
        repo.signInDemo(CareRole.OWNER)
        repo.setActiveProfile("profile-child-01")
        assertTrue(calls.isEmpty())

        repo.signOut()

        assertEquals(
            listOf("C16-notes:SIGN_OUT", "C19-offline:SIGN_OUT", "T03-room:SIGN_OUT"),
            calls,
        )
        assertFalse(repo.currentSession.value.isSignedIn)
        assertEquals(null, repo.currentSession.value.activeProfileId)
    }

    @Test
    fun switchingAccount_runsCleanup_butSwitchingProfileDoesNot() = runTest {
        registerAll()
        repo.signInDemo(CareRole.OWNER)
        repo.setActiveProfile("profile-child-01")
        assertTrue(calls.isEmpty())

        repo.signInDemo(CareRole.VIEW_ONLY)
        assertEquals(3, calls.size)
        assertTrue(calls.all { it.endsWith(CleanupReason.ACCOUNT_SWITCH.name) })
    }

    @Test
    fun failingHandler_doesNotBlockOthers_andSessionStillClosed() = runTest {
        registry.register("bad") { error("boom") }
        registry.register("good") { calls += "good" }
        repo.signInDemo(CareRole.OWNER)

        val result = repo.signOut()

        assertTrue(result.isSuccess)
        assertEquals(listOf("good"), calls)
        assertFalse(repo.currentSession.value.isSignedIn)
    }

    @Test
    fun runAll_reportsFailures() = runTest {
        registry.register("bad") { error("boom") }
        registry.register("good") { }
        val report = registry.runAll(CleanupReason.SIGN_OUT)
        assertEquals(listOf("good"), report.succeeded)
        assertEquals(setOf("bad"), report.failed.keys)
        assertFalse(report.isClean)
    }

    @Test
    fun register_sameNameReplaces_andUnregisterWorks() = runTest {
        registry.register("x") { calls += "old" }
        val unregister = registry.register("x") { calls += "new" }
        assertEquals(listOf("x"), registry.registeredNames)
        registry.runAll(CleanupReason.SIGN_OUT)
        assertEquals(listOf("new"), calls)
        unregister()
        assertTrue(registry.registeredNames.isEmpty())
    }

    @Test
    fun setActiveProfile_requiresSignIn() = runTest {
        val r = repo.setActiveProfile("p1")
        assertTrue(r.exceptionOrNull() is ContractError.Unauthenticated)
    }

    @Test
    fun allFiveRoles_canSignIn_withDistinctUids() = runTest {
        val uids = CareRole.entries.map { repo.signInDemo(it).getOrThrow().uid }
        assertEquals(5, uids.toSet().size)
    }
}
