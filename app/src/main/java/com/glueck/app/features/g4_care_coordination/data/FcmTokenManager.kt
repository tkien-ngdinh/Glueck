package com.glueck.app.features.g4_care_coordination.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CleanupReason
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Abstraction over user-scoped FCM token persistence at `users/{uid}/fcm_tokens/{tokenId}`.
 */
interface FcmTokenStore {
    /** Persists [token] under [uid] using deterministic SHA-256 [tokenId]. */
    suspend fun saveToken(uid: String, tokenId: String, token: String)

    /** Removes [tokenId] from [uid]'s registered device tokens. */
    suspend fun deleteToken(uid: String, tokenId: String)
}

/**
 * Abstraction over Firebase Cloud Messaging SDK token retrieval & revocation.
 */
interface FcmTokenProvider {
    /** Fetches the current Android FCM registration token, or null if unavailable. */
    suspend fun fetchToken(): String?

    /** Invalidates the local FCM registration token on Google FCM servers (shared-device safety). */
    suspend fun deleteLocalToken()
}

/**
 * Durable record of the last FCM token registered on this device (survives process death).
 */
data class RegisteredFcmToken(
    val uid: String,
    val tokenId: String,
)

/**
 * Persistent storage for [RegisteredFcmToken] so sign-out cleanup still runs after process kill.
 */
interface FcmTokenRegistrationPrefs {
    fun read(): RegisteredFcmToken?
    fun write(record: RegisteredFcmToken)
    fun clear()
}

/**
 * Lazy Firestore implementation of [FcmTokenStore]; never touches Firebase until called.
 */
