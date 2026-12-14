package com.glueck.app.features.g1_profile_comms.di

import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.ChannelAccessChecker
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FakeCallLauncher
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g1_profile_comms.data.FirebaseProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.FirestoreProfileDocumentRepository
import com.glueck.app.features.g1_profile_comms.data.ProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.UnavailableCallLauncher
import com.glueck.app.features.g1_profile_comms.data.UnavailableProfileDocumentSource
import com.glueck.app.features.g1_profile_comms.data.FakeContactDirectory
import com.glueck.app.features.g1_profile_comms.data.FakeG1Simulator
import com.glueck.app.features.g1_profile_comms.data.FakeHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.data.FakeOfflinePackRepository
import com.glueck.app.features.g1_profile_comms.data.FakePrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.data.UnavailableContactDirectory
import com.glueck.app.features.g1_profile_comms.data.UnavailableG1Simulator
import com.glueck.app.features.g1_profile_comms.data.UnavailableHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.data.UnavailableOfflinePackRepository
import com.glueck.app.features.g1_profile_comms.data.UnavailablePrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.model.ContactDirectory
import com.glueck.app.features.g1_profile_comms.model.G1Simulator
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository
import com.glueck.app.features.g1_profile_comms.model.PrivateSpaceRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Dispatcher for reading document bytes. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class G1IoDispatcher

/**
 * Hilt DI module owned exclusively by G1 (Uyên).
 * Bind G1 contracts (C01, C11) here. C01 profile and documents are real in EMULATOR/FIREBASE (#55);
 * the timeline stays unavailable there.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class G1RemoteBindingsModule {
    @Binds
    @Singleton
    abstract fun bindProfileDocumentRemote(impl: FirebaseProfileDocumentRemote): ProfileDocumentRemote
}

@Module
@InstallIn(SingletonComponent::class)
object G1DiModule {
    /** Temporary: G3 takes over this binding with the real C25 membership. Real modes deny everyone. */
    @Provides
    @Singleton
    fun provideChannelAccessChecker(
        mode: DataSourceMode,
        fake: Provider<FakeChannelAccessChecker>,
    ): ChannelAccessChecker = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> ChannelAccessChecker { _, _, _, _ -> false }
    }

    @Provides
    @Singleton
    fun provideProfileRepository(
        mode: DataSourceMode,
        fake: Provider<FakeProfileDocumentStore>,
        real: Provider<FirestoreProfileDocumentRepository>,
    ): ProfileRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    @Provides
    @Singleton
    fun provideDocumentRepository(
        mode: DataSourceMode,
        fake: Provider<FakeProfileDocumentStore>,
        real: Provider<FirestoreProfileDocumentRepository>,
    ): DocumentRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    @Provides
    @Singleton
    fun provideTimelineAdapter(
        mode: DataSourceMode,
        fake: Provider<FakeProfileDocumentStore>,
    ): TimelineAdapter = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableProfileDocumentSource
    }

    @Provides
    @Singleton
    fun provideCallLauncher(
        mode: DataSourceMode,
        fake: Provider<FakeCallLauncher>,
    ): CallLauncher = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableCallLauncher
    }

    @Provides
    @G1IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun provideContactDirectory(
        mode: DataSourceMode,
        fake: Provider<FakeContactDirectory>,
    ): ContactDirectory = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableContactDirectory
    }

    @Provides
    @Singleton
    fun providePrivateSpaceRepository(
        mode: DataSourceMode,
        fake: Provider<FakePrivateSpaceRepository>,
    ): PrivateSpaceRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailablePrivateSpaceRepository
    }

    @Provides
    @Singleton
    fun provideHelpRequestRepository(
        mode: DataSourceMode,
        fake: Provider<FakeHelpRequestRepository>,
    ): HelpRequestRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableHelpRequestRepository
    }

    @Provides
    @Singleton
    fun provideOfflinePackRepository(
        mode: DataSourceMode,
        fake: Provider<FakeOfflinePackRepository>,
    ): OfflinePackRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableOfflinePackRepository
    }

    @Provides
    @Singleton
    fun provideG1Simulator(
        mode: DataSourceMode,
        fake: Provider<FakeG1Simulator>,
    ): G1Simulator = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableG1Simulator
    }
}
