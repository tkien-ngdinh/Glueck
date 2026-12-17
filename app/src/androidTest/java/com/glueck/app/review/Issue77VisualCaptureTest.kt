package com.glueck.app.review

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import java.io.File
import org.junit.Rule
import org.junit.Test

/** Captures the five real G3 routes for issue #77 on the configured review device. */
class Issue77VisualCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test fun captureLight() = capture(dark = false)
    @Test fun captureDark() = capture(dark = true)

    private fun capture(dark: Boolean) {
        compose.runOnUiThread {
            compose.activity.delegate.localNightMode = if (dark) {
                AppCompatDelegate.MODE_NIGHT_YES
            } else {
                AppCompatDelegate.MODE_NIGHT_NO
            }
        }
        compose.waitForIdle()
        enterMainApp()

        val activity = compose.activity
        val healthTab = hasClickAction().and(
            hasContentDescription(activity.getString(R.string.nav_g3_health))
                .or(hasText(activity.getString(R.string.nav_g3_health))),
        )
        compose.waitUntil(15_000L) { compose.onAllNodes(healthTab).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(healthTab).onFirst().performClick()
        compose.waitForIdle()
        if (exists(R.string.g3_open_demo)) clickWhenAvailable(R.string.g3_open_demo)
        compose.waitUntil(15_000L) { exists(R.string.g3_visit) }

        val backMatcher = hasContentDescription(activity.getString(R.string.nav_back)) and hasClickAction()
        listOf(
            ScreenRoute(Screen.R06, R.string.g3_visit),
            ScreenRoute(Screen.R07, R.string.g3_journal),
            ScreenRoute(Screen.R08, R.string.g3_growth),
            ScreenRoute(Screen.R20, R.string.g3_goals),
            ScreenRoute(Screen.R25, R.string.g3_chat),
        ).forEach { (screen, titleRes) ->
            clickWhenAvailable(titleRes)
            compose.waitForIdle()
            captureRoot("vi_${screen.name}_${if (dark) "dark" else "light"}_normal.png")
            if (compose.onAllNodes(backMatcher).fetchSemanticsNodes().isNotEmpty()) {
                compose.onAllNodes(backMatcher).onFirst().performClick()
            } else {
                compose.runOnUiThread {
                    compose.activity.onBackPressedDispatcher.onBackPressed()
                }
            }
            compose.waitUntil(15_000L) { exists(R.string.g3_visit) }
        }
    }

    private fun enterMainApp() {
        val activity = compose.activity
        val skip = hasContentDescription(activity.getString(R.string.launch_skip))
        val brandDemo = hasContentDescription(activity.getString(R.string.g1_home_signed_out))
        val ownerRole = hasText(activity.getString(R.string.g1_account_owner))
        val home = SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role,
            androidx.compose.ui.semantics.Role.Tab,
        ) and hasContentDescription(activity.getString(R.string.nav_g5_home))
        compose.waitUntil(15_000L) {
            compose.onAllNodes(skip).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(brandDemo).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(home).fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodes(skip).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodes(skip).onFirst().performClick()
            compose.waitUntil(15_000L) {
                compose.onAllNodes(brandDemo).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodes(home).fetchSemanticsNodes().isNotEmpty()
            }
        }
        if (compose.onAllNodes(brandDemo).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodes(brandDemo).onFirst().performClick()
            compose.waitUntil(10_000L) {
                compose.onAllNodes(ownerRole).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodes(ownerRole).onFirst().performClick()
        }
        compose.waitUntil(15_000L) { compose.onAllNodes(home).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun clickWhenAvailable(stringRes: Int) {
        val matcher = hasText(compose.activity.getString(stringRes)) and hasClickAction()
        compose.waitUntil(15_000L) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(matcher).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun exists(stringRes: Int) = compose.onAllNodes(
        hasText(compose.activity.getString(stringRes)),
    ).fetchSemanticsNodes().isNotEmpty()

    private fun captureRoot(filename: String) = compose.runOnIdle {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bitmap))
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.filesDir, "review89").apply { mkdirs() }
            File(directory, filename).outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private enum class Screen { R06, R07, R08, R20, R25 }
    private data class ScreenRoute(val screen: Screen, val titleRes: Int)
}
