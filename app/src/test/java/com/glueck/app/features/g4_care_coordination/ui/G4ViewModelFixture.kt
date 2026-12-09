package com.glueck.app.features.g4_care_coordination.ui

import androidx.lifecycle.SavedStateHandle
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeAccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeCareTasksHandoffRepository
import com.glueck.app.features.g4_care_coordination.data.FakeSharedAssetRepository
import com.glueck.app.features.g4_care_coordination.data.FakeShiftReplacementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeSupportEngagementRepository
import com.glueck.app.features.g4_care_coordination.ui.access.AccessSharingViewModel
import com.glueck.app.features.g4_care_coordination.ui.assets.SharedAssetsViewModel
import com.glueck.app.features.g4_care_coordination.ui.care.CareTasksHandoffViewModel
import com.glueck.app.features.g4_care_coordination.ui.replacement.ShiftReplacementViewModel
import com.glueck.app.features.g4_care_coordination.ui.shifts.SupportShiftsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before

@OptIn(ExperimentalCoroutinesApi::class)
abstract class G4ViewModelFixture {
    protected val dispatcher: TestDispatcher = UnconfinedTestDispatcher()
    protected var nowMillis: Long = 1_800_000_000_000L
    private val clock: () -> Long = { nowMillis + dispatcher.scheduler.currentTime }

    protected val cleanup = SessionCleanupRegistry()
    protected val auth = FakeAuthRepository(cleanup)
    protected val accessChecker = FakeAccessChecker(clock = clock, seedDefaults = true)
    protected val accessRepo = FakeAccessManagementRepository(accessChecker, clock)
    protected val careRepo = FakeCareTasksHandoffRepository(accessChecker, clock)
    protected val shiftsRepo = FakeSupportEngagementRepository(accessChecker, clock)
    protected val assetsRepo = FakeSharedAssetRepository(accessChecker, clock)
    protected val replacementRepo = FakeShiftReplacementRepository(accessChecker, clock)

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    protected suspend fun signIn(role: CareRole) {
        auth.signInDemo(role).getOrThrow()
    }

    protected fun accessViewModel(profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID) =
        AccessSharingViewModel(
            savedState = SavedStateHandle(mapOf("profileId" to profileId)),
            auth = auth,
            accessChecker = accessChecker,
            repository = accessRepo,
        )

    protected fun careViewModel(profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID) =
        CareTasksHandoffViewModel(
            savedState = SavedStateHandle(mapOf("profileId" to profileId)),
            auth = auth,
            repository = careRepo,
        )

    protected fun shiftsViewModel(engagementId: String = "eng-01") =
        SupportShiftsViewModel(
            savedState = SavedStateHandle(mapOf("engagementId" to engagementId)),
            auth = auth,
            repository = shiftsRepo,
        )

    protected fun assetsViewModel(householdId: String = "household-01") =
        SharedAssetsViewModel(
            savedState = SavedStateHandle(mapOf("householdId" to householdId)),
            auth = auth,
            repository = assetsRepo,
        )

    protected fun replacementViewModel(requestId: String = "shift-req-01") =
        ShiftReplacementViewModel(
            savedState = SavedStateHandle(mapOf("requestId" to requestId)),
            auth = auth,
            repository = replacementRepo,
        )

    protected inline fun <reified T> UiState<Any>.data(): T {
        assertTrue("Expected Success but was $this", this is UiState.Success)
        return (this as UiState.Success).data as T
    }
}
