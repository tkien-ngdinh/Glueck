package com.glueck.app.features.g2_medication.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g2_medication.data.AppliedTransition
import com.glueck.app.features.g2_medication.data.ChangeKind
import com.glueck.app.features.g2_medication.data.ChangeLine
import com.glueck.app.features.g2_medication.data.LineDraft
import com.glueck.app.features.g2_medication.data.MAX_TRANSITION_DOSES
import com.glueck.app.features.g2_medication.data.MAX_TRANSITION_LINES
import com.glueck.app.features.g2_medication.data.ScheduleLine
import com.glueck.app.features.g2_medication.data.StockState
import com.glueck.app.features.g2_medication.data.TransitionLine
import com.glueck.app.features.g2_medication.data.TransitionReview
import com.glueck.app.features.g2_medication.data.decide
import com.glueck.app.features.g2_medication.data.demoDay
import com.glueck.app.features.g2_medication.data.doseDue
import com.glueck.app.features.g2_medication.data.evidenceSource
import com.glueck.app.features.g2_medication.data.newTimes
import java.text.NumberFormat
import kotlinx.coroutines.delay

/*
 * S17 on saved data (#113). The comparison itself is the S17 frame (Figma 2062:6651 / 6743). The frame has no
 * state for editing a line, previewing or an applied ChangeSet, so those pages reuse the S05 action page, whose
 * layers come from Loopra 68 Transfer (51:102809 / 113125) and S17.
 */

/** The badge of the S17 header. */
internal class TransitionStatus(val label: Int, val tone: FrameTone)

internal class TransitionCallbacks(
    val draft: (TransitionLine) -> LineDraft,
    val save: (TransitionLine, LineDraft) -> Unit,
    val apply: (TransitionReview) -> Unit,
    val reload: () -> Unit,
    val openSchedule: (profileId: String) -> Unit,
)

private enum class ReviewPage { SOURCES, PREVIEW }

