package com.glueck.app.review

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Runs a real navigation action through MainActivity and captures the production bottom bar. */
class ProductionNavCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test fun medicationNavLight() = captureMedicationNav(dark = false)
    @Test fun medicationNavDark() = captureMedicationNav(dark = true)

    private fun captureMedicationNav(dark: Boolean) {
        compose.runOnUiThread {
            compose.activity.delegate.localNightMode = if (dark) {
                AppCompatDelegate.MODE_NIGHT_YES
            } else {
                AppCompatDelegate.MODE_NIGHT_NO
            }
        }
        compose.waitForIdle()
        val tabRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        val home = compose.onNode(tabRole and hasContentDescription(compose.activity.getString(R.string.nav_g5_home)))
        val medication = compose.onNode(tabRole and hasContentDescription(compose.activity.getString(R.string.nav_g2_medication)))
        enterThroughIntroIfNeeded()
        home.assertIsSelected()
        medication.performClick().assertIsSelected()
        compose.waitForIdle()

        val theme = if (dark) "dark" else "light"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "review89").apply { mkdirs() }
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                File(directory, "vi_APP-NAV_${theme}_normal.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
        }
        home.performClick().assertIsSelected()
    }

    private fun enterThroughIntroIfNeeded() {
        val activity = compose.activity
        val skipMatcher = hasContentDescription(activity.getString(R.string.launch_skip))
        val brandDemoMatcher = hasContentDescription(activity.getString(R.string.g1_home_signed_out))
        val ownerRoleMatcher = hasText(activity.getString(R.string.g1_account_owner))
        val homeMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
            hasContentDescription(activity.getString(R.string.nav_g5_home))

        compose.waitUntil(15_000L) {
            compose.onAllNodes(skipMatcher).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(brandDemoMatcher).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(homeMatcher).fetchSemanticsNodes().isNotEmpty()
        }

        if (compose.onAllNodes(skipMatcher).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNode(skipMatcher).assertIsDisplayed().performClick()
        }
        if (compose.onAllNodes(brandDemoMatcher).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNode(brandDemoMatcher).assertIsDisplayed().performClick()
            compose.waitUntil(10_000L) {
                compose.onAllNodes(ownerRoleMatcher).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(ownerRoleMatcher).performClick()
        }

        compose.waitUntil(15_000L) { compose.onAllNodes(homeMatcher).fetchSemanticsNodes().isNotEmpty() }
    }
}
