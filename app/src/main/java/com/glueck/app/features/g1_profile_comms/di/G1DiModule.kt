package com.glueck.app.features.g1_profile_comms.di

import android.content.Context
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AiDataCleanupRegistry
import com.glueck.app.core.contracts.PrivacyConsentProvider
import com.glueck.app.core.contracts.CallLauncher
import com.glueck.app.core.contracts.CurrentLocationProvider
import com.glueck.app.core.location.FusedCurrentLocationProvider
import com.glueck.app.features.g1_profile_comms.data.AndroidHelpDeviceId
import com.glueck.app.features.g1_profile_comms.data.HelpDeviceId
import com.glueck.app.features.g1_profile_comms.data.PendingTimelineStore
import com.glueck.app.features.g1_profile_comms.data.PrefsPendingTimelineStore
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.AesGcmCipher
import com.glueck.app.features.g1_profile_comms.data.AndroidIncomingCallNotice
import com.glueck.app.features.g1_profile_comms.data.AndroidProfileSnapshotLabelSource
import com.glueck.app.features.g1_profile_comms.data.CallHistorySource
import com.glueck.app.features.g1_profile_comms.data.IncomingCallNotice
import com.glueck.app.features.g1_profile_comms.data.ProfileSnapshotLabelSource
import com.glueck.app.features.g1_profile_comms.data.C24HelpLocationSharer
import com.glueck.app.features.g1_profile_comms.data.HelpLocationSharer
import com.glueck.app.features.g1_profile_comms.data.EncryptedPrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.data.FileOfflinePackRepository
import com.glueck.app.features.g1_profile_comms.data.OfflinePackDownloadWorker
import com.glueck.app.features.g1_profile_comms.data.FakeCallLauncher
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g1_profile_comms.data.FirebaseProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.FirestoreProfileDocumentRepository
import com.glueck.app.features.g1_profile_comms.data.FirestoreTimelineAdapter
import com.glueck.app.features.g1_profile_comms.data.ProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.RenderSupabaseDocumentRemote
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

/** Dispatcher for reading document bytes. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class G1IoDispatcher

/** Work that must finish although its screen closed (C18 sending). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class G1ApplicationScope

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
    abstract fun bindCallRemote(impl: FirebaseCallRemote): CallRemote

    @Binds
    abstract fun bindIncomingCallNotice(impl: AndroidIncomingCallNotice): IncomingCallNotice

    @Binds
    abstract fun bindProfileSnapshotLabels(impl: AndroidProfileSnapshotLabelSource): ProfileSnapshotLabelSource

    @Binds
    abstract fun bindHelpLocationSharer(impl: C24HelpLocationSharer): HelpLocationSharer

    @Binds
    @Singleton
    abstract fun bindPendingTimeline(impl: PrefsPendingTimelineStore): PendingTimelineStore

    @Binds
    abstract fun bindHelpDeviceId(impl: AndroidHelpDeviceId): HelpDeviceId

    @Binds
    abstract fun bindCurrentLocation(impl: FusedCurrentLocationProvider): CurrentLocationProvider
}

@Module
@InstallIn(SingletonComponent::class)
object G1DiModule {
    /** Bytes go to the Storage Emulator in EMULATOR and through Render to Supabase in FIREBASE (#130). */
    @Provides
    @Singleton
    fun provideProfileDocumentRemote(
        mode: DataSourceMode,
        emulator: Provider<FirebaseProfileDocumentRemote>,
        cloud: Provider<RenderSupabaseDocumentRemote>,
    ): ProfileDocumentRemote = when (mode) {
        DataSourceMode.FIREBASE -> cloud.get()
        DataSourceMode.FAKE, DataSourceMode.EMULATOR -> emulator.get()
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
    fun provideCallHistorySource(
        mode: DataSourceMode,
        fake: Provider<FakeCallLauncher>,
        real: Provider<FirebaseCallLauncher>,
    ): CallHistorySource = when (mode) {
        DataSourceMode.FAKE -> fake.get()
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
    @Singleton
    @G1ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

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

    /** C16 consent for other packages (C14). Reads the same store S16 writes. */
    @Provides
    @Singleton
    fun providePrivacyConsentProvider(repository: PrivateSpaceRepository): PrivacyConsentProvider =
        object : PrivacyConsentProvider {
            override suspend fun aiConsent(): Result<Boolean> = repository.aiConsent()
        }

    /** Packages that keep AI data register their own cleaner; G1 keeps none. */
    @Provides
    @Singleton
    fun provideAiDataCleanupRegistry(): AiDataCleanupRegistry = AiDataCleanupRegistry()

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
