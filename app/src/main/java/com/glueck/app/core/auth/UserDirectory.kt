package com.glueck.app.core.auth

import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.firestore.FieldValue
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * T01: the name an account shows to other signed-in accounts, in `user_directory/{uid}`.
 * Only the name and its update time are stored: never the full email or health data.
 */
interface UserDirectory {
    suspend fun publish(uid: String, displayName: String)

    /** Null when the account has no entry or it cannot be read right now. */
    suspend fun displayName(uid: String): String?
}

/** FAKE mode: demo accounts are named by role, so there is nothing to look up. */
object NoUserDirectory : UserDirectory {
    override suspend fun publish(uid: String, displayName: String) = Unit
    override suspend fun displayName(uid: String): String? = null
}

@Singleton
class FirestoreUserDirectory @Inject constructor(
    private val clients: G4FirebaseClients,
) : UserDirectory {
    private val found = ConcurrentHashMap<String, String>()

    override suspend fun publish(uid: String, displayName: String) {
        val name = displayName.trim().take(MAX_NAME)
        if (name.isEmpty() || name == uid) return
        bestEffort {
            entry(uid).set(mapOf("displayName" to name, "updatedAt" to FieldValue.serverTimestamp())).await()
        }
    }

    override suspend fun displayName(uid: String): String? {
        found[uid]?.let { return it }
        if (uid.isBlank()) return null
        val name = bestEffort { entry(uid).get().await().getString("displayName")?.takeIf { it.isNotBlank() } }
        return name?.also { found[uid] = it }
    }

    private fun entry(uid: String) = clients.firestore.collection("user_directory").document(uid)

    /** A name is never worth blocking or failing a screen for. */
    private suspend fun <T> bestEffort(action: suspend () -> T): T? = try {
        withTimeoutOrNull(TIMEOUT_MS) { action() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val MAX_NAME = 80
        const val TIMEOUT_MS = 2_000L
    }
}
