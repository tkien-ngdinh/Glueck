package com.glueck.app.core.auth

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
    private val publishName: suspend (uid: String, displayName: String) -> Unit = { _, _ -> },
) : AuthRepository {

    @Inject
    constructor(
        gateway: AuthGateway,
        cleanupRegistry: SessionCleanupRegistry,
        mode: DataSourceMode,
        directory: FirestoreUserDirectory,
    ) : this(
        gateway,
        cleanupRegistry,
        demoSignInAllowed = mode == DataSourceMode.EMULATOR,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        publishName = directory::publish,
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
        // Covers sign-in, registration and a session restored at start-up alike.
        scope.launch {
            _currentSession
                .map { if (it.isSignedIn) it.uid to it.displayName else null }
                .distinctUntilChanged()
                .collect { named -> named?.let { (uid, name) -> publishName(uid, name) } }
        }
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

    override suspend fun registerEmail(email: String, password: String, name: String): Result<UserSession> {
        if (email.isBlank() || password.isBlank() || name.isBlank()) {
            return Result.failure(ContractError.Conflict(message = "Email, password and name are required"))
        }
        return signInAs(email.trim()) { gateway.register(it, password, name.trim()) }
    }

    override suspend fun signInWithGoogle(idToken: String): Result<UserSession> {
        if (idToken.isBlank()) return Result.failure(ContractError.Unauthenticated())
        return signInAs(null) { gateway.signInWithGoogle(idToken) }
    }

    override suspend fun sendEmailVerification(): Result<Unit> = authResult {
        transition.withLock { gateway.sendEmailVerification() }
    }

    override suspend fun refreshEmailVerification(): Result<Boolean> = authResult {
        transition.withLock {
            val previous = _currentSession.value
            if (!previous.isSignedIn) throw ContractError.Unauthenticated()
            val user = gateway.reloadUser()
            if (previous.uid != user.uid) throw ContractError.Unauthenticated()
            val updated = sessionFor(user, _currentSession.value.activeProfileId)
            _currentSession.value = updated
            !updated.needsEmailVerification
        }
    }

    override suspend fun sendPasswordReset(email: String): Result<Unit> = authResult {
        if (email.isBlank()) throw ContractError.Conflict(message = "Email is required")
        gateway.sendPasswordReset(email.trim())
    }

    /** Cleans up first when the account changes, then signs in; a failed sign-in keeps the old session. */
    private suspend fun signInAs(email: String?, signIn: suspend (String) -> AuthUser): Result<UserSession> =
        authResult {
            transition.withLock {
                cleanupRegistry.duringTransition {
                    val previous = _currentSession.value
                    if (previous.isSignedIn && (email == null || !previous.email.equals(email, ignoreCase = true))) {
                        cleanUp(CleanupReason.ACCOUNT_SWITCH)
                    }
                    val user = signIn(email.orEmpty())
                    val keepProfile = previous.activeProfileId.takeIf { previous.uid == user.uid }
                    sessionFor(user, keepProfile).also { _currentSession.value = it }
                }
            }
        }

    private suspend fun <T> authResult(action: suspend () -> T): Result<T> =
        try {
            Result.success(action())
        } catch (e: CancellationException) {
            throw e
        } catch (e: ContractError) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(ContractError.Retryable(e.message ?: "Sign-in failed"))
        }

    override suspend fun setActiveProfile(profileId: String): Result<Unit> =
        setActiveProfileFor(_currentSession.value.uid, profileId)

    override suspend fun setActiveProfileFor(uid: String, profileId: String): Result<Unit> {
        if (profileId.isBlank()) return Result.failure(ContractError.Conflict(message = "Blank profile ID"))
        while (true) {
            val session = _currentSession.value
            if (!session.isSignedIn || session.uid != uid || session.needsEmailVerification) {
                return Result.failure(ContractError.Unauthenticated())
            }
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
        val demoRole = DemoAccounts.roleOf(user.email).takeIf { demoSignInAllowed }
        val fallbackName = user.email.substringBefore('@').ifBlank { user.uid }
        return UserSession(
            uid = user.uid,
            displayName = user.displayName.ifBlank { demoRole?.let(DemoAccounts::displayNameFor) ?: fallbackName },
            email = user.email,
            isSignedIn = true,
            activeProfileId = activeProfileId ?: DemoAccounts.DEMO_PROFILE_ID.takeIf { demoRole != null },
            defaultRole = demoRole ?: CareRole.VIEW_ONLY,
            needsEmailVerification = demoRole == null && !user.emailVerified,
        )
    }
}

/** Signed-in Firebase account, reduced to what T01 needs. */
data class AuthUser(
    val uid: String,
    val email: String,
    val displayName: String,
    val emailVerified: Boolean = true,
)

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

    suspend fun register(email: String, password: String, name: String): AuthUser = throw ContractError.Forbidden()
    suspend fun signInWithGoogle(idToken: String): AuthUser = throw ContractError.Forbidden()
    suspend fun sendEmailVerification(): Unit = throw ContractError.Forbidden()
    suspend fun reloadUser(): AuthUser = throw ContractError.Forbidden()
    suspend fun sendPasswordReset(email: String): Unit = throw ContractError.Forbidden()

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

    override suspend fun register(email: String, password: String, name: String): AuthUser = mapErrors {
        val user = auth.createUserWithEmailAndPassword(email, password).await().user
            ?: throw ContractError.Unauthenticated()
        // The account already exists at this point. Profile-name failure must not strand sign-up.
        try {
            user.updateProfile(userProfileChangeRequest { displayName = name }).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The account can still verify and edit its profile after sign-in.
        }
        user.toAuthUser()
    }

    override suspend fun signInWithGoogle(idToken: String): AuthUser = mapErrors {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        (auth.signInWithCredential(credential).await().user ?: throw ContractError.Unauthenticated()).toAuthUser()
    }

    override suspend fun sendEmailVerification(): Unit = mapErrors {
        requireUser().sendEmailVerification().await()
    }

    override suspend fun reloadUser(): AuthUser = mapErrors {
        val user = requireUser()
        user.reload().await()
        if (user.isEmailVerified) user.getIdToken(true).await()
        user.toAuthUser()
    }

    override suspend fun sendPasswordReset(email: String): Unit = mapErrors {
        try {
            auth.sendPasswordResetEmail(email).await()
        } catch (_: FirebaseAuthInvalidUserException) {
            // Show the same result for registered and unregistered addresses.
        }
    }

    override fun signOut() = auth.signOut()

    private fun requireUser(): FirebaseUser = auth.currentUser ?: throw ContractError.Unauthenticated()

    private fun FirebaseUser.toAuthUser() = AuthUser(uid, email.orEmpty(), displayName.orEmpty(), isEmailVerified)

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
