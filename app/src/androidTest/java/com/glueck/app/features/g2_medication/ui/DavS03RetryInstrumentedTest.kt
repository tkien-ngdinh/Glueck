package com.glueck.app.features.g2_medication.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DavS03RetryInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun missingCatalogShowsRetryAndRestoredDatabaseReturnsRealResult() {
        assumeTrue("Set -e davRetry true in a separate process with the catalog provisioned",
            InstrumentationRegistry.getArguments().getString("davRetry") == "true")
        val catalog = File(compose.activity.filesDir, "dav_catalog.sqlite")
        val held = File(compose.activity.filesDir, "dav_catalog.sqlite.retry-test")
        assertTrue("Expected a provisioned catalog and an unused temporary path", catalog.isFile && !held.exists())
        assertTrue("Temporarily withhold catalog from S03", catalog.renameTo(held))
        try {
            clickLabel(R.string.nav_g1_profiles)
            clickLabel(R.string.g1_account_owner)
            clickLabel(R.string.nav_g2_medication)
            clickLabel(R.string.screen_s03_title)
            val sourceError = hasText(compose.activity.getString(R.string.g2_dav_source_error))
            compose.waitUntil(10_000L) { compose.onAllNodes(sourceError).fetchSemanticsNodes().size == 1 }
            compose.onNode(sourceError).performScrollTo().assertIsDisplayed()
            compose.onNode(hasText(compose.activity.getString(R.string.g2_manual_entry))).performScrollTo().assertIsDisplayed()

            assertTrue("Restore catalog", held.renameTo(catalog))
            clickLabel(R.string.action_retry)
            val input = hasSetTextAction() and hasAnyAncestor(hasTestTag("s03-dav-input")) and isEnabled()
            compose.waitUntil(10_000L) {
                compose.onAllNodes(input, useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            compose.onNode(input, useUnmergedTree = true).performScrollTo().performTextReplacement("cefixime 200mg")
            val realHit = hasText("Cefixime 200mg")
            compose.waitUntil(10_000L) { compose.onAllNodes(realHit).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(realHit)[0].performScrollTo().assertIsDisplayed()
        } finally {
            if (held.exists()) assertTrue("Restore isolated catalog on failure", held.renameTo(catalog))
        }
    }

    private fun clickLabel(label: Int) {
        val node = compose.onNode(hasText(compose.activity.getString(label)) and hasClickAction())
        if (label == R.string.action_retry) node.performScrollTo()
        node.performClick()
    }
}