@Composable
internal fun TransitionReviewPage(
    review: TransitionReview,
    mayWrite: Boolean,
    action: G2ActionState,
    waiting: Boolean,
    callbacks: TransitionCallbacks,
    onBack: () -> Unit,
    paper: PaperActions? = null,
    retryPending: @Composable () -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf<ReviewPage?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val now = reviewNow()
    val applied = review.applied
    val doseDue = review.doseDue(now)
    val editable = mayWrite && !waiting && action.busyId == null && !review.tooLarge && !doseDue
    val missing = review.lines.count { it.decide(callbacks.draft(it), now) == null }
    // Otherwise the preview would open again by itself once the reloaded review has no due dose.
    LaunchedEffect(doseDue) { if (doseDue && page == ReviewPage.PREVIEW) page = null }
    FigmaPage(
        footer = {
            Gap(16)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FrameOutlineButton(stringResource(R.string.g2_s17_view), { page = ReviewPage.SOURCES }, Modifier.weight(149.2f), 54.dp, 16)
                if (applied != null) {
                    FrameCta(stringResource(R.string.g2_s17_open_schedule), { callbacks.openSchedule(review.profileId) },
                        Modifier.weight(220.8f), 54.dp, 16, pinned = true)
                } else {
                    FrameCta(stringResource(R.string.g2_s17_apply), { page = ReviewPage.PREVIEW },
                        Modifier.weight(220.8f), 54.dp, 16, editable && missing == 0, pinned = true)
                }
            }
        },
    ) {
        BackButton(onBack)
        TransitionBody(
            profileName = review.profileName,
            dateLabel = R.string.g2_s17_saved_on,
            date = review.savedAt,
            status = when {
                applied == null -> TransitionStatus(R.string.g2_s17_pending, FrameTone.SUCCESS)
                review.reminderError -> TransitionStatus(R.string.g2_s17_reminders_waiting, FrameTone.DANGER)
                else -> TransitionStatus(R.string.g2_s17_applied, FrameTone.SUCCESS)
            },
            rows = if (applied != null) applied.changeLines().map { TransitionRow(it) } else review.lines.map { line ->
                val draft = callbacks.draft(line)
                TransitionRow(
                    line.changeLine(draft),
                    label = when {
                        draft.kind == ChangeKind.UNCLEAR -> null
                        line.decide(draft, now) == null -> R.string.g2_s17_needs_details
                        draft.kind == ChangeKind.KEEP && line.doses.isEmpty() -> R.string.g2_s17_not_added
                        else -> null
                    },
                    attention = line.decide(draft, now) == null,
                    onClick = if (editable) ({ editing = line.key }) else null,
                )
            },
        ) {
            action.errorRes?.let {
                Gap(16)
                G2Feedback(it, error = true)
            }
            retryPending()
            when {
                applied != null -> {
                    Gap(16)
                    if (review.reminderError) {
                        StockNote(stringResource(R.string.g2_s17_reminders_waiting), stringResource(R.string.g2_s17_reminders_waiting_body))
                        Gap(10)
                        FrameOutlineButton(stringResource(R.string.action_retry), callbacks.reload, Modifier.fillMaxWidth())
                    } else {
                        StockNote(stringResource(R.string.g2_s17_applied), stringResource(R.string.g2_s17_applied_body, g2DateTime(applied.appliedAt)))
                    }
                }
                review.tooLarge -> {
                    Gap(16)
                    StockNote(stringResource(R.string.g2_s17_too_large),
                        stringResource(R.string.g2_s17_too_large_body, MAX_TRANSITION_LINES, MAX_TRANSITION_DOSES))
                }
                !mayWrite -> {
                    Gap(16)
                    StockNote(stringResource(R.string.g2_s17_read_only), stringResource(R.string.g2_s17_read_only_body))
                }
                doseDue -> {
                    Gap(16)
                    StockNote(stringResource(R.string.g2_s17_dose_due), stringResource(R.string.g2_s17_dose_due_body))
                    Gap(10)
                    FrameOutlineButton(stringResource(R.string.g2_s17_reload), callbacks.reload, Modifier.fillMaxWidth())
                }
                missing > 0 -> {
                    Gap(16)
                    StockNote(stringResource(R.string.g2_s17_missing, missing), stringResource(R.string.g2_s17_missing_body))
                }
                else -> {
                    Gap(16)
                    S17Note()
                }
            }
            if (applied == null) TransitionStockNote(review, callbacks)
        }
    }
    if (applied == null) review.lines.find { it.key == editing }?.let { line ->
        TransitionLinePage(line, callbacks.draft(line), now, { callbacks.save(line, it); editing = null }) { editing = null }
    }
    when (page) {
        ReviewPage.SOURCES -> TransitionSourcesPage(review, paper) {
            paper?.close?.invoke()
            page = null
        }
        ReviewPage.PREVIEW -> if (applied == null && !doseDue) {
            TransitionPreviewPage(review, callbacks, editable && missing == 0, { callbacks.apply(review); page = null }) { page = null }
        }
        null -> Unit
    }
}

