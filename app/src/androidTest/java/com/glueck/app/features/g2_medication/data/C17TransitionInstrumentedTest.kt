package com.glueck.app.features.g2_medication.data

import android.app.PendingIntent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.DatePicker
import androidx.activity.compose.setContent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.BuildConfig
import com.glueck.app.GlueckShell
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import com.glueck.app.core.notification.ReminderAlarm
import com.glueck.app.core.notification.reminderIntent
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.math.BigDecimal
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/**
 * C17 (#113) on the production graph against the Auth and Firestore emulators with the repository rules.
 * Needs an EMULATOR APK and `-e c17 true`. Writes PNG files to files/review113.
 */
class C17TransitionInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val entry by lazy { EntryPointAccessors.fromApplication(context.applicationContext, Issue74EntryPoint::class.java) }
    private val day = demoDay(System.currentTimeMillis()).timeInMillis + DAY

    private val kept = MedicationProduct("Amlodipine 5mg", "5mg", "Viên nén", null)
    private val oldCefixime = MedicationProduct("Cefixime 100mg", "100mg", "Viên nang", null)
    private val newCefixime = MedicationProduct("Cefixime 200mg", "200mg", "Viên nang", null)
    private val stopped = MedicationProduct("Paracetamol 500mg", "500mg", "Viên nén", null)
    private val added = MedicationProduct("Vitamin C 500mg", "500mg", "Viên sủi", null)

    @Test
    fun s17ComparesTwoPrescriptionsAndAppliesThemToS04AndT02a() = runBlocking {
        withOwner { profile, household ->
            seed(profile, household)
            val before = entry.store().intakes(profile).map { it.occurrence.occurrenceId }.associateWith(::alarm)
            assertEquals(OLD_DOSES.toSet(), before.keys)
            before.values.forEach { assertNotNull(operation(it)) }

            lateinit var nav: NavHostController
            compose.activityRule.scenario.onActivity {
                it.setContent {
                    nav = rememberNavController()
                    GlueckTheme {
                        GlueckShell(AppLanguagePreference.VIETNAMESE, onSelectLanguage = {}, navController = nav)
                    }
                }
            }
            compose.waitForIdle()
            compose.runOnIdle { nav.navigateToTopLevelRoute(AppRoute.Medication) }
            tap(hasText(text(R.string.screen_s17_title)))
            waitFor(hasText("Cefixime 200mg", substring = true))
            compose.onNode(hasText(text(R.string.g2_s17_apply_unavailable))).assertDoesNotExist()
            compose.onNode(hasText(plural(R.plurals.g2_s17_missing, 2))).assertExists()
            compose.onNode(hasText(text(R.string.g2_s17_stock_short))).assertExists()
            save("1-compare")

            tap(hasText("Cefixime 200mg", substring = true))
            type("1 viên sau ăn sáng")
            save("2-change")
            tap(hasText(text(R.string.g2_s17_confirm_line)))

            tap(hasText("Vitamin C 500mg", substring = true))
            type("1 viên buổi sáng")
            tap(hasText(text(R.string.g2_choose_intake_time)))
            pickTomorrow()
            save("3-add")
            tap(hasText(text(R.string.g2_s17_confirm_line)))

            compose.onNode(hasText(plural(R.plurals.g2_s17_missing, 2))).assertDoesNotExist()
            tap(hasText(text(R.string.g2_s17_apply)))
            waitFor(hasText(text(R.string.g2_s17_preview)))
            compose.onNode(hasText(plural(R.plurals.g2_s17_will_cancel, 3))).assertExists()
            compose.onNode(hasText(plural(R.plurals.g2_s17_will_create, 3))).assertExists()
            compose.onNode(hasText(plural(R.plurals.g2_s17_will_keep, 2))).assertExists()
            save("4-preview")
            tap(hasText(text(R.string.g2_s17_apply)))
            waitFor(hasText(text(R.string.g2_s17_open_schedule)))
            compose.onNode(hasText(text(R.string.g2_s17_apply_unavailable))).assertDoesNotExist()
            compose.onNode(hasText(text(R.string.g2_s17_reminders_waiting))).assertDoesNotExist()
            save("5-applied")

            val rows = entry.store().intakes(profile).associateBy { it.occurrence.occurrenceId }
            val record = entry.store().transitions(profile).single()
            val created = record.lines.flatMap(AppliedLine::createdIds)
            assertEquals(CANCELED.toSet(), record.lines.flatMap(AppliedLine::canceledIds).toSet())
            assertEquals(3, created.size)
            assertEquals(OLD_DOSES.size + 3, rows.size)
            CANCELED.forEach { id ->
                assertEquals(MedicationOccurrenceStatus.CANCELED, rows.getValue(id).occurrence.status)
                assertTrue(registrations(id).isEmpty())
                assertNull(operation(before.getValue(id)))
            }
            KEPT.forEach { id ->
                assertEquals(1L, rows.getValue(id).occurrence.scheduleVersion)
                assertEquals(before.getValue(id), alarm(id))
                assertNotNull(operation(before.getValue(id)))
            }
            created.forEach { id ->
                val dose = rows.getValue(id).occurrence
                assertEquals(MedicationOccurrenceStatus.SCHEDULED, dose.status)
                assertEquals(dose.dueAtEpochMillis, alarm(id).triggerAtEpochMillis)
                assertNotNull(operation(alarm(id)))
            }
            assertEquals(
                setOf("Cefixime 200mg" to day + 12 * HOUR, "Cefixime 200mg" to day + DAY + 12 * HOUR),
                created.map { rows.getValue(it).occurrence }.filter { it.product == newCefixime }
                    .map { it.product.displayName to it.dueAtEpochMillis }.toSet(),
            )

            tap(hasText(text(R.string.g2_s17_open_schedule)))
            tap(hasText(text(R.string.showcase_s04_tab_upcoming)))
            waitFor(hasText("Cefixime 200mg", substring = true))
            save("6-s04")
        }
    }

    @Test
    fun replayAndRaceApplyOnceAndOneStaleLineLeavesTheWholeSchedule() = runBlocking {
        withOwner { profile, household ->
            seed(profile, household)
            val repository = entry.repository()
            val review = requireNotNull(repository.transition(profile, LATEST_TRANSITION))
            assertEquals(
                mapOf("Amlodipine 5mg" to ChangeKind.KEEP, "Cefixime 200mg" to ChangeKind.CHANGE,
                    "Paracetamol 500mg" to ChangeKind.STOP, "Vitamin C 500mg" to ChangeKind.ADD),
                review.lines.associate { it.product.displayName to it.suggested },
            )
            fun command(directions: String) = G2WriteCommand.Transition(review.id, review.sources.map(SavedPrescription::id), review.lines.map {
                requireNotNull(it.decide(LineDraft(it.suggested, directions, dueAt = day + 9 * HOUR), System.currentTimeMillis()))
            })
            val confirmed = command("1 viên")
            val initial = entry.store().intakes(profile).toSet()

            // The canceled line sits before the stale one, so a partial write would show.
            val stale = confirmed.copy(decisions = confirmed.decisions.map { line ->
                if (line.kind == ChangeKind.STOP) line.copy(current = line.current.map { it.copy(version = it.version + 1) }) else line
            })
            assertTrue(g2Result { repository.applyTransition(profile, stale) }.exceptionOrNull() is ContractError.Conflict)
            assertEquals(initial, entry.store().intakes(profile).toSet())
            assertTrue(entry.store().transitions(profile).isEmpty())
            OLD_DOSES.forEach { assertNotNull(operation(alarm(it))) }

            coroutineScope { List(2) { async { repository.applyTransition(profile, confirmed) } }.forEach { it.await() } }
            val applied = entry.store().intakes(profile).toSet()
            assertEquals(OLD_DOSES.size + 3, applied.size)
            repository.applyTransition(profile, confirmed)
            assertEquals(applied, entry.store().intakes(profile).toSet())
            assertEquals(1, entry.store().transitions(profile).size)
            assertTrue(g2Result { repository.applyTransition(profile, command("2 viên")) }.exceptionOrNull() is ContractError.Conflict)
            assertEquals(applied, entry.store().intakes(profile).toSet())

            val reopened = requireNotNull(repository.transition(profile, LATEST_TRANSITION))
            assertEquals(review.id, reopened.applied?.id)
            assertEquals(false, reopened.reminderError)
        }
    }

    /** The earlier prescription with its C04 doses and alarms, one lot of two tablets and the follow-up saved now. */
    private suspend fun seed(profile: String, household: String) {
        val store = entry.store()
        val repository = entry.repository()
        listOf("old-amlodipine" to kept, "old-cefixime" to oldCefixime, "old-paracetamol" to stopped).forEach { (id, product) ->
            entry.firestore().collection("profiles").document(profile).collection("medications").document(id).set(mapOf(
                "g2Kind" to "prescription", "product" to product.fields(), "certificate" to null, "requestId" to id, "lineId" to "line-1",
                "savedAt" to System.currentTimeMillis() - 30 * DAY,
            )).await()
        }
        store.saveImport(MedicationImport("bill", profile, ImportKind.RECEIPT, kept, null, null, false, household))
        store.postPurchase(household, "bill", BigDecimal(1), "viên", day + 90 * DAY, "C17")
        val tablet = IntakeAllocation(household, "lot-bill", BigDecimal.ONE, "viên")
        repository.createIntake(profile, ScheduleInput("amlodipine-1", "old-amlodipine", day + 8 * HOUR, "1 viên", tablet))
        repository.createIntake(profile, ScheduleInput("amlodipine-2", "old-amlodipine", day + DAY + 8 * HOUR, "1 viên", tablet))
        repository.createIntake(profile, ScheduleInput("cefixime-1", "old-cefixime", day + 12 * HOUR, "1 viên", null))
        repository.createIntake(profile, ScheduleInput("cefixime-2", "old-cefixime", day + DAY + 12 * HOUR, "1 viên", null))
        repository.createIntake(profile, ScheduleInput("paracetamol-1", "old-paracetamol", day + 18 * HOUR, "1 viên", null))
        listOf("new-amlodipine" to kept, "new-cefixime" to newCefixime, "new-vitamin" to added).forEach { (id, product) ->
            store.saveImport(MedicationImport(id, profile, ImportKind.PRESCRIPTION, product, null, null, false))
        }
    }

    private suspend fun withOwner(work: suspend (String, String) -> Unit) {
        assumeTrue("Use an EMULATOR APK and run with -e c17 true",
            emulatorApk && InstrumentationRegistry.getArguments().getString("c17") == "true")
        val id = UUID.randomUUID().toString()
        val email = "g2-$id@example.invalid"
        val password = UUID.randomUUID().toString()
        val uid = requireNotNull(FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password).await().user).uid
        verifyEmail(email)
        entry.auth().signInWithEmail(email, password).getOrThrow()
        val profile = "g2-c17-profile-$id"
        val household = "g2-c17-household-$id"
        try {
            entry.firestore().collection("profiles").document(profile).set(mapOf(
                "ownerAccountId" to uid, "householdId" to household, "displayName" to "Hồ sơ mẫu",
                "updatedAt" to FieldValue.serverTimestamp(),
            )).await()
            entry.firestore().collection("households").document(household).set(mapOf(
                "ownerAccountId" to uid, "updatedAt" to FieldValue.serverTimestamp(),
            )).await()
            grant("PROFILE", profile, uid, mapOf(
                "PROFILE_CORE" to listOf("READ", "WRITE"), "MEDICATION" to listOf("READ", "WRITE", "CONFIRM_INTAKE"),
            ))
            grant("HOUSEHOLD", household, uid, mapOf("HOUSEHOLD_INVENTORY" to listOf("READ", "WRITE")))
            entry.auth().setActiveProfile(profile).getOrThrow()
            work(profile, household)
        } finally {
            entry.auth().signOut().getOrThrow()
        }
    }

    /** A profile opens only for a verified address, so the link the Auth emulator would have mailed is followed here. */
    private suspend fun verifyEmail(email: String) {
        val auth = FirebaseAuth.getInstance()
        requireNotNull(auth.currentUser).sendEmailVerification().await()
        val project = entry.firestore().app.options.projectId
        val codes = withContext(Dispatchers.IO) {
            JSONObject(URL("http://${BuildConfig.FIREBASE_EMULATOR_HOST}:9099/emulator/v1/projects/$project/oobCodes").readText()).getJSONArray("oobCodes")
        }
        val code = (0 until codes.length()).map(codes::getJSONObject).last { it.getString("email") == email }.getString("oobCode")
        auth.applyActionCode(code).await()
        auth.signOut()
    }

    private suspend fun grant(type: String, target: String, uid: String, scopes: Map<String, List<String>>) {
        entry.firestore().collection("profile_grants").document("${type}__${target}__$uid").set(mapOf(
            "targetType" to type, "profileId" to target, "ownerAccountId" to uid, "granteeAccountId" to uid,
            "status" to "ACTIVE", "role" to "OWNER", "revision" to 1L, "effectiveFrom" to Timestamp(0, 0),
            "scopes" to scopes, "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
    }

    /** Read at run time: the compiler would copy the constant of the build the test APK came from. */
    private val emulatorApk get() = BuildConfig::class.java.getField("USE_FIREBASE_EMULATOR").getBoolean(null)

    private fun registrations(occurrenceId: String) =
        entry.scheduler().scheduledReminders.value.filter { it.reminder.occurrenceId.endsWith("/$occurrenceId") }

    private fun alarm(occurrenceId: String): ReminderAlarm = registrations(occurrenceId).single().let {
        assertEquals(false, it.isSimulated)
        ReminderAlarm(it.scheduleId, it.reminder.occurrenceId, it.reminder.triggerAtEpochMillis, it.scheduleVersion)
    }

    /** The PendingIntent AlarmManager holds for [alarm]. */
    private fun operation(alarm: ReminderAlarm): PendingIntent? = PendingIntent.getBroadcast(
        context, 0, reminderIntent(context, alarm.scheduleId, alarm.occurrenceId), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
    )

    private fun tap(matcher: SemanticsMatcher) {
        val button = matcher and hasClickAction()
        waitFor(button)
        // A page opens above the review, which can hold a button with the same text.
        val node = compose.onAllNodes(button).onLast()
        runCatching { node.performScrollTo() } // The pinned footer does not scroll.
        node.performClick()
        compose.waitForIdle()
    }

    private fun type(value: String) {
        val field = hasContentDescription(text(R.string.g2_s17_new_dose)) and hasSetTextAction()
        waitFor(field)
        compose.onNode(field).performTextReplacement(value)
        compose.waitForIdle()
    }

    /** Moves the platform date picker to tomorrow and accepts the current time. */
    private fun pickTomorrow() {
        val date = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_MONTH, 1) }
        awaitView { it is DatePicker }
        onViews { views ->
            (views.first { it is DatePicker } as DatePicker).updateDate(
                date.get(java.util.Calendar.YEAR), date.get(java.util.Calendar.MONTH), date.get(java.util.Calendar.DAY_OF_MONTH))
            views.last { it.id == android.R.id.button1 }.performClick()
        }
        awaitView { it is android.widget.TimePicker }
        onViews { views -> views.last { it.id == android.R.id.button1 }.performClick() }
        compose.waitForIdle()
    }

    private fun awaitView(matches: (View) -> Boolean) = compose.waitUntil(15_000) {
        var found = false
        onViews { found = it.any(matches) }
        found
    }

    private fun onViews(work: (List<View>) -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync {
        fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { group.getChildAt(it).all() } }.orEmpty())
        work(WindowInspector.getGlobalWindowViews().flatMap { it.all() })
    }

    private fun waitFor(matcher: SemanticsMatcher) =
        compose.waitUntil(30_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun text(id: Int, vararg args: Any) = compose.activity.getString(id, *args)

    private fun plural(id: Int, count: Int) = compose.activity.resources.getQuantityString(id, count, count)

    private fun save(name: String) {
        compose.waitForIdle()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(1_000, 20_000)
        val bitmap = checkNotNull(automation.takeScreenshot())
        val folder = File(context.filesDir, "review113").apply { mkdirs() }
        File(folder, "emulator_$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        val KEPT = listOf("amlodipine-1", "amlodipine-2")
        val CANCELED = listOf("cefixime-1", "cefixime-2", "paracetamol-1")
        val OLD_DOSES = KEPT + CANCELED
    }
}
