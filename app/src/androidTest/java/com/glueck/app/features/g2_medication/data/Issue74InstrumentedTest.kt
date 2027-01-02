package com.glueck.app.features.g2_medication.data

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.os.Process
import android.os.ParcelFileDescriptor
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityNodeInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.features.g2_medication.ui.G2Page
import com.glueck.app.features.g2_medication.ui.ImportActions
import com.glueck.app.features.g2_medication.ui.MedicationImportContent
import com.glueck.app.features.g2_medication.ui.S04ReminderPermissions
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.glueck.app.MainActivity
import com.glueck.app.core.notification.openReminder
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.BuildConfig
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DavMedicationSource
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.LocalReminderScheduler
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import com.glueck.app.core.contracts.ReminderReconcileResult
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.notification.ReminderAlarm
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.ui.MedicationImportViewModel
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import dagger.hilt.android.EntryPointAccessors
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Issue74InstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val entry by lazy { EntryPointAccessors.fromApplication(context, Issue74EntryPoint::class.java) }

    @Test
    fun davPhaseProfileIncludesPreparationAndColdTotal() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("issue74") == "true")
        withContext(Dispatchers.IO) {
            val rows = List(5) { sample ->
                val phases = mutableMapOf<String, Long>()
                val start = System.nanoTime()
                val dao = DavCatalogDao(context.filesDir.resolve("dav_catalog.sqlite"),
                    context.filesDir.resolve("dav_catalog.sqlite.sha256")) { stage, nanos ->
                    phases[stage] = phases.getOrDefault(stage, 0L) + nanos
                }
                val prepareStart = System.nanoTime()
                dao.prepare()
                val prepareNs = System.nanoTime() - prepareStart
                val searchStart = System.nanoTime()
                assertEquals(23235L, dao.search("cefixime 200mg").first().sourceId)
                val searchNs = System.nanoTime() - searchStart
                val totalNs = System.nanoTime() - start
                org.json.JSONObject().apply {
                    put("sample", sample)
                    put("prepareMs", prepareNs / 1_000_000.0)
                    put("searchAfterPrepareMs", searchNs / 1_000_000.0)
                    put("coldTotalMs", totalNs / 1_000_000.0)
                    phases.forEach { (stage, nanos) -> put(stage + "Ms", nanos / 1_000_000.0) }
                }
            }
            suspend fun sharedLookup(): Double {
                val start = System.nanoTime()
                entry.dav().prepare()
                assertEquals(23235L, entry.dav().searchTopFive("cefixime 200mg").first().sourceId)
                return (System.nanoTime() - start) / 1_000_000.0
            }
            val sharedFirst = sharedLookup()
            val sharedWarm = List(5) { sharedLookup() }
            val profile = org.json.JSONObject().put("samples", org.json.JSONArray(rows))
                .put("sharedFirstPrepareAndSearchMs", sharedFirst)
                .put("sharedWarmPrepareAndSearchMs", org.json.JSONArray(sharedWarm))
                .put("osCachePreserved", true).put("thresholdMs", 50)
            val name = if (InstrumentationRegistry.getArguments().getString("davProfile") == "baseline")
                "issue74-dav-phases-baseline.json" else "issue74-dav-phases-final.json"
            context.cacheDir.resolve(name).writeText(profile.toString())
            android.util.Log.i("Issue74Acceptance", "DAV phases " + profile.toString())
        }
    }

    @Test
    fun davColdAndWarmAcceptanceSample() = runBlocking<Unit> {
        assumeTrue(InstrumentationRegistry.getArguments().getString("issue74") == "true")
        val query = "cefixime 200mg"
        val cold = List(3) {
            val dao = com.glueck.app.features.g2_medication.di.G2DiModule.provideDavCatalogDao(context)
            val start = System.nanoTime()
            assertEquals(23235L, withContext(Dispatchers.IO) { dao.search(query).first().sourceId })
            (System.nanoTime() - start) / 1_000_000.0
        }
        val dao = com.glueck.app.features.g2_medication.di.G2DiModule.provideDavCatalogDao(context)
        withContext(Dispatchers.IO) { dao.prepare() }
        val warm = List(5) {
            val start = System.nanoTime()
            assertEquals(23235L, withContext(Dispatchers.IO) { dao.search(query).first().sourceId })
            (System.nanoTime() - start) / 1_000_000.0
        }
        android.util.Log.i("Issue74Acceptance", "DAV coldIncludesVerificationMs=$cold warmMs=$warm")
    }

    @Test
    fun bootDispatcherAndSharingRevocationRestoreOnlyOwnedSavedReminders() = runBlocking {
        withOwner { profile, _ ->
            val product = MedicationProduct("Synthetic recovery fixture", null, null, null)
            val repository = entry.repository()
            entry.store().saveImport(MedicationImport("boot-rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
            val id = "boot-" + UUID.randomUUID()
            repository.createIntake(profile, ScheduleInput(id, "boot-rx", System.currentTimeMillis() + 300_000L, null, null))
            val alarm = requireReminder(id)
            val source = com.glueck.app.features.g2_medication.di.G2ReminderDiModule.provideLocalReminderStore(context)
            val restored = AndroidLocalReminderScheduler(source,
                com.glueck.app.core.notification.AndroidReminderAlarms(context,
                    com.glueck.app.core.notification.AndroidExactAlarmPermission(context)),
                owner = G2ReminderOwner(context, entry.auth()))
            assertTrue(restored.scheduledReminders.value.isEmpty())
            com.glueck.app.core.notification.ReminderReconcileDispatcher(source, restored).dispatch(
                com.glueck.app.core.notification.ReminderReceiverKind.BOOT, "android.intent.action.BOOT_COMPLETED",
            ).getOrThrow()
            assertTrue(restored.scheduledReminders.value.any {
                it.scheduleId == alarm.scheduleId && it.scheduleVersion == alarm.scheduleVersion &&
                    it.reminder.triggerAtEpochMillis == alarm.triggerAtEpochMillis && !it.isSimulated
            })
            restored.revokeSharing(alarm.scheduleId)
            assertTrue(source.currentSchedules().getOrThrow().none { it.scheduleId == alarm.scheduleId })
            val operation = android.app.PendingIntent.getBroadcast(context, 0,
                com.glueck.app.core.notification.reminderIntent(context, alarm.scheduleId, alarm.occurrenceId),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_NO_CREATE)
            assertNull(operation)
            assertNull(entry.reminderSessions().target(alarm))
        }
    }

    @Test
    fun c03ImageOcrDavExplicitConfirmationPersistsChosenSource() = runBlocking {
        withOwner { profile, _ ->
            val vm = importer(profile)
            val sample = evidenceImage("1. Cefixime 200mg\n2. Cefixime 200mg\n3. Non-medical item")
            val cancelled = AtomicReference<Uri?>()
            val registry = photoContract { contract, input ->
                assertTrue(contract is ActivityResultContracts.TakePicture)
                val uri = input as Uri
                val resolver = context.contentResolver
                if (cancelled.compareAndSet(null, uri)) {
                    false
                } else {
                    requireNotNull(resolver.openOutputStream(uri)).use { output -> sample.content.open().use { it.copyTo(output) } }
                    true
                }
            }
            compose.setContent {
                val form by vm.form.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
                    GlueckTheme {
                        G2Page(R.string.screen_s03_title, onBack = null) {
                            MedicationImportContent(form, importActions(vm))
                        }
                    }
                }
            }
            awaitCondition { vm.form.value.catalog is UiState.Success }
            click(context.getString(R.string.g2_take_photo))
            awaitCondition {
                cancelled.get()?.let { uri ->
                    runCatching { context.contentResolver.openInputStream(uri)?.close() }.isFailure
                } == true
            }
            assertTrue(vm.form.value.lines.isEmpty())
            click(context.getString(R.string.g2_take_photo))
            awaitCondition { vm.form.value.lines.size == 3 || vm.form.value.ocr is UiState.Error }
            val lines = vm.form.value.lines
            assertEquals(3, lines.size)
            assertNotNull(vm.form.value.preview)
            assertTrue(lines[0].text.contains("Cefixime", ignoreCase = true))
            assertTrue(lines[1].text.contains("Cefixime", ignoreCase = true))

            val chosenProducts = lines.take(2).mapIndexed { index, line ->
                click(line.text)
                awaitCondition { vm.form.value.lookup is UiState.Success }
                val picks = (vm.form.value.lookup as UiState.Success).data
                val chosen = picks.first { it.medicineName == "Cefixime 200mg" }
                assertEquals(index, entry.store().prescriptions(profile).size)
                if (index == 0 && InstrumentationRegistry.getArguments().getString("issue74Artifacts") == "true") {
                    val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                    context.cacheDir.resolve("issue74-c03-ac1.png").outputStream().use {
                        check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                    screenshot.recycle()
                }
                click(context.getString(R.string.g2_select_dav, chosen.medicineName))
                click(context.getString(R.string.g2_confirm_import))
                awaitCondition { vm.form.value.saved?.lineId == line.id || vm.form.value.errorRes != null }
                val saved = requireNotNull(vm.form.value.saved)
                assertEquals(line.id, saved.lineId)
                assertEquals(chosen.toMedicationProduct(), saved.product)
                saved
            }
            click(lines[2].text)
            click(context.getString(R.string.g2_skip_ocr_line))
            val persisted = entry.store().prescriptions(profile).associateBy { it.id }
            assertEquals(2, persisted.size)
            val evidence = requireNotNull(chosenProducts[0].evidence)
            chosenProducts.forEach { saved ->
                assertEquals(saved.product, persisted.getValue(saved.id).product)
                assertEquals(evidence, persisted.getValue(saved.id).evidence)
            }
            assertEquals(2, entry.documents().document(evidence.documentId).getOrThrow().links.size)

            val reopened = importer(profile)
            awaitCondition { reopened.form.value.catalog is UiState.Success }
            withContext(Dispatchers.Main) { reopened.pickAttachment(sample) }
            awaitCondition { reopened.form.value.lines.size == 3 }
            withContext(Dispatchers.Main) { reopened.useOcrLine(1) }
            awaitCondition { reopened.form.value.lookup is UiState.Success }
            val dav = (reopened.form.value.lookup as UiState.Success).data.first { it.medicineName == "Cefixime 200mg" }
            withContext(Dispatchers.Main) { reopened.select(dav); reopened.save() }
            awaitCondition { reopened.form.value.saved != null || reopened.form.value.errorRes != null }
            assertEquals(chosenProducts[0].id, reopened.form.value.saved?.id)
            assertEquals(persisted, entry.store().prescriptions(profile).associateBy { it.id })
            assertTrue(entry.store().intakes(profile).isEmpty())
            assertTrue(entry.medication().currentMedications(profile).getOrThrow().items.isEmpty())
        }
    }

    @Test
    fun c03RotatedPhotoPickerImageSurvivesUriReleaseAndOnlyCreatesReceiptDraft() = runBlocking {
        withOwner { profile, household ->
            val vm = importer(profile)
            val camera = entry.cameraFiles()
            val (token, uri) = camera.create()
            try {
                rotatedJpeg(uri)
                val registry = photoContract { contract, _ ->
                    assertTrue(contract is ActivityResultContracts.PickVisualMedia)
                    uri
                }
                compose.setContent {
                    val form by vm.form.collectAsStateWithLifecycle()
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
                        GlueckTheme(easyMode = true) {
                            G2Page(R.string.screen_s03_title, onBack = null) {
                                MedicationImportContent(form, importActions(vm))
                            }
                        }
                    }
                }
                awaitCondition { vm.form.value.catalog is UiState.Success }
                compose.onNode(hasContentDescription(context.getString(R.string.g2_manual_entry))).performScrollTo().performClick()
                click(context.getString(R.string.g2_receipt))
                withContext(Dispatchers.Main) { vm.setHousehold(household) }
                click(context.getString(R.string.g2_choose_photo))
                awaitCondition { vm.form.value.lines.isNotEmpty() || vm.form.value.ocr is UiState.Error }
                val line = vm.form.value.lines.single()
                assertTrue(line.text.contains("Cefixime", ignoreCase = true))
                val preview = requireNotNull(vm.form.value.preview)
                assertTrue(preview.width > preview.height)
                camera.discard(token)
                click(line.text)
                awaitCondition { vm.form.value.lookup is UiState.Success }
                val chosen = (vm.form.value.lookup as UiState.Success).data.first { it.medicineName == "Cefixime 200mg" }
                click(context.getString(R.string.g2_select_dav, chosen.medicineName))
                click(context.getString(R.string.g2_confirm_import))
                awaitCondition { vm.form.value.saved != null || vm.form.value.errorRes != null }
                val saved = requireNotNull(vm.form.value.saved)
                assertNotNull(saved.evidence)
                assertEquals(ImportKind.RECEIPT, saved.kind)
                assertEquals(saved.id, entry.store().purchaseDrafts(household).single().id)
                assertEquals(chosen.toMedicationProduct(), entry.store().purchaseDrafts(household).single().product)
                assertTrue(entry.store().lots(household).isEmpty())
                assertTrue(entry.store().prescriptions(profile).isEmpty())
                assertTrue(entry.store().intakes(profile).isEmpty())
                assertTrue(entry.medication().currentMedications(profile).getOrThrow().items.isEmpty())
            } finally {
                camera.discard(token)
            }
        }
    }

    private suspend fun importer(profile: String) = withContext(Dispatchers.Main) {
        MedicationImportViewModel(
            SavedStateHandle(mapOf("profileId" to profile)), entry.access(), entry.pendingWrites(),
            entry.dav(), entry.ocr(), entry.cameraFiles(), entry.viewer(),
        )
    }

    private fun importActions(vm: MedicationImportViewModel) = ImportActions(
        kind = vm::setKind, chooseLine = vm::useOcrLine, skipLine = vm::skipOcrLine, select = vm::select, save = vm::save,
        startCamera = vm::startCamera, cameraResult = vm::cameraResult, cameraFailed = vm::cameraFailed,
        attach = vm::pickAttachment, household = vm::setHousehold,
    )

    /** Provides a synthetic external activity result while keeping FileProvider, decoding and ML Kit real. */
    private fun photoContract(receive: (ActivityResultContract<*, *>, Any?) -> Any) =
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
                ) {
                    Handler(Looper.getMainLooper()).post { dispatchResult(requestCode, receive(contract, input)) }
                }
            }
        }

    private fun rotatedJpeg(uri: Uri) {
        val bytes = evidenceImage("Cefixime 200mg").content.open().use { it.readBytes() }
        val upright = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val sideways = Bitmap.createBitmap(upright, 0, 0, upright.width, upright.height,
            Matrix().apply { setRotate(-90f) }, true)
        requireNotNull(context.contentResolver.openOutputStream(uri)).use { sideways.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        requireNotNull(context.contentResolver.openFileDescriptor(uri, "rw")).use { file ->
            ExifInterface(file.fileDescriptor).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
        }
        upright.recycle()
        sideways.recycle()
    }

    @Test
    fun c04c05RegistersAndPostsAlarmThenCommitsOneMovementForConcurrentConfirmations() = runBlocking {
        withOwner { profile, household ->
            clearEarlierTestReminders()
            val store = entry.store()
            val now = System.currentTimeMillis()
            val product = MedicationProduct("Synthetic inventory item", null, null, null)
            store.saveImport(MedicationImport("bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
            assertTrue(store.prescriptions(profile).isEmpty())
            assertTrue(store.intakes(profile).isEmpty())
            assertEquals("bill", store.purchaseDrafts(household).single().id)
            store.saveImport(MedicationImport("bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
            assertTrue(g2Result {
                store.saveImport(MedicationImport("bill", profile, ImportKind.PRESCRIPTION, product, null, null, false))
            }.exceptionOrNull() is ContractError.Conflict)
            val expiry = now + 86_400_000L
            val commands = entry.pendingWrites()
            val purchase = G2WriteCommand.Purchase("bill", BigDecimal("7.5"), "test unit", expiry, "AC2-BATCH")
            commands.submit(household, purchase)
            commands.submit(household, purchase.copy(quantity = BigDecimal("7.50")))
            assertTrue(store.purchaseDrafts(household).isEmpty())
            assertEquals("AC2-BATCH", store.lots(household).single().batchCode)
            store.saveImport(MedicationImport("rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
            commands.submit(profile, G2WriteCommand.Schedule(
                "rx", System.currentTimeMillis() + 17_000L, null,
                IntakeAllocation(household, "lot-bill", BigDecimal("1.25"), "test unit"),
            ))
            val row = store.intakes(profile).single()
            val alarm = requireReminder(row.occurrence.occurrenceId)
            assertTrue(entry.medication().currentMedications(profile).getOrThrow().items.single().doseText == null)
            shellOutput("input keyevent KEYCODE_HOME")
            val isHome = withTimeoutOrNull(10_000L) {
                awaitCondition {
                    shellOutput("dumpsys activity activities").lineSequence().any {
                        ("topResumedActivity" in it || "mResumedActivity" in it) && "launcher" in it.lowercase()
                    }
                }
                true
            }
            assertEquals("Launcher must be foreground before the alarm", true, isHome)
            val notice = awaitNotification(alarm)
            val target = entry.reminderSessions().target(alarm)
            assertEquals(G2ReminderTarget(profile, row.occurrence.occurrenceId), target)
            shellOutput("cmd statusbar expand-notifications")
            val title = notice.notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString()
            val notification = awaitVisibleBounds(title, packageName = "com.android.systemui")
            captureArtifact("issue74-ac2-notification.png")
            shellOutput("input tap ${notification.centerX()} ${notification.centerY()}")
            val tappedNewReminder = withTimeoutOrNull(8_000L) {
                while (matchingNotice(alarm) != null) delay(150L)
                true
            }
            assertEquals("The notification for the scheduled occurrence must be the one opened", true, tappedNewReminder)

            val mainIntent = withTimeout(15_000L) {
                var activity: MainActivity? = null
                while (activity == null) {
                    activity = withContext(Dispatchers.Main) {
                        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                            .filterIsInstance<MainActivity>().singleOrNull()
                    }
                    if (activity == null) delay(150L)
                }
                val resumed = checkNotNull(activity)
                withContext(Dispatchers.Main) { resumed.intent.openReminder(context.packageName)?.alarm }
            }
            assertTrue("MainActivity must receive the exact reminder intent", mainIntent == alarm)
            assertTrue("The active session must still own the opened occurrence", entry.reminderSessions().target(alarm) == target)
            awaitVisibleBounds(context.getString(R.string.screen_s04_title), packageName = context.packageName)
            awaitVisibleBounds(context.getString(R.string.g2_reminder_opened), packageName = context.packageName)
            val confirm = awaitVisibleBounds(context.getString(R.string.g2_confirm_intake), packageName = context.packageName)
            shellOutput("input tap ${confirm.centerX()} ${confirm.centerY()}")
            awaitIntake(profile, row.occurrence.occurrenceId, MedicationOccurrenceStatus.RECORDED)
            val command = G2WriteCommand.Intake(row.occurrence.occurrenceId, row.occurrence.scheduleVersion, snooze = false)
            coroutineScope {
                listOf("different-request-a", "different-request-b").map { request ->
                    async { commands.submit(profile, command, request) }
                }.forEach { it.await() }
            }
            commands.submit(profile, command)
            val recorded = store.intakes(profile).single()
            assertEquals(StockPosting.POSTED, recorded.stockPosting)
            assertEquals(true, recorded.stockDeducted)
            assertEquals(BigDecimal("6.25"), entry.stock().stock(household).getOrThrow().items.single().availableQuantity)
            commands.submit(household, purchase)
            assertTrue(g2Result { commands.submit(household, purchase.copy(batchCode = "ANOTHER-LOT")) }
                .exceptionOrNull() is ContractError.Conflict)
            assertEquals(BigDecimal("6.25"), store.lots(household).single().quantity)
            withTimeout(15_000L) {
                while (commands.pending(profile, setOf(G2WriteKind.CONFIRM)) ||
                    entry.scheduler().scheduledReminders.value.any { it.scheduleId == alarm.scheduleId }
                ) delay(150L)
            }
            awaitVisibleBounds(context.getString(R.string.g2_lot_deducted), packageName = context.packageName)
            val retry = context.getString(R.string.g2_retry_pending)
            compose.waitUntil(timeoutMillis = 10_000L) {
                compose.onAllNodes(hasText(retry)).fetchSemanticsNodes().isEmpty()
            }
            captureArtifact("issue74-ac2-recorded.png")
            val movements = entry.firestore().collection("households").document(household)
                .collection("inventory").whereEqualTo(G2_KIND, MOVEMENT).get().await()
            assertEquals(1, movements.size())
            assertNull(entry.reminderSessions().target(alarm))
            assertTrue(entry.medication().openIntakes(profile, now, expiry).getOrThrow().items.isEmpty())
        }
    }

    @Test
    fun c04EditsSnoozesAndCancelsSavedOccurrenceWithAlarmRetry() = runBlocking {
        withOwner { profile, _ ->
            val androidScheduler = entry.scheduler()
            var alarmUnavailable = true
            val failing = object : LocalReminderScheduler by androidScheduler {
                override suspend fun reconcile(snapshot: ReminderScheduleSnapshot): Result<ReminderReconcileResult> =
                    if (alarmUnavailable) Result.failure(ContractError.Retryable()) else androidScheduler.reconcile(snapshot)
            }
            val store = entry.store()
            val repo = FirestoreG2Repository(store, G2SavedReminders(failing, androidScheduler::scope),
                entry.access(), G2Clock(), entry.timeline(), entry.receiptCopies())
            val product = MedicationProduct("Synthetic schedule", null, null, null)
            store.saveImport(MedicationImport("rx-edit", profile, ImportKind.PRESCRIPTION, product, null, null, false))
            val id = "schedule-edit-" + UUID.randomUUID()
            val initial = ScheduleInput(id, "rx-edit", System.currentTimeMillis() + 300_000L, null, null)
            repo.createIntake(profile, initial)
            val created = store.intake(profile, id).occurrence
            assertTrue(repo.today(profile).reminderError)
            assertTrue(androidScheduler.scheduledReminders.value.none { it.reminder.occurrenceId.endsWith("/$id") })

            alarmUnavailable = false
            assertFalse(repo.today(profile).reminderError)
            assertEquals(1L, requireReminder(id).scheduleVersion)
            val moved = initial.dueAt + 300_000L
            val edit = G2WriteCommand.ScheduleChange(id, 1L, moved, "Reviewed")
            repo.reviseIntake(profile, edit)
            repo.reviseIntake(profile, edit)
            repo.createIntake(profile, initial)
            val edited = store.intake(profile, id).occurrence
            assertEquals(created.occurrenceId, edited.occurrenceId)
            assertEquals(created.scheduleId, edited.scheduleId)
            assertEquals(SCHEDULE_ZONE, edited.scheduleZoneId)
            assertEquals(2L, edited.scheduleVersion)
            assertEquals(moved, edited.scheduledAtEpochMillis)
            assertEquals(moved, edited.dueAtEpochMillis)
            assertEquals("Reviewed", edited.doseText)
            assertEquals(moved, requireReminder(id).triggerAtEpochMillis)
            assertTrue(g2Result { repo.confirm(profile, id, 1L) }.exceptionOrNull() is ContractError.Conflict)
            assertTrue(g2Result { repo.reviseIntake(profile, edit.copy(scheduledAt = moved + 60_000L)) }
                .exceptionOrNull() is ContractError.Conflict)

            repo.snooze(profile, id, 2L)
            repo.snooze(profile, id, 2L)
            val snoozed = store.intake(profile, id).occurrence
            assertEquals(MedicationOccurrenceStatus.SNOOZED, snoozed.status)
            assertEquals(moved, snoozed.scheduledAtEpochMillis)
            assertEquals(moved + SNOOZE_MILLIS, snoozed.dueAtEpochMillis)
            assertEquals(snoozed.dueAtEpochMillis, requireReminder(id).triggerAtEpochMillis)
            val cancel = G2WriteCommand.ScheduleChange(id, 3L, null, null)
            alarmUnavailable = true
            repo.reviseIntake(profile, cancel)
            assertEquals(MedicationOccurrenceStatus.CANCELED, store.intake(profile, id).occurrence.status)
            assertEquals(3L, requireReminder(id).scheduleVersion)
            assertTrue(repo.today(profile).reminderError)
            alarmUnavailable = false
            assertFalse(repo.today(profile).reminderError)
            repo.reviseIntake(profile, cancel)
            assertTrue(androidScheduler.scheduledReminders.value.none { it.reminder.occurrenceId.endsWith("/$id") })
            assertEquals(4L, store.intake(profile, id).occurrence.scheduleVersion)
            assertTrue(entry.medication().currentMedications(profile).getOrThrow().items.isEmpty())
        }
    }

    @Test
    fun c04c05SeparateOccurrencesCompeteForLastUnitsOnFirestore() = runBlocking {
        withOwner { profile, household ->
            val store = entry.store()
            val repo = entry.repository()
            val product = MedicationProduct("Synthetic contested lot", null, null, null)
            store.saveImport(MedicationImport("race-bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
            store.saveImport(MedicationImport("race-rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
            val expiry = System.currentTimeMillis() + 86_400_000L
            assertTrue(g2Result { repo.postPurchase(household, "race-bill", BigDecimal.ONE, "", expiry, "RACE") }
                .exceptionOrNull() is ContractError.Conflict)
            repo.postPurchase(household, "race-bill", BigDecimal("1.25"), "unit", expiry, "RACE")
            val at = System.currentTimeMillis() + 180_000L
            val link = IntakeAllocation(household, "lot-race-bill", BigDecimal("1.25"), "unit")
            assertTrue(g2Result { repo.createIntake(profile, ScheduleInput("wrong-unit", "race-rx", at, null, link.copy(unit = "box"))) }
                .exceptionOrNull() is ContractError.Conflict)
            val ids = listOf("race-left", "race-right")
            ids.forEach { id -> repo.createIntake(profile, ScheduleInput(id, "race-rx", at, null, link)) }
            coroutineScope { ids.map { id -> async { repo.confirm(profile, id, 1L) } }.forEach { it.await() } }
            val rows = store.intakes(profile)
            assertEquals(2, rows.count { it.occurrence.status == MedicationOccurrenceStatus.RECORDED })
            assertEquals(setOf(StockPosting.PENDING, StockPosting.POSTED), rows.map { it.stockPosting }.toSet())
            assertEquals(1, countMovements(household))
            assertEquals(BigDecimal.ZERO, store.lots(household).single().quantity)
            repo.createIntake(profile, ScheduleInput("unlinked", "race-rx", at, null, null))
            repo.confirm(profile, "unlinked", 1L)
            assertEquals(StockPosting.UNLINKED, store.intake(profile, "unlinked").stockPosting)
            assertEquals(1, countMovements(household))
        }
    }

    @Test
    fun g2BindingsShareConfiguredFirestoreAndAuthentication() = runBlocking {
        withOwner { profile, _ ->
            val db = entry.firestore()
            val auth = FirebaseAuth.getInstance()
            assertSame(db, entry.firestore())
            assertSame(auth.app, db.app)
            assertEquals(auth.app.options.projectId, db.app.options.projectId)
            assertEquals(BuildConfig.FIREBASE_EMULATOR_HOST + ":8080", db.firestoreSettings.host)
            assertFalse(db.firestoreSettings.isSslEnabled)
            assertTrue(entry.repository() is FirestoreG2Repository)
            assertTrue(entry.medication() is FirestoreG2ReadApi)
            assertSame(entry.medication(), entry.stock())
            assertEquals(auth.currentUser!!.uid, db.collection("profiles").document(profile)
                .get(com.google.firebase.firestore.Source.SERVER).await().getString("ownerAccountId"))
            entry.store().saveImport(MedicationImport("di-rx", profile, ImportKind.PRESCRIPTION,
                MedicationProduct("Synthetic DI round trip", null, null, null), null, null, false))
            assertEquals("di-rx", entry.store().prescriptions(profile).single().id)
        }
    }

    @Test
    fun createIntakeRacesAndRechecksChangedOrExpiredLots() = runBlocking {
        withOwner { profile, household ->
            val store = entry.store()
            val product = MedicationProduct("Synthetic schedule transaction", null, null, null)
            store.saveImport(MedicationImport("tx-rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
            store.saveImport(MedicationImport("tx-bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
            store.postPurchase(household, "tx-bill", BigDecimal("2"), "unit", System.currentTimeMillis() + 86_400_000L, "TX")
            val link = IntakeAllocation(household, "lot-tx-bill", BigDecimal.ONE, "unit")
            val initial = ScheduleInput("same-id", "tx-rx", System.currentTimeMillis() + 300_000L, "Reviewed", link)
            coroutineScope { List(2) { async { store.createIntake(profile, initial) } }.forEach { it.await() } }
            assertEquals(1, store.intakes(profile).size)
            val competing = listOf("first", "second").map { dose -> initial.copy(id = "different-payload", doseText = dose) }
            val results = coroutineScope {
                competing.map { value -> async { g2Result { store.createIntake(profile, value) } } }.map { it.await() }
            }
            assertEquals(1, results.count { it.isSuccess })
            assertEquals(1, results.count { it.exceptionOrNull() is ContractError.Conflict })
            assertEquals(2, store.intakes(profile).size)
            assertTrue(g2Result { store.createIntake(profile, initial.copy(doseText = "Changed")) }
                .exceptionOrNull() is ContractError.Conflict)

            // A legitimate competing intake changes this exact lot; replay still cannot overwrite the schedule.
            store.confirm(profile, initial.id, 1L)
            store.createIntake(profile, initial)
            assertEquals(2L, store.intake(profile, initial.id).occurrence.scheduleVersion)
            assertEquals(BigDecimal.ONE, store.lots(household).single().quantity)
            assertEquals(1, countMovements(household))

            // Simulate the lot changing after the UI read. Only the isolated emulator fixture is edited.
            val cached = store.lots(household).single()
            assertEquals("unit", cached.unit)
            fixtureLotUpdate(household, cached.lotId, mapOf("unit" to "box"))
            assertTrue(g2Result { store.createIntake(profile, initial.copy(id = "changed-unit")) }
                .exceptionOrNull() is ContractError.Conflict)
            fixtureLotUpdate(household, cached.lotId, mapOf("unit" to "unit", "product" to MedicationProduct("Different", null, null, null).fields()))
            assertTrue(g2Result { store.createIntake(profile, initial.copy(id = "changed-product")) }
                .exceptionOrNull() is ContractError.Conflict)
            fixtureLotUpdate(household, cached.lotId, mapOf("product" to product.fields(), "expiresAt" to System.currentTimeMillis() - 1L))
            assertTrue(g2Result { store.createIntake(profile, initial.copy(id = "expired-lot")) }
                .exceptionOrNull() is ContractError.Conflict)
            store.createIntake(profile, initial) // An acknowledged ID is still a replay after the lot expires.
            assertEquals(2, store.intakes(profile).size)
            assertEquals(1, countMovements(household))
        }
    }

    @Test
    fun c04PermissionDegraded() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("issue74Permissions") == "true")
        withOwner { profile, _ ->
            val product = MedicationProduct("Synthetic permission check", null, null, null)
            entry.store().saveImport(MedicationImport("permissions", profile, ImportKind.PRESCRIPTION, product, null, null, false))
            val id = "permission-" + UUID.randomUUID()
            entry.repository().createIntake(profile, ScheduleInput(id, "permissions", System.currentTimeMillis() + 8_000L, null, null))
            val registration = entry.scheduler().scheduledReminders.value.single { it.reminder.occurrenceId.endsWith("/$id") }
            assertEquals(com.glueck.app.core.contracts.ReminderTiming.INEXACT, registration.timing)
            assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS))
            compose.setContent { GlueckTheme { S04ReminderPermissions(inexact = true) } }
            compose.onNode(hasText(context.getString(R.string.g2_reminder_notifications_off))).assertExists()
            compose.onNode(hasText(context.getString(R.string.g2_reminder_inexact))).assertExists()
            if (InstrumentationRegistry.getArguments().getString("issue74Artifacts") == "true") {
                saveArtifact("issue74-ac2-permissions.png", compose.onRoot().captureToImage().asAndroidBitmap())
            }
            assertEquals(MedicationOccurrenceStatus.SCHEDULED, entry.store().intake(profile, id).occurrence.status)
            assertNull(matchingNotice(requireReminder(id)))
            entry.repository().reviseIntake(profile, G2WriteCommand.ScheduleChange(id, 1L, null, null))
        }
    }

    @Test
    fun c04CrashPrepare() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("issue74Crash") == "prepare")
        withOwner(retainSession = true) { profile, household ->
            val real = entry.repository()
            val store = entry.store()
            val product = MedicationProduct("Synthetic recovery item", null, null, null)
            val id = UUID.randomUUID().toString()
            store.saveImport(MedicationImport("retry-rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
            store.saveImport(MedicationImport("retry-bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
            real.postPurchase(household, "retry-bill", BigDecimal("3"), "unit", System.currentTimeMillis() + 86_400_000L,
                "RETRY-BATCH")
            real.createIntake(profile, ScheduleInput(id, "retry-rx", System.currentTimeMillis() + 300_000L, null,
                IntakeAllocation(household, "lot-retry-bill", BigDecimal.ONE, "unit")))
            val timedOut = object : G2Repository by real {
                override suspend fun confirm(profileId: String, occurrenceId: String, version: Long) {
                    real.confirm(profileId, occurrenceId, version)
                    throw ContractError.Network("Synthetic lost acknowledgement")
                }
            }
            val writes = G2PendingWrites(entry.access(), timedOut, entry.evidence(),
                EncryptedG2PendingStore(context, DataSourceMode.EMULATOR), SessionCleanupRegistry(), Dispatchers.IO)
            assertTrue(g2Result { writes.submit(profile, G2WriteCommand.Intake(id, 1L, false)) }
                .exceptionOrNull() is ContractError.Network)
            assertTrue(writes.pending(profile, setOf(G2WriteKind.CONFIRM)))
            assertEquals(1, countMovements(household))
            store.saveVaccination(profile, VaccinationDraft("recovery-plan", "Synthetic recovery appointment",
                System.currentTimeMillis() + 300_000L, null, true), null)
            real.updateVaccinationReminder(profile, "recovery-plan", 1L, System.currentTimeMillis() + 300_000L)
            val proof = entry.evidence().attach(profile, "recovery-certificate-" + id,
                vaccinationSource("recovery-record"), CareScope.VACCINATION,
                DocumentType.VACCINATION_CERTIFICATE, evidenceImage("Synthetic restart certificate", Color.RED))
            store.saveVaccination(profile, VaccinationDraft("recovery-record", "Synthetic restart record",
                System.currentTimeMillis() - 86_400_000L, null, false), DocumentRevisionRef(proof.documentId, proof.revision))
            val vaxTimeout = object : G2Repository by real {
                override suspend fun changeVaccination(profileId: String, command: G2WriteCommand.VaccinationChange) {
                    real.changeVaccination(profileId, command)
                    throw ContractError.Network("Synthetic lost vaccination response")
                }
            }
            val vaxWrites = G2PendingWrites(entry.access(), vaxTimeout, entry.evidence(),
                EncryptedG2PendingStore(context, DataSourceMode.EMULATOR), SessionCleanupRegistry(), Dispatchers.IO)
            assertTrue(g2Result {
                vaxWrites.submit(profile, G2WriteCommand.VaccinationChange("recovery-plan", 2L, null, null, true))
            }.exceptionOrNull() is ContractError.Network)
            confirmedRecoveryFile().writeText(listOf(profile, household, id, Process.myPid().toString()).joinToString("\n"))
        }
    }

    @Test
    fun c04CrashRecover() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("issue74Crash") == "recover")
        withTimeout(60_000L) {
            val auth = entry.auth()
            try {
                val (profile, household, id, previousProcess) = confirmedRecoveryFile().readLines()
                assertNotEquals(previousProcess, Process.myPid().toString())
                auth.currentSession.first { it.isSignedIn }
                auth.setActiveProfile(profile).getOrThrow()
                val kinds = setOf(G2WriteKind.CONFIRM)
                val writes = entry.pendingWrites()
                assertTrue(writes.pending(profile, kinds))
                writes.retry(profile, kinds)
                assertFalse(writes.pending(profile, kinds))
                assertTrue(writes.pending(profile, setOf(G2WriteKind.VACCINATION_CHANGE)))
                writes.retry(profile, setOf(G2WriteKind.VACCINATION_CHANGE))
                assertFalse(writes.pending(profile, setOf(G2WriteKind.VACCINATION_CHANGE)))
                val vaccinations = entry.store().vaccinations(profile)
                val plan = vaccinations.single { it.draft.id == "recovery-plan" }
                val certificateRef = requireNotNull(vaccinations.single { it.draft.id == "recovery-record" }.certificate)
                val content = entry.evidence().certificate(profile, vaccinationSource("recovery-record"), certificateRef)
                assertEquals(Color.RED, entry.renderer().render(content, 0).bitmap.getPixel(0, 0))
                assertEquals("CANCELED", plan.status)
                assertEquals(3L, plan.version)
                assertNull(plan.reminderAt)
                assertEquals(2L, entry.store().intake(profile, id).occurrence.scheduleVersion)
                assertEquals(1, countMovements(household))
                assertEquals(BigDecimal("2"), entry.store().lots(household).single().quantity)

                val email = "g2-" + UUID.randomUUID() + "@example.invalid"
                val password = UUID.randomUUID().toString()
                FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password).await()
                auth.signInWithEmail(email, password).getOrThrow()
                auth.setActiveProfile(profile).getOrThrow()
                assertTrue(g2Result { entry.store().intake(profile, id) }.exceptionOrNull() is ContractError.Forbidden)
                assertTrue(g2Result { entry.store().lots(household) }.exceptionOrNull() is ContractError.Forbidden)
                assertFalse(writes.pending(profile, kinds))
                assertTrue(g2Result { entry.store().vaccinations(profile) }.exceptionOrNull() is ContractError.Forbidden)
                assertTrue(g2Result {
                    entry.evidence().certificate(profile, vaccinationSource("recovery-record"), certificateRef)
                }.isFailure)
            } finally {
                auth.signOut().getOrThrow()
                confirmedRecoveryFile().delete()
            }
        }
    }

    private fun confirmedRecoveryFile() = context.cacheDir.resolve("issue74-c04-recovery.txt")

    private suspend fun countMovements(householdId: String): Int = entry.firestore()
        .collection("households").document(householdId).collection("inventory")
        .whereEqualTo(G2_KIND, MOVEMENT).get(com.google.firebase.firestore.Source.SERVER).await().size()

    @Test
    fun c21OpensPinnedRevisionAndSchedulesFromSavedAppointment() = runBlocking {
        withOwner { profile, _ ->
            val store = entry.store()
            val now = System.currentTimeMillis()
            val source = SourceRef(SourceType.VACCINATION, "visit")
            val original = evidenceImage("Synthetic certificate", Color.RED)
            val documentId = "certificate-" + UUID.randomUUID()
            var linkFails = true
            val flakyDocuments = object : com.glueck.app.core.contracts.DocumentRepository by entry.documents() {
                override suspend fun link(documentId: String, source: SourceRef): Result<com.glueck.app.core.contracts.MedicalDocument> =
                    if (linkFails) Result.failure(ContractError.Network("Synthetic link timeout"))
                    else entry.documents().link(documentId, source)
            }
            val evidence = G2Evidence(flakyDocuments)
            assertTrue(g2Result {
                evidence.attach(profile, documentId, source, CareScope.VACCINATION,
                    DocumentType.VACCINATION_CERTIFICATE, original)
            }.exceptionOrNull() is ContractError.Network)
            assertTrue(entry.documents().document(documentId).isSuccess)
            linkFails = false
            val doc = evidence.attach(profile, documentId, source, CareScope.VACCINATION,
                DocumentType.VACCINATION_CERTIFICATE, original)
            assertEquals(1L, doc.revision)
            val ref = DocumentRevisionRef(doc.documentId, doc.revision)
            store.saveVaccination(profile, VaccinationDraft("visit", "Synthetic", now, null, false), ref)
            val replacement = evidenceImage("Second revision", Color.BLUE)
            val revised = entry.documents().replaceContent(doc.documentId, doc.revision, replacement.mimeType,
                replacement.content).getOrThrow()
            assertEquals(doc.revision + 1, revised.revision)
            val record = store.vaccinations(profile).single()
            assertEquals(ref, record.certificate)
            val contents = entry.evidence().certificate(profile, source, requireNotNull(record.certificate))
            val image = entry.renderer().render(contents, 0).bitmap
            assertEquals(Color.RED, image.getPixel(0, 0))
            assertTrue(g2Result {
                entry.evidence().certificate(profile, source, DocumentRevisionRef(doc.documentId, 999L))
            }.exceptionOrNull() is ContractError.NotFound)
            assertTrue(g2Result {
                entry.evidence().certificate(profile, SourceRef(SourceType.VACCINATION, "other"), ref)
            }.exceptionOrNull() is ContractError.Forbidden)

            val at = System.currentTimeMillis() + 12_000L
            store.saveVaccination(profile, VaccinationDraft("appointment-" + UUID.randomUUID(), "Synthetic", at, null, true), null)
            val saved = store.vaccinations(profile).single { it.draft.planned }
            store.updateVaccinationReminder(profile, saved.draft.id, saved.version, saved.draft.date)
            val scheduled = store.vaccinations(profile).single { it.draft.planned }
            entry.reminders().vaccination(profile, scheduled)
            val alarm = requireReminder(saved.draft.id)
            shellOutput("input keyevent KEYCODE_HOME")
            val notice = awaitNotification(alarm)
            assertEquals(G2ReminderTarget(profile, saved.draft.id, vaccination = true), entry.reminderSessions().target(alarm))
            shellOutput("cmd statusbar expand-notifications")
            val label = notice.notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString()
            val notification = awaitVisibleBounds(label, "com.android.systemui")
            captureArtifact("issue74-ac3-notification.png")
            shellOutput("input tap ${notification.centerX()} ${notification.centerY()}")
            awaitVisibleBounds(context.getString(R.string.screen_s21_title), context.packageName)
            awaitVisibleBounds(context.getString(R.string.g2_vax_reminder_opened), context.packageName)
            captureArtifact("issue74-ac3-plan.png")
            compose.onNode(hasText(context.getString(R.string.g2_open_certificate)) and hasClickAction()).performScrollTo()
            val open = awaitVisibleBounds(context.getString(R.string.g2_open_certificate), context.packageName)
            shellOutput("input tap ${open.centerX()} ${open.centerY()}")
            compose.waitUntil(timeoutMillis = 15_000L) {
                compose.onAllNodes(hasText(context.getString(R.string.g2_paper_certificate))).fetchSemanticsNodes().isNotEmpty()
            }
            compose.mainClock.advanceTimeBy(600L)
            compose.waitForIdle()
            delay(300L)
            captureArtifact("issue74-ac3-certificate.png")
            shellOutput("input keyevent KEYCODE_BACK")
            store.updateVaccinationReminder(profile, saved.draft.id, scheduled.version, null)
            val canceled = store.vaccinations(profile).single { it.draft.planned }
            entry.reminders().vaccination(profile, canceled)
            assertNull(canceled.reminderAt)
            assertEquals(1, store.vaccinations(profile).count { !it.draft.planned })
            assertNull(entry.reminderSessions().target(alarm))
            val repository = entry.repository()
            val move = G2WriteCommand.VaccinationChange(saved.draft.id, canceled.version, at + 600_000L, null)
            repository.changeVaccination(profile, move)
            repository.changeVaccination(profile, move)
            val moved = store.vaccinations(profile).single { it.draft.planned }
            assertEquals(at, moved.draft.date)
            assertEquals(at + 600_000L, moved.appointmentAt)
            assertNull(moved.reminderAt)
            val complete = G2WriteCommand.VaccinationChange(saved.draft.id, moved.version, null, now)
            repository.changeVaccination(profile, complete)
            repository.changeVaccination(profile, complete)
            val completed = store.vaccinations(profile).single { it.draft.planned }
            assertEquals("COMPLETED", completed.status)
            assertEquals(now, completed.performedAt)
            assertTrue(g2Result { repository.updateVaccinationReminder(profile, saved.draft.id, completed.version, at + 900_000L) }
                .exceptionOrNull() is ContractError.Conflict)
            assertNull(entry.reminderSessions().target(alarm))
            assertTrue(entry.scheduler().scheduledReminders.value.none { it.scheduleId == alarm.scheduleId })
            // Records without a certificate remain an explicit user report.
            store.saveVaccination(profile, VaccinationDraft("no-proof", "Synthetic report", now, null, false), null)
            assertNull(store.vaccinations(profile).single { it.draft.id == "no-proof" }.certificate)
        }
    }

    @Test
    fun confirmedImportRecoversFromEncryptedDiskAndReplaysOneFirestoreDocument() = runBlocking {
        withOwner { profile, _ ->
            val real = entry.repository()
            val original = G2PendingWrites(
                entry.access(), object : G2Repository by real {
                    override suspend fun saveImport(entry: MedicationImport) {
                        real.saveImport(entry)
                        throw ContractError.Network()
                    }
                }, entry.evidence(), EncryptedG2PendingStore(context, DataSourceMode.EMULATOR),
                SessionCleanupRegistry(), Dispatchers.IO,
            )
            val product = MedicationProduct("Synthetic DAV item", null, null,
                DavMedicationSource(74L, "https://example.invalid/catalog", "2026-12-14T00:00:00Z"))
            val command = G2WriteCommand.Import(ImportKind.PRESCRIPTION, product, null,
                original.capture(evidenceImage("Synthetic prescription")), false)
            val id = "confirm-" + UUID.randomUUID()
            assertTrue(g2Result { original.submit(profile, command, id) }.exceptionOrNull() is ContractError.Network)
            val committed = entry.store().prescriptions(profile).single()
            val ref = requireNotNull(committed.evidence)
            val newImage = evidenceImage("Updated synthetic prescription")
            val revised = entry.documents().replaceContent(ref.documentId, ref.revision, newImage.mimeType, newImage.content)
                .getOrThrow()
            assertEquals(ref.revision + 1, revised.revision)

            val reopened = G2PendingWrites(entry.access(), real, entry.evidence(),
                EncryptedG2PendingStore(context, DataSourceMode.EMULATOR), SessionCleanupRegistry(), Dispatchers.IO)
            val importKind = setOf(G2WriteKind.IMPORT)
            assertTrue(reopened.pending(profile, importKind))
            assertTrue(g2Result {
                reopened.submit(profile, command.copy(product = product.copy(displayName = "Other")), id)
            }.exceptionOrNull() is ContractError.Conflict)
            val recovered = requireNotNull(reopened.retry(profile, importKind))
            assertEquals(id, recovered.id)
            assertEquals(product, recovered.product)
            assertNotNull(recovered.evidence)
            assertEquals(committed.evidence, recovered.evidence)
            assertEquals(committed, entry.store().prescriptions(profile).single())
            assertFalse(reopened.pending(profile, importKind))
        }
    }

    private fun fixtureNamespace(): String {
        val run = InstrumentationRegistry.getArguments().getString("issue74Run") ?: return "g2"
        require(run.matches(Regex("[a-z0-9-]{1,40}")))
        return "g2-i74-$run"
    }

    private suspend fun fixtureLotUpdate(household: String, lot: String, fields: Map<String, Any?>) = withContext(Dispatchers.IO) {
        check(BuildConfig.USE_FIREBASE_EMULATOR && household.startsWith(fixtureNamespace() + "-household-"))
        check(BuildConfig.FIREBASE_EMULATOR_HOST == "127.0.0.1") // Test driver reverses 8080 to its private instance.
        fun wire(value: Any?): org.json.JSONObject = when (value) {
            null -> org.json.JSONObject().put("nullValue", org.json.JSONObject.NULL)
            is String -> org.json.JSONObject().put("stringValue", value)
            is Long -> org.json.JSONObject().put("integerValue", value.toString())
            is Map<*, *> -> org.json.JSONObject().put("mapValue", org.json.JSONObject().put("fields",
                org.json.JSONObject().apply { value.forEach { (key, item) -> put(key as String, wire(item)) } }))
            else -> error("Unsupported synthetic fixture value")
        }
        val project = requireNotNull(entry.firestore().app.options.projectId)
        val mask = fields.keys.joinToString("&") { "updateMask.fieldPaths=$it" }
        val endpoint = "http://127.0.0.1:8080/v1/projects/$project/databases/(default)/documents/households/$household/inventory/$lot?$mask"
        val connection = java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection
        try {
            connection.requestMethod = "PATCH"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Authorization", "Bearer owner") // Emulator-only fixture administration.
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            val payload = org.json.JSONObject().put("fields", org.json.JSONObject().apply {
                fields.forEach { (key, value) -> put(key, wire(value)) }
            }).toString().toByteArray()
            connection.outputStream.use { it.write(payload) }
            check(connection.responseCode in 200..299) { "Synthetic lot update failed: ${connection.responseCode}" }
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
        Unit
    }

    private suspend fun withOwner(retainSession: Boolean = false, work: suspend (String, String) -> Unit) = withTimeout(90_000L) {
        assumeTrue("Use an EMULATOR APK and run with -e issue74 true",
            BuildConfig.USE_FIREBASE_EMULATOR && InstrumentationRegistry.getArguments().getString("issue74") == "true")
        val auth = entry.auth()
        val id = UUID.randomUUID().toString()
        val email = "g2-$id@example.invalid"
        val password = UUID.randomUUID().toString()
        val sdk = FirebaseAuth.getInstance()
        val uid = requireNotNull(sdk.createUserWithEmailAndPassword(email, password).await().user).uid
        auth.signInWithEmail(email, password).getOrThrow()
        val profile = "${fixtureNamespace()}-profile-$id"
        val household = "${fixtureNamespace()}-household-$id"
        var preserved = false
        try {
            val db = entry.firestore()
            db.collection("profiles").document(profile).set(mapOf(
                "ownerAccountId" to uid, "householdId" to household, "displayName" to "Synthetic profile",
                "updatedAt" to FieldValue.serverTimestamp(),
            )).await()
            db.collection("households").document(household).set(mapOf(
                "ownerAccountId" to uid, "updatedAt" to FieldValue.serverTimestamp(),
            )).await()
            suspend fun grant(type: String, target: String, scopes: Map<String, List<String>>) {
                db.collection("profile_grants").document("${type}__${target}__${uid}").set(mapOf(
                    "targetType" to type, "profileId" to target, "ownerAccountId" to uid, "granteeAccountId" to uid,
                    "status" to "ACTIVE", "role" to "OWNER", "revision" to 1L, "effectiveFrom" to Timestamp(0, 0),
                    "scopes" to scopes, "updatedAt" to FieldValue.serverTimestamp(),
                )).await()
            }
            grant("PROFILE", profile, mapOf(
                "PROFILE_CORE" to listOf("READ", "WRITE"), "MEDICATION" to listOf("READ", "WRITE", "CONFIRM_INTAKE"),
                "VACCINATION" to listOf("READ", "WRITE"),
            ))
            grant("HOUSEHOLD", household, mapOf("HOUSEHOLD_INVENTORY" to listOf("READ", "WRITE")))
            auth.setActiveProfile(profile).getOrThrow()
            work(profile, household)
            preserved = retainSession
        } finally {
            if (!preserved) auth.signOut().getOrThrow()
        }
    }

    private fun requireReminder(occurrenceId: String): ReminderAlarm {
        val registration = entry.scheduler().scheduledReminders.value.single {
            it.reminder.occurrenceId.endsWith("/" + occurrenceId)
        }
        assertFalse(registration.isSimulated)
        return ReminderAlarm(registration.scheduleId, registration.reminder.occurrenceId,
            registration.reminder.triggerAtEpochMillis, registration.scheduleVersion)
    }

    private fun clearEarlierTestReminders() {
        val syntheticProfile = Regex(Regex.escape(fixtureNamespace()) + "-profile-[a-f0-9-]{36}")
        val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
        manager.activeNotifications.forEach { notification ->
            val namespace = notification.tag?.let(Uri::parse)?.pathSegments?.firstOrNull()
            if (S04ReminderScope.parse(namespace.orEmpty())?.profileId?.matches(syntheticProfile) == true) {
                manager.cancel(notification.tag, notification.id)
            }
        }
    }

    private fun matchingNotice(alarm: ReminderAlarm): StatusBarNotification? =
        requireNotNull(context.getSystemService(NotificationManager::class.java)).activeNotifications.firstOrNull {
            it.tag.orEmpty().contains(alarm.occurrenceId.substringAfterLast('/'))
        }

    private suspend fun awaitNotification(alarm: ReminderAlarm): StatusBarNotification {
        awaitCondition(45_000L) { matchingNotice(alarm) != null }
        return requireNotNull(matchingNotice(alarm))
    }

    private suspend fun awaitIntake(profile: String, id: String, status: MedicationOccurrenceStatus): SavedIntake =
        withTimeout(30_000L) {
            var row = entry.store().intake(profile, id)
            while (row.occurrence.status != status) {
                delay(200L)
                row = entry.store().intake(profile, id)
            }
            row
        }

    private fun shellOutput(command: String): String {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        return ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).bufferedReader().use {
            it.readText()
        }
    }

    private suspend fun awaitVisibleBounds(text: String, packageName: String? = null): Rect {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val service = ui.serviceInfo
        service.flags = service.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        ui.serviceInfo = service
        val match = withTimeoutOrNull(30_000L) {
            var bounds: Rect? = null
            while (bounds == null) {
                // Compose test synchronization advances frames for the real Activity after the system tap.
                if (packageName == context.packageName) compose.waitForIdle()
                val roots = listOfNotNull(ui.rootInActiveWindow) + ui.windows.mapNotNull { it.root }
                bounds = roots.asSequence().flatMap { visibleNodes(it) }
                    .filter { node -> packageName == null || node.packageName?.toString() == packageName }
                    .filter { node -> node.text?.toString() == text || node.contentDescription?.toString() == text }
                    .map { node -> Rect().apply { node.getBoundsInScreen(this) } }
                    .filterNot(Rect::isEmpty).minByOrNull { it.top }
                if (bounds == null) delay(150L)
            }
            bounds
        }
        if (match == null) {
            captureArtifact("issue74-ac2-timeout.png")
            throw AssertionError("No visible node for expected test label: $text")
        }
        return match
    }

    private fun visibleNodes(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        val children = ArrayDeque<AccessibilityNodeInfo>()
        children.add(root)
        while (children.isNotEmpty()) {
            val node = children.removeFirst()
            if (node.isVisibleToUser) yield(node)
            for (index in 0 until node.childCount) node.getChild(index)?.let(children::add)
        }
    }

    private fun captureArtifact(name: String) {
        if (InstrumentationRegistry.getArguments().getString("issue74Artifacts") != "true") return
        saveArtifact(name, InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
    }

    private fun saveArtifact(name: String, screenshot: Bitmap) {
        context.cacheDir.resolve(name).outputStream().use {
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        screenshot.recycle()
    }

    private fun click(text: String) {
        compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()
    }

    private suspend fun awaitCondition(timeout: Long = 30_000L, condition: () -> Boolean) = withTimeout(timeout) {
        while (!condition()) delay(100L)
    }

    private fun evidenceImage(text: String, corner: Int = Color.WHITE): EvidenceInput {
        val bitmap = Bitmap.createBitmap(1000, 420, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 66f }
        text.lines().forEachIndexed { index, line -> canvas.drawText(line, 80f, 105f + index * 115f, paint) }
        bitmap.setPixel(0, 0, corner)
        val bytes = ByteArrayOutputStream().apply { bitmap.compress(Bitmap.CompressFormat.PNG, 100, this) }.toByteArray()
        return EvidenceInput("synthetic.png", "image/png", DocumentContentSource { bytes.inputStream() })
    }
}
