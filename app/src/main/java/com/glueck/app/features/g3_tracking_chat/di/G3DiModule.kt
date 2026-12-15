package com.glueck.app.features.g3_tracking_chat.di

import android.content.Context
import androidx.room.Room
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.VisitSummary
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g3_tracking_chat.data.FakeG3HealthReadApi
import com.glueck.app.features.g3_tracking_chat.data.G3TrackingDatabase
import com.glueck.app.features.g3_tracking_chat.data.LiveTrackingRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Provider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object G3DiModule {
    @Provides
    @Singleton
    fun provideTrackingDatabase(@ApplicationContext context: Context): G3TrackingDatabase =
        Room.databaseBuilder(
            context, G3TrackingDatabase::class.java, File(context.noBackupFilesDir, "glueck-g3-tracking.db").path,
        ).build()

    @Provides
    fun provideVisitSummaryProvider(
        mode: DataSourceMode,
        fake: Provider<FakeG3HealthReadApi>,
    ): VisitSummaryProvider = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableG3HealthReadApi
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

private object UnavailableG3HealthReadApi : VisitSummaryProvider {
    override suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary> =
        Result.failure(ContractError.NotFound("G3 health source is not configured"))
}