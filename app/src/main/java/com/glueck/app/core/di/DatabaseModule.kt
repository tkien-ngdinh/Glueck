package com.glueck.app.core.di

import android.content.Context
import androidx.room.Room
import com.glueck.app.core.database.CareArticleDao
import com.glueck.app.core.database.GlueckDatabase
import com.glueck.app.core.database.IceCardDao
import com.glueck.app.core.database.SyncOutboxDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideGlueckDatabase(@ApplicationContext context: Context): GlueckDatabase =
        Room.databaseBuilder(
            context,
            GlueckDatabase::class.java,
            "glueck.db",
        )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideSyncOutboxDao(db: GlueckDatabase): SyncOutboxDao = db.syncOutboxDao()

    @Provides
    fun provideIceCardDao(db: GlueckDatabase): IceCardDao = db.iceCardDao()

    @Provides
    fun provideCareArticleDao(db: GlueckDatabase): CareArticleDao = db.careArticleDao()
}
