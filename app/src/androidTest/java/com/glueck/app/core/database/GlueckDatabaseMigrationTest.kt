package com.glueck.app.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glueck.app.core.di.DatabaseModule
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GlueckDatabaseMigrationTest {

    @Test
    fun migration2To4PreservesExistingRowsAndSupportsC15Tables() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test-glueck-mig-${UUID.randomUUID()}.db"
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE `sync_outbox` (
                    `operationId` TEXT NOT NULL,
                    `accountId` TEXT NOT NULL,
                    `profileId` TEXT,
                    `entityType` TEXT NOT NULL,
                    `entityId` TEXT NOT NULL,
                    `baseRevision` INTEGER NOT NULL,
                    `payloadJson` TEXT NOT NULL,
                    `retryCount` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `createdAtEpochMs` INTEGER NOT NULL,
                    `updatedAtEpochMs` INTEGER NOT NULL,
                    `basePayloadJson` TEXT,
                    `serverPayloadJson` TEXT,
                    `serverRevision` INTEGER,
                    `lastError` TEXT,
                    PRIMARY KEY(`operationId`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `sync_outbox` VALUES (
                    'op-mig-1', 'uid-1', 'profile-1', 'emergency_card', 'ice-1',
                    1, '{}', 0, 'PENDING', 1000, 1000, NULL, NULL, NULL, NULL
                )
                """.trimIndent(),
            )
            db.version = 2
        }

        val roomDb = Room.databaseBuilder(context, GlueckDatabase::class.java, dbName)
            .addMigrations(
                DatabaseModule.MIGRATION_2_3,
                DatabaseModule.MIGRATION_3_4,
                DatabaseModule.MIGRATION_4_5,
            )
            .build()
        try {
            // Existing sync_outbox row preserved
            val preserved = roomDb.syncOutboxDao().getByOperationId("op-mig-1")
            assertEquals("uid-1", preserved?.accountId)

            // New C15 tables work cleanly under v5 schema
            val articleDao = roomDb.careArticleDao()
            articleDao.upsertReadingState(
                ArticleReadingStateEntity(
                    articleId = "art-mig-1",
                    isBookmarked = true,
                    scrollItemIndex = 0,
                    scrollOffsetPx = 320,
                    updatedAtEpochMs = 2000L,
                ),
            )
            val savedState = articleDao.getReadingState("art-mig-1")
            assertTrue(savedState?.isBookmarked == true)
            assertEquals(320, savedState?.scrollOffsetPx)

            articleDao.upsertTopicPreference(
                TopicPreferenceEntity(
                    topic = "FALL_PREVENTION",
                    hidden = true,
                    reducedFrequency = true,
                    reasonLabel = "User feedback",
                    updatedAtEpochMs = 2000L,
                ),
            )
            val prefs = articleDao.getTopicPreferences()
            assertEquals(1, prefs.size)
            assertTrue(prefs.first().hidden)

            articleDao.upsertAiSummary(
                ArticleAiSummaryEntity(
                    cacheKey = "art-mig-1::v1::vi",
                    articleId = "art-mig-1",
                    version = "v1",
                    language = "vi",
                    contentHash = "sha256-abc",
                    summaryText = "Tóm tắt AI mẫu",
                    model = "gemini-2.5-flash",
                    generatedAtEpochMs = 2500L,
                ),
            )
            val savedSummary = articleDao.getAiSummary("art-mig-1", "v1", "vi")
            assertEquals("sha256-abc", savedSummary?.contentHash)
            assertEquals("Tóm tắt AI mẫu", savedSummary?.summaryText)
            assertEquals(1, articleDao.clearAiSummaries())
            assertEquals(0, articleDao.getAllAiSummaries().size)
        } finally {
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
