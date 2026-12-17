package com.glueck.app.features.g2_medication.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.*
import com.glueck.app.features.g2_medication.data.ChangeKind
import com.glueck.app.features.g2_medication.data.MedicationChangeSet
import com.glueck.app.features.g2_medication.data.ScheduleLine
import com.glueck.app.features.g2_medication.data.G2_TABLET_UNIT
import com.glueck.app.features.g2_medication.data.StockLot
import com.glueck.app.features.g2_medication.data.VaccinationEntry
import com.glueck.app.features.g2_medication.data.demoDay
import java.math.BigDecimal
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

private const val NEAR_EXPIRY_MILLIS = 30L * 24 * 60 * 60 * 1000

/** Page shell for screens whose frame starts with the title (S05): title left, demo avatar right. */
@Composable
internal fun G2TitlePage(
    title: Int,
    demo: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GlueckTheme.spacing
    Column(
        Modifier.fillMaxSize().glueckPageBackground().imePadding().verticalScroll(rememberScrollState())
            .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 26.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.onBackground)
            // The portrait only exists for the FAKE demo profile.
            if (demo) GlueckAvatar(initials = "MA", avatarRes = R.drawable.avatar_minh_anh, sizeDp = 44.dp)
        }
        Spacer(Modifier.height(16.dp))
        content()
        Spacer(Modifier.height(65.dp))
    }
}

// ───────────────────────────── S05 · Kho thuốc ─────────────────────────────

private enum class LotState { EXPIRED, OUT, NEAR, VALID }

private fun StockLot.state(now: Long) = when {
    expiresAtEpochMillis <= now -> LotState.EXPIRED
    quantity.signum() == 0 -> LotState.OUT
    expiresAtEpochMillis - now <= NEAR_EXPIRY_MILLIS -> LotState.NEAR
    else -> LotState.VALID
}

@Composable
internal fun HouseholdInventoryContent(lots: List<StockLot>, now: Long = System.currentTimeMillis(), onAddLot: (() -> Unit)? = null) {
    val number = NumberFormat.getNumberInstance(g2Locale()).apply { maximumFractionDigits = 6 }
    val states = lots.associate { it.lotId to it.state(now) }
    val valid = states.values.count { it == LotState.VALID }
    val attention = states.size - valid
    S05Hero(lots.size, onAddLot)
    Spacer(Modifier.height(16.dp))
    GlueckCard(shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(20.dp), border = null) {
        S04SectionTitle(stringResource(R.string.showcase_s04_overview))
        Spacer(Modifier.height(16.dp))
        Surface(shape = MaterialTheme.shapes.medium, color = GlueckTheme.colors.raisedSurface) {
            Row(Modifier.fillMaxWidth().heightIn(min = 120.dp).padding(6.dp)) {
                Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
                    S05Stat(stringResource(R.string.g2_s05_valid_lots), valid)
                }
                Box(Modifier.weight(1f)) { S05Stat(stringResource(R.string.g2_s05_attention_lots), attention) }
            }
        }
        Spacer(Modifier.height(16.dp))
        S05WeekMovement()
    }
    Spacer(Modifier.height(16.dp))
    GlueckCard(shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 16.dp), border = null) {
        Box(Modifier.padding(horizontal = 10.dp)) { S04SectionTitle(stringResource(R.string.g2_s05_watch)) }
        Spacer(Modifier.height(8.dp))
        // The most urgent lots first: expired, out of stock, near expiry, then the rest by expiry date.
        lots.sortedWith(compareBy<StockLot> { states.getValue(it.lotId).ordinal }.thenBy { it.expiresAtEpochMillis }).forEach { lot ->
            key(lot.lotId) { S05LotRow(lot, states.getValue(lot.lotId), number) }
        }
    }
}

