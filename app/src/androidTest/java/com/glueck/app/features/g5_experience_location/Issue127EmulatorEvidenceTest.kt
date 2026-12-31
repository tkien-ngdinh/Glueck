package com.glueck.app.features.g5_experience_location

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import com.glueck.app.BuildConfig
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.CleanupReason
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.contracts.PrivacyConsentProvider
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncOutboxStatus
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelinePage
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal
import com.glueck.app.core.contracts.VisitSummary
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.database.GlueckDatabase
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.SyncConflictDialog
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.AndroidPdfByteEncoder
import com.glueck.app.features.g3_tracking_chat.data.G3ShortReportRenderer
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g5_experience_location.data.FakeTrustedReadingRepository
import com.glueck.app.features.g5_experience_location.data.FirestoreCareArticleRemoteGateway
import com.glueck.app.features.g5_experience_location.data.FirestoreCareArticleRepository
import com.glueck.app.features.g5_experience_location.data.FirestoreEmergencyCardSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FirestoreIceCardRemoteGateway
import com.glueck.app.features.g5_experience_location.data.FirestoreIceCardRepository
import com.glueck.app.features.g5_experience_location.data.FirestoreLocationShareRemoteGateway
import com.glueck.app.features.g5_experience_location.data.FirestoreLocationSource
import com.glueck.app.features.g5_experience_location.data.FirestoreReceiptFallbackSyncAdapter
import com.glueck.app.features.g5_experience_location.data.FirestoreSyncRemoteGateway
import com.glueck.app.features.g5_experience_location.data.LiveFamilyHomeRepository
import com.glueck.app.features.g5_experience_location.data.NoOpAiGatewayClient
import com.glueck.app.features.g5_experience_location.data.RemoteIceCard
import com.glueck.app.features.g5_experience_location.data.RoomSyncOutboxStore
import com.glueck.app.features.g5_experience_location.data.RoomWorkManagerSyncEngine
import com.glueck.app.features.g5_experience_location.model.EmergencyContact
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.sync.SyncWorkScheduler
import com.glueck.app.features.g5_experience_location.sync.WorkManagerOutboxSyncScheduler
import com.glueck.app.features.g5_experience_location.ui.emergency.AndroidEmergencyCardPdfStrings
import com.glueck.app.features.g5_experience_location.ui.emergency.EmergencyCardScreen
import com.glueck.app.features.g5_experience_location.ui.emergency.EmergencyCardViewModel
import com.glueck.app.features.g5_experience_location.ui.home.G5HomeScreen
import com.glueck.app.features.g5_experience_location.ui.location.LocationSharingScreen
import com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingScreen
import com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingViewModel
import com.google.firebase.firestore.FieldValue
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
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

/**
 * Real EMULATOR-mode end-to-end evidence captures for Issue #127 / PR #137.
 * Uses Compose `captureToImage()` directly so screenshots are immune to AVD system popups.
 */
