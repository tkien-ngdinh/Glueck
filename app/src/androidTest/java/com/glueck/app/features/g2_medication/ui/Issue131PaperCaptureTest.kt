package com.glueck.app.features.g2_medication.ui

import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g2_medication.data.AppliedLine
import com.glueck.app.features.g2_medication.data.AppliedTransition
import com.glueck.app.features.g2_medication.data.CertificatePreview
import com.glueck.app.features.g2_medication.data.ChangeKind
import com.glueck.app.features.g2_medication.data.DavCatalogDrug
import com.glueck.app.features.g2_medication.data.EvidenceSource
import com.glueck.app.features.g2_medication.data.G2_TABLET_UNIT
import com.glueck.app.features.g2_medication.data.ImportKind
import com.glueck.app.features.g2_medication.data.LineDraft
import com.glueck.app.features.g2_medication.data.MedicationImport
import com.glueck.app.features.g2_medication.data.OpenPaper
import com.glueck.app.features.g2_medication.data.SavedPrescription
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.TransitionReview
import com.glueck.app.features.g2_medication.data.demoVaccinations
import java.io.File
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** #131, Figma 3293:1210: the production pages of S03, S05, S17 and the paper dialog with fixed data. PNG files go to files/review89. */
class Issue131PaperCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun lightNormal() = capture(dark = false, easy = false)
    @Test fun darkNormal() = capture(dark = true, easy = false)
    @Test fun lightEasy() = capture(dark = false, easy = true)
    @Test fun darkEasy() = capture(dark = true, easy = true)

    private var screen by mutableStateOf("S05")
    private var paper by mutableStateOf<OpenPaper?>(null)
    private val opened = mutableListOf<EvidenceSource>()
    private val pages = mutableListOf<Int>()

    private fun capture(dark: Boolean, easy: Boolean) {
        compose.activityRule.scenario.onActivity {
            it.setContent {
                CompositionLocalProvider(LocalG2ReviewTime provides NOW) {
                    GlueckTheme(darkTheme = dark, easyMode = easy) {
                        Screen(PaperActions(paper, { source -> opened += source }, { paper = null }))
                        PaperDialog(paper, { index -> pages += index }) { paper = null }
                    }
                }
            }
        }
        val suffix = "${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}"
        val touch = if (easy) 56.dp else 48.dp

        pill(R.string.g2_paper_receipt).assertTouchHeightIsEqualTo(touch)
        save("S05-LOT-PAPER", suffix)
        pill(R.string.g2_paper_receipt).performClick()
        assertEquals(receipt, opened.single())
        compose.runOnIdle { paper = OpenPaper(receipt, loading = false, error = ContractError.Network()) }
        compose.onNode(hasText(text(R.string.state_error_generic))).performScrollTo().assertIsDisplayed()
        save("S05-LOT-PAPER-ERROR", suffix)
        compose.runOnIdle { paper = OpenPaper(receipt, page(BILL, 0, 1), loading = false) }
        compose.onAllNodes(hasContentDescription(text(R.string.g2_next_page))).assertCountEquals(0)
        save("PAPER-IMAGE", suffix)
        compose.onNode(hasText(text(R.string.action_close)) and hasClickAction()).performClick()
        compose.onNode(hasText(text(R.string.action_close)) and hasClickAction()).assertDoesNotExist()

        compose.runOnIdle { screen = "S17" }
        compose.onNode(hasText(text(R.string.g2_s17_view)) and hasClickAction()).performClick()
        compose.onNode(hasContentDescription("${text(R.string.g2_paper_open)}, Mục thuốc B 200 mg")).performScrollTo().performClick()
        assertEquals("rx-b", opened.last().source.sourceId)
        save("S17-SOURCES-PAPER", suffix)

        compose.runOnIdle { screen = "S03" }
        pill(R.string.g2_paper_prescription).performScrollTo()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10_000f) }
        pill(R.string.g2_paper_prescription).assertIsDisplayed()
        save("S03-SAVED", suffix)

        compose.runOnIdle { screen = "S21"; paper = OpenPaper(certificate, page(CERTIFICATE, 0, 2), loading = false) }
        button(R.string.g2_previous_page).assertIsNotEnabled()
        save("PAPER-PDF", suffix)
        button(R.string.g2_next_page).assertHeightIsAtLeast(touch).performClick()
        assertEquals(listOf(1), pages)
        compose.runOnIdle { paper = paper?.copy(loading = true) }
        button(R.string.g2_next_page).assertIsNotEnabled()
        compose.runOnIdle { paper = paper?.copy(loading = false, error = ContractError.Network()) }
        compose.onNode(hasText(text(R.string.state_error_generic))).performScrollTo().assertIsDisplayed()
        button(R.string.g2_next_page).assertIsEnabled()
        save("PAPER-PDF-ERROR", suffix)
        compose.runOnIdle { paper = OpenPaper(certificate, page(CERTIFICATE, 1, 2), loading = false) }
        compose.onNode(hasText(text(R.string.g2_paper_page, 2, 2))).assertExists()
        button(R.string.g2_previous_page).assertIsEnabled()
        button(R.string.g2_next_page).assertIsNotEnabled()
    }

    @Composable
    private fun Screen(actions: PaperActions) {
        when (screen) {
            "S05" -> StockLotPage(
                StockLot("lot-bill", "item", product("Mục thuốc A", null), BigDecimal(8), G2_TABLET_UNIT, NOW + 239 * DAY, "A042",
                    location = "Kệ A2", minQuantity = BigDecimal(2)),
                R.string.g2_s05_valid_badge, FrameTone.TEAL, NumberFormat.getNumberInstance(Locale.forLanguageTag("vi")), "4 ngày",
                StockCallbacks(true, true, false, { _, _ -> }, { _, _, _ -> }, { _, _, _, _ -> }, {}), {}, receipt, actions,
            ) {}
            "S17" -> TransitionReviewPage(
                applied, mayWrite = true, action = G2ActionState(), waiting = false,
                callbacks = TransitionCallbacks({ LineDraft(it.suggested) }, { _, _ -> }, {}, {}, {}), onBack = {}, paper = actions,
            )
            "S21" -> S04Page(demo = true, title = R.string.screen_s21_title, searching = false, onToggleSearch = {}, query = "",
                onQueryChange = {}, remindersDegraded = true, onBell = {}) {
                VaccinationFigmaContent(VaccinationScreenData(demoVaccinations(NOW)), G2ActionState(), 0, {}, "", { _, _ -> }, {}, { _, _ -> })
            }
            "S03" -> FigmaPage {
                MedicationImportContent(
                    ImportForm(
                        catalog = UiState.Success(Unit), selected = drug,
                        saved = MedicationImport("rx-a", "profile", ImportKind.PRESCRIPTION, product("Mục thuốc A", "5 mg"), ref, null, false),
                    ),
                    ImportActions(), paper = actions, onBack = {},
                )
            }
        }
    }

    private val drug = DavCatalogDrug(1L, "Mục thuốc A", "muc thuoc a", "SAMPLE-1", null, "5 mg", "Viên nén", null, "https://example.invalid", "2026-12-16T00:00:00Z", null)
    private val ref = DocumentRevisionRef("document", 1L)
    private val receipt = EvidenceSource("household", CareScope.HOUSEHOLD_INVENTORY, DocumentType.PURCHASE_RECEIPT,
        SourceRef(SourceType.STOCK_RECEIPT, "bill"), ref)
    private val certificate = EvidenceSource("profile", CareScope.VACCINATION, DocumentType.VACCINATION_CERTIFICATE,
        SourceRef(SourceType.VACCINATION, "dose"), ref)

    private fun product(name: String, strength: String?) = MedicationProduct(name, strength, "Viên nén", null)

    private val sources = listOf(
        SavedPrescription("rx-a", product("Mục thuốc A", "5 mg"), NOW, ref),
        SavedPrescription("rx-b", product("Mục thuốc B", "200 mg"), NOW, ref),
    )

    private val applied = TransitionReview("cs", "profile", sources, emptyList(), "Bình An", AppliedTransition(
        "cs", "digest", sources.map(SavedPrescription::id), NOW, NOW, "owner", listOf(
            AppliedLine(ChangeKind.KEEP, sources[0].product, NOW + HOUR, sources[0].product, null, null, emptyList(), emptyList()),
            AppliedLine(ChangeKind.CHANGE, product("Mục thuốc B", "100 mg"), NOW + 4 * HOUR, sources[1].product, NOW + 4 * HOUR,
                "1 viên sau ăn", listOf("b1"), listOf("n1")),
            AppliedLine(ChangeKind.STOP, product("Mục thuốc C", "500 mg"), NOW + 10 * HOUR, null, null, null, listOf("c1"), emptyList()),
        ),
    ))

    /** 272x352 dp as in the frame, at three pixels per dp. */
    private fun page(lines: List<Line>, index: Int, count: Int): CertificatePreview {
        val bitmap = Bitmap.createBitmap(816, 1056, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).run {
            drawColor(Color.WHITE)
            lines.forEach { line ->
                drawText(line.text, line.x * 3f, line.y * 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = line.size * 3f
                    color = Color.parseColor(line.color)
                    typeface = compose.activity.resources.getFont(if (line.size > 10) R.font.google_sans_flex_semibold else R.font.google_sans_flex_regular)
                })
            }
        }
        return CertificatePreview(bitmap, index, count)
    }

    private fun pill(title: Int) = compose.onNode(hasContentDescription("${text(R.string.g2_paper_open)}, ${text(title)}"))

    private fun button(description: Int) = compose.onNode(hasContentDescription(text(description)) and hasClickAction())

    private fun text(id: Int, vararg args: Any) = compose.activity.getString(id, *args)

    /** Pages and dialogs have their own window, so the whole display is captured. */
    private fun save(name: String, suffix: String) {
        compose.waitForIdle()
        SystemClock.sleep(300)
        val folder = File(compose.activity.filesDir, "review89").apply { mkdirs() }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        // System UI never goes quiet on a small emulator, so wait for two equal shots below the status bar instead.
        var bitmap = shot(automation)
        var tries = 0
        do {
            val last = bitmap
            SystemClock.sleep(150)
            bitmap = shot(automation)
        } while (!body(bitmap).sameAs(body(last)) && ++tries < 10)
        File(folder, "${compose.activity.resources.configuration.locales[0].language}_${name}_$suffix.png").outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shot(automation: UiAutomation): Bitmap = checkNotNull(automation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)

    private fun body(bitmap: Bitmap) = Bitmap.createBitmap(bitmap, 0, STATUS_BAR, bitmap.width, bitmap.height - STATUS_BAR)

    private class Line(val text: String, val x: Int, val y: Int, val size: Int, val color: String = "#475467")

    private companion object {
        const val STATUS_BAR = 140
        val BILL = listOf(
            Line("HÓA ĐƠN MUA THUỐC", 20, 38, 13, "#0f2944"),
            Line("Dữ liệu mẫu", 20, 58, 10, "#5b6b7b"),
            Line("Mục thuốc A", 20, 92, 11, "#22272e"),
            Line("10 viên", 200, 92, 11, "#22272e"),
            Line("Lô A042", 20, 114, 10, "#5b6b7b"),
            Line("Hạn dùng 12/08/2027", 20, 134, 10, "#5b6b7b"),
            Line("Ngày mua 16/12/2026", 20, 170, 10, "#5b6b7b"),
        )
        val CERTIFICATE = listOf(
            Line("CHỨNG NHẬN TIÊM", 20, 38, 13, "#0f2944"),
            Line("Dữ liệu mẫu", 20, 58, 10, "#5b6b7b"),
            Line("Mũi đã ghi 01", 20, 92, 11, "#22272e"),
            Line("Ngày tiêm 10/12/2026", 20, 114, 10, "#5b6b7b"),
        )
        const val NOW = 1797423480000L
        const val HOUR = 3_600_000L
        const val DAY = 86_400_000L
    }
}
