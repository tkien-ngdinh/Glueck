package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.UserDirectory
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.model.Contact
import com.glueck.app.features.g1_profile_comms.model.ContactDirectory
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

/**
 * Who the signed-in account may call, for S11. Candidates come from the account's own C02
 * `call_policies`; each one is confirmed with [AccessChecker.canCall] so revoked or expired
 * policies never show up.
 */
@Singleton
class FirestoreContactDirectory @Inject constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
    private val clients: G4FirebaseClients,
    private val directory: UserDirectory,
) : ContactDirectory {

    override suspend fun callableContacts(): Result<List<Contact>> {
        val session = auth.currentSession.value
        if (!session.isSignedIn) return Result.failure(ContractError.Unauthenticated())
        val callees = try {
            clients.firestore.collection("call_policies")
                .whereEqualTo("callerAccountId", session.uid)
                .get(Source.SERVER)
                .await()
                .documents
                .mapNotNull { it.getString("calleeAccountId") }
                .distinct()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            return Result.failure(
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    ContractError.Forbidden()
                } else {
                    ContractError.Network(e.message ?: "Contacts unavailable")
                },
            )
        } catch (e: Exception) {
            return Result.failure(ContractError.Network(e.message ?: "Contacts unavailable"))
        }
        val allowed = callees.mapNotNull { callee ->
            val decision = access.canCall(session.uid, callee).getOrNull() ?: return@mapNotNull null
            Contact(callee, null, decision.allowedAudio, decision.allowedVideo)
        }
        val contacts = coroutineScope {
            allowed.map { async { it.copy(displayName = directory.displayName(it.accountId)) } }.awaitAll()
        }
        return Result.success(contacts)
    }
}
