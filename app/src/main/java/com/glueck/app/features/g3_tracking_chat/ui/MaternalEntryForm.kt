package com.glueck.app.features.g3_tracking_chat.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.features.g3_tracking_chat.data.*
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.launch

@Composable
internal fun MaternalEntryForm(
    pregnancy: Boolean,
    profileName: String,
    age: String?,
    previous: MaternalChildPayload?,
    latestMeasure: GrowthMeasurement?,
    startKind: BabyCareKind,
    selectedDay: Long,
    back: () -> Unit,
    save: suspend (MaternalChildPayload) -> Result<Unit>,
) {
    val oldPregnancy = previous as? Pregnancy
    val oldEvent = previous as? BabyCareEvent
    val priorMeasure = oldEvent?.measurement
    val defaultTime = remember {
        val now = System.currentTimeMillis()
        if (pregnancy) now else journalTimeOnDay(selectedDay, now)
    }
    var enteredAt by rememberSaveable {
        mutableLongStateOf(oldEvent?.measurementTime ?: if (priorMeasure != null) {
            journalTimeOnDay(priorMeasure.measuredDay, defaultTime)
        } else previous?.occurredAt ?: defaultTime)
    }
    var week by rememberSaveable { mutableStateOf(oldPregnancy?.gestationalWeek?.toString().orEmpty()) }
    var visit by rememberSaveable { mutableStateOf(oldPregnancy?.visitAt) }
    var weight by rememberSaveable { mutableStateOf((oldPregnancy?.weightKg ?: priorMeasure?.weightKg).inputText()) }
    var height by rememberSaveable { mutableStateOf(priorMeasure?.lengthOrHeightCm.inputText()) }
    var birthDay by rememberSaveable { mutableStateOf((priorMeasure ?: latestMeasure)?.birthDay) }
    var sex by rememberSaveable { mutableStateOf((priorMeasure ?: latestMeasure)?.sex) }
    var position by rememberSaveable { mutableStateOf(priorMeasure?.position) }
    var kind by rememberSaveable { mutableStateOf(oldEvent?.kind ?: startKind) }
    var duration by rememberSaveable { mutableStateOf(oldEvent?.durationMinutes?.toString().orEmpty()) }
    var note by rememberSaveable { mutableStateOf(oldEvent?.note.orEmpty()) }
    var condition by rememberSaveable { mutableStateOf(oldEvent?.diaperCondition) }
    var error by remember { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }
    var who by rememberSaveable { mutableStateOf(false) }
    var showReferenceInputs by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val exit = { if (!working) back() }
    val editing = previous != null
    val invalid = error == R.string.g3_invalid_reading
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Number)
    val decimals = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val context = LocalContext.current
    val day = journalLocalDay(enteredAt)
    val saveLabel = when {
        working -> R.string.g3_saving
        error != null && !invalid -> R.string.g3_retry_save
        pregnancy -> R.string.g3_pregnancy_save
        else -> R.string.g3_baby_save
    }
    BackHandler(onBack = exit)

    JournalPage(
        header = {
            JournalBack(exit, stringResource(when {
                pregnancy -> R.string.g3_pregnancy
                editing -> R.string.g3_baby_edit
                else -> R.string.g3_baby_add
            }), centered = true, enabled = !working)
        },
        gap = if (pregnancy) 16 else 18,
        footerBottom = if (pregnancy) 32 else 30,
        darkGlow = true,
        footer = {
            JournalAction(stringResource(saveLabel), {
                val kg = weight.trim().replace(',', '.').toDoubleOrNull()
                val cm = height.trim().replace(',', '.').toDoubleOrNull()
                val gestation = week.trim().toIntOrNull()
                val minutes = duration.trim().toIntOrNull()
                val memo = note.trim().takeIf(String::isNotBlank)
                val draft = when {
                    pregnancy && gestation != null &&
                        (gestation in 1..42 || gestation == oldPregnancy?.gestationalWeek) && (weight.isBlank() || kg != null) ->
                        Pregnancy(enteredAt, gestation, visit, kg)
                    pregnancy -> null
                    kind == BabyCareKind.CHILD_MEASUREMENT && kg != null && cm != null && day <= journalLocalDay(System.currentTimeMillis()) -> {
                        val growth = GrowthMeasurement(birthDay, day, sex, kg, cm, position)
                        BabyCareEvent(day * DAY_MILLIS, kind, measurement = growth, measurementTime = enteredAt)
                    }
                    kind == BabyCareKind.CHILD_MEASUREMENT -> null
                    kind == BabyCareKind.DIAPER -> BabyCareEvent(enteredAt, kind, note = memo, diaperCondition = condition)
                    duration.isBlank() || minutes != null -> BabyCareEvent(enteredAt, kind, minutes, note = memo)
                    else -> null
                }
                if (draft?.isValid() != true) {
                    error = R.string.g3_invalid_reading
                } else {
                    working = true
                    error = null
                    scope.launch {
                        save(draft).onSuccess { back() }.onFailure { error = g3LiveError(it) }
                        working = false
                    }
                }
            }, enabled = !working)
        },
        gap = 10,
    ) {
        if (pregnancy) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            JournalHeading(stringResource(if (editing) R.string.g3_pregnancy_edit_title else R.string.g3_pregnancy_add_title),
                profileName, 28, gap = 4, descriptionLine = 20)
            JournalCard(
                color = if (JournalColors.dark) JournalColors.card else JournalColors.tealSoft,
                radius = 12,
                padding = 12,
            ) {
                JournalText(stringResource(R.string.g3_pregnancy_required), 13, color = JournalColors.teal, line = 18)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            JournalField(stringResource(R.string.g3_pregnancy_week), week, { week = it; error = null },
                suffix = stringResource(R.string.g3_pregnancy_weeks_unit), hint = stringResource(R.string.g3_pregnancy_weeks_help),
                isError = invalid && week.toIntOrNull() !in 1..42, enabled = !working, options = numbers,
                pill = true, placeholder = stringResource(R.string.g3_week_example))
            MaternalDateTime(stringResource(R.string.g3_record_time_input), enteredAt, !working, change = { enteredAt = it; error = null })
            MaternalDateTime(stringResource(R.string.g3_pregnancy_visit_input), visit, !working, clear = { visit = null },
                change = { visit = it; error = null })
            JournalField(stringResource(R.string.g3_pregnancy_weight), weight, { weight = it; error = null },
                suffix = stringResource(R.string.g3_unit_kg), hint = stringResource(R.string.g3_pregnancy_weight_help),
                enabled = !working, options = decimals, pill = true, placeholder = stringResource(R.string.g3_weight_example))
            }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(Modifier.heightIn(min = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(22.dp), tint = JournalColors.secondary)
                JournalText(if (age == null) profileName else "$profileName · $age", 14, FontWeight.SemiBold, JournalColors.secondary)
            }
            val heading = when (kind) {
                BabyCareKind.FEEDING -> R.string.g3_baby_feeding_title
                BabyCareKind.DIAPER -> R.string.g3_baby_diaper_title
                BabyCareKind.SLEEP -> R.string.g3_baby_sleep_title
                BabyCareKind.CHILD_MEASUREMENT -> R.string.g3_baby_measurement_title
            }
            JournalHeading(stringResource(heading), stringResource(R.string.g3_baby_form_detail, profileName),
                28, gap = 4, descriptionLine = 20)
            MaternalOptions(
                stringResource(R.string.g3_baby_kind), BabyCareKind.entries, kind, !working && !editing,
                { option -> stringResource(if (option == BabyCareKind.DIAPER) R.string.g3_baby_diaper_short else option.label) },
            ) { kind = it; error = null }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                JournalSelect(stringResource(R.string.g3_baby_date), G3DateNumeric(enteredAt, compact = true), {
                    pickJournalDay(context, day) { selected ->
                        enteredAt = journalTimeOnDay(selected, enteredAt)
                        error = null
                    }
                }, Modifier.weight(1f), enabled = !working, pill = true, showArrow = false, labelGap = 6)
                JournalSelect(stringResource(if (kind == BabyCareKind.SLEEP) R.string.g3_baby_sleep_time else R.string.g3_baby_time),
                    G3Time(enteredAt), {
                        pickJournalTime(context, enteredAt) { picked ->
                            enteredAt = picked
                            error = null
                        }
                    }, Modifier.weight(1f), enabled = !working, pill = true, showArrow = false, labelGap = 6)
            }
            when (kind) {
                BabyCareKind.FEEDING, BabyCareKind.SLEEP -> JournalField(stringResource(R.string.g3_baby_duration), duration,
                    { duration = it; error = null }, enabled = !working, options = numbers, isError = invalid)
                BabyCareKind.DIAPER -> MaternalOptions(
                    stringResource(R.string.g3_baby_diaper_state), DiaperCondition.entries, condition, !working,
                    { stringResource(it.label) },
                ) { condition = it }
                BabyCareKind.CHILD_MEASUREMENT -> {
                    JournalField(stringResource(R.string.g3_baby_weight_label), weight, { weight = it; error = null },
                        enabled = !working, options = decimals, isError = invalid)
                    JournalField(stringResource(R.string.g3_baby_height_label), height, { height = it; error = null },
                        enabled = !working, options = decimals, isError = invalid)
                    WhoLink { who = true }
                }
            }
            if (kind != BabyCareKind.CHILD_MEASUREMENT) {
                JournalField(stringResource(R.string.g3_baby_notes), note, { if (it.length <= 500) note = it },
                    enabled = !working, pill = true, placeholder = stringResource(R.string.g3_baby_notes_hint))
            } else {
                TextButton({ showReferenceInputs = !showReferenceInputs }, enabled = !working) {
                    Text(stringResource(R.string.g3_growth_reference))
                }
                if (showReferenceInputs) {
                    JournalSelect(stringResource(R.string.g3_growth_birth_date),
                        birthDay?.let { G3DateNumeric(it * DAY_MILLIS, utc = true) } ?: stringResource(R.string.g3_record_not_set), {
                            pickJournalDay(context, birthDay ?: day) { birthDay = it }
                        }, enabled = !working)
                    MaternalChoice(stringResource(R.string.g3_growth_child_type),
                        sex?.let { stringResource(it.maternalLabel) } ?: stringResource(R.string.g3_record_not_set),
                        GrowthSex.entries, { stringResource(it.maternalLabel) }, working, { sex = it })
                    MaternalChoice(stringResource(R.string.g3_growth_measure_position),
                        position?.let { stringResource(it.maternalLabel) } ?: stringResource(R.string.g3_record_not_set),
                        MeasurementPosition.entries, { stringResource(it.maternalLabel) }, working, { position = it })
                }
            }
            }
        }
        error?.let { JournalNotice(stringResource(it), error = true) }
    }
    if (who) {
        AlertDialog(onDismissRequest = { who = false }, title = { Text(stringResource(R.string.g3_baby_who)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalText(stringResource(R.string.g3_growth_who_chart_note), color = JournalColors.secondary)
                    latestMeasure?.let { GrowthChart(listOf(it), it, GrowthMetric.WEIGHT) }
                        ?: JournalText(stringResource(R.string.g3_no_record))
                }
            },
            confirmButton = { TextButton({ who = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
private fun <T> MaternalOptions(
    title: String,
    options: List<T>,
    selected: T?,
    enabled: Boolean,
    label: @Composable (T) -> String,
    choose: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        JournalText(title, 14, FontWeight.SemiBold, JournalColors.secondary, line = 20)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { choice ->
                val active = choice == selected
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(active, enabled = enabled, role = Role.RadioButton, onClick = { choose(choice) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        Modifier.fillMaxWidth(), shape = CircleShape,
                        color = if (active) JournalColors.brand else JournalColors.card,
                        border = if (active) null else BorderStroke(1.dp, JournalColors.line),
                    ) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 11.dp),
                            contentAlignment = Alignment.Center) {
                            JournalText(label(choice), 14, FontWeight.SemiBold,
                                if (active) androidx.compose.ui.graphics.Color.White else JournalColors.secondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> MaternalChoice(
    title: String,
    value: String,
    choices: List<T>,
    label: @Composable (T) -> String,
    disabled: Boolean,
    pick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        JournalSelect(title, value, { open = true }, enabled = !disabled)
        DropdownMenu(open, { open = false }) {
            choices.forEach {
                DropdownMenuItem({ Text(label(it)) }, { pick(it); open = false })
            }
        }
    }
}

@Composable
private fun MaternalDateTime(label: String, initial: Long?, enabled: Boolean, clear: (() -> Unit)? = null,
    change: (Long) -> Unit) {
    val context = LocalContext.current
    val now = initial ?: System.currentTimeMillis()
    Column {
        JournalSelect(label, initial?.let { stringResource(R.string.g3_date_time, G3DateNumeric(it), G3Time(it)) }
            ?: stringResource(R.string.g3_select_date), {
            pickJournalDay(context, journalLocalDay(now)) { day ->
                pickJournalTime(context, journalTimeOnDay(day, now), change)
            }
        }, enabled = enabled, pill = true, showArrow = false)
        if (clear != null && initial != null) TextButton(clear, enabled = enabled) {
            Text(stringResource(R.string.g3_clear_date))
        }
    }
}

internal fun journalLocalDay(at: Long): Long = Math.floorDiv(at + TimeZone.getDefault().getOffset(at), DAY_MILLIS)

internal fun journalDayCalendar(day: Long): Calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
    timeInMillis = day * DAY_MILLIS
}

internal fun journalTimeOnDay(day: Long, clock: Long): Long {
    val date = journalDayCalendar(day)
    return Calendar.getInstance().apply {
        timeInMillis = clock
        set(date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH))
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

internal fun pickJournalDay(context: android.content.Context, day: Long, select: (Long) -> Unit) {
    val date = journalDayCalendar(day)
    DatePickerDialog(context, { _, year, month, number ->
        date.clear()
        date.set(year, month, number)
        select(date.timeInMillis / DAY_MILLIS)
    }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH)).show()
}

private fun pickJournalTime(context: android.content.Context, at: Long, select: (Long) -> Unit) {
    val date = Calendar.getInstance().apply { timeInMillis = at }
    TimePickerDialog(context, { _, hour, minute ->
        date.set(Calendar.HOUR_OF_DAY, hour)
        date.set(Calendar.MINUTE, minute)
        date.set(Calendar.SECOND, 0)
        date.set(Calendar.MILLISECOND, 0)
        select(date.timeInMillis)
    }, date.get(Calendar.HOUR_OF_DAY), date.get(Calendar.MINUTE), android.text.format.DateFormat.is24HourFormat(context)).show()
}

private val GrowthSex.maternalLabel: Int get() = if (this == GrowthSex.BOYS) R.string.g3_growth_boy else R.string.g3_growth_girl
private val MeasurementPosition.maternalLabel: Int get() =
    if (this == MeasurementPosition.LYING) R.string.g3_growth_lying else R.string.g3_growth_standing
