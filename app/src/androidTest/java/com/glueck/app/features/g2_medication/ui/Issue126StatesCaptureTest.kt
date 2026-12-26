package com.glueck.app.features.g2_medication.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.LocaleManagerCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.notification.ReminderAction
import com.glueck.app.core.notification.ReminderAlarm
import com.glueck.app.core.notification.ReminderNotifications
import com.glueck.app.core.notification.reminderTag
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.data.DayIntake
import com.glueck.app.features.g2_medication.data.G2_TABLET_UNIT
import com.glueck.app.features.g2_medication.data.IntakeCorrection
import com.glueck.app.features.g2_medication.data.SCHEDULE_ZONE
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.StockMovementRecord
import com.glueck.app.features.g2_medication.data.StockPosting
import com.glueck.app.features.g2_medication.data.StockReversal
import com.glueck.app.features.g2_medication.data.SupplyEstimate
import java.io.File
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #126: the states that the frames of [S04IntakeCaptureTest] leave out, on the production pages with fixed rows. */
class Issue126StatesCaptureTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private var page: Pair<String, @Composable () -> Unit> by mutableStateOf("" to {})
    private lateinit var suffix: String

    @Test fun lightNormal() = states(dark = false, easy = false)
    @Test fun darkNormal() = states(dark = true, easy = false)
    @Test fun lightEasy() = states(dark = false, easy = true)
    @Test fun darkEasy() = states(dark = true, easy = true)

    private fun states(dark: Boolean, easy: Boolean) {
        suffix = "${if (dark) "dark" else "light"}_${if (easy) "easy" else "normal"}"
        compose.activityRule.scenario.onActivity {
            it.setContent {
                CompositionLocalProvider(LocalG2ReviewTime provides NOW) {
                    GlueckTheme(darkTheme = dark, easyMode = easy) { key(page.first) { page.second() } }
                }
            }
        }
        openDose()
        recordedDose()
        stock()
    }

    private fun openDose() {
        val due = DayIntake(dose(MedicationOccurrenceStatus.SCHEDULED, PLANNED))
        show("S04-DOSE-SNOOZE") { Dose(due, opened = OpenedFromReminder(ReminderAction.SNOOZE)) }
        capture(text(R.string.g2_reminder_chosen, text(R.string.g2_reminder_action_snooze)))
        show("S04-DOSE-OPENED") { Dose(due, opened = OpenedFromReminder(null)) }
        capture(text(R.string.g2_reminder_opened))
        show("S04-DOSE-LIST") { Dose(DayIntake(dose(MedicationOccurrenceStatus.SCHEDULED, NOW + 19 * MINUTE, NOW + 19 * MINUTE))) }
        compose.onNode(hasText(text(R.string.g2_reminder_not_recorded))).assertDoesNotExist()
        capture(text(R.string.g2_status_scheduled))
        show("S04-DOSE-SNOOZED") { Dose(DayIntake(dose(MedicationOccurrenceStatus.SNOOZED, NOW + 10 * MINUTE))) }
        capture(text(R.string.g2_status_snoozed))
        show("S04-DOSE-ERROR") { Dose(due, action = G2ActionState(errorRes = R.string.state_error_generic)) }
        capture(text(R.string.state_error_generic))
        val corrected = listOf(correction(StockReversal.POSTED), correction(StockReversal.PENDING))
        show("S04-DOSE-CORRECTED") { Dose(due.copy(corrections = corrected)) }
        compose.onNode(hasText(text(R.string.g2_correction_returned))).assertExists()
        capture(text(R.string.g2_correction_waiting))
        show("S04-DOSE-COUNTED") { Dose(due.copy(corrections = listOf(correction(StockReversal.COUNTED)))) }
        capture(text(R.string.g2_correction_counted))
        show("S04-EDIT") { Dose(due) }
        tap(R.string.g2_edit_schedule)
        capture(text(R.string.g2_save_schedule_change))
        show("S04-CANCEL") { Dose(due) }
        tap(R.string.g2_cancel_schedule_short)
        capture(text(R.string.g2_cancel_schedule_prompt, due.occurrence.product.displayName))
    }

    private fun recordedDose() {
        fun recorded(posting: StockPosting) = DayIntake(dose(MedicationOccurrenceStatus.RECORDED, PLANNED), stockPosting = posting)
        show("S04-RECORDED-PENDING") { Dose(recorded(StockPosting.PENDING)) }
        capture(text(R.string.g2_lot_pending))
        show("S04-RECORDED-UNLINKED") { Dose(recorded(StockPosting.UNLINKED)) }
        capture(text(R.string.g2_stock_unlinked))
        show("S04-CORRECT-WAITING") { Dose(recorded(StockPosting.POSTED)) }
        tap(R.string.g2_correction_title)
        capture(text(R.string.g2_correction_stock_waiting))
        show("S04-CORRECT-STOCK") { Dose(recorded(StockPosting.POSTED), returnsStock = true) }
        tap(R.string.g2_correction_title)
        capture(text(R.string.g2_correction_kept_counted))
        show("S04-CORRECT-NONE") { Dose(recorded(StockPosting.UNLINKED)) }
        tap(R.string.g2_correction_title)
        capture(text(R.string.g2_correction_stock_none))
        show("S04-CORRECT-ERROR") { Dose(recorded(StockPosting.POSTED), returnsStock = true, action = G2ActionState(errorRes = R.string.state_error_generic)) }
        tap(R.string.g2_correction_title)
        compose.onNode(hasSetTextAction()).performTextReplacement("Bấm nhầm lượt của mẹ")
        compose.runOnUiThread {
            WindowInspector.getGlobalWindowViews().forEach {
                it.windowInsetsController?.hide(WindowInsets.Type.ime())
                it.clearFocus()
            }
        }
        capture(text(R.string.state_error_generic))
    }

    private fun stock() {
        val lot = StockLot("lot", "item", dose(MedicationOccurrenceStatus.SCHEDULED, NOW).product, BigDecimal(8), G2_TABLET_UNIT, NOW + 238 * DAY, "A042",
            location = "Kệ A2", minQuantity = BigDecimal(2))
        val number = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi"))
        show("S05-LOT-SCHEDULE") {
            StockLotPage(lot, R.string.g2_s05_valid_badge, FrameTone.TEAL, number,
                supplyText(UiState.Success(mapOf("lot" to SupplyEstimate.Days(4, wholeSchedule = true))), "lot"),
                StockCallbacks(true, true, false, { _, _ -> }, { _, _, _ -> }, { _, _, _, _ -> }, {}), {}) {}
        }
        capture(compose.activity.resources.getQuantityString(R.plurals.g2_stock_supply_schedule, 4, 4))
        fun movement(id: String, before: Int, after: Int, at: Long, reversal: Boolean) = StockMovementRecord(id, "lot", null, BigDecimal.ONE,
            BigDecimal(before), BigDecimal(after), G2_TABLET_UNIT, at, reversal = reversal)
        show("S05-HISTORY-REVERSED") {
            StockHistoryPage(StockHistory("lot", listOf(movement("back", 7, 8, NOW, true), movement("used", 8, 7, PLANNED, false))), listOf(lot), number, {}) {}
        }
        capture(text(R.string.g2_stock_move_intake_reversed))
    }

    @Composable
    private fun Dose(row: DayIntake, opened: OpenedFromReminder? = null, action: G2ActionState = G2ActionState(), returnsStock: Boolean = false) =
        IntakePage(row, DaySchedule(listOf(row), mayConfirm = true, maySchedule = true, demo = false,
            returnsStock = if (returnsStock) setOf(row.occurrence.occurrenceId) else emptySet()),
            action, opened, IntakeCallbacks({}, {}, { _, _ -> }, { _, _, _ -> })) {}

    private fun dose(status: MedicationOccurrenceStatus, due: Long, planned: Long = PLANNED) = MedicationOccurrence(
        "dose", "schedule", 1L, "medication", MedicationProduct("Thuốc A", null, null, null), "1 viên", planned, due, SCHEDULE_ZONE, status,
        MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "rx", planned),
    )

    private fun correction(reversal: StockReversal) = IntakeCorrection(2L, "Bấm nhầm lượt của mẹ", NOW, "owner", PLANNED, "owner", true,
        StockPosting.POSTED, "movement", reversal)

    private fun show(name: String, content: @Composable () -> Unit) {
        compose.runOnIdle { page = name to content }
        compose.waitForIdle()
    }

    private fun tap(label: Int) = compose.onNode(hasText(text(label)) and hasClickAction()).performClick()

    /** [expected] is the text that names the state. */
    private fun capture(expected: String) {
        val shown = compose.onAllNodes(hasText(expected, substring = true)).onFirst()
        if (suffix.endsWith("normal")) shown.assertIsDisplayed() else shown.assertExists()
        screenshot(compose.activity, page.first, suffix)
    }

    private fun text(id: Int, vararg args: Any) = compose.activity.getString(id, *args)

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 86_400_000L
        /** 17/12/2026 19:41 in Vietnam. */
        const val NOW = 1797511260000L
        const val PLANNED = NOW - 11 * MINUTE
    }
}

