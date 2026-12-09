package com.glueck.app.features.g5_experience_location.di

import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.SyncEngine
import com.glueck.app.features.g5_experience_location.data.FakeLocationShareContract
import com.glueck.app.features.g5_experience_location.data.FakeSyncEngine
import com.glueck.app.features.g5_experience_location.data.RoomSyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.SyncOutboxStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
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

    @Binds
    @Singleton
    abstract fun bindSyncEngine(impl: FakeSyncEngine): SyncEngine

    @Binds
    @Singleton
    abstract fun bindLocationShareContract(impl: FakeLocationShareContract): LocationShareContract
}
