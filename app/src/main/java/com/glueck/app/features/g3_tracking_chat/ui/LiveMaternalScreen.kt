package com.glueck.app.features.g3_tracking_chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.VaccinationDose
import com.glueck.app.core.contracts.VaccinationDoseStatus
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.*
import com.glueck.app.features.g3_tracking_chat.viewmodel.TrackingDetailsViewModel
import java.util.UUID
import kotlinx.coroutines.launch

private enum class MaternalSection { GROWTH, PREGNANCY, BABY, VACCINES }

@Composable
internal fun LiveMaternalScreen(
    target: G3Target,
    back: () -> Unit,
    profileName: String?,
    openVaccination: () -> Unit,
    vm: TrackingDetailsViewModel = hiltViewModel(),
) {
    var section by rememberSaveable { mutableStateOf(MaternalSection.GROWTH) }
    var startWithMeasure by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    val overview = { section = MaternalSection.GROWTH; startWithMeasure = false }
    val openMeasurements: () -> Unit = { startWithMeasure = true; section = MaternalSection.BABY }
    BackHandler(enabled = section != MaternalSection.GROWTH, onBack = overview)
    val name = profileName ?: stringResource(R.string.g3_profile_current)
    when (section) {
        MaternalSection.GROWTH -> LiveGrowthOverview(
            target, back, profileName = name, openMeasurements = openMeasurements,
            openDetails = details, setDetails = { details = it },
        ) {
            JournalCard(padding = 16, gap = 12) {
                JournalText(stringResource(R.string.g3_maternal_care), 15, FontWeight.SemiBold, line = 20)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MaternalShortcut(R.string.g3_pregnancy, Icons.Outlined.FavoriteBorder) { section = MaternalSection.PREGNANCY }
                    MaternalShortcut(R.string.g3_baby_journal, Icons.AutoMirrored.Outlined.MenuBook) { section = MaternalSection.BABY }
                    MaternalShortcut(R.string.g3_vaccines, Icons.Outlined.Vaccines, highlighted = true) { section = MaternalSection.VACCINES }
                }
            }
        }
        MaternalSection.PREGNANCY -> MaternalRecords(target, true, name, vm, overview)
        MaternalSection.BABY -> MaternalRecords(target, false, name, vm, overview, startWithMeasure,
            openGrowth = { details = true; overview() })
        MaternalSection.VACCINES -> VaccinationTimeline(target, vm, name, overview, openVaccination)
    }
}

