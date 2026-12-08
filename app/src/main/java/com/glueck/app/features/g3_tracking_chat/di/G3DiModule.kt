package com.glueck.app.features.g3_tracking_chat.di

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.VisitSummary
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g3_tracking_chat.data.FakeG3HealthReadApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider

@Module
@InstallIn(SingletonComponent::class)
object G3DiModule {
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
    ): HealthTimelineQuery = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableG3HealthReadApi
    }
}

private object UnavailableG3HealthReadApi : VisitSummaryProvider, HealthTimelineQuery {
    override suspend fun visitSummary(profileId: String, visitId: String): Result<VisitSummary> =
        Result.failure(ContractError.NotFound("G3 health source is not configured"))

    override suspend fun healthTimeline(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<HealthTimelineSnapshot> =
        Result.failure(ContractError.NotFound("G3 health source is not configured"))
}