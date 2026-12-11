package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.UiStateHost
import com.glueck.app.features.g3_tracking_chat.data.VisitGroup
import com.glueck.app.features.g3_tracking_chat.data.VisitPreview
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.viewmodel.VisitViewModel

@Composable
internal fun VisitRoute(profileId: String, visitId: String, back: () -> Unit, vm: VisitViewModel) {
    LaunchedEffect(profileId, visitId) { vm.open(profileId, visitId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    G3Page(stringResource(R.string.g3_visit), back) {
        G3Section(stringResource(R.string.g3_report_options)) {
            G3Choices(listOf(7, 14), { it == period }, { stringResource(R.string.g3_n_days, it) }, vm::setPeriod)
            G3Choices(VisitGroup.entries, { it in groups }, { stringResource(it.label) }, vm::toggle)
        }
        UiStateHost(state, vm::reload) { ReportPreview(it) }
    }
}

@Composable
private fun ReportPreview(preview: VisitPreview) {
    val spacing = GlueckTheme.spacing
    G3Section(stringResource(R.string.g3_pdf_preview)) {
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(stringResource(R.string.g3_follow_up), style = MaterialTheme.typography.titleLarge)
                    G3Note(stringResource(R.string.g3_appointment_on, G3Date(preview.summary.scheduledAtEpochMillis)))
                    G3Note(stringResource(R.string.g3_range, G3Date(preview.from), G3Date(preview.until - DAY_MILLIS)))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (preview.entries.isEmpty()) {
                    G3Empty(stringResource(R.string.g3_report_empty))
                }
                for (entry in preview.entries) {
                    val label = when (entry.source.sourceId) {
                        "health-log-weight-01" -> stringResource(R.string.g3_weight)
                        "health-log-walk-01" -> stringResource(R.string.g3_walking)
                        "health-log-sleep-01" -> stringResource(R.string.g3_sleep)
                        else -> entry.label
                    }
                    val unit = when (entry.unit) {
                        "h" -> stringResource(R.string.g3_unit_hours)
                        "min" -> stringResource(R.string.g3_unit_minutes)
                        else -> entry.unit.orEmpty()
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            G3Note(stringResource(R.string.g3_report_source, G3Date(entry.occurredAtEpochMillis)))
                        }
                        val value = entry.recordedValue.toDoubleOrNull()?.let { G3Number(it) } ?: entry.recordedValue
                        Text(stringResource(R.string.g3_value_unit, value, unit), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        G3Note(stringResource(R.string.g3_pdf_preview_note))
    }
}
