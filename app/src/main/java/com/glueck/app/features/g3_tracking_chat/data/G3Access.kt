package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.ui.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart

internal data class G3Target(val accountId: String, val profileId: String)

internal class G3Access @Inject constructor(
    private val auth: AuthRepository,
    private val checker: AccessChecker,
    private val cleanup: SessionCleanupRegistry,
) {
    fun currentTarget(profileId: String): G3Target {
        val session = auth.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank() || cleanup.isTransitioning) {
            throw ContractError.Unauthenticated()
        }
        if (profileId.isBlank()) throw ContractError.Conflict(message = "Blank profile ID")
        if ('/' in profileId || session.activeProfileId != profileId) {
            throw ContractError.Forbidden()
        }
        return G3Target(session.uid, profileId)
    }

    fun assertCurrent(target: G3Target) {
        if (currentTarget(target.profileId) != target) throw ContractError.Unauthenticated()
    }

    suspend fun require(target: G3Target, scope: CareScope, action: CareAction): AccessDecision {
        assertCurrent(target)
        val decision = checker.checkAccess(target.accountId, target.profileId, scope, action).getOrThrow()
        assertCurrent(target)
        return decision
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T : Any> observe(
        target: G3Target,
        scope: CareScope,
        onReadDenied: suspend () -> Unit = {},
        records: () -> Flow<UiState<T>>,
    ): Flow<UiState<T>> = auth.currentSession.flatMapLatest { session ->
        if (!session.isSignedIn || session.uid != target.accountId || session.activeProfileId != target.profileId) {
            return@flatMapLatest flowOf(UiState.Empty)
        }
        checker.observeAccessChanged(target.accountId)
            .filter { it.profileId == target.profileId }
            .let { events ->
                flow {
                    emit(Unit)
                    events.collect { emit(Unit) }
                }
            }
            .flatMapLatest {
                flow {
                    require(target, scope, CareAction.READ)
                    records().collect { value ->
                        assertCurrent(target)
                        emit(value)
                    }
                }.onStart { emit(UiState.Loading) }
                    .reportReadErrors(onReadDenied)
            }.reportReadErrors(onReadDenied)
    }

    private fun <T : Any> Flow<UiState<T>>.reportReadErrors(onReadDenied: suspend () -> Unit): Flow<UiState<T>> =
        catch { error ->
            if (error is ContractError.Forbidden || error is ContractError.Expired ||
                (error is FirebaseFirestoreException && error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
            ) {
                onReadDenied()
            }
            emit(UiState.Error(g3LiveError(error)))
        }
}

internal fun Query.serverSnapshots(): Flow<QuerySnapshot?> = callbackFlow {
    val registration = addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
        when {
            error != null -> close(error)
            snapshot != null && snapshot.metadata.isFromCache -> trySend(null)
            snapshot != null && !snapshot.metadata.hasPendingWrites() -> trySend(snapshot)
        }
    }
    awaitClose { registration.remove() }
}

internal suspend fun <T> g3Result(operation: suspend () -> T): Result<T> =
    try {
        Result.success(operation())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val failure = if (e is FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> ContractError.Forbidden()
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> ContractError.Unauthenticated()
                FirebaseFirestoreException.Code.UNAVAILABLE -> ContractError.Network()
                else -> e
            }
        } else e
        Result.failure(failure)
    }

internal fun g3LiveError(error: Throwable): Int {
    if (error is CancellationException) throw error
    if (error is FirebaseFirestoreException && error.code in setOf(
            FirebaseFirestoreException.Code.PERMISSION_DENIED, FirebaseFirestoreException.Code.UNAUTHENTICATED,
        )
    ) return com.glueck.app.R.string.g3_permission
    return com.glueck.app.features.g3_tracking_chat.viewmodel.g3ErrorMessage(error)
}
