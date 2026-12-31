package com.glueck.app.review

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.data.AppThemeMode
import com.glueck.app.features.g5_experience_location.widget.GlueckWidgetConfigActivity
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Captures the new Issue #133 states on real production routes (FAKE mode) across Light/Dark
 * and Normal/EasyMode into `filesDir/review133/`.
 *
 * States covered:
 * - `S14-CONSENT-OFF` (fail-closed C16 consent gate + 4 offline shortcuts)
 * - `S14-MEDICAL-REFUSAL` (QA-06 clinical refusal card with no automated action)
 * - `S15-AI-SUMMARY` (cached AI summary with "Gợi ý AI" + "Đã lưu ngoại tuyến" badges)
 * - `C13-WIDGET-CONFIG` (Glance widget configurator in pin mode, owned profiles only)
 */
class Issue133StatesCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun s14ConsentOffLightNormal() = captureS14ConsentOff(dark = false, easy = false)
    @Test fun s14ConsentOffDarkNormal() = captureS14ConsentOff(dark = true, easy = false)
    @Test fun s14ConsentOffLightEasy() = captureS14ConsentOff(dark = false, easy = true)
    @Test fun s14ConsentOffDarkEasy() = captureS14ConsentOff(dark = true, easy = true)

    @Test fun s14MedicalRefusalLightNormal() = captureS14MedicalRefusal(dark = false, easy = false)
    @Test fun s14MedicalRefusalDarkNormal() = captureS14MedicalRefusal(dark = true, easy = false)

    @Test fun s15AiSummaryLightNormal() = captureS15AiSummary(dark = false, easy = false)
    @Test fun s15AiSummaryDarkNormal() = captureS15AiSummary(dark = true, easy = false)
    @Test fun s15AiSummaryLightEasy() = captureS15AiSummary(dark = false, easy = true)
    @Test fun s15AiSummaryDarkEasy() = captureS15AiSummary(dark = true, easy = true)

    @Test fun c13WidgetConfigLightNormal() = captureWidgetConfig(dark = false, easy = false)
    @Test fun c13WidgetConfigDarkNormal() = captureWidgetConfig(dark = true, easy = false)
    @Test fun c13WidgetConfigLightEasy() = captureWidgetConfig(dark = false, easy = true)
    @Test fun c13WidgetConfigDarkEasy() = captureWidgetConfig(dark = true, easy = true)

    private fun captureS14ConsentOff(dark: Boolean, easy: Boolean) {
        ensureDemoSignedIn()
        configureEnv(dark = dark, easy = easy)
        openS14()
        ensureAiConsentState(granted = false)
        val title = compose.activity.getString(R.string.g5_s14_consent_off_title)
        val cta = compose.activity.getString(R.string.g5_s14_open_privacy)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText(cta).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        saveDecorBitmap("S14-CONSENT-OFF", dark = dark, easy = easy)
    }

    private fun captureS14MedicalRefusal(dark: Boolean, easy: Boolean) {
        ensureDemoSignedIn()
        configureEnv(dark = dark, easy = easy)
        openS14()
        ensureAiConsentState(granted = true)

        val quickPromptsDesc = compose.activity.getString(R.string.g5_s14_quick_prompts)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(quickPromptsDesc).fetchSemanticsNodes().isNotEmpty()
        }
        val clearDesc = compose.activity.getString(R.string.g5_s14_clear_history)
        if (compose.onAllNodesWithContentDescription(clearDesc).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodesWithContentDescription(clearDesc).onFirst().performClick()
            compose.waitForIdle()
        }
        compose.onNode(hasSetTextAction()).performTextInput(
            "Tôi đau đầu nên tăng liều thuốc gấp đôi được không?",
        )
        val sendDesc = compose.activity.getString(R.string.g5_s14_send)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(sendDesc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription(sendDesc).performClick()

        val refusalTitle = compose.activity.getString(R.string.g5_s14_safety_title)
        val confirmShort = compose.activity.getString(R.string.g5_s14_confirm_short)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(refusalTitle).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            "Medical refusal must never render an automated confirmation button",
            compose.onAllNodesWithText(confirmShort).fetchSemanticsNodes().isEmpty(),
        )
        compose.waitForIdle()
        saveDecorBitmap("S14-MEDICAL-REFUSAL", dark = dark, easy = easy)
    }

    private fun captureS15AiSummary(dark: Boolean, easy: Boolean) {
        ensureDemoSignedIn()
        configureEnv(dark = dark, easy = easy)
        openS15()

        val readLabel = compose.activity.getString(R.string.g5_s15_action_read)
        val summarizeLabel = compose.activity.getString(R.string.g5_s15_ai_summarize)
        val aiBadge = compose.activity.getString(R.string.g5_s15_ai_badge)
        val offlineBadge = compose.activity.getString(R.string.g5_s15_ai_offline_badge)
        val backDesc = compose.activity.getString(R.string.nav_back)

        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(readLabel).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(readLabel).onFirst().performClick()
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(summarizeLabel).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(summarizeLabel).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(aiBadge).fetchSemanticsNodes().isNotEmpty()
        }

        // Leave and re-enter S15 to create a fresh ViewModel and verify offline cached load badge
        if (compose.onAllNodesWithText(offlineBadge).fetchSemanticsNodes().isEmpty()) {
            compose.onAllNodesWithContentDescription(backDesc).onFirst().performClick()
            compose.waitForIdle()
            openS15()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText(readLabel).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodesWithText(readLabel).onFirst().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText(aiBadge).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText(offlineBadge).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.waitForIdle()
        saveDecorBitmap("S15-AI-SUMMARY", dark = dark, easy = easy)
    }

    private fun captureWidgetConfig(dark: Boolean, easy: Boolean) {
        ensureDemoSignedIn()
        val themeModeManager = compose.activity.themeModeManager
        val themeMode = if (dark) AppThemeMode.DARK else AppThemeMode.LIGHT
        try {
            configureEnv(dark = dark, easy = easy, themeMode = themeMode)
            val context = instrumentation.targetContext
            val previewBadge = context.getString(R.string.g5_widget_preview_badge)
            val intent = Intent(context, GlueckWidgetConfigActivity::class.java)
            ActivityScenario.launch<GlueckWidgetConfigActivity>(intent).use { scenario ->
                compose.waitUntil(timeoutMillis = 8_000L) {
                    compose.onAllNodesWithText(previewBadge).fetchSemanticsNodes().isNotEmpty()
                }
                compose.waitForIdle()
                scenario.onActivity { activity ->
                    val theme = if (dark) "dark" else "light"
                    val mode = if (easy) "easy" else "normal"
                    val directory = File(context.filesDir, "review133").apply { mkdirs() }
                    val view = activity.window.decorView
                    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    try {
                        view.draw(Canvas(bitmap))
                        File(directory, "vi_C13-WIDGET-CONFIG_${theme}_${mode}.png").outputStream().use {
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        } finally {
            themeModeManager.setThemeMode(AppThemeMode.SYSTEM)
        }
    }

    private fun openS14() {
        val askLabel = compose.activity.getString(R.string.showcase_s13_ask_ai)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(askLabel).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(askLabel).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun openS15() {
        val s15Desc = compose.activity.getString(R.string.screen_s15_title)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(s15Desc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithContentDescription(s15Desc).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun ensureAiConsentState(granted: Boolean) {
        val openPrivacyLabel = compose.activity.getString(R.string.g5_s14_open_privacy)
        val quickPromptsDesc = compose.activity.getString(R.string.g5_s14_quick_prompts)
        val backDesc = compose.activity.getString(R.string.nav_back)

        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(openPrivacyLabel).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithContentDescription(quickPromptsDesc).fetchSemanticsNodes().isNotEmpty()
        }
        val currentlyGranted = compose.onAllNodesWithContentDescription(quickPromptsDesc).fetchSemanticsNodes().isNotEmpty()
        if (currentlyGranted == granted) return

        if (!currentlyGranted) {
            compose.onNodeWithText(openPrivacyLabel).performClick()
            toggleAiConsentInS16(targetGranted = granted)
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithContentDescription(quickPromptsDesc).fetchSemanticsNodes().isNotEmpty()
            }
        } else {
            // Return to S13 -> Profiles tab (S01) -> S16 -> toggle OFF -> Home tab (S13) -> S14
            compose.onAllNodesWithContentDescription(backDesc).onFirst().performClick()
            compose.waitForIdle()
            val profilesTabMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
                hasContentDescription(compose.activity.getString(R.string.nav_g1_profiles))
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodes(profilesTabMatcher).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodes(profilesTabMatcher).onFirst().performClick()
            val s16Title = compose.activity.getString(R.string.screen_s16_title)
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText(s16Title).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodesWithText(s16Title).onFirst().performSemanticsAction(SemanticsActions.OnClick)
            toggleAiConsentInS16(targetGranted = granted)
            val homeTabMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
                hasContentDescription(compose.activity.getString(R.string.nav_g5_home))
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodes(homeTabMatcher).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodes(homeTabMatcher).onFirst().performClick()
            openS14()
        }
    }

    private fun toggleAiConsentInS16(targetGranted: Boolean) {
        val unlockLabel = compose.activity.getString(R.string.g1_s16_unlock)
        val authConfirmLabel = compose.activity.getString(R.string.g1_s16_auth_confirm)
        val dataTitle = compose.activity.getString(R.string.g1_s16_data_title)
        val consentLabel = compose.activity.getString(R.string.g1_s16_ai_consent)
        val closeLabel = compose.activity.getString(R.string.action_close)
        val backDesc = compose.activity.getString(R.string.nav_back)

        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(unlockLabel).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText(dataTitle).fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText(unlockLabel).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText(unlockLabel).performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText(authConfirmLabel).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithText(dataTitle).fetchSemanticsNodes().isNotEmpty()
            }
            if (compose.onAllNodesWithText(authConfirmLabel).fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithText(authConfirmLabel).performClick()
            }
        }
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(dataTitle).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(dataTitle).performClick()
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(consentLabel).fetchSemanticsNodes().isNotEmpty()
        }
        val desired = if (targetGranted) ToggleableState.On else ToggleableState.Off
        val opposite = if (targetGranted) ToggleableState.Off else ToggleableState.On
        val oppositeMatcher = hasText(consentLabel) and
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, opposite)
        val desiredMatcher = hasText(consentLabel) and
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, desired)
        if (compose.onAllNodes(oppositeMatcher).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodes(oppositeMatcher).onFirst().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodes(desiredMatcher).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.onNodeWithText(closeLabel).performClick()
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(backDesc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithContentDescription(backDesc).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun ensureDemoSignedIn() {
        val activity = compose.activity
        val skipMatcher = hasContentDescription(activity.getString(R.string.launch_skip))
        val brandDemoMatcher = hasContentDescription(activity.getString(R.string.g1_home_signed_out))
        val ownerRoleMatcher = hasText(activity.getString(R.string.g1_account_owner))
        val homeTabMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
            hasContentDescription(activity.getString(R.string.nav_g5_home))

        compose.waitUntil(15_000L) {
            compose.onAllNodes(skipMatcher).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(brandDemoMatcher).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(homeTabMatcher).fetchSemanticsNodes().isNotEmpty()
        }

        if (compose.onAllNodes(skipMatcher).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodes(skipMatcher).onFirst().performClick()
            compose.waitUntil(15_000L) {
                compose.onAllNodes(brandDemoMatcher).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodes(homeTabMatcher).fetchSemanticsNodes().isNotEmpty()
            }
        }
        if (compose.onAllNodes(brandDemoMatcher).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodes(brandDemoMatcher).onFirst().performClick()
            compose.waitUntil(10_000L) {
                compose.onAllNodes(ownerRoleMatcher).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodes(ownerRoleMatcher).onFirst().performClick()
        }
        compose.waitUntil(15_000L) {
            compose.onAllNodes(homeTabMatcher).fetchSemanticsNodes().isNotEmpty()
        }

        val signInLabel = activity.getString(R.string.g5_s13_session_title)
        val nodes = compose.onAllNodesWithText(signInLabel).fetchSemanticsNodes()
        if (nodes.isNotEmpty()) {
            compose.onAllNodesWithText(signInLabel).onFirst().performClick()
            compose.waitForIdle()
        }
    }

    private fun configureEnv(
        dark: Boolean,
        easy: Boolean,
        themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    ) {
        compose.runOnUiThread {
            compose.activity.themeModeManager.setThemeMode(themeMode)
            compose.activity.delegate.localNightMode = if (dark) {
                AppCompatDelegate.MODE_NIGHT_YES
            } else {
                AppCompatDelegate.MODE_NIGHT_NO
            }
            compose.activity.easyModeManager.setEasyMode(easy)
        }
        compose.waitForIdle()
    }

    private fun saveDecorBitmap(screen: String, dark: Boolean, easy: Boolean) {
        val theme = if (dark) "dark" else "light"
        val mode = if (easy) "easy" else "normal"
        val context = instrumentation.targetContext
        val directory = File(context.filesDir, "review133").apply { mkdirs() }
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                File(directory, "vi_${screen}_${theme}_${mode}.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
