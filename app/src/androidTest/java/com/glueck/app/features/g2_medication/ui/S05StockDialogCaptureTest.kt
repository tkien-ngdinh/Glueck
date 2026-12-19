package com.glueck.app.features.g2_medication.ui

import android.graphics.Bitmap
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.GlueckShell
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.navigation.navigateToScreen
import com.glueck.app.core.navigation.navigateToTopLevelRoute
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * C05 pages (#108) on the real S05 route with the frame review fixture. Writes PNG files to files/review89.
 * The plain names have no keyboard, as the Figma frames; the `-IME` names show the same page while typing.
 */
class S05StockDialogCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val dependencies get() =
        EntryPointAccessors.fromApplication(compose.activity.applicationContext, G2CaptureDependencies::class.java)

    @After fun restoreFixture() = dependencies.medications().resetForVisualReview(REVIEW_TIME, 1)

    @Test fun lightNormal() = capture(dark = false, easy = false)
    @Test fun darkNormal() = capture(dark = true, easy = false)
    @Test fun lightEasy() = capture(dark = false, easy = true)
    @Test fun darkEasy() = capture(dark = true, easy = true)

    private fun capture(dark: Boolean, easy: Boolean) {
        dependencies.medications().resetForFrameReview(REVIEW_TIME)
        runBlocking { dependencies.auth().signOut().getOrThrow() }
        lateinit var nav: NavHostController
        compose.activityRule.scenario.onActivity {
            it.setContent {
                nav = rememberNavController()
                CompositionLocalProvider(LocalG2ReviewTime provides REVIEW_TIME) {
                    GlueckTheme(darkTheme = dark, easyMode = easy) {
                        GlueckShell(AppLanguagePreference.VIETNAMESE, onSelectLanguage = {}, navController = nav, easyMode = easy)
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { nav.navigateToTopLevelRoute(AppRoute.ProfilesComms) }
        compose.onNode(hasContentDescription(text(R.string.g1_home_signed_out))).performClick()
        tap(R.string.g1_account_owner)
        compose.waitForIdle()
        // The FAKE C02 seed of G4 gives the demo owner READ only, so the capture adds household WRITE.
        runBlocking {
            val uid = dependencies.auth().currentSession.value.uid
            dependencies.fakeAccess().upsertGrant(ProfileGrant(
                grantId = "c05-capture-write", profileId = HOUSEHOLD, ownerAccountId = uid, granteeAccountId = uid,
                role = CareRole.OWNER, purpose = "Capture C05 pages",
                scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ, CareAction.WRITE)),
                callPolicy = null, status = GrantStatus.ACTIVE, effectiveFromEpochMillis = 0L, expiresAtEpochMillis = null,
                revision = 1L, updatedAtEpochMillis = 0L,
            ))
        }
        val screen = GlueckScreen.byScreenId(ScreenId.S05)
        compose.runOnIdle { nav.navigateToScreen(screen, HOUSEHOLD) }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(screen.routePattern, nav.currentDestination?.route) }

        val suffix = "${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}"
        compose.onNode(hasText(text(R.string.g2_s05_action_out)) and hasClickAction()).assertExists()
        save("S05", suffix)

        openFromHero(R.string.g2_s05_action_out)
        type(R.string.g2_stock_issue_amount, "999")
        save("S05-ISSUE-EXCEEDS-IME", suffix)
        // assertIsDisplayed accepts a partly clipped node, so compare the visible height with the full one.
        val error = compose.onNode(hasText(text(R.string.g2_stock_exceeds))).assertIsDisplayed()
        val visible = error.getBoundsInRoot()
        val full = error.getUnclippedBoundsInRoot()
        assertEquals((full.bottom - full.top).value, (visible.bottom - visible.top).value, 0.5f)
        type(R.string.g2_stock_issue_amount, "2")
        savePage("S05-ISSUE", suffix)
        tapConfirm(text(R.string.g2_stock_issue_confirm, "2", "hộp"))

        openFromHero(R.string.g2_s05_action_adjust)
        type(R.string.g2_stock_threshold, "2")
        type(R.string.g2_stock_location, "Kệ A2")
        savePage("S05-TRANSFER", suffix)
        tapConfirm(text(R.string.g2_stock_transfer_confirm))

        openFromHero(R.string.g2_s05_action_count)
        type(R.string.g2_stock_counted, "5")
        type(R.string.g2_stock_reason, "Đếm lại cuối tuần")
        savePage("S05-STOCKTAKE", suffix)
        tapConfirm(text(R.string.g2_stock_count_confirm))

        val firstLot = hasText("Mục thuốc A", substring = true) and hasClickAction()
        waitFor(firstLot)
        // The floating bottom bar can cover the row, so the click does not go through the touch position.
        compose.onNode(firstLot).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        save("S05-LOT", suffix)
        // The hero keeps its own "Lịch sử" under the page; the page is the last window.
        compose.onAllNodes(hasText(text(R.string.g2_s05_action_history)) and hasClickAction()).onLast().performClick()
        waitFor(hasText(text(R.string.g2_stock_move_reason, "Đếm lại cuối tuần")))
        save("S05-HISTORY", suffix)
    }

    /** The page while typing, then without the keyboard. The confirm button must be visible in both. */
    private fun savePage(name: String, suffix: String) {
        save("$name-IME", suffix)
        compose.runOnUiThread {
            WindowInspector.getGlobalWindowViews().forEach {
                it.windowInsetsController?.hide(WindowInsets.Type.ime())
                it.clearFocus()
            }
        }
        save(name, suffix)
    }

    private fun tapConfirm(label: String) {
        compose.onNode(hasText(label) and hasClickAction()).assertIsDisplayed().performClick()
        compose.waitForIdle()
    }

    private fun openFromHero(label: Int) {
        val action = hasText(text(label)) and hasClickAction()
        waitFor(action)
        compose.onNode(action).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun tap(label: Int) {
        val button = hasText(text(label)) and hasClickAction()
        waitFor(button)
        compose.onNode(button).performClick()
        compose.waitForIdle()
    }

    private fun type(label: Int, value: String) {
        compose.onNode(hasContentDescription(text(label)) and hasSetTextAction()).performScrollTo().performTextReplacement(value)
        compose.waitForIdle()
    }

    private fun waitFor(matcher: androidx.compose.ui.test.SemanticsMatcher) =
        compose.waitUntil(15_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun text(id: Int, vararg args: Any) = compose.activity.getString(id, *args)

    /** Each page has its own window, so the whole display is captured. */
    private fun save(name: String, suffix: String) {
        compose.waitForIdle()
        val folder = File(compose.activity.filesDir, "review89").apply { mkdirs() }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        // The window fade and the keyboard animate outside Compose.
        automation.waitForIdle(1_500, 20_000)
        // The footer follows the keyboard state, which changes while it animates.
        compose.waitForIdle()
        automation.waitForIdle(300, 5_000)
        val bitmap = checkNotNull(automation.takeScreenshot())
        File(folder, "vi_${name}_$suffix.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val REVIEW_TIME = 1797423480000L
        const val HOUSEHOLD = "household-demo-001"
    }
}
