package com.glueck.app.features.g4_care_coordination.di

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventRouter
import com.glueck.app.core.contracts.PushRouteResult
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.AccessGrantRemoteSource
import com.glueck.app.features.g4_care_coordination.data.AuthenticatedSessionProvider
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.FakePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.FirebaseAccessGrantRemoteSource
import com.glueck.app.features.g4_care_coordination.data.FirebaseAuthenticatedSessionProvider
import com.glueck.app.features.g4_care_coordination.data.FirestoreAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FirestoreServerTimeProvider
import com.glueck.app.features.g4_care_coordination.data.G4CareRepository
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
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
 * Selects [AccessChecker] by [DataSourceMode]:
 * - [DataSourceMode.FAKE] -> [FakeAccessChecker]
 * - [DataSourceMode.EMULATOR] / [DataSourceMode.FIREBASE] -> [FirestoreAccessChecker]
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class G4DiModule {

    @Binds
    @Singleton
    abstract fun bindAccessGrantRemoteSource(
        impl: FirebaseAccessGrantRemoteSource,
    ): AccessGrantRemoteSource

    @Binds
    @Singleton
    abstract fun bindAuthenticatedSessionProvider(
        impl: FirebaseAuthenticatedSessionProvider,
    ): AuthenticatedSessionProvider

    @Binds
    @Singleton
    abstract fun bindServerTimeProvider(
        impl: FirestoreServerTimeProvider,
    ): ServerTimeProvider

    @Binds
    @Singleton
    abstract fun bindG4CareRepository(impl: FakeG4CareRepository): G4CareRepository

    companion object {
        // Shared SDK export: reuse G4's mode-configured app, never initialize a second G2 client.
        @Provides
        @Singleton
        fun provideFirestore(clients: com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients):
            com.google.firebase.firestore.FirebaseFirestore = clients.firestore

        /**
         * Provides [AccessChecker] lazily according to [mode] so Firebase is never touched in FAKE mode.
         */
        @Provides
        @Singleton
        fun provideAccessChecker(
            mode: DataSourceMode,
            fake: Provider<FakeAccessChecker>,
            firestore: Provider<FirestoreAccessChecker>,
        ): AccessChecker = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> firestore.get()
        }

        /**
         * Provides [PushEventRouter] according to [mode]; fails closed in non-FAKE modes
         * until FCM Functions integration lands in #81.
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
