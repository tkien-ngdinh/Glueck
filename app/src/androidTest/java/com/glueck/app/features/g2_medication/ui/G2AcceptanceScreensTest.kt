package com.glueck.app.features.g2_medication.ui

import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasContentDescription
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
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
import org.junit.Before
import org.junit.Assume.assumeTrue
import java.io.File

class G2AcceptanceScreensTest {
    @Before
    fun requireAcceptanceOptIn() {
        assumeTrue("Use -e screenAcceptance true with the language, dark and easy arguments",
            InstrumentationRegistry.getArguments().getString("screenAcceptance") == "true")
    }

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun fiveScreensWithConfiguredLanguageThemeAndEasyMode() {
        val args = InstrumentationRegistry.getArguments()
        val language = args.getString("language", "en")
        val dark = args.getString("dark", "false").toBoolean()
        val easy = args.getString("easy", "false").toBoolean()
        val context = compose.activity
        assertEquals(language, context.resources.configuration.locales[0].language)
        lateinit var nav: NavHostController
        compose.activityRule.scenario.onActivity {
            it.setContent {
                nav = rememberNavController()
                GlueckTheme(darkTheme = dark, easyMode = easy) {
                    GlueckShell(
                        languagePreference = if (language == "vi") AppLanguagePreference.VIETNAMESE else AppLanguagePreference.ENGLISH,
                        onSelectLanguage = {}, navController = nav, easyMode = easy,
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { nav.navigateToTopLevelRoute(AppRoute.ProfilesComms) }
        compose.onNode(hasContentDescription(context.getString(R.string.g1_home_signed_out))).performClick()
        compose.onNode(hasText(context.getString(R.string.g1_account_owner)) and hasClickAction())
            .performScrollTo()
            .performClick()
        val screenshots = File(context.filesDir, "acceptance-screens").apply { mkdirs() }
        for (screenId in listOf(ScreenId.S03, ScreenId.S04, ScreenId.S05, ScreenId.S17, ScreenId.S21)) {
            val screen = GlueckScreen.byScreenId(screenId)
            val argument = when (screenId) {
                ScreenId.S05 -> "household-demo-001"
                ScreenId.S17 -> "cs-01"
                else -> "profile-self-001"
            }
            compose.runOnIdle { nav.navigateToScreen(screen, argument) }
            compose.waitForIdle()
            compose.onNode(hasText(context.getString(if (screenId == ScreenId.S04) R.string.showcase_s04_title else screen.titleRes))).assertIsDisplayed()
            compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
                File(screenshots, "$screenId-$language-dark$dark-easy$easy.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }
}
