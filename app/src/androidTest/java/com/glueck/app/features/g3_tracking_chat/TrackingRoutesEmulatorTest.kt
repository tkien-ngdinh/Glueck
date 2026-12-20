package com.glueck.app.features.g3_tracking_chat

import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.BuildConfig
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FieldValue
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackingRoutesEmulatorTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test fun journalHistoryAndMaternalFormsUseTheSignedInProfile() {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATOR)
        val ctx = compose.activity.applicationContext
        val auth = compose.activity.authRepository
        val clients = G4FirebaseClients(ctx, DataSourceMode.EMULATOR)
        val email = "issue111-${UUID.randomUUID()}@example.test"
        try {
            runBlocking {
                auth.signOut().getOrThrow()
                auth.registerEmail(email, "EmulatorTest111!", "Issue 111").getOrThrow()
                auth.sendEmailVerification().getOrThrow()
                clients.firebaseAuth.applyActionCode(verificationCode(email)).await()
                check(auth.refreshEmailVerification().getOrThrow())
            }
            val trackingTab = hasContentDescription(ctx.getString(R.string.nav_g3_health)) and hasClickAction()
            compose.waitUntil(45_000) { compose.onAllNodes(trackingTab).fetchSemanticsNodes().isNotEmpty() }
            val profileId = checkNotNull(auth.currentSession.value.activeProfileId)
            runBlocking { seed(clients, profileId) }
            compose.onAllNodes(trackingTab).onFirst().performClick()
            tap(R.string.g3_journal)
            tap(R.string.showcase_s07_history)
            tap(R.string.g3_threshold_edit)
            capture("S07-threshold-form")
            val upper = ctx.getString(R.string.g3_threshold_max, ctx.getString(R.string.g3_unit_mmhg))
            compose.onNode(hasText(upper)).performTextReplacement("125")
            tap(R.string.g3_save)
            val threshold = ctx.getString(R.string.g3_threshold_max_value, "125", ctx.getString(R.string.g3_unit_mmhg))
            waitFor(threshold)
            capture("S07-history")
            val marker = hasText("Khám định kỳ", substring = true)
            compose.waitUntil(20_000) { compose.onAllNodes(marker).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(marker and hasClickAction()).onFirst().bringIntoView().performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
            capture("S07-visit-marker")
            tap(R.string.action_close)

            tap(R.string.g3_step_session)
            tap(R.string.g3_step_start)
            val fallback = ctx.getString(R.string.g3_step_unavailable)
            val permission = ctx.getString(R.string.g3_step_permission)
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(fallback).or(hasText(permission)).or(hasText(ctx.getString(R.string.g3_step_end))))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            capture("S07-step-session")

            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            waitFor(ctx.getString(R.string.g3_threshold_edit))
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            waitFor(ctx.getString(R.string.showcase_s07_history))
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            tap(R.string.g3_growth)
            val growthValue = ctx.getString(R.string.g3_value_unit, "11,8", ctx.getString(R.string.g3_unit_kg))
            waitFor(growthValue)
            val growth = hasText(growthValue)
            compose.waitUntil(15_000) {
                compose.onAllNodes(growth).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(hasText(ctx.getString(R.string.state_loading))).fetchSemanticsNodes().isEmpty()
            }
            capture("S08-growth", compose.onRoot().captureToImage().asAndroidBitmap())
            tap(R.string.g3_pregnancy)
            tap(R.string.g3_record_add)
            capture("S08-pregnancy-form")
            compose.onNode(hasText(ctx.getString(R.string.g3_pregnancy_week))).performTextReplacement("16")
            tap(R.string.g3_save)
            waitFor(ctx.getString(R.string.g3_pregnancy_week_value, 16))
            tap(R.string.g3_record_edit)
            compose.onNode(hasText(ctx.getString(R.string.g3_pregnancy_week))).performTextReplacement("17")
            tap(R.string.g3_save)
            waitFor(ctx.getString(R.string.g3_pregnancy_week_value, 17))
            capture("S08-pregnancy")
            tap(R.string.g3_record_delete)
            compose.onNode(hasText(ctx.getString(R.string.g3_record_delete)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            waitFor(ctx.getString(R.string.g3_no_record))

            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            tap(R.string.g3_baby_journal)
            tap(R.string.g3_record_add)
            tap(R.string.g3_baby_diaper)
            tap(R.string.g3_save)
            waitFor(ctx.getString(R.string.g3_record_delete))
            waitFor(ctx.getString(R.string.g3_baby_diaper))
            capture("S08-baby")
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            tap(R.string.g3_vaccines)
            waitFor(ctx.getString(R.string.g3_dose_open))
            capture("S08-vaccination")
            compose.runOnUiThread {
                compose.activity.easyModeManager.setEasyMode(true)
            }
            compose.waitForIdle()
            capture("S08-vaccination-easy")
            compose.runOnUiThread { AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES) }
            val vaccinationAction = hasText(ctx.getString(R.string.g3_dose_open))
            val trackingMenu = hasText(ctx.getString(R.string.g3_growth)) and hasClickAction()
            compose.waitUntil(45_000) {
                compose.onAllNodes(vaccinationAction.or(trackingMenu).or(trackingTab)).fetchSemanticsNodes().isNotEmpty()
            }
            if (compose.onAllNodes(vaccinationAction).fetchSemanticsNodes().isEmpty()) {
                if (compose.onAllNodes(trackingMenu).fetchSemanticsNodes().isEmpty()) {
                    compose.onAllNodes(trackingTab).onFirst().performClick()
                }
                tap(R.string.g3_growth)
                tap(R.string.g3_vaccines)
            }
            waitFor(ctx.getString(R.string.g3_dose_open))
            capture("S08-vaccination-dark-easy")
        } finally {
            compose.runOnUiThread {
                compose.activity.easyModeManager.setEasyMode(false)
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
            runBlocking { auth.signOut().getOrThrow() }
        }
    }

    private fun tap(res: Int) {
        val text = compose.activity.getString(res)
        val matcher = (hasText(text) or hasContentDescription(text)) and hasClickAction()
        compose.waitUntil(25_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(matcher).onFirst().bringIntoView().performClick()
    }

    private fun waitFor(text: String) {
        val matcher = hasText(text)
        compose.waitUntil(25_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(matcher).onFirst().bringIntoView().assertIsDisplayed()
    }

    private fun SemanticsNodeInteraction.bringIntoView(): SemanticsNodeInteraction =
        if (runCatching { assertIsDisplayed() }.isSuccess) this else performScrollTo()

    private fun capture(name: String, frame: Bitmap? = null) {
        val dir = File(compose.activity.filesDir, "issue111-ui").apply { mkdirs() }
        compose.waitForIdle()
        val bitmap = frame ?: checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private suspend fun seed(clients: G4FirebaseClients, profileId: String) {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val profile = clients.firestore.collection("profiles").document(profileId)
        val batch = clients.firestore.batch()
        listOf(118, 121, 125).forEachIndexed { index, value ->
            batch.set(profile.collection("health_logs").document("issue111-$index"), mapOf(
                "metric" to "BloodPressureSystolic", "value" to value, "source" to "MANUAL",
                "occurredAtEpochMillis" to now - day * (3 - index), "recordedAt" to FieldValue.serverTimestamp(),
            ))
        }
        batch.set(profile.collection("visits").document("issue111-visit"), mapOf(
            "title" to "Khám định kỳ", "scheduledAtEpochMillis" to now - day * 2, "revision" to 1L, "status" to "COMPLETED",
        ))
        batch.set(profile.collection("maternal_child").document("issue111-growth"), mapOf(
            "type" to "CHILD_MEASUREMENT", "measuredEpochDay" to now / day, "birthEpochDay" to now / day - 530,
            "sex" to "GIRLS", "position" to "LYING", "weightKg" to 11.8, "lengthOrHeightCm" to 83.5,
        ))
        batch.set(profile.collection("vaccinations").document("issue111-dose"), mapOf(
            "g2Kind" to "vaccination", "name" to "Mũi tiêm mẫu", "date" to now + day, "planned" to true,
            "version" to 1L, "savedAt" to FieldValue.serverTimestamp(),
        ))
        batch.commit().await()
    }

    private fun verificationCode(email: String): String {
        val project = checkNotNull(FirebaseApp.getInstance().options.projectId)
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        val connection = URL("http://$host:9099/emulator/v1/projects/$project/oobCodes").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            val payload = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val codes = payload.getJSONArray("oobCodes")
            return (codes.length() - 1 downTo 0).asSequence()
                .map(codes::getJSONObject)
                .first { it.getString("email") == email && it.getString("requestType") == "VERIFY_EMAIL" }
                .getString("oobCode")
        } finally {
            connection.disconnect()
        }
    }
}