@Composable
private fun MaternalRecords(
    target: G3Target,
    pregnancy: Boolean,
    profileName: String,
    vm: TrackingDetailsViewModel,
    back: () -> Unit,
    startWithMeasure: Boolean = false,
    openGrowth: (() -> Unit)? = null,
) {
    var reload by remember { mutableIntStateOf(0) }
    val records by remember(target, reload) { vm.tracking.maternalRecords(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    var draftId by rememberSaveable { mutableStateOf(if (startWithMeasure) UUID.randomUUID().toString() else null) }
    var firstKind by rememberSaveable { mutableStateOf(if (startWithMeasure) BabyCareKind.CHILD_MEASUREMENT else BabyCareKind.FEEDING) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val snapshot = (records as? UiState.Success)?.data
    val all = snapshot?.records.orEmpty()
    val visible = all.filter { (it.payload is Pregnancy) == pregnancy }
    val editing = visible.firstOrNull { it.id == editingId }
    val latestMeasure = all.firstNotNullOfOrNull { (it.payload as? BabyCareEvent)?.measurement }
    val latestAge = latestMeasure?.ageDays?.let { stringResource(R.string.g3_child_age, (it / 30.4375).toInt()) }
    val today = remember { journalLocalDay(System.currentTimeMillis()) }
    var day by rememberSaveable { mutableLongStateOf(today) }

    val start: (BabyCareKind) -> Unit = {
        editingId = null
        firstKind = it
        draftId = UUID.randomUUID().toString()
    }
    val closeDraft = { draftId = null; editingId = null }
    val openEdit: (MaternalChildRecord) -> Unit = { editingId = it.id; draftId = it.id }
    val openDelete: (MaternalChildRecord) -> Unit = { deletingId = it.id; deleteError = null }
    val id = draftId
    if (snapshot != null && id != null && (editingId == null || editing != null)) {
        MaternalEntryForm(pregnancy, profileName, latestAge, editing?.payload, latestMeasure, firstKind, day,
            closeDraft) { payload ->
            vm.tracking.saveMaternalRecord(target, id, editing?.revision, payload).onSuccess {
                if (!pregnancy) day = recordDay(payload)
            }
        }
        return
    }
    val title = stringResource(if (pregnancy) R.string.g3_pregnancy else R.string.g3_baby_journal)
    JournalPage(
        header = { JournalBack(back, title, centered = true) },
        darkGlow = pregnancy,
        footer = if (!pregnancy && snapshot != null && !snapshot.fromCache) {
            { JournalAction(stringResource(R.string.g3_baby_add), { start(BabyCareKind.FEEDING) }, leading = Icons.Outlined.Add) }
        } else null,
    ) {
        val state = records
        when {
            snapshot == null -> when (state) {
                is UiState.Error -> {
                    JournalNotice(stringResource(state.messageResId ?: R.string.g3_record_not_set), error = true)
                    JournalAction(stringResource(R.string.action_retry), { reload++ }, secondary = true)
                }
                UiState.Loading -> JournalNotice(stringResource(R.string.state_loading))
                else -> JournalNotice(stringResource(R.string.g3_no_record))
            }
            pregnancy -> PregnancyList(
                profileName, visible, snapshot.fromCache, add = { start(BabyCareKind.FEEDING) },
                edit = openEdit, delete = openDelete,
            )
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    MaternalHero(profileName, latestAge ?: stringResource(R.string.g3_baby_journal))
                    val entries = visible.filter { recordDay(it.payload) == day }
                        .sortedByDescending { (it.payload as? BabyCareEvent)?.measurementTime ?: it.payload.occurredAt }
                    val formatted = G3DateNumeric(day * DAY_MILLIS, compact = true, utc = true)
                    val label = when (day) {
                        today -> stringResource(R.string.g3_baby_today, formatted)
                        today - 1 -> stringResource(R.string.g3_baby_yesterday, formatted)
                        else -> formatted
                    }
                    val context = LocalContext.current
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallMaternalAction(Icons.Outlined.Event, stringResource(R.string.g3_baby_date), size = 44, corner = 16) {
                            pickJournalDay(context, day) { day = it }
                        }
                        Column(Modifier.weight(1f).padding(start = 4.dp)) {
                            JournalText(label, 17, FontWeight.SemiBold, line = 22)
                            JournalText(stringResource(R.string.g3_baby_event_count, entries.size), 13, color = JournalColors.secondary, line = 18)
                        }
                        SmallMaternalAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.g3_baby_previous_day), size = 40, corner = 16) { day-- }
                        SmallMaternalAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.g3_baby_next_day), size = 40, corner = 16) { day++ }
                    }
                    if (snapshot.fromCache) JournalNotice(stringResource(R.string.g3_baby_offline), stringResource(R.string.g3_baby_offline_detail))
                    if (entries.isEmpty()) {
                        MaternalEmpty(Icons.Outlined.ChildCare, stringResource(R.string.g3_baby_empty), stringResource(R.string.g3_baby_empty_detail))
                    }
                    if (entries.isNotEmpty()) {
                        JournalCard(padding = 0, gap = 0) {
                            entries.forEachIndexed { index, record ->
                                if (index > 0) HorizontalDivider(color = JournalColors.line)
                                BabyRecordRow(record, snapshot.fromCache, { openEdit(record) }, { openDelete(record) })
                            }
                        }
                        val earlier = visible.filter { recordDay(it.payload) < day }.groupBy { recordDay(it.payload) }
                            .toSortedMap(compareByDescending { it })
                        earlier.entries.take(1).forEach { (date, older) ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                JournalText(G3DateNumeric(date * DAY_MILLIS, compact = true, utc = true), 16, FontWeight.SemiBold)
                                JournalText(stringResource(R.string.g3_baby_event_count, older.size), 13, color = JournalColors.secondary)
                            }
                            JournalCard(padding = 0, gap = 0) {
                                older.forEachIndexed { index, record ->
                                    if (index > 0) HorizontalDivider(color = JournalColors.line)
                                    BabyRecordRow(record, snapshot.fromCache, { openEdit(record) }, { openDelete(record) })
                                }
                            }
                            }
                        }
                    }
                    openGrowth?.let { WhoLink(it) }
                }
            }
        }
    }
    visible.firstOrNull { it.id == deletingId }?.let { record ->
        Dialog(
            onDismissRequest = { if (!deleting) deletingId = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp), contentAlignment = Alignment.Center) {
                JournalCard(Modifier.widthIn(max = 356.dp), radius = 26, padding = 24, gap = 12) {
                    val milestone = record.payload as? Pregnancy
                    val title = if (milestone != null) stringResource(R.string.g3_pregnancy_delete_week, milestone.gestationalWeek)
                        else stringResource(R.string.g3_baby_delete_title)
                    val hint = if (milestone != null) stringResource(R.string.g3_pregnancy_delete_hint,
                        G3DateNumeric(milestone.occurredAt), profileName) else stringResource(R.string.g3_record_delete_hint)
                    JournalText(title, 20, FontWeight.Bold, line = 26)
                    JournalText(hint, 14, color = JournalColors.secondary, line = 20)
                    deleteError?.let { JournalNotice(stringResource(it), error = true) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically) {
                        CompactMaternalButton(stringResource(android.R.string.cancel), enabled = !deleting) { deletingId = null }
                        JournalAction(stringResource(if (milestone != null) R.string.g3_pregnancy_confirm_delete else R.string.g3_record_delete_confirm), {
                            deleting = true
                            scope.launch {
                                vm.tracking.deleteMaternalRecord(target, record.id, record.revision)
                                    .onSuccess { deletingId = null }.onFailure { deleteError = g3LiveError(it) }
                                deleting = false
                            }
                        }, modifier = Modifier.widthIn(min = 104.dp), enabled = !deleting, destructive = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PregnancyList(
    name: String,
    records: List<MaternalChildRecord>,
    cached: Boolean,
    add: () -> Unit,
    edit: (MaternalChildRecord) -> Unit,
    delete: (MaternalChildRecord) -> Unit,
) {
    val last = records.firstOrNull()?.payload as? Pregnancy
    val nextVisit = records.mapNotNull { (it.payload as Pregnancy).visitAt }.filter { it >= System.currentTimeMillis() }.minOrNull()
    val milestones = remember { BringIntoViewRequester() }
    val appointments = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MaternalHero(name, stringResource(R.string.g3_pregnancy_profile), last)
        JournalCard(padding = 12, radius = 22) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PregnancyShortcut(R.string.g3_pregnancy_shortcut, Icons.Outlined.FavoriteBorder, primary = true) {
                    scope.launch { milestones.bringIntoView() }
                }
                PregnancyShortcut(R.string.g3_marker_visit, Icons.Outlined.Event) {
                    scope.launch { if (last != null) appointments.bringIntoView() else milestones.bringIntoView() }
                }
                if (!cached) PregnancyShortcut(R.string.g3_pregnancy_add, Icons.Outlined.Add, onClick = add)
            }
        }
        if (cached) JournalNotice(stringResource(R.string.g3_baby_offline), stringResource(R.string.g3_baby_offline_detail))
        if (last != null) {
            Row(Modifier.bringIntoViewRequester(appointments), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                JournalCard(Modifier.weight(1f).heightIn(min = 88.dp), padding = 12, gap = 4, radius = 14) {
                    JournalText(stringResource(R.string.g3_pregnancy_next_visit), 12, color = JournalColors.secondary, line = 16)
                    JournalText(nextVisit?.let { stringResource(R.string.g3_date_time, G3DateNumeric(it, compact = true), G3Time(it)) }
                        ?: stringResource(R.string.g3_record_not_set), 17, FontWeight.SemiBold, line = 22)
                    if (nextVisit != null) JournalText(stringResource(R.string.g3_pregnancy_scheduled_visit),
                        13, color = JournalColors.secondary, line = 18)
                }
                JournalCard(Modifier.weight(1f).heightIn(min = 88.dp), padding = 12, gap = 4, radius = 14) {
                    JournalText(stringResource(R.string.g3_mother_weight), 12, color = JournalColors.secondary, line = 16)
                    JournalText(last.weightKg?.let { stringResource(R.string.g3_value_unit, G3Number(it), stringResource(R.string.g3_unit_kg)) }
                        ?: stringResource(R.string.g3_record_not_set), 17, FontWeight.SemiBold, line = 22)
                    if (last.weightKg != null) JournalText(stringResource(R.string.g3_pregnancy_recorded_date,
                        G3DateNumeric(last.occurredAt, compact = true)), 13, color = JournalColors.secondary, line = 18)
                }
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).bringIntoViewRequester(milestones),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            JournalText(stringResource(R.string.g3_pregnancy_timeline), 20, FontWeight.Bold, line = 26)
            if (!cached) CompactMaternalButton(stringResource(R.string.g3_pregnancy_add_short), primary = true, onClick = add)
        }
        if (records.isEmpty()) MaternalEmpty(Icons.Outlined.FavoriteBorder, stringResource(R.string.g3_pregnancy_empty),
            stringResource(R.string.g3_pregnancy_empty_detail))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            records.forEach { record ->
                val pregnancy = record.payload as Pregnancy
                JournalCard(padding = 12, radius = 16, gap = 4) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        JournalText(recordLabel(pregnancy), 17, FontWeight.SemiBold, modifier = Modifier.weight(1f), line = 22)
                        JournalText(stringResource(R.string.g3_date_time, G3DateNumeric(pregnancy.occurredAt), G3Time(pregnancy.occurredAt)),
                            12, color = JournalColors.secondary, line = 16)
                    }
                    val weight = pregnancy.weightKg?.let { stringResource(R.string.g3_value_unit, G3Number(it), stringResource(R.string.g3_unit_kg)) }
                    val visit = pregnancy.visitAt?.let { stringResource(R.string.g3_pregnancy_visit_value, G3DateNumeric(it), G3Time(it)) }
                    JournalText(listOfNotNull(weight, visit).joinToString(" · ").ifEmpty { stringResource(R.string.g3_record_not_set) },
                        14, color = JournalColors.secondary, line = 18)
                    if (!cached) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            CompactMaternalButton(stringResource(R.string.g3_record_edit_short)) { edit(record) }
                            CompactMaternalButton(stringResource(R.string.g3_record_delete_confirm), destructive = true) { delete(record) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactMaternalButton(label: String, enabled: Boolean = true, primary: Boolean = false,
    destructive: Boolean = false, onClick: () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Surface(onClick, Modifier.defaultMinSize(minWidth = if (primary) 96.dp else 60.dp, minHeight = 40.dp),
            enabled = enabled, shape = CircleShape, color = if (primary) JournalColors.brand else JournalColors.card,
            border = if (primary) null else BorderStroke(1.dp, JournalColors.line)) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                JournalText(label, 14, FontWeight.SemiBold,
                    if (destructive) JournalColors.danger else if (primary) Color.White else JournalColors.ink, line = 20)
            }
        }
    }
}

@Composable
private fun RowScope.PregnancyShortcut(label: Int, icon: ImageVector, primary: Boolean = false, onClick: () -> Unit) {
    Surface(onClick, modifier = Modifier.weight(1f), color = Color.Transparent, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.heightIn(min = 70.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(48.dp).background(if (primary) JournalColors.brand else JournalColors.tealSoft,
                RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = if (primary) Color.White else JournalColors.teal)
            }
            JournalText(stringResource(label), 12, FontWeight.Medium, line = 16)
        }
    }
}

@Composable
private fun BabyRecordRow(record: MaternalChildRecord, cached: Boolean, edit: () -> Unit, delete: () -> Unit) {
    val event = record.payload as BabyCareEvent
    val detail = listOfNotNull(
        event.durationMinutes?.let { stringResource(R.string.g3_minutes, it) },
        event.diaperCondition?.let { stringResource(it.label) },
        event.measurement?.let { reading -> stringResource(R.string.g3_value_unit, G3Number(reading.weightKg), stringResource(R.string.g3_unit_kg))
            .plus(" · ").plus(stringResource(R.string.g3_value_unit, G3Number(reading.lengthOrHeightCm), stringResource(R.string.g3_unit_cm))) },
        event.note,
    )
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(JournalColors.tealSoft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(event.kind.icon, null, Modifier.size(22.dp), tint = JournalColors.teal)
        }
        Column(Modifier.weight(1f)) {
            JournalText(recordLabel(event), 16, FontWeight.SemiBold)
            if (detail.isNotEmpty()) JournalText(detail.joinToString(" · "), 13, color = JournalColors.secondary)
        }
        val time = event.measurementTime ?: event.occurredAt.takeIf { event.measurement == null }
        time?.let { JournalText(G3Time(it), 13, FontWeight.SemiBold, JournalColors.secondary) }
        if (!cached) RecordActions(edit, delete)
    }
}

@Composable
private fun RecordActions(edit: () -> Unit, delete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton({ menu = true }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.g3_record_options), tint = JournalColors.secondary)
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.g3_record_edit)) }, { menu = false; edit() })
            DropdownMenuItem({ Text(stringResource(R.string.g3_record_delete)) }, { menu = false; delete() })
        }
    }
}

@Composable
internal fun RowScope.MaternalShortcut(label: Int, icon: ImageVector, highlighted: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit) {
    Surface(onClick, Modifier.weight(1f), enabled = enabled,
        color = if (JournalColors.dark && highlighted) Color(0xFF194441) else JournalColors.tealSoft, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.heightIn(min = 58.dp).padding(top = 9.dp, bottom = 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, Modifier.size(19.dp), tint = JournalColors.teal)
            JournalText(stringResource(label), 12, FontWeight.Medium,
                if (highlighted) JournalColors.teal else JournalColors.ink, line = 16)
        }
    }
}

@Composable
internal fun SmallMaternalAction(icon: ImageVector, label: String, size: Int = 48, corner: Int? = null, onClick: () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Surface(onClick, Modifier.size(size.dp), color = JournalColors.card,
            shape = corner?.let { RoundedCornerShape(it.dp) } ?: CircleShape) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, label, Modifier.size(22.dp), tint = JournalColors.secondary)
            }
        }
    }
}

