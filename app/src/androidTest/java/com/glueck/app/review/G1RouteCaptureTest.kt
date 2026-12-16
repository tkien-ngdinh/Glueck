package com.glueck.app.review

import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.espresso.Espresso
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasSetTextAction
import android.os.SystemClock
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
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
import java.io.File
import org.junit.Rule
import org.junit.Test

/**
 * Captures the five account frames and the five G1 frames of issue #73 on the real routes, with FAKE
 * data. On the way it checks that `End call` stays on screen while connecting and in call (issue #82).
 */
class G1RouteCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val easy = InstrumentationRegistry.getArguments().getString("easy", "false").toBoolean()
    /** `-e frameWidth 412` lays out at the Figma width on a phone whose density cannot be changed. */
    private val frameWidth = InstrumentationRegistry.getArguments().getString("frameWidth")?.toFloat()
    private lateinit var nav: NavHostController
    private var theme = "light"
    private val failures = mutableListOf<String>()

    @Test fun light() = captureAll(dark = false)

    @Test fun dark() = captureAll(dark = true)

    private fun captureAll(dark: Boolean) {
        theme = if (dark) "dark" else "light"
        compose.activityRule.scenario.onActivity {
            val resources = it.resources
            it.setContent {
                nav = rememberNavController()
                val device = LocalDensity.current
                val density = frameWidth
                    ?.let { width -> Density(resources.displayMetrics.widthPixels / width, device.fontScale) }
                    ?: device
                CompositionLocalProvider(LocalDensity provides density) {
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
        }
        compose.waitForIdle()
        go { navigateToTopLevelRoute(AppRoute.ProfilesComms) }

        // The FAKE session outlives a test method, and the tab shows nothing until the session loads.
        compose.waitUntil(10_000) {
            exists(R.string.g1_home_sign_out) ||
                compose.onAllNodes(hasContentDescription(string(R.string.g1_home_signed_out)))
                    .fetchSemanticsNodes().isNotEmpty()
        }
        if (exists(R.string.g1_home_sign_out)) {
            // Scrolled only just into view it would sit under the floating bar, so scroll to the end first.
            scrollProfileToEnd()
            compose.onNode(hasText(string(R.string.g1_home_sign_out)) and hasClickAction()).performClick()
        }
        // Signing out is asynchronous.
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("account_login").fetchSemanticsNodes().isNotEmpty() }

        step("APP-LOGIN") {
            shot("APP-LOGIN")
            keyboard("APP-LOGIN", R.string.g1a_email)
        }
        account("APP-SIGNUP", "account/signup", R.string.g1a_name)
        account("APP-FORGOT", "account/forgot", R.string.g1a_email)
        account("APP-RESET-SENT", "account/reset-sent?email=minhanh%40example.com")
        account("APP-VERIFY-EMAIL", "account/verify?email=minhanh%40example.com")

        step("S01") {
            compose.onNode(hasContentDescription(string(R.string.g1_home_signed_out))).performClick()
            compose.waitForIdle()
            click(R.string.g1_account_owner)
            shot("S01")
            scrollProfileToEnd()
            shot("S01", "_scroll")
        }
        step("S16") {
            seedNotes()
            screen(ScreenId.S16, null)
            shot("S16-locked")
            unlock()
            shot("S16")
            back()
        }
        step("S18") {
            screen(ScreenId.S18, GlueckScreen.byScreenId(ScreenId.S18).defaultSampleArg)
            shot("S18")
            compose.onNode(hasContentDescription(string(R.string.g1_s18_note_label))).performScrollTo().performClick()
            keyboard("S18", R.string.g1_s18_note_label)
            back()
        }
        step("S19") {
            screen(ScreenId.S19, GlueckScreen.byScreenId(ScreenId.S19).defaultSampleArg)
            // A pack left by the other theme's run is shown straight away.
            if (exists(R.string.g1_s19_prepare)) {
                shot("S19-select")
                click(R.string.g1_demo_prescription_title)
                click(R.string.g1_s19_prepare)
            }
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(string(R.string.g1f_s19_saved))).fetchSemanticsNodes().isNotEmpty()
            }
            shot("S19")
            back()
        }
        step("S11") { call() }

        check(failures.isEmpty()) { failures.joinToString("\n") }
    }

    private fun call() {
        screen(ScreenId.S11, GlueckScreen.byScreenId(ScreenId.S11).defaultSampleArg)
        shot("S11-contacts")
        compose.onAllNodes(hasText(string(R.string.g1_s11_video_call)) and hasClickAction()).onFirst()
            .performScrollTo().performClick()
        compose.waitForIdle()
        shot("S11-ringing")
        demo(R.string.g1_s11_sim_accept)
        endCall().assertIsDisplayed()
        shot("S11")
        demo(R.string.g1_s11_sim_connected)
        endCall().assertIsDisplayed()
        shot("S11-in-call")
        endCall().performClick()
        compose.waitForIdle()
        shot("S11-ended")
        back()
    }

    private fun scrollProfileToEnd() = repeat(4) {
        compose.onNodeWithTag("s01_profile").performTouchInput { swipeUp() }
        compose.waitForIdle()
    }

    private fun unlock() {
        click(R.string.g1_s16_unlock)
        if (exists(R.string.g1_s16_auth_confirm)) click(R.string.g1_s16_auth_confirm)
    }

    /** The frame shows two saved notes. Leaving afterwards drops the "saved" message and locks again. */
    private fun seedNotes() {
        screen(ScreenId.S16, null)
        unlock()
        if (!exists(R.string.g1f_open)) {
            listOf("Nhật ký cá nhân", "Ghi chú buổi khám").forEach { note ->
                click(R.string.g1f_s16_add)
                compose.onNode(hasSetTextAction()).performTextInput(note)
                click(R.string.g1_save)
            }
        }
        back()
    }

    /** A screenshot of the whole display, because the app's own capture leaves the keyboard out. */
    private fun keyboard(code: String, field: Int) {
        compose.onNode(hasSetTextAction() and hasContentDescription(string(field)))
            .performScrollTo().performClick()
        compose.waitForIdle()
        SystemClock.sleep(1_500)
        save(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot(), code, "_ime")
        Espresso.closeSoftKeyboard()
        compose.waitForIdle()
    }

    private fun demo(action: Int) {
        compose.onNodeWithTag("s11_demo").performTouchInput { longClick() }
        compose.waitForIdle()
        click(action)
        if (exists(R.string.action_close)) {
            compose.onAllNodes(hasText(string(R.string.action_close)) and hasClickAction()).onFirst().performClick()
            compose.waitForIdle()
        }
    }

    private fun endCall(): SemanticsNodeInteraction {
        val end = string(R.string.g1_s11_end)
        return compose.onNode((hasContentDescription(end) or hasText(end)) and hasClickAction())
    }

    private fun account(code: String, route: String, keyboardField: Int? = null) = step(code) {
        go { navigate(route) }
        shot(code)
        keyboardField?.let { keyboard(code, it) }
        back()
    }

    private fun screen(id: ScreenId, argument: String?) = go { navigateToScreen(GlueckScreen.byScreenId(id), argument) }

    private fun back() = go { popBackStack() }

    private fun go(action: NavHostController.() -> Unit) {
        compose.runOnIdle { nav.action() }
        compose.waitForIdle()
    }

    /** One broken screen must not hide the others. */
    private fun step(name: String, block: () -> Unit) {
        runCatching(block).onFailure {
            failures += "$name: ${it.message?.take(300)}"
            go { popBackStack(AppRoute.ProfilesComms.route, inclusive = false) }
        }
    }

    private fun string(id: Int) = compose.activity.getString(id)

    private fun exists(id: Int) = compose.onAllNodes(hasText(string(id)) and hasClickAction())
        .fetchSemanticsNodes().isNotEmpty()

    private fun click(id: Int) {
        val node = compose.onAllNodes(hasText(string(id)) and hasClickAction()).onFirst()
        // Pinned buttons have no scrolling parent.
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    private fun shot(code: String, suffix: String = "") {
        compose.waitForIdle()
        save(compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap(), code, suffix)
    }

    private fun save(bitmap: Bitmap, code: String, suffix: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "review89").apply { mkdirs() }
        val mode = if (easy) "easy" else "normal"
        File(directory, "vi_${code}_${theme}_$mode$suffix.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
