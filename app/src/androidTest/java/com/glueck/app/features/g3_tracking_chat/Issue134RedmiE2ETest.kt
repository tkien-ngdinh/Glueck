package com.glueck.app.features.g3_tracking_chat

import android.graphics.Bitmap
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
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end #134 / PR #148 verification against live Firebase Emulators (:9099, :8080)
 * and the local Glueck standalone backend (:8081), saving real screenshots to `files/issue134-redmi`.
 */
@RunWith(AndroidJUnit4::class)
class Issue134RedmiE2ETest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val automation get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Test
    fun c25LiveChatAndC06VisitPdf_endToEndOnDevice() {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATOR)
        val ctx = compose.activity.applicationContext
        val auth = compose.activity.authRepository
        val startingTheme = compose.activity.themeModeManager.themeMode.value
        val clients = G4FirebaseClients(ctx, DataSourceMode.EMULATOR)
        val email = "issue134-${UUID.randomUUID()}@example.test"
        val outDir = File(ctx.filesDir, "issue134-redmi").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            setThemeAndEasy(AppThemeMode.LIGHT, easy = false)
            runBlocking {
                auth.signOut().getOrThrow()
                auth.registerEmail(email, "EmulatorTest134!", "Kiên Redmi E2E").getOrThrow()
                auth.sendEmailVerification().getOrThrow()
                clients.firebaseAuth.applyActionCode(verificationCode(email)).await()
                check(auth.refreshEmailVerification().getOrThrow())
            }

            val trackingTab = hasContentDescription(ctx.getString(R.string.nav_g3_health)) and hasClickAction()
            compose.waitUntil(45_000) { compose.onAllNodes(trackingTab).fetchSemanticsNodes().isNotEmpty() }
            val profileId = checkNotNull(auth.currentSession.value.activeProfileId)
            runBlocking { seedVisitAndVaccination(clients, profileId) }

            // 1. Open Tab 04 -> S25 Channel List
            compose.onAllNodes(trackingTab).onFirst().performClick()
            compose.waitForIdle()
            tapText(ctx.getString(R.string.g3_chat))
            waitForText(ctx.getString(R.string.g3_chat_list_title))
            saveShot(outDir, "s25_list_light.png")

            setThemeAndEasy(AppThemeMode.DARK, easy = false)
            waitForText(ctx.getString(R.string.g3_chat_list_title))
            saveShot(outDir, "s25_list_dark.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = true)
            waitForText(ctx.getString(R.string.g3_chat_list_title))
            saveShot(outDir, "s25_list_easy.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = false)

            // 2. Create real FAMILY channel via HTTP backend :8081 (auto-opens the new room!)
            tapText(ctx.getString(R.string.g3_chat_create_channel))
            compose.waitUntil(10_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
            val titleMatcher = hasSetTextAction() and hasAnyAncestor(isDialog())
            compose.onAllNodes(titleMatcher).onFirst().performTextReplacement("Gia đình Redmi")
            runCatching { closeSoftKeyboard() }
            compose.onAllNodes(hasText(ctx.getString(R.string.g3_visit_create)) and hasAnyAncestor(isDialog())).onFirst().performClick()
            waitForText(ctx.getString(R.string.g3_chat_composer_hint), timeoutMs = 25_000)

            // 3. Publish live message via :8081 -> Firestore -> UI
            val firstMsg = "Xin chào từ Redmi E2E"
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(firstMsg)
            runCatching { closeSoftKeyboard() }
            compose.onAllNodes(hasContentDescription(ctx.getString(R.string.g3_send)) and hasClickAction()).onFirst().performClick()
            waitForText(firstMsg, timeoutMs = 25_000)
            compose.waitUntil(15_000) { compose.onAllNodes(hasText("15:", substring = true) or hasText(":", substring = true)).fetchSemanticsNodes().any { true } }
            Thread.sleep(600)
            saveShot(outDir, "s25_chat_light.png")

            // 4. Tap message to trigger reply bar & send quoted reply
            compose.onAllNodes(hasText(firstMsg) and hasClickAction()).onFirst().performClick()
            compose.waitForIdle()
            val replyMsg = "Trả lời trích dẫn E2E"
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(replyMsg)
            runCatching { closeSoftKeyboard() }
            compose.onAllNodes(hasContentDescription(ctx.getString(R.string.g3_send)) and hasClickAction()).onFirst().performClick()
            waitForText(replyMsg, timeoutMs = 25_000)
            saveShot(outDir, "s25_chat_reply_light.png")

            setThemeAndEasy(AppThemeMode.DARK, easy = false)
            waitForText(replyMsg, timeoutMs = 15_000)
            saveShot(outDir, "s25_chat_dark.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = true)
            waitForText(replyMsg, timeoutMs = 15_000)
            saveShot(outDir, "s25_chat_easy.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = false)
            waitForText(replyMsg, timeoutMs = 15_000)

            // Back to channel list, then back to Tab 04
            compose.onAllNodes(hasContentDescription(ctx.getString(R.string.nav_back)) and hasClickAction()).onFirst().performClick()
            waitForText(ctx.getString(R.string.g3_chat_list_title))
            compose.onAllNodes(hasContentDescription(ctx.getString(R.string.nav_back)) and hasClickAction()).onFirst().performClick()
            waitForText(ctx.getString(R.string.g3_visit))

            // 5. Open S06 Visit Prep with seeded C21 vaccination + future visit
            tapText(ctx.getString(R.string.g3_visit))
            waitForText(ctx.getString(R.string.g3_visit_prep), timeoutMs = 20_000)
            saveShot(outDir, "s06_visit_light.png")

            setThemeAndEasy(AppThemeMode.DARK, easy = false)
            waitForText(ctx.getString(R.string.g3_visit_prep), timeoutMs = 15_000)
            saveShot(outDir, "s06_visit_dark.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = true)
            waitForText(ctx.getString(R.string.g3_visit_prep), timeoutMs = 15_000)
            saveShot(outDir, "s06_visit_easy.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = false)
            waitForText(ctx.getString(R.string.g3_visit_prep), timeoutMs = 15_000)

            // 6. Export Visit PDF with C21 scope & verify PDF viewer dialog
            val genLabel = ctx.getString(R.string.g3_visit_generate_pdf)
            compose.waitUntil(15_000) { compose.onAllNodes(hasText(genLabel)).fetchSemanticsNodes().isNotEmpty() }
            val genNode = compose.onAllNodes(hasText(genLabel)).onFirst()
            runCatching { genNode.performScrollTo() }
            genNode.performClick()
            val savedLabel = ctx.getString(R.string.g3_visit_pdf_saved)
            waitForText(savedLabel, timeoutMs = 30_000)
            val openLabel = ctx.getString(R.string.g3_visit_open_pdf)
            compose.waitUntil(15_000) { compose.onAllNodes(hasText(openLabel)).fetchSemanticsNodes().isNotEmpty() }
            val openNode = compose.onAllNodes(hasText(openLabel)).onFirst()
            runCatching { openNode.performScrollTo() }
            openNode.performClick()
            val closeLabel = ctx.getString(R.string.g3_visit_pdf_close)
            waitForText(closeLabel, timeoutMs = 15_000)
            saveShot(outDir, "s06_pdf_viewer.png")
            compose.onAllNodes(hasText(closeLabel)).onFirst().performClick()

            assertTrue("Expected screenshots in $outDir", outDir.listFiles().orEmpty().size >= 10)
        } catch (t: Throwable) {
            runCatching { saveShot(outDir, "failure_state.png") }
            runCatching { File(outDir, "failure_tree.txt").writeText(compose.onRoot(useUnmergedTree = true).printToString()) }
            throw t
        } finally {
            compose.runOnUiThread {
                compose.activity.easyModeManager.setEasyMode(false)
                compose.activity.themeModeManager.setThemeMode(startingTheme)
            }
        }
    }

    private fun setThemeAndEasy(mode: AppThemeMode, easy: Boolean) {
        compose.runOnUiThread {
            compose.activity.themeModeManager.setThemeMode(mode)
            compose.activity.easyModeManager.setEasyMode(easy)
        }
        compose.waitForIdle()
        Thread.sleep(500)
    }

    private fun tapText(text: String) {
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        val node = compose.onAllNodes(hasText(text) and hasClickAction()).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    private fun waitForText(text: String, timeoutMs: Long = 15_000) {
        compose.waitUntil(timeoutMs) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun saveShot(dir: File, name: String) {
        runCatching { automation.waitForIdle(250, 2_500) }
        Thread.sleep(300)
        val bmp = checkNotNull(automation.takeScreenshot()) { "Screenshot null for $name" }
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    private suspend fun seedVisitAndVaccination(clients: G4FirebaseClients, profileId: String) {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val profile = clients.firestore.collection("profiles").document(profileId)
        val batch = clients.firestore.batch()
        batch.set(
            profile.collection("visits").document("issue134-visit"),
            mapOf(
                "title" to "Khám định kỳ E2E",
                "scheduledAtEpochMillis" to now + day * 3,
                "revision" to 1L,
                "status" to "PLANNED",
            ),
        )
        batch.set(
            profile.collection("vaccinations").document("issue134-dose"),
            mapOf(
                "g2Kind" to "vaccination",
                "name" to "Mũi cúm mùa E2E",
                "date" to now - day * 5,
                "planned" to false,
                "version" to 1L,
                "savedAt" to FieldValue.serverTimestamp(),
            ),
        )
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
