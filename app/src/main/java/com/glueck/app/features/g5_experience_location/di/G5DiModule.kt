package com.glueck.app.features.g5_experience_location.di

import android.content.Context
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AiDataCleanupRegistry
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.SyncEngine
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.database.CareArticleDao
import com.glueck.app.core.database.IceCardDao
import com.glueck.app.features.g5_experience_location.location.LocationForegroundService
import dagger.hilt.android.qualifiers.ApplicationContext
import com.glueck.app.features.g5_experience_location.data.AiGatewayClient
import com.glueck.app.features.g5_experience_location.data.CareArticleRemoteGateway
import com.glueck.app.features.g5_experience_location.data.DemoConflictSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FakeEmergencyCardRepository
import com.glueck.app.features.g5_experience_location.data.FakeFamilyHomeRepository
import com.glueck.app.features.g5_experience_location.data.FakeLocationShareContract
import com.glueck.app.features.g5_experience_location.data.FakeSyncEngine
import com.glueck.app.features.g5_experience_location.data.FakeTrustedReadingRepository
import com.glueck.app.features.g5_experience_location.data.FakeVietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.data.FirestoreCareArticleRemoteGateway
import com.glueck.app.features.g5_experience_location.data.FirestoreCareArticleRepository
import com.glueck.app.features.g5_experience_location.data.FirestoreEmergencyCardSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FirestoreIceCardRemoteGateway
import com.glueck.app.features.g5_experience_location.data.FirestoreIceCardRepository
import com.glueck.app.features.g5_experience_location.data.FirestoreLocationShareRemoteGateway
import com.glueck.app.features.g5_experience_location.data.FirestoreLocationSource
import com.glueck.app.features.g5_experience_location.data.LiveFamilyHomeRepository
import com.glueck.app.features.g5_experience_location.data.FirestoreReceiptFallbackSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FirestoreSyncRemoteGateway
import com.glueck.app.features.g5_experience_location.data.IceCardRemoteGateway
import com.glueck.app.features.g5_experience_location.data.LocationShareRemoteGateway
import com.glueck.app.features.g5_experience_location.data.RenderAiGatewayClient
import com.glueck.app.features.g5_experience_location.data.RenderGeminiAssistantRepository
import com.glueck.app.features.g5_experience_location.data.RoomSyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.RoomWorkManagerSyncEngine
import com.glueck.app.features.g5_experience_location.data.SyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.SyncRemoteGateway
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.ui.emergency.AndroidEmergencyCardPdfStrings
import com.glueck.app.features.g5_experience_location.ui.emergency.EmergencyCardPdfStrings
import com.glueck.app.features.g5_experience_location.sync.OutboxSyncScheduler
import com.glueck.app.features.g5_experience_location.sync.WorkManagerOutboxSyncScheduler
import com.glueck.app.features.g5_experience_location.widget.GlanceWidgetSurfaceRefresher
import com.glueck.app.features.g5_experience_location.widget.SharedPreferencesWidgetConfigStore
import com.glueck.app.features.g5_experience_location.widget.WidgetConfigStore
import com.glueck.app.features.g5_experience_location.widget.WidgetRefreshScheduler
import com.glueck.app.features.g5_experience_location.widget.WidgetSurfaceRefresher
import com.glueck.app.features.g5_experience_location.widget.WorkManagerWidgetRefreshScheduler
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

    @Binds
    @Singleton
    abstract fun bindOutboxSyncScheduler(impl: WorkManagerOutboxSyncScheduler): OutboxSyncScheduler

    @Binds
    @Singleton
    abstract fun bindSyncRemoteGateway(impl: FirestoreSyncRemoteGateway): SyncRemoteGateway

    @Binds
    @Singleton
    abstract fun bindIceCardRemoteGateway(impl: FirestoreIceCardRemoteGateway): IceCardRemoteGateway

    @Binds
    @Singleton
    abstract fun bindCareArticleRemoteGateway(impl: FirestoreCareArticleRemoteGateway): CareArticleRemoteGateway

    @Binds
    @Singleton
    abstract fun bindLocationShareRemoteGateway(impl: FirestoreLocationShareRemoteGateway): LocationShareRemoteGateway

    @Binds
    @Singleton
    abstract fun bindEmergencyCardPdfStrings(impl: AndroidEmergencyCardPdfStrings): EmergencyCardPdfStrings

    @Binds
    @Singleton
    abstract fun bindAiGatewayClient(impl: RenderAiGatewayClient): AiGatewayClient

    @Binds
    @Singleton
    abstract fun bindWidgetConfigStore(impl: SharedPreferencesWidgetConfigStore): WidgetConfigStore

    @Binds
    @Singleton
    abstract fun bindWidgetRefreshScheduler(
        impl: WorkManagerWidgetRefreshScheduler,
    ): WidgetRefreshScheduler

    companion object {
        @Provides
        @Singleton
        fun provideWidgetSurfaceRefresher(
            impl: GlanceWidgetSurfaceRefresher,
        ): WidgetSurfaceRefresher = impl
        @Provides
        @Singleton
        fun provideSyncEngine(
            mode: DataSourceMode,
            store: SyncOutboxStore,
            scheduler: Provider<OutboxSyncScheduler>,
            cleanupRegistry: Provider<SessionCleanupRegistry>,
            authRepository: Provider<AuthRepository>,
            emergencyCardAdapter: Provider<FirestoreEmergencyCardSyncAdapter>,
            fallbackAdapter: Provider<FirestoreReceiptFallbackSyncAdapter>,
        ): SyncEngine = when (mode) {
            DataSourceMode.FAKE -> FakeSyncEngine(
                store = store,
                adapters = mapOf(DemoConflictSyncAdapter.entityType to DemoConflictSyncAdapter),
            )

            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> {
                val cardAdapter = emergencyCardAdapter.get()
                val receiptFallback = fallbackAdapter.get()
                RoomWorkManagerSyncEngine(
                    store = store,
                    scheduler = scheduler.get(),
                    cleanupRegistry = cleanupRegistry.get(),
                    authRepository = authRepository.get(),
                    adapters = mapOf(cardAdapter.entityType to cardAdapter),
                    fallbackPush = { operation -> receiptFallback.push(operation) },
                )
            }
        }

        @Provides
        @Singleton
        fun provideLocationShareContract(
            @ApplicationContext context: Context,
            mode: DataSourceMode,
            fake: Provider<FakeLocationShareContract>,
            live: Provider<FirestoreLocationSource>,
            cleanupRegistry: Provider<SessionCleanupRegistry>,
        ): LocationShareContract = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> {
                val source = live.get()
                cleanupRegistry.get().register("g5_location_share_cache") {
                    LocationForegroundService.stop(context, notifyRemoteStop = false)
                    source.clearSessionCache()
                }
                source
            }
        }

        @Provides
        @Singleton
        fun provideEmergencyCardRepository(
            @ApplicationContext context: Context,
            mode: DataSourceMode,
            fake: Provider<FakeEmergencyCardRepository>,
            live: Provider<FirestoreIceCardRepository>,
            iceCardDao: Provider<IceCardDao>,
            cleanupRegistry: Provider<SessionCleanupRegistry>,
        ): EmergencyCardRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> {
                cleanupRegistry.get().register("g5_ice_cards_cache") {
                    iceCardDao.get().deleteAll()
                    java.io.File(context.cacheDir, "c12-reports").deleteRecursively()
                }
                live.get()
            }
        }

        @Provides
        @Singleton
        fun provideFamilyHomeRepository(
            mode: DataSourceMode,
            fake: Provider<FakeFamilyHomeRepository>,
            live: Provider<LiveFamilyHomeRepository>,
        ): FamilyHomeRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> live.get()
        }

        @Provides
        @Singleton
        fun provideVietnameseAssistantRepository(
            mode: DataSourceMode,
            fake: Provider<FakeVietnameseAssistantRepository>,
            live: Provider<RenderGeminiAssistantRepository>,
        ): VietnameseAssistantRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> live.get()
        }

        @Provides
        @Singleton
        fun provideTrustedReadingRepository(
            mode: DataSourceMode,
            fake: Provider<FakeTrustedReadingRepository>,
            live: Provider<FirestoreCareArticleRepository>,
            careArticleDao: Provider<CareArticleDao>,
            cleanupRegistry: Provider<SessionCleanupRegistry>,
            aiDataCleanupRegistry: Provider<AiDataCleanupRegistry>,
        ): TrustedReadingRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> {
                aiDataCleanupRegistry.get().register("c15-ai-summaries") {
                    careArticleDao.get().clearAiSummaries()
                }
                cleanupRegistry.get().register("g5_care_article_history") {
                    val dao = careArticleDao.get()
                    dao.clearReadHistory()
                    dao.clearReadingStates()
                    dao.clearTopicPreferences()
                    dao.clearAiSummaries()
                }
                live.get()
            }
        }
    }
}
