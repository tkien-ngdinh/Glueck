package com.glueck.app.review

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.appcompat.app.AppCompatDelegate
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
        compose.runOnUiThread {
            compose.activity.intent.putExtra("issue77_capture_intro", true)
            compose.activity.delegate.localNightMode = if (dark) {
                AppCompatDelegate.MODE_NIGHT_YES
            } else {
                AppCompatDelegate.MODE_NIGHT_NO
            }
        }
        compose.activityRule.scenario.recreate()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "review89").apply { mkdirs() }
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
            captureRoot(directory, "APP-INTRO-${"%02d".format(index + 1)}_${if (dark) "dark" else "light"}.png")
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
