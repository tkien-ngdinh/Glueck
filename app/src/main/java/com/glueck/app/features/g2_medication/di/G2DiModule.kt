package com.glueck.app.features.g2_medication.di

import android.content.Context
import android.system.Os
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.LocalReminderScheduleSource
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.MedicationJournalQuery
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.notification.AndroidReminderAlarms
import com.glueck.app.core.notification.ReminderDelivery
import com.glueck.app.features.g2_medication.data.AndroidLocalReminderScheduler
import com.glueck.app.features.g2_medication.data.DavCatalogDao
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.FirestoreG2ReadApi
import com.glueck.app.features.g2_medication.data.EncryptedG2PendingStore
import com.glueck.app.features.g2_medication.data.FakeG2Repository
import com.glueck.app.features.g2_medication.data.FirestoreG2Repository
import com.glueck.app.features.g2_medication.data.G2PendingStore
import com.glueck.app.features.g2_medication.data.G2Repository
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
    fun provideMedicationJournalQuery(
        mode: DataSourceMode,
        fake: Provider<FakeG2MedicationReadApi>,
        real: Provider<FirestoreG2ReadApi>,
    ): MedicationJournalQuery = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    @Provides
    @Singleton
    fun provideMedicationSummaryProvider(
        mode: DataSourceMode,
        fake: Provider<FakeG2MedicationReadApi>,
        real: Provider<FirestoreG2ReadApi>,
    ): MedicationSummaryProvider = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    @Provides
    @Singleton
    fun provideCabinetStockQuery(
        mode: DataSourceMode,
        fake: Provider<FakeG2MedicationReadApi>,
        real: Provider<FirestoreG2ReadApi>,
    ): CabinetStockQuery = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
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
    fun provideG2Repository(
        mode: DataSourceMode,
        fake: Provider<FakeG2Repository>,
        real: Provider<FirestoreG2Repository>,
    ): G2Repository = when (mode) {
        DataSourceMode.FAKE -> fake.get()
        DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> real.get()
    }

    /** C21 → C08 read contract (#108). The query reads through the mode's G2 repository. */
    @Provides
    fun provideVaccinationScheduleQuery(
        query: com.glueck.app.features.g2_medication.data.G2VaccinationQuery,
    ): com.glueck.app.core.contracts.VaccinationScheduleQuery = query

    @Provides
    fun provideCertificateRenderer(
        renderer: com.glueck.app.features.g2_medication.data.AndroidCertificateRenderer,
    ): com.glueck.app.features.g2_medication.data.CertificateRenderer = renderer

    @Provides
    fun provideG2TimelineText(
        text: com.glueck.app.features.g2_medication.data.AndroidG2TimelineText,
    ): com.glueck.app.features.g2_medication.data.G2TimelineText = text

    @Provides
    fun provideTimelineRecords(
        records: com.glueck.app.features.g2_medication.data.SavedTimelineRecords,
    ): com.glueck.app.features.g2_medication.data.TimelineRecords = records

    @Provides
    @Singleton
    fun provideOwedTimelineStore(
        store: com.glueck.app.features.g2_medication.data.PrefsOwedTimelineStore,
    ): com.glueck.app.features.g2_medication.data.OwedTimelineStore = store

    @Provides
    @Singleton
    fun provideOwedReceiptStore(
        store: com.glueck.app.features.g2_medication.data.PrefsOwedReceiptStore,
    ): com.glueck.app.features.g2_medication.data.OwedReceiptStore = store

    @Provides
    fun provideG2PendingStore(store: EncryptedG2PendingStore): G2PendingStore = store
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

    /** C04 doses can be confirmed or snoozed from the notification; C21 visits only open S21. */
    @Provides
    fun provideReminderActionPolicy(): com.glueck.app.core.notification.ReminderActionPolicy =
        com.glueck.app.core.notification.ReminderActionPolicy { alarm ->
            com.glueck.app.features.g2_medication.data.S04ReminderScope.parse(alarm.scheduleId)?.vaccination == false
        }

    @Provides
    fun provideReminderDelivery(scheduler: AndroidLocalReminderScheduler): ReminderDelivery = scheduler
}
