package com.glueck.app.core.auth

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.userProfileChangeRequest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Demo accounts that exist only in the Firebase Auth emulator. */
object DemoAccounts {
    const val PASSWORD = "glueck-demo-123"
    const val DEMO_PROFILE_ID = "profile-self-001"
    private const val DOMAIN = "@glueck.local"

    fun emailFor(role: CareRole) = role.name.lowercase() + DOMAIN
    fun displayNameFor(role: CareRole) = "Demo ${role.name}"
    fun roleOf(email: String): CareRole? = CareRole.entries.firstOrNull { emailFor(it).equals(email, ignoreCase = true) }
}

/**
 * T01 on Firebase Auth, for [DataSourceMode.EMULATOR] and [DataSourceMode.FIREBASE].
 *
 * - The session mirrors FirebaseAuth. Every change of account runs [SessionCleanupRegistry] first,
 *   handler by handler in registration order, whether it came from here or from outside (token
 *   revoked, user deleted, sign-out elsewhere).
 * - Sign-out and account switch are serialized, and sign-out cannot be cancelled half way: the
 *   cleanup and the closing of the session always finish.
 * - Demo sign-in exists only against the emulator; a real project never receives the demo password.
 */
@Singleton
class FirebaseAuthRepository internal constructor(
    private val gateway: AuthGateway,
    private val cleanupRegistry: SessionCleanupRegistry,
    private val demoSignInAllowed: Boolean,
    scope: CoroutineScope,
) : AuthRepository {

    @Inject
    constructor(
        gateway: AuthGateway,
        cleanupRegistry: SessionCleanupRegistry,
        mode: DataSourceMode,
    ) : this(
        gateway,
        cleanupRegistry,
        demoSignInAllowed = mode == DataSourceMode.EMULATOR,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val signedOut = UserSession(
        uid = "",
        displayName = "",
        email = "",
        isSignedIn = false,
        activeProfileId = null,
        defaultRole = CareRole.OWNER,
    )

    /** Serializes every change of account so cleanup, sign-in and the listener never interleave. */
    private val transition = Mutex()
    private val _currentSession = MutableStateFlow(sessionFor(runCatching { gateway.currentUser() }.getOrNull()))
    private val _lastCleanup = MutableStateFlow<CleanupReport?>(null)

    override val currentSession: StateFlow<UserSession> = _currentSession.asStateFlow()

    /** Outcome of the latest cleanup run: the evidence that sign-out / account switch cleaned up. */
    val lastCleanup: StateFlow<CleanupReport?> = _lastCleanup.asStateFlow()

    init {
        scope.launch {
            try {
                gateway.observeUser().collect { onExternalChange() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // FirebaseAuth unavailable (not configured): the session stays signed out.
            }
        }
    }

    override suspend fun signInDemo(role: CareRole): Result<UserSession> {
        if (!demoSignInAllowed) {
            return Result.failure(ContractError.Forbidden("Demo sign-in is only available against the emulator"))
        }
        return signInAs(DemoAccounts.emailFor(role)) {
            gateway.signInOrCreate(it, DemoAccounts.PASSWORD, DemoAccounts.displayNameFor(role))
        }
    }

    override suspend fun signInWithEmail(email: String, password: String): Result<UserSession> {
        if (email.isBlank() || password.isEmpty()) {
            return Result.failure(ContractError.Conflict(message = "Email and password are required"))
        }
        return signInAs(email.trim()) { gateway.signIn(it, password) }
    }

    /** Cleans up first when the account changes, then signs in; a failed sign-in keeps the old session. */
    private suspend fun signInAs(email: String, signIn: suspend (String) -> AuthUser): Result<UserSession> =
        try {
            transition.withLock {
                cleanupRegistry.duringTransition {
                    val previous = _currentSession.value
                    if (previous.isSignedIn && !previous.email.equals(email, ignoreCase = true)) {
                        cleanUp(CleanupReason.ACCOUNT_SWITCH)
                    }
                    val user = signIn(email)
                    val keepProfile = previous.activeProfileId.takeIf { previous.uid == user.uid }
                    sessionFor(user, keepProfile).also { _currentSession.value = it }
                }
            }.let { Result.success(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ContractError) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(ContractError.Retryable(e.message ?: "Sign-in failed"))
        }

    override suspend fun setActiveProfile(profileId: String): Result<Unit> {
        if (profileId.isBlank()) return Result.failure(ContractError.Conflict(message = "Blank profile ID"))
        while (true) {
            val session = _currentSession.value
            if (!session.isSignedIn) return Result.failure(ContractError.Unauthenticated())
            if (_currentSession.compareAndSet(session, session.copy(activeProfileId = profileId))) {
                return Result.success(Unit)
            }
        }
    }

    override suspend fun signOut(): Result<Unit> = withContext(NonCancellable) {
        transition.withLock {
            cleanupRegistry.duringTransition {
                try {
                    if (_currentSession.value.isSignedIn) cleanUp(CleanupReason.SIGN_OUT)
                } finally {
                    // The session closes even when a handler fails or the caller goes away.
                    gateway.signOut()
                    _currentSession.value = signedOut
                }
            }
        }
        Result.success(Unit)
    }

    /**
     * The event only says "something changed". Auth callbacks queue up while a sign-in or sign-out
     * holds [transition], so by the time this runs the event may be stale: judge by what FirebaseAuth
     * says now, inside the lock.
     */
    private suspend fun onExternalChange() {
        transition.withLock {
            val current = try {
                gateway.currentUser()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val previous = _currentSession.value
            if (current?.uid == previous.uid.takeIf { previous.isSignedIn }) return
            cleanupRegistry.duringTransition {
                if (previous.isSignedIn) {
                    withContext(NonCancellable) {
                        cleanUp(if (current == null) CleanupReason.SIGN_OUT else CleanupReason.ACCOUNT_SWITCH)
                    }
                }
                _currentSession.value = sessionFor(current)
            }
        }
    }

    private suspend fun cleanUp(reason: CleanupReason) {
        _lastCleanup.value = cleanupRegistry.runAll(reason)
    }

    private fun sessionFor(user: AuthUser?, activeProfileId: String? = null): UserSession {
        if (user == null) return signedOut
        val demoRole = DemoAccounts.roleOf(user.email)
        // An unknown account gets the least privileged label and no profile until one is chosen.
        val role = demoRole ?: CareRole.VIEW_ONLY
        return UserSession(
            uid = user.uid,
            displayName = user.displayName.ifBlank { DemoAccounts.displayNameFor(role) },
            email = user.email,
            isSignedIn = true,
            activeProfileId = activeProfileId ?: DemoAccounts.DEMO_PROFILE_ID.takeIf { demoRole != null },
            defaultRole = role,
        )
    }
}

/** Signed-in Firebase account, reduced to what T01 needs. */
data class AuthUser(val uid: String, val email: String, val displayName: String)

/**
 * The only door to FirebaseAuth for T01. Keeps [FirebaseAuthRepository] testable on the JVM and keeps
 * every other package off `FirebaseAuth.getInstance()`.
 */
interface AuthGateway {
    fun currentUser(): AuthUser?

    /** Emits the current user at once, then on every sign-in, sign-out or account switch. */
    fun observeUser(): Flow<AuthUser?>

    /** Signs in, creating the account first when it does not exist. Emulator demo accounts only. */
    suspend fun signInOrCreate(email: String, password: String, displayName: String): AuthUser

    /** Signs in an existing account; never creates one. */
    suspend fun signIn(email: String, password: String): AuthUser

    fun signOut()
}

@Singleton
class FirebaseAuthGateway @Inject constructor(
    private val clients: G4FirebaseClients,
) : AuthGateway {
    private val auth: FirebaseAuth get() = clients.firebaseAuth

    override fun currentUser(): AuthUser? = auth.currentUser?.toAuthUser()

    override fun observeUser(): Flow<AuthUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.toAuthUser()) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override suspend fun signInOrCreate(email: String, password: String, displayName: String): AuthUser =
        mapErrors {
            val signedIn = try {
                auth.signInWithEmailAndPassword(email, password).await().user
            } catch (e: FirebaseAuthException) {
                // The emulator reports an unknown account as an invalid user or invalid credential.
                try {
                    val created = auth.createUserWithEmailAndPassword(email, password).await().user
                    created?.updateProfile(userProfileChangeRequest { this.displayName = displayName })?.await()
                    created
                } catch (_: FirebaseAuthUserCollisionException) {
                    throw ContractError.Unauthenticated("Wrong password for $email")
                }
            }
            (signedIn ?: throw ContractError.Unauthenticated("Sign-in returned no user")).toAuthUser()
        }

    override suspend fun signIn(email: String, password: String): AuthUser = mapErrors {
        (auth.signInWithEmailAndPassword(email, password).await().user
            ?: throw ContractError.Unauthenticated("Sign-in returned no user")).toAuthUser()
    }

    override fun signOut() = auth.signOut()

    private fun FirebaseUser.toAuthUser() = AuthUser(uid, email.orEmpty(), displayName.orEmpty())

    private inline fun <T> mapErrors(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ContractError) {
        throw e
    } catch (e: FirebaseNetworkException) {
        throw ContractError.Network(e.message ?: "Network unavailable")
    } catch (e: FirebaseAuthException) {
        throw ContractError.Unauthenticated(e.message ?: "Authentication failed")
    }
}
