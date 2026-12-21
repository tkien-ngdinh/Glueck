package com.glueck.app.features.g3_tracking_chat

import android.graphics.Bitmap
import android.graphics.Color
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.BuildConfig
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.data.AppThemeMode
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
        val startingTheme = compose.activity.themeModeManager.themeMode.value
        val clients = G4FirebaseClients(ctx, DataSourceMode.EMULATOR)
        val email = "issue111-${UUID.randomUUID()}@example.test"
        try {
            compose.runOnUiThread { compose.activity.themeModeManager.setThemeMode(AppThemeMode.LIGHT) }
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
            listOf(R.string.g3_visit, R.string.g3_journal, R.string.g3_growth, R.string.g3_goals, R.string.g3_chat).forEach { label ->
                compose.onNode(hasText(ctx.getString(label)) and hasClickAction()).bringIntoView().assertIsDisplayed()
            }
            capture("TAB04-sang")
            tap(R.string.g3_journal)
            capture("S07-ghi-chi-so-sang")
            tap(R.string.showcase_s07_history)
            waitFor("Khám định kỳ")
            capture("S07-lich-su-sang")
            val marker = hasText("Khám định kỳ")
            compose.onAllNodes(marker and hasClickAction()).onFirst().bringIntoView().performClick()
            compose.waitUntil(10_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
            tap(R.string.action_close)

            tap(R.string.g3_user_threshold)
            capture("S07-nguong-sang")
            input(R.string.g3_threshold_lower, "140")
            input(R.string.g3_threshold_upper, "125")
            tap(R.string.g3_threshold_save)
            waitFor(ctx.getString(R.string.g3_threshold_invalid))
            capture("S07-nguong-nhap-sai-sang")
            input(R.string.g3_threshold_lower, "")
            tap(R.string.g3_threshold_save)
            val threshold = ctx.getString(R.string.g3_value_unit, "125", ctx.getString(R.string.g3_unit_mmhg))
            waitFor(threshold)
            capture("S07-nguong-da-luu-sang")

            back()
            back()
            waitFor(ctx.getString(R.string.showcase_s07_history))
            tap(R.string.showcase_s07_metric_bp)
            tap(R.string.g3_steps)
            capture("S07-buoc-chan-sang")
            waitFor(ctx.getString(R.string.g3_step_begin))
            if (InstrumentationRegistry.getArguments().getString("physicalSteps") == "true") {
                tap(R.string.g3_step_begin)
                waitFor(ctx.getString(R.string.g3_step_active))
                val recordedCount = SemanticsMatcher("at least five steps") { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                        (it.text.toIntOrNull() ?: 0) >= 5
                    }
                }
                compose.waitUntil(180_000) { compose.onAllNodes(recordedCount).fetchSemanticsNodes().isNotEmpty() }
                tap(R.string.g3_step_stop)
                waitFor(ctx.getString(R.string.g3_step_pending))
                val countText = compose.onNode(recordedCount).fetchSemanticsNode()
                    .config[SemanticsProperties.Text].first().text
                capture("S07-buoc-chan-cam-bien-sang")
                tap(R.string.g3_save)
                waitFor(ctx.getString(R.string.g3_history_title))
                waitFor(countText)
                capture("S07-buoc-chan-cam-bien-da-luu-sang")
                return
            }
            tap(R.string.g3_manual)
            waitFor(ctx.getString(R.string.g3_step_manual_title))
            input(R.string.g3_step_number, "240")
            closeSoftKeyboard()
            capture("S07-buoc-chan-nhap-tay-sang")
            tap(R.string.g3_save)
            waitFor(ctx.getString(R.string.g3_history_title))
            waitFor("240")

            back()
            back()
            tap(R.string.g3_growth)
            val growthValue = ctx.getString(R.string.g3_value_unit, "11,8", ctx.getString(R.string.g3_unit_kg))
            waitFor(growthValue)
            val growth = hasText(growthValue)
            compose.waitUntil(15_000) {
                compose.onAllNodes(growth).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(hasText(ctx.getString(R.string.state_loading))).fetchSemanticsNodes().isEmpty()
            }
            capture("S08-tang-truong-sang")
            tap(R.string.g3_pregnancy)
            tap(R.string.g3_pregnancy_add)
            capture("S08-thai-ky-them-sang")
            input(R.string.g3_pregnancy_week, "16")
            tap(R.string.g3_pregnancy_save)
            waitFor(ctx.getString(R.string.g3_pregnancy_week_value, 16))
            tap(R.string.g3_record_edit_short)
            capture("S08-thai-ky-sua-sang")
            input(R.string.g3_pregnancy_week, "17")
            tap(R.string.g3_pregnancy_save)
            waitFor(ctx.getString(R.string.g3_pregnancy_week_value, 17))
            capture("S08-thai-ky-sang")
            tap(R.string.g3_record_delete_confirm)
            capture("S08-thai-ky-xac-nhan-xoa-sang")
            compose.onNode(hasText(ctx.getString(R.string.g3_pregnancy_confirm_delete)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            waitFor(ctx.getString(R.string.g3_pregnancy_empty))
            capture("S08-thai-ky-rong-sang")

            back()
            tap(R.string.g3_baby_journal)
            tap(R.string.g3_baby_add)
            capture("S08-nhat-ky-be-them-bu-sang")
            tap(R.string.g3_baby_diaper_short)
            tap(R.string.g3_baby_wet)
            input(R.string.g3_baby_notes, "Thay tã sau khi bé thức dậy")
            capture("S08-nhat-ky-be-them-ta-sang")
            tap(R.string.g3_baby_save)
            waitFor(ctx.getString(R.string.g3_baby_diaper))
            capture("S08-nhat-ky-be-sang")
            back()
            tap(R.string.g3_vaccines)
            waitFor(ctx.getString(R.string.g3_dose_open))
            waitFor("Mũi tiêm mẫu")
            capture("S08-tiem-chung-sang")

            compose.runOnUiThread { compose.activity.themeModeManager.setThemeMode(AppThemeMode.DARK) }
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
            waitFor("Mũi tiêm mẫu")
            capture("S08-tiem-chung-toi")
            compose.runOnUiThread { compose.activity.easyModeManager.setEasyMode(true) }
            compose.waitForIdle()
            capture("S08-tiem-chung-toi-easy")
            compose.runOnUiThread { compose.activity.easyModeManager.setEasyMode(false) }
            back()
            waitFor(growthValue)
            capture("S08-tang-truong-toi")
            tap(R.string.g3_pregnancy)
            tap(R.string.g3_pregnancy_add)
            capture("S08-thai-ky-them-toi")
            back()
            back()
            tap(R.string.g3_baby_journal)
            waitFor(ctx.getString(R.string.g3_baby_add))
            capture("S08-nhat-ky-be-toi")
            back()
            back()
            capture("TAB04-toi")
            tap(R.string.g3_journal)
            tap(R.string.showcase_s07_history)
            waitFor("Khám định kỳ")
            capture("S07-lich-su-toi")
            tap(R.string.g3_user_threshold)
            waitFor(threshold)
            capture("S07-nguong-toi")
            back()
            back()
            waitFor(ctx.getString(R.string.showcase_s07_history))
            tap(R.string.showcase_s07_metric_bp)
            tap(R.string.g3_steps)
            waitFor(ctx.getString(R.string.g3_step_begin))
            capture("S07-buoc-chan-toi")
            tap(R.string.g3_manual)
            input(R.string.g3_step_number, "240")
            closeSoftKeyboard()
            capture("S07-buoc-chan-nhap-tay-toi")
        } finally {
            compose.runOnUiThread {
                compose.activity.easyModeManager.setEasyMode(false)
                compose.activity.themeModeManager.setThemeMode(startingTheme)
            }
            runBlocking { auth.signOut().getOrThrow() }
        }
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun input(res: Int, text: String) {
        val label = compose.activity.getString(res)
        val node = compose.onNode(hasContentDescription(label) and hasSetTextAction())
        node.bringIntoView().performTextReplacement(text)
    }

    private fun tap(res: Int) {
        val text = compose.activity.getString(res)
        val matcher = (hasText(text) or hasContentDescription(text)) and hasClickAction()
        compose.waitUntil(25_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(matcher).onFirst().bringIntoView().performSemanticsAction(SemanticsActions.OnClick) { it() }
    }

    private fun waitFor(text: String) {
        val matcher = hasText(text)
        try {
            compose.waitUntil(25_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("Missing $text on screen:\n" + compose.onRoot().printToString(maxDepth = 5), error)
        }
        compose.onAllNodes(matcher).onFirst().bringIntoView().assertIsDisplayed()
    }

    private fun SemanticsNodeInteraction.bringIntoView(): SemanticsNodeInteraction =
        if (runCatching { assertIsDisplayed() }.isSuccess) this else performScrollTo()

    private fun capture(name: String) {
        val dir = File(compose.activity.filesDir, "issue111-v2-ui").apply { mkdirs() }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        compose.waitForIdle()
        val window = automation.rootInActiveWindow
        if (window != null && window.packageName?.toString() in setOf("android", "com.android.systemui")) {
            val systemDialog = window.findAccessibilityNodeInfosByText("Giao diện người dùng hệ thống không phản hồi").isNotEmpty() ||
                window.findAccessibilityNodeInfosByText("System UI isn't responding").isNotEmpty()
            if (systemDialog) {
                val dismiss = window.findAccessibilityNodeInfosByText("Đợi").firstOrNull()
                    ?: window.findAccessibilityNodeInfosByText("Wait").firstOrNull()
                dismiss?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        }
        runCatching { automation.waitForIdle(250, 3_000) }
        instrumentation.waitForIdleSync()
        val dark = name.endsWith("-toi") || name.endsWith("-toi-easy")
        repeat(20) {
            val bitmap = checkNotNull(automation.takeScreenshot())
            val background = bitmap.getPixel(bitmap.width / 100, bitmap.height * 8 / 100)
            // The first Firestore frame can reach Compose before SurfaceFlinger has drawn the hero card.
            val hero = bitmap.getPixel(bitmap.width * 85 / 100, bitmap.height * 29 / 100)
            val heroReady = !name.startsWith("S08-tang-truong") || Color.green(hero) - Color.red(hero) > 12
            val navGlass = bitmap.getPixel((bitmap.width * .09).toInt(), (bitmap.height * .937).toInt())
            val navReady = !name.startsWith("TAB04-") || (Color.red(navGlass) < 110) == dark
            if ((Color.red(background) < 85) == dark && heroReady && navReady) {
                File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
                return
            }
            bitmap.recycle()
            Thread.sleep(150)
        }
        error("Android did not render the expected theme or chart for $name")
    }

    private suspend fun seed(clients: G4FirebaseClients, profileId: String) {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val profile = clients.firestore.collection("profiles").document(profileId)
        val batch = clients.firestore.batch()
        val systolic = listOf(120, 124, 117, 128, 122, 116, 125)
        val diastolic = listOf(79, 83, 80, 87, 81, 84, 80)
        systolic.forEachIndexed { index, value ->
            val recorded = now - day * (systolic.lastIndex - index)
            batch.set(profile.collection("health_logs").document("issue111-diastolic-$index"), mapOf(
                "metric" to "BloodPressureDiastolic", "value" to diastolic[index], "source" to "MANUAL",
                "occurredAtEpochMillis" to recorded, "recordedAt" to FieldValue.serverTimestamp(),
            ))
            batch.set(profile.collection("health_logs").document("issue111-$index"), mapOf(
                "metric" to "BloodPressureSystolic", "value" to value, "source" to "MANUAL",
                "occurredAtEpochMillis" to recorded, "recordedAt" to FieldValue.serverTimestamp(),
            ))
        }
        batch.set(profile.collection("visits").document("issue111-visit"), mapOf(
            "title" to "Khám định kỳ", "scheduledAtEpochMillis" to now - day * 2, "revision" to 1L, "status" to "COMPLETED",
        ))
        batch.set(profile.collection("maternal_child").document("issue111-growth"), mapOf(
            "type" to "CHILD_MEASUREMENT", "measuredEpochDay" to now / day - 1, "birthEpochDay" to now / day - 730,
            "sex" to "GIRLS", "position" to "LYING", "weightKg" to 11.8, "lengthOrHeightCm" to 83.5,
        ))
        batch.set(profile.collection("vaccinations").document("issue111-dose"), mapOf(
            "g2Kind" to "vaccination", "name" to "Mũi tiêm mẫu", "date" to now + day, "planned" to true,
            "version" to 1L, "savedAt" to FieldValue.serverTimestamp(),
        ))
        batch.set(profile.collection("vaccinations").document("issue111-dose-two"), mapOf(
            "g2Kind" to "vaccination", "name" to "Mũi hẹn mẫu", "date" to now + day * 4, "planned" to true,
            "version" to 1L, "savedAt" to FieldValue.serverTimestamp(),
        ))
        listOf("Mũi đã ghi mẫu 01", "Mũi đã ghi mẫu 02").forEachIndexed { index, label ->
            batch.set(profile.collection("vaccinations").document("issue111-dose-past-$index"), mapOf(
                "g2Kind" to "vaccination", "name" to label, "date" to now - day * (14 + index * 30), "planned" to false,
                "version" to 1L, "savedAt" to FieldValue.serverTimestamp(),
            ))
        }
        listOf("FEEDING" to 15, "SLEEP" to 45).forEachIndexed { index, (kind, duration) ->
            batch.set(profile.collection("maternal_child").document("issue111-event-$index"), mapOf(
                "type" to kind, "occurredAtEpochMillis" to now - (index + 1) * 900_000L,
                "durationMinutes" to duration,
            ))
        }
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
