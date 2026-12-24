package com.glueck.app.features.g1_profile_comms.di

import android.content.Context
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.ChannelAccessChecker
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.AesGcmCipher
import com.glueck.app.features.g1_profile_comms.data.EncryptedPrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.data.FileOfflinePackRepository
import com.glueck.app.features.g1_profile_comms.data.OfflinePackDownloadWorker
import com.glueck.app.features.g1_profile_comms.data.FakeCallLauncher
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g1_profile_comms.data.FirebaseProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.FirestoreProfileDocumentRepository
import com.glueck.app.features.g1_profile_comms.data.FirestoreTimelineAdapter
import com.glueck.app.features.g1_profile_comms.data.ProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.CallMedia
import com.glueck.app.features.g1_profile_comms.data.CallRemote
import com.glueck.app.features.g1_profile_comms.data.FakeIncomingCalls
import com.glueck.app.features.g1_profile_comms.data.FirebaseCallLauncher
import com.glueck.app.features.g1_profile_comms.data.FirebaseCallRemote
import com.glueck.app.features.g1_profile_comms.data.FirestoreContactDirectory
import com.glueck.app.features.g1_profile_comms.data.IncomingCallSource
import com.glueck.app.features.g1_profile_comms.data.LiveKitCallMedia
import com.glueck.app.features.g1_profile_comms.data.NoopCallMedia
import com.glueck.app.features.g1_profile_comms.data.FakeContactDirectory
import com.glueck.app.features.g1_profile_comms.data.FakeG1Simulator
import com.glueck.app.features.g1_profile_comms.data.FakeHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.data.FakeOfflinePackRepository
import com.glueck.app.features.g1_profile_comms.data.FakePrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.data.UnavailableG1Simulator
import com.glueck.app.features.g1_profile_comms.data.FirestoreHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.ContactDirectory
import com.glueck.app.features.g1_profile_comms.model.G1Simulator
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository
import com.glueck.app.features.g1_profile_comms.model.PrivateSpaceRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Provider
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Dispatcher for reading document bytes. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class G1IoDispatcher

/** Keystore-backed cipher for data that must survive the process (C16 notes, C19 packs). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class G1PersistentCipher

/**
 * Hilt DI module owned exclusively by G1 (Uyên).
 * Bind G1 contracts (C01, C11) here. C01 profile and documents (#55), C16 notes and C19 packs (#72), C11 calls (#82, #112)
 * and C18 help requests (#112) are real in EMULATOR/FIREBASE.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class G1RemoteBindingsModule {
    @Binds
    @Singleton
    abstract fun bindProfileDocumentRemote(impl: FirebaseProfileDocumentRemote): ProfileDocumentRemote

    @Binds
    @Singleton
    abstract fun bindCallRemote(impl: FirebaseCallRemote): CallRemote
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
        real: Provider<FirestoreTimelineAdapter>,
    ): TimelineAdapter = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    @Provides
    @Singleton
    fun provideCallLauncher(
        mode: DataSourceMode,
        fake: Provider<FakeCallLauncher>,
        real: Provider<FirebaseCallLauncher>,
    ): CallLauncher = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    /** FAKE has no ringing callee: S11 opens incoming calls from its demo panel instead. */
    @Provides
    @Singleton
    fun provideIncomingCallSource(
        mode: DataSourceMode,
        real: Provider<FirebaseCallLauncher>,
    ): IncomingCallSource = when (mode) {
        DataSourceMode.FAKE -> FakeIncomingCalls
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    @Provides
    @Singleton
    fun provideCallMedia(
        mode: DataSourceMode,
        real: Provider<LiveKitCallMedia>,
    ): CallMedia = when (mode) {
        DataSourceMode.FAKE -> NoopCallMedia
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    @Provides
    @G1IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun provideContactDirectory(
        mode: DataSourceMode,
        fake: Provider<FakeContactDirectory>,
        real: Provider<FirestoreContactDirectory>,
    ): ContactDirectory = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    /** Created on first use only, so FAKE mode never touches Android Keystore. */
    @Provides
    @Singleton
    @G1PersistentCipher
    fun providePersistentCipher(): AesGcmCipher = AesGcmCipher.keystoreBacked("glueck_g1_local_v1")

    @Provides
    @Singleton
    fun providePrivateSpaceRepository(
        mode: DataSourceMode,
        fake: Provider<FakePrivateSpaceRepository>,
        auth: Provider<AuthRepository>,
        cleanup: Provider<SessionCleanupRegistry>,
        @G1PersistentCipher cipher: Provider<AesGcmCipher>,
        @ApplicationContext context: Context,
    ): PrivateSpaceRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> EncryptedPrivateSpaceRepository(
            auth.get(), cleanup.get(), cipher.get(), File(context.noBackupFilesDir, "g1/c16"),
        )
    }

    @Provides
    @Singleton
    fun provideHelpRequestRepository(
        mode: DataSourceMode,
        fake: Provider<FakeHelpRequestRepository>,
        real: Provider<FirestoreHelpRequestRepository>,
    ): HelpRequestRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    @Provides
    @Singleton
    fun provideOfflinePackRepository(
        mode: DataSourceMode,
        fake: Provider<FakeOfflinePackRepository>,
        auth: Provider<AuthRepository>,
        access: Provider<AccessChecker>,
        documents: Provider<DocumentRepository>,
        cleanup: Provider<SessionCleanupRegistry>,
        @G1PersistentCipher cipher: Provider<AesGcmCipher>,
        @G1IoDispatcher io: CoroutineDispatcher,
        @ApplicationContext context: Context,
    ): OfflinePackRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> FileOfflinePackRepository(
            auth.get(), access.get(), documents.get(), cipher.get(), cleanup.get(),
            File(context.noBackupFilesDir, "g1/c19"), io,
            scheduleResume = { OfflinePackDownloadWorker.enqueue(context, it) },
        )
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
