package com.glueck.app.features.g5_experience_location

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import com.glueck.app.R
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.SyncAdapter
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncEnqueueOutcome
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.contracts.SyncResult
import com.glueck.app.core.database.GlueckDatabase
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.SyncConflictDialog
import com.glueck.app.features.g5_experience_location.data.RoomSyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.RoomWorkManagerSyncEngine
import com.glueck.app.features.g5_experience_location.sync.SyncWorkScheduler
import com.glueck.app.features.g5_experience_location.sync.WorkManagerOutboxSyncScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncOutboxWorkManagerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: GlueckDatabase
    private lateinit var store: RoomSyncOutboxStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, GlueckDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        store = RoomSyncOutboxStore(database.syncOutboxDao())
    }

    @After
    fun tearDown() {
        WorkManager.getInstance(context).cancelUniqueWork(SyncWorkScheduler.UNIQUE_SYNC_WORK_NAME)
        database.close()
    }

    @Test
    fun roomEngine_enqueuesUniqueWorkAndDeduplicatesOperationId() = runTest {
        val cleanupRegistry = SessionCleanupRegistry()
        val authRepository = FakeAuthRepository(cleanupRegistry)
        val scheduler = WorkManagerOutboxSyncScheduler(context)
        var pushCount = 0

        val engine = RoomWorkManagerSyncEngine(
            store = store,
            scheduler = scheduler,
            cleanupRegistry = cleanupRegistry,
            authRepository = authRepository,
            adapters = mapOf(
                "emergency_card" to object : SyncAdapter {
                    override val entityType = "emergency_card"
                    override suspend fun push(operation: SyncOperation): SyncResult {
                        pushCount++
                        return SyncResult.Accepted(newRevision = operation.baseRevision + 1L)
                    }
                },
            ),
            fallbackPush = { SyncResult.Accepted(newRevision = it.baseRevision + 1L) },
        )

        val op = SyncOperation(
            operationId = "op-android-1",
            accountId = "acc-android-1",
            profileId = "profile-1",
            entityType = "emergency_card",
            entityId = "ice-card-01",
            baseRevision = 1L,
            payloadJson = """{"bloodType":"O+"}""",
            createdAtEpochMs = 10_000L,
        )

        assertEquals(SyncEnqueueOutcome.ENQUEUED, engine.enqueue(op).getOrThrow())
        assertEquals(SyncEnqueueOutcome.ALREADY_EXISTS, engine.enqueue(op).getOrThrow())

        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(SyncWorkScheduler.UNIQUE_SYNC_WORK_NAME)
            .get()
        assertTrue(workInfos.isNotEmpty())

        val summary = engine.syncPending("acc-android-1").getOrThrow()
        assertEquals(1, summary.acceptedCount)
        assertEquals(1, pushCount)
        assertEquals(
            SyncOutboxStatus.SYNCED,
            engine.observeOutboxForAccount("acc-android-1").first().single().status,
        )
    }

    @Test
    fun roomConflict_surfacesSyncConflictDialogAndResolvesKeepLocal() = runTest {
        val cleanupRegistry = SessionCleanupRegistry()
        val authRepository = FakeAuthRepository(cleanupRegistry)
        val scheduler = WorkManagerOutboxSyncScheduler(context)
        var shouldConflict = true

        val engine = RoomWorkManagerSyncEngine(
            store = store,
            scheduler = scheduler,
            cleanupRegistry = cleanupRegistry,
            authRepository = authRepository,
            adapters = mapOf(
                "emergency_card" to object : SyncAdapter {
                    override val entityType = "emergency_card"
                    override suspend fun push(operation: SyncOperation): SyncResult =
                        if (shouldConflict) {
                            SyncResult.Conflict(
                                base = "Nhóm máu O+",
                                local = operation.payloadJson,
                                server = "Nhóm máu O+, Liên hệ 0903 112 233",
                                serverRevision = 3L,
                            )
                        } else {
                            SyncResult.Accepted(newRevision = 4L)
                        }
                },
            ),
            fallbackPush = { SyncResult.Accepted(newRevision = it.baseRevision + 1L) },
        )

        engine.enqueue(
            SyncOperation(
                operationId = "op-conflict-ui",
                accountId = "acc-android-2",
                profileId = "profile-2",
                entityType = "emergency_card",
                entityId = "ice-card-01",
                baseRevision = 1L,
                payloadJson = "Nhóm máu O+, Dị ứng Penicillin",
                createdAtEpochMs = 20_000L,
            ),
        ).getOrThrow()
        engine.syncPending("acc-android-2").getOrThrow()

        composeRule.setContent {
            val conflicts by engine.observeConflictsForAccount("acc-android-2")
                .collectAsState(initial = emptyList())
            val active = conflicts.firstOrNull()
            if (active != null) {
                GlueckTheme {
                    SyncConflictDialog(
                        conflict = active,
                        onKeepLocal = {
                            shouldConflict = false
                            kotlinx.coroutines.MainScope().launch {
                                engine.resolveConflict(active.operationId, SyncConflictResolution.KEEP_LOCAL)
                            }
                        },
                        onKeepServer = {},
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Nhóm máu O+, Dị ứng Penicillin").assertIsDisplayed()
        composeRule.onNodeWithText("Nhóm máu O+, Liên hệ 0903 112 233").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_keep_local)).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            kotlinx.coroutines.runBlocking {
                store.getByOperationId("op-conflict-ui")?.status == SyncOutboxStatus.PENDING.name
            }
        }

        val summary = engine.syncPending("acc-android-2").getOrThrow()
        assertEquals(1, summary.acceptedCount)
        assertEquals(
            SyncOutboxStatus.SYNCED,
            engine.observeOutboxForAccount("acc-android-2").first().single().status,
        )
    }
}
