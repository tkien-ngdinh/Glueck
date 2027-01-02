package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.SCHEDULE_ZONE
import com.glueck.app.features.g2_medication.data.VaccinationEntry
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

private const val SOON_MILLIS = 7L * 24 * 60 * 60 * 1000
private const val PREVIEW_ROWS = 3
private val zone: TimeZone get() = TimeZone.getTimeZone(SCHEDULE_ZONE)

private fun Long.monthId() = Calendar.getInstance(zone).also { it.timeInMillis = this }.let { it.get(Calendar.YEAR) * 12 + it.get(Calendar.MONTH) }

/** S21 (Figma 2062:7581 / 7864, 412x1481) for the FAKE log; saved vaccinations of a real profile use their own forms. */
@Composable
internal fun VaccinationFigmaContent(
    data: VaccinationScreenData,
    action: G2ActionState,
    tab: Int,
    onTab: (Int) -> Unit,
    query: String,
    onAttach: (String, EvidenceInput) -> Unit,
    retryAttachment: () -> Unit,
    onOpen: (String, DocumentRevisionRef) -> Unit,
) {
    val now = LocalG2ReviewTime.current ?: System.currentTimeMillis()
    var filter by rememberSaveable { mutableStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var details by rememberSaveable { mutableStateOf(false) }
    var monthKey by rememberSaveable { mutableStateOf<Int?>(null) }
    val needle = query.trim()
    fun VaccinationEntry.matches() = needle.isEmpty() || name.contains(needle, ignoreCase = true)
    fun VaccinationEntry.hasEvidence() = evidence == true || data.certificates[id].orEmpty().isNotEmpty()
    val allRecords = data.log.records
    val allPlanned = data.log.planned
    val sample = data.log.sample
    // Until a month is picked the overview counts the whole log, as the frame does.
    fun VaccinationEntry.inMonth() = monthKey == null || date?.monthId() == monthKey
    val records = allRecords.filter { it.inMonth() }
    val planned = allPlanned.filter { it.inMonth() }
    val withEvidence = records.count { it.hasEvidence() }
    action.errorRes?.let {
        G2Card {
            G2Feedback(it, error = true)
            G2SecondaryButton(R.string.action_retry, retryAttachment)
        }
        Gap(16)
    }
    FrameTabs(listOf(R.string.g2_s21_tab_upcoming, R.string.g2_s21_tab_done, R.string.g2_s21_tab_all).map { stringResource(it) }, tab, onTab)
    if (tab == 0) {
        Gap(16)
        FrameCard(padding = PaddingValues(20.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FrameTitle(stringResource(R.string.showcase_s04_overview))
                VaccinationMonths((allRecords + allPlanned).mapNotNull { it.date?.monthId() }, monthKey ?: now.monthId()) { monthKey = it }
            }
            Gap(16)
            // Week-over-week chips only exist in the FAKE sample and describe the whole log, not one month.
            val week = sample?.takeIf { monthKey == null }
            FrameStats(
                FrameStat(stringResource(R.string.g2_s21_saved), records.size.toString(),
                    week?.let { FrameTrend(pluralStringResource(R.plurals.g2_s21_doses, it.newEvidence, it.newEvidence), up = true) },
                    if (week != null) stringResource(R.string.g2_s21_new_evidence) else stringResource(R.string.g2_s21_with_certificate, withEvidence)),
                FrameStat(stringResource(R.string.g2_s21_reminders), planned.size.toString(),
                    week?.let { FrameTrend(pluralStringResource(R.plurals.g2_s21_doses, it.fewerReminders, it.fewerReminders), up = false) },
                    stringResource(if (week != null) R.string.g2_s21_this_week else R.string.g2_s21_upcoming_sub)),
                valueSize = 34,
            )
            Gap(16)
            FrameProgressRow(
                stringResource(R.string.g2_s21_confirmed_info),
                if (sample != null) stringResource(R.string.g2_s21_profile_of, sample.profileName) else stringResource(R.string.g2_s21_progress_sub, withEvidence, records.size),
            ) { details = true }
            Gap(16)
            val shares = week?.shares ?: listOf(withEvidence, planned.size, records.size - withEvidence)
            FrameProgress(shares[0], shares[1], shares[2])
        }
    }
    if (tab != 1) {
        Gap(16)
        FrameCard(padding = PaddingValues(start = 10.dp, end = 10.dp, top = 21.dp, bottom = 14.dp)) {
            val shown = allPlanned.filter { it.matches() }.sortedBy { it.date ?: Long.MAX_VALUE }
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FrameTitle(stringResource(R.string.g2_s21_upcoming), GlueckTheme.colors.sectionAccentNext)
                FrameText(pluralStringResource(R.plurals.g2_s21_count, shown.size, shown.size), style = frameText(13, FontWeight.Normal, -0.49f), color = GlueckTheme.colors.textMuted)
            }
            Gap(11)
            VaccinationList(shown) { entry ->
                val date = entry.date
                val status = when {
                    date == null -> Triple(R.string.g2_s21_waiting_date, FrameTone.NEUTRAL, 77.5.dp)
                    entry.reminded -> Triple(R.string.g2_s21_reminded, FrameTone.TEAL, 68.2.dp)
                    date - now <= SOON_MILLIS -> Triple(R.string.showcase_s04_due_soon, FrameTone.TEAL, 82.4.dp)
                    else -> Triple(R.string.showcase_s04_scheduled, FrameTone.NEUTRAL, 77.5.dp)
                }
                FrameRow(R.drawable.ic_vaccination_kit, entry.name, entry.detail ?: stringResource(R.string.g2_vax_planned), dayMonth(date),
                    stringResource(status.first), status.second, status.third, upNext = status.second == FrameTone.TEAL, highlighted = entry.reminded) { selected = entry.id }
            }
        }
    }
    Gap(16)
    FrameCard(padding = PaddingValues(start = 10.dp, end = 10.dp, top = 20.dp, bottom = 20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            FrameTitle(stringResource(R.string.g2_s21_done), GlueckTheme.colors.sectionAccentPast)
            FrameMenu(listOf(R.string.showcase_s04_filter_all, R.string.g2_s21_with_cert_filter, R.string.g2_s21_missing_cert_filter).map { stringResource(it) }, filter) { filter = it }
        }
        Gap(10)
        val shown = allRecords.filter { it.matches() && (filter == 0 || (filter == 1) == it.hasEvidence()) }.sortedByDescending { it.date }
        VaccinationList(if (tab == 0) shown.take(PREVIEW_ROWS) else shown) { entry ->
            val has = entry.hasEvidence()
            FrameRow(R.drawable.ic_vaccination_kit, entry.name,
                entry.detail ?: stringResource(if (has) R.string.g2_vax_reported else R.string.g2_vax_no_certificate), dayMonth(entry.date),
                stringResource(if (has) R.string.g2_s21_done_badge else R.string.g2_s21_waiting_file), if (has) FrameTone.TEAL else FrameTone.DANGER,
                if (has) 80.9.dp else 72.8.dp, upNext = false, highlighted = false) { selected = entry.id }
        }
        if (tab == 0) {
            Gap(10)
            FrameOutlineButton(stringResource(R.string.g2_s21_view_history), { onTab(1) }, Modifier.fillMaxWidth().padding(horizontal = 10.dp))
        }
    }
    if (details) AlertDialog(
        onDismissRequest = { details = false },
        title = { Text(stringResource(R.string.g2_s21_confirmed_info)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                G2Detail(stringResource(R.string.g2_s21_progress_sub, withEvidence, records.size))
                G2Detail(pluralStringResource(R.plurals.g2_s21_count, planned.size, planned.size) + " " + stringResource(R.string.g2_s21_upcoming_sub))
            }
        },
        confirmButton = { TextButton(onClick = { details = false }) { Text(stringResource(R.string.g2_back)) } },
    )
    // Details, certificates and evidence upload stay available behind each row.
    (allRecords + allPlanned).firstOrNull { it.id == selected }?.let { entry ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(entry.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isPlanned = allPlanned.any { it.id == entry.id }
                    entry.detail?.let { G2Detail(it) }
                    entry.date?.let { G2Detail(stringResource(if (isPlanned) R.string.g2_vax_planned_date else R.string.g2_vax_date, g2Date(it))) }
                    entry.lot?.let { G2Detail(stringResource(R.string.g2_lot, it)) }
                    if (!isPlanned) {
                        val documents = data.certificates[entry.id].orEmpty()
                        if (documents.isEmpty()) G2Detail(stringResource(R.string.g2_no_certificate))
                        documents.forEach {
                            G2Detail(stringResource(R.string.g2_certificate, it.title))
                            G2SecondaryButton(R.string.g2_open_certificate, { onOpen(entry.id, DocumentRevisionRef(it.documentId, it.revision)) })
                        }
                        if (data.mayAttach) G2EvidencePicker(R.string.g2_attach_certificate, onPick = { onAttach(entry.id, it) },
                            enabled = action.busyId == null, loading = action.busyId == entry.id)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.g2_back)) } },
        )
    }
}

