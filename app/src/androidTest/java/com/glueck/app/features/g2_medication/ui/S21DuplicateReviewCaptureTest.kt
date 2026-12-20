package com.glueck.app.features.g2_medication.ui

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.features.g2_medication.data.MERGED
import com.glueck.app.features.g2_medication.data.SavedVaccination
import com.glueck.app.features.g2_medication.data.VaccinationDraft
import com.glueck.app.features.g2_medication.data.VaccinationDuplicate
import com.glueck.app.features.g2_medication.data.VaccinationLog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * C21 DuplicateReview (#108). The FAKE log has no saved entries, so the production content of S21 is drawn with
 * two fixed entries, without the bottom bar. Writes PNG files to files/review89.
 */
class S21DuplicateReviewCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun lightNormal() = capture(dark = false, easy = false)
    @Test fun darkNormal() = capture(dark = true, easy = false)
    @Test fun lightEasy() = capture(dark = false, easy = true)
    @Test fun darkEasy() = capture(dark = true, easy = true)

    private fun capture(dark: Boolean, easy: Boolean) {
        val kept = entry("vax-a", "FLU-2026")
        val other = entry("vax-b", null)
        var saved by mutableStateOf(listOf(kept, other))
        val reviews = mutableListOf<Pair<VaccinationDuplicate, Boolean>>()
        compose.activityRule.scenario.onActivity {
            it.setContent {
                GlueckTheme(darkTheme = dark, easyMode = easy) {
                    S04Page(demo = false, title = R.string.screen_s21_title, searching = false, onToggleSearch = {}, query = "",
                        onQueryChange = {}, remindersDegraded = false, onBell = {}) {
                        SavedVaccinations(
                            VaccinationScreenData(VaccinationLog(emptyList(), emptyList()), emptyMap(), mayAttach = true, saved = saved, demo = false),
                            G2ActionState(), focusedId = null, onAdd = { _, _ -> }, onRemind = { _, _ -> }, onOpen = { _, _ -> },
                            onChange = { _, _, _, _ -> }, onReview = { pair, merge -> reviews += pair to merge },
                        )
                    }
                }
            }
        }
        val suffix = "${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}"
        compose.onNode(hasText(text(R.string.g2_vax_review_title))).assertIsDisplayed()
        save("S21-DUPLICATE", suffix)

        tap(R.string.g2_vax_review_keep)
        tap(R.string.g2_vax_review_merge)
        assertEquals(listOf(VaccinationDuplicate(kept, other) to false, VaccinationDuplicate(kept, other) to true), reviews)

        compose.runOnIdle { saved = listOf(kept, other.copy(status = MERGED, mergedInto = kept.draft.id)) }
        compose.waitForIdle()
        compose.onNode(hasText(text(R.string.g2_vax_review_title))).assertDoesNotExist()
    }

    private fun entry(id: String, lot: String?) = SavedVaccination(
        VaccinationDraft(id, "Cúm mùa", GIVEN_AT, lot, planned = false), certificate = null, version = 1L, reminderAt = null,
    )

    private fun tap(label: Int) = compose.onNode(hasText(text(label)) and hasClickAction()).performScrollTo().performClick()

    private fun text(id: Int) = compose.activity.getString(id)

    private fun save(name: String, suffix: String) {
        compose.waitForIdle()
        val folder = File(compose.activity.filesDir, "review89").apply { mkdirs() }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(1_000, 20_000)
        val bitmap = checkNotNull(automation.takeScreenshot())
        File(folder, "vi_${name}_$suffix.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val GIVEN_AT = 1796662800000L // 8 Dec 2026, 00:00 in Vietnam
    }
}
