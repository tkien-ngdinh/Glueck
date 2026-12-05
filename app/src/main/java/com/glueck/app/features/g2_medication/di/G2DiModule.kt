package com.glueck.app.features.g2_medication.di

import android.content.Context
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.CabinetStockSnapshot
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.LocalReminderScheduleSource
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.notification.AndroidExactAlarmPermission
import com.glueck.app.features.g2_medication.data.DavCatalogDao
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.FakeLocalReminderScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Hilt DI module owned exclusively by G2 (Tân).
 * Bind G2 contracts (T02a LocalScheduler, Medication, Inventory, Vaccination, etc.) here.
 */
@Module
@InstallIn(SingletonComponent::class)
object G2DiModule {
    @Provides
    @Singleton
    fun provideMedicationSummaryProvider(
        mode: DataSourceMode,
        fake: Provider<FakeG2MedicationReadApi>,
    ): MedicationSummaryProvider = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableMedicationReadApi
    }

    @Provides
    @Singleton
    fun provideCabinetStockQuery(
        mode: DataSourceMode,
        fake: Provider<FakeG2MedicationReadApi>,
    ): CabinetStockQuery = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> UnavailableMedicationReadApi
    }

    /** #30 intentionally supplies a FAKE scheduler even if other features use the Emulator. */
    @Provides
    @Singleton
    fun provideFakeLocalReminderScheduler(permission: AndroidExactAlarmPermission): FakeLocalReminderScheduler =
        FakeLocalReminderScheduler(exactAlarmPermission = permission::hasExactAlarmPermission)

    @Provides
    fun provideLocalReminderScheduler(fake: FakeLocalReminderScheduler): LocalReminderScheduler = fake

    @Provides
    fun provideLocalReminderScheduleSource(fake: FakeLocalReminderScheduler): LocalReminderScheduleSource = fake

    @Provides
    @Singleton
    fun provideDavCatalogDao(@ApplicationContext context: Context): DavCatalogDao =
        DavCatalogDao(
            File(context.filesDir, "dav_catalog.sqlite"),
            File(context.filesDir, "dav_catalog.sqlite.sha256"),
        )
}

private object UnavailableMedicationReadApi : MedicationSummaryProvider, CabinetStockQuery {
    override suspend fun currentMedications(profileId: String): Result<MedicationSnapshot<ActiveMedication>> =
        unavailable()

    override suspend fun upcomingIntakes(
        profileId: String,
        untilExclusiveEpochMillis: Long,
    ): Result<MedicationSnapshot<MedicationOccurrence>> = unavailable()

    override suspend fun openIntakes(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<MedicationSnapshot<MedicationOccurrence>> = unavailable()

    override suspend fun stock(householdId: String): Result<CabinetStockSnapshot> = unavailable()

    private fun <T> unavailable(): Result<T> =
        Result.failure(ContractError.NotFound("G2 medication read source is not configured"))
}