@Singleton
class FirestoreFcmTokenStore @Inject constructor(
    private val firestoreProvider: Provider<FirebaseFirestore>,
) : FcmTokenStore {
    override suspend fun saveToken(uid: String, tokenId: String, token: String) {
        firestoreProvider.get()
            .collection("users")
            .document(uid)
            .collection("fcm_tokens")
            .document(tokenId)
            .set(
                mapOf(
                    "token" to token,
                    "platform" to "android",
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()
    }

    override suspend fun deleteToken(uid: String, tokenId: String) {
        firestoreProvider.get()
            .collection("users")
            .document(uid)
            .collection("fcm_tokens")
            .document(tokenId)
            .delete()
            .await()
    }
}

/**
 * Android FirebaseMessaging SDK adapter for [FcmTokenProvider].
 */
@Singleton
class AndroidFcmTokenProvider @Inject constructor() : FcmTokenProvider {
    override suspend fun fetchToken(): String? =
        FirebaseMessaging.getInstance().token.await()?.takeIf { it.isNotBlank() }

    override suspend fun deleteLocalToken() {
        FirebaseMessaging.getInstance().deleteToken().await()
    }
}

/**
 * SharedPreferences-backed durable storage for [FcmTokenRegistrationPrefs].
 */
@Singleton
class SharedPrefsFcmTokenRegistrationPrefs @Inject constructor(
    @param:ApplicationContext context: Context,
) : FcmTokenRegistrationPrefs {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(): RegisteredFcmToken? {
        val uid = prefs.getString(KEY_UID, null)?.takeIf { it.isNotBlank() } ?: return null
        val tokenId = prefs.getString(KEY_TOKEN_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        return RegisteredFcmToken(uid = uid, tokenId = tokenId)
    }

    override fun write(record: RegisteredFcmToken) {
        prefs.edit {
            putString(KEY_UID, record.uid)
            putString(KEY_TOKEN_ID, record.tokenId)
        }
    }

    override fun clear() {
        prefs.edit {
            remove(KEY_UID)
            remove(KEY_TOKEN_ID)
        }
    }

    private companion object {
        const val PREFS_NAME = "glueck_fcm_token_prefs"
        const val KEY_UID = "registered_uid"
        const val KEY_TOKEN_ID = "registered_token_id"
    }
}

/**
 * Manages Android FCM device token lifecycle per signed-in account:
 * - Observes T01 [AuthRepository.currentSession] via [start] to automatically register
 *   the current FCM token after sign-in and account switches.
 * - Persists the registered `(uid, tokenId)` across process death via [FcmTokenRegistrationPrefs].
 * - On sign-out / account switch via [SessionCleanupRegistry], removes the Firestore token document
 *   and revokes the local FCM token (`deleteLocalToken`) so a shared device stops receiving the
 *   previous user's notifications even after external auth revocation (`onExternalChange`).
 */
@Singleton
class FcmTokenManager @Inject constructor(
    private val authRepository: AuthRepository,
    private val dataSourceMode: DataSourceMode,
    private val tokenStore: FcmTokenStore,
    private val tokenProvider: FcmTokenProvider,
    private val prefs: FcmTokenRegistrationPrefs,
    cleanupRegistry: SessionCleanupRegistry,
) {
    private val mutex = Mutex()
    private val started = AtomicBoolean(false)
    private val defaultScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        cleanupRegistry.register(CLEANUP_HANDLER_NAME) { _: CleanupReason ->
            unregisterCurrentToken()
        }
    }

    /**
     * Starts observing [AuthRepository.currentSession] to register the device's FCM token
     * whenever a user signs in or switches accounts. Safe to call multiple times; no-op in FAKE mode.
     *
     * @param scope CoroutineScope used for session observation (override in unit tests).
     */
    fun start(scope: CoroutineScope = defaultScope) {
        if (dataSourceMode == DataSourceMode.FAKE) return
        if (!started.compareAndSet(false, true)) return

        scope.launch {
            authRepository.currentSession
                .distinctUntilChangedBy { it.isSignedIn to it.uid }
                .collect { session ->
                    if (!session.isSignedIn || session.uid.isBlank()) return@collect
                    syncCurrentTokenForSignedInUser().onFailure { error ->
                        if (error is CancellationException) throw error
                        Log.w(TAG, "Deferred FCM token sync: ${error.javaClass.simpleName}")
                    }
                }
        }
    }

    /**
     * Fetches the current device token from [FcmTokenProvider] and registers it for the active user.
     *
     * @return [Result.success] when registered or skipped in FAKE mode; [Result.failure] otherwise.
     */
    suspend fun syncCurrentTokenForSignedInUser(): Result<Unit> {
        if (dataSourceMode == DataSourceMode.FAKE) return Result.success(Unit)
        val token = runCatching { tokenProvider.fetchToken() }
            .getOrElse { error ->
                if (error is CancellationException) throw error
                return Result.failure(error)
            }
            ?: return Result.failure(ContractError.Retryable("FCM token is not yet available"))
        return registerToken(token)
    }

    /**
     * Registers [token] for the currently signed-in account in EMULATOR/FIREBASE modes.
     *
     * @param token Raw Android FCM registration token.
     * @return [Result.success] on registration or no-op in FAKE mode; [Result.failure] on invalid input or unauthenticated session.
     */
    suspend fun registerToken(token: String): Result<Unit> {
        if (dataSourceMode == DataSourceMode.FAKE) return Result.success(Unit)
        val trimmed = token.trim()
        if (trimmed.length !in MIN_TOKEN_LENGTH..MAX_TOKEN_LENGTH) {
            return Result.failure(ContractError.Forbidden("Invalid FCM token length"))
        }
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Sign in required to register FCM token"))
        }
        val tokenId = hashTokenId(trimmed)
        return mutex.withLock {
            val previous = prefs.read()
            val nextRecord = RegisteredFcmToken(uid = session.uid, tokenId = tokenId)
            try {
                if (previous != null && (previous.uid != session.uid || previous.tokenId != tokenId)) {
                    runCatching { tokenStore.deleteToken(previous.uid, previous.tokenId) }
                }
                // Write-ahead to durable prefs BEFORE Firestore write so a timeout cancellation
                // mid-flight still leaves the new tokenId trackable for sign-out cleanup.
                prefs.write(nextRecord)
                tokenStore.saveToken(session.uid, tokenId, trimmed)
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                if (previous != null) prefs.write(previous) else prefs.clear()
                Result.failure(error)
            }
        }
    }

    /**
     * Unregisters the persisted device token from Firestore (best-effort while auth is still valid)
     * and invalidates the local FCM registration token on Google FCM servers so prior accounts
     * cannot keep receiving notifications on shared devices.
     *
     * @return [Result.success] when local revocation or remote deletion succeeded.
     */
    suspend fun unregisterCurrentToken(): Result<Unit> {
        if (dataSourceMode == DataSourceMode.FAKE) return Result.success(Unit)
        return mutex.withLock {
            val previous = prefs.read()
            val remoteResult = if (previous != null) {
                runCatching { tokenStore.deleteToken(previous.uid, previous.tokenId) }
            } else {
                Result.success(Unit)
            }
            val localRevokeResult = runCatching { tokenProvider.deleteLocalToken() }

            if (remoteResult.isSuccess || localRevokeResult.isSuccess) {
                prefs.clear()
                Result.success(Unit)
            } else {
                remoteResult
            }
        }
    }

    companion object {
        const val CLEANUP_HANDLER_NAME = "g4_push_fcm_token"
        private const val TAG = "FcmTokenManager"
        private const val MIN_TOKEN_LENGTH = 16
        private const val MAX_TOKEN_LENGTH = 512

        /**
         * Derives a safe Firestore document ID (SHA-256 hex) from a raw FCM registration token.
         *
         * @param token Raw FCM token string.
         * @return 64-character lowercase hexadecimal SHA-256 digest.
         */
        fun hashTokenId(token: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(token.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}
