package com.glueck.app.core.navigation

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.activity.compose.setContent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glueck.app.GlueckShell
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.designsystem.GlueckTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppNavigationTest {

    @get:Rule
    // G1 screens use Hilt ViewModels, so the content needs the Hilt activity.
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun setContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.activityRule.scenario.onActivity { it.setContent { content() } }
    }

    @Test
    fun bottomBar_switchesAcrossAllFivePackageTabs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        lateinit var navController: NavHostController

        setContent {
            val controller = rememberNavController()
            navController = controller
            GlueckTheme {
                GlueckShell(
                    languagePreference = AppLanguagePreference.VIETNAMESE,
                    onSelectLanguage = {},
                    navController = controller,
                )
            }
        }

        AppRoute.topLevelRoutes.forEach { tab ->
            val label = context.getString(tab.labelRes)
            val tabNode = composeRule.onNode(hasText(label) and hasClickAction())
            tabNode.assertIsDisplayed()
            tabNode.performClick()
            composeRule.waitForIdle()
            if (tab == AppRoute.ProfilesComms) signInIfLoginShown(context)
            tabNode.assertIsSelected()
            composeRule.runOnIdle {
                assertEquals(tab.route, navController.currentDestination?.route)
            }
        }
    }

    @Test
    fun navHost_navigatesSafelyThroughAll25ScreensAndPopsBack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        lateinit var navController: NavHostController

        setContent {
            val controller = rememberNavController()
            navController = controller
            GlueckTheme {
                GlueckShell(
                    languagePreference = AppLanguagePreference.VIETNAMESE,
                    onSelectLanguage = {},
                    navController = controller,
                )
            }
        }

        composeRule.waitForIdle()

        // Guard against invalid/blank routes before testing all 25 destinations.
        composeRule.runOnIdle {
            assertFalse(navController.navigateSafe(""))
            assertFalse(navController.navigateSafe("unknown/route/does-not-exist"))
            assertFalse(navController.popBackStackSafe())
        }

        GlueckScreen.allScreens.forEach { screen ->
            composeRule.runOnIdle {
                val navigated = navController.navigateToScreen(screen)
                assertTrue("Failed to navigate to ${screen.screenId}", navigated)
            }
            composeRule.waitForIdle()

            // The S01 frame has no screen title, so it is found by its tag.
            if (screen.screenId == ScreenId.S01) {
                composeRule.onNodeWithTag("s01_profile").assertIsDisplayed()
            } else {
                composeRule.onNodeWithText(context.getString(screen.titleRes)).assertIsDisplayed()
            }
            if (screen.packageOwner == GlueckPackage.G2) {
                val placeholderHint = context.getString(R.string.nav_placeholder_week2_hint, screen.screenId.name)
                composeRule.onNodeWithText(placeholderHint).assertDoesNotExist()
            }
            composeRule.runOnIdle {
                assertEquals(screen.routePattern, navController.currentDestination?.route)
                assertTrue(navController.popBackStackSafe())
            }
            composeRule.waitForIdle()
        }
    }

    /** APP-LOGIN has no bottom bar, so the tab test goes on with a demo role. */
    private fun signInIfLoginShown(context: Context) {
        if (composeRule.onAllNodesWithTag("account_login").fetchSemanticsNodes().isEmpty()) return
        composeRule.onNodeWithTag("account_demo_roles").performScrollTo().performClick()
        val owner = context.getString(R.string.g1_account_owner)
        composeRule.onNode(hasText(owner) and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun assetsMockFolder_parsesAllSeedJsonFilesOnAndroid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bundle = MockSeedLoader.loadFromAssets(context.assets)

        assertTrue(bundle.familyProfiles.containsKey("profiles"))
        assertTrue(bundle.medicationsSample.containsKey("davCatalogSamples"))
        assertTrue(bundle.whoMaternalChild.containsKey("maternalChild"))
        assertTrue(bundle.careShiftsSample.containsKey("careTasks"))
        assertTrue(bundle.chatChannelsSample.containsKey("channels"))
    }
}
