package com.glueck.app.features.g2_medication.data

import android.app.NotificationManager
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.glueck.app.BuildConfig
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.notification.ReminderAction
import com.glueck.app.core.notification.openReminder
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * #126 on the production graph against the Auth and Firestore emulators with the repository rules. Needs an EMULATOR
 * APK and two processes: `-e issue126 record`, `am force-stop com.glueck.app`, then `-e issue126 reopen`.
 */
class C04CorrectionInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val entry by lazy { EntryPointAccessors.fromApplication(context.applicationContext, Issue74EntryPoint::class.java) }
    private val ids get() = File(context.filesDir, "issue126.txt")

    /** Two doses due at one minute: notification button, confirmation, correction and a second confirmation. */
    @Test
    fun buttonsOpenTheirDoseAndACorrectionReturnsTheStockOnce() = runBlocking<Unit> {
        requirePhase("record")
        val (profile, household) = signInOwner()
        val store = entry.store()
        val repository = entry.repository()
        val product = MedicationProduct("Thuốc mẫu 126", null, null, null)
        store.saveImport(MedicationImport("bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
        store.postPurchase(household, "bill", BigDecimal(10), "viên", System.currentTimeMillis() + 90 * DAY, "L126")
        store.saveImport(MedicationImport("rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
        val dueAt = System.currentTimeMillis() + 15_000L
        val doses = listOf("dose-a", "dose-b").map { it + "-" + UUID.randomUUID() }
        doses.forEachIndexed { index, id ->
            repository.createIntake(profile, ScheduleInput(id, "rx", dueAt, "Liều ${index + 1}",
                IntakeAllocation(household, "lot-bill", BigDecimal("1.25"), "viên")))
        }

        val notices = doses.map { awaitNotice(it) }
        val taken = context.getString(R.string.g2_reminder_action_taken)
        notices.forEach { notice ->
            assertEquals(listOf(taken, context.getString(R.string.g2_reminder_action_snooze)), notice.notification.actions.map { it.title.toString() })
        }
        shell("cmd statusbar expand-notifications")
        delay(4_000L)
        save("1-notifications")
        shell("cmd statusbar collapse")

        // The button of the second dose opens the second dose and records nothing by itself.
        shell("am start -W -n com.glueck.app/.MainActivity")
        notices.last().notification.actions.first { it.title.toString() == taken }.actionIntent.send()
        val opened = withTimeout(20_000L) {
            var found = openedIntent()
            while (found == null) { delay(150L); found = openedIntent() }
            found
        }
        assertTrue(opened.alarm.occurrenceId.endsWith("/" + doses.last()))
        assertEquals(ReminderAction.TAKEN, opened.action)
        awaitText(context.getString(R.string.g2_reminder_chosen, taken))
        save("2-opened-dose")
        assertTrue(store.intakes(profile).all { it.occurrence.status == MedicationOccurrenceStatus.SCHEDULED })
        withTimeout(10_000L) { while (notice(doses.last()) != null) delay(100L) }
        assertTrue("The other dose keeps its notification", notice(doses.first()) != null)

        val dose = doses.last()
        repository.confirm(profile, dose, 1L)
        repository.confirm(profile, doses.first(), 1L)
        assertStock(household, "7.5")
        val recorded = store.intake(profile, dose)

        val correction = G2WriteCommand.Correction(dose, 2L, "Bấm nhầm, chưa uống")
        coroutineScope { List(2) { async { repository.correct(profile, correction) } }.forEach { it.await() } }
        repository.correct(profile, correction)
        assertTrue(g2Result { repository.correct(profile, correction.copy(reason = "Lý do khác")) }.exceptionOrNull() is ContractError.Conflict)
        assertStock(household, "8.75")
        val open = store.intake(profile, dose)
        assertEquals(MedicationOccurrenceStatus.SCHEDULED, open.occurrence.status)
        assertNull(open.recordedAt)
        assertEquals(recorded.recordedAt, open.corrections.single().recordedAt)
        assertEquals(StockReversal.POSTED, open.corrections.single().reversal)

        repository.confirm(profile, dose, 3L)
        repository.correct(profile, G2WriteCommand.Correction(dose, 4L, "Vẫn chưa uống"))
        assertStock(household, "8.75")
        ids.writeText("$profile\n$household\n$dose\n${doses.first()}")
    }

    @Test
    fun aNewProcessReadsTheSameHistoryAndReplaysNothing() = runBlocking<Unit> {
        requirePhase("reopen")
        val (profile, household, dose, other) = ids.readLines()
        // Firebase restores the account; the person chooses the profile again after a restart.
        withTimeout(20_000L) { while (!entry.auth().currentSession.value.isSignedIn) delay(100L) }
        entry.auth().setActiveProfile(profile).getOrThrow()
        val store = entry.store()
        val repository = entry.repository()
        repository.correct(profile, G2WriteCommand.Correction(dose, 2L, "Bấm nhầm, chưa uống"))
        repository.correct(profile, G2WriteCommand.Correction(dose, 4L, "Vẫn chưa uống"))

        val corrected = store.intake(profile, dose)
        assertEquals(5L, corrected.occurrence.scheduleVersion)
        assertEquals(listOf("Bấm nhầm, chưa uống", "Vẫn chưa uống"), corrected.corrections.map { it.reason })
        assertEquals(MedicationOccurrenceStatus.RECORDED, store.intake(profile, other).occurrence.status)
        assertStock(household, "8.75")
        val history = repository.stockHistory(household, "lot-bill")
        assertEquals(setOf("movement-$other", "movement-$dose", "correction-movement-$dose", "movement-$dose-v4", "correction-movement-$dose-v4"),
            history.filter { it.type == null }.map { it.id }.toSet())
        assertEquals(2, history.count { it.reversal })
        assertEquals(1, repository.plannedUse(profile).size)
        entry.auth().signOut().getOrThrow()
        ids.delete()
    }

    /** Doses of one lot corrected at the same moment: the rules deny the stale writes, yet every amount comes back. */
    @Test
    fun correctionsOfOneLotAtTheSameMomentAllReturnTheirStock() = runBlocking<Unit> {
        requirePhase("race")
        val (profile, household) = signInOwner()
        val store = entry.store()
        val product = MedicationProduct("Thuốc mẫu 126", null, null, null)
        store.saveImport(MedicationImport("bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
        store.postPurchase(household, "bill", BigDecimal(10), "viên", System.currentTimeMillis() + 90 * DAY, "L126")
        store.saveImport(MedicationImport("rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
        val doses = List(3) { "race-$it-" + UUID.randomUUID() }
        doses.forEach {
            store.createIntake(profile, ScheduleInput(it, "rx", System.currentTimeMillis() + DAY, null,
                IntakeAllocation(household, "lot-bill", BigDecimal("1.25"), "viên")))
        }
        var retries = 0
        for (round in 0 until 4) {
            val version = 1L + 2 * round
            doses.forEach { store.confirm(profile, it, version) }
            assertStock(household, "6.25")
            coroutineScope {
                doses.map { id ->
                    async(Dispatchers.IO) {
                        while (true) {
                            val error = g2Result {
                                store.correct(profile, G2WriteCommand.Correction(id, version + 1, "Lần $round"))
                            }.exceptionOrNull() ?: break
                            assertTrue("Only a retry may be asked for: $error", error is ContractError.Retryable)
                            synchronized(doses) { retries++ }
                        }
                    }
                }.forEach { it.await() }
            }
            doses.forEach { assertEquals(StockReversal.POSTED, store.intake(profile, it).corrections.last().reversal) }
            assertStock(household, "10")
        }
        println("issue126 race retries: $retries")
        entry.auth().signOut().getOrThrow()
    }

    /** #138: 10 in the lot, one recorded by mistake, counted as 10 again, then corrected. It has to stay 10. */
    @Test
    fun aLotCountedAfterTheMistakenRecordKeepsItsBalance() = runBlocking<Unit> {
        requirePhase("counted")
        val (profile, household) = signInOwner()
        val store = entry.store()
        val product = MedicationProduct("Thuốc mẫu 138", null, null, null)
        store.saveImport(MedicationImport("bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
        store.postPurchase(household, "bill", BigDecimal(10), "viên", System.currentTimeMillis() + 90 * DAY, "L138")
        store.saveImport(MedicationImport("rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
        val dose = "counted-" + UUID.randomUUID()
        store.createIntake(profile, ScheduleInput(dose, "rx", System.currentTimeMillis() + DAY, null,
            IntakeAllocation(household, "lot-bill", BigDecimal.ONE, "viên")))
        suspend fun reversals() = store.intake(profile, dose).corrections.map { it.reversal }

        store.confirm(profile, dose, 1L)
        assertStock(household, "9")
        val count = StockChange(StockChangeType.STOCKTAKE, "lot-bill", quantity = BigDecimal.TEN, reason = "Đếm lại")
        store.changeStock(household, "count-1", count)
        store.changeStock(household, "count-1", count)
        repeat(2) { store.correct(profile, G2WriteCommand.Correction(dose, 2L, "Bấm nhầm")) }
        assertStock(household, "10")
        assertEquals(listOf(StockReversal.COUNTED), reversals())

        // Recorded after the count: taken once and given back once.
        store.confirm(profile, dose, 3L)
        assertStock(household, "9")
        store.correct(profile, G2WriteCommand.Correction(dose, 4L, "Sai người"))
        assertStock(household, "10")
        assertEquals(listOf(StockReversal.COUNTED, StockReversal.POSTED), reversals())
        assertEquals(1, store.stockHistory(household, "lot-bill").count { it.reversal })
        entry.auth().signOut().getOrThrow()
    }

    private suspend fun assertStock(household: String, quantity: String) {
        assertEquals(0, BigDecimal(quantity).compareTo(entry.store().lots(household).single().quantity))
    }

    /** #139: only the doses of the last seven days are offered, and a corrected one is open again with its history. */
    @Test
    fun aDoseRecordedThreeDaysAgoIsOfferedAndCorrectedOnce() = runBlocking<Unit> {
        requirePhase("earlier")
        val (profile, household) = signInOwner()
        val store = entry.store()
        val repository = entry.repository()
        val product = MedicationProduct("Thuốc mẫu 139", null, null, null)
        store.saveImport(MedicationImport("bill", profile, ImportKind.RECEIPT, product, null, null, false, household))
        store.postPurchase(household, "bill", BigDecimal(10), "viên", System.currentTimeMillis() + 90 * DAY, "L139")
        store.saveImport(MedicationImport("rx", profile, ImportKind.PRESCRIPTION, product, null, null, false))
        val (recent, old, new) = listOf("recent", "old", "new").map { it + "-" + UUID.randomUUID() }
        listOf(recent, old, new).forEach {
            store.createIntake(profile, ScheduleInput(it, "rx", System.currentTimeMillis() + DAY, null,
                IntakeAllocation(household, "lot-bill", BigDecimal.ONE, "viên")))
            store.confirm(profile, it, 1L)
        }
        backdate(profile, recent, 3)
        backdate(profile, old, EARLIER_DAYS + 1)
        fun List<DayIntake>.ids() = map { it.occurrence.occurrenceId }

        val before = repository.today(profile)
        assertEquals(listOf(new), before.rows.ids())
        assertEquals(listOf(recent), before.earlier.ids())
        assertStock(household, "7")

        repeat(2) { repository.correct(profile, G2WriteCommand.Correction(recent, 2L, "Bấm nhầm hôm trước")) }
        val after = repository.today(profile)
        assertTrue(after.earlier.isEmpty())
        assertEquals(setOf(new, recent), after.rows.ids().toSet())
        val open = after.rows.single { it.occurrence.occurrenceId == recent }
        assertEquals(MedicationOccurrenceStatus.SCHEDULED, open.occurrence.status)
        assertEquals("Bấm nhầm hôm trước", open.corrections.single().reason)
        assertStock(household, "8")
        assertEquals(1, store.stockHistory(household, "lot-bill").count { it.reversal })
        entry.auth().signOut().getOrThrow()
    }

    /** Moves a saved record [days] back through the admin endpoint of the emulator; the app has no way to do it. */
    private suspend fun backdate(profile: String, dose: String, days: Int) = withContext(Dispatchers.IO) {
        val database = "projects/${entry.firestore().app.options.projectId}/databases/(default)"
        val at = JSONObject().put("integerValue", (System.currentTimeMillis() - days * DAY).toString())
        val write = JSONObject()
            .put("update", JSONObject().put("name", "$database/documents/profiles/$profile/medication_intakes/$dose")
                .put("fields", JSONObject().put("changedAt", at).put("recordedAt", at)))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf("changedAt", "recordedAt"))))
        val connection = URL("http://${BuildConfig.FIREBASE_EMULATOR_HOST}:8080/v1/$database/documents:commit").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer owner")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(JSONObject().put("writes", JSONArray(listOf(write))).toString().toByteArray()) }
        assertEquals(200, connection.responseCode)
    }

    /** Read at run time: the compiler would copy the constant of the build the test APK came from. */
    private fun requirePhase(phase: String) = assumeTrue("Use an EMULATOR APK and run with -e issue126 $phase",
        BuildConfig::class.java.getField("USE_FIREBASE_EMULATOR").getBoolean(null) &&
            InstrumentationRegistry.getArguments().getString("issue126") == phase)

    private suspend fun signInOwner(): Pair<String, String> {
        val id = UUID.randomUUID().toString()
        val email = "g2-$id@example.invalid"
        val password = UUID.randomUUID().toString()
        val sdk = FirebaseAuth.getInstance()
        val db = entry.firestore()
        val user = requireNotNull(sdk.createUserWithEmailAndPassword(email, password).await().user)
        user.sendEmailVerification().await()
        val codes = withContext(Dispatchers.IO) {
            JSONObject(URL("http://${BuildConfig.FIREBASE_EMULATOR_HOST}:9099/emulator/v1/projects/${db.app.options.projectId}/oobCodes").readText())
                .getJSONArray("oobCodes")
        }
        sdk.applyActionCode((0 until codes.length()).map(codes::getJSONObject).last { it.getString("email") == email }.getString("oobCode")).await()
        sdk.signOut()
        entry.auth().signInWithEmail(email, password).getOrThrow()
        val profile = "g2-126-profile-$id"
        val household = "g2-126-household-$id"
        db.collection("profiles").document(profile).set(mapOf(
            "ownerAccountId" to user.uid, "householdId" to household, "displayName" to "Hồ sơ mẫu", "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
        db.collection("households").document(household).set(mapOf(
            "ownerAccountId" to user.uid, "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
        suspend fun grant(type: String, target: String, scopes: Map<String, List<String>>) {
            db.collection("profile_grants").document("${type}__${target}__${user.uid}").set(mapOf(
                "targetType" to type, "profileId" to target, "ownerAccountId" to user.uid, "granteeAccountId" to user.uid,
                "status" to "ACTIVE", "role" to "OWNER", "revision" to 1L, "effectiveFrom" to Timestamp(0, 0),
                "scopes" to scopes, "updatedAt" to FieldValue.serverTimestamp(),
            )).await()
        }
        grant("PROFILE", profile, mapOf(
            "PROFILE_CORE" to listOf("READ", "WRITE"), "MEDICATION" to listOf("READ", "WRITE", "CONFIRM_INTAKE")))
        grant("HOUSEHOLD", household, mapOf("HOUSEHOLD_INVENTORY" to listOf("READ", "WRITE")))
        entry.auth().setActiveProfile(profile).getOrThrow()
        return profile to household
    }

    private fun notice(id: String): StatusBarNotification? =
        requireNotNull(context.getSystemService(NotificationManager::class.java)).activeNotifications.firstOrNull { id in it.tag.orEmpty() }

    private suspend fun awaitNotice(id: String) = withTimeout(60_000L) {
        while (notice(id) == null) delay(200L)
        requireNotNull(notice(id))
    }

    private suspend fun openedIntent() = withContext(Dispatchers.Main) {
        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            .filterIsInstance<MainActivity>().singleOrNull()?.intent?.openReminder(context.packageName)
    }

    private suspend fun awaitText(text: String) = withTimeout(30_000L) {
        fun AccessibilityNodeInfo.shows(): Boolean =
            this.text?.toString() == text || (0 until childCount).any { getChild(it)?.shows() == true }
        while (instrumentation.uiAutomation.rootInActiveWindow?.shows() != true) delay(200L)
    }

    private fun shell(command: String) =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    private fun save(name: String) {
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val folder = File(context.filesDir, "issue126").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object { const val DAY = 86_400_000L }
}
