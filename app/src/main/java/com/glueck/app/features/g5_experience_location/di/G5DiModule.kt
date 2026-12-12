package com.glueck.app.features.g5_experience_location.di

import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.SyncEngine
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g5_experience_location.data.DemoConflictSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FakeEmergencyCardRepository
import com.glueck.app.features.g5_experience_location.data.FakeFamilyHomeRepository
import com.glueck.app.features.g5_experience_location.data.FakeLocationShareContract
import com.glueck.app.features.g5_experience_location.data.FakeSyncEngine
import com.glueck.app.features.g5_experience_location.data.FakeTrustedReadingRepository
import com.glueck.app.features.g5_experience_location.data.FakeVietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.data.RoomSyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.SyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.UnavailableEmergencyCardRepository
import com.glueck.app.features.g5_experience_location.data.UnavailableFamilyHomeRepository
import com.glueck.app.features.g5_experience_location.data.UnavailableLocationShareContract
import com.glueck.app.features.g5_experience_location.data.UnavailableTrustedReadingRepository
import com.glueck.app.features.g5_experience_location.data.UnavailableVietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Hilt DI module owned exclusively by G5 (Diệp).
 * Bind G5 contracts (LocationShareContract, T03 SyncCore, Assistant, Content, etc.) here.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class G5DiModule {

    @Binds
    @Singleton
    abstract fun bindSyncOutboxStore(impl: RoomSyncOutboxStore): SyncOutboxStore

    companion object {
        @Provides
        @Singleton
        fun provideSyncEngine(
            mode: DataSourceMode,
            store: SyncOutboxStore,
        ): SyncEngine = FakeSyncEngine(
            store = store,
            adapters = if (mode == DataSourceMode.FAKE) {
                mapOf(DemoConflictSyncAdapter.entityType to DemoConflictSyncAdapter)
            } else {
                emptyMap()
            },
        )

        @Provides
        @Singleton
        fun provideLocationShareContract(
            mode: DataSourceMode,
            fake: Provider<FakeLocationShareContract>,
        ): LocationShareContract = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableLocationShareContract
        }

        @Provides
        @Singleton
        fun provideEmergencyCardRepository(
            mode: DataSourceMode,
            fake: Provider<FakeEmergencyCardRepository>,
        ): EmergencyCardRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableEmergencyCardRepository
        }

        @Provides
        @Singleton
        fun provideFamilyHomeRepository(
            mode: DataSourceMode,
            fake: Provider<FakeFamilyHomeRepository>,
        ): FamilyHomeRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableFamilyHomeRepository
        }

        @Provides
        @Singleton
        fun provideVietnameseAssistantRepository(
            mode: DataSourceMode,
            fake: Provider<FakeVietnameseAssistantRepository>,
        ): VietnameseAssistantRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableVietnameseAssistantRepository
        }

        @Provides
        @Singleton
        fun provideTrustedReadingRepository(
            mode: DataSourceMode,
            fake: Provider<FakeTrustedReadingRepository>,
        ): TrustedReadingRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableTrustedReadingRepository
        }
    }
}
