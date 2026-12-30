package com.glueck.app.features.g1_profile_comms.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.DocumentPreview
import com.glueck.app.features.g1_profile_comms.ui.common.accountName
import com.glueck.app.features.g1_profile_comms.ui.common.demoText
import com.glueck.app.features.g1_profile_comms.ui.common.formatTime
import java.util.Calendar
import java.util.TimeZone

@Composable
fun EvidenceDialog(view: EvidenceView, onDismiss: () -> Unit) {
    val document = view.document
    val title = demoText(document.documentId, document.title)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                if (view.text != null) {
                    Text(demoText(document.documentId, view.text), style = MaterialTheme.typography.bodyMedium)
                } else {
                    DocumentPreview(document.mimeType, view.bytes, title)
                }
                Text(
                    stringResource(
                        R.string.g1_revision_by,
                        document.revision,
                        accountName(document.recordedByAccountId),
                        formatTime(document.recordedAtEpochMillis),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    stringResource(R.string.g1_checksum, document.checksumSha256.take(16)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { GlueckButton(text = stringResource(R.string.action_close), onClick = onDismiss) },
    )
}

/** A history entry at the revision a timeline event names, with its evidence when it has one. */
@Composable
fun HistoryDialog(entry: HealthHistoryEntry, onOpenSource: (DocumentRevisionRef) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.g1_s01_history)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                Text(demoText(entry.draft.entryId, entry.draft.text), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(
                        R.string.g1_revision_by,
                        entry.revision,
                        accountName(entry.recordedByAccountId),
                        formatTime(entry.recordedAtEpochMillis),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                entry.draft.sourceDocument?.let { source ->
                    TextButton(onClick = { onOpenSource(source) }) {
                        Text(stringResource(R.string.g1_s01_open_evidence))
                    }
                }
            }
        },
        confirmButton = { GlueckButton(text = stringResource(R.string.action_close), onClick = onDismiss) },
    )
}

@Composable
private fun FormDialog(
    title: String,
    error: Int?,
    saving: Boolean,
    canSave: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                content()
                error?.let { Text(stringResource(it), color = GlueckTheme.colors.danger) }
            }
        },
        confirmButton = {
            GlueckButton(text = stringResource(R.string.g1_save), onClick = onSave, enabled = canSave, loading = saving)
        },
        dismissButton = {
            GlueckButton(
                text = stringResource(R.string.g1_cancel),
                onClick = onDismiss,
                enabled = !saving,
                variant = GlueckButtonVariant.Secondary,
            )
        },
    )
}

@Composable
fun ProfileEditDialog(edit: ProfileEdit, viewModel: ProfileViewModel) {
    FormDialog(
        title = stringResource(R.string.g1_s01_edit_profile),
        error = edit.error,
        saving = edit.saving,
        canSave = edit.name.isNotBlank(),
        onSave = viewModel::saveProfile,
        onDismiss = viewModel::closeProfileEdit,
    ) {
        GlueckTextField(
            value = edit.name,
            onValueChange = { viewModel.editProfile(name = it) },
            label = stringResource(R.string.g1_s01_name_label),
            enabled = !edit.saving,
        )
        GlueckTextField(
            value = edit.birthYear,
            onValueChange = { viewModel.editProfile(birthYear = it) },
            label = stringResource(R.string.g1_s01_birth_year_label),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            enabled = !edit.saving,
        )
    }
}

@Composable
fun UploadDialog(form: UploadForm, viewModel: ProfileViewModel) {
    FormDialog(
        title = stringResource(R.string.g1_s01_add_document),
        error = form.error,
        saving = form.saving,
        canSave = form.title.isNotBlank(),
        onSave = viewModel::saveUpload,
        onDismiss = viewModel::dismissUpload,
    ) {
        DocumentPreview(form.file.mimeType, form.file.bytes, form.title)
        if (form.saving) Text(stringResource(R.string.g1_s01_uploading), style = MaterialTheme.typography.bodySmall)
        if (form.resuming) Text(stringResource(R.string.g1_s01_upload_resuming), style = MaterialTheme.typography.bodySmall)
        GlueckTextField(
            value = form.title,
            onValueChange = { viewModel.editUpload(title = it) },
            label = stringResource(R.string.g1_s01_title_label),
            enabled = !form.saving && !form.resuming,
        )
        ActionRow {
            form.types.forEach {
                ChoiceChip(stringResource(documentTypeRes(it)), form.type == it) { viewModel.editUpload(type = it) }
            }
        }
    }
}

/** Picks a date range and returns it as local-time bounds: [from, day after the last day). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRangeDialog(onPicked: (from: Long, until: Long) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDateRangePickerState()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    val start = state.selectedStartDateMillis ?: return@TextButton
                    val end = state.selectedEndDateMillis ?: start
                    onPicked(localMidnight(start, 0), localMidnight(end, 1))
                },
            ) { Text(stringResource(R.string.g1_s01_filter_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.g1_cancel)) } },
    ) {
        DateRangePicker(state = state, modifier = Modifier.weight(1f).padding(top = 8.dp))
    }
}

/** The picker reports days as UTC midnights; the timeline is filtered by the device's days. */
internal fun localMidnight(utcMidnight: Long, plusDays: Int, zone: TimeZone = TimeZone.getDefault()): Long {
    val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMidnight }
    return Calendar.getInstance(zone).apply {
        clear()
        set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH))
        add(Calendar.DAY_OF_MONTH, plusDays)
    }.timeInMillis
}