@Composable
internal fun MaternalHero(name: String, detail: String, pregnancy: Pregnancy? = null) {
    val ivory = Color(0xFFF5F5F7)
    val white = Color.White
    Column(
        Modifier.fillMaxWidth().heightIn(min = if (pregnancy == null) 80.dp else 202.dp)
            .clip(RoundedCornerShape(if (pregnancy == null) 20.dp else 26.dp)).drawWithCache {
            val base = if (pregnancy == null) Brush.horizontalGradient(listOf(Color(0xFF0B1624), Color(0xFF006B6D)))
                else Brush.verticalGradient(listOf(Color(0xFF0B1020), Color(0xFF162B38)))
            val light = Brush.radialGradient(listOf(Color(0xA5008C8B), Color.Transparent),
                center = Offset(size.width * .92f, size.height * .12f), radius = size.width * .68f)
            val warm = Brush.radialGradient(listOf(Color(0x46FDDCAB), Color.Transparent),
                center = Offset(size.width * .64f, size.height), radius = size.width * .55f)
            onDrawBehind {
                drawRect(base)
                drawRect(light)
                drawRect(warm)
                repeat(13) { index ->
                    val y = size.height * index / 12f
                    val line = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, y)
                        cubicTo(size.width * .35f, y - 36.dp.toPx(), size.width * .48f, y + 36.dp.toPx(), size.width * .72f, y)
                        cubicTo(size.width * .84f, y - 18.dp.toPx(), size.width * .93f, y - 22.dp.toPx(), size.width, y - 11.dp.toPx())
                    }
                    drawPath(line, Color.White.copy(alpha = .095f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
            }
        }.padding(horizontal = if (pregnancy == null) 16.dp else 20.dp, vertical = if (pregnancy == null) 16.dp else 20.dp),
        verticalArrangement = if (pregnancy == null) Arrangement.Top else Arrangement.SpaceBetween,
    ) {
        if (pregnancy == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(Color(0xFF006B6D), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(24.dp), tint = white)
                }
                Column(Modifier.weight(1f)) {
                    JournalText(name, 20, FontWeight.Bold, white)
                    JournalText(detail, 13, color = ivory)
                }
                JournalText("Glueck", 17, FontWeight.SemiBold, white)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                JournalText("Glueck", 17, FontWeight.SemiBold, white)
                JournalTag(stringResource(R.string.g3_pregnancy_period, when (pregnancy.gestationalWeek) {
                    in 0..13 -> 1
                    in 14..27 -> 2
                    else -> 3
                }), Color.White.copy(alpha = .16f), white)
            }
            Column(Modifier.heightIn(min = 74.dp), verticalArrangement = Arrangement.Center) {
                JournalText(detail, 14, color = ivory)
                JournalText(recordLabel(pregnancy), 28, FontWeight.Bold, white)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                JournalText(name, 15, FontWeight.SemiBold, white, Modifier.weight(1f))
                JournalText(G3DateNumeric(pregnancy.occurredAt), 13, color = ivory)
            }
        }
    }
}

