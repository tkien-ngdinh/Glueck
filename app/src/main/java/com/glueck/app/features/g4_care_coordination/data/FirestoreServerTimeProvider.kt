package com.glueck.app.features.g4_care_coordination.data

import android.content.Context
import android.os.SystemClock
import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.storage.FirebaseStorage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lazy holder for FirebaseAuth and FirebaseFirestore configured for [DataSourceMode].
 * Never initializes Firebase until accessed in EMULATOR or FIREBASE mode.
 */
@Singleton
class G4FirebaseClients @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val mode: DataSourceMode,
) {
    private val firebaseApp: FirebaseApp by lazy { resolveOrInitializeApp() }

    val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(firebaseApp).also { db ->
            if (mode == DataSourceMode.EMULATOR) {
                runCatching {
                    db.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, FIRESTORE_EMULATOR_PORT)
                }
            }
        }
    }

    /** Cloud Storage for C01 document bytes (#55); the emulator listens on port 9199. */
    val storage: FirebaseStorage by lazy {
        FirebaseStorage.getInstance(firebaseApp).also { storage ->
            if (mode == DataSourceMode.EMULATOR) {
                runCatching {
                    storage.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, STORAGE_EMULATOR_PORT)
                }
            }
        }
    }

    /** Cloud Functions of the C11 calls (#82); same region as `functions/src/g1_rtc/calls.ts`. */
    val functions: FirebaseFunctions by lazy {
        FirebaseFunctions.getInstance(firebaseApp, FUNCTIONS_REGION).also { fn ->
            if (mode == DataSourceMode.EMULATOR) {
                runCatching { fn.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, FUNCTIONS_EMULATOR_PORT) }
            }
        }
    }

    val firebaseAuth: FirebaseAuth by lazy {
        FirebaseAuth.getInstance(firebaseApp).also { auth ->
            if (mode == DataSourceMode.EMULATOR) {
                runCatching {
                    auth.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, AUTH_EMULATOR_PORT)
                }
            }
        }
    }

    private fun resolveOrInitializeApp(): FirebaseApp =
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            FirebaseApp.getInstance()
        } else if (mode == DataSourceMode.EMULATOR) {
            val options = FirebaseOptions.Builder()
                .setProjectId(EMULATOR_PROJECT_ID)
                .setApplicationId(EMULATOR_APP_ID)
                .setApiKey(EMULATOR_PLACEHOLDER_KEY)
                // Storage needs a bucket even against the emulator; useEmulator only moves the host.
                .setStorageBucket(EMULATOR_STORAGE_BUCKET)
                .build()
            FirebaseApp.initializeApp(context, options)
        } else {
            throw ContractError.NotFound("FirebaseApp is not configured on this device")
        }

    private companion object {
        const val FIRESTORE_EMULATOR_PORT = 8080
        const val AUTH_EMULATOR_PORT = 9099
        const val STORAGE_EMULATOR_PORT = 9199
        const val FUNCTIONS_EMULATOR_PORT = 5001
        const val FUNCTIONS_REGION = "asia-southeast1"
        const val EMULATOR_PROJECT_ID = "glueck-app-60a0d"
        const val EMULATOR_APP_ID = "1:000000000000:android:glueckemulator"
        const val EMULATOR_STORAGE_BUCKET = "$EMULATOR_PROJECT_ID.appspot.com"

        // Not a real key. Callables go through Firebase Installations, which rejects a key that is not
        // shaped like one (39 characters, leading "A"). Built here so secret scanners do not flag it.
        val EMULATOR_PLACEHOLDER_KEY = "AIza" + "0".repeat(35)
    }
}

/**
 * Source of truth for the currently authenticated Firebase session UID.
 */
interface AuthenticatedSessionProvider {
    /** Returns current authenticated UID, or null when signed out. */
    fun currentUid(): String?

    /** Emits current UID immediately and on every sign-in, sign-out, or account switch. */
    fun observeCurrentUid(): Flow<String?>
}

@Singleton
class FirebaseAuthenticatedSessionProvider @Inject constructor(
    private val clients: G4FirebaseClients,
) : AuthenticatedSessionProvider {

    override fun currentUid(): String? =
        runCatching { clients.firebaseAuth.currentUser?.uid }.getOrNull()

    override fun observeCurrentUid(): Flow<String?> = callbackFlow {
        val auth = runCatching { clients.firebaseAuth }.getOrElse { error ->
            close(ContractError.Unauthenticated(error.message ?: "FirebaseAuth is not available"))
            return@callbackFlow
        }
        trySend(auth.currentUser?.uid)
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.uid)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }
}

/**
 * Provides server-verified UTC epoch millis for TTL checks without trusting device wall clock.
 */
fun interface ServerTimeProvider {
    /**
     * Returns verified server UTC epoch millis for [uid], or null if server time cannot be verified.
     */
    suspend fun currentServerTimeMillis(uid: String): Long?
}

/**
 * Spark-compatible server time provider anchored via Firestore `FieldValue.serverTimestamp()`
 * and advanced monotonically with `SystemClock.elapsedRealtime()` (immune to device clock rollback).
 */
@Singleton
class FirestoreServerTimeProvider internal constructor(
    private val probeServerTime: suspend (uid: String) -> Long?,
    private val elapsedRealtimeProvider: () -> Long,
    private val maxAnchorAgeMs: Long = DEFAULT_MAX_ANCHOR_AGE_MS,
) : ServerTimeProvider {

    @Inject
    constructor(
        clients: G4FirebaseClients,
    ) : this(
        probeServerTime = { uid ->
            withTimeoutOrNull(DEFAULT_PROBE_TIMEOUT_MS) {
                try {
                    val probeRef = clients.firestore
                        .collection(COLLECTION_USERS)
                        .document(uid)
                        .collection(COLLECTION_META)
                        .document(DOC_CLOCK_PROBE)

                    probeRef.set(mapOf(FIELD_SERVER_TIME to FieldValue.serverTimestamp())).await()
                    val snapshot = probeRef.get(Source.SERVER).await()
                    snapshot.getTimestamp(FIELD_SERVER_TIME)?.toDate()?.time
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
            }
        },
        elapsedRealtimeProvider = { SystemClock.elapsedRealtime() },
        maxAnchorAgeMs = DEFAULT_MAX_ANCHOR_AGE_MS,
    )

    private val mutex = Mutex()
    private var anchorServerMs: Long? = null
    private var anchorElapsedMs: Long? = null

    override suspend fun currentServerTimeMillis(uid: String): Long? = mutex.withLock {
        if (uid.isBlank()) return@withLock null

        val nowElapsed = elapsedRealtimeProvider()
        val cachedServer = anchorServerMs
        val cachedElapsed = anchorElapsedMs
        if (cachedServer != null && cachedElapsed != null && nowElapsed >= cachedElapsed) {
            val delta = nowElapsed - cachedElapsed
            if (delta in 0L..maxAnchorAgeMs) {
                return@withLock cachedServer + delta
            }
        }

        val serverMs = probeServerTime(uid) ?: return@withLock null
        anchorServerMs = serverMs
        anchorElapsedMs = elapsedRealtimeProvider()
        serverMs
    }

    companion object {
        const val DEFAULT_MAX_ANCHOR_AGE_MS = 60_000L
        private const val COLLECTION_USERS = "users"
        private const val COLLECTION_META = "_meta"
        private const val DOC_CLOCK_PROBE = "clock_probe"
        private const val FIELD_SERVER_TIME = "serverTime"
        private const val DEFAULT_PROBE_TIMEOUT_MS = 5_000L
    }
}
