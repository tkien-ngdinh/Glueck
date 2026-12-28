package com.glueck.app.features.g4_care_coordination.di

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.PushEventRouter
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.AccessGrantRemoteSource
import com.glueck.app.features.g4_care_coordination.data.AccessManagementStore
import com.glueck.app.features.g4_care_coordination.data.FirebaseAccessManagementStore
import com.glueck.app.features.g4_care_coordination.data.AuthenticatedSessionProvider
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import com.glueck.app.features.g4_care_coordination.data.C10ClosureBackendClient
import com.glueck.app.features.g4_care_coordination.data.RenderC10ClosureBackendClient
import com.glueck.app.features.g4_care_coordination.data.C22DeviceRevokeClient
import com.glueck.app.features.g4_care_coordination.data.RenderC22DeviceRevokeClient
import com.glueck.app.features.g4_care_coordination.data.FirebaseBackendIdTokenProvider
import com.glueck.app.features.g4_care_coordination.data.UrlConnectionBackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.FakePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.FirebasePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.AndroidFcmTokenProvider
import com.glueck.app.features.g4_care_coordination.data.FcmTokenProvider
import com.glueck.app.features.g4_care_coordination.data.FcmTokenRegistrationPrefs
import com.glueck.app.features.g4_care_coordination.data.FcmTokenStore
import com.glueck.app.features.g4_care_coordination.data.FirestoreFcmTokenStore
import com.glueck.app.features.g4_care_coordination.data.SharedPrefsFcmTokenRegistrationPrefs
import com.glueck.app.features.g4_care_coordination.data.FirebaseAccessGrantRemoteSource
import com.glueck.app.features.g4_care_coordination.data.FirebaseAuthenticatedSessionProvider
import com.glueck.app.features.g4_care_coordination.data.FirestoreAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FirestoreServerTimeProvider
import com.glueck.app.features.g4_care_coordination.data.G4CareRepository
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
import com.glueck.app.features.g4_care_coordination.data.FakeG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FirestoreG4AccessManagementRepository
import com.glueck.app.features.g4_care_coordination.data.FirestoreG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.G4AccessManagementRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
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
    abstract fun bindAccessManagementStore(
        impl: FirebaseAccessManagementStore,
    ): AccessManagementStore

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
    abstract fun bindFcmTokenStore(impl: FirestoreFcmTokenStore): FcmTokenStore

    @Binds
    @Singleton
    abstract fun bindFcmTokenProvider(impl: AndroidFcmTokenProvider): FcmTokenProvider

    @Binds
    @Singleton
    abstract fun bindBackendIdTokenProvider(
        impl: FirebaseBackendIdTokenProvider,
    ): BackendIdTokenProvider

    @Binds
    @Singleton
    abstract fun bindBackendHttpTransport(
        impl: UrlConnectionBackendHttpTransport,
    ): BackendHttpTransport

    @Binds
    @Singleton
    abstract fun bindC22DeviceRevokeClient(
        impl: RenderC22DeviceRevokeClient,
    ): C22DeviceRevokeClient

    @Binds
    @Singleton
    abstract fun bindC10ClosureBackendClient(
        impl: RenderC10ClosureBackendClient,
    ): C10ClosureBackendClient

    @Binds
    @Singleton
    abstract fun bindFcmTokenRegistrationPrefs(
        impl: SharedPrefsFcmTokenRegistrationPrefs,
    ): FcmTokenRegistrationPrefs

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
         * Provides [PushEventRouter] lazily according to [mode]:
         * [FakePushEventRouter] in FAKE mode and [FirebasePushEventRouter] in EMULATOR/FIREBASE modes (#81).
         */
        @Provides
        @Singleton
        fun providePushEventRouter(
            mode: DataSourceMode,
            fake: Provider<FakePushEventRouter>,
            firebase: Provider<FirebasePushEventRouter>,
        ): PushEventRouter = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> firebase.get()
        }

        /**
         * Provides [G4AccessManagementRepository] lazily according to [mode].
         */
        @Provides
        @Singleton
        fun provideG4AccessManagementRepository(
            mode: DataSourceMode,
            fake: Provider<FakeG4AccessManagementRepository>,
            firestore: Provider<FirestoreG4AccessManagementRepository>,
        ): G4AccessManagementRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> firestore.get()
        }

        /**
         * Provides [G4CareRepository] lazily according to [mode] so S09 persists to Firestore in real modes.
         */
        @Provides
        @Singleton
        fun provideG4CareRepository(
            mode: DataSourceMode,
            fake: Provider<FakeG4CareRepository>,
            firestore: Provider<FirestoreG4CareRepository>,
        ): G4CareRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> firestore.get()
        }
    }
}
