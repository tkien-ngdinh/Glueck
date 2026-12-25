package com.glueck.app.features.g2_medication.ui

import android.graphics.Bitmap
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.GlueckShell
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import com.glueck.app.core.notification.ReminderAction
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.data.DayIntake
import com.glueck.app.features.g2_medication.data.G2_TABLET_UNIT
import com.glueck.app.features.g2_medication.data.IntakeCorrection
import com.glueck.app.features.g2_medication.data.SCHEDULE_ZONE
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.StockPosting
import com.glueck.app.features.g2_medication.data.StockReversal
import com.glueck.app.features.g2_medication.data.SupplyEstimate
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** #126 pages: the frames of docs/reviews/issue-126 with fixed rows, then the correction on the real FAKE route. */
class S04IntakeCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val dependencies get() =
        EntryPointAccessors.fromApplication(compose.activity.applicationContext, G2CaptureDependencies::class.java)

    @After fun restoreFixture() {
        dependencies.medications().reviewWriteError = false
        dependencies.medications().resetForVisualReview(NOW, 1)
    }

    @Test fun lightNormal() = frames(dark = false, easy = false)
    @Test fun darkNormal() = frames(dark = true, easy = false)
    @Test fun lightEasy() = frames(dark = false, easy = true)
    @Test fun darkEasy() = frames(dark = true, easy = true)

    private fun frames(dark: Boolean, easy: Boolean) {
        val open = occurrence(MedicationOccurrenceStatus.SNOOZED, NOW - MINUTE)
        val recorded = DayIntake(occurrence(MedicationOccurrenceStatus.RECORDED, PLANNED), true, StockPosting.POSTED, listOf(
            IntakeCorrection(2L, "Bấm nhầm lượt của mẹ", NOW + 12 * MINUTE, "owner", NOW, "owner", true,
                StockPosting.POSTED, "movement", StockReversal.POSTED),
        ), "household")
        var row by mutableStateOf(DayIntake(open))
        var returnsStock by mutableStateOf(setOf(DOSE))
        var page by mutableStateOf("dose")
        var confirmed = 0
        var corrected = ""
        var supply: SupplyEstimate by mutableStateOf(SupplyEstimate.Days(4, wholeSchedule = false))
        compose.activityRule.scenario.onActivity {
            it.setContent {
                CompositionLocalProvider(LocalG2ReviewTime provides NOW) {
                    GlueckTheme(darkTheme = dark, easyMode = easy) {
                        if (page == "dose") IntakePage(
                            row, DaySchedule(listOf(row), mayConfirm = true, maySchedule = true, demo = false, returnsStock = returnsStock),
                            G2ActionState(), OpenedFromReminder(ReminderAction.TAKEN),
                            IntakeCallbacks({ confirmed++; row = recorded }, {}, { _, reason -> corrected = reason }, { _, _, _ -> }),
                        ) {} else StockLotPage(
                            StockLot("lot", "item", open.product.copy(displayName = "Mục thuốc A"), BigDecimal(8), G2_TABLET_UNIT, NOW + 238 * DAY, "A042",
                                location = "Kệ A2", minQuantity = BigDecimal(2)),
                            R.string.g2_s05_valid_badge, FrameTone.TEAL, NumberFormat.getNumberInstance(Locale.forLanguageTag("vi")),
                            supplyText(UiState.Success(mapOf("lot" to supply)), "lot"),
                            StockCallbacks(true, true, false, { _, _ -> }, { _, _, _ -> }, { _, _, _, _ -> }, {}), {},
                        ) {}
                    }
                }
            }
        }
        val suffix = "${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}"
        compose.onNode(hasText(text(R.string.g2_reminder_chosen, text(R.string.g2_reminder_action_taken)))).assertExists()
        save("S04-DOSE", suffix)
        button(R.string.g2_confirm_intake).performClick()
        assertEquals(1, confirmed)

        compose.onNode(hasText(text(R.string.g2_reminder_not_recorded))).assertDoesNotExist()
        compose.onNode(hasText(text(R.string.g2_stock_move_reason, "Bấm nhầm lượt của mẹ"), substring = true)).assertExists()
        save("S04-DOSE-RECORDED", suffix)
        compose.onNode(hasText(text(R.string.g2_correction_title)) and hasClickAction()).performClick()

        button(R.string.g2_correction_save).assertIsNotEnabled()
        type("   ")
        button(R.string.g2_correction_save).assertIsNotEnabled()
        type("Bấm nhầm lượt của mẹ")
        save("S04-CORRECT-IME", suffix)
        button(R.string.g2_correction_save).assertIsDisplayed().assertIsEnabled()
        hideKeyboard()
        compose.onNode(hasText(text(R.string.g2_correction_stock_returned))).assertExists()
        save("S04-CORRECT", suffix)
        compose.runOnIdle { returnsStock = emptySet() }
        compose.onNode(hasText(text(R.string.g2_correction_stock_waiting))).assertExists()
        button(R.string.g2_correction_save).performClick()
        assertEquals("Bấm nhầm lượt của mẹ", corrected)

        // Stock that waits to be returned keeps the dose open: the dialog explains it and offers no cancellation.
        val held = recorded.corrections.map { it.copy(reversal = StockReversal.PENDING) }
        compose.runOnIdle { row = DayIntake(open.copy(scheduleVersion = 9L), corrections = held) }
        compose.onNode(hasText(text(R.string.g2_cancel_schedule_short)) and hasClickAction()).performClick()
        compose.onNode(hasText(text(R.string.g2_cancel_stock_held_title))).assertExists()
        compose.onNode(hasText(text(R.string.g2_cancel_schedule))).assertDoesNotExist()
        save("S04-CANCEL-HELD", suffix)
        button(R.string.g2_keep_schedule).performClick()
        compose.onNode(hasText(text(R.string.g2_cancel_stock_held_title))).assertDoesNotExist()

        compose.runOnIdle { page = "lot" }
        compose.onNode(hasText(compose.activity.resources.getQuantityString(R.plurals.g2_stock_supply_days, 4, 4))).assertExists()
        save("S05-LOT-DAYS", suffix)
        compose.runOnIdle { supply = SupplyEstimate.NotEnoughData }
        compose.onNode(hasText(text(R.string.g2_stock_supply_unknown))).assertExists()
        save("S05-LOT-NODATA", suffix)
    }

    /** Real route: a failed correction keeps the reason, a saved one opens the dose again and shows its history. */
    @Test fun correctsADoseOnTheRoute() {
        val fixture = dependencies.medications()
        openRoute(rows = 1)
        val dose = hasText("Demo A") and hasClickAction()
        waitFor(dose)
        compose.onNode(dose).performScrollTo().performClick()
        val before = stock()
        button(R.string.g2_confirm_intake).performClick()
        waitFor(hasText(text(R.string.g2_status_recorded)))
        assertEquals(before - BigDecimal.ONE, stock())

        compose.onNode(hasText(text(R.string.g2_correction_title)) and hasClickAction()).performClick()
        type("Bấm nhầm")
        fixture.reviewWriteError = true
        button(R.string.g2_correction_save).performClick()
        waitFor(hasText(text(R.string.state_error_generic)))
        compose.onNode(hasSetTextAction() and hasContentDescription(text(R.string.g2_correction_reason))).assertTextContains("Bấm nhầm")
        assertEquals(before - BigDecimal.ONE, stock())

        fixture.reviewWriteError = false
        waitFor(hasText(text(R.string.g2_correction_save)) and hasClickAction() and SemanticsMatcher("enabled") {
            androidx.compose.ui.semantics.SemanticsProperties.Disabled !in it.config
        })
        button(R.string.g2_correction_save).performClick()
        waitFor(hasText(text(R.string.g2_correction_history)))
        button(R.string.g2_confirm_intake).assertIsDisplayed().assertIsEnabled()
        assertEquals(before, stock())
        hideKeyboard()
        save("S04-ROUTE-CORRECTED", "light_normal")
    }

    /** #139 on the real route: the next day, a dose recorded by mistake is opened from "Đã qua" and corrected. */
    @Test fun earlierLightNormal() = earlierDay(dark = false, easy = false)
    @Test fun earlierDarkNormal() = earlierDay(dark = true, easy = false)
    @Test fun earlierLightEasy() = earlierDay(dark = false, easy = true)
    @Test fun earlierDarkEasy() = earlierDay(dark = true, easy = true)

    private fun earlierDay(dark: Boolean, easy: Boolean) {
        val suffix = "${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}"
        val fixture = dependencies.medications()
        val nav = openRoute(rows = 4, dark, easy)
        val section = hasText(compose.activity.resources.getQuantityString(R.plurals.g2_s04_earlier, 7, 7))
        val first = hasText("Demo 1") and hasClickAction()
        waitFor(first)
        val before = stock()
        compose.onNode(first).performScrollTo().performClick()
        button(R.string.g2_confirm_intake).performClick()
        waitFor(hasText(text(R.string.g2_status_recorded)))
        compose.onNode(hasContentDescription(text(R.string.g2_back)) and hasClickAction()).performClick()
        compose.onNode(hasText(text(R.string.showcase_s04_tab_past)) and hasClickAction()).performScrollTo().performClick()
        compose.onNode(section).assertDoesNotExist()

        // The next day, S04 opened again.
        reviewTime = NOW + DAY
        fixture.moveVisualReviewTo(NOW + DAY)
        compose.runOnIdle { nav.popBackStack() }
        compose.waitForIdle()
        compose.runOnIdle { nav.navigateToScreen(GlueckScreen.byScreenId(ScreenId.S04), "profile-self-001") }
        waitFor(hasText(text(R.string.showcase_s04_tab_past)) and hasClickAction())
        compose.waitForIdle()
        compose.onNode(section).assertDoesNotExist()
        compose.onNode(hasText(text(R.string.showcase_s04_view_full)) and hasClickAction()).performScrollTo().performClick()
        waitFor(section)
        save("S04-EARLIER", suffix)
        compose.onNode(first).performScrollTo().performClick()
        waitFor(hasText(text(R.string.g2_status_recorded)))
        save("S04-EARLIER-DOSE", suffix)
        compose.onNode(hasText(text(R.string.g2_correction_title)) and hasClickAction()).performClick()
        type("Bấm nhầm hôm qua")
        assertEquals(before - BigDecimal.ONE, stock())
        button(R.string.g2_correction_save).performClick()
        waitFor(hasText(text(R.string.g2_correction_history)))
        assertEquals(before, stock())
        hideKeyboard()
        save("S04-EARLIER-CORRECTED", suffix)
        compose.onNode(hasContentDescription(text(R.string.g2_back)) and hasClickAction()).performClick()
        compose.onNode(first).assertDoesNotExist()
        compose.onNode(hasText(text(R.string.showcase_s04_tab_today)) and hasClickAction()).performScrollTo().performClick()
        waitFor(first)
    }

    private var reviewTime by mutableStateOf(NOW)

    /** S04 of the FAKE owner on the app shell. */
    private fun openRoute(rows: Int, dark: Boolean = false, easy: Boolean = false): NavHostController {
        reviewTime = NOW
        dependencies.medications().resetForVisualReview(NOW, rows)
        runBlocking { dependencies.auth().signOut().getOrThrow() }
        lateinit var nav: NavHostController
        compose.activityRule.scenario.onActivity {
            it.setContent {
                nav = rememberNavController()
                CompositionLocalProvider(LocalG2ReviewTime provides reviewTime) {
                    GlueckTheme(darkTheme = dark, easyMode = easy) {
                        GlueckShell(AppLanguagePreference.VIETNAMESE, onSelectLanguage = {}, navController = nav, easyMode = easy)
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { nav.navigateToTopLevelRoute(AppRoute.ProfilesComms) }
        compose.onNode(hasContentDescription(text(R.string.g1_home_signed_out))).performClick()
        waitFor(hasText(text(R.string.g1_account_owner)) and hasClickAction())
        compose.onNode(hasText(text(R.string.g1_account_owner)) and hasClickAction()).performClick()
        compose.waitForIdle()
        compose.runOnIdle { nav.navigateToScreen(GlueckScreen.byScreenId(ScreenId.S04), "profile-self-001") }
        return nav
    }

    private fun stock() = runBlocking {
        checkNotNull(dependencies.medications().stock("household-demo-001").getOrThrow().items.single().availableQuantity).setScale(0)
    }

    private fun occurrence(status: MedicationOccurrenceStatus, due: Long) = MedicationOccurrence(
        DOSE, "schedule", 1L, "medication", MedicationProduct("Thuốc A", null, null, null), "1 viên", PLANNED, due, SCHEDULE_ZONE, status,
        MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "rx", PLANNED),
    )

    private fun button(label: Int) = compose.onNode(hasText(text(label)) and hasClickAction())

    private fun type(value: String) {
        compose.onNode(hasContentDescription(text(R.string.g2_correction_reason)) and hasSetTextAction()).performScrollTo().performClick()
            .performTextReplacement(value)
        compose.waitForIdle()
    }

    private fun waitFor(matcher: SemanticsMatcher) =
        compose.waitUntil(15_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun text(id: Int, vararg args: Any) = compose.activity.getString(id, *args)

    private fun hideKeyboard() = compose.runOnUiThread {
        WindowInspector.getGlobalWindowViews().forEach {
            it.windowInsetsController?.hide(WindowInsets.Type.ime())
            it.clearFocus()
        }
    }

    /** Each page has its own window, so the whole display is captured. */
    private fun save(name: String, suffix: String) {
        compose.waitForIdle()
        val folder = File(compose.activity.filesDir, "review89").apply { mkdirs() }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(1_500, 20_000)
        compose.waitForIdle()
        automation.waitForIdle(300, 5_000)
        val bitmap = checkNotNull(automation.takeScreenshot())
        File(folder, "${compose.activity.resources.configuration.locales[0].language}_${name}_$suffix.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val DOSE = "dose"
        const val MINUTE = 60_000L
        const val DAY = 86_400_000L
        /** 17/12/2026 19:41 in Vietnam. */
        const val NOW = 1797511260000L
        const val PLANNED = NOW - 11 * MINUTE
    }
}
