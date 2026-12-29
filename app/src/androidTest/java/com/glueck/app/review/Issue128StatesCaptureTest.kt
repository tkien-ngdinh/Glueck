package com.glueck.app.review

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.GlueckShell
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.FakeHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g1_profile_comms.ui.help.HelpViewModel
import com.glueck.app.features.g1_profile_comms.ui.profile.PickedFile
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Rule
import org.junit.Test

/**
 * Captures the states issue #128 added to S01, S16 and S18 on their real routes, with FAKE data, and
 * writes the position and style of every text next to each picture so a frame can be checked against it.
 *
 * Run one test per process: FAKE data and pictures stay in memory for as long as the process lives.
 * Needs the location permission granted beforehand. The offline state turns airplane mode on and off.
 */
class Issue128StatesCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var nav: NavHostController
    private var theme = "light"

    @After fun backOnline() = airplaneMode(false)

    @Test fun s01Light() = capture(dark = false) { profile() }

    @Test fun s01Dark() = capture(dark = true) { profile() }

    @Test fun s16Light() = capture(dark = false) { privateSpace() }

    @Test fun s16Dark() = capture(dark = true) { privateSpace() }

    @Test fun s18Light() = capture(dark = false) { help() }

    @Test fun s18Dark() = capture(dark = true) { help() }

    private fun capture(dark: Boolean, screen: () -> Unit) {
        theme = if (dark) "dark" else "light"
        compose.activityRule.scenario.onActivity {
            it.setContent {
                nav = rememberNavController()
                GlueckTheme(darkTheme = dark, easyMode = false) {
                    GlueckShell(
                        languagePreference = AppLanguagePreference.VIETNAMESE,
                        onSelectLanguage = {},
                        easyMode = false,
                        navController = nav,
                    )
                }
            }
        }
        compose.waitForIdle()
        go { navigateToTopLevelRoute(AppRoute.ProfilesComms) }
        signInAsOwner()
        screen()
    }

    private fun signInAsOwner() {
        val signedOut = hasContentDescription(string(R.string.g1_home_signed_out))
        compose.waitUntil(10_000) { exists(R.string.g1_home_sign_out) || count(signedOut) > 0 }
        if (exists(R.string.g1_home_sign_out)) {
            // Scrolled only just into view it would sit under the floating bar.
            repeat(4) {
                compose.onNodeWithTag("s01_profile").performTouchInput { swipeUp() }
                compose.waitForIdle()
            }
            click(R.string.g1_home_sign_out)
            compose.waitUntil(10_000) { count(signedOut) > 0 }
        }
        compose.onNode(signedOut).performClick()
        compose.waitForIdle()
        click(R.string.g1_account_owner)
    }

    private fun profile() {
        val viewModel = viewModel(ProfileViewModel::class.java)
        click(R.string.g1f_s01_tab_profile)
        shot("S01-details")
        click(R.string.g1_s01_edit_profile)
        shot("S01-edit")
        compose.runOnIdle { viewModel.closeProfileEdit() }

        click(R.string.g1f_s01_tab_documents)
        shot("S01-documents")
        // The system picker cannot be driven from here; the file enters where the picker would hand it over.
        compose.runOnIdle { viewModel.pickFile { PickedFile("Phiếu khám mẫu.pdf", "application/pdf", samplePdf()) } }
        compose.waitUntil(10_000) { exists(R.string.g1_save) }
        SystemClock.sleep(1_000)
        shot("S01-upload")
        compose.runOnIdle { viewModel.saveUpload() }
        compose.waitUntil(10_000) { viewModel.upload.value == null }
        compose.waitForIdle()

        // Picking another file and cancelling drops the "saved" message, which the frame does not have.
        compose.runOnIdle { viewModel.pickFile { PickedFile("Phiếu khám mẫu.pdf", "application/pdf", samplePdf()) } }
        compose.waitUntil(10_000) { viewModel.upload.value != null }
        compose.runOnIdle { viewModel.dismissUpload() }
        compose.waitUntil(10_000) { viewModel.upload.value == null && viewModel.message.value == null }

        val stored = (viewModel.state.value as UiState.Success).data.documents.first { it.mimeType == "application/pdf" }
        compose.runOnIdle { viewModel.openEvidence(stored.documentId) }
        compose.waitUntil(10_000) { exists(R.string.action_close) }
        SystemClock.sleep(1_000)
        shot("S01-preview")
        click(R.string.action_close)

        // The tab above has the same label, so the chip is the last match. Scrolled just into view it would
        // sit under the floating bar, where a touch lands on the bar.
        compose.onAllNodes(hasText(string(R.string.g1_s01_source_file)) and hasClickAction()).onLast()
            .performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.onAllNodes(hasText(string(R.string.g1_s01_filter_any_date))).onFirst().performScrollTo()
        compose.onNodeWithTag("s01_profile")
            .performTouchInput { swipeUp(startY = bottom * 0.75f, endY = bottom * 0.35f) }
        shot("S01-filter")
    }

    private fun privateSpace() {
        screen(ScreenId.S16)
        // Captures only: the real screen keeps blocking screenshots.
        compose.activityRule.scenario.onActivity {
            it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        click(R.string.g1_s16_unlock)
        if (exists(R.string.g1_s16_auth_confirm)) click(R.string.g1_s16_auth_confirm)
        if (!exists(R.string.g1f_open)) {
            listOf("Nhật ký cá nhân", "Ghi chú buổi khám").forEach { note ->
                click(R.string.g1f_s16_add)
                compose.onNode(hasSetTextAction()).performTextInput(note)
                click(R.string.g1_save)
            }
            // Locking and opening again drops the "saved" message.
            click(R.string.g1f_s16_lock)
            click(R.string.g1_s16_unlock)
            if (exists(R.string.g1_s16_auth_confirm)) click(R.string.g1_s16_auth_confirm)
        }
        shot("S16-notes")
        click(R.string.g1_s16_data_title)
        shot("S16-data")
        click(R.string.g1_s16_clear_ai)
        shot("S16-clear")
        click(R.string.g1_cancel)
        go { popBackStack() }
    }

    private fun help() {
        screen(ScreenId.S18)
        val viewModel = viewModel(HelpViewModel::class.java)
        val requests = requestsOf(viewModel)
        val before = requests.value
        try {
            compose.onAllNodes(hasText(string(R.string.g1_account_family_caregiver)) and hasClickAction()).onFirst()
                .performScrollTo().performClick()
            compose.onAllNodes(hasText(string(R.string.g1_s18_attach_location)) and hasClickAction()).onFirst()
                .performScrollTo().performClick()
            SystemClock.sleep(1_000)
            shot("S18-location")

            val now = System.currentTimeMillis()
            val card = LocationShareCardRef("share-demo", "p-demo", LocationShareMode.SNAPSHOT, now, now + 15 * 60_000)
            compose.runOnIdle { requests.value = before.mapValues { it.value.copy(locationShare = card) } }
            compose.onNode(hasText(string(R.string.g1_s18_requests), substring = true) and hasClickAction())
                .performScrollTo().performClick()
            compose.waitForIdle()
            compose.onAllNodes(hasText(string(R.string.g1_s18_claim)) and hasClickAction()).onFirst().performScrollTo()
            compose.onAllNodes(isRoot()).onFirst().performTouchInput { swipeUp() }
            shot("S18-request")
            go { popBackStack() }

            compose.runOnIdle { requests.value = mapOf(overdueRequest(now)) }
            screen(ScreenId.S18)
            shot("S18-overdue")
            go { popBackStack() }

            compose.runOnIdle { requests.value = before }
            airplaneMode(true)
            screen(ScreenId.S18)
            compose.waitUntil(10_000) { count(hasText(string(R.string.g1_s18_offline_title))) > 0 }
            shot("S18-offline")
            airplaneMode(false)
            go { popBackStack() }
        } finally {
            requests.value = before
        }
    }

    private fun overdueRequest(now: Long) = "help-overdue" to HelpRequest(
        requestId = "help-overdue",
        requesterAccountId = "fake-owner-001",
        reason = HelpReason.TRANSPORT,
        note = "",
        recipientAccountIds = setOf("fake-family_caregiver-001"),
        status = HelpStatus.WAITING,
        claim = null,
        createdAtEpochMillis = now - 20 * 60_000,
        respondByEpochMillis = now - 5 * 60_000,
        revision = 1,
    )

    /** FAKE has no way to age a request, so the capture writes one straight into its store. */
    @Suppress("UNCHECKED_CAST")
    private fun requestsOf(viewModel: HelpViewModel): MutableStateFlow<Map<String, HelpRequest>> {
        val repository = HelpViewModel::class.java.getDeclaredField("repository")
            .apply { isAccessible = true }.get(viewModel)
        return FakeHelpRequestRepository::class.java.getDeclaredField("requests")
            .apply { isAccessible = true }.get(repository) as MutableStateFlow<Map<String, HelpRequest>>
    }

    /** The view model the current route already created. */
    private fun <T : ViewModel> viewModel(type: Class<T>): T = compose.runOnIdle {
        ViewModelProvider(nav.currentBackStackEntry!!.viewModelStore, ViewModelProvider.NewInstanceFactory())[type]
    }

    private fun samplePdf(): ByteArray {
        val pdf = PdfDocument()
        listOf("Phiếu khám mẫu · trang 1", "Phiếu khám mẫu · trang 2").forEachIndexed { index, text ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(420, 300, index + 1).create())
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawText(text, 32f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f })
            pdf.finishPage(page)
        }
        return ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray().also { pdf.close() }
    }

    private fun airplaneMode(on: Boolean) {
        val output = instrumentation.uiAutomation
            .executeShellCommand("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}")
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    private fun screen(id: ScreenId) {
        val screen = GlueckScreen.byScreenId(id)
        go { navigateToScreen(screen, screen.defaultSampleArg.takeIf { id != ScreenId.S16 }) }
    }

    private fun go(action: NavHostController.() -> Unit) {
        compose.runOnIdle { nav.action() }
        compose.waitForIdle()
    }

    private fun string(id: Int) = compose.activity.getString(id)

    private fun count(matcher: androidx.compose.ui.test.SemanticsMatcher) =
        compose.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun exists(id: Int) = count(hasText(string(id)) and hasClickAction()) > 0

    private fun click(id: Int) {
        val node = compose.onAllNodes(hasText(string(id)) and hasClickAction()).onFirst()
        // Pinned buttons have no scrolling parent.
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    /** The whole display, because a dialog is a window of its own. */
    private fun shot(code: String) {
        compose.waitForIdle()
        SystemClock.sleep(600)
        val directory = File(instrumentation.targetContext.filesDir, "review128").apply { mkdirs() }
        val name = "vi_${code}_${theme}_normal"
        // Released at once: a full-screen picture holds about 10 MB, enough to get the app killed on a small AVD.
        val picture = picture()
        try {
            File(directory, "$name.png").outputStream().use {
                check(picture.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            picture.recycle()
        }
        val roots = compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val layout = JSONArray(roots.map { root -> JSONArray().also { describe(root, it) } })
        File(directory, "$name.json").writeText(layout.toString())
    }

    /** The screenshot call returns null now and then on an emulator. */
    private fun picture(): Bitmap {
        repeat(5) {
            instrumentation.uiAutomation.takeScreenshot()?.let { return it }
            SystemClock.sleep(500)
        }
        error("No screenshot")
    }

    private fun describe(node: SemanticsNode, into: JSONArray) {
        val at = node.positionOnScreen
        val item = JSONObject()
            .put("x", at.x.toDouble()).put("y", at.y.toDouble())
            .put("w", node.size.width).put("h", node.size.height)
        node.config.getOrNull(SemanticsProperties.Role)?.let { item.put("role", it.toString()) }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.let { item.put("label", it.joinToString()) }
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        results.firstOrNull()?.let { result ->
            val style = result.layoutInput.style
            item.put("text", result.layoutInput.text.text)
                .put("size", style.fontSize.value.toDouble())
                .put("weight", style.fontWeight?.weight ?: 400)
                .put("tracking", style.letterSpacing.value.toDouble().takeIf { !it.isNaN() } ?: 0.0)
                .put("color", java.lang.Long.toHexString(style.color.value.toLong() ushr 32))
                .put(
                    "lines",
                    JSONArray(
                        (0 until result.lineCount).map {
                            JSONObject()
                                .put("start", result.getLineStart(it)).put("end", result.getLineEnd(it))
                                .put("left", result.getLineLeft(it).toDouble())
                                .put("baseline", result.getLineBaseline(it).toDouble())
                        },
                    ),
                )
        }
        into.put(item)
        node.children.forEach { describe(it, into) }
    }
}
