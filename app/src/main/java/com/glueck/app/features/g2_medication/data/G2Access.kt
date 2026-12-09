package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

internal class G2Access @Inject constructor(
    private val mode: DataSourceMode,
    auth: AuthRepository,
    private val access: AccessChecker,
) {
    val session = auth.currentSession

    @OptIn(ExperimentalCoroutinesApi::class)
    val updates = session.flatMapLatest { current ->
        if (current.isSignedIn) access.observeAccessChanged(current.uid).map { Unit }.onStart { emit(Unit) }
        else flowOf(Unit)
    }

    suspend fun require(targetId: String, scope: CareScope, action: CareAction) {
        requireFake()
        val before = session.value
        if (!before.isSignedIn || before.uid.isBlank()) throw ContractError.Unauthenticated()
        val profileRequired = scope != CareScope.HOUSEHOLD_INVENTORY
        if (profileRequired && before.activeProfileId != targetId) throw ContractError.Forbidden()
        access.checkAccess(before.uid, targetId, scope, action).getOrThrow()
        requireSameSession(before.uid, targetId.takeIf { profileRequired })
    }

    fun requireSameSession(uid: String, profileId: String?) {
        val current = session.value
        if (!current.isSignedIn || current.uid != uid ||
            (profileId != null && current.activeProfileId != profileId)
        ) throw ContractError.Forbidden()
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