@Composable
private fun VaccinationList(entries: List<VaccinationEntry>, row: @Composable (VaccinationEntry) -> Unit) {
    if (entries.isEmpty()) Text(stringResource(R.string.g2_empty_vax), Modifier.padding(10.dp), color = GlueckTheme.colors.textMuted)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { entries.forEach { key(it.id) { row(it) } } }
}

@Composable
internal fun dayMonth(date: Long?): String =
    if (date == null) "—" else SimpleDateFormat("dd/MM", g2Locale()).apply { timeZone = zone }.format(Date(date))

@Composable
private fun VaccinationMonths(ids: List<Int>, current: Int, onPick: (Int) -> Unit) {
    val locale = g2Locale()
    fun label(id: Int) = SimpleDateFormat("LLLL", locale).apply { timeZone = zone }
        .format(Date(Calendar.getInstance(zone).apply { clear(); set(id / 12, id % 12, 1) }.timeInMillis))
        .replaceFirstChar { it.titlecase(locale) }
    var open by remember { mutableStateOf(false) }
    Box {
        FramePill(label(current), 109.8.dp, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ids.distinct().sortedDescending().forEach { id -> DropdownMenuItem(text = { Text(label(id)) }, onClick = { onPick(id); open = false }) }
        }
    }
}
