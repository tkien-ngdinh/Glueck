package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CleanupReason
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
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
 * Manages Android FCM device token registration per signed-in account and cleans up
 * stale token ownership on sign-out / account switch via [SessionCleanupRegistry].
 */
@Singleton
class FcmTokenManager internal constructor(
    private val authRepository: AuthRepository,
    private val dataSourceMode: DataSourceMode,
    private val tokenStore: FcmTokenStore,
    cleanupRegistry: SessionCleanupRegistry,
) {
    @Inject
    constructor(
        authRepository: AuthRepository,
        dataSourceMode: DataSourceMode,
        tokenStore: FirestoreFcmTokenStore,
        cleanupRegistry: SessionCleanupRegistry,
    ) : this(
        authRepository = authRepository,
        dataSourceMode = dataSourceMode,
        tokenStore = tokenStore as FcmTokenStore,
        cleanupRegistry = cleanupRegistry,
    )

    @Volatile
    private var lastRegisteredUid: String? = null

    @Volatile
    private var lastRegisteredTokenId: String? = null

    init {
        cleanupRegistry.register(CLEANUP_HANDLER_NAME) { _: CleanupReason ->
            unregisterCurrentToken()
        }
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
        return runCatching {
            val prevUid = lastRegisteredUid
            val prevTokenId = lastRegisteredTokenId
            if (prevUid != null && prevTokenId != null && prevUid != session.uid) {
                runCatching { tokenStore.deleteToken(prevUid, prevTokenId) }
            }
            tokenStore.saveToken(session.uid, tokenId, trimmed)
            lastRegisteredUid = session.uid
            lastRegisteredTokenId = tokenId
        }
    }

    /**
     * Unregisters the last saved device token from the previous account on sign-out / account switch.
     *
     * @return [Result.success] when cleaned or nothing was registered.
     */
    suspend fun unregisterCurrentToken(): Result<Unit> {
        val uid = lastRegisteredUid ?: return Result.success(Unit)
        val tokenId = lastRegisteredTokenId ?: return Result.success(Unit)
        lastRegisteredUid = null
        lastRegisteredTokenId = null
        if (dataSourceMode == DataSourceMode.FAKE) return Result.success(Unit)
        return runCatching {
            tokenStore.deleteToken(uid, tokenId)
        }
    }

    companion object {
        const val CLEANUP_HANDLER_NAME = "g4_push_fcm_token"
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
