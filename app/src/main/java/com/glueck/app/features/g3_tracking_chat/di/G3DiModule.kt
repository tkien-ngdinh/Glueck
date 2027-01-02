package com.glueck.app.features.g3_tracking_chat.di

import android.content.Context
import androidx.room.Room
import com.glueck.app.core.contracts.ChannelAccessChecker
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.ShortReportRenderer
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g3_tracking_chat.data.AndroidPdfByteEncoder
import com.glueck.app.features.g3_tracking_chat.data.CareHandoffSummaryProvider
import com.glueck.app.features.g3_tracking_chat.data.FakeCareHandoffSummaryProvider
import com.glueck.app.features.g3_tracking_chat.data.FakeG3HealthReadApi
import com.glueck.app.features.g3_tracking_chat.data.FakeVisitRepository
import com.glueck.app.features.g3_tracking_chat.data.FirestoreChannelAccessChecker
import com.glueck.app.features.g3_tracking_chat.data.G3IoDispatcher
import com.glueck.app.features.g3_tracking_chat.data.G3ShortReportRenderer
import com.glueck.app.features.g3_tracking_chat.data.G3TrackingDatabase
import com.glueck.app.features.g3_tracking_chat.data.G3_TRACKING_MIGRATION_1_2
import com.glueck.app.features.g3_tracking_chat.data.G3_TRACKING_MIGRATION_2_3
import com.glueck.app.features.g3_tracking_chat.data.G3_TRACKING_MIGRATION_3_4
import com.glueck.app.features.g3_tracking_chat.data.G3_TRACKING_MIGRATION_4_5
import com.glueck.app.features.g3_tracking_chat.data.LiveCareHandoffSummaryProvider
import com.glueck.app.features.g3_tracking_chat.data.LiveTrackingRepository
import com.glueck.app.features.g3_tracking_chat.data.LiveVisitRepository
import com.glueck.app.features.g3_tracking_chat.data.PdfByteEncoder
import com.glueck.app.features.g3_tracking_chat.data.VisitRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
internal object G3DiModule {
    @Provides
    @Singleton
    fun provideChannelAccessChecker(
        mode: DataSourceMode,
        fake: Provider<FakeChannelAccessChecker>,
        live: Provider<FirestoreChannelAccessChecker>,
    ): ChannelAccessChecker = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> live.get()
    }

    @Provides
    @Singleton
    fun provideTrackingDatabase(@ApplicationContext context: Context): G3TrackingDatabase =
        Room.databaseBuilder(
            context, G3TrackingDatabase::class.java, File(context.noBackupFilesDir, "glueck-g3-tracking.db").path,
        ).addMigrations(G3_TRACKING_MIGRATION_1_2, G3_TRACKING_MIGRATION_2_3, G3_TRACKING_MIGRATION_3_4, G3_TRACKING_MIGRATION_4_5).build()

    @Provides
    @G3IoDispatcher
    fun provideG3IoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun providePdfByteEncoder(impl: AndroidPdfByteEncoder): PdfByteEncoder = impl

    @Provides
    @Singleton
    fun provideShortReportRenderer(impl: G3ShortReportRenderer): ShortReportRenderer = impl

    @Provides
    @Singleton
    fun provideVisitRepository(
        mode: DataSourceMode,
        fake: Provider<FakeVisitRepository>,
        live: Provider<LiveVisitRepository>,
    ): VisitRepository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> live.get()
    }

    @Provides
    @Singleton
    fun provideCareHandoffSummaryProvider(
        mode: DataSourceMode,
        fake: Provider<FakeCareHandoffSummaryProvider>,
        live: Provider<LiveCareHandoffSummaryProvider>,
    ): CareHandoffSummaryProvider = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> live.get()
    }

    @Provides
    fun provideVisitSummaryProvider(
        mode: DataSourceMode,
        fake: Provider<FakeG3HealthReadApi>,
        live: Provider<LiveVisitRepository>,
    ): VisitSummaryProvider = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> live.get()
    }

    @Provides
    fun provideHealthTimelineQuery(
        mode: DataSourceMode,
        fake: Provider<FakeG3HealthReadApi>,
        live: Provider<LiveTrackingRepository>,
    ): HealthTimelineQuery = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> live.get()
    }
}
