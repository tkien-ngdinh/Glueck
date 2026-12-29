package com.glueck.app.review

import android.os.SystemClock
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.GlueckShell
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.ui.S02UiState
import com.glueck.app.features.g4_care_coordination.ui.S02AccessSharingContent
import com.glueck.app.features.g4_care_coordination.ui.S10SupportShiftsContent
import com.glueck.app.features.g4_care_coordination.ui.S10UiState
import com.glueck.app.features.g4_care_coordination.ui.common.AppCommonRoutes
import com.glueck.app.features.g4_care_coordination.ui.common.AppProfileSetupContent
import com.glueck.app.features.g4_care_coordination.ui.common.AppProfileSetupUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Automated AVD visual capture test for Issue #79 covering all 4 common screens
 * (`APP-PROFILE`, `APP-PERMISSIONS`, `APP-TERMS`, `APP-PRIVACY`) and all 5 G4 screens
 * (`S02`, `S09`, `S10`, `S22`, `S23`) via real [MainActivity] -> [GlueckShell] routes.
 *
 * Writes `vi_<CODE>_<light|dark>_<normal|easy>.png` (and `_scroll.png` for scrollable routes)
 * into `targetContext.filesDir/review89` for `scripts/visual_review.py` & `run_visual_review.ps1`.
 */
