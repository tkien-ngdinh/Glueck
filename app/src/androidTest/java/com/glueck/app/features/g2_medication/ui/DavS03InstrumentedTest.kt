package com.glueck.app.features.g2_medication.ui

import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.features.g2_medication.data.DAV_BENCH_QUERIES
import com.glueck.app.features.g2_medication.data.davStats
import com.glueck.app.features.g2_medication.data.measureDavMillis
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DavS03InstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val input = hasSetTextAction() and hasAnyAncestor(hasTestTag("s03-dav-input"))
    private val results = hasTestTag("s03-dav-results")
    private val empty = hasTestTag("s03-dav-empty")

    @Test
    fun measuresS03FromTextReplacementToRenderedResultsAndSelectsRealMatch() {
        assumeTrue("Set -e davSnapshot true and provision the external catalog",
            InstrumentationRegistry.getArguments().getString("davSnapshot") == "true")
        clickLabel(R.string.nav_g1_profiles)
        clickLabel(R.string.g1_account_owner)
        clickLabel(R.string.nav_g2_medication)
        val enterMs = measureDavMillis {
            clickLabel(R.string.screen_s03_title)
            compose.waitUntil(10_000L) {
                compose.onAllNodes(input and isEnabled(), useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
        }
        compose.onNode(input, useUnmergedTree = true).performScrollTo()
        Log.i(TAG, "S03 open to enabled field: ${davStats(listOf(enterMs))} (one screen entry)")

        for ((query, hasRows) in DAV_BENCH_QUERIES) {
            repeat(UI_WARMUP) { measureQuery(query, hasRows) }
            val samples = List(UI_RUNS) { measureQuery(query, hasRows) }
            Log.i(TAG, "query='${query.ifEmpty { "<empty>" }}' debounceMs=$DAV_SEARCH_DEBOUNCE_MILLIS " +
                "warmup=$UI_WARMUP runs=$UI_RUNS ui=${davStats(samples)}")
        }

        measureQuery("cefixime 200mg", hasRows = true)
        val matchLabel = compose.activity.getString(R.string.g2_select_dav, "Cefixime 200mg")
        compose.onAllNodesWithText(matchLabel)[0].performScrollTo().performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.g2_dav_selected)).assertIsDisplayed()
    }

    private fun measureQuery(query: String, hasRows: Boolean): Double {
        val field = compose.onNode(input, useUnmergedTree = true)
        if (query.isEmpty()) {
            field.performTextReplacement("zzzxxyyqq")
            compose.waitUntil(10_000L) { present(empty) }
        } else {
            field.performTextReplacement("")
            compose.waitUntil(10_000L) { !present(results) && !present(empty) }
        }
        return measureDavMillis {
            field.performTextReplacement(query)
            compose.waitUntil(10_000L) {
                when {
                    query.isEmpty() -> !present(results) && !present(empty)
                    hasRows -> present(results)
                    else -> present(empty)
                }
            }
        }
    }

    private fun present(matcher: androidx.compose.ui.test.SemanticsMatcher): Boolean =
        compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun clickLabel(label: Int) {
        compose.onNode(hasText(compose.activity.getString(label)) and hasClickAction()).performClick()
    }

    private companion object {
        const val TAG = "DavS03Test"
        const val UI_WARMUP = 3
        const val UI_RUNS = 12
    }
}
