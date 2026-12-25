package com.glueck.app

import com.glueck.app.core.auth.AuthGateway
import com.glueck.app.core.auth.AuthUser
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.CleanupReason
import com.glueck.app.core.auth.DemoAccounts
import com.glueck.app.core.auth.FirebaseAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirebaseAuthRepositoryTest {
    private class FakeGateway : AuthGateway {
        /** Every change is queued like the SDK's callbacks, not collapsed like a StateFlow. */
        val events = MutableSharedFlow<AuthUser?>(extraBufferCapacity = 64)
        var user: AuthUser? = null
            set(value) {
                field = value
                events.tryEmit(value)
            }
        var failSignIn: ContractError? = null
        val signIns = mutableListOf<String>()
        var verificationSends = 0
        val passwordResets = mutableListOf<String>()
        override fun currentUser() = user
        override fun observeUser(): Flow<AuthUser?> = events.onStart { emit(user) }
        override suspend fun signIn(email: String, password: String): AuthUser {
            failSignIn?.let { throw it }
            if (password != "right") throw ContractError.Unauthenticated("Wrong password")
            signIns += email
            return AuthUser("uid-$email", email, "").also { user = it }
        }
        override suspend fun signInOrCreate(email: String, password: String, displayName: String): AuthUser {
            failSignIn?.let { throw it }
            signIns += email
            return AuthUser("uid-$email", email, displayName).also { user = it }
        }
        override suspend fun register(email: String, password: String, name: String): AuthUser =
            AuthUser("uid-$email", email, name, emailVerified = false).also { user = it }

        override suspend fun sendEmailVerification() { verificationSends++ }
        override suspend fun reloadUser(): AuthUser = checkNotNull(user)
        override suspend fun sendPasswordReset(email: String) { passwordResets += email }
        override suspend fun signInWithGoogle(idToken: String): AuthUser =
            AuthUser("uid-google", "google@example.test", "Google user").also { user = it }
        override fun signOut() {
            user = null
        }
    }

    private val gateway = FakeGateway()
    private val registry = SessionCleanupRegistry()
    private val calls = mutableListOf<String>()
    private val published = mutableListOf<Pair<String, String>>()
    private val scope = CoroutineScope(UnconfinedTestDispatcher() + Job())

    private fun repo(demo: Boolean = true) = FirebaseAuthRepository(
        gateway,
        registry,
        demoSignInAllowed = demo,
        scope = scope,
        publishName = { uid, name -> published += uid to name },
    )

    private fun registerAll() {
        listOf("C16-notes", "C19-offline", "T03-room").forEach { name ->
            registry.register(name) { reason -> calls += "$name:$reason" }
        }
    }

    @Test
    fun registeredAccountMustVerifyBeforeActivatingProfile() = runTest {
        val auth = repo(demo = false)
        val registered = auth.registerEmail(" new@example.test ", "password", "New account").getOrThrow()
        assertTrue(registered.needsEmailVerification)
        assertTrue(auth.setActiveProfileFor(registered.uid, "profile").isFailure)
        auth.sendEmailVerification().getOrThrow()
        assertEquals(1, gateway.verificationSends)
        assertFalse(auth.refreshEmailVerification().getOrThrow())

        gateway.user = gateway.user?.copy(emailVerified = true)
        assertTrue(auth.refreshEmailVerification().getOrThrow())
        assertFalse(auth.currentSession.value.needsEmailVerification)
        auth.setActiveProfileFor(registered.uid, "profile").getOrThrow()
        assertEquals("profile", auth.currentSession.value.activeProfileId)
        auth.sendPasswordReset(" new@example.test ").getOrThrow()
        assertEquals(listOf("new@example.test"), gateway.passwordResets)
    }

    @Test
    fun googleAccountSwitchClearsPreviousProfile() = runTest {
        val auth = repo(demo = false)
        val previous = auth.signInWithEmail("old@example.test", "right").getOrThrow()
        auth.setActiveProfile("old-profile").getOrThrow()
        val google = auth.signInWithGoogle("test-token").getOrThrow()
        assertEquals("uid-google", google.uid)
        assertNull(google.activeProfileId)
        assertTrue(auth.setActiveProfileFor(previous.uid, "old-profile").isFailure)
        assertEquals(CleanupReason.ACCOUNT_SWITCH, auth.lastCleanup.value?.reason)
    }

    @Test
    fun eachSignedInAccountPublishesItsNameOnce() = runTest {
        val auth = repo(demo = false)
        val registered = auth.registerEmail("new@example.test", "password", "New account").getOrThrow()
        auth.setActiveProfileFor(registered.uid, "profile")
        auth.signInWithGoogle("test-token").getOrThrow()
        auth.signOut()

        assertEquals(listOf(registered.uid to "New account", "uid-google" to "Google user"), published)
    }

    @Test
    fun demoSignInOpensASessionOnTheDemoProfile() = runTest {
        val repo = repo()
        val owner = repo.signInDemo(CareRole.OWNER).getOrThrow()
        assertTrue(owner.isSignedIn)
        assertEquals("owner@glueck.local", owner.email)
        assertEquals(DemoAccounts.DEMO_PROFILE_ID, owner.activeProfileId)

        repo.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        assertEquals(CareRole.VIEW_ONLY, repo.currentSession.value.defaultRole)
    }

    @Test
    fun signOutRunsEveryHandlerInOrderThenClosesTheSession() = runTest {
        registerAll()
        val repo = repo()
        repo.signInDemo(CareRole.OWNER)
        repo.setActiveProfile("profile-child-01").getOrThrow()
        assertTrue(calls.isEmpty())

        repo.signOut().getOrThrow()

        assertEquals(listOf("C16-notes:SIGN_OUT", "C19-offline:SIGN_OUT", "T03-room:SIGN_OUT"), calls)
        assertFalse(repo.currentSession.value.isSignedIn)
        assertNull(repo.currentSession.value.activeProfileId)
        assertNull(gateway.currentUser())
        assertEquals(listOf("C16-notes", "C19-offline", "T03-room"), repo.lastCleanup.value?.succeeded)
        assertEquals(CleanupReason.SIGN_OUT, repo.lastCleanup.value?.reason)
    }

    @Test
    fun switchingAccountCleansBeforeTheNewAccountIsSignedIn() = runTest {
        val repo = repo()
        repo.signInDemo(CareRole.OWNER)
        registry.register("probe") { calls += "cleanup:signedInAs=${gateway.currentUser()?.email}" }

        repo.signInDemo(CareRole.VIEW_ONLY)

        assertEquals(listOf("cleanup:signedInAs=owner@glueck.local"), calls)
        assertEquals(CleanupReason.ACCOUNT_SWITCH, repo.lastCleanup.value?.reason)
        assertEquals("view_only@glueck.local", repo.currentSession.value.email)
    }

    @Test
    fun signingInAgainAsTheSameAccountOrChangingProfileDoesNotClean() = runTest {
        registerAll()
        val repo = repo()
        repo.signInDemo(CareRole.OWNER)
        repo.setActiveProfile("profile-child-01")
        repo.signInDemo(CareRole.OWNER)
        assertTrue(calls.isEmpty())
        assertEquals("profile-child-01", repo.currentSession.value.activeProfileId)
    }

    @Test
    fun failingHandlerDoesNotBlockOthersNorKeepTheSessionOpen() = runTest {
        registry.register("bad") { error("boom") }
        registry.register("good") { calls += "good" }
        val repo = repo()
        repo.signInDemo(CareRole.OWNER)

        assertTrue(repo.signOut().isSuccess)

        assertEquals(listOf("good"), calls)
        assertEquals(setOf("bad"), repo.lastCleanup.value?.failed?.keys)
        assertFalse(repo.currentSession.value.isSignedIn)
        assertNull(gateway.currentUser())
    }

    @Test
    fun failedSignInKeepsTheCurrentSession() = runTest {
        val repo = repo()
        repo.signInDemo(CareRole.OWNER)
        gateway.failSignIn = ContractError.Network()

        val failed = repo.signInDemo(CareRole.VIEW_ONLY)
        assertThrows(ContractError.Network::class.java) { failed.getOrThrow() }
        assertEquals("owner@glueck.local", repo.currentSession.value.email)
    }

    @Test
    fun signOutOfExternalOriginAlsoCleansUp() = runTest {
        registerAll()
        val repo = repo()
        repo.signInDemo(CareRole.OWNER)

        gateway.user = null // token revoked, or signed out elsewhere

        assertEquals(3, calls.size)
        assertTrue(calls.all { it.endsWith(":SIGN_OUT") })
        assertFalse(repo.currentSession.value.isSignedIn)
    }

    @Test
    fun accountSwitchOfExternalOriginCleansUpAndFollowsTheNewUser() = runTest {
        registerAll()
        val repo = repo()
        repo.signInDemo(CareRole.OWNER)

        gateway.user = AuthUser("uid-other", "family_caregiver@glueck.local", "")

        assertTrue(calls.all { it.endsWith(":ACCOUNT_SWITCH") })
        assertEquals("uid-other", repo.currentSession.value.uid)
        assertEquals(CareRole.FAMILY_CAREGIVER, repo.currentSession.value.defaultRole)
    }

    @Test
    fun persistedUserOpensTheSessionWithoutCleanup() = runTest {
        registerAll()
        gateway.user = AuthUser("uid-owner", "owner@glueck.local", "Demo OWNER")
        val repo = repo()
        assertEquals("uid-owner", repo.currentSession.value.uid)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun unknownAccountsGetNoDemoProfileAndTheLeastPrivilegedLabel() = runTest {
        gateway.user = AuthUser("uid-real", "someone@example.com", "Someone")
        val session = repo().currentSession.value
        assertEquals(CareRole.VIEW_ONLY, session.defaultRole)
        assertNull(session.activeProfileId)
    }

    @Test
    fun demoSignInIsRefusedOutsideTheEmulator() = runTest {
        val repo = repo(demo = false)
        val refused = repo.signInDemo(CareRole.OWNER)
        assertThrows(ContractError.Forbidden::class.java) { refused.getOrThrow() }
        assertTrue(gateway.signIns.isEmpty())
        assertFalse(repo.currentSession.value.isSignedIn)
    }

    @Test
    fun setActiveProfileNeedsASession() = runTest {
        val repo = repo()
        val result = repo.setActiveProfile("p")
        assertThrows(ContractError.Unauthenticated::class.java) { result.getOrThrow() }
    }

    @Test
    fun aStaleAuthEventDoesNotReopenAClosedSession() = runTest {
        val repo = repo()
        repo.signInDemo(CareRole.OWNER)
        val old = gateway.currentUser()!!

        repo.signOut()
        // A callback for the old user that was still queued when the sign-out ran.
        gateway.events.tryEmit(old)

        assertFalse(repo.currentSession.value.isSignedIn)
        assertNull(gateway.currentUser())
    }

    @Test
    fun realEmailSignInSwitchesAccountsWithCleanupAndKeepsTheOldSessionOnFailure() = runTest {
        registerAll()
        val repo = repo(demo = false)

        val wrong = repo.signInWithEmail("a@example.com", "bad")
        assertThrows(ContractError.Unauthenticated::class.java) { wrong.getOrThrow() }
        assertFalse(repo.currentSession.value.isSignedIn)

        val first = repo.signInWithEmail("a@example.com", "right").getOrThrow()
        assertEquals("a@example.com", first.email)
        assertNull(first.activeProfileId)
        assertTrue(calls.isEmpty())

        val failed = repo.signInWithEmail("b@example.com", "bad")
        assertThrows(ContractError.Unauthenticated::class.java) { failed.getOrThrow() }
        // The session stays, but the cache was already cleaned for the switch that was attempted.
        assertEquals("a@example.com", repo.currentSession.value.email)
        assertEquals(3, calls.size)

        repo.signInWithEmail("b@example.com", "right").getOrThrow()
        assertEquals(6, calls.size)
        assertTrue(calls.all { it.endsWith(":ACCOUNT_SWITCH") })
        val blank = repo.signInWithEmail(" ", "right")
        assertThrows(ContractError.Conflict::class.java) { blank.getOrThrow() }
    }
}