/** The clock of the review. It moves on while the page is open, so a dose that comes due is noticed there. */
@Composable
private fun reviewNow(): Long {
    LocalG2ReviewTime.current?.let { return it }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(CLOCK_STEP)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private const val CLOCK_STEP = 5_000L

/** C05 shortage of the medicines that stay in use. It informs; the doctor's prescription still applies. */
@Composable
private fun TransitionStockNote(review: TransitionReview, callbacks: TransitionCallbacks) {
    val used = review.lines.filter { line ->
        val kind = callbacks.draft(line).kind
        kind != ChangeKind.STOP && !(kind == ChangeKind.KEEP && line.doses.isEmpty())
    }
    val short = used.filter { it.stock.state == StockState.SHORT }
    val low = used.filter { it.stock.state == StockState.LOW }
    if (short.isNotEmpty()) {
        Gap(10)
        StockNote(stringResource(R.string.g2_s17_stock_short), short.joinToString { it.product.label() })
    }
    if (low.isNotEmpty()) {
        Gap(10)
        StockNote(stringResource(R.string.g2_s17_stock_low), low.joinToString { it.product.label() })
    }
    if (used.isNotEmpty() && used.all { it.stock.state == StockState.UNKNOWN }) {
        Gap(10)
        StockNote(stringResource(R.string.g2_s17_stock_unknown), stringResource(R.string.g2_s17_stock_unknown_body))
    }
}

// ───────────────────────────── one line ─────────────────────────────

@Composable
private fun TransitionLinePage(line: TransitionLine, saved: LineDraft, now: Long, save: (LineDraft) -> Unit, dismiss: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf(saved.kind) }
    var dose by rememberSaveable { mutableStateOf(saved.doseText) }
    var minute by rememberSaveable { mutableStateOf(saved.minuteOfDay) }
    var dueAt by rememberSaveable { mutableStateOf(saved.dueAt) }
    val draft = LineDraft(kind, dose, minute, dueAt)
    val times = line.newTimes(draft)
    val context = LocalContext.current
    StockPage(
        dismiss,
        chips = { line.choices.forEach { choice -> StockChip(stringResource(choice.choiceLabel(line)), choice == kind, { kind = choice }) } },
        footer = {
            FrameCta(stringResource(R.string.g2_s17_confirm_line), { save(draft) }, Modifier.weight(1f), 54.dp, 16, line.decide(draft, now) != null, pinned = true)
        },
    ) {
        StockTitle(line.product.displayName, line.strengths())
        if (line.doses.isNotEmpty()) {
            FieldLabel(stringResource(R.string.g2_s17_current_doses))
            TransitionList(line.doses.map { g2DateTime(it.occurrence.dueAtEpochMillis) to recorded(it.occurrence.doseText) })
            Gap(16)
        }
        if (kind == ChangeKind.CHANGE || kind == ChangeKind.ADD) {
            FieldLabel(stringResource(R.string.g2_s17_new_dose))
            StockInput(R.string.g2_s17_new_dose, dose, { dose = it }, height = 52.dp, textSize = 16,
                placeholder = stringResource(R.string.g2_s17_new_dose_hint))
            Gap(16)
            if (times.isNotEmpty()) {
                FieldLabel(stringResource(R.string.g2_s17_new_times))
                TransitionList(times.map { g2DateTime(it) to stringResource(if (it > now) R.string.g2_s17_will_remind else R.string.g2_s17_past_time) })
                Gap(10)
            }
            if (kind == ChangeKind.ADD) {
                G2DateChooser(R.string.g2_choose_intake_time, dueAt, withTime = true, showSelected = false) { dueAt = it }
            } else {
                val shown = minute ?: times.firstOrNull()?.let { ((it - demoDay(it).timeInMillis) / 60_000L).toInt() } ?: 0
                FrameOutlineButton(stringResource(R.string.g2_s17_change_time), {
                    TimePickerDialog(context, { _, hour, minutes -> minute = hour * 60 + minutes }, shown / 60, shown % 60, true).show()
                }, Modifier.fillMaxWidth())
            }
            Gap(16)
        }
        when {
            kind == ChangeKind.UNCLEAR -> StockNote(stringResource(R.string.g2_change_unclear), stringResource(R.string.g2_s17_unclear_body))
            kind == ChangeKind.STOP -> StockNote(stringResource(R.string.g2_change_stop), stringResource(R.string.g2_s17_stop_body))
            else -> {
                val number = NumberFormat.getNumberInstance(g2Locale())
                val stock = line.stock
                val title = when (stock.state) {
                    StockState.UNKNOWN -> R.string.g2_s17_stock_unknown
                    StockState.ENOUGH -> R.string.g2_s17_stock_enough
                    StockState.LOW -> R.string.g2_s17_stock_low
                    StockState.SHORT -> R.string.g2_s17_stock_short
                }
                StockNote(stringResource(title), when {
                    stock.state == StockState.UNKNOWN -> stringResource(R.string.g2_s17_stock_unknown_body)
                    stock.available == null || stock.unit == null -> stringResource(R.string.g2_s17_stock_none)
                    else -> stringResource(R.string.g2_s17_stock_left, number.format(stock.available), stock.unit)
                })
            }
        }
    }
}

// ───────────────────────────── preview and sources ─────────────────────────────

