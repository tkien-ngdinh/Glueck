package com.glueck.app.features.g2_medication.ui

import android.graphics.Bitmap
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.EntryPointAccessors
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.After

import java.io.File

/** Captures production routes with synthetic medication data, theme and Easy Mode. */
class G2RouteCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun restoreFixture() {
        EntryPointAccessors.fromApplication(compose.activity.applicationContext, G2CaptureDependencies::class.java)
            .medications().restoreAfterVisualReview()
    }

    @Test fun lightNormal() = capture(false, false)
    @Test fun darkNormal() = capture(true, false)
    @Test fun lightEasy() = capture(false, true)
    @Test fun darkEasy() = capture(true, true)

    @Test fun s04LightNormal() = capture(false, false, true)
    @Test fun s04DarkNormal() = capture(true, false, true)
    @Test fun s04LightEasy() = capture(false, true, true)
    @Test fun s04DarkEasy() = capture(true, true, true)

    @Test fun s04SnoozeAndConfirm() = capture(false, false, true, true)

    @Test fun s04Empty() = capture(false, false, true, scenario = "empty")
    @Test fun s04ErrorRetry() = capture(false, false, true, scenario = "error")
    @Test fun s04Loading() = capture(false, false, true, scenario = "loading")
    @Test fun s04ReadOnly() = capture(false, false, true, scenario = "readonly")
    @Test fun s04AccessDenied() = capture(false, false, true, scenario = "denied")
    @Test fun s04SavedNotificationTarget() = capture(false, false, true, scenario = "target")
    @Test fun s04ActionError() = capture(false, false, true, scenario = "action-error")
    @Test fun s04DegradedPermissions() = capture(false, false, true, scenario = "permissions")
    @Test fun s04LongEasy() = capture(false, true, true, scenario = "long")
    @Test fun s04Controls() = capture(false, false, true, scenario = "controls")

    private fun capture(dark: Boolean, easy: Boolean, onlyS04: Boolean = false, exerciseActions: Boolean = false, scenario: String = "success") {
        val fixture = EntryPointAccessors.fromApplication(compose.activity.applicationContext, G2CaptureDependencies::class.java).medications()
        val rowCount = when {
            scenario == "empty" -> 0
            scenario == "long" -> 24
            scenario == "success" && !exerciseActions -> 6 // three open and three recorded, matching the frame counts
            else -> 1
        }
        // Snoozing registers a real alarm, so that run needs the device clock; frames keep the fixed one.
        val now = if (exerciseActions) System.currentTimeMillis() else 1797423480000L
        if (rowCount == 6) fixture.resetForFrameReview(now) else fixture.resetForVisualReview(now, rowCount)
        fixture.reviewReadError = scenario == "error"
        fixture.reviewWriteError = scenario == "action-error"
        fixture.reviewReadDelayMillis = if (scenario == "loading") 2000L else 0L
        val args = InstrumentationRegistry.getArguments()
        val language = args.getString("language", "vi")

        val context = compose.activity
        assertEquals(language, context.resources.configuration.locales[0].language)
        // Sessions persist between tests; start every capture from the signed-out login page so the demo panel is reachable.
        kotlinx.coroutines.runBlocking {
            EntryPointAccessors.fromApplication(context.applicationContext, G2CaptureDependencies::class.java).auth().signOut().getOrThrow()
        }
        lateinit var nav: NavHostController
        compose.activityRule.scenario.onActivity {
            it.setContent {
                nav = rememberNavController()
                CompositionLocalProvider(LocalG2ReviewTime provides now) {
                    GlueckTheme(darkTheme = dark, easyMode = easy) {
                        GlueckShell(
                            languagePreference = if (language == "vi") AppLanguagePreference.VIETNAMESE else AppLanguagePreference.ENGLISH,
                            onSelectLanguage = {}, navController = nav, easyMode = easy,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { nav.navigateToTopLevelRoute(AppRoute.ProfilesComms) }
        compose.onNode(hasContentDescription(context.getString(R.string.g1_home_signed_out))).performClick()
        compose.onNode(hasText(context.getString(if (scenario == "readonly") R.string.g1_account_view_only else R.string.g1_account_owner)) and hasClickAction()).performClick()
        if (scenario == "readonly") kotlinx.coroutines.runBlocking {
            EntryPointAccessors.fromApplication(context.applicationContext, G2CaptureDependencies::class.java).auth().setActiveProfile("profile-self-001").getOrThrow()
        }
        val screenshots = File(context.filesDir, "review89").apply { mkdirs() }
        for (screenId in listOf(ScreenId.S03, ScreenId.S04, ScreenId.S05, ScreenId.S17, ScreenId.S21)) {
            if (onlyS04 && screenId != ScreenId.S04) continue
            if (args.getString("screens", "S03,S04,S05,S17,S21")!!.split(",").none { it == screenId.name }) continue
            val screen = GlueckScreen.byScreenId(screenId)
            val argument = when (screenId) {
                ScreenId.S05 -> "household-demo-001"
                ScreenId.S17 -> "cs-01"
                else -> if (scenario == "denied") "profile-other-001" else "profile-self-001"
            }
            compose.runOnIdle {
                nav.navigateToScreen(screen, argument)
                if (scenario == "target") nav.currentBackStackEntry?.savedStateHandle?.set("reminderOccurrence", "occurrence-demo-001")
            }
            compose.waitForIdle()
            compose.runOnIdle {
                assertEquals(screen.routePattern, nav.currentDestination?.route)
                assertEquals(argument, nav.currentBackStackEntry?.arguments?.getString(screen.argName!!))
            }
            if (screenId == ScreenId.S04 && scenario in listOf("empty", "error", "loading", "denied")) {
                val label = context.getString(when (scenario) {
                    "empty" -> R.string.g2_empty_intakes
                    "denied" -> R.string.g2_access_denied
                    "error" -> R.string.state_error_generic
                    else -> R.string.state_loading
                })
                compose.waitUntil(10000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
                capture(screenshots, "${language}_S04_state_${scenario}.png")
                if (scenario == "empty" || scenario == "denied") return
                if (scenario == "error") {
                    fixture.reviewReadError = false
                    compose.onNode(hasText(context.getString(R.string.action_retry)) and hasClickAction()).performClick()
                }
            }
            if (scenario == "target") {
                compose.waitUntil(15000) { compose.onAllNodesWithText(context.getString(R.string.g2_reminder_opened)).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(hasText(context.getString(R.string.g2_reminder_opened))).assertIsDisplayed()
                compose.onNode(hasText(context.getString(R.string.g2_confirm_intake))).assertIsDisplayed()
                capture(screenshots, "${language}_S04_state_saved_target.png")
                compose.onNode(hasContentDescription(context.getString(R.string.nav_back)) and hasClickAction()).performClick()
                compose.onNode(hasText(context.getString(R.string.showcase_s04_details)) and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.screen_s05_title)) and hasClickAction()).performClick()
                compose.waitForIdle()
                compose.runOnIdle { nav.popBackStack() }
                compose.waitForIdle()
                compose.onAllNodesWithText(context.getString(R.string.g2_confirm_intake)).assertCountEquals(0)
                compose.onAllNodesWithText(context.getString(R.string.g2_reminder_opened)).assertCountEquals(0)
                return
            }
            if (screenId == ScreenId.S04) compose.waitUntil(15000) {
                compose.onAllNodesWithText(context.getString(R.string.showcase_s04_next_up)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasText(context.getString(when (screenId) {
                ScreenId.S03 -> R.string.g2_s03_dav_title
                ScreenId.S04 -> R.string.showcase_s04_title
                ScreenId.S17 -> R.string.g2_s17_subtitle
                else -> screen.titleRes
            }))).assertIsDisplayed()
            capture(screenshots, "${language}_${screenId}_${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}.png")
            if (scenario == "action-error" && screenId == ScreenId.S04) {
                compose.onNode(hasText("Demo A") and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.g2_confirm_intake)) and hasClickAction()).performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithText(context.getString(R.string.state_error_generic)).fetchSemanticsNodes().isNotEmpty() }
                capture(screenshots, "${language}_S04_state_action_error.png")
                return
            }
            if (screenId == ScreenId.S03) {
                compose.onAllNodes(hasSetTextAction())[0].performClick().performTextInput("Demo")
                compose.waitForIdle()
                // The review catalog is provisioned out of band (scripts/fixtures/dav_demo.jsonl); without it this stays in the source-error state.
                val hasCatalog = runCatching {
                    compose.waitUntil(8000) { compose.onAllNodes(hasTestTag("s03-dav-results")).fetchSemanticsNodes().isNotEmpty() }
                }.isSuccess
                capture(screenshots, "${language}_${screenId}_${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}_ime.png")
                InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                if (hasCatalog) {
                    compose.onAllNodes(hasText(context.getString(R.string.g2_select_dav, "Demo"), substring = true) and hasClickAction())[0].performScrollTo().performClick()
                    compose.waitUntil(8000) { compose.onAllNodesWithText(context.getString(R.string.g2_dav_selected)).fetchSemanticsNodes().isNotEmpty() }
                    compose.waitForIdle()
                    capture(screenshots, "${language}_${screenId}_${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}_selected.png")
                }
            }
            compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }
            compose.waitForIdle()
            capture(screenshots, "${language}_${screenId}_${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}_scroll.png")
            if (scenario == "long") {
                compose.onNode(hasText("Demo 24") and hasClickAction()).performScrollTo().assertIsDisplayed()
                capture(screenshots, "${language}_S04_state_long_end.png")
                compose.onNode(hasText("Demo 1") and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.g2_confirm_intake)) and hasClickAction()).assertIsDisplayed()
                compose.onNode(hasContentDescription(context.getString(R.string.nav_back)) and hasClickAction()).performClick()
            }
            if (scenario == "permissions") {
                compose.onNode(hasContentDescription(context.getString(R.string.g2_s04_notifications)) and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.g2_reminder_notifications_off))).performScrollTo().assertIsDisplayed()
                compose.onNode(hasText(context.getString(R.string.g2_reminder_inexact))).performScrollTo().assertIsDisplayed()
            }
            if (scenario == "controls") {
                val search = hasContentDescription(context.getString(R.string.g2_s04_search)) and hasClickAction()
                compose.onNode(search).performScrollTo().performClick()
                compose.onNode(hasTestTag("s04_search")).performScrollTo().performTextInput("Demo 1")
                compose.waitForIdle()
                compose.onAllNodesWithText("Demo 2").assertCountEquals(0)
                capture(screenshots, "${language}_S04_state_search.png")
                compose.onNode(hasTestTag("s04_search")).performTextReplacement("zzz")
                compose.waitForIdle()
                compose.onNode(hasText(context.getString(R.string.g2_s04_search_none))).assertExists()
                compose.onNode(search).performScrollTo().performClick()
                compose.onNode(hasContentDescription(context.getString(R.string.g2_s04_notifications)) and hasClickAction()).performScrollTo().performClick()
                compose.waitForIdle()
                capture(screenshots, "${language}_S04_state_reminders.png")
                compose.onNode(hasText(context.getString(R.string.showcase_s04_details)) and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.g2_s04_details_title))).assertIsDisplayed()
                compose.onNode(hasText(context.getString(R.string.screen_s05_title)) and hasClickAction()).assertIsDisplayed()
                capture(screenshots, "${language}_S04_state_details.png")
                compose.onNode(hasText(context.getString(R.string.g2_back)) and hasClickAction()).performClick()
                compose.onNode(hasText(context.getString(R.string.showcase_s04_filter_all)) and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.g2_schedule_canceled)) and hasClickAction()).performClick()
                compose.waitForIdle()
                compose.onNode(hasText(context.getString(R.string.g2_empty_intakes))).assertExists()
                capture(screenshots, "${language}_S04_state_filter.png")
            }
            if (scenario == "readonly") {
                compose.onNode(hasText("Demo A") and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.g2_confirm_intake)) and hasClickAction()).assertDoesNotExist()
                compose.onNode(hasText(context.getString(R.string.g2_snooze)) and hasClickAction()).assertDoesNotExist()
            }
            if (exerciseActions && screenId == ScreenId.S04) {
                compose.onNode(hasText("Demo A") and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.g2_snooze)) and hasClickAction()).performClick()
                compose.waitUntil(15000) {
                    compose.onAllNodesWithText(context.getString(R.string.g2_status_snoozed)).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNode(hasContentDescription(context.getString(R.string.nav_back)) and hasClickAction()).performClick()
                val upcomingTab = compose.onNode(hasText(context.getString(R.string.showcase_s04_tab_upcoming)) and hasClickAction())
                upcomingTab.performScrollTo().performClick().assertIsSelected()
                compose.onNode(hasText("Demo A") and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.g2_confirm_intake)) and hasClickAction()).performTouchInput { doubleClick() }
                compose.waitUntil(15000) {
                    compose.onAllNodesWithText(context.getString(R.string.g2_status_recorded)).fetchSemanticsNodes().isNotEmpty()
                }
                val quantity = kotlinx.coroutines.runBlocking { fixture.stock("household-demo-001").getOrThrow().items.single().availableQuantity }
                assertEquals(0, quantity!!.compareTo(java.math.BigDecimal("7")))
                compose.onNode(hasContentDescription(context.getString(R.string.nav_back)) and hasClickAction()).performClick()
                compose.onNode(hasText(context.getString(R.string.showcase_s04_tab_upcoming)) and hasClickAction()).performScrollTo().performClick()
                compose.onNode(hasText("Demo A") and hasClickAction()).assertDoesNotExist()
                compose.onNode(hasText(context.getString(R.string.showcase_s04_tab_past)) and hasClickAction()).performClick()
                compose.onNode(hasText("Demo A") and hasClickAction()).performScrollTo().assertIsDisplayed()
                compose.onNode(hasText(context.getString(R.string.showcase_s04_tab_today)) and hasClickAction()).performScrollTo().performClick()
                compose.waitForIdle()
                capture(screenshots, "${language}_S04_state_after_confirm.png")
            }
        }
    }
    private fun capture(screenshots: File, name: String) {
            val snapshot = if (name.contains("saved_target") || name.contains("action_error") || name.contains("state_details")) {
                checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            } else compose.onRoot().captureToImage().asAndroidBitmap()
            snapshot.let { bitmap ->
                File(screenshots, name).outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
    }
}
