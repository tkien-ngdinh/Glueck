package com.glueck.app.features.g1_profile_comms.ui.offline

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.features.g1_profile_comms.model.OfflinePack
import com.glueck.app.features.g1_profile_comms.model.PackItemStatus
import com.glueck.app.features.g1_profile_comms.model.PackStatus
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.CardColumn
import com.glueck.app.features.g1_profile_comms.ui.common.ConfirmDialog
import com.glueck.app.features.g1_profile_comms.ui.common.DemoPanel
import com.glueck.app.features.g1_profile_comms.ui.common.G1Screen
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.SectionTitle
import com.glueck.app.features.g1_profile_comms.ui.common.ToggleRow
import com.glueck.app.features.g1_profile_comms.ui.common.demoText
import com.glueck.app.features.g1_profile_comms.ui.common.formatTime
import com.glueck.app.features.g1_profile_comms.ui.profile.documentTypeRes

@Composable
fun OfflinePackRoute(
    onBack: () -> Unit,
    viewModel: OfflinePackViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val opened by viewModel.opened.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    G1Screen(titleRes = GlueckScreen.S19OfflinePacks.titleRes, onBack = onBack) {
        Notice(message)
        G1StateHost(state, viewModel::retry, R.string.g1_s19_empty) { content ->
            val replacement = content.replacement
            content.pack?.let {
                // While a newer pack is being built, Resume acts on that one, so it sits on its card.
                PackCard(it, viewModel, R.string.g1_s19_pack, showResume = replacement == null, showDelete = true) {
                    confirmDelete = true
                }
            }
            replacement?.let {
                PackCard(it, viewModel, R.string.g1_s19_replacement, showResume = true, showDelete = false) {}
            }

            val sourcesError = content.sourcesError
            if (sourcesError != null) {
                CardColumn {
                    BodyText(stringResource(R.string.g1_s19_sources_unavailable))
                    BodyText(stringResource(sourcesError), muted = true)
                    GlueckButton(
                        text = stringResource(R.string.action_retry),
                        onClick = viewModel::retry,
                        variant = GlueckButtonVariant.Secondary,
                    )
                }
            } else {
                SectionTitle(if (content.pack == null) R.string.g1_s19_choose else R.string.g1_s19_choose_new)
                content.documents.forEach { document ->
                    CardColumn {
                        ToggleRow(
                            label = demoText(document.documentId, document.title),
                            checked = document.documentId in selected,
                            onCheckedChange = { viewModel.toggle(document.documentId) },
                        )
                        BodyText(
                            stringResource(
                                R.string.g1_s19_document_info,
                                stringResource(documentTypeRes(document.type)),
                                document.revision,
                                document.sizeBytes,
                            ),
                            muted = true,
                        )
                    }
                }
                val selectedBytes = content.documents.filter { it.documentId in selected }.sumOf { it.sizeBytes }
                BodyText(stringResource(R.string.g1_s19_selection, selected.size, selectedBytes))
                BodyText(stringResource(R.string.g1_s19_excluded), muted = true)
                GlueckButton(
                    text = stringResource(R.string.g1_s19_prepare),
                    onClick = viewModel::createPack,
                    enabled = selected.isNotEmpty() && content.pack?.status != PackStatus.DOWNLOADING,
                )
            }

            if (viewModel.canSimulate) {
                DemoPanel {
                    GlueckButton(
                        text = stringResource(R.string.g1_s19_sim_fail),
                        onClick = viewModel::failNextDownload,
                        variant = GlueckButtonVariant.Secondary,
                    )
                }
            }
        }
    }

    opened?.let { view ->
        PackItemDialog(
            view = view,
            lines = listOf(
                stringResource(R.string.g1_s19_snapshot_note, view.item.revision),
                stringResource(R.string.g1_checksum, view.item.checksumSha256.take(16)),
            ),
            onDismiss = viewModel::close,
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            titleRes = R.string.g1_s19_delete,
            text = stringResource(R.string.g1_s19_delete_body),
            confirmRes = R.string.g1_delete,
            onConfirm = {
                confirmDelete = false
                viewModel.deletePack()
            },
            onDismiss = { confirmDelete = false },
            danger = true,
        )
    }
}

@Composable
private fun PackCard(
    pack: OfflinePack,
    viewModel: OfflinePackViewModel,
    @StringRes title: Int,
    showResume: Boolean,
    showDelete: Boolean,
    onDelete: () -> Unit,
) {
    CardColumn {
        SectionTitle(title)
        GlueckStatusBadge(
            text = stringResource(
                when (pack.status) {
                    PackStatus.DOWNLOADING -> R.string.g1_s19_status_downloading
                    PackStatus.INCOMPLETE -> R.string.g1_s19_status_incomplete
                    PackStatus.READY -> R.string.g1_s19_status_ready
                    PackStatus.STALE -> R.string.g1_s19_status_stale
                },
            ),
            tone = when (pack.status) {
                PackStatus.DOWNLOADING -> GlueckBadgeTone.Info
                PackStatus.INCOMPLETE -> GlueckBadgeTone.Danger
                PackStatus.READY -> GlueckBadgeTone.Success
                PackStatus.STALE -> GlueckBadgeTone.Warning
            },
        )
        BodyText(stringResource(R.string.g1_s19_snapshot_at, formatTime(pack.createdAtEpochMillis)))
        BodyText(
            stringResource(R.string.g1_s19_progress, pack.verifiedCount, pack.items.size, pack.totalBytes),
            muted = true,
        )
        pack.items.forEach { item ->
            BodyText(demoText(item.documentId, item.title))
            ActionRow {
                GlueckStatusBadge(
                    text = stringResource(
                        when (item.status) {
                            PackItemStatus.PENDING -> R.string.g1_s19_item_pending
                            PackItemStatus.DOWNLOADING -> R.string.g1_s19_item_downloading
                            PackItemStatus.VERIFIED -> R.string.g1_s19_item_verified
                            PackItemStatus.FAILED -> R.string.g1_s19_item_failed
                        },
                    ),
                    tone = when (item.status) {
                        PackItemStatus.VERIFIED -> GlueckBadgeTone.Success
                        PackItemStatus.FAILED -> GlueckBadgeTone.Danger
                        else -> GlueckBadgeTone.Neutral
                    },
                )
            }
            if (item.status == PackItemStatus.VERIFIED) {
                GlueckButton(
                    text = stringResource(R.string.g1_s19_open),
                    onClick = { viewModel.open(item) },
                    variant = GlueckButtonVariant.Secondary,
                )
            }
        }
        ActionRow {
            if (showResume && pack.status == PackStatus.INCOMPLETE) {
                GlueckButton(text = stringResource(R.string.g1_s19_resume), onClick = viewModel::resume)
            }
            if (showDelete) {
                GlueckButton(
                    text = stringResource(R.string.g1_s19_delete),
                    onClick = onDelete,
                    variant = GlueckButtonVariant.Danger,
                )
            }
        }
    }
}
