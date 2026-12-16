package com.glueck.app.review

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.ShowcaseS01HealthProfileSample
import com.glueck.app.core.ui.ShowcaseS04MedicationSchedule
import com.glueck.app.core.ui.ShowcaseS07HealthLogForm
import com.glueck.app.core.ui.ShowcaseS07MissingAvatarSample
import com.glueck.app.core.ui.ShowcaseS12EmergencyCard
import com.glueck.app.core.ui.ShowcaseS13FamilyHome
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Reproducible screenshot capture harness for PR #89 design review (412dp viewport, vi-VN).
 * Captures Light/Dark, Normal/EasyMode, and scrolled bottom states without debug chrome.
 */
class DesignCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun capture(screen: String, dark: Boolean, easy: Boolean) {
        lateinit var view: View
        var s07Saved = false
        compose.setContent {
            val host = LocalView.current
            SideEffect { view = host }
            GlueckTheme(darkTheme = dark, easyMode = easy) {
                when (screen) {
                    "S01" -> ShowcaseS01HealthProfileSample()
                    "S04" -> ShowcaseS04MedicationSchedule()
                    "S07" -> ShowcaseS07HealthLogForm(onSave = { s07Saved = true })
                    "S07_empty" -> ShowcaseS07MissingAvatarSample()
                    "S12" -> ShowcaseS12EmergencyCard()
                    "S13" -> ShowcaseS13FamilyHome()
                }
            }
        }
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "review89").apply {
            mkdirs()
        }
        val name = "vi_${screen}_${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}"
        fun write(suffix: String) {
            compose.waitForIdle()
            compose.runOnIdle {
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bmp))
                File(dir, "$name$suffix.png").outputStream().use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bmp.recycle()
            }
        }
        write("")
        when (screen) {
            "S13", "S04", "S01" -> {
                compose.onNodeWithTag("scroll_bottom_anchor", useUnmergedTree = true).performScrollTo()
                write("_scroll")
            }
            "S07" -> {
                compose.onNodeWithText("Lưu chỉ số", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .performClick()
                check(s07Saved) { "Expected S07 Lưu chỉ số callback to fire" }
                if (easy) {
                    compose.onNodeWithText("Thời điểm", useUnmergedTree = true).performScrollTo()
                    write("_scroll")
                }
            }
        }
    }

    private fun captureS07KeyboardAndSave(easy: Boolean) {
        lateinit var view: View
        var saved = false
        compose.setContent {
            val host = LocalView.current
            SideEffect { view = host }
            GlueckTheme(darkTheme = false, easyMode = easy) {
                ShowcaseS07HealthLogForm(onSave = { saved = true })
            }
        }
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "review89").apply {
            mkdirs()
        }
        val suffix = if (easy) "easy" else "normal"
        compose.waitForIdle()
        val systolicField = compose.onNodeWithTag("s07_systolic_input", useUnmergedTree = true)
        systolicField.performClick()
        compose.waitForIdle()
        systolicField.performTextReplacement("125 mmHg")
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.runOnIdle {
                ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
        }
        compose.onNodeWithText("125 mmHg", useUnmergedTree = true).assertIsDisplayed()
        val saveButton = compose.onNodeWithText("Lưu chỉ số", useUnmergedTree = true).assertIsDisplayed()
        val windowBmp = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()) {
            "Could not capture the system keyboard"
        }
        try {
            File(dir, "vi_S07_ime_light_$suffix.png").outputStream().use {
                check(windowBmp.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            windowBmp.recycle()
        }

        saveButton.performClick()
        check(saved) { "Expected S07 Lưu chỉ số callback to fire after IME input (easy=$easy)" }
    }

    @Test fun s07KeyboardAndSaveLight() = captureS07KeyboardAndSave(easy = false)
    @Test fun s07KeyboardAndSaveEasy() = captureS07KeyboardAndSave(easy = true)
    @Test fun s01DarkNormal() = capture("S01", dark = true, easy = false)
    @Test fun s01DarkEasy() = capture("S01", dark = true, easy = true)
    @Test fun s01LightNormal() = capture("S01", dark = false, easy = false)
    @Test fun s01LightEasy() = capture("S01", dark = false, easy = true)
    @Test fun s04DarkNormal() = capture("S04", dark = true, easy = false)
    @Test fun s04DarkEasy() = capture("S04", dark = true, easy = true)
    @Test fun s04LightNormal() = capture("S04", dark = false, easy = false)
    @Test fun s04LightEasy() = capture("S04", dark = false, easy = true)
    @Test fun s07DarkNormal() = capture("S07", dark = true, easy = false)
    @Test fun s07DarkEasy() = capture("S07", dark = true, easy = true)
    @Test fun s07LightNormal() = capture("S07", dark = false, easy = false)
    @Test fun s07LightEasy() = capture("S07", dark = false, easy = true)
    @Test fun s07MissingAvatarLight() = capture("S07_empty", dark = false, easy = false)
    @Test fun s07MissingAvatarDark() = capture("S07_empty", dark = true, easy = false)
    @Test fun s12DarkNormal() = capture("S12", dark = true, easy = false)
    @Test fun s12DarkEasy() = capture("S12", dark = true, easy = true)
    @Test fun s12LightNormal() = capture("S12", dark = false, easy = false)
    @Test fun s12LightEasy() = capture("S12", dark = false, easy = true)
    @Test fun s13DarkNormal() = capture("S13", dark = true, easy = false)
    @Test fun s13DarkEasy() = capture("S13", dark = true, easy = true)
    @Test fun s13LightNormal() = capture("S13", dark = false, easy = false)
    @Test fun s13LightEasy() = capture("S13", dark = false, easy = true)
}
