package com.glueck.app.features.g5_experience_location

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.database.GlueckDatabase
import com.glueck.app.core.database.SyncOutboxDao
import com.glueck.app.core.database.SyncOutboxEntity
import com.glueck.app.features.g5_experience_location.data.RoomSyncOutboxStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncOutboxDaoTest {
    private lateinit var database: GlueckDatabase
    private lateinit var dao: SyncOutboxDao
    private lateinit var store: RoomSyncOutboxStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, GlueckDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.syncOutboxDao()
        store = RoomSyncOutboxStore(dao)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertIfAbsent_ignoresDuplicateOperationId() = runTest {
        val first = SyncOutboxEntity(
            operationId = "op-room-1",
            accountId = "acc-1",
            profileId = "profile-1",
            entityType = "medication_intake",
            entityId = "dose-1",
            baseRevision = 1L,
            payloadJson = """{"status":"TAKEN"}""",
            createdAtEpochMs = 1_000L,
        )
        val duplicate = first.copy(payloadJson = """{"status":"SKIPPED"}""")

        assertTrue(store.insertIfAbsent(first))
        assertFalse(store.insertIfAbsent(duplicate))

        val stored = store.observeAll().first()
        assertEquals(1, stored.size)
        assertEquals("""{"status":"TAKEN"}""", stored.single().payloadJson)
    }

    @Test
    fun updateAndQueryByStatus_persistsConflictAndServerPayload() = runTest {
        val entity = SyncOutboxEntity(
            operationId = "op-room-2",
            accountId = "acc-1",
            profileId = null,
            entityType = "care_task",
            entityId = "task-9",
            baseRevision = 2L,
            payloadJson = """{"done":true}""",
            createdAtEpochMs = 2_000L,
        )
        store.insertIfAbsent(entity)

        store.update(
            entity.copy(
                status = SyncOutboxStatus.CONFLICT.name,
                basePayloadJson = """{"done":false}""",
                serverPayloadJson = """{"done":false,"assignee":"Quynh"}""",
                serverRevision = 4L,
                lastError = "Version conflict",
                updatedAtEpochMs = 2_500L,
            ),
        )

        assertTrue(store.getByStatus(SyncOutboxStatus.PENDING).isEmpty())
        val conflicts = store.getByStatus(SyncOutboxStatus.CONFLICT)
        assertEquals(1, conflicts.size)

        val loaded = store.getByOperationId("op-room-2")
        assertNotNull(loaded)
        assertEquals(4L, loaded?.serverRevision)
        assertEquals("""{"done":false,"assignee":"Quynh"}""", loaded?.serverPayloadJson)
    }
}
