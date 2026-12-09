package com.glueck.app.features.g4_care_coordination.di

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventRouter
import com.glueck.app.core.contracts.PushRouteResult
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeAccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeCareTasksHandoffRepository
import com.glueck.app.features.g4_care_coordination.data.FakePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.FakeSharedAssetRepository
import com.glueck.app.features.g4_care_coordination.data.FakeShiftReplacementRepository
import com.glueck.app.features.g4_care_coordination.data.FakeSupportEngagementRepository
import com.glueck.app.features.g4_care_coordination.data.UnavailableAccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.UnavailableCareTasksHandoffRepository
import com.glueck.app.features.g4_care_coordination.data.UnavailableSharedAssetRepository
import com.glueck.app.features.g4_care_coordination.data.UnavailableShiftReplacementRepository
import com.glueck.app.features.g4_care_coordination.data.UnavailableSupportEngagementRepository
import com.glueck.app.features.g4_care_coordination.model.AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.model.CareTasksHandoffRepository
import com.glueck.app.features.g4_care_coordination.model.SharedAssetRepository
import com.glueck.app.features.g4_care_coordination.model.ShiftReplacementRepository
import com.glueck.app.features.g4_care_coordination.model.SupportEngagementRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Hilt DI bindings for package G4 (Care Coordination, Access Control & Push Routing).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class G4DiModule {

    @Binds
    @Singleton
    abstract fun bindAccessChecker(impl: FakeAccessChecker): AccessChecker

    companion object {
        @Provides
        @Singleton
        fun providePushEventRouter(
            mode: DataSourceMode,
            fake: Provider<FakePushEventRouter>,
        ): PushEventRouter = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailablePushEventRouter
        }

        @Provides
        @Singleton
        fun provideAccessManagementRepository(
            mode: DataSourceMode,
            fake: Provider<FakeAccessManagementRepository>,
        ): AccessManagementRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableAccessManagementRepository
        }

        @Provides
        @Singleton
        fun provideCareTasksHandoffRepository(
            mode: DataSourceMode,
            fake: Provider<FakeCareTasksHandoffRepository>,
        ): CareTasksHandoffRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableCareTasksHandoffRepository
        }

        @Provides
        @Singleton
        fun provideSupportEngagementRepository(
            mode: DataSourceMode,
            fake: Provider<FakeSupportEngagementRepository>,
        ): SupportEngagementRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableSupportEngagementRepository
        }

        @Provides
        @Singleton
        fun provideSharedAssetRepository(
            mode: DataSourceMode,
            fake: Provider<FakeSharedAssetRepository>,
        ): SharedAssetRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableSharedAssetRepository
        }

        @Provides
        @Singleton
        fun provideShiftReplacementRepository(
            mode: DataSourceMode,
            fake: Provider<FakeShiftReplacementRepository>,
        ): ShiftReplacementRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableShiftReplacementRepository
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
