package com.glueck.app.features.g3_tracking_chat.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.UiStateHost
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.ScopeLoadStatus
import com.glueck.app.features.g3_tracking_chat.data.ScopedReportItem
import com.glueck.app.features.g3_tracking_chat.data.VisitDataScope
import com.glueck.app.features.g3_tracking_chat.data.VisitDetail
import com.glueck.app.features.g3_tracking_chat.data.VisitGroup
import com.glueck.app.features.g3_tracking_chat.data.VisitPreview
import com.glueck.app.features.g3_tracking_chat.data.VisitReportBundle
import com.glueck.app.features.g3_tracking_chat.data.VisitStatus
import com.glueck.app.features.g3_tracking_chat.viewmodel.OpenedPdfPreview
import com.glueck.app.features.g3_tracking_chat.viewmodel.VisitViewModel
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun VisitRoute(
    profileId: String,
    visitId: String,
    back: () -> Unit,
    vm: VisitViewModel,
    onOpenC17: () -> Unit = {},
) {
    LaunchedEffect(profileId, visitId) { vm.open(profileId, visitId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val visitsList by vm.visitsList.collectAsStateWithLifecycle()
    val bundle by vm.bundle.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val scopes by vm.scopes.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val statusMessage by vm.statusMessage.collectAsStateWithLifecycle()
    val openedPdf by vm.openedPdf.collectAsStateWithLifecycle()
    val shareUri by vm.shareRequest.collectAsStateWithLifecycle()
    val questionDraft by vm.questionDraft.collectAsStateWithLifecycle()
    val pendingAttachment by vm.pendingAttachment.collectAsStateWithLifecycle()
    val unavailableConfirmScopes by vm.unavailableConfirmScopes.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val shareChooserTitle = stringResource(R.string.g3_visit_share_pdf)
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(shareUri) {
        val uri = shareUri ?: return@LaunchedEffect
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, shareChooserTitle))
        }
        vm.consumeShareRequest()
    }

    G3Page(stringResource(R.string.g3_visit), back) {
        if (visitsList.isNotEmpty()) {
            G3Section(stringResource(R.string.g3_visit_picker)) {
                G3Choices(
                    items = visitsList,
                    selected = { it.visitId == bundle?.visit?.visitId },
                    label = { it.title },
                    onChoose = { vm.selectVisit(it.visitId) },
                )
            }
        }

        GlueckButton(
            text = stringResource(R.string.g3_visit_new),
            onClick = { showCreateDialog = true },
            variant = GlueckButtonVariant.Secondary,
            enabled = !busy,
        )

        statusMessage?.let { msgRes ->
            GlueckStatusBadge(
                text = stringResource(msgRes),
                tone = if (msgRes == R.string.g3_visit_pdf_saved) GlueckBadgeTone.Success else GlueckBadgeTone.Warning,
            )
        }
        if (pendingAttachment != null) {
            GlueckButton(
                text = stringResource(R.string.g3_visit_retry_link),
                onClick = vm::retryPendingAttachment,
                enabled = !busy,
                variant = GlueckButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val currentBundle = bundle
        if (state is UiState.Empty && visitsList.isEmpty()) {
            G3Empty(stringResource(R.string.g3_visit_no_visits), vm::reload)
        } else {
            G3Section(stringResource(R.string.g3_report_options)) {
                G3Choices(listOf(7, 14, 30), { it == period }, { stringResource(R.string.g3_n_days, it) }, vm::setPeriod)
                G3Choices(VisitDataScope.entries, { it in scopes }, { stringResource(it.labelRes) }, vm::toggleScope)
                if (VisitDataScope.HEALTH_TRACKING in scopes) {
                    G3Choices(VisitGroup.entries, { it in groups }, { stringResource(it.label) }, vm::toggle)
                }
                G3Note(stringResource(R.string.g3_visit_private_excluded))
            }

            UiStateHost(state, vm::reload) { preview ->
                if (currentBundle != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xl)) {
                        VisitPreparationCard(
                            visit = currentBundle.visit,
                            questionDraft = questionDraft,
                            busy = busy,
                            onQuestionDraftChange = vm::onQuestionDraftChanged,
                            onToggleCheck = vm::toggleChecklistItem,
                            onAddQuestion = { vm.addQuestion() },
                        )
                        ScopedPreviewCard(
                            preview = preview,
                            bundle = currentBundle,
                            busy = busy,
                            onToggleExclude = vm::toggleExcludeItem,
                            onGeneratePdf = vm::generateAndSavePdf,
                        )
                        SavedPdfDocumentsCard(
                            docs = currentBundle.savedDocuments,
                            busy = busy,
                            onOpen = vm::openSavedPdf,
                            onShare = vm::prepareSharePdf,
                        )
                        PostVisitOutcomeCard(
                            visit = currentBundle.visit,
                            busy = busy,
                            onSaveOutcome = vm::savePostVisitRecord,
                            onOpenC17 = onOpenC17,
                        )
                    }
                } else {
                    LegacyReportPreview(preview)
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateVisitDialog(
            busy = busy,
            onDismiss = { showCreateDialog = false },
            onCreate = { title, companion, daysAhead ->
                vm.createVisit(title, companion, daysAhead)
                showCreateDialog = false
            },
        )
    }

    openedPdf?.let { pdf ->
        PdfViewerDialog(pdf = pdf, onClose = vm::closeOpenedPdf)
    }

    unavailableConfirmScopes?.let { missingScopes ->
        val labels = missingScopes.map { stringResource(it.labelRes) }.joinToString(", ")
        AlertDialog(
            onDismissRequest = { if (!busy) vm.dismissPartialExportPrompt() },
            title = { Text(stringResource(R.string.g3_visit_partial_title)) },
            text = { Text(stringResource(R.string.g3_visit_partial_body, labels)) },
            confirmButton = {
                GlueckButton(
                    text = stringResource(R.string.g3_visit_partial_confirm),
                    onClick = vm::confirmPartialPdfExport,
                    enabled = !busy,
                )
            },
            dismissButton = {
                TextButton(onClick = vm::dismissPartialExportPrompt, enabled = !busy) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}

@Composable
private fun VisitPreparationCard(
    visit: VisitDetail,
    questionDraft: String,
    busy: Boolean,
    onQuestionDraftChange: (String) -> Unit,
    onToggleCheck: (String) -> Unit,
    onAddQuestion: () -> Unit,
) {
    val spacing = GlueckTheme.spacing

    G3Section(stringResource(R.string.g3_visit_prep)) {
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(visit.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    GlueckStatusBadge(
                        text = stringResource(visit.status.labelRes),
                        tone = when (visit.status) {
                            VisitStatus.COMPLETED -> GlueckBadgeTone.Success
                            VisitStatus.CANCELLED -> GlueckBadgeTone.Danger
                            VisitStatus.RESCHEDULED -> GlueckBadgeTone.Warning
                            VisitStatus.PLANNED -> GlueckBadgeTone.Info
                        },
                    )
                }
                G3Note(stringResource(R.string.g3_appointment_on, G3Date(visit.scheduledAtEpochMillis)))
                visit.companionName?.let {
                    G3Note(stringResource(R.string.g3_visit_companion_value, it))
                }

                if (visit.checklist.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(stringResource(R.string.g3_visit_checklist), style = MaterialTheme.typography.titleSmall)
                    for (item in visit.checklist) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            Checkbox(
                                checked = item.checked,
                                onCheckedChange = { if (!busy) onToggleCheck(item.id) },
                            )
                            Text(item.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(stringResource(R.string.g3_visit_questions), style = MaterialTheme.typography.titleSmall)
                visit.questions.forEachIndexed { idx, q ->
                    G3Note("${idx + 1}. $q")
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    GlueckTextField(
                        value = questionDraft,
                        onValueChange = onQuestionDraftChange,
                        label = stringResource(R.string.g3_visit_question_hint),
                        modifier = Modifier.weight(1f),
                    )
                    GlueckButton(
                        text = stringResource(R.string.g3_visit_add_question),
                        onClick = onAddQuestion,
                        enabled = questionDraft.isNotBlank() && !busy,
                        variant = GlueckButtonVariant.Secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScopedPreviewCard(
    preview: VisitPreview,
    bundle: VisitReportBundle,
    busy: Boolean,
    onToggleExclude: (String) -> Unit,
    onGeneratePdf: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    G3Section(stringResource(R.string.g3_pdf_preview)) {
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(bundle.visit.title, style = MaterialTheme.typography.titleLarge)
                    G3Note(stringResource(R.string.g3_range, G3Date(preview.from), G3Date(preview.until - DAY_MILLIS)))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                val selectedStates = bundle.scopeStates.filter { it.selected }
                if (selectedStates.isEmpty()) {
                    G3Empty(stringResource(R.string.g3_report_empty))
                } else {
                    for (scopeState in selectedStates) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(stringResource(scopeState.scope.labelRes), style = MaterialTheme.typography.titleSmall)
                            when (scopeState.status) {
                                ScopeLoadStatus.DENIED -> G3Note(stringResource(R.string.g3_visit_scope_denied))
                                ScopeLoadStatus.AWAITING_DEPENDENCY -> G3Note(stringResource(R.string.g3_visit_scope_awaiting_78))
                                ScopeLoadStatus.UNAVAILABLE -> G3Note(stringResource(R.string.g3_visit_scope_unavailable))
                                ScopeLoadStatus.EMPTY -> G3Note(stringResource(R.string.g3_visit_scope_empty))
                                ScopeLoadStatus.LOADED -> {
                                    for (item in scopeState.items) {
                                        ScopedItemRow(item, busy, onToggleExclude)
                                    }
                                }
                            }
                        }
                    }
                }

                if (!bundle.canExportPdf) {
                    G3Note(stringResource(R.string.g3_visit_export_denied))
                }
                GlueckButton(
                    text = if (busy) stringResource(R.string.g3_visit_generating_pdf) else stringResource(R.string.g3_visit_generate_pdf),
                    onClick = onGeneratePdf,
                    enabled = bundle.canExportPdf && !busy,
                    loading = busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ScopedItemRow(
    item: ScopedReportItem,
    busy: Boolean,
    onToggleExclude: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
    ) {
        Checkbox(
            checked = !item.excluded,
            onCheckedChange = { if (!busy) onToggleExclude(item.itemId) },
        )
        Column(Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyMedium)
            G3Note(item.value)
        }
    }
}

@Composable
private fun SavedPdfDocumentsCard(
    docs: List<MedicalDocument>,
    busy: Boolean,
    onOpen: (MedicalDocument) -> Unit,
    onShare: (MedicalDocument) -> Unit,
) {
    val spacing = GlueckTheme.spacing
    G3Section(stringResource(R.string.g3_visit_saved_pdfs)) {
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                if (docs.isEmpty()) {
                    G3Note(stringResource(R.string.g3_visit_scope_empty))
                } else {
                    for (doc in docs) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            Text(doc.title, style = MaterialTheme.typography.titleSmall)
                            G3Note("${doc.mimeType} · ${doc.sizeBytes} bytes · SHA ${doc.checksumSha256.take(12)}…")
                            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                                GlueckButton(
                                    text = stringResource(R.string.g3_visit_open_pdf),
                                    onClick = { onOpen(doc) },
                                    enabled = !busy,
                                    variant = GlueckButtonVariant.Secondary,
                                )
                                GlueckButton(
                                    text = stringResource(R.string.g3_visit_share_pdf),
                                    onClick = { onShare(doc) },
                                    enabled = !busy,
                                    variant = GlueckButtonVariant.Secondary,
                                )
                            }
                        }
                        if (doc != docs.last()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostVisitOutcomeCard(
    visit: VisitDetail,
    busy: Boolean,
    onSaveOutcome: (String, Boolean) -> Unit,
    onOpenC17: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    var outcomeText by rememberSaveable(visit.visitId, visit.postVisitSummary) {
        mutableStateOf(visit.postVisitSummary.orEmpty())
    }
    var rxChanged by rememberSaveable(visit.visitId, visit.prescriptionChanged) {
        mutableStateOf(visit.prescriptionChanged)
    }

    G3Section(stringResource(R.string.g3_visit_outcome)) {
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GlueckTextField(
                    value = outcomeText,
                    onValueChange = { outcomeText = it },
                    label = stringResource(R.string.g3_visit_outcome_hint),
                    singleLine = false,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.g3_visit_rx_changed),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = rxChanged, onCheckedChange = { rxChanged = it })
                }
                GlueckButton(
                    text = stringResource(R.string.g3_visit_save_outcome),
                    onClick = { onSaveOutcome(outcomeText, rxChanged) },
                    enabled = outcomeText.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (visit.prescriptionChanged || rxChanged) {
                    G3Note(stringResource(R.string.g3_visit_c17_note))
                    GlueckButton(
                        text = stringResource(R.string.g3_visit_open_c17),
                        onClick = onOpenC17,
                        variant = GlueckButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateVisitDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, String?, Int) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var companion by rememberSaveable { mutableStateOf("") }
    var daysAhead by rememberSaveable { mutableStateOf("3") }
    val spacing = GlueckTheme.spacing

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.g3_visit_new)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GlueckTextField(title, { title = it }, stringResource(R.string.g3_visit_new_title))
                GlueckTextField(companion, { companion = it }, stringResource(R.string.g3_visit_companion))
                GlueckTextField(
                    value = daysAhead,
                    onValueChange = { daysAhead = it.filter(Char::isDigit).take(3) },
                    label = stringResource(R.string.g3_visit_days_ahead),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            GlueckButton(
                text = stringResource(R.string.g3_visit_create),
                onClick = {
                    val days = daysAhead.toIntOrNull() ?: 1
                    onCreate(title, companion.takeIf { it.isNotBlank() }, days)
                },
                enabled = title.isNotBlank() && !busy,
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
private fun PdfViewerDialog(pdf: OpenedPdfPreview, onClose: () -> Unit) {
    val context = LocalContext.current
    val pages by produceState<List<Bitmap>?>(initialValue = null, pdf.documentId, pdf.revision) {
        value = withContext(Dispatchers.IO) { renderPdfPages(context, pdf.pdfBytes) }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(pdf.title) },
        text = {
            val rendered = pages
            when {
                rendered == null -> G3Note(stringResource(R.string.state_loading))
                rendered.isEmpty() -> G3Note(stringResource(R.string.g3_visit_pdf_render_error))
                else -> Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                    G3Note(stringResource(R.string.g3_visit_pdf_pages, rendered.size))
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                    ) {
                        items(rendered) { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = pdf.title,
                                modifier = Modifier.fillMaxWidth(),
                                contentScale = ContentScale.FillWidth,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) {
                Text(stringResource(R.string.g3_visit_pdf_close))
            }
        },
    )
}

private fun renderPdfPages(context: Context, bytes: ByteArray): List<Bitmap> {
    if (bytes.isEmpty()) return emptyList()
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            renderPdfViaMemoryProxy(context, bytes)
        } else {
            val temp = File.createTempFile("c06-view-", ".pdf", context.cacheDir)
            try {
                temp.writeBytes(bytes)
                ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    renderFromDescriptor(fd)
                }
            } finally {
                temp.delete()
            }
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: SecurityException) {
        emptyList()
    } catch (_: IllegalStateException) {
        emptyList()
    }
}

@RequiresApi(Build.VERSION_CODES.O)
private fun renderPdfViaMemoryProxy(context: Context, bytes: ByteArray): List<Bitmap> {
    val thread = HandlerThread("c06-pdf-view").apply { start() }
    return try {
        val storage = context.getSystemService(StorageManager::class.java)
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = bytes.size.toLong()
            override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                if (offset >= bytes.size) return 0
                val count = minOf(size.toLong(), bytes.size - offset).toInt()
                System.arraycopy(bytes, offset.toInt(), data, 0, count)
                return count
            }

            override fun onRelease() = Unit
        }
        storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper)).use { fd ->
            renderFromDescriptor(fd)
        }
    } finally {
        thread.quitSafely()
    }
}

private fun renderFromDescriptor(fd: ParcelFileDescriptor): List<Bitmap> =
    PdfRenderer(fd).use { renderer ->
        List(minOf(renderer.pageCount, 10)) { index ->
            renderer.openPage(index).use { page ->
                val maxWidth = 1080f
                val scale = maxWidth / page.width.coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(
                    (page.width * scale).toInt().coerceAtLeast(1),
                    (page.height * scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

@Composable
private fun LegacyReportPreview(preview: VisitPreview) {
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