@RunWith(AndroidJUnit4::class)
class G4VisualCaptureTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test fun appProfileLightNormal() = captureScreen("APP-PROFILE", AppCommonRoutes.PROFILE_SETUP, dark = false, easy = false, captureScroll = true)
    @Test fun appProfileLightEasy() = captureScreen("APP-PROFILE", AppCommonRoutes.PROFILE_SETUP, dark = false, easy = true, captureScroll = true)
    @Test fun appProfileDarkNormal() = captureScreen("APP-PROFILE", AppCommonRoutes.PROFILE_SETUP, dark = true, easy = false, captureScroll = true)
    @Test fun appProfileDarkEasy() = captureScreen("APP-PROFILE", AppCommonRoutes.PROFILE_SETUP, dark = true, easy = true, captureScroll = true)

    @Test
    fun appProfileSaveFeedbackStaysBesideContinueOnShortEasyModeScreen() {
        val state = mutableStateOf(AppProfileSetupUiState())
        var saveAttempts = 0
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                GlueckTheme(darkTheme = true, easyMode = true) {
                    AppProfileSetupContent(
                        state = state.value,
                        onSkip = {},
                        onSelectRelation = {},
                        onToggleCareReminders = {},
                        onToggleEasyMode = {},
                        onEditNameClick = {},
                        onDismissEditName = {},
                        onSaveName = {},
                        onContinue = {
                            saveAttempts++
                            state.value = state.value.copy(saving = true, saveFailed = false)
                        },
                        modifier = Modifier.height(480.dp),
                    )
                }
            }
        }
        val continueButton = composeRule.onNodeWithText(composeRule.activity.getString(R.string.app_common_continue))
        continueButton.performClick()
        continueButton.assertIsNotEnabled()
        composeRule.runOnIdle { state.value = state.value.copy(saving = false, saveFailed = true) }

        val error = composeRule.onNodeWithText(composeRule.activity.getString(R.string.g1a_profile_sync_failed))
        error.assertIsDisplayed()
        continueButton.assertIsDisplayed()
        assertTrue(error.fetchSemanticsNode().boundsInRoot.bottom < continueButton.fetchSemanticsNode().boundsInRoot.top)
        saveWindowScreenshot("app_profile_save_error_dark_easy.png")

        continueButton.performClick()
        error.assertDoesNotExist()
        continueButton.assertIsNotEnabled()
        composeRule.runOnIdle { assertEquals(2, saveAttempts) }
    }

    @Test fun appPermissionsLightNormal() = captureScreen("APP-PERMISSIONS", AppCommonRoutes.PERMISSIONS, dark = false, easy = false, captureScroll = true)
    @Test fun appPermissionsLightEasy() = captureScreen("APP-PERMISSIONS", AppCommonRoutes.PERMISSIONS, dark = false, easy = true, captureScroll = true)
    @Test fun appPermissionsDarkNormal() = captureScreen("APP-PERMISSIONS", AppCommonRoutes.PERMISSIONS, dark = true, easy = false, captureScroll = true)
    @Test fun appPermissionsDarkEasy() = captureScreen("APP-PERMISSIONS", AppCommonRoutes.PERMISSIONS, dark = true, easy = true, captureScroll = true)

    @Test fun appTermsLightNormal() = captureScreen("APP-TERMS", AppCommonRoutes.TERMS, dark = false, easy = false, captureScroll = true)
    @Test fun appTermsLightEasy() = captureScreen("APP-TERMS", AppCommonRoutes.TERMS, dark = false, easy = true, captureScroll = true)
    @Test fun appTermsDarkNormal() = captureScreen("APP-TERMS", AppCommonRoutes.TERMS, dark = true, easy = false, captureScroll = true)
    @Test fun appTermsDarkEasy() = captureScreen("APP-TERMS", AppCommonRoutes.TERMS, dark = true, easy = true, captureScroll = true)

    @Test fun appPrivacyLightNormal() = captureScreen("APP-PRIVACY", AppCommonRoutes.PRIVACY, dark = false, easy = false, captureScroll = true)
    @Test fun appPrivacyLightEasy() = captureScreen("APP-PRIVACY", AppCommonRoutes.PRIVACY, dark = false, easy = true, captureScroll = true)
    @Test fun appPrivacyDarkNormal() = captureScreen("APP-PRIVACY", AppCommonRoutes.PRIVACY, dark = true, easy = false, captureScroll = true)
    @Test fun appPrivacyDarkEasy() = captureScreen("APP-PRIVACY", AppCommonRoutes.PRIVACY, dark = true, easy = true, captureScroll = true)

    @Test fun s02LightNormal() = captureScreen("S02", s02Route(), dark = false, easy = false, captureScroll = true)
    @Test fun s02LightEasy() = captureScreen("S02", s02Route(), dark = false, easy = true, captureScroll = true)
    @Test fun s02DarkNormal() = captureScreen("S02", s02Route(), dark = true, easy = false, captureScroll = true)
    @Test fun s02DarkEasy() = captureScreen("S02", s02Route(), dark = true, easy = true, captureScroll = true)

    @Test fun s09LightNormal() = captureScreen("S09", s09Route(), dark = false, easy = false, captureScroll = true)
    @Test fun s09LightEasy() = captureScreen("S09", s09Route(), dark = false, easy = true, captureScroll = true)
    @Test fun s09DarkNormal() = captureScreen("S09", s09Route(), dark = true, easy = false, captureScroll = true)
    @Test fun s09DarkEasy() = captureScreen("S09", s09Route(), dark = true, easy = true, captureScroll = true)

    @Test fun s10LightNormal() = captureScreen("S10", s10Route(), dark = false, easy = false, captureScroll = true)
    @Test fun s10LightEasy() = captureScreen("S10", s10Route(), dark = false, easy = true, captureScroll = true)
    @Test fun s10DarkNormal() = captureScreen("S10", s10Route(), dark = true, easy = false, captureScroll = true)
    @Test fun s10DarkEasy() = captureScreen("S10", s10Route(), dark = true, easy = true, captureScroll = true)

    @Test fun s22LightNormal() = captureScreen("S22", s22Route(), dark = false, easy = false, captureScroll = true)
    @Test fun s22LightEasy() = captureScreen("S22", s22Route(), dark = false, easy = true, captureScroll = true)
    @Test fun s22DarkNormal() = captureScreen("S22", s22Route(), dark = true, easy = false, captureScroll = true)
    @Test fun s22DarkEasy() = captureScreen("S22", s22Route(), dark = true, easy = true, captureScroll = true)

    @Test fun s23LightNormal() = captureScreen("S23", s23Route(), dark = false, easy = false, captureScroll = true)
    @Test fun s23LightEasy() = captureScreen("S23", s23Route(), dark = false, easy = true, captureScroll = true)
    @Test fun s23DarkNormal() = captureScreen("S23", s23Route(), dark = true, easy = false, captureScroll = true)
    @Test fun s23DarkEasy() = captureScreen("S23", s23Route(), dark = true, easy = true, captureScroll = true)

    // Issue #114 C22/C23 new state captures (S22-SCANNER, S22-SHEET, S23-DETAIL)
    @Test fun s22ScannerLightNormal() = captureS22Scanner(dark = false)
    @Test fun s22ScannerDarkNormal() = captureS22Scanner(dark = true)
    @Test fun s22SheetLightNormal() = captureS22Sheet(dark = false)
    @Test fun s22SheetDarkNormal() = captureS22Sheet(dark = true)
    @Test fun s23DetailLightNormal() = captureS23Detail(dark = false)
    @Test fun s23DetailDarkNormal() = captureS23Detail(dark = true)

    @Test fun s02AuditLightNormal() = captureS02Audit(dark = false)
    @Test fun s02AuditDarkNormal() = captureS02Audit(dark = true)
    @Test fun s10ClosureLightNormal() = captureS10Closure(dark = false, easy = false)
    @Test fun s10ClosureDarkNormal() = captureS10Closure(dark = true, easy = false)
    @Test fun s10ClosureLightEasy() = captureS10Closure(dark = false, easy = true)
    @Test fun s10ClosureDarkEasy() = captureS10Closure(dark = true, easy = true)
    @Test fun s02AuditEmptyLightNormal() = captureS02AuditEmpty(dark = false)
    @Test fun s02AuditEmptyDarkNormal() = captureS02AuditEmpty(dark = true)
    @Test fun s10CallDisconnectErrorLightNormal() = captureS10CallDisconnectError(dark = false)
    @Test fun s10CallDisconnectErrorDarkNormal() = captureS10CallDisconnectError(dark = true)

    private fun captureS22Scanner(dark: Boolean) {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.uiAutomation.grantRuntimePermission(inst.targetContext.packageName, android.Manifest.permission.CAMERA)
        mountAndNavigate(s22Route(), dark = dark, easy = false)
        val target = composeRule.onAllNodesWithText(composeRule.activity.getString(R.string.g4_figma_s22_btn_scan))[0]
        runCatching { target.performScrollTo() }
        target.performClick()
        composeRule.waitForIdle()
        Thread.sleep(700L)
        val theme = if (dark) "dark" else "light"
        saveWindowScreenshot("vi_S22-SCANNER_${theme}_normal.png")
    }

    private fun captureS22Sheet(dark: Boolean) {
        mountAndNavigate(s22Route(), dark = dark, easy = false)
        val target = composeRule.onAllNodesWithText(composeRule.activity.getString(R.string.g4_figma_s22_detail_pill))[0]
        runCatching { target.performScrollTo() }
        target.performClick()
        composeRule.waitForIdle()
        Thread.sleep(700L)
        val theme = if (dark) "dark" else "light"
        saveWindowScreenshot("vi_S22-SHEET_${theme}_normal.png")
    }

    private fun captureS02Audit(dark: Boolean) {
        mountAndNavigate(s02Route(), dark = dark, easy = false)
        composeRule.onNodeWithTag("s02_open_audit_btn").performClick()
        composeRule.waitForIdle()
        SystemClock.sleep(1500)
        val theme = if (dark) "dark" else "light"
        saveWindowScreenshot("vi_S02-AUDIT_${theme}_normal.png")
    }

    private fun captureS02AuditEmpty(dark: Boolean) {
        composeRule.activityRule.scenario.onActivity { activity ->
            WindowCompat.setDecorFitsSystemWindows(activity.window, false)
            activity.setContent {
                GlueckTheme(darkTheme = dark, easyMode = false) {
                    S02AccessSharingContent(
                        state = S02UiState(auditEntries = emptyList()),
                        onNavigateBack = {},
                        onInviteeChanged = {},
                        onPurposeChanged = {},
                        onHouseholdIdChanged = {},
                        onRoleSelected = {},
                        onTtlSelected = {},
                        onToggleHealthRead = {},
                        onToggleMedConfirm = {},
                        onToggleCareTasks = {},
                        onToggleInventory = {},
                        onToggleCallPolicy = {},
                        onCreateGrant = {},
                        onVerifyBackendAccess = {},
                        onRevokeScope = { _, _ -> },
                        onRevokeCallPolicy = {},
                        onRevokeAll = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("s02_open_audit_btn").performClick()
        composeRule.waitForIdle()
        SystemClock.sleep(1200)
        val theme = if (dark) "dark" else "light"
        saveWindowScreenshot("vi_S02-AUDIT-EMPTY_${theme}_normal.png")
    }

    private fun captureS10Closure(dark: Boolean, easy: Boolean) {
        mountAndNavigate(s10Route(), dark = dark, easy = easy)
        composeRule.onNodeWithText("Ca chiều", substring = true).performClick()
        composeRule.waitForIdle()
        SystemClock.sleep(600)
        composeRule.onNodeWithTag("s10_open_closure_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        SystemClock.sleep(1200)
        // Verify confirm button is reachable via scroll even in Easy Mode (Item 4)
        composeRule.onNodeWithTag("s10_confirm_closure_btn").performScrollTo().assertIsDisplayed()
        composeRule.waitForIdle()
        val theme = if (dark) "dark" else "light"
        val mode = if (easy) "easy" else "normal"
        saveWindowScreenshot("vi_S10-CLOSURE_${theme}_${mode}.png")
    }

    private fun captureS10CallDisconnectError(dark: Boolean) {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.easyModeManager.setEasyMode(false)
            activity.setContent {
                GlueckTheme(darkTheme = dark, easyMode = false) {
                    S10SupportShiftsContent(
                        state = S10UiState(callDisconnectFailed = true),
                        onNavigateBack = {},
                        onSelectDay = {},
                        onSelectTime = {},
                        onToggleRepeatWeekdays = {},
                        onCounterChanged = {},
                        onAcceptProposal = {},
                        onSubmitScheduledProposal = {},
                        onSubmitCounter = {},
                        onCloseEngagement = {},
                        onClaimShift = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        SystemClock.sleep(1500)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("s10_call_disconnect_error_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("s10_retry_call_disconnect_btn").assertIsDisplayed()
        SystemClock.sleep(300)
        val theme = if (dark) "dark" else "light"
        saveWindowScreenshot("vi_S10-CALL-DISCONNECT-ERR_${theme}_normal.png")
    }

    private fun captureS23Detail(dark: Boolean) {
        mountAndNavigate(s23Route(), dark = dark, easy = false)
        val target = composeRule.onAllNodesWithText(composeRule.activity.getString(R.string.g4_figma_s23_pill_duty))[0]
        runCatching { target.performScrollTo() }
        target.performClick()
        composeRule.waitForIdle()
        Thread.sleep(700L)
        val theme = if (dark) "dark" else "light"
        saveWindowScreenshot("vi_S23-DETAIL_${theme}_normal.png")
    }

    private fun mountAndNavigate(route: String, dark: Boolean, easy: Boolean) {
        lateinit var navController: NavHostController
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.easyModeManager.setEasyMode(easy)
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            activity.setContent {
                val controller = rememberNavController()
                navController = controller
                GlueckTheme(darkTheme = dark, easyMode = easy) {
                    GlueckShell(
                        languagePreference = AppLanguagePreference.VIETNAMESE,
                        onSelectLanguage = {},
                        easyMode = easy,
                        onToggleEasyMode = {},
                        navController = controller,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { navController.navigate(route) { launchSingleTop = true } }
        composeRule.waitUntil(10_000L) { navController.currentDestination?.route != "g5_experience_location" }
        composeRule.waitForIdle()
        Thread.sleep(600L)
        composeRule.waitForIdle()
    }

    private fun s02Route(): String = GlueckScreen.byScreenId(ScreenId.S02).createRoute(FakeAccessChecker.DEFAULT_PROFILE_ID)
    private fun s09Route(): String = GlueckScreen.byScreenId(ScreenId.S09).createRoute(FakeAccessChecker.DEFAULT_PROFILE_ID)
    private fun s10Route(): String = GlueckScreen.byScreenId(ScreenId.S10).createRoute(FakeAccessChecker.DEFAULT_ENGAGEMENT_ID)
    private fun s22Route(): String = GlueckScreen.byScreenId(ScreenId.S22).createRoute(FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)
    private fun s23Route(): String = GlueckScreen.byScreenId(ScreenId.S23).createRoute("shift-req-01")

    /**
     * Mounts [GlueckShell] with the requested [dark] and [easy] theme flags, navigates to [route],
     * and writes top-of-screen (and optional scrolled-bottom) PNGs into `files/review89`.
     *
     * @param screenCode Canonical screen code (e.g. `APP-PROFILE`, `S02`).
     * @param route Concrete navigation route registered in `AppNavHost`.
     * @param dark True for Dark Theme, false for Light Theme.
     * @param easy True for EasyMode typography and 56dp touch targets.
     * @param captureScroll When true, scrolls to `scroll_bottom_anchor` and saves an additional `_scroll.png`.
     */
    private fun captureScreen(
        screenCode: String,
        route: String,
        dark: Boolean,
        easy: Boolean,
        captureScroll: Boolean,
    ) {
        lateinit var navController: NavHostController

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.easyModeManager.setEasyMode(easy)
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            activity.setContent {
                val controller = rememberNavController()
                navController = controller
                GlueckTheme(darkTheme = dark, easyMode = easy) {
                    GlueckShell(
                        languagePreference = AppLanguagePreference.VIETNAMESE,
                        onSelectLanguage = {},
                        easyMode = easy,
                        onToggleEasyMode = {},
                        navController = controller,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            navController.navigate(route) { launchSingleTop = true }
        }
        composeRule.waitUntil(10_000L) {
            navController.currentDestination?.route != "g5_experience_location"
        }
        composeRule.waitForIdle()
        Thread.sleep(600L)
        composeRule.waitForIdle()

        val themeLabel = if (dark) "dark" else "light"
        val modeLabel = if (easy) "easy" else "normal"
        val baseName = "vi_${screenCode}_${themeLabel}_${modeLabel}"
        saveWindowScreenshot("$baseName.png")

        if (captureScroll) {
            runCatching {
                composeRule.onNodeWithTag("scroll_bottom_anchor").performScrollTo()
                composeRule.waitForIdle()
                Thread.sleep(300L)
                saveWindowScreenshot("${baseName}_scroll.png")
            }
        }
    }

    private fun saveWindowScreenshot(fileName: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        assertNotNull("Failed to capture screenshot for $fileName", bitmap)

        val outputDir = File(instrumentation.targetContext.filesDir, "review89").apply { mkdirs() }
        val targetFile = File(outputDir, fileName)
        FileOutputStream(targetFile).use { stream ->
            assertTrue(
                "Failed to compress PNG $fileName",
                bitmap!!.compress(Bitmap.CompressFormat.PNG, 100, stream),
            )
        }
        bitmap?.recycle()
    }
}
