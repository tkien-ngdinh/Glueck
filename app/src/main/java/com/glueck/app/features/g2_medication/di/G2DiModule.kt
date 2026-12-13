package com.glueck.app.features.g2_medication.di

import android.content.Context
import android.system.Os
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
import com.glueck.app.core.notification.AndroidReminderAlarms
import com.glueck.app.core.notification.ReminderDelivery
import com.glueck.app.features.g2_medication.data.AndroidLocalReminderScheduler
import com.glueck.app.features.g2_medication.data.DavCatalogDao
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.LocalReminderStore
import com.glueck.app.features.g2_medication.data.G2ReminderOwner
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

    @Provides
    @Singleton
    fun provideDavCatalogDao(@ApplicationContext context: Context): DavCatalogDao =
        DavCatalogDao(
            File(context.filesDir, "dav_catalog.sqlite"),
            File(context.filesDir, "dav_catalog.sqlite.sha256"),
        )
}

@Module
@InstallIn(SingletonComponent::class)
internal object G2ReminderDiModule {
    @Provides
    @Singleton
    @com.glueck.app.features.g2_medication.data.G2SessionScope
    fun provideSessionScope(): kotlinx.coroutines.CoroutineScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )

    @Provides
    @Singleton
    fun provideLocalReminderStore(@ApplicationContext context: Context): LocalReminderStore =
        LocalReminderStore(File(context.noBackupFilesDir, "t02a_reminders")) { staged, target ->
            Os.rename(staged.path, target.path)
        }

    @Provides
    @Singleton
    fun provideAndroidLocalReminderScheduler(
        store: LocalReminderStore,
        alarms: AndroidReminderAlarms,
        owner: G2ReminderOwner,
        notifications: com.glueck.app.core.notification.ReminderNotifications,
    ): AndroidLocalReminderScheduler = AndroidLocalReminderScheduler(store, alarms, owner = owner, post = notifications::post)

    @Provides
    fun provideLocalReminderScheduler(scheduler: AndroidLocalReminderScheduler): LocalReminderScheduler = scheduler

    @Provides
    fun provideLocalReminderScheduleSource(store: LocalReminderStore): LocalReminderScheduleSource = store

    @Provides
    fun provideReminderDelivery(scheduler: AndroidLocalReminderScheduler): ReminderDelivery = scheduler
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
