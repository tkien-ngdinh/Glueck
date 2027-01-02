package com.glueck.app.features.g3_tracking_chat

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glueck.app.features.g3_tracking_chat.data.G3TrackingDatabase
import com.glueck.app.features.g3_tracking_chat.data.G3_TRACKING_MIGRATION_1_2
import com.glueck.app.features.g3_tracking_chat.data.G3_TRACKING_MIGRATION_2_3
import com.glueck.app.features.g3_tracking_chat.data.G3_TRACKING_MIGRATION_3_4
import com.glueck.app.features.g3_tracking_chat.data.G3_TRACKING_MIGRATION_4_5
import com.glueck.app.features.g3_tracking_chat.data.ThresholdRow
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class G3TrackingMigrationTest {
    @Test fun migrationPreservesJournalAndGrowthAndCreatesScopedTables() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "test-g3-${UUID.randomUUID()}.db"
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE journal (
                    accountId TEXT NOT NULL, profileId TEXT NOT NULL, id TEXT NOT NULL, metric TEXT NOT NULL,
                    value REAL NOT NULL, occurredAt INTEGER NOT NULL, recordedAt INTEGER NOT NULL,
                    PRIMARY KEY(accountId, profileId, id)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE growth (
                    accountId TEXT NOT NULL, profileId TEXT NOT NULL, id TEXT NOT NULL,
                    birthDay INTEGER, measuredDay INTEGER NOT NULL, sex TEXT, weightKg REAL NOT NULL,
                    lengthOrHeightCm REAL NOT NULL, position TEXT, PRIMARY KEY(accountId, profileId, id)
                )
                """.trimIndent(),
            )
            db.execSQL("INSERT INTO journal VALUES ('owner', 'profile', 'steps', 'Steps', 100.0, 10, 20)")
            db.execSQL("INSERT INTO growth VALUES ('owner', 'profile', 'weight', 10000, 10030, 'GIRLS', 4.5, 56.0, 'LYING')")
            db.version = 1
        }

        val db = Room.databaseBuilder(context, G3TrackingDatabase::class.java, name)
            .addMigrations(
                G3_TRACKING_MIGRATION_1_2,
                G3_TRACKING_MIGRATION_2_3,
                G3_TRACKING_MIGRATION_3_4,
                G3_TRACKING_MIGRATION_4_5,
            )
            .build()
        try {
            val dao = db.records()
            assertEquals("MANUAL", dao.journal("owner", "profile").single().source)
            assertEquals("weight", dao.growth("owner", "profile").single().id)
            dao.insertThresholds(listOf(ThresholdRow("owner", "profile", "Steps", 50.0, null, 100, "owner")))
            assertEquals("Steps", dao.thresholds("owner", "profile").single().metric)
            assertTrue(dao.thresholds("other", "profile").isEmpty())
            assertTrue(dao.maternalRecords("owner", "profile").isEmpty())
            assertTrue(db.chat().outboxForChannel("owner", "ch-test").isEmpty())
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
