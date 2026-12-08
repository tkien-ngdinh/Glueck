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
import com.glueck.app.features.g1_profile_comms.data.UnavailableCallLauncher
import com.glueck.app.features.g1_profile_comms.data.UnavailableProfileDocumentSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Hilt DI module owned exclusively by G1 (Uyên).
 * Bind G1 contracts (C01, C11) here.
 */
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
    ): ProfileRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableProfileDocumentSource
    }

    @Provides
    @Singleton
    fun provideDocumentRepository(
        mode: DataSourceMode,
        fake: Provider<FakeProfileDocumentStore>,
    ): DocumentRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableProfileDocumentSource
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
}
