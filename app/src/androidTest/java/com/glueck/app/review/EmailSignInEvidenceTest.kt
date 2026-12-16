package com.glueck.app.review

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/**
 * Issue #73: email sign-in against the Auth Emulator ends on the home tab. Runs only when an account
 * is passed in (`-e email … -e password …`) to a build with `USE_FIREBASE_EMULATOR=true`.
 */
class EmailSignInEvidenceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun emailSignInLandsOnHome() {
        val args = InstrumentationRegistry.getArguments()
        val email = args.getString("email")
        val password = args.getString("password")
        assumeTrue(email != null && password != null)

        tab(R.string.nav_g1_profiles).performClick()
        compose.waitForIdle()
        field(R.string.g1a_email).performTextInput(email!!)
        field(R.string.g1a_password).performTextInput(password!!)
        shot("login-filled")
        // The first "Log in" is the segmented tab, the last one the submit button.
        val login = compose.onAllNodes(hasText(string(R.string.g1a_login)) and hasClickAction())
        login[login.fetchSemanticsNodes().lastIndex].performScrollTo().performClick()

        compose.waitUntil(15_000) {
            compose.onAllNodes(hasContentDescription(string(R.string.nav_g5_home)) and isSelected())
                .fetchSemanticsNodes().isNotEmpty()
        }
        shot("home-after-login")
    }

    private fun string(id: Int) = compose.activity.getString(id)

    private fun tab(label: Int) = compose.onNode(hasContentDescription(string(label)) and hasClickAction())

    private fun field(label: Int) = compose.onNode(hasContentDescription(string(label)))

    private fun shot(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.filesDir, "review89").apply { mkdirs() }
        val bitmap = compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        File(directory, "vi_APP-LOGIN_$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
