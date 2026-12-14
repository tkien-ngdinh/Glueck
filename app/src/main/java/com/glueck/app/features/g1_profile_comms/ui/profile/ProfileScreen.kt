package com.glueck.app.features.g1_profile_comms.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.CardColumn
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.G1Screen
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.SectionTitle
import com.glueck.app.features.g1_profile_comms.ui.common.TextDialog
import com.glueck.app.features.g1_profile_comms.ui.common.accountName
import com.glueck.app.features.g1_profile_comms.ui.common.demoText
import com.glueck.app.features.g1_profile_comms.ui.common.formatTime

@Composable
fun ProfileRoute(
    onBack: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val evidence by viewModel.evidence.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    G1Screen(titleRes = GlueckScreen.S01ProfileTimeline.titleRes, onBack = onBack) {
        Notice(message)
        G1StateHost(state, viewModel::retry, R.string.g1_s01_empty) { content ->
            if (content.profiles.size > 1) {
                ActionRow {
                    content.profiles.forEach {
                        ChoiceChip(demoText(it.profileId, it.displayName), it.profileId == content.profile.profileId) {
                            viewModel.selectProfile(it.profileId)
                        }
                    }
                }
            }

            CardColumn {
                SectionTitle(R.string.g1_s01_basics)
                BodyText(demoText(content.profile.profileId, content.profile.displayName))
                content.profile.birthYear?.let { BodyText(stringResource(R.string.g1_s01_birth_year, it)) }
                BodyText(
                    stringResource(
                        R.string.g1_revision_by,
                        content.profile.revision,
                        accountName(content.profile.updatedByAccountId),
                        formatTime(content.profile.updatedAtEpochMillis),
                    ),
                    muted = true,
                )
            }

            SectionTitle(R.string.g1_s01_history)
            if (content.history.isEmpty()) BodyText(stringResource(R.string.g1_s01_history_empty), muted = true)
            content.history.forEach { entry ->
                HistoryCard(entry) { viewModel.openEvidence(it, entry.draft.sourceDocument?.revision) }
            }

            CardColumn {
                SectionTitle(R.string.g1_s01_declare)
                ActionRow {
                    HealthHistoryKind.entries.forEach {
                        ChoiceChip(stringResource(kindRes(it)), form.kind == it) { viewModel.editForm(kind = it) }
                    }
                }
                GlueckTextField(
                    value = form.text,
                    onValueChange = { viewModel.editForm(text = it) },
                    label = stringResource(R.string.g1_s01_declare_label),
                    singleLine = false,
                    enabled = !form.saving,
                )
                GlueckButton(
                    text = stringResource(R.string.g1_save),
                    onClick = viewModel::addHistory,
                    enabled = form.text.isNotBlank(),
                    loading = form.saving,
                )
            }

            SectionTitle(R.string.g1_s01_documents)
            if (content.documents.isEmpty()) BodyText(stringResource(R.string.g1_s01_documents_empty), muted = true)
            content.documents.forEach { document ->
                CardColumn {
                    BodyText(demoText(document.documentId, document.title))
                    GlueckStatusBadge(stringResource(documentTypeRes(document.type)))
                    BodyText(
                        stringResource(
                            R.string.g1_revision_by,
                            document.revision,
                            accountName(document.recordedByAccountId),
                            formatTime(document.recordedAtEpochMillis),
                        ),
                        muted = true,
                    )
                    GlueckButton(
                        text = stringResource(R.string.g1_s01_open_evidence),
                        onClick = { viewModel.openEvidence(document.documentId) },
                        variant = GlueckButtonVariant.Secondary,
                    )
                }
            }

            SectionTitle(R.string.g1_s01_timeline)
            if (!content.timelineAvailable) {
                BodyText(stringResource(R.string.g1_s01_timeline_unavailable), muted = true)
            } else if (content.timeline.isEmpty()) {
                BodyText(stringResource(R.string.g1_s01_timeline_empty), muted = true)
            }
            content.timeline.forEach { item ->
                CardColumn {
                    val sourceId = item.event.source.sourceId
                    BodyText(item.event.summary?.let { demoText(sourceId, it) } ?: sourceId)
                    BodyText(
                        stringResource(
                            R.string.g1_by_at,
                            accountName(item.publishedByAccountId),
                            formatTime(item.event.timestampUtcEpochMillis),
                        ),
                        muted = true,
                    )
                }
            }
            DisclaimerBanner()
        }
    }

    evidence?.let { view ->
        TextDialog(
            title = demoText(view.document.documentId, view.document.title),
            lines = listOf(
                view.text?.let { demoText(view.document.documentId, it) }
                    ?: stringResource(R.string.g1_no_preview, view.document.mimeType),
                stringResource(
                    R.string.g1_revision_by,
                    view.document.revision,
                    accountName(view.document.recordedByAccountId),
                    formatTime(view.document.recordedAtEpochMillis),
                ),
                stringResource(R.string.g1_checksum, view.document.checksumSha256.take(16)),
            ),
            onDismiss = viewModel::closeEvidence,
        )
    }
}

@Composable
private fun HistoryCard(entry: HealthHistoryEntry, onOpenEvidence: (String) -> Unit) {
    val draft = entry.draft
    CardColumn {
        ActionRow {
            GlueckStatusBadge(stringResource(kindRes(draft.kind)))
            GlueckStatusBadge(
                text = stringResource(
                    if (draft.sourceKind == RecordSourceKind.FROM_DOCUMENT) {
                        R.string.g1_s01_source_document
                    } else {
                        R.string.g1_s01_source_declared
                    },
                ),
                tone = GlueckBadgeTone.Neutral,
            )
            if (!draft.isActive) {
                GlueckStatusBadge(stringResource(R.string.g1_s01_inactive), tone = GlueckBadgeTone.Warning)
            }
        }
        BodyText(demoText(draft.entryId, draft.text))
        BodyText(
            stringResource(
                R.string.g1_revision_by,
                entry.revision,
                accountName(entry.recordedByAccountId),
                formatTime(entry.recordedAtEpochMillis),
            ),
            muted = true,
        )
        draft.sourceDocument?.let { source ->
            GlueckButton(
                text = stringResource(R.string.g1_s01_open_evidence),
                onClick = { onOpenEvidence(source.documentId) },
                variant = GlueckButtonVariant.Secondary,
            )
        }
    }
}

private fun kindRes(kind: HealthHistoryKind) = when (kind) {
    HealthHistoryKind.ALLERGY -> R.string.g1_kind_allergy
    HealthHistoryKind.CONDITION -> R.string.g1_kind_condition
    HealthHistoryKind.SURGERY -> R.string.g1_kind_surgery
    HealthHistoryKind.FAMILY_HISTORY -> R.string.g1_kind_family
    HealthHistoryKind.OTHER -> R.string.g1_kind_other
}

internal fun documentTypeRes(type: DocumentType) = when (type) {
    DocumentType.PRESCRIPTION -> R.string.g1_doc_prescription
    DocumentType.PURCHASE_RECEIPT -> R.string.g1_doc_receipt
    DocumentType.VACCINATION_CERTIFICATE -> R.string.g1_doc_vaccination
    DocumentType.VISIT_NOTE -> R.string.g1_doc_visit_note
    DocumentType.VISIT_REPORT_PDF -> R.string.g1_doc_visit_report
    DocumentType.CHAT_MEDIA -> R.string.g1_doc_chat_media
    DocumentType.ASSET_CONDITION_PHOTO -> R.string.g1_doc_asset_photo
    DocumentType.OTHER -> R.string.g1_doc_other
}