/** The reminder of a dose in the notification shade. Needs POST_NOTIFICATIONS; changes the theme of the device and restores it. */
class ReminderShadeCaptureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun light() = shade(dark = false)
    @Test fun dark() = shade(dark = true)

    private fun shade(dark: Boolean) {
        val context = instrumentation.targetContext
        val manager = checkNotNull(context.getSystemService(NotificationManager::class.java))
        val before = shell("cmd uimode night").substringAfter(": ").trim()
        shell("cmd uimode night ${if (dark) "yes" else "no"}")
        val reminders = ReminderNotifications(context) { true }.apply { createChannel() }
        val alarm = ReminderAlarm("shade", "dose", System.currentTimeMillis(), 1L)
        try {
            assertTrue(runBlocking { reminders.post(alarm) })
            val posted = manager.activeNotifications.single { it.tag == reminderTag(context, alarm) }.notification
            val expected = posted.actions.map { it.title.toString() } + posted.extras.getString(Notification.EXTRA_TITLE).orEmpty()
            val deadline = System.currentTimeMillis() + 20_000L
            // A theme change rebuilds the shade and closes it, so it is opened until it shows the reminder.
            do {
                shell("cmd statusbar expand-notifications")
                Thread.sleep(1_000L)
            } while (!shownTexts().containsAll(expected) && System.currentTimeMillis() < deadline)
            screenshot(context, "REMINDER-SHADE", "${if (dark) "dark" else "light"}_normal")
            assertEquals(emptyList<String>(), expected - shownTexts())
        } finally {
            shell("cmd statusbar collapse")
            reminders.dismiss(alarm)
            shell("cmd uimode night ${before.ifEmpty { "auto" }}")
        }
    }

    private fun shownTexts(): Set<String> {
        val found = mutableSetOf<String>()
        fun visit(node: AccessibilityNodeInfo?) {
            node ?: return
            node.text?.let { found += it.toString() }
            repeat(node.childCount) { visit(node.getChild(it)) }
        }
        // The shade is rebuilt with the theme, so nodes cached from the previous one are stale.
        val automation = instrumentation.uiAutomation
        automation.clearCache()
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        automation.windows.forEach { visit(it.root) }
        return found
    }

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }
}

private fun screenshot(context: Context, name: String, suffix: String) {
    val folder = File(context.filesDir, "review89").apply { mkdirs() }
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    automation.waitForIdle(1_000L, 20_000L)
    val language = (LocaleManagerCompat.getApplicationLocales(context)[0] ?: context.resources.configuration.locales[0]).language
    File(folder, "${language}_${name}_$suffix.png").outputStream().use {
        checkNotNull(automation.takeScreenshot()).compress(Bitmap.CompressFormat.PNG, 100, it)
    }
}