@Composable
private fun S05Hero(count: Int, onAddLot: (() -> Unit)?) {
    val actions = listOf(
        R.string.g2_s05_action_in to null,
        R.string.g2_s05_action_out to R.drawable.ic_arrow_up_right,
        R.string.g2_s05_action_history to R.drawable.ic_calendar,
        R.string.g2_s05_action_count to R.drawable.ic_check,
        R.string.g2_s05_action_adjust to R.drawable.ic_sliders_horizontal,
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).glueckProfileHeroMesh(26.dp).padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Text(stringResource(R.string.screen_s05_title), style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = Color.White)
        Text(stringResource(R.string.g2_s05_lots_count, count), style = MaterialTheme.typography.displayMedium, color = Color.White)
        Spacer(Modifier.height(14.dp))
        // Only "Nhập lô" has a destination (receipt import, S03); the other shortcuts have no screen yet and stay inert.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            actions.forEach { (label, icon) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(62.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        .then(if (label == R.string.g2_s05_action_in && onAddLot != null) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onAddLot) else Modifier), contentAlignment = Alignment.Center) {
                        if (icon == null) Text("+", color = Color.White, style = MaterialTheme.typography.titleLarge)
                        else Icon(painterResource(if (label == R.string.g2_s05_action_in) R.drawable.ic_arrow_up_right else icon), null, tint = Color.White,
                            modifier = Modifier.size(20.dp).then(if (label == R.string.g2_s05_action_in) Modifier.rotate(180f) else Modifier))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(label), style = GlueckTextStyles.body12Regular.scaledForEasyMode().copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun S05Stat(label: String, value: Int) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(stringResource(R.string.g2_s05_lots_count, value), style = GlueckTextStyles.stat34Medium.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurface)
    }
}

private val LotTiles = listOf(Color(0xFFFCE7F6) to Color(0xFFC11574), Color(0xFFFFF4ED) to Color(0xFFC4320A), Color(0xFFE6F8F5) to Color(0xFF006B6D))

@Composable
private fun S05LotRow(lot: StockLot, state: LotState, number: NumberFormat) {
    val unit = if (lot.unit == G2_TABLET_UNIT) stringResource(R.string.g2_tablet) else lot.unit
    val (tile, ink) = LotTiles[Math.floorMod(lot.lotId.hashCode(), LotTiles.size)]
    val (badge, tone) = when (state) {
        LotState.EXPIRED -> R.string.g2_expired to GlueckBadgeTone.Danger
        LotState.OUT -> R.string.g2_out_of_stock to GlueckBadgeTone.Danger
        LotState.NEAR -> R.string.g2_s05_near_expiry to GlueckBadgeTone.Danger
        LotState.VALID -> R.string.g2_s05_valid_badge to GlueckBadgeTone.Teal
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md)) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(tile), contentAlignment = Alignment.Center) {
            Text(lot.product.displayName.firstOrNull()?.uppercase().orEmpty(), color = ink, style = GlueckTextStyles.title15SemiBold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(lot.product.displayName, style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.g2_s05_lot_line, lot.batchCode ?: lot.lotId, number.format(lot.quantity), unit),
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.g2_expiry, g2Date(lot.expiresAtEpochMillis - 1)),
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 1)
        }
        GlueckStatusBadge(stringResource(badge), tone = tone, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), shape = RoundedCornerShape(8.dp))
    }
}

// ─────────────────────── S17 · Đối chiếu sau tái khám ───────────────────────

/** Back button + centered hero, with the two actions pinned to the bottom like the frame. */
@Composable
internal fun S17Page(onBack: (() -> Unit)?, bottom: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val spacing = GlueckTheme.spacing
    Column(Modifier.fillMaxSize().glueckPageBackground().imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
            .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 26.dp)) {
            if (onBack != null) GlueckCircleIconButton(R.drawable.ic_chevron_left, stringResource(R.string.g2_back), onClick = onBack)
            content()
        }
        Row(Modifier.fillMaxWidth().padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 8.dp, bottom = 120.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), content = bottom)
    }
}

