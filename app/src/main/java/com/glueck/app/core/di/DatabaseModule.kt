package com.glueck.app.core.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

    internal val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ice_cards` (
                    `profileId` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `bloodType` TEXT NOT NULL,
                    `allergiesJson` TEXT NOT NULL,
                    `conditionsJson` TEXT NOT NULL,
                    `activeMedicationsJson` TEXT NOT NULL,
                    `latestVitalsSummary` TEXT,
                    `contactsJson` TEXT NOT NULL,
                    `lockScreenShareEnabled` INTEGER NOT NULL,
                    `sourceUpdatedAtEpochMs` INTEGER NOT NULL,
                    `cachedAtEpochMs` INTEGER NOT NULL,
                    PRIMARY KEY(`profileId`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `care_articles` (
                    `articleId` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `summary` TEXT NOT NULL,
                    `body` TEXT NOT NULL,
                    `topic` TEXT NOT NULL,
                    `sourceOrganization` TEXT NOT NULL,
                    `sourceUrl` TEXT NOT NULL,
                    `verifiedBy` TEXT NOT NULL,
                    `publishedDateLabel` TEXT NOT NULL,
                    `referenceCode` TEXT NOT NULL,
                    `readMinutes` INTEGER NOT NULL,
                    `targetAgeGroup` TEXT NOT NULL,
                    `cachedAtEpochMs` INTEGER NOT NULL,
                    PRIMARY KEY(`articleId`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `care_article_read_history` (
                    `articleId` TEXT NOT NULL,
                    `readAtEpochMs` INTEGER NOT NULL,
                    PRIMARY KEY(`articleId`)
                )
                """.trimIndent(),
            )
        }
    }

    internal val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `care_article_reading_state` (
                    `articleId` TEXT NOT NULL,
                    `isBookmarked` INTEGER NOT NULL,
                    `scrollItemIndex` INTEGER NOT NULL,
                    `scrollOffsetPx` INTEGER NOT NULL,
                    `updatedAtEpochMs` INTEGER NOT NULL,
                    PRIMARY KEY(`articleId`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `care_topic_preferences` (
                    `topic` TEXT NOT NULL,
                    `hidden` INTEGER NOT NULL,
                    `reducedFrequency` INTEGER NOT NULL,
                    `reasonLabel` TEXT NOT NULL,
                    `updatedAtEpochMs` INTEGER NOT NULL,
                    PRIMARY KEY(`topic`)
                )
                """.trimIndent(),
            )
        }
    }

    internal val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `care_article_ai_summaries` (
                    `cacheKey` TEXT NOT NULL,
                    `articleId` TEXT NOT NULL,
                    `version` TEXT NOT NULL,
                    `language` TEXT NOT NULL,
                    `contentHash` TEXT NOT NULL,
                    `summaryText` TEXT NOT NULL,
                    `model` TEXT NOT NULL,
                    `generatedAtEpochMs` INTEGER NOT NULL,
                    PRIMARY KEY(`cacheKey`)
                )
                """.trimIndent(),
            )
        }
    }

    @Provides
    @Singleton
    fun provideGlueckDatabase(@ApplicationContext context: Context): GlueckDatabase =
        Room.databaseBuilder(
            context,
            GlueckDatabase::class.java,
            "glueck.db",
        )
            .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideSyncOutboxDao(db: GlueckDatabase): SyncOutboxDao = db.syncOutboxDao()

    @Provides
    fun provideIceCardDao(db: GlueckDatabase): IceCardDao = db.iceCardDao()

    @Provides
    fun provideCareArticleDao(db: GlueckDatabase): CareArticleDao = db.careArticleDao()
}
