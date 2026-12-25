package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

internal class G2Access @Inject constructor(
    private val mode: DataSourceMode,
    auth: AuthRepository,
    private val access: AccessChecker,
    private val cleanup: SessionCleanupRegistry = SessionCleanupRegistry(),
) {
    val session = auth.currentSession
    val demo = mode == DataSourceMode.FAKE

    @OptIn(ExperimentalCoroutinesApi::class)
    val updates = session.flatMapLatest { current ->
        if (current.isSignedIn) {
            access.observeAccessChanged(current.uid)
                .map { Unit }
                .onStart { emit(Unit) }
                .retryWhen { error, _ ->
                    if (error !is ContractError || !error.retryable) return@retryWhen false
                    // Re-read rights immediately and reconnect the listener while this session is active.
                    emit(Unit)
                    delay(1_000)
                    session.value === current
                }
                .catch { error ->
                    // C02 closes with a contract error when Firebase Auth ends the session.
                    if (error !is ContractError) throw error
                    emit(Unit)
                }
        }
        else flowOf(Unit)
    }

    suspend fun require(targetId: String, scope: CareScope, action: CareAction): AccessDecision {
        if (cleanup.isTransitioning) throw ContractError.Forbidden()
        val before = session.value
        if (!before.isSignedIn || before.uid.isBlank()) throw ContractError.Unauthenticated()
        if (!validDocumentId(targetId)) throw ContractError.Conflict()
        val profileRequired = scope != CareScope.HOUSEHOLD_INVENTORY
        if (profileRequired && before.activeProfileId != targetId) throw ContractError.Forbidden()
        val decision = access.checkAccess(before.uid, targetId, scope, action).getOrThrow()
        requireCurrentSession(before)
        return decision
    }

    /** Whether the caller may post to the stock of [householdId]. Only a refusal is a no; a failed check is thrown. */
    suspend fun mayWriteStock(householdId: String): Boolean = try {
        require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        require(householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE)
        true
    } catch (_: ContractError.Forbidden) {
        false
    } catch (_: ContractError.Expired) {
        false
    }

    suspend fun requireReminderAccess(profileId: String, scope: CareScope) {
        val before = session.value
        if (!before.isSignedIn || cleanup.isTransitioning) throw ContractError.Unauthenticated()
        access.checkAccess(before.uid, profileId, scope, CareAction.READ).getOrThrow()
        requireCurrentSession(before)
    }

    fun requireCurrentSession(expected: UserSession) {
        if (cleanup.isTransitioning || session.value !== expected) throw ContractError.Forbidden()
    }

    fun requireFake() {
        if (mode != DataSourceMode.FAKE) throw ContractError.NotFound()
    }
}

internal inline fun <T> g2Result(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}
