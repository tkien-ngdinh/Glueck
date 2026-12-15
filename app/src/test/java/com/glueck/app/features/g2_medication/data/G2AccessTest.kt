package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class G2AccessTest {
    @Test
    fun closingC02ListenerOnSignOutInvalidatesG2WithoutCrashingCollectors() = runTest {
        val registry = SessionCleanupRegistry()
        val auth = FakeAuthRepository(registry)
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val checker = object : AccessChecker by FakeAccessChecker() {
            override fun observeAccessChanged(actorId: String) = flow<AccessChangedEvent> {
                throw ContractError.Unauthenticated()
            }
        }
        val access = G2Access(DataSourceMode.EMULATOR, auth, checker, registry)

        assertEquals(listOf(Unit, Unit), access.updates.take(2).toList())
    }
}