@Composable
private fun TransitionPreviewPage(
    review: TransitionReview, callbacks: TransitionCallbacks, enabled: Boolean, confirm: () -> Unit, dismiss: () -> Unit,
) = StockPage(
    dismiss, chips = {},
    footer = { FrameCta(stringResource(R.string.g2_s17_apply), confirm, Modifier.weight(1f), 54.dp, 16, enabled, pinned = true) },
) {
    StockTitle(stringResource(R.string.g2_s17_preview), stringResource(R.string.g2_s17_preview_subtitle))
    val drafts = review.lines.map { it to callbacks.draft(it) }
    val replaced = drafts.filter { (_, draft) -> draft.kind == ChangeKind.STOP || draft.kind == ChangeKind.CHANGE }
        .flatMap { (line, _) -> line.doses.map { it.occurrence.product.label() to it.occurrence.dueAtEpochMillis } }
    val created = drafts.flatMap { (line, draft) -> line.newTimes(draft).map { line.product.label() to it } }
    val kept = drafts.filter { (_, draft) -> draft.kind == ChangeKind.KEEP }
        .flatMap { (line, _) -> line.doses.map { it.occurrence.product.label() to it.occurrence.dueAtEpochMillis } }
    listOf(R.string.g2_s17_will_cancel to replaced, R.string.g2_s17_will_create to created, R.string.g2_s17_will_keep to kept)
        .filter { (_, rows) -> rows.isNotEmpty() }.forEach { (title, rows) ->
            FieldLabel(stringResource(title, rows.size))
            TransitionList(rows.map { (name, at) -> name to g2DateTime(at) })
            Gap(16)
        }
    StockNote(stringResource(R.string.g2_s17_history), stringResource(R.string.g2_s17_history_body))
    TransitionStockNote(review, callbacks)
}

@Composable
private fun TransitionSourcesPage(review: TransitionReview, paper: PaperActions?, dismiss: () -> Unit) = StockPage(dismiss, chips = {}, footer = null) {
    StockTitle(stringResource(R.string.g2_s17_view), stringResource(R.string.g2_s17_subtitle))
    val none = listOf(stringResource(R.string.g2_no_line) to "")
    val old = review.applied?.lines?.mapNotNull { line -> line.old?.let { it to line.oldAt } }
        ?: review.lines.filter { it.doses.isNotEmpty() }.map { it.doses.first().occurrence.run { product to dueAtEpochMillis } }
    val new = review.applied?.lines?.mapNotNull { it.new } ?: review.sources.map { it.product }
    FieldLabel(stringResource(R.string.g2_s17_previous))
    TransitionList(old.map { (product, at) -> product.label() to (at?.let { g2DateTime(it) } ?: stringResource(R.string.g2_time_missing)) }.ifEmpty { none })
    Gap(16)
    FieldLabel(stringResource(R.string.g2_s17_latest))
    TransitionList(new.map { it.label() to recorded(it.dosageForm) }.ifEmpty { none })
    val kind = stringResource(R.string.g2_prescription)
    val photos = review.sources.mapNotNull { line -> line.evidenceSource(review.profileId)?.let { PaperRow(line.product.label(), kind, it) } }
    if (paper != null && photos.isNotEmpty()) {
        Gap(16)
        FieldLabel(stringResource(R.string.g2_paper_follow_up))
        PaperCard(photos, paper)
    }
}

/** The fact card of S17: one label and value per row. */
@Composable
private fun TransitionList(rows: List<Pair<String, String>>) =
    FrameCard(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 5.6.dp, bottom = 6.dp)) {
        Column { rows.forEach { (label, value) -> S17Row(label, value) } }
    }

// ───────────────────────────── labels ─────────────────────────────

internal fun MedicationProduct.label(): String =
    strengthText?.trim()?.takeIf { it.isNotEmpty() && !displayName.contains(it, ignoreCase = true) }?.let { "$displayName $it" } ?: displayName

private fun ChangeKind.choiceLabel(line: TransitionLine): Int =
    if (this == ChangeKind.KEEP && line.doses.isEmpty()) R.string.g2_s17_not_added else label()

/** "100 mg → 200 mg", or the only strength there is. */
@Composable
private fun TransitionLine.strengths(): String {
    val old = doses.firstOrNull()?.occurrence?.product?.label()
    val new = source?.product?.label()
    return if (old != null && new != null && old != new) stringResource(R.string.g2_s17_from_to, old, new)
    else stringResource(R.string.g2_strength_value, recorded(product.strengthText))
}

private fun Long.minuteOfDay(): Int = ((this - demoDay(this).timeInMillis) / 60_000L).toInt()

private fun TransitionLine.changeLine(draft: LineDraft) = ChangeLine(
    doses.firstOrNull()?.occurrence?.let { ScheduleLine(it.product, it.dueAtEpochMillis.minuteOfDay()) },
    source?.let { ScheduleLine(it.product, newTimes(draft).firstOrNull()?.minuteOfDay()) },
    draft.kind,
)

private fun AppliedTransition.changeLines() = lines.map { line ->
    ChangeLine(line.old?.let { ScheduleLine(it, line.oldAt?.minuteOfDay()) }, line.new?.let { ScheduleLine(it, line.newAt?.minuteOfDay()) }, line.kind)
}
