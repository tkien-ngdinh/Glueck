package com.glueck.app.features.g1_profile_comms.ui.offline

import com.glueck.app.core.ui.GlueckSwitch
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.model.OfflinePack
import com.glueck.app.features.g1_profile_comms.model.OfflinePackRepository
import com.glueck.app.features.g1_profile_comms.model.PackItemStatus
import com.glueck.app.features.g1_profile_comms.model.PackStatus
import com.glueck.app.features.g1_profile_comms.ui.common.ownerName
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.ConfirmDialog
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaCard
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.PillButton
import com.glueck.app.features.g1_profile_comms.ui.common.PillStyle
import com.glueck.app.features.g1_profile_comms.ui.common.RingBadge
import com.glueck.app.features.g1_profile_comms.ui.common.SparkleCard
import com.glueck.app.features.g1_profile_comms.ui.common.ToggleRow
import com.glueck.app.features.g1_profile_comms.ui.common.demoText
import com.glueck.app.features.g1_profile_comms.ui.common.figmaText
import com.glueck.app.features.g1_profile_comms.ui.common.heroMesh
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import com.glueck.app.features.g1_profile_comms.ui.profile.documentTypeRes
import java.text.SimpleDateFormat
import java.util.Date

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OfflinePackRoute(
    onBack: () -> Unit,
    viewModel: OfflinePackViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val includeSummary by viewModel.includeSummary.collectAsStateWithLifecycle()
    val preparing by viewModel.preparingSummary.collectAsStateWithLifecycle()
    val opened by viewModel.opened.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val simulateLabel = stringResource(R.string.g1_s19_sim_fail)
    var confirmDelete by remember { mutableStateOf(false) }
    var showItems by rememberSaveable { mutableStateOf(false) }
    var showSources by rememberSaveable { mutableStateOf(false) }

    val content = (state as? UiState.Success)?.data
    val pack = content?.pack
    val ready = pack?.status == PackStatus.READY
    val canPrepare = packFileCount(selected, includeSummary) in 1..OfflinePackRepository.MAX_FILES

    FigmaPage(
        footer = {
            if (content != null) {
                Gap(16)
                if (pack != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton(
                            stringResource(R.string.g1f_s19_details),
                            { showSources = !showSources },
                            style = PillStyle.Outline,
                            height = 54.dp,
                            modifier = Modifier.weight(149f),
                        )
                        PillButton(
                            stringResource(R.string.g1f_s19_open_pack),
                            { showItems = !showItems },
                            height = 54.dp,
                            enabled = pack.verifiedCount > 0,
                            modifier = Modifier.weight(221f),
                        )
                    }
                } else if (content.sourcesError == null) {
                    PillButton(
                        stringResource(R.string.g1_s19_prepare),
                        viewModel::createPack,
                        modifier = Modifier.fillMaxWidth(),
                        height = 54.dp,
                        enabled = canPrepare,
                        loading = preparing,
                    )
                }
            }
        },
    ) {
        // The ready frame has no back button; every other state needs a visible way out.
        if (!ready) BackButton(onBack)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            // The badge starts at y=86 on the frame, whether or not the back button is there.
            Gap(if (ready) 34 else 0)
            RingBadge(
                R.drawable.ic_g1_check,
                { heroMesh() },
                iconSize = 40.dp,
                outer = if (isDarkTheme) Color(0xFF078A89).copy(alpha = 0.08f) else Color(0xFFF5FAFF),
                inner = if (isDarkTheme) Color(0xFF078A89).copy(alpha = 0.14f) else Color(0xFFF5FAFF),
            )
            Gap(23)
            Text(
                text = stringResource(titleRes(pack)),
                style = figmaText(28, FontWeight.Bold, -0.87f),
                textAlign = TextAlign.Center,
                // FAKE demo only, out of the layout: long-press the title to fail the next download.
                modifier = Modifier
                    .semantics { heading() }
                    .then(
                        if (viewModel.canSimulate) {
                            Modifier.combinedClickable(
                                onClick = {},
                                onLongClickLabel = simulateLabel,
                                onLongClick = viewModel::failNextDownload,
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
            Gap(7)
            Row(horizontalArrangement = Arrangement.spacedBy(46.dp)) {
                Text(
                    stringResource(R.string.g1f_s19_subtitle),
                    style = figmaText(15, FontWeight.Normal, -0.32f),
                    color = GlueckTheme.colors.textMuted,
                )
                if (pack != null) {
                    Text(
                        stringResource(R.string.g1f_s19_count, pack.items.size),
                        style = figmaText(15, FontWeight.Bold, -0.36f),
                    )
                }
            }
        }
        Gap(20)
        Notice(message)
        G1StateHost(state, viewModel::retry, R.string.g1_s19_empty) { data ->
            val current = data.pack
            if (current == null) {
                SourceList(data, selected, includeSummary, preparing, viewModel)
            } else {
                // One child, so the host's own 12dp spacing does not add to the frame's 18dp.
                Column {
                    SummaryCard(current, ownerName(viewModel.owner))
                    Gap(18)
                    SparkleCard(
                        title = stringResource(R.string.g1f_s19_offline_title),
                        body = stringResource(R.string.g1f_s19_offline_body),
                        titleSize = 15,
                        titleTracking = -0.32f,
                        bodyColor = GlueckTheme.colors.textMuted,
                        trailing = {
                            val description = stringResource(R.string.g1_s19_delete)
                            // Turning it off removes the copy from this device, after a confirmation.
                            GlueckSwitch(
                                checked = current.status == PackStatus.READY,
                                onCheckedChange = { confirmDelete = true },
                                modifier = Modifier
                                    .size(width = 44.dp, height = 26.dp)
                                    .semantics { contentDescription = description },
                            )
                        },
                    )
                }
            }
        }
        val replacement = content?.replacement
        val resumable = replacement ?: pack?.takeIf { it.status == PackStatus.INCOMPLETE }
        if (resumable != null && resumable.status == PackStatus.INCOMPLETE) {
            Gap(12)
            PillButton(
                stringResource(R.string.g1_s19_resume),
                viewModel::resume,
                style = PillStyle.Inverse,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (replacement != null) {
            Gap(8)
            BodyText(stringResource(R.string.g1_s19_replacement), muted = true)
        }
        if (pack != null && showItems) {
            Gap(12)
            ItemList(pack, viewModel)
        }
        if (content != null && pack != null && showSources) {
            Gap(12)
            BodyText(stringResource(R.string.g1_s19_choose_new), muted = true)
            Gap(8)
            SourceList(content, selected, includeSummary, preparing, viewModel)
            if (content.sourcesError == null) {
                Gap(8)
                PillButton(
                    stringResource(R.string.g1_s19_prepare),
                    viewModel::createPack,
                    style = PillStyle.Inverse,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = canPrepare && pack.status != PackStatus.DOWNLOADING,
                    loading = preparing,
                )
            }
            TextButton(onClick = { confirmDelete = true }) {
                Text(stringResource(R.string.g1_s19_delete), color = GlueckTheme.colors.danger)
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

private fun titleRes(pack: OfflinePack?) = when (pack?.status) {
    null -> GlueckScreen.S19OfflinePacks.titleRes
    PackStatus.DOWNLOADING -> R.string.g1_s19_status_downloading
    PackStatus.INCOMPLETE -> R.string.g1_s19_status_incomplete
    PackStatus.READY -> R.string.g1f_s19_saved
    PackStatus.STALE -> R.string.g1_s19_status_stale
}

@Composable
private fun SummaryCard(pack: OfflinePack, ownerName: String) {
    val locale = LocalConfiguration.current.locales[0]
    val created = SimpleDateFormat("dd/MM · HH:mm", locale).format(Date(pack.createdAtEpochMillis))
    val verified = pack.verifiedCount == pack.items.size
    FigmaCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp)) {
        SummaryRow(stringResource(R.string.g1f_s19_row_profile), ownerName)
        SummaryRow(
            stringResource(R.string.g1f_s19_row_integrity),
            if (verified) {
                stringResource(R.string.g1f_s19_verified)
            } else {
                "${pack.verifiedCount}/${pack.items.size}"
            },
            valueColor = if (verified) {
                if (isDarkTheme) Color(0xFF75E0A7) else Color(0xFF067647)
            } else {
                GlueckTheme.colors.warning
            },
        )
        SummaryRow(stringResource(R.string.g1f_s19_row_size), formatSize(pack.totalBytes))
        SummaryRow(stringResource(R.string.g1f_s19_row_created), created)
    }
}

private fun formatSize(bytes: Long) = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}

@Composable
private fun SummaryRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) {},
    ) {
        Text(label, style = figmaText(14, FontWeight.Normal, -0.5f), color = GlueckTheme.colors.textMuted)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = figmaText(14, FontWeight.SemiBold, -0.25f),
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SourceList(
    content: OfflinePackContent,
    selected: Set<String>,
    includeSummary: Boolean,
    preparing: Boolean,
    viewModel: OfflinePackViewModel,
) {
    val sourcesError = content.sourcesError
    FigmaCard {
        if (sourcesError != null) {
            BodyText(stringResource(R.string.g1_s19_sources_unavailable))
            BodyText(stringResource(sourcesError), muted = true)
            TextButton(onClick = viewModel::retry) { Text(stringResource(R.string.action_retry)) }
            return@FigmaCard
        }
        ToggleRow(
            label = stringResource(R.string.g1_s19_include_summary),
            checked = includeSummary,
            // The switch must not drop a summary that is on its way to the pack.
            onCheckedChange = { if (!preparing) viewModel.setIncludeSummary(it) },
        )
        BodyText(
            stringResource(if (preparing) R.string.g1_s19_summary_preparing else R.string.g1_s19_include_summary_body),
            muted = true,
        )
        Gap(12)
        BodyText(
            stringResource(if (content.documents.isEmpty()) R.string.g1_s19_empty else R.string.g1_s19_choose),
            muted = true,
        )
        content.documents.forEach { document ->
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
        Gap(8)
        val selectedBytes = content.documents.filter { it.documentId in selected }.sumOf { it.sizeBytes }
        BodyText(
            stringResource(
                if (includeSummary) R.string.g1_s19_selection_with_summary else R.string.g1_s19_selection,
                selected.size,
                selectedBytes,
            ),
        )
        if (packFileCount(selected, includeSummary) > OfflinePackRepository.MAX_FILES) {
            Text(
                stringResource(R.string.g1_s19_too_many),
                style = figmaText(13, FontWeight.Medium, -0.3f),
                color = GlueckTheme.colors.danger,
            )
        }
        BodyText(stringResource(R.string.g1_s19_excluded), muted = true)
    }
}

@Composable
private fun ItemList(pack: OfflinePack, viewModel: OfflinePackViewModel) {
    FigmaCard {
        pack.items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    androidx.compose.foundation.layout.Column {
                        Text(demoText(item.documentId, item.title), style = figmaText(15, FontWeight.SemiBold, -0.35f))
                        BodyText(
                            stringResource(
                                when (item.status) {
                                    PackItemStatus.PENDING -> R.string.g1_s19_item_pending
                                    PackItemStatus.DOWNLOADING -> R.string.g1_s19_item_downloading
                                    PackItemStatus.VERIFIED -> R.string.g1_s19_item_verified
                                    PackItemStatus.FAILED -> R.string.g1_s19_item_failed
                                },
                            ),
                            muted = true,
                        )
                    }
                }
                if (item.status == PackItemStatus.VERIFIED) {
                    PillButton(
                        stringResource(R.string.g1_s19_open),
                        { viewModel.open(item) },
                        style = PillStyle.Outline,
                        height = 36.dp,
                        textSize = 13,
                    )
                }
            }
        }
    }
}
