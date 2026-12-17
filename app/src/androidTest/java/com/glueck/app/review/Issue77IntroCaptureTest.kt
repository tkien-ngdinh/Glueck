package com.glueck.app.review

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import java.io.File
import org.junit.Rule
import org.junit.Test

/** Captures each first-run intro page in light and dark mode on the review device. */
class Issue77IntroCaptureTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test fun captureLight() = capture(dark = false)
    @Test fun captureDark() = capture(dark = true)

    private fun capture(dark: Boolean) {
        val nightMode = if (dark) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "review89").apply { mkdirs() }
        val suffix = if (dark) "dark" else "light"

        compose.runOnUiThread {
            compose.activity.intent.removeExtra("issue77_capture_intro")
            compose.activity.intent.putExtra("issue77_capture_splash", true)
            if (compose.activity.delegate.localNightMode != nightMode) {
                compose.activity.delegate.localNightMode = nightMode
            }
        }
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.runOnUiThread {
            compose.activity.intent.removeExtra("issue77_capture_intro")
            compose.activity.intent.putExtra("issue77_capture_splash", true)
            if (compose.activity.delegate.localNightMode != nightMode) {
                compose.activity.delegate.localNightMode = nightMode
            }
        }
        compose.waitForIdle()
        val splashDesc = compose.activity.getString(R.string.launch_splash_description)
        compose.waitUntil(15_000L) {
            compose.onAllNodes(hasContentDescription(splashDesc)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        captureRoot(directory, "APP-SPLASH_$suffix.png")

        compose.runOnUiThread {
            compose.activity.intent.removeExtra("issue77_capture_splash")
            compose.activity.intent.putExtra("issue77_capture_intro", true)
        }
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.runOnUiThread {
            compose.activity.intent.removeExtra("issue77_capture_splash")
            compose.activity.intent.putExtra("issue77_capture_intro", true)
            if (compose.activity.delegate.localNightMode != nightMode) {
                compose.activity.delegate.localNightMode = nightMode
            }
        }
        compose.waitForIdle()
        val pages = listOf(
            R.string.launch_intro_1_title,
            R.string.launch_intro_2_title,
            R.string.launch_intro_3_title,
        )
        pages.forEachIndexed { index, titleRes ->
            val title = compose.activity.getString(titleRes)
            compose.waitUntil(15_000L) {
                compose.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            captureRoot(directory, "APP-INTRO-${"%02d".format(index + 1)}_$suffix.png")
            if (index < pages.lastIndex) {
                compose.onNode(hasText(compose.activity.getString(R.string.launch_continue))).performClick()
            }
        }
    }

    private fun captureRoot(directory: File, filename: String) = compose.runOnIdle {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bitmap))
            File(directory, filename).outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }
}