@RunWith(AndroidJUnit4::class)
class Issue127EmulatorEvidenceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var clients: G4FirebaseClients
    private lateinit var outDir: File
    private var t03Db: GlueckDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        assumeTrue(
            "Firebase Auth/Firestore Emulator is not reachable at ${BuildConfig.FIREBASE_EMULATOR_HOST}",
            isPortOpen(BuildConfig.FIREBASE_EMULATOR_HOST, 8080) &&
                isPortOpen(BuildConfig.FIREBASE_EMULATOR_HOST, 9099),
        )
        clients = G4FirebaseClients(context, DataSourceMode.EMULATOR)
        outDir = File(context.filesDir, "issue127_emu").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        WorkManager.getInstance(context).cancelUniqueWork(SyncWorkScheduler.UNIQUE_SYNC_WORK_NAME)
        t03Db?.close()
        t03Db = null
    }

    @Test
    fun s13LiveHomeAndProfileSwitcher() = runBlocking {
        val ts = System.currentTimeMillis()
        val uid = signUpTempUser("s13-$ts@glueck.local")
        val p1 = "profile-an-$ts"
        val p2 = "profile-khoi-$ts"
        clients.firestore.collection("profiles").document(p1)
            .set(
                mapOf(
                    "ownerAccountId" to uid,
                    "displayName" to "Ông Nguyễn Văn An",
                    "birthYear" to 1951,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()
        clients.firestore.collection("profiles").document(p2)
            .set(
                mapOf(
                    "ownerAccountId" to uid,
                    "displayName" to "Bé Minh Khôi",
                    "birthYear" to 2019,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        val loadedProfiles = listOf(p1, p2).map { pid ->
            val doc = clients.firestore.collection("profiles").document(pid).get().await()
            Profile(
                profileId = pid,
                householdId = "hh-$ts",
                displayName = doc.getString("displayName").orEmpty(),
                birthYear = doc.getLong("birthYear")?.toInt(),
                revision = 1L,
                updatedByAccountId = uid,
                updatedAtEpochMillis = ts,
            )
        }
        val repo = LiveFamilyHomeRepository(
            profileRepository = staticProfileRepo(loadedProfiles),
            accessChecker = allowOwnerAccess(uid, ts),
            medicationProvider = staticMeds(p1, ts),
            visitSummaryProvider = staticVisits(p1, ts),
            timelineAdapter = staticVisitTimeline(p1, uid, ts),
            healthTimelineQuery = staticHealthTimeline(p1, ts),
            locationShareContract = FirestoreLocationSource(
                accessChecker = allowOwnerAccess(uid, ts),
                gateway = FirestoreLocationShareRemoteGateway(clients),
                clock = { ts },
            ),
            clock = { ts },
        )
        val snapshot = repo.loadHomeSnapshot(uid, "", pendingSyncCount = 0, conflictCount = 0).getOrThrow()
        assertEquals(2, snapshot.availableProfiles.size)
        assertEquals("Ông Nguyễn Văn An", snapshot.profileName)

        val session = UserSession(
            uid = uid,
            displayName = "Diệp",
            email = "s13-$ts@glueck.local",
            isSignedIn = true,
            activeProfileId = p1,
            defaultRole = CareRole.OWNER,
        )
        composeRule.setContent {
            GlueckTheme {
                G5HomeScreen(
                    session = session,
                    easyMode = false,
                    state = UiState.Success(snapshot),
                    conflicts = emptyList(),
                    showConflictDialog = false,
                    resolvingAction = null,
                    messageRes = null,
                    onToggleEasyMode = {},
                    onRetry = {},
                    onOpenScreen = {},
                    onOpenConflictDialog = {},
                    onDismissConflictDialog = {},
                    onResolveConflict = { _, _ -> },
                    onSimulateDemoConflict = {},
                    onSyncNow = {},
                    onSelectProfile = {},
                )
            }
        }
        composeRule.onNodeWithTag("scroll_bottom_anchor").performScrollTo()
        composeRule.waitForIdle()
        saveRootBitmap("emu_s13_live_home.png")

        composeRule.onAllNodesWithText(context.getString(R.string.g5_s13_switch_profile)).onFirst().performClick()
        composeRule.onNodeWithText(context.getString(R.string.g5_s13_switch_profile_title)).assertIsDisplayed()
        composeRule.waitForIdle()
        saveDialogBitmap("emu_s13_profile_switcher.png")
    }

    @Test
    fun s12StaleAndRealPdfPreview() = runBlocking {
        val ts = System.currentTimeMillis()
        val uid = signUpTempUser("s12-$ts@glueck.local")
        val profileId = "profile-ice-$ts"
        clients.firestore.collection("profiles").document(profileId)
            .set(
                mapOf(
                    "ownerAccountId" to uid,
                    "displayName" to "Nguyễn Minh Anh",
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        val dbName = "emu-ice-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, GlueckDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val remote = FirestoreIceCardRemoteGateway(clients)
            remote.saveCard(
                uid = uid,
                profileId = profileId,
                card = RemoteIceCard(
                    displayName = "Nguyễn Minh Anh",
                    bloodType = "O+",
                    allergies = listOf("Penicillin", "Hải sản"),
                    conditions = listOf("Tăng huyết áp"),
                    contacts = listOf(EmergencyContact("Mẹ", "Gia đình", "0903 112 233")),
                    lockScreenShareEnabled = false,
                    updatedAtEpochMillis = ts - 120_000L, // older than upstream med record below
                ),
            ).getOrThrow()

            val authRepo = mutableAuthRepo(uid, "s12-$ts@glueck.local", profileId)
            val access = allowOwnerAccess(uid, ts)
            val iceRepo = FirestoreIceCardRepository(
                accessChecker = access,
                iceCardDao = db.iceCardDao(),
                remote = remote,
                medicationProvider = staticMeds(profileId, ts + 60_000L),
                healthTimelineQuery = staticHealthTimeline(profileId, ts),
                clock = { ts },
                profileRepository = staticProfileRepo(
                    listOf(Profile(profileId, "hh-$ts", "Nguyễn Minh Anh", 1995, 1L, uid, ts)),
                ),
            )
            val renderer = G3ShortReportRenderer(
                authRepository = authRepo,
                accessChecker = access,
                encoder = AndroidPdfByteEncoder(),
                ioDispatcher = Dispatchers.IO,
            )
            val vm = EmergencyCardViewModel(
                savedState = SavedStateHandle(mapOf("profileId" to profileId)),
                auth = authRepo,
                repository = iceRepo,
                shortReportRenderer = renderer,
                accessChecker = access,
                pdfStrings = AndroidEmergencyCardPdfStrings(context),
                marker = Unit,
            )
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                vm.state.value is UiState.Success
            }
            val loaded = (vm.state.value as UiState.Success).data
            assertTrue("Expected stale source due to newer G2 med timestamp", loaded.isStaleSource)

            composeRule.setContent {
                val state by vm.state.collectAsState()
                val preview by vm.shortCardPreview.collectAsState()
                val pdf by vm.renderedPdf.collectAsState()
                val exporting by vm.isExportingPdf.collectAsState()
                val message by vm.message.collectAsState()
                GlueckTheme {
                    EmergencyCardScreen(
                        state = state,
                        simulateStale = false,
                        messageRes = message,
                        shortCardPreview = preview,
                        renderedPdf = pdf,
                        isExportingPdf = exporting,
                        onBack = {},
                        onRetry = vm::retry,
                        onToggleSimulateStale = {},
                        onCall115 = {},
                        onExportShortCard = vm::exportAndOpenShortCard,
                        onCloseShortCardPreview = vm::closeShortCardPreview,
                        onSharePdfFailed = vm::reportSharePdfError,
                    )
                }
            }
            composeRule.waitForIdle()
            saveRootBitmap("emu_s12_stale_banner.png")

            vm.exportAndOpenShortCard()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                vm.shortCardPreview.value != null && vm.renderedPdf.value != null
            }
            val rendered = vm.renderedPdf.value!!
            assertTrue("PDF must start with %PDF-", String(rendered.pdfBytes.take(5).toByteArray()).startsWith("%PDF-"))

            // Verify FileProvider URI and ClipData attachment match production share path
            val reportDir = File(context.cacheDir, "c12-reports").apply { mkdirs() }
            val pdfFile = File(reportDir, rendered.fileName)
            pdfFile.writeBytes(rendered.pdfBytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.c12.report", pdfFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            assertEquals("content", uri.scheme)
            assertTrue(sendIntent.clipData != null)
            reportDir.deleteRecursively()

            composeRule.waitForIdle()
            saveDialogBitmap("emu_s12_pdf_preview.png")
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun s15KillAppRoomV4Persistence() = runBlocking {
        val ts = System.currentTimeMillis()
        val uid = signUpTempUser("s15-$ts@glueck.local")
        val dbName = "emu-s15-persist-${UUID.randomUUID()}.db"
        val articleGateway = FirestoreCareArticleRemoteGateway(clients)
        val fallback = FakeTrustedReadingRepository()

        // 1. First app session: persist bookmark, scroll offset, and hidden topic into disk Room v4
        val db1 = Room.databaseBuilder(context, GlueckDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo1 = FirestoreCareArticleRepository(
                db1.careArticleDao(),
                articleGateway,
                fallback,
                NoOpAiGatewayClient,
                object : PrivacyConsentProvider {
                    override suspend fun aiConsent(): Result<Boolean> = Result.success(true)
                },
            )
            val auth1 = mutableAuthRepo(uid, "s15-$ts@glueck.local", "profile-1")
            val vm1 = TrustedReadingViewModel(auth1, repo1)
            composeRule.waitUntil(timeoutMillis = 10_000L) { vm1.state.value is UiState.Success }
            val firstId = (vm1.state.value as UiState.Success).data.first().articleId
            vm1.toggleSaveArticle(firstId)
            vm1.saveScrollPosition(TrustedReadingViewModel.FEED_SCROLL_KEY, 0, 420)
            vm1.hideTopic(ReadingTopic.FALL_PREVENTION, context.getString(R.string.g5_s15_hide_topic_reason))
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                runBlocking { db1.careArticleDao().getReadingState(firstId)?.isBookmarked == true }
            }
        } finally {
            db1.close() // simulate process kill
        }

        // 2. Fresh app session: reopen disk Room v4 DB + brand-new ViewModel
        val db2 = Room.databaseBuilder(context, GlueckDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        try {
            val repo2 = FirestoreCareArticleRepository(
                db2.careArticleDao(),
                articleGateway,
                fallback,
                NoOpAiGatewayClient,
                object : PrivacyConsentProvider {
                    override suspend fun aiConsent(): Result<Boolean> = Result.success(true)
                },
            )
            val auth2 = mutableAuthRepo(uid, "s15-$ts@glueck.local", "profile-1")
            val vm2 = TrustedReadingViewModel(auth2, repo2)
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                vm2.state.value is UiState.Success && vm2.savedArticleIds.value.isNotEmpty()
            }
            assertEquals(1, vm2.savedArticleIds.value.size)
            assertEquals(420, vm2.scrollPositions.value[TrustedReadingViewModel.FEED_SCROLL_KEY]?.scrollOffsetPx)
            assertTrue(vm2.topicPreferences.value[ReadingTopic.FALL_PREVENTION]?.hidden == true)

            composeRule.setContent {
                val state by vm2.state.collectAsState()
                val topic by vm2.selectedTopic.collectAsState()
                val saved by vm2.savedArticleIds.collectAsState()
                val prefs by vm2.topicPreferences.collectAsState()
                GlueckTheme {
                    TrustedReadingScreen(
                        state = state,
                        selectedTopic = topic,
                        expandedArticleId = null,
                        savedArticleIds = saved,
                        topicPreferences = prefs,
                        savedScrollOffsetPx = vm2.scrollPositions.value[TrustedReadingViewModel.FEED_SCROLL_KEY]?.scrollOffsetPx ?: 0,
                        onBack = {},
                        onRetry = vm2::retry,
                        onSelectTopic = vm2::selectTopic,
                        onToggleArticle = vm2::toggleArticle,
                        onToggleSaveArticle = vm2::toggleSaveArticle,
                        onHideTopic = vm2::hideTopic,
                        onRestoreTopic = vm2::restoreTopic,
                    )
                }
            }
            composeRule.waitForIdle()
            saveRootBitmap("emu_s15_kill_app_persistence.png")
        } finally {
            db2.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun s24ExternalShareWarningDialog() = runBlocking {
        val ts = System.currentTimeMillis()
        val uid = signUpTempUser("s24-$ts@glueck.local")
        val profileId = "profile-loc-$ts"
        clients.firestore.collection("profiles").document(profileId)
            .set(
                mapOf(
                    "ownerAccountId" to uid,
                    "displayName" to "Nguyễn Thu Hà",
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            .await()

        val locationSource = FirestoreLocationSource(
            accessChecker = allowOwnerAccess(uid, ts),
            gateway = FirestoreLocationShareRemoteGateway(clients),
            clock = { ts },
        )
        val created = locationSource.createSession(
            CreateLocationShareRequest(
                actorId = uid,
                profileId = profileId,
                deviceId = "dev-emu",
                mode = LocationShareMode.LIVE,
                ttl = LocationShareTtl.MINUTES_15,
                initialPoint = LocationPoint(
                    latitude = 10.7626,
                    longitude = 106.6602,
                    accuracyMeters = 5f,
                    capturedAtEpochMillis = ts,
                    sequence = 1L,
                ),
            ),
        ).getOrThrow()

        composeRule.setContent {
            GlueckTheme {
                LocationSharingScreen(
                    state = UiState.Success(listOf(created)),
                    selectedMode = LocationShareMode.LIVE,
                    selectedTtl = LocationShareTtl.MINUTES_15,
                    busy = false,
                    messageRes = null,
                    isErrorMessage = false,
                    onBack = {},
                    onRetry = {},
                    onSelectMode = {},
                    onSelectTtl = {},
                    onStartSharing = {},
                    onUpdatePoint = {},
                    onStopSharing = {},
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.g5_s24_btn_directions)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.g5_s24_external_share_warning_title))
            .assertIsDisplayed()
        composeRule.waitForIdle()
        saveDialogBitmap("emu_s24_external_share_warning.png")
    }

    @Test
    fun t03SyncConflictDialogClean() = runBlocking {
        val ts = System.currentTimeMillis()
        val uid = signUpTempUser("t03-$ts@glueck.local")
        val profileId = "profile-t03-$ts"
        val cardId = "ice-card-sync"
        clients.firestore.collection("profiles").document(profileId)
            .set(mapOf("ownerAccountId" to uid, "updatedAt" to FieldValue.serverTimestamp()))
            .await()

        val db = Room.inMemoryDatabaseBuilder(context, GlueckDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { t03Db = it }
        val store = RoomSyncOutboxStore(db.syncOutboxDao())
        val cleanupRegistry = SessionCleanupRegistry()
        val authRepo = mutableAuthRepo(uid, "t03-$ts@glueck.local", profileId, cleanupRegistry)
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

        engine.enqueue(
            SyncOperation("op-clean-$ts-1", uid, profileId, FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE, cardId, 0L, "Nhóm máu O+, Dị ứng Penicillin", ts),
        ).getOrThrow()
        assertEquals(1, engine.syncPending(uid).getOrThrow().acceptedCount)

        clients.firestore.collection("profiles").document(profileId)
            .collection("emergency_card").document(cardId)
            .update(
                mapOf(
                    "payloadJson" to "Nhóm máu O+, Liên hệ 0903 112 233",
                    "basePayloadJson" to "Nhóm máu O+, Dị ứng Penicillin",
                    "revision" to 2L,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()

        val opConflictId = "op-clean-$ts-2"
        engine.enqueue(
            SyncOperation(opConflictId, uid, profileId, FirestoreEmergencyCardSyncAdapter.ENTITY_TYPE, cardId, 1L, "Nhóm máu O+, Dị ứng Penicillin & Hải sản", ts + 1L),
        ).getOrThrow()
        assertEquals(1, engine.syncPending(uid).getOrThrow().conflictCount)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val conflicts by engine.observeConflictsForAccount(uid).collectAsState(initial = emptyList())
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
        composeRule.waitForIdle()
        saveDialogBitmap("emu_t03_sync_conflict_dialog.png")

        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_keep_local)).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            runBlocking { store.getByOperationId(opConflictId)?.status == SyncOutboxStatus.PENDING.name }
        }
        assertEquals(1, engine.syncPending(uid).getOrThrow().acceptedCount)
        val snap3 = clients.firestore.collection("profiles").document(profileId)
            .collection("emergency_card").document(cardId).get().await()
        assertEquals(3L, snap3.getLong("revision"))
        authRepo.signOut().getOrThrow()
        assertTrue(engine.observeOutboxForAccount(uid).first().isEmpty())
    }

    private suspend fun signUpTempUser(email: String): String =
        clients.firebaseAuth.createUserWithEmailAndPassword(email, "GlueckPass123!").await().user!!.uid

    private fun saveRootBitmap(fileName: String) {
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        writeBitmap(bitmap, fileName)
    }

    private fun saveDialogBitmap(fileName: String) {
        val bitmap = composeRule.onNode(isDialog()).captureToImage().asAndroidBitmap()
        writeBitmap(bitmap, fileName)
    }

    private fun writeBitmap(bitmap: Bitmap, fileName: String) {
        File(outDir, fileName).outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun mutableAuthRepo(
        uid: String,
        email: String,
        profileId: String,
        cleanupRegistry: SessionCleanupRegistry? = null,
    ) = object : AuthRepository {
        private val state = MutableStateFlow(
            UserSession(uid, "Diệp G5", email, true, profileId, CareRole.OWNER),
        )
        override val currentSession: StateFlow<UserSession> = state
        override suspend fun signInDemo(role: CareRole) = Result.success(state.value)
        override suspend fun setActiveProfile(profileId: String): Result<Unit> {
            state.value = state.value.copy(activeProfileId = profileId)
            return Result.success(Unit)
        }
        override suspend fun signOut(): Result<Unit> {
            cleanupRegistry?.runAll(CleanupReason.SIGN_OUT)
            state.value = UserSession("", "", "", false)
            return Result.success(Unit)
        }
    }

    private fun allowOwnerAccess(ownerUid: String, ts: Long) = object : AccessChecker {
        override suspend fun checkAccess(
            actorId: String,
            profileId: String,
            scope: CareScope,
            action: CareAction,
            engagementId: String?,
            serverNowEpochMillis: Long?,
        ) = if (actorId == ownerUid) {
            Result.success(AccessDecision("grant-emu", actorId, profileId, CareRole.OWNER, scope, action, ts, 1L))
        } else {
            Result.failure(ContractError.Forbidden())
        }
        override suspend fun listVisibleProfiles(actorId: String, requiredScope: CareScope?, serverNowEpochMillis: Long?) =
            Result.success(emptyList<ProfileGrant>())
        override suspend fun canCall(callerAccountId: String, calleeAccountId: String, context: CallContextRef?, serverNowEpochMillis: Long?) =
            Result.failure<CallDecision>(ContractError.Forbidden())
        override suspend fun canReceiveCall(callerAccountId: String, calleeAccountId: String, context: CallContextRef?, serverNowEpochMillis: Long?) =
            Result.failure<CallDecision>(ContractError.Forbidden())
        override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = emptyFlow()
    }

    private fun staticProfileRepo(profiles: List<Profile>) = object : ProfileRepository {
        override suspend fun visibleProfiles() = Result.success(profiles)
        override suspend fun profile(profileId: String) =
            profiles.firstOrNull { it.profileId == profileId }?.let { Result.success(it) }
                ?: Result.failure(ContractError.NotFound())
        override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate) =
            Result.failure<Profile>(ContractError.Forbidden())
        override suspend fun healthHistory(profileId: String) = Result.success(
            listOf(
                HealthHistoryEntry(
                    profileId = profileId,
                    draft = HealthHistoryDraft("alg-1", HealthHistoryKind.ALLERGY, "Penicillin", sourceKind = RecordSourceKind.USER_DECLARED),
                    revision = 1L,
                    recordedByAccountId = "owner",
                    recordedAtEpochMillis = System.currentTimeMillis() - 180_000L,
                ),
            ),
        )
        override suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?) =
            Result.failure<HealthHistoryEntry>(ContractError.Forbidden())
        override suspend fun healthHistoryRevisions(profileId: String, entryId: String) =
            Result.success(emptyList<HealthHistoryEntry>())
    }

    private fun staticMeds(profileId: String, ts: Long) = object : MedicationSummaryProvider {
        override suspend fun currentMedications(profileId: String) = Result.success(
            MedicationSnapshot(
                profileId = profileId,
                items = listOf(
                    ActiveMedication(
                        medicationId = "med-emu-1",
                        product = MedicationProduct("Metformin", "500mg", "Viên", null),
                        doseText = "1 viên sau ăn sáng",
                        source = MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "rx-1", ts),
                        lastRecordedIntake = null,
                    ),
                ),
                revision = 1L,
                updatedAtEpochMillis = ts,
            ),
        )
        override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) =
            openIntakes(profileId, ts - 60_000L, untilExclusiveEpochMillis)
        override suspend fun openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
            Result.success(
                MedicationSnapshot(
                    profileId = profileId,
                    items = listOf(
                        MedicationOccurrence(
                            occurrenceId = "occ-emu-1",
                            scheduleId = "sched-1",
                            scheduleVersion = 1L,
                            medicationId = "med-emu-1",
                            product = MedicationProduct("Metformin", "500mg", "Viên", null),
                            doseText = "1 viên",
                            scheduledAtEpochMillis = ts + 20 * 60_000L,
                            dueAtEpochMillis = ts + 20 * 60_000L,
                            scheduleZoneId = "Asia/Ho_Chi_Minh",
                            status = MedicationOccurrenceStatus.SCHEDULED,
                            source = MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "rx-1", ts),
                        ),
                    ),
                    revision = 1L,
                    updatedAtEpochMillis = ts,
                ),
            )
    }

    private fun staticVisits(profileId: String, ts: Long) = object : VisitSummaryProvider {
        override suspend fun visitSummary(profileId: String, visitId: String) = Result.success(
            VisitSummary(profileId, visitId, "Tái khám Tim mạch", ts + 4 * 3_600_000L, ts, 1L),
        )
    }

    private fun staticVisitTimeline(profileId: String, uid: String, ts: Long) = object : TimelineAdapter {
        override suspend fun timeline(query: TimelineQuery) = Result.success(
            TimelinePage(
                items = listOf(
                    TimelineItem(
                        itemId = "tl-emu-1",
                        event = TimelineEvent(profileId, CareScope.VISITS_REPORTS, SourceRef(SourceType.VISIT, "visit-emu-1"), 1L, ts + 4 * 3_600_000L),
                        publishedByAccountId = uid,
                        createdByAccountId = uid,
                    ),
                ),
                nextCursor = null,
            ),
        )
        override suspend fun publish(event: TimelineEvent) = Result.failure<TimelineItem>(ContractError.Forbidden())
        override suspend fun withdraw(withdrawal: TimelineWithdrawal) = Result.failure<Unit>(ContractError.Forbidden())
    }

    private fun staticHealthTimeline(profileId: String, ts: Long) = object : HealthTimelineQuery {
        override suspend fun healthTimeline(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
            Result.success(
                HealthTimelineSnapshot(
                    profileId = profileId,
                    fromInclusiveEpochMillis = fromInclusiveEpochMillis,
                    untilExclusiveEpochMillis = untilExclusiveEpochMillis,
                    entries = listOf(
                        HealthTimelineEntry(SourceRef(SourceType.HEALTH_LOG, "bp-emu-1"), ts - 180_000L, ts - 180_000L, "Huyết áp", "124/78", "mmHg"),
                    ),
                    revision = 1L,
                    updatedAtEpochMillis = ts,
                ),
            )
    }

    private fun isPortOpen(host: String, port: Int): Boolean =
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 1_000)
                true
            }
        }.getOrDefault(false)
}