@Composable
internal fun WhoLink(onClick: () -> Unit) {
    Surface(onClick, Modifier.fillMaxWidth(), color = JournalColors.card, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.heightIn(min = 68.dp).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(JournalColors.tealSoft, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.ShowChart, null, Modifier.size(24.dp), tint = JournalColors.teal)
            }
            Column(Modifier.weight(1f)) {
                JournalText(stringResource(R.string.g3_baby_who), 15, FontWeight.SemiBold, JournalColors.teal)
                JournalText(stringResource(R.string.g3_baby_who_hint), 13, color = JournalColors.secondary)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = JournalColors.teal)
        }
    }
}

@Composable
internal fun MaternalEmpty(icon: ImageVector, title: String, details: String) {
    JournalCard(padding = 20, gap = 12) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(32.dp), tint = JournalColors.teal)
            JournalText(title, 17, FontWeight.SemiBold)
            Text(details, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = JournalColors.secondary)
        }
    }
}

@Composable
private fun VaccinationTimeline(
    target: G3Target,
    vm: TrackingDetailsViewModel,
    name: String,
    back: () -> Unit,
    openVaccination: () -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    val doses by remember(target, reload) { vm.sources.vaccinationDoses(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val state = doses
    val allowed = state is UiState.Success
    val denied = (state as? UiState.Error)?.messageResId == R.string.g3_permission
    JournalPage(
        header = { JournalBack(back, stringResource(R.string.g3_growth_dashboard_title), buttonSize = 44) },
        footer = if (allowed) {
            { JournalAction(stringResource(R.string.g3_dose_open), openVaccination,
                pill = false, trailing = Icons.AutoMirrored.Rounded.KeyboardArrowRight) }
        } else null,
        footerBottom = 38,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    JournalText(stringResource(R.string.g3_vaccines), 32, FontWeight.Bold, modifier = Modifier.weight(1f), line = 38)
                    JournalTag(stringResource(R.string.g3_vaccine_read_only), JournalColors.tealSoft, JournalColors.teal)
                }
                JournalText(if (denied) stringResource(R.string.g3_vaccine_profile) else name,
                    16, color = JournalColors.secondary, line = 24)
            }
            when (state) {
                UiState.Loading -> JournalCard(Modifier.heightIn(min = 259.dp), padding = 16, gap = 12, radius = 24) {
                    JournalText(stringResource(R.string.g3_vaccine_loading), 17, FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp), line = 22)
                    JournalText(stringResource(R.string.g3_vaccine_loading_person, name), color = JournalColors.secondary, line = 20)
                    repeat(3) {
                        HorizontalDivider(color = JournalColors.line)
                        Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Box(Modifier.size(150.dp, 12.dp).background(JournalColors.muted, CircleShape))
                                Box(Modifier.size(105.dp, 10.dp).background(JournalColors.muted, CircleShape))
                            }
                            Box(Modifier.size(60.dp, 24.dp).background(JournalColors.tealSoft, CircleShape))
                        }
                    }
                }
                is UiState.Success -> {
                    val entries = state.data
                    if (entries.isEmpty()) VaccinationState(Icons.Outlined.Vaccines, stringResource(R.string.g3_vaccine_empty),
                        stringResource(R.string.g3_vaccine_empty_detail), JournalColors.tealSoft, JournalColors.teal)
                    val grouped = entries.partition { it.status == VaccinationDoseStatus.PLANNED }
                    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        if (grouped.first.isNotEmpty()) VaccinationGroup(stringResource(R.string.g3_vaccine_plans), grouped.first)
                        if (grouped.second.isNotEmpty()) VaccinationGroup(stringResource(R.string.g3_vaccine_records),
                            grouped.second.sortedByDescending { it.atEpochMillis ?: Long.MIN_VALUE })
                    }
                }
                is UiState.Error -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (denied) {
                        VaccinationState(Icons.Outlined.Lock, stringResource(R.string.g3_vaccine_forbidden),
                            stringResource(R.string.g3_vaccine_forbidden_detail), JournalColors.violetSoft, JournalColors.violet)
                    } else {
                        VaccinationState(Icons.Outlined.ErrorOutline, stringResource(R.string.g3_vaccine_error),
                            stringResource(R.string.g3_vaccine_error_detail), JournalColors.dangerSoft, JournalColors.danger)
                        Surface({ reload++ }, Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            color = JournalColors.tealSoft, shape = RoundedCornerShape(14.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp), tint = JournalColors.teal)
                                JournalText(stringResource(R.string.action_retry), 14, FontWeight.SemiBold, JournalColors.teal, line = 20)
                            }
                        }
                    }
                }
                UiState.Empty -> VaccinationState(Icons.Outlined.Vaccines, stringResource(R.string.g3_vaccine_empty),
                    stringResource(R.string.g3_vaccine_empty_detail), JournalColors.tealSoft, JournalColors.teal)
            }
        }
    }
}

@Composable
private fun VaccinationState(icon: ImageVector, title: String, message: String, fill: Color, ink: Color) {
    JournalCard(Modifier.heightIn(min = 174.dp), padding = 16, gap = 12, radius = 24) {
        Box(Modifier.padding(top = 4.dp).size(44.dp).background(fill, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = ink)
        }
        JournalText(title, 20, FontWeight.Bold, line = 26)
        JournalText(message, 14, color = JournalColors.secondary, line = 20)
    }
}

@Composable
private fun VaccinationGroup(title: String, doses: List<VaccinationDose>) {
    JournalCard(padding = 16, gap = 12) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(4.dp, 16.dp).background(JournalColors.teal, CircleShape))
            JournalText(title, 17, FontWeight.SemiBold, JournalColors.teal, line = 22)
        }
        doses.forEachIndexed { index, dose ->
            if (index > 0) HorizontalDivider(color = JournalColors.line)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    JournalText(dose.name, 15, FontWeight.SemiBold, line = 20)
                    val date = dose.atEpochMillis?.let {
                        stringResource(if (dose.status == VaccinationDoseStatus.COMPLETED) R.string.g3_vaccine_actual_date
                            else R.string.g3_vaccine_planned_date, G3DateNumeric(it, compact = true))
                    }
                    JournalText(date ?: stringResource(R.string.g3_dose_undated), 13,
                        color = if (date == null) JournalColors.warning else JournalColors.secondary, line = 18)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (dose.status) {
                        VaccinationDoseStatus.PLANNED -> JournalTag(stringResource(R.string.g3_dose_planned), JournalColors.tealSoft, JournalColors.teal)
                        VaccinationDoseStatus.COMPLETED -> JournalTag(stringResource(R.string.g3_dose_completed), JournalColors.greenSoft, JournalColors.green)
                        VaccinationDoseStatus.CANCELED -> JournalTag(stringResource(R.string.g3_dose_canceled))
                    }
                    if (dose.duplicateReviewPending) JournalTag(stringResource(R.string.g3_vaccine_duplicate_short), JournalColors.warningSoft, JournalColors.warning)
                    if (dose.status == VaccinationDoseStatus.COMPLETED && !dose.hasCertificate) {
                        JournalTag(stringResource(R.string.g3_dose_no_certificate), JournalColors.warningSoft, JournalColors.warning)
                    }
                }
            }
        }
    }
}

@Composable
private fun recordLabel(payload: MaternalChildPayload): String = when (payload) {
    is Pregnancy -> stringResource(R.string.g3_pregnancy_week_value, payload.gestationalWeek)
    is BabyCareEvent -> stringResource(payload.kind.label)
}

private fun recordDay(payload: MaternalChildPayload): Long =
    (payload as? BabyCareEvent)?.measurement?.measuredDay ?: journalLocalDay(payload.occurredAt)

internal val BabyCareKind.label: Int get() = when (this) {
    BabyCareKind.FEEDING -> R.string.g3_baby_feeding
    BabyCareKind.DIAPER -> R.string.g3_baby_diaper
    BabyCareKind.SLEEP -> R.string.g3_baby_sleep
    BabyCareKind.CHILD_MEASUREMENT -> R.string.g3_baby_measurement_short
}

internal val BabyCareKind.icon: ImageVector get() = when (this) {
    BabyCareKind.FEEDING -> Icons.Outlined.Restaurant
    BabyCareKind.DIAPER -> Icons.Outlined.ChildCare
    BabyCareKind.SLEEP -> Icons.Outlined.Bedtime
    BabyCareKind.CHILD_MEASUREMENT -> Icons.Outlined.Straighten
}

internal val DiaperCondition.label: Int get() = when (this) {
    DiaperCondition.WET -> R.string.g3_baby_wet
    DiaperCondition.SOILED -> R.string.g3_baby_soiled
    DiaperCondition.MIXED -> R.string.g3_baby_mixed
}
