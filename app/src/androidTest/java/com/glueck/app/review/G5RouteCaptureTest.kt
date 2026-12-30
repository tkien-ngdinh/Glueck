package com.glueck.app.review

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.data.AppThemeMode
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Captures real production routes for Issue #80 (S12, S13, S14, S15, S24, APP-SETTINGS)
 * across Light/Dark and Normal/EasyMode, plus C12/C15 acceptance assertions.
 */
class G5RouteCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test fun s13LightNormal() = captureS13(dark = false, easy = false)
    @Test fun s13DarkNormal() = captureS13(dark = true, easy = false)
    @Test fun s13LightEasy() = captureS13(dark = false, easy = true)
    @Test fun s13DarkEasy() = captureS13(dark = true, easy = true)

    @Test fun s12LightNormal() = captureViaHomeContentDesc(
        screen = "S12",
        targetDescRes = R.string.screen_s12_title,
        dark = false,
        easy = false,
    )
    @Test fun s12DarkNormal() = captureViaHomeContentDesc(
        screen = "S12",
        targetDescRes = R.string.screen_s12_title,
        dark = true,
        easy = false,
    )
    @Test fun s12LightEasy() = captureViaHomeContentDesc(
        screen = "S12",
        targetDescRes = R.string.screen_s12_title,
        dark = false,
        easy = true,
    )
    @Test fun s12DarkEasy() = captureViaHomeContentDesc(
        screen = "S12",
        targetDescRes = R.string.screen_s12_title,
        dark = true,
        easy = true,
    )

    @Test fun s14LightNormal() = captureS14(dark = false, easy = false)
    @Test fun s14DarkNormal() = captureS14(dark = true, easy = false)
    @Test fun s14LightEasy() = captureS14(dark = false, easy = true)
    @Test fun s14DarkEasy() = captureS14(dark = true, easy = true)

    @Test fun s15LightNormal() = captureViaHomeContentDesc(
        screen = "S15",
        targetDescRes = R.string.screen_s15_title,
        dark = false,
        easy = false,
    )
    @Test fun s15DarkNormal() = captureViaHomeContentDesc(
        screen = "S15",
        targetDescRes = R.string.screen_s15_title,
        dark = true,
        easy = false,
    )
    @Test fun s15LightEasy() = captureViaHomeContentDesc(
        screen = "S15",
        targetDescRes = R.string.screen_s15_title,
        dark = false,
        easy = true,
    )
    @Test fun s15DarkEasy() = captureViaHomeContentDesc(
        screen = "S15",
        targetDescRes = R.string.screen_s15_title,
        dark = true,
        easy = true,
    )

    @Test fun s24LightNormal() = captureS24(dark = false, easy = false)
    @Test fun s24DarkNormal() = captureS24(dark = true, easy = false)
    @Test fun s24LightEasy() = captureS24(dark = false, easy = true)
    @Test fun s24DarkEasy() = captureS24(dark = true, easy = true)

    @Test fun appSettingsLightNormal() = captureSettings(dark = false, easy = false)
    @Test fun appSettingsDarkNormal() = captureSettings(dark = true, easy = false)
    @Test fun appSettingsLightEasy() = captureSettings(dark = false, easy = true)
    @Test fun appSettingsDarkEasy() = captureSettings(dark = true, easy = true)

    @Test
    fun acceptC12EmergencyCardFlows() {
        ensureDemoSignedIn()
        configureEnv(dark = false, easy = false)
        val s12Desc = compose.activity.getString(R.string.screen_s12_title)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(s12Desc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithContentDescription(s12Desc).onFirst().performClick()
        compose.waitForIdle()

        // 1) Open ICE source item dialog
        val iceName = "Nguyễn Minh Anh"
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(iceName).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(iceName).onFirst().performClick()
        val sourceTitle = compose.activity.getString(R.string.g5_s12_source_dialog_title)
        compose.waitUntil(timeoutMillis = 3_000L) {
            compose.onAllNodesWithText(sourceTitle).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(compose.activity.getString(R.string.g5_s12_close)).performClick()
        compose.waitForIdle()

        // 2) Simulate stale data & verify stale warning + short card stale badge
        val toggleStale = compose.activity.getString(R.string.g5_s12_toggle_stale)
        compose.onNodeWithText(toggleStale).performScrollTo().performClick()
        val staleBadge = compose.activity.getString(R.string.g5_s12_short_card_stale_badge)
        compose.onNodeWithText(compose.activity.getString(R.string.g5_s12_export_short))
            .performScrollTo()
            .performClick()
        val shortTitle = compose.activity.getString(R.string.g5_s12_short_card_title)
        compose.waitUntil(timeoutMillis = 3_000L) {
            compose.onAllNodesWithText(shortTitle).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText(staleBadge).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(compose.activity.getString(R.string.g5_s12_close)).performClick()
    }

    @Test
    fun acceptC15TrustedReadingFlows() {
        ensureDemoSignedIn()
        configureEnv(dark = false, easy = false)
        val s15Desc = compose.activity.getString(R.string.screen_s15_title)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(s15Desc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithContentDescription(s15Desc).onFirst().performClick()
        compose.waitForIdle()

        val readLabel = compose.activity.getString(R.string.g5_s15_action_read)
        val saveLabel = compose.activity.getString(R.string.g5_s15_action_save)
        val savedLabel = compose.activity.getString(R.string.g5_s15_action_saved)
        val openSourceLabel = compose.activity.getString(R.string.g5_s15_action_open_source)
        val listenLabel = compose.activity.getString(R.string.g5_s15_action_listen)
        val stopListenLabel = compose.activity.getString(R.string.g5_s15_action_stop_listen)

        // 1) Read + bookmark save + view saved filter
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(readLabel).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(readLabel).onFirst().performClick()
        compose.waitUntil(timeoutMillis = 3_000L) {
            compose.onAllNodesWithText(saveLabel).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(saveLabel).onFirst().performClick()
        compose.waitUntil(timeoutMillis = 3_000L) {
            compose.onAllNodesWithText(savedLabel).fetchSemanticsNodes().isNotEmpty()
        }

        val viewSavedOne = compose.activity.getString(R.string.g5_s15_view_saved, 1)
        compose.onNodeWithText(viewSavedOne).performClick()
        val viewAll = compose.activity.getString(R.string.g5_s15_view_all)
        compose.waitUntil(timeoutMillis = 3_000L) {
            compose.onAllNodesWithText(viewAll).fetchSemanticsNodes().isNotEmpty()
        }

        // 2) Open verified source dialog
        compose.onAllNodesWithText(openSourceLabel).onFirst().performClick()
        val sourceTitle = compose.activity.getString(R.string.g5_s15_source_dialog_title)
        compose.waitUntil(timeoutMillis = 3_000L) {
            compose.onAllNodesWithText(sourceTitle).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(compose.activity.getString(R.string.g5_s12_close)).performClick()

        // 3) Toggle TTS audio playback & stop
        compose.onAllNodesWithText(listenLabel).onFirst().performClick()
        compose.waitUntil(timeoutMillis = 3_000L) {
            compose.onAllNodesWithText(stopListenLabel).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(stopListenLabel).onFirst().performClick()
        compose.waitUntil(timeoutMillis = 3_000L) {
            compose.onAllNodesWithText(listenLabel).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun captureS13(dark: Boolean, easy: Boolean) {
        ensureDemoSignedIn()
        configureEnv(dark = dark, easy = easy)
        val careTitle = compose.activity.getString(R.string.showcase_s13_care_title)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(careTitle).fetchSemanticsNodes().isNotEmpty()
        }
        saveDecorBitmap(screen = "S13", dark = dark, easy = easy)
        compose.onNodeWithTag("scroll_bottom_anchor").performScrollTo()
        compose.waitForIdle()
        saveDecorBitmap(screen = "S13", dark = dark, easy = easy, suffix = "_scroll")
    }

    private fun captureViaHomeContentDesc(
        screen: String,
        targetDescRes: Int,
        dark: Boolean,
        easy: Boolean,
    ) {
        ensureDemoSignedIn()
        configureEnv(dark = dark, easy = easy)
        val desc = compose.activity.getString(targetDescRes)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(desc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithContentDescription(desc).onFirst().performClick()
        compose.waitForIdle()
        saveDecorBitmap(screen = screen, dark = dark, easy = easy)
    }

    private fun captureS14(dark: Boolean, easy: Boolean) {
        ensureDemoSignedIn()
        configureEnv(dark = dark, easy = easy)
        val askLabel = compose.activity.getString(R.string.showcase_s13_ask_ai)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(askLabel).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(askLabel).onFirst().performClick()
        compose.waitForIdle()

        val openPrivacyLabel = compose.activity.getString(R.string.g5_s14_open_privacy)
        val quickPromptsDesc = compose.activity.getString(R.string.g5_s14_quick_prompts)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(openPrivacyLabel).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithContentDescription(quickPromptsDesc).fetchSemanticsNodes().isNotEmpty()
        }

        if (compose.onAllNodesWithText(openPrivacyLabel).fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText(openPrivacyLabel).performClick()
            enableAiConsentFromS16()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithContentDescription(quickPromptsDesc).fetchSemanticsNodes().isNotEmpty()
            }
        }

        val clearDesc = compose.activity.getString(R.string.g5_s14_clear_history)
        if (compose.onAllNodesWithContentDescription(clearDesc).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodesWithContentDescription(clearDesc).onFirst().performClick()
            compose.waitForIdle()
        }

        compose.onNodeWithContentDescription(quickPromptsDesc).performClick()

        val sendDesc = compose.activity.getString(R.string.g5_s14_send)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(sendDesc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription(sendDesc).performClick()

        val confirmLabel = compose.activity.getString(R.string.g5_s14_confirm_short)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(confirmLabel).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        saveDecorBitmap(screen = "S14", dark = dark, easy = easy)
    }

    private fun enableAiConsentFromS16() {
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
        val consentOffMatcher = hasText(consentLabel) and
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off)
        val consentOnMatcher = hasText(consentLabel) and
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On)
        if (compose.onAllNodes(consentOffMatcher).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodes(consentOffMatcher).onFirst().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodes(consentOnMatcher).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.onNodeWithText(closeLabel).performClick()
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(backDesc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithContentDescription(backDesc).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun captureS24(dark: Boolean, easy: Boolean) {
        ensureDemoSignedIn()
        configureEnv(dark = dark, easy = easy)
        val s24Desc = compose.activity.getString(R.string.screen_s24_title)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithContentDescription(s24Desc).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("scroll_bottom_anchor").performScrollTo()
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription(s24Desc).onFirst().performClick()
        compose.waitForIdle()

        val startLabel = compose.activity.getString(R.string.g5_s24_start_cta)
        val stopLabel = compose.activity.getString(R.string.g5_s24_stop_cta)
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(startLabel).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText(stopLabel).fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText(startLabel).fetchSemanticsNodes().isNotEmpty()) {
            val ttl15 = compose.activity.getString(R.string.g5_s24_ttl_15)
            compose.onNodeWithText(ttl15).performClick()
            compose.onNodeWithText(startLabel).performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText(stopLabel).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
        }
        saveDecorBitmap(screen = "S24", dark = dark, easy = easy)
    }

    private fun captureSettings(dark: Boolean, easy: Boolean) {
        ensureDemoSignedIn()
        val themeMode = if (dark) AppThemeMode.DARK else AppThemeMode.LIGHT
        configureEnv(dark = dark, easy = easy, themeMode = themeMode)
        try {
            val settingsDesc = compose.activity.getString(R.string.app_settings_title)
            compose.onNodeWithContentDescription(settingsDesc).performClick()
            val displayTitle = compose.activity.getString(R.string.app_settings_section_display)
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText(displayTitle).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            saveDecorBitmap(screen = "APP-SETTINGS", dark = dark, easy = easy)
        } finally {
            compose.runOnUiThread {
                compose.activity.themeModeManager.setThemeMode(AppThemeMode.SYSTEM)
            }
        }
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

    private fun saveDecorBitmap(screen: String, dark: Boolean, easy: Boolean, suffix: String = "") {
        val theme = if (dark) "dark" else "light"
        val mode = if (easy) "easy" else "normal"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "review89").apply { mkdirs() }
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                File(directory, "vi_${screen}_${theme}_${mode}${suffix}.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
