package com.glueck.app.features.g3_tracking_chat

import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glueck.app.MainActivity
import com.glueck.app.R
import java.io.File
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class S06RouteUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun s06RealRoute_rendersLightDarkEasyModeAndOpensPdfViewer() {
        val initialActivity = composeRule.activity
        val outDir = File(initialActivity.filesDir, "issue76-demo").apply { mkdirs() }
        try {
            composeRule.runOnUiThread {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                composeRule.activity.easyModeManager.setEasyMode(false)
            }
            composeRule.waitForIdle()

            // 1. Light mode via real route
            navigateToS06()
            saveRootPng(outDir, "s06_visit_screen.png")

            // 2. Dark mode (AppCompat night switch recreates Activity -> re-navigate through real route)
            composeRule.runOnUiThread {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            }
            composeRule.waitForIdle()
            navigateToS06()
            saveRootPng(outDir, "s06_visit_dark.png")

            // 3. EasyMode in Light mode
            composeRule.runOnUiThread {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
            composeRule.waitForIdle()
            composeRule.runOnUiThread {
                composeRule.activity.easyModeManager.setEasyMode(true)
            }
            composeRule.waitForIdle()
            navigateToS06()
            saveRootPng(outDir, "s06_visit_easymode.png")

            // 4. Generate & save PDF from real S06 UI and open PDF viewer dialog
            composeRule.runOnUiThread {
                composeRule.activity.easyModeManager.setEasyMode(false)
            }
            composeRule.waitForIdle()
            val genPdfLabel = composeRule.activity.getString(R.string.g3_visit_generate_pdf)
            composeRule.onAllNodes(hasText(genPdfLabel)).onFirst().performScrollTo().performClick()

            val savedMsg = composeRule.activity.getString(R.string.g3_visit_pdf_saved)
            composeRule.waitUntil(15_000L) {
                composeRule.onAllNodes(hasText(savedMsg)).fetchSemanticsNodes().isNotEmpty()
            }

            val openPdfLabel = composeRule.activity.getString(R.string.g3_visit_open_pdf)
            composeRule.onAllNodes(hasText(openPdfLabel)).onFirst().performScrollTo().performClick()

            val closeLabel = composeRule.activity.getString(R.string.g3_visit_pdf_close)
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodes(hasText(closeLabel)).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onAllNodes(hasText(closeLabel)).onFirst().assertIsDisplayed()
            saveNodePng(composeRule.onNode(isDialog()), outDir, "s06_pdf_viewer.png")
            composeRule.onAllNodes(hasText(closeLabel)).onFirst().performClick()
        } finally {
            composeRule.runOnUiThread {
                composeRule.activity.easyModeManager.setEasyMode(false)
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
        }
    }

    private fun navigateToS06() {
        val act = composeRule.activity
        val prepTitle = act.getString(R.string.g3_visit_prep)
        val prepMatcher = hasText(prepTitle)
        val trackingLabel = act.getString(R.string.nav_g3_health)
        val tabMatcher = hasClickAction().and(
            hasContentDescription(trackingLabel)
                .or(hasText(trackingLabel))
                .or(hasAnyDescendant(hasContentDescription(trackingLabel))),
        )
        val skipMatcher = hasContentDescription(act.getString(R.string.launch_skip))
        val demoSignInMatcher = hasText(act.getString(R.string.launch_demo_sign_in))
        composeRule.waitUntil(15_000L) {
            composeRule.onAllNodes(prepMatcher).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(tabMatcher).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(skipMatcher).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(demoSignInMatcher).fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodes(prepMatcher).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodes(prepMatcher).onFirst().performScrollTo().assertIsDisplayed()
            return
        }
        if (composeRule.onAllNodes(skipMatcher).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodes(skipMatcher).onFirst().performClick()
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodes(demoSignInMatcher).fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodes(tabMatcher).fetchSemanticsNodes().isNotEmpty()
            }
        }
        if (composeRule.onAllNodes(demoSignInMatcher).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodes(demoSignInMatcher).onFirst().performClick()
        }
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(tabMatcher).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(tabMatcher).onFirst().performClick()
        composeRule.waitForIdle()

        val openDemoLabel = act.getString(R.string.g3_open_demo)
        if (composeRule.onAllNodes(hasText(openDemoLabel)).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onAllNodes(hasText(openDemoLabel)).onFirst().performClick()
            composeRule.waitForIdle()
        }

        val visitTitle = act.getString(R.string.g3_visit)
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(hasText(visitTitle)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(hasText(visitTitle)).onFirst().performClick()

        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(prepMatcher).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(prepMatcher).onFirst().performScrollTo().assertIsDisplayed()
    }

    private fun saveRootPng(dir: File, name: String) {
        saveNodePng(composeRule.onRoot(), dir, name)
    }

    private fun saveNodePng(node: SemanticsNodeInteraction, dir: File, name: String) {
        val bitmap = node.captureToImage().asAndroidBitmap()
        FileOutputStream(File(dir, name)).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }
}
