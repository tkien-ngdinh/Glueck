package com.glueck.app.features.g2_medication.ui

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.features.g2_medication.data.AppliedLine
import com.glueck.app.features.g2_medication.data.AppliedTransition
import com.glueck.app.features.g2_medication.data.ChangeKind
import com.glueck.app.features.g2_medication.data.LineDraft
import com.glueck.app.features.g2_medication.data.SavedIntake
import com.glueck.app.features.g2_medication.data.SavedPrescription
import com.glueck.app.features.g2_medication.data.StockCheck
import com.glueck.app.features.g2_medication.data.StockState
import com.glueck.app.features.g2_medication.data.TransitionReview
import com.glueck.app.features.g2_medication.data.diffTransition
import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * S17 on saved data (#113): the production review page with a fixed comparison at a fixed time, without the
 * bottom bar. Writes PNG files to files/review89.
 */
class S17TransitionCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun lightNormal() = capture(dark = false, easy = false)
    @Test fun darkNormal() = capture(dark = true, easy = false)
    @Test fun lightEasy() = capture(dark = false, easy = true)
    @Test fun darkEasy() = capture(dark = true, easy = true)

    private fun capture(dark: Boolean, easy: Boolean) {
        val drafts = mutableStateMapOf<String, LineDraft>()
        var review by mutableStateOf(review())
        var applied = 0
        var action by mutableStateOf(G2ActionState())
        var held = true
        var reloads = 0
        var time by mutableStateOf(NOW)
        compose.activityRule.scenario.onActivity {
            it.setContent {
                CompositionLocalProvider(LocalG2ReviewTime provides time) {
                    GlueckTheme(darkTheme = dark, easyMode = easy) {
                        TransitionReviewPage(
                            review, mayWrite = true, action = action, waiting = false,
                            callbacks = TransitionCallbacks(
                                draft = { line -> drafts[line.key] ?: LineDraft(line.suggested) },
                                save = { line, draft -> drafts[line.key] = draft },
                                apply = { if (held) action = G2ActionState(errorRes = R.string.g2_s17_stock_held_error) else { applied++; review = applied() } }, reload = { reloads++; time = NOW }, openSchedule = {},
                            ),
                            onBack = {},
                        )
                    }
                }
            }
        }
        val suffix = "${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}"
        node(R.string.g2_s17_apply).assertIsNotEnabled()
        save("S17-REVIEW", suffix)

        tap(hasText("Mục thuốc B", substring = true) and hasClickAction())
        node(R.string.g2_s17_confirm_line).assertIsNotEnabled()
        compose.onNode(hasContentDescription(text(R.string.g2_s17_new_dose)) and hasSetTextAction()).performTextReplacement("1 viên sau ăn")
        save("S17-LINE", suffix)
        tap(hasText(text(R.string.g2_s17_confirm_line)) and hasClickAction())

        node(R.string.g2_s17_apply).assertIsEnabled()
        tap(hasText(text(R.string.g2_s17_apply)) and hasClickAction())
        assertEquals("The preview is open over the review", 2, applyButtons())
        compose.runOnIdle { time = NOW + 2 * HOUR } // The first dose of medicine A came due.
        node(R.string.g2_s17_apply).assertIsNotEnabled()
        save("S17-DUE", suffix)
        tap(hasText(text(R.string.g2_s17_reload)) and hasClickAction())
        assertEquals(1, reloads)
        assertEquals("The preview stays closed after the reload", 1, applyButtons())
        node(R.string.g2_s17_apply).assertIsEnabled()
        val row = compose.onNode(hasText("Mục thuốc B", substring = true) and hasClickAction()).fetchSemanticsNode().config
        assertEquals(Role.Button, row[SemanticsProperties.Role])
        assertEquals(text(R.string.g2_s17_edit_line), row[SemanticsActions.OnClick].label)

        tap(hasText(text(R.string.g2_s17_apply)) and hasClickAction())
        save("S17-PREVIEW", suffix)
        // #126: a dose still waits to give its stock back, so nothing is applied and the review explains it.
        tap(hasText(text(R.string.g2_s17_apply)) and hasClickAction())
        compose.onNode(hasText(text(R.string.g2_s17_stock_held_error))).performScrollTo().assertIsDisplayed()
        assertEquals(0, applied)
        save("S17-HELD", suffix)
        compose.runOnIdle { held = false; action = G2ActionState() }
        tap(hasText(text(R.string.g2_s17_apply)) and hasClickAction())
        tap(hasText(text(R.string.g2_s17_apply)) and hasClickAction())
        assertEquals(1, applied)
        save("S17-APPLIED", suffix)

        tap(hasText(text(R.string.g2_s17_view)) and hasClickAction())
        save("S17-SOURCES", suffix)
    }

    private fun product(name: String, strength: String) = MedicationProduct(name, strength, "Viên nén", null)

    private val sources = listOf(
        SavedPrescription("rx-a", product("Mục thuốc A", "5 mg"), NOW),
        SavedPrescription("rx-b", product("Mục thuốc B", "200 mg"), NOW),
    )

    private fun review(): TransitionReview {
        val doses = listOf(
            dose("a1", product("Mục thuốc A", "5 mg"), 1), dose("b1", product("Mục thuốc B", "100 mg"), 4),
            dose("b2", product("Mục thuốc B", "100 mg"), 28), dose("c1", product("Mục thuốc C", "500 mg"), 10),
        )
        val stock = StockCheck(StockState.SHORT, BigDecimal.ZERO, null)
        return TransitionReview("cs", "profile", sources, diffTransition(doses, sources).map {
            it.copy(stock = if (it.suggested == ChangeKind.CHANGE) stock else StockCheck(StockState.ENOUGH, BigDecimal(20), "viên"))
        }, "Bình An")
    }

    private fun applied() = TransitionReview("cs", "profile", sources, emptyList(), "Bình An", AppliedTransition(
        "cs", "digest", sources.map(SavedPrescription::id), NOW, NOW, "owner", listOf(
            AppliedLine(ChangeKind.KEEP, sources[0].product, NOW + HOUR, sources[0].product, null, null, emptyList(), emptyList()),
            AppliedLine(ChangeKind.CHANGE, product("Mục thuốc B", "100 mg"), NOW + 4 * HOUR, sources[1].product, NOW + 4 * HOUR,
                "1 viên sau ăn", listOf("b1", "b2"), listOf("n1", "n2")),
            AppliedLine(ChangeKind.STOP, product("Mục thuốc C", "500 mg"), NOW + 10 * HOUR, null, null, null, listOf("c1"), emptyList()),
        ),
    ))

    private fun dose(id: String, product: MedicationProduct, hours: Int) = SavedIntake(
        MedicationOccurrence(
            occurrenceId = id, scheduleId = id, scheduleVersion = 1L, medicationId = "old-$id", product = product, doseText = "1 viên",
            scheduledAtEpochMillis = NOW + hours * HOUR, dueAtEpochMillis = NOW + hours * HOUR, scheduleZoneId = "Asia/Ho_Chi_Minh",
            status = MedicationOccurrenceStatus.SCHEDULED, source = MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "old-$id", 1L),
        ),
        allocation = null, stockDeducted = null, recordedAt = null, recordedBy = null, selfReported = null, changedAt = NOW,
    )

    private fun applyButtons(): Int {
        compose.waitForIdle()
        return compose.onAllNodes(hasText(text(R.string.g2_s17_apply)) and hasClickAction()).fetchSemanticsNodes().size
    }

    private fun node(label: Int) = compose.onNode(hasText(text(label)) and hasClickAction())

    private fun tap(matcher: androidx.compose.ui.test.SemanticsMatcher) {
        val node = compose.onAllNodes(matcher).onLast()
        runCatching { node.performScrollTo() } // The pinned footer does not scroll.
        node.performClick()
        compose.waitForIdle()
    }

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
        const val NOW = 1797423480000L
        const val HOUR = 3_600_000L
    }
}
