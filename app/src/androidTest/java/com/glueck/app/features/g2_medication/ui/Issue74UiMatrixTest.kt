package com.glueck.app.features.g2_medication.ui

import android.content.Context
import android.content.res.Configuration
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.R
import com.glueck.app.core.contracts.*
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.data.*
import java.math.BigDecimal
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Layout fixtures use the actual G2 renderers. This suite makes no Firestore/OCR acceptance claim. */
@RunWith(AndroidJUnit4::class)
class Issue74UiMatrixTest {
    @get:Rule val compose = createComposeRule()
    private val target get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val localized = AtomicReference<Context>()
    private val confirmed = AtomicInteger()
    private val retried = AtomicInteger()
    private var dismissKeyboard: (() -> Unit)? = null
    private data class Scene(val screen: String, val state: String)

    @Test fun vietnameseNormal() = matrix("vi", false)
    @Test fun vietnameseEasy() = matrix("vi", true)
    @Test fun englishNormal() = matrix("en", false)
    @Test fun englishEasy() = matrix("en", true)

    private fun matrix(language: String, easy: Boolean) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("issue74UiMatrix") == "true")
        // The C04 page is its own window and follows the app language: `cmd locale set-app-locales com.glueck.app --locales en`.
        assumeTrue("Set the app language to $language", target.resources.configuration.locales[0].language == language)
        val scene = mutableStateOf(Scene("C03", "SUCCESS"))
        val results = JSONArray()
        compose.setContent {
            val host = LocalContext.current
            val baseConfig = LocalConfiguration.current
            val config = remember(baseConfig, language) { Configuration(baseConfig).apply { setLocale(Locale.forLanguageTag(language)) } }
            val context = remember(host, config) {
                ContextThemeWrapper(host, host.theme).apply { applyOverrideConfiguration(config) }
            }
            localized.set(context)
            val focus = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            dismissKeyboard = { focus.clearFocus(); keyboard?.hide() }
            CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides config) {
                GlueckTheme(darkTheme = false, easyMode = easy) {
                    Box(Modifier.fillMaxSize().systemBarsPadding()) {
                        key(scene.value) { render(scene.value) }
                    }
                }
            }
        }
        for (screen in listOf("C03", "C04", "C05", "C21")) {
            for (state in listOf("SUCCESS", "ERROR", "DENIED", "EMPTY", "LOADING")) {
                val name = "$language-${if (easy) "easy" else "normal"}-$screen-${state.lowercase()}"
                try {
                    compose.runOnIdle { scene.value = Scene(screen, state) }
                    compose.waitForIdle()
                    assertVisibleTextDoesNotOverflow(name)
                    capture(name + "-top")
                    if (state == "SUCCESS") {
                        val previous = confirmed.get()
                        when (screen) {
                            "C03" -> click(R.string.g2_confirm_manual_line)
                            // The footer of the dose page is pinned, so there is nothing to scroll.
                            "C04" -> compose.onNodeWithText(text(R.string.g2_confirm_intake)).assertIsDisplayed().performClick()
                            "C05" -> {
                                type(R.string.g2_enter_batch_code, "UI-LOT")
                                type(R.string.g2_enter_stock_amount, if (language == "vi") "2,5" else "2.5")
                                type(R.string.g2_enter_stock_unit, "unit")
                                chooseDate(R.string.g2_choose_expiry)
                                click(R.string.g2_post_purchase)
                            }
                            "C21" -> {
                                type(R.string.g2_vax_name, "Synthetic layout record")
                                chooseDate(R.string.g2_vax_performed_date)
                                click(R.string.g2_vax_confirm_save)
                            }
                        }
                        assertEquals(name + " confirmation callback", previous + 1, confirmed.get())
                        if (screen == "C04") {
                            compose.onNodeWithText(text(R.string.g2_cancel_schedule_short)).assertIsDisplayed()
                        }
                        if (screen == "C21") {
                            compose.onNodeWithText("Synthetic recorded vaccination").performScrollTo().assertIsDisplayed()
                            assertVisibleTextDoesNotOverflow(name + " stored record")
                            capture(name + "-record")
                            compose.onNodeWithText("Synthetic vaccination appointment").performScrollTo().assertIsDisplayed()
                        }
                        assertVisibleTextDoesNotOverflow(name + " after scroll")
                        capture(name + "-confirm")
                    } else if (state == "ERROR" || state == "DENIED") {
                        val message = if (state == "DENIED") R.string.g2_access_denied else R.string.state_error_generic
                        compose.onNodeWithText(text(message)).assertIsDisplayed()
                        val previous = retried.get()
                        click(R.string.action_retry)
                        assertEquals(previous + 1, retried.get())
                        compose.onAllNodes(hasText("Synthetic", substring = true)).assertCountEquals(0)
                    }
                    results.put(JSONObject().put("screen", screen).put("language", language).put("easy", easy)
                        .put("state", state).put("result", "PASS").put("mode", "Android presentation fixture"))
                } catch (error: Throwable) {
                    runCatching { capture(name + "-failure") }
                    results.put(JSONObject().put("screen", screen).put("language", language).put("easy", easy)
                        .put("state", state).put("result", "FAIL").put("failureType", error.javaClass.simpleName))
                    throw error
                } finally {
                    output().resolve("$language-${if (easy) "easy" else "normal"}.json").writeText(results.toString())
                }
            }
        }
        assertEquals(20, results.length())
    }

    @Composable private fun render(scene: Scene) {
        val title = when (scene.screen) {
            "C03" -> R.string.screen_s03_title
            "C04" -> R.string.screen_s04_title
            "C05" -> R.string.screen_s05_title
            else -> R.string.screen_s21_title
        }
        val state: UiState<Unit> = when (scene.state) {
            "LOADING" -> UiState.Loading
            "EMPTY" -> UiState.Empty
            "ERROR" -> UiState.Error(R.string.state_error_generic)
            "DENIED" -> UiState.Error(R.string.g2_access_denied)
            else -> UiState.Success(Unit)
        }
        val empty = when (scene.screen) {
            "C04" -> R.string.g2_empty_intakes
            "C05" -> R.string.g2_empty_stock
            "C21" -> R.string.g2_empty_vax
            else -> R.string.g2_unavailable
        }
        G2Page(title, {}) {
            G2Content(state, empty, { retried.incrementAndGet() }) {
                val now = System.currentTimeMillis()
                val product = MedicationProduct("Synthetic medication for wrapping and scrolling", null, null, null)
                when (scene.screen) {
                    "C03" -> MedicationImportContent(ImportForm(
                        name = product.displayName, catalog = UiState.Success(Unit), lookup = UiState.Empty,
                        ocr = UiState.Success(Unit), lines = listOf(C03Line(1, "1. " + product.displayName)),
                        activeLine = 1, demo = false,
                    ), ImportActions(save = { confirmed.incrementAndGet() }))
                    "C04" -> {
                        val occurrence = MedicationOccurrence("ui-occurrence", "ui-schedule", 1L, "ui-medication",
                            product, null, now - 60_000L, now - 60_000L, SCHEDULE_ZONE,
                            MedicationOccurrenceStatus.SCHEDULED,
                            MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "ui-source", now))
                        val row = DayIntake(occurrence)
                        IntakePage(row, DaySchedule(listOf(row), mayConfirm = true, maySchedule = true, demo = false), G2ActionState(), null,
                            IntakeCallbacks({ confirmed.incrementAndGet() }, {}, { _, _ -> }, { _, _, _ -> })) {}
                    }
                    "C05" -> {
                        HouseholdInventoryContent(listOf(StockLot("UI-LOT", "ui-stock", product,
                            BigDecimal("12.5"), "unit", now + 86_400_000L, "UI-BATCH")))
                        PurchaseDraftForm(PurchaseDraft("ui-purchase", product), G2ActionState()) { _, amount, unit, batch, expiry ->
                            assertEquals(BigDecimal("2.5"), parseG2Quantity(amount))
                            assertEquals("unit", unit)
                            assertEquals("UI-LOT", batch)
                            assertTrue(expiry > now)
                            confirmed.incrementAndGet()
                        }
                    }
                    "C21" -> SavedVaccinations(VaccinationScreenData(VaccinationLog(emptyList(), emptyList()),
                        saved = listOf(
                            SavedVaccination(VaccinationDraft("ui-record", "Synthetic recorded vaccination", now - 86_400_000L,
                                "UI-LOT", false), null, 1L, null),
                            SavedVaccination(VaccinationDraft("ui-plan", "Synthetic vaccination appointment", now + 86_400_000L,
                                null, true), null, 2L, now + 60_000L),
                        ), demo = false), G2ActionState(), null,
                        { _, _ -> confirmed.incrementAndGet() }, { _, _ -> }, { _, _ -> }, { _, _, _, _ -> })
                }
            }
        }
    }

    private fun text(id: Int) = localized.get().getString(id)
    private fun click(id: Int) {
        compose.onAllNodesWithText(text(id)).onFirst().performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        compose.waitForIdle()
    }
    private fun type(id: Int, value: String) {
        compose.onAllNodesWithText(text(id)).onFirst().performScrollTo().performTextInput(value)
        compose.runOnIdle { dismissKeyboard?.invoke() }
    }
    private fun chooseDate(id: Int) {
        click(id)
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val previousFlags = ui.serviceInfo.flags
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
        try {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val button = ui.rootInActiveWindow?.let { walk(it).firstOrNull { node -> node.viewIdResourceName == "android:id/button1" } }
            if (button != null) {
                check(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                compose.waitForIdle()
                return
            }
            Thread.sleep(100L)
        }
        error("No synthetic fixture date dialog confirmation")
        } finally {
            ui.serviceInfo = ui.serviceInfo.apply { flags = previousFlags }
        }
    }
    private fun walk(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(root)
        for (i in 0 until root.childCount) root.getChild(i)?.let { yieldAll(walk(it)) }
    }
    private fun assertVisibleTextDoesNotOverflow(label: String) {
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true).fetchSemanticsNodes()
        for (node in nodes) {
            if (node.boundsInRoot.width <= 0 || node.boundsInRoot.height <= 0) continue
            val layouts = mutableListOf<TextLayoutResult>()
            compose.runOnIdle { node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) }
            // Editable single-line fields scroll horizontally; shared buttons deliberately ellipsize.
            // Check wrapping text for clipping rather than rejecting these explicit component policies.
            val editable = node.config.getOrNull(SemanticsProperties.EditableText) != null
            layouts.forEach {
                val ellipsized = (0 until it.lineCount).any(it::isLineEllipsized)
                // Paragraph width may retain the wider incoming constraint even when short text
                // measures smaller, and centered text is then offset inside it. Compare the line's own
                // width, with one pixel for rounding.
                val clippedWidth = (0 until it.lineCount).any { line ->
                    it.getLineRight(line) - it.getLineLeft(line) > it.size.width + 1f
                }
                assertFalse("$label text overflow: ${it.layoutInput.text}; width=${it.size.width}, paragraph=${it.multiParagraph.width}",
                    clippedWidth && !editable && !ellipsized)
            }
        }
    }
    private fun output() = target.cacheDir.resolve("issue74-ui-matrix").apply { mkdirs() }
    private fun capture(name: String) {
        val page = compose.onAllNodes(isDialog())
        val bitmap = (if (page.fetchSemanticsNodes().isEmpty()) compose.onRoot() else page.onFirst()).captureToImage().asAndroidBitmap()
        output().resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