@Composable
internal fun PrescriptionTransitionContent(changeSet: MedicationChangeSet) {
    val changed = changeSet.lines.count { it.kind != ChangeKind.KEEP }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        GlueckTealIconBox(R.drawable.ic_calendar_clock, sizeDp = 92, iconSizeDp = 32, cornerRadiusDp = 28.dp, useBrandMark = true)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.g2_s17_changes, changed), Modifier.semantics { heading() },
            style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Text(stringResource(R.string.g2_s17_subtitle), style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
            color = GlueckTheme.colors.textMuted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        GlueckStatusBadge(stringResource(R.string.g2_schedule_version, changeSet.scheduleVersion), tone = GlueckBadgeTone.Success)
    }
    Spacer(Modifier.height(16.dp))
    GlueckCard(shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp), border = null) {
        S17Row(stringResource(R.string.g2_s17_previous), "${changeSet.previous.prescriptionId} · r${changeSet.previous.revision}")
        S17Row(stringResource(R.string.g2_s17_latest), "${changeSet.latest.prescriptionId} · r${changeSet.latest.revision}")
        changeSet.lines.forEach { line ->
            val name = (line.new ?: line.old)?.product?.displayName ?: stringResource(R.string.g2_no_line)
            val (label, color) = when (line.kind) {
                ChangeKind.KEEP -> R.string.g2_change_keep to MaterialTheme.colorScheme.onSurface
                ChangeKind.CHANGE -> R.string.g2_change_adjust to MaterialTheme.colorScheme.onSurface
                ChangeKind.STOP -> R.string.g2_change_stop to Color(0xFF15803D)
                ChangeKind.UNCLEAR -> R.string.g2_change_unclear to MaterialTheme.colorScheme.error
            }
            key(name + line.kind) {
                S17Row(name, stringResource(label), valueColor = color)
                if (line.kind != ChangeKind.KEEP) {
                    Text(stringResource(R.string.g2_old_line, line.old.s17Display()), style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
                    Text(stringResource(R.string.g2_new_line, line.new.s17Display()), style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlueckTealIconBox(R.drawable.ic_sparkle, sizeDp = 36, iconSizeDp = 18, cornerRadiusDp = 18.dp, useMesh = true)
            Text(stringResource(R.string.g2_s17_banner), style = GlueckTextStyles.body13Regular.scaledForEasyMode())
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun S17Row(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, modifier = Modifier.weight(1f))
        Text(value, style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(), color = valueColor, textAlign = TextAlign.End)
    }
}

@Composable
private fun ScheduleLine?.s17Display(): String {
    if (this == null) return stringResource(R.string.g2_no_line)
    val time = minuteOfDay?.let { g2Time(demoDay(0).timeInMillis + it * 60_000L) } ?: stringResource(R.string.g2_time_missing)
    return stringResource(R.string.g2_line_time, product.displayName, time)
}

/** Both actions need a write contract that does not exist here, so they are shown disabled. */
@Composable
internal fun RowScope.S17Actions() {
    GlueckButton(stringResource(R.string.g2_s17_view), {}, Modifier.weight(1f), variant = GlueckButtonVariant.Secondary, enabled = false)
    GlueckButton(stringResource(R.string.g2_s17_apply), {}, Modifier.weight(1.3f), enabled = false)
}

// ───────────────────────────── S21 · Sổ tiêm chủng ─────────────────────────────

private val DayMonth = "dd/MM"

@Composable
internal fun VaccinationFigmaContent(
    data: VaccinationScreenData,
    action: G2ActionState,
    tab: Int,
    onTab: (Int) -> Unit,
    query: String,
    onAttach: (String, com.glueck.app.features.g2_medication.data.EvidenceInput) -> Unit,
    retryAttachment: () -> Unit,
    onOpen: (String, com.glueck.app.core.contracts.DocumentRevisionRef) -> Unit,
) {
    val now = LocalG2ReviewTime.current ?: System.currentTimeMillis()
    var filter by rememberSaveable { mutableStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var monthKey by rememberSaveable { mutableStateOf<Int?>(null) }
    val needle = query.trim()
    fun VaccinationEntry.matches() = needle.isEmpty() || name.contains(needle, ignoreCase = true)
    val allRecords = data.log.records
    val allPlanned = data.log.planned
    val zone = TimeZone.getTimeZone(com.glueck.app.features.g2_medication.data.SCHEDULE_ZONE)
    fun Long.monthId() = java.util.Calendar.getInstance(zone).also { it.timeInMillis = this }.let { it.get(java.util.Calendar.YEAR) * 12 + it.get(java.util.Calendar.MONTH) }
    val months = (allRecords + allPlanned).map { it.date.monthId() }.distinct().sortedDescending()
    val month = monthKey?.takeIf { it in months } ?: now.monthId().takeIf { it in months } ?: months.firstOrNull()
    val records = if (month == null) allRecords else allRecords.filter { it.date.monthId() == month }
    val planned = if (month == null) allPlanned else allPlanned.filter { it.date.monthId() == month }
    val withCertificate = records.count { data.certificates[it.id].orEmpty().isNotEmpty() }
    action.errorRes?.let {
        G2Card {
            G2Feedback(it, error = true)
            G2SecondaryButton(R.string.action_retry, retryAttachment)
        }
        Spacer(Modifier.height(16.dp))
    }
    GlueckSegmentedTabs(
        options = listOf(R.string.g2_s21_tab_upcoming, R.string.g2_s21_tab_done, R.string.g2_s21_tab_all).map { stringResource(it) },
        selectedIndex = tab, onSelect = onTab, compactLabelSize = true,
    )
    Spacer(Modifier.height(14.dp))
    if (tab != 1) {
        GlueckCard(shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(20.dp), border = null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                S04SectionTitle(stringResource(R.string.showcase_s04_overview))
                if (month != null) {
                    var monthMenu by remember { mutableStateOf(false) }
                    val locale = g2Locale()
                    fun label(id: Int) = SimpleDateFormat("LLLL", locale).apply { timeZone = zone }
                        .format(Date(java.util.Calendar.getInstance(zone).apply { clear(); set(id / 12, id % 12, 1) }.timeInMillis))
                        .replaceFirstChar { c -> c.titlecase(locale) }
                    Box {
                        S04Pill(label(month), chevron = months.size > 1, minWidth = 110.dp, onClick = if (months.size > 1) ({ monthMenu = true }) else null)
                        DropdownMenu(expanded = monthMenu, onDismissRequest = { monthMenu = false }) {
                            months.forEach { id -> DropdownMenuItem(text = { Text(label(id)) }, onClick = { monthKey = id; monthMenu = false }) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Surface(shape = MaterialTheme.shapes.medium, color = GlueckTheme.colors.raisedSurface) {
                Row(Modifier.fillMaxWidth().heightIn(min = 140.dp).padding(6.dp)) {
                    Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
                        S21Stat(stringResource(R.string.g2_s21_saved), records.size, stringResource(R.string.g2_s21_with_certificate, withCertificate))
                    }
                    Box(Modifier.weight(1f)) { S21Stat(stringResource(R.string.g2_s21_reminders), planned.size, stringResource(R.string.g2_s21_upcoming_sub)) }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.g2_s21_progress), style = GlueckTextStyles.title15SemiBold.scaledForEasyMode())
            Text(stringResource(R.string.g2_s21_progress_sub, withCertificate, records.size),
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
            Spacer(Modifier.height(10.dp))
            S04ProgressBar(withCertificate, planned.size, (records.size - withCertificate).coerceAtLeast(0))
        }
        Spacer(Modifier.height(16.dp))
        GlueckCard(shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 16.dp), border = null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                S04SectionTitle(stringResource(R.string.g2_s21_upcoming), next = true)
                Text(stringResource(R.string.g2_s21_count, planned.count { it.matches() }), style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
            }
            Spacer(Modifier.height(4.dp))
            val shown = planned.filter { it.matches() }.sortedBy { it.date }
            if (shown.isEmpty()) Text(stringResource(R.string.g2_empty_vax), Modifier.padding(10.dp), color = GlueckTheme.colors.textMuted)
            shown.forEach { entry ->
                key(entry.id) {
                    val soon = entry.date in now..(now + 14L * 24 * 60 * 60 * 1000)
                    S21Row(entry, stringResource(R.string.g2_vax_planned), if (soon) R.string.showcase_s04_due_soon else R.string.g2_s21_waiting_date,
                        if (soon) GlueckBadgeTone.Teal else GlueckBadgeTone.Neutral, highlighted = soon) { selected = entry.id }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (tab != 0) {
        GlueckCard(shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 16.dp), border = null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                S04SectionTitle(stringResource(R.string.g2_s21_done), past = true)
                var menu by remember { mutableStateOf(false) }
                val labels = listOf(R.string.showcase_s04_filter_all, R.string.g2_s21_with_cert_filter, R.string.g2_s21_missing_cert_filter).map { stringResource(it) }
                Box {
                    S04Pill(labels[filter], chevron = true, minWidth = 98.dp, onClick = { menu = true })
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        labels.forEachIndexed { index, label -> DropdownMenuItem(text = { Text(label) }, onClick = { filter = index; menu = false }) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val shown = allRecords.filter { it.matches() }.filter {
                val has = data.certificates[it.id].orEmpty().isNotEmpty()
                filter == 0 || (filter == 1 && has) || (filter == 2 && !has)
            }.sortedByDescending { it.date }.let { if (tab == 2) it.take(3) else it }
            if (shown.isEmpty()) Text(stringResource(R.string.g2_empty_vax), Modifier.padding(10.dp), color = GlueckTheme.colors.textMuted)
            shown.forEach { entry ->
                key(entry.id) {
                    val has = data.certificates[entry.id].orEmpty().isNotEmpty()
                    S21Row(entry, stringResource(if (has) R.string.g2_vax_reported else R.string.g2_vax_no_certificate), if (has) R.string.g2_s21_done_badge else R.string.g2_s21_missing_cert,
                        if (has) GlueckBadgeTone.Teal else GlueckBadgeTone.Danger, highlighted = false) { selected = entry.id }
                }
            }
            if (tab == 2 && allRecords.size > 3) {
                Spacer(Modifier.height(8.dp))
                Surface(onClick = { onTab(1) }, shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).heightIn(min = 46.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.g2_s21_view_history), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
    // Details, certificates and evidence upload stay available behind each row.
    val entry = (records + planned).firstOrNull { it.id == selected }
    if (entry != null) {
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(entry.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isPlanned = planned.any { it.id == entry.id }
                    G2Detail(stringResource(if (isPlanned) R.string.g2_vax_planned_date else R.string.g2_vax_date, g2Date(entry.date)))
                    entry.lot?.let { G2Detail(stringResource(R.string.g2_lot, it)) }
                    if (!isPlanned) {
                        val documents = data.certificates[entry.id].orEmpty()
                        if (documents.isEmpty()) G2Detail(stringResource(R.string.g2_no_certificate))
                        documents.forEach {
                            G2Detail(stringResource(R.string.g2_certificate, it.title))
                            G2SecondaryButton(R.string.g2_open_certificate, {
                                onOpen(entry.id, com.glueck.app.core.contracts.DocumentRevisionRef(it.documentId, it.revision))
                            })
                        }
                        if (data.mayAttach) {
                            G2EvidencePicker(
                                R.string.g2_attach_certificate,
                                onPick = { onAttach(entry.id, it) },
                                enabled = action.busyId == null,
                                loading = action.busyId == entry.id,
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.g2_back)) } },
        )
    }
}

@Composable
private fun S21Stat(label: String, value: Int, sub: String) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(value.toString(), style = GlueckTextStyles.stat34Medium.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(sub, style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun S21Row(entry: VaccinationEntry, subtitle: String, status: Int, tone: GlueckBadgeTone, highlighted: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md)) {
            if (highlighted) {
                GlueckTealIconBox(R.drawable.ic_nav_care, sizeDp = 60, iconSizeDp = 24, cornerRadiusDp = 18.dp, useDoseMesh = true)
            } else {
                Surface(Modifier.size(60.dp), shape = RoundedCornerShape(18.dp), color = GlueckTheme.colors.raisedSurface) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_nav_care), null, tint = GlueckTheme.colors.textMuted, modifier = Modifier.size(24.dp))
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.name, style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(SimpleDateFormat(DayMonth, g2Locale()).apply { timeZone = TimeZone.getTimeZone(com.glueck.app.features.g2_medication.data.SCHEDULE_ZONE) }.format(Date(entry.date)),
                    style = GlueckTextStyles.title15SemiBold.scaledForEasyMode())
                GlueckStatusBadge(stringResource(status), tone = tone, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), shape = RoundedCornerShape(8.dp))
            }
        }
    }
}

/** Page shell for S03: the back button lives in the content row next to the search field once the form is loaded. */
@Composable
internal fun G2BarePage(onBack: (() -> Unit)?, showBack: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val spacing = GlueckTheme.spacing
    Column(
        Modifier.fillMaxSize().glueckPageBackground().imePadding().verticalScroll(rememberScrollState())
            .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 26.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (showBack && onBack != null) GlueckCircleIconButton(R.drawable.ic_chevron_left, stringResource(R.string.g2_back), sizeDp = 48.dp, onClick = onBack)
        content()
    }
}

/** 7-day stock movement. The stock API exposes no movement history, so the frame's layout is kept without any numbers or bars. */
@Composable
private fun S05WeekMovement() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.g2_s05_week_title), style = GlueckTextStyles.title15SemiBold.scaledForEasyMode())
        S04Pill(stringResource(R.string.g2_s05_week_pill), chevron = false, minWidth = 98.dp)
    }
    Spacer(Modifier.height(10.dp))
    Surface(shape = MaterialTheme.shapes.medium, color = GlueckTheme.colors.raisedSurface) {
        Row(Modifier.fillMaxWidth().padding(6.dp)) {
            listOf(R.string.g2_s05_received, R.string.g2_s05_issued).forEach { label ->
                Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(label), style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("—", style = GlueckTextStyles.stat34Medium.scaledForEasyMode(), color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(R.string.g2_s05_d1, R.string.g2_s05_d2, R.string.g2_s05_d3, R.string.g2_s05_d4, R.string.g2_s05_d5, R.string.g2_s05_d6, R.string.g2_s05_d7).forEach {
            Text(stringResource(it), style = GlueckTextStyles.body12Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.g2_s05_week_none), style = GlueckTextStyles.body13Regular.scaledForEasyMode(), color = GlueckTheme.colors.textMuted)
}
