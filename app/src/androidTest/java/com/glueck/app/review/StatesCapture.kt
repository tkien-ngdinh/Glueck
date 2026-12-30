package com.glueck.app.review

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import java.io.ByteArrayOutputStream
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Rule

/**
 * Captures screen states on their real routes with FAKE data, and writes the position and style of every
 * text next to each picture so a Figma frame can be checked against it. `-e easy true` turns EasyMode on.
 */
abstract class StatesCapture(private val directoryName: String) {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    protected val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val easy = InstrumentationRegistry.getArguments().getString("easy", "false").toBoolean()
    protected lateinit var nav: NavHostController
    protected var theme = "light"

    @After fun backOnline() = airplaneMode(false)

    protected fun capture(dark: Boolean, screen: () -> Unit) {
        theme = if (dark) "dark" else "light"
        compose.activityRule.scenario.onActivity {
            it.setContent {
                nav = rememberNavController()
                GlueckTheme(darkTheme = dark, easyMode = easy) {
                    GlueckShell(
                        languagePreference = AppLanguagePreference.VIETNAMESE,
                        onSelectLanguage = {},
                        easyMode = easy,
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

    /** The view model the current route already created. */
    protected fun <T : ViewModel> viewModel(type: Class<T>): T = compose.runOnIdle {
        ViewModelProvider(nav.currentBackStackEntry!!.viewModelStore, ViewModelProvider.NewInstanceFactory())[type]
    }

    protected fun samplePdf(): ByteArray {
        val pdf = PdfDocument()
        listOf("Phiếu khám mẫu · trang 1", "Phiếu khám mẫu · trang 2").forEachIndexed { index, text ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(420, 300, index + 1).create())
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawText(text, 32f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f })
            pdf.finishPage(page)
        }
        return ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray().also { pdf.close() }
    }

    protected fun airplaneMode(on: Boolean) {
        val output = instrumentation.uiAutomation
            .executeShellCommand("cmd connectivity airplane-mode ${if (on) "enable" else "disable"}")
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    protected fun screen(id: ScreenId) {
        val screen = GlueckScreen.byScreenId(id)
        go { navigateToScreen(screen, screen.defaultSampleArg.takeIf { id != ScreenId.S16 }) }
    }

    protected fun go(action: NavHostController.() -> Unit) {
        compose.runOnIdle { nav.action() }
        compose.waitForIdle()
    }

    protected fun string(id: Int) = compose.activity.getString(id)

    protected fun count(matcher: androidx.compose.ui.test.SemanticsMatcher) =
        compose.onAllNodes(matcher).fetchSemanticsNodes().size

    protected fun exists(id: Int) = count(hasText(string(id)) and hasClickAction()) > 0

    protected fun click(id: Int) {
        val node = compose.onAllNodes(hasText(string(id)) and hasClickAction()).onFirst()
        // Pinned buttons have no scrolling parent.
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    /** The whole display, because a dialog is a window of its own. */
    protected fun shot(code: String) {
        compose.waitForIdle()
        SystemClock.sleep(600)
        val directory = File(instrumentation.targetContext.filesDir, directoryName).apply { mkdirs() }
        val name = "vi_${code}_${theme}_${if (easy) "easy" else "normal"}"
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
