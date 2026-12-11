package com.glueck.app.features.g4_care_coordination.di

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventRouter
import com.glueck.app.core.contracts.PushRouteResult
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.G4CareRepository
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Hilt DI bindings for package G4 (Care Coordination, Access Control & Push Routing).
 *
 * Week 1 binds [AccessChecker] to [FakeAccessChecker] and provides [PushEventRouter]
 * fail-closed by [DataSourceMode] so G1–G5 can develop in parallel without leaking fake data.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class G4DiModule {

    /**
     * Binds [AccessChecker] to [FakeAccessChecker] as a singleton across the application.
     *
     * @param impl Fake in-memory implementation of [AccessChecker].
     * @return Bound [AccessChecker] interface.
     */
    @Binds
    @Singleton
    abstract fun bindAccessChecker(impl: FakeAccessChecker): AccessChecker

    /**
     * Binds [G4CareRepository] to [FakeG4CareRepository] for Week-1 FAKE screens S09/S10/S22/S23.
     *
     * @param impl In-memory fake repository implementation.
     * @return Bound [G4CareRepository] interface.
     */
    @Binds
    @Singleton
    abstract fun bindG4CareRepository(impl: FakeG4CareRepository): G4CareRepository

    companion object {
        /**
         * Provides [PushEventRouter] according to [mode]; fails closed in non-FAKE modes
         * until real FCM integration lands in Week 2 (GĐ2a).
         *
         * @param mode Application-wide [DataSourceMode].
         * @param fake Lazy provider for [FakePushEventRouter] so it is not created in real modes.
         * @return Bound [PushEventRouter] implementation.
         */
        @Provides
        @Singleton
        fun providePushEventRouter(
            mode: DataSourceMode,
            fake: Provider<FakePushEventRouter>,
        ): PushEventRouter = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailablePushEventRouter
        }
    }
}

private object UnavailablePushEventRouter : PushEventRouter {
    override val routedEvents: Flow<PushRouteResult> = emptyFlow()

    override suspend fun parseAndValidateRawData(
        rawData: Map<String, String>,
    ): Result<PushEventPayload> = unavailable()

    override suspend fun routeEvent(
        payload: PushEventPayload,
        serverNowEpochMillis: Long?,
    ): Result<PushRouteResult> = unavailable()

    override suspend fun routeRawData(
        rawData: Map<String, String>,
        serverNowEpochMillis: Long?,
    ): Result<PushRouteResult> = unavailable()

    private fun <T> unavailable(): Result<T> =
        Result.failure(ContractError.NotFound("T02b PushEventRouter is not configured for this data mode"))
}