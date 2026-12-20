package com.glueck.app.features.g3_tracking_chat.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.Vaccines
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.VaccinationDoseStatus
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.BabyCareEvent
import com.glueck.app.features.g3_tracking_chat.data.BabyCareKind
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.MaternalChildPayload
import com.glueck.app.features.g3_tracking_chat.data.MaternalChildRecord
import com.glueck.app.features.g3_tracking_chat.data.Pregnancy
import com.glueck.app.features.g3_tracking_chat.data.g3LiveError
import com.glueck.app.features.g3_tracking_chat.data.isValid
import com.glueck.app.features.g3_tracking_chat.viewmodel.TrackingDetailsViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch

private enum class MaternalSection(val label: Int) {
    GROWTH(R.string.g3_growth_dashboard_title),
    PREGNANCY(R.string.g3_pregnancy),
    BABY(R.string.g3_baby_journal),
    VACCINES(R.string.g3_vaccines),
}

@Composable
internal fun LiveMaternalScreen(
    target: G3Target,
    back: () -> Unit,
    openVaccination: () -> Unit,
    vm: TrackingDetailsViewModel = hiltViewModel(),
) {
    var section by rememberSaveable { mutableStateOf(MaternalSection.GROWTH) }
    val overview = { section = MaternalSection.GROWTH }
    BackHandler(enabled = section != MaternalSection.GROWTH, onBack = overview)
    if (section == MaternalSection.GROWTH) {
        LiveGrowthOverview(target, back) { record ->
            G3QuickActionsCard {
                G3QuickAction(stringResource(R.string.g3_growth_record_action), Icons.Outlined.MedicalServices, primary = true, onClick = record)
                G3QuickAction(stringResource(R.string.g3_pregnancy), Icons.Outlined.FavoriteBorder) { section = MaternalSection.PREGNANCY }
                G3QuickAction(stringResource(R.string.g3_baby_journal), Icons.Outlined.ChildCare) { section = MaternalSection.BABY }
                G3QuickAction(stringResource(R.string.g3_vaccines), Icons.Outlined.Vaccines) { section = MaternalSection.VACCINES }
            }
        }
    } else {
        when (section) {
            MaternalSection.GROWTH -> Unit
            MaternalSection.PREGNANCY -> MaternalRecords(target, pregnancy = true, vm, overview)
            MaternalSection.BABY -> MaternalRecords(target, pregnancy = false, vm, overview, openGrowth = overview)
            MaternalSection.VACCINES -> TrackingStack(stringResource(section.label), overview) {
                VaccinationTimeline(target, vm, openVaccination)
            }
        }
    }
}

@Composable
private fun MaternalRecords(
    target: G3Target, pregnancy: Boolean, vm: TrackingDetailsViewModel, back: () -> Unit,
    openGrowth: (() -> Unit)? = null,
) {
    var reload by remember { mutableIntStateOf(0) }
    val records by remember(target, reload) { vm.tracking.maternalRecords(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    var draftId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val visible = records.items().filter { (it.payload is Pregnancy) == pregnancy }
    val editing = visible.firstOrNull { it.id == editingId }
    val title = stringResource(if (pregnancy) R.string.g3_pregnancy else R.string.g3_baby_journal)

    val id = draftId
    val payload = editing?.payload
    val growth = (payload as? BabyCareEvent)?.measurement
    val hasDraft = records is UiState.Success && id != null && (editingId == null || editing != null)
    if (hasDraft && id != null && growth == null) {
        MaternalEntryForm(pregnancy, payload, { draftId = null }) {
            vm.tracking.saveMaternalRecord(target, id, editing?.revision, it)
        }
        return
    }

    TrackingStack(title, back) {
    ActivityPanel(stringResource(R.string.g3_entries)) {
        if (records is UiState.Success) {
            if (visible.isEmpty()) G3Empty(stringResource(R.string.g3_no_record))
            visible.forEach { record ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MaternalRecordSummary(record)
                Row(horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                    TextButton({ editingId = record.id; draftId = record.id }) {
                        Text(stringResource(R.string.g3_record_edit))
                    }
                    TextButton({ deletingId = record.id; deleteError = null }) {
                        Text(stringResource(R.string.g3_record_delete))
                    }
                }
            }
            GlueckButton(stringResource(R.string.g3_record_add), {
                editingId = null
                draftId = UUID.randomUUID().toString()
            }, Modifier.fillMaxWidth())
            if (openGrowth != null) {
                GlueckButton(stringResource(R.string.g3_add_reading), openGrowth, Modifier.fillMaxWidth(),
                    variant = GlueckButtonVariant.Secondary)
            }
        } else LiveStatus(records) { reload++ }
    }
    }

    if (hasDraft && id != null && growth != null && editing != null) {
            GrowthEntryDialog(growth, { draftId = null }, editing = growth) { reading ->
                val update = BabyCareEvent(reading.measuredDay * DAY_MILLIS, BabyCareKind.CHILD_MEASUREMENT, measurement = reading)
                vm.tracking.saveMaternalRecord(target, id, editing.revision, update)
            }
    }

    visible.firstOrNull { it.id == deletingId }?.let { record ->
        AlertDialog(
            onDismissRequest = { if (!deleting) deletingId = null },
            title = { Text(stringResource(R.string.g3_record_delete)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                    MaternalRecordSummary(record)
                    deleteError?.let { G3Note(stringResource(it)) }
                }
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_record_delete), {
                    deleting = true
                    scope.launch {
                        vm.tracking.deleteMaternalRecord(target, record.id, record.revision)
                            .onSuccess { deletingId = null }.onFailure { deleteError = g3LiveError(it) }
                        deleting = false
                    }
                }, enabled = !deleting, variant = GlueckButtonVariant.Danger)
            },
            dismissButton = { TextButton({ deletingId = null }, enabled = !deleting) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
private fun MaternalRecordSummary(record: MaternalChildRecord) {
    val payload = record.payload
    when (payload) {
        is Pregnancy -> {
            ActivityRow(
                stringResource(R.string.g3_pregnancy_week_value, payload.gestationalWeek),
                stringResource(R.string.g3_date_time, G3Date(payload.occurredAt), G3Time(payload.occurredAt)),
                Icons.Outlined.FavoriteBorder,
            )
            payload.visitAt?.let { G3Note(stringResource(R.string.g3_pregnancy_visit_value, G3Date(it), G3Time(it))) }
            payload.weightKg?.let { G3Note(stringResource(R.string.g3_value_unit, G3Number(it), stringResource(R.string.g3_unit_kg))) }
        }
        is BabyCareEvent -> {
            val detail = if (payload.kind == BabyCareKind.CHILD_MEASUREMENT) G3DateNumeric(payload.occurredAt, utc = true)
                else stringResource(R.string.g3_date_time, G3Date(payload.occurredAt), G3Time(payload.occurredAt))
            ActivityRow(stringResource(payload.kind.label), detail, Icons.Outlined.ChildCare)
            payload.durationMinutes?.let { G3Note(stringResource(R.string.g3_minutes, it)) }
            payload.measurement?.let {
                G3Note(stringResource(R.string.g3_value_unit, G3Number(it.weightKg), stringResource(R.string.g3_unit_kg)))
                G3Note(stringResource(R.string.g3_value_unit, G3Number(it.lengthOrHeightCm), stringResource(R.string.g3_unit_cm)))
            }
        }
    }
}

private val BabyCareKind.label: Int get() = when (this) {
    BabyCareKind.FEEDING -> R.string.g3_baby_feeding
    BabyCareKind.DIAPER -> R.string.g3_baby_diaper
    BabyCareKind.SLEEP -> R.string.g3_baby_sleep
    BabyCareKind.CHILD_MEASUREMENT -> R.string.g3_growth_measurements
}

@Composable
private fun MaternalEntryForm(
    pregnancy: Boolean,
    previous: MaternalChildPayload?,
    dismiss: () -> Unit,
    save: suspend (MaternalChildPayload) -> Result<Unit>,
) {
    val oldPregnancy = previous as? Pregnancy
    val oldEvent = previous as? BabyCareEvent
    var date by rememberSaveable {
        mutableStateOf(maternalDateFormat().format(Date(previous?.occurredAt ?: System.currentTimeMillis())))
    }
    var week by rememberSaveable { mutableStateOf(oldPregnancy?.gestationalWeek?.toString().orEmpty()) }
    var visit by rememberSaveable { mutableStateOf(oldPregnancy?.visitAt?.let { maternalDateFormat().format(Date(it)) }.orEmpty()) }
    var weight by rememberSaveable { mutableStateOf(oldPregnancy?.weightKg.inputText()) }
    var kind by rememberSaveable { mutableStateOf(oldEvent?.kind ?: BabyCareKind.FEEDING) }
    var duration by rememberSaveable { mutableStateOf(oldEvent?.durationMinutes?.toString().orEmpty()) }
    var error by remember { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler { if (!working) dismiss() }
    TrackingStack(
        title = stringResource(if (previous == null) R.string.g3_record_add else R.string.g3_record_edit),
        back = { if (!working) dismiss() },
        footer = {
            GlueckButton(stringResource(R.string.g3_save), {
                val at = parseMaternalDate(date)
                val visitAt = parseMaternalDate(visit)
                val kg = weight.trim().replace(',', '.').toDoubleOrNull()
                val gestation = week.toIntOrNull()
                val minutes = duration.toIntOrNull()
                val draft = when {
                    at == null -> null
                    pregnancy && gestation != null && (visit.isBlank() || visitAt != null) && (weight.isBlank() || kg != null) ->
                        Pregnancy(at, gestation, visitAt, kg)
                    !pregnancy && (kind == BabyCareKind.DIAPER || duration.isBlank() || minutes != null) ->
                        BabyCareEvent(at, kind, if (kind == BabyCareKind.DIAPER) null else minutes)
                    else -> null
                }
                if (draft?.isValid() != true) {
                    error = R.string.g3_invalid_reading
                } else {
                    working = true
                    scope.launch {
                        save(draft).onSuccess { dismiss() }.onFailure { error = g3LiveError(it) }
                        working = false
                    }
                }
            }, Modifier.fillMaxWidth(), enabled = !working, variant = GlueckButtonVariant.Inverse)
        },
    ) {
        ActivityRow(
            stringResource(if (pregnancy) R.string.g3_pregnancy else R.string.g3_baby_journal), "",
            if (pregnancy) Icons.Outlined.FavoriteBorder else Icons.Outlined.ChildCare,
        )
        MaternalDateField(stringResource(R.string.g3_record_time_input), date, { date = it }, working)
        if (pregnancy) {
            GlueckTextField(week, { week = it }, stringResource(R.string.g3_pregnancy_week),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            MaternalDateField(stringResource(R.string.g3_pregnancy_visit_input), visit, { visit = it }, working, optional = true)
            GlueckTextField(weight, { weight = it }, stringResource(R.string.g3_pregnancy_weight),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        } else {
            if (oldEvent == null) ActivityTabs(
                listOf(BabyCareKind.FEEDING, BabyCareKind.DIAPER, BabyCareKind.SLEEP),
                kind, { stringResource(it.label) }, { kind = it },
            )
            if (kind != BabyCareKind.DIAPER) {
                GlueckTextField(duration, { duration = it }, stringResource(R.string.g3_baby_duration),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        }
        error?.let { G3Note(stringResource(it)) }
    }
}

@Composable
private fun MaternalDateField(
    label: String, value: String, setValue: (String) -> Unit, working: Boolean, optional: Boolean = false,
) {
    val context = LocalContext.current
    val instant = parseMaternalDate(value)
    val text = if (instant == null) stringResource(R.string.g3_select_date)
    else stringResource(R.string.g3_date_time, G3Date(instant), G3Time(instant))
    G3Note(label)
    GlueckButton(text, {
        val calendar = Calendar.getInstance().apply { if (instant != null) timeInMillis = instant }
        DatePickerDialog(context, { _, year, month, day ->
            calendar.set(year, month, day)
            TimePickerDialog(context, { _, hour, minute ->
                calendar.set(Calendar.HOUR_OF_DAY, hour)
                calendar.set(Calendar.MINUTE, minute)
                setValue(maternalDateFormat().format(calendar.time))
            }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE),
                android.text.format.DateFormat.is24HourFormat(context)).show()
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
    }, Modifier.fillMaxWidth(), enabled = !working, variant = GlueckButtonVariant.Secondary)
    if (optional && value.isNotBlank()) {
        TextButton({ setValue("") }, enabled = !working) { Text(stringResource(R.string.g3_clear_date)) }
    }
}

private fun maternalDateFormat() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { isLenient = false }

private fun parseMaternalDate(text: String): Long? {
    if (!text.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}"))) return null
    return runCatching { maternalDateFormat().parse(text)?.time }.getOrNull()
}

@Composable
private fun VaccinationTimeline(target: G3Target, vm: TrackingDetailsViewModel, openVaccination: () -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    val doses by remember(target, reload) { vm.sources.vaccinationDoses(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    ActivityPanel(stringResource(R.string.g3_vaccines)) {
        if (doses is UiState.Success) {
            val entries = doses.items()
            if (entries.isEmpty()) G3Empty(stringResource(R.string.g3_no_record))
            entries.forEach { dose ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val status = when (dose.status) {
                    VaccinationDoseStatus.PLANNED -> R.string.g3_dose_planned
                    VaccinationDoseStatus.COMPLETED -> R.string.g3_dose_completed
                    VaccinationDoseStatus.CANCELED -> R.string.g3_dose_canceled
                }
                val date = dose.atEpochMillis?.let { G3Date(it) } ?: stringResource(R.string.g3_dose_undated)
                ActivityRow(dose.name, stringResource(R.string.g3_dose_summary, stringResource(status), date), Icons.Outlined.Vaccines)
                if (dose.duplicateReviewPending) G3Note(stringResource(R.string.g3_dose_duplicate))
                if (dose.status == VaccinationDoseStatus.COMPLETED && !dose.hasCertificate) {
                    G3Note(stringResource(R.string.g3_dose_no_certificate))
                }
            }
            GlueckButton(stringResource(R.string.g3_dose_open), openVaccination, Modifier.fillMaxWidth(), variant = GlueckButtonVariant.Secondary)
        } else LiveStatus(doses) { reload++ }
    }
}
