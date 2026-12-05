package com.glueck.app.features.g2_medication.di

import android.content.Context
import com.glueck.app.core.contracts.LocalReminderScheduleSource
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.notification.AndroidExactAlarmPermission
import com.glueck.app.features.g2_medication.data.DavCatalogDao
import com.glueck.app.features.g2_medication.data.FakeLocalReminderScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * Hilt DI module owned exclusively by G2 (Tân).
 * Bind G2 contracts (T02a LocalScheduler, Medication, Inventory, Vaccination, etc.) here.
 */
@Module
@InstallIn(SingletonComponent::class)
object G2DiModule {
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
