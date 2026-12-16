package com.glueck.app.features.g2_medication.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import com.glueck.app.R
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.features.g2_medication.data.ChangeKind
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.MedicationChangeSet
import com.glueck.app.features.g2_medication.data.ScheduleLine
import com.glueck.app.features.g2_medication.data.demoDay

@Composable
internal fun PrescriptionTransitionContent(changeSet: MedicationChangeSet) {
    G2Card {
        G2Heading(stringResource(R.string.g2_changeset, changeSet.id))
        G2Detail(stringResource(R.string.g2_old_source, changeSet.previous.prescriptionId, changeSet.previous.revision))
        G2Detail(stringResource(R.string.g2_new_source, changeSet.latest.prescriptionId, changeSet.latest.revision))
        G2Detail(stringResource(R.string.g2_schedule_version, changeSet.scheduleVersion))
    }
    changeSet.lines.forEach { line ->
        G2Card {
            val label = when (line.kind) {
                ChangeKind.KEEP -> R.string.g2_change_keep
                ChangeKind.CHANGE -> R.string.g2_change_adjust
                ChangeKind.STOP -> R.string.g2_change_stop
                ChangeKind.UNCLEAR -> R.string.g2_change_unclear
            }
            GlueckStatusBadge(
                stringResource(label),
                tone = when (line.kind) {
                    ChangeKind.KEEP -> GlueckBadgeTone.Success
                    ChangeKind.CHANGE -> GlueckBadgeTone.Info
                    ChangeKind.STOP, ChangeKind.UNCLEAR -> GlueckBadgeTone.Warning
                },
            )
            G2Detail(stringResource(R.string.g2_old_line, line.old.display()))
            G2Detail(stringResource(R.string.g2_new_line, line.new.display()))
        }
    }
}

@Composable
private fun ScheduleLine?.display(): String {
    if (this == null) return stringResource(R.string.g2_no_line)
    val time = minuteOfDay?.let { g2Time(demoDay(0).timeInMillis + it * 60_000L) }
        ?: stringResource(R.string.g2_time_missing)
    return stringResource(R.string.g2_line_time, product.displayName, time)
}

@Composable
internal fun VaccinationLogContent(
    data: VaccinationScreenData,
    action: G2ActionState,
    onAttach: (String, EvidenceInput) -> Unit,
    retryAttachment: () -> Unit,
    onOpen: (String, com.glueck.app.core.contracts.DocumentRevisionRef) -> Unit = { _, _ -> },
) {
    action.errorRes?.let {
        G2Card {
            G2Feedback(it, error = true)
            G2SecondaryButton(R.string.action_retry, retryAttachment)
        }
    }
    G2Heading(stringResource(R.string.g2_vax_history))
    data.log.records.forEach { record ->
        key(record.id) {
            G2Card {
                GlueckStatusBadge(stringResource(R.string.g2_vax_reported), tone = GlueckBadgeTone.Success)
                G2Heading(record.name)
                G2Detail(stringResource(R.string.g2_vax_date, g2Date(record.date)))
                record.lot?.let { G2Detail(stringResource(R.string.g2_lot, it)) }
                val documents = data.certificates[record.id].orEmpty()
                if (documents.isEmpty()) G2Detail(stringResource(R.string.g2_no_certificate))
                documents.forEach {
                    G2Detail(stringResource(R.string.g2_certificate, it.title))
                    G2SecondaryButton(R.string.g2_open_certificate, {
                        onOpen(record.id, com.glueck.app.core.contracts.DocumentRevisionRef(it.documentId, it.revision))
                    })
                }
                if (data.mayAttach) {
                    G2EvidencePicker(
                        R.string.g2_attach_certificate,
                        onPick = { onAttach(record.id, it) },
                        enabled = action.busyId == null,
                        loading = action.busyId == record.id,
                    )
                }
            }
        }
    }
    if (data.log.planned.isNotEmpty()) G2Heading(stringResource(R.string.g2_vax_appointments))
    data.log.planned.forEach { appointment ->
        G2Card {
            GlueckStatusBadge(stringResource(R.string.g2_vax_planned))
            G2Heading(appointment.name)
            G2Detail(stringResource(R.string.g2_vax_planned_date, g2Date(appointment.date)))
        }
    }
}
