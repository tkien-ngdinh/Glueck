package com.glueck.app.features.g5_experience_location

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.glueck.app.BuildConfig
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncEnqueueOutcome
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.database.GlueckDatabase
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.SyncConflictDialog
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g5_experience_location.data.FirestoreEmergencyCardSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FirestoreReceiptFallbackSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FirestoreSyncRemoteGateway
import com.glueck.app.features.g5_experience_location.data.RoomSyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.RoomWorkManagerSyncEngine
import com.glueck.app.features.g5_experience_location.sync.SyncWorkScheduler
import com.glueck.app.features.g5_experience_location.sync.WorkManagerOutboxSyncScheduler
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.Socket

@RunWith(AndroidJUnit4::class)
class FirestoreEmulatorSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: GlueckDatabase
    private lateinit var store: RoomSyncOutboxStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        assumeTrue(
            "Firebase Auth/Firestore Emulator is not reachable at ${BuildConfig.FIREBASE_EMULATOR_HOST}",
            isPortOpen(BuildConfig.FIREBASE_EMULATOR_HOST, 8080) &&
                isPortOpen(BuildConfig.FIREBASE_EMULATOR_HOST, 9099),
        )
        database = Room.inMemoryDatabaseBuilder(context, GlueckDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        store = RoomSyncOutboxStore(database.syncOutboxDao())
    }

    @After
    fun tearDown() {
        WorkManager.getInstance(context).cancelUniqueWork(SyncWorkScheduler.UNIQUE_SYNC_WORK_NAME)
        if (::database.isInitialized) {
            database.close()
        }
    }

    @Test
    fun offlineEnqueue_syncsIdempotentlyToFirestoreEmulator_andHandlesConflictWithDialog() = runBlocking {
        val clients = G4FirebaseClients(context, DataSourceMode.EMULATOR)
        val ts = System.currentTimeMillis()
        val email = "sync-g5-$ts@glueck.local"
        val authResult = clients.firebaseAuth
            .createUserWithEmailAndPassword(email, "GlueckPass123!")
            .await()
        val uid = authResult.user!!.uid
        val profileId = "profile-sync-$ts"
        val cardId = "ice-card-01"

        clients.firestore.collection("profiles")
            .document(profileId)
            .set(
                mapOf(
                    "ownerAccountId" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        val cleanupRegistry = SessionCleanupRegistry()
        val authRepo = object : AuthRepository {
            private val state = MutableStateFlow(
                UserSession(
                    uid = uid,
                    displayName = "Diep G5",
                    email = email,
                    isSignedIn = true,
                    activeProfileId = profileId,
                    defaultRole = CareRole.OWNER,
                ),
            )
            override val currentSession: StateFlow<UserSession> = state
            override suspend fun signInDemo(role: CareRole) = Result.success(state.value)
            override suspend fun setActiveProfile(profileId: String) = Result.success(Unit)
            override suspend fun signOut(): Result<Unit> {
                cleanupRegistry.runAll(com.glueck.app.core.auth.CleanupReason.SIGN_OUT)
                return Result.success(Unit)
            }
        }

        val gateway = FirestoreSyncRemoteGateway(clients)
        val cardAdapter = FirestoreEmergencyCardSyncAdapter(gateway)
        val fallbackAdapter = FirestoreReceiptFallbackSyncAdapter(gateway)
        val engine = RoomWorkManagerSyncEngine(
            store = store,
            scheduler = WorkManagerOutboxSyncScheduler(context),
            cleanupRegistry = cleanupRegistry,
            authRepository = authRepo,
            adapters = mapOf(cardAdapter.entityType to cardAdapter),
            fallbackPush = { fallbackAdapter.push(it) },
        )

        // 1. Offline enqueue with duplicate operationId -> only 1 row in Room
        val opId1 = "op-emu-$ts-1"
        val op1 = SyncOperation(
            operationId = opId1,
            accountId = uid,
            profileId = profileId,
            entityType = FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE,
            entityId = cardId,
            baseRevision = 0L,
            payloadJson = "Nhóm máu O+, Dị ứng Penicillin",
            createdAtEpochMs = ts,
        )
        assertEquals(SyncEnqueueOutcome.ENQUEUED, engine.enqueue(op1).getOrThrow())
        assertEquals(SyncEnqueueOutcome.ALREADY_EXISTS, engine.enqueue(op1).getOrThrow())

        // 2. Reconnect: push to Firestore Emulator -> Accepted(revision=1), receipt created
        val firstBatch = engine.syncPending(uid).getOrThrow()
        assertEquals(1, firstBatch.acceptedCount)

        val receiptSnap = clients.firestore.collection("users")
            .document(uid)
            .collection("sync_receipts")
            .document(opId1)
            .get()
            .await()
        assertTrue(receiptSnap.exists())
        assertEquals(1L, receiptSnap.getLong("appliedRevision"))

        val cardSnap1 = clients.firestore.collection("profiles")
            .document(profileId)
            .collection("emergency_card")
            .document(cardId)
            .get()
            .await()
        assertEquals(1L, cardSnap1.getLong("revision"))

        // 3. Simulate another device updating server revision to 2
        clients.firestore.collection("profiles")
            .document(profileId)
            .collection("emergency_card")
            .document(cardId)
            .update(
                mapOf(
                    "payloadJson" to "Nhóm máu O+, Liên hệ 0903 112 233",
                    "basePayloadJson" to "Nhóm máu O+, Dị ứng Penicillin",
                    "revision" to 2L,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        // 4. Local offline edit with stale baseRevision=1 -> triggers CONFLICT
        val opConflictId = "op-emu-$ts-2"
        engine.enqueue(
            SyncOperation(
                operationId = opConflictId,
                accountId = uid,
                profileId = profileId,
                entityType = FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE,
                entityId = cardId,
                baseRevision = 1L,
                payloadJson = "Nhóm máu O+, Dị ứng Penicillin & Hải sản",
                createdAtEpochMs = ts + 1L,
            ),
        ).getOrThrow()

        val conflictBatch = engine.syncPending(uid).getOrThrow()
        assertEquals(1, conflictBatch.conflictCount)

        // 5. Render SyncConflictDialog, capture screenshot evidence, and click KEEP_LOCAL
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val conflicts by engine.observeConflictsForAccount(uid)
                .collectAsState(initial = emptyList())
            val active = conflicts.firstOrNull()
            if (active != null) {
                GlueckTheme {
                    SyncConflictDialog(
                        conflict = active,
                        onKeepLocal = {
                            scope.launch {
                                engine.resolveConflict(active.operationId, SyncConflictResolution.KEEP_LOCAL)
                            }
                        },
                        onKeepServer = {},
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Nhóm máu O+, Dị ứng Penicillin & Hải sản").assertIsDisplayed()
        composeRule.onNodeWithText("Nhóm máu O+, Liên hệ 0903 112 233").assertIsDisplayed()

        captureScreenshot("issue57-sync-conflict-dialog.png")

        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_keep_local)).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking {
                store.getByOperationId(opConflictId)?.status == SyncOutboxStatus.PENDING.name
            }
        }

        // 6. Re-sync after KEEP_LOCAL -> Accepted(revision=3) on Firestore Emulator
        val resolvedBatch = engine.syncPending(uid).getOrThrow()
        assertEquals(1, resolvedBatch.acceptedCount)

        val cardSnap3 = clients.firestore.collection("profiles")
            .document(profileId)
            .collection("emergency_card")
            .document(cardId)
            .get()
            .await()
        assertEquals(3L, cardSnap3.getLong("revision"))
        assertEquals("Nhóm máu O+, Dị ứng Penicillin & Hải sản", cardSnap3.getString("payloadJson"))

        // 7. Sign out triggers SessionCleanupRegistry ("T03-room") and clears Room outbox
        authRepo.signOut().getOrThrow()
        assertTrue(engine.observeOutboxForAccount(uid).first().isEmpty())
    }

    private fun captureScreenshot(fileName: String) {
        val pfd = InstrumentationRegistry.getInstrumentation()
            .uiAutomation
            .executeShellCommand("screencap -p /sdcard/Download/$fileName")
        pfd.close()
    }

    private fun isPortOpen(host: String, port: Int): Boolean =
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 1_000)
                true
            }
        }.getOrDefault(false)
}
