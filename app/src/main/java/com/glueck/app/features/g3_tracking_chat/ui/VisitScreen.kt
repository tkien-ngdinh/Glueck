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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.UiStateHost
import com.glueck.app.core.ui.glueckPageBackground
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
    val reminderScheduled by vm.reminderScheduled.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val shareChooserTitle = stringResource(R.string.g3_visit_share_pdf)
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showOptionsDialog by rememberSaveable { mutableStateOf(false) }
    var showHelpDialog by rememberSaveable { mutableStateOf(false) }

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

    val currentBundle = bundle
    Column(
        Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .padding(top = 11.dp),
    ) {
        VisitSummaryTopBar(back, { showHelpDialog = true }, { showOptionsDialog = true })
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            if (state is UiState.Empty && visitsList.isEmpty()) {
                Box(Modifier.padding(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        G3Empty(stringResource(R.string.g3_visit_no_visits), vm::reload)
                        GlueckButton(
                            text = stringResource(R.string.g3_visit_new),
                            onClick = { showCreateDialog = true },
                            variant = GlueckButtonVariant.Secondary,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                UiStateHost(state, vm::reload) { preview ->
                    if (currentBundle != null) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Spacer(Modifier.height(14.dp))
                            VisitSummaryTitle(currentBundle.visit)
                            Spacer(Modifier.height(17.dp))
                            VisitRouteSummaryCard(
                                visit = currentBundle.visit,
                                bundle = currentBundle,
                                onSelectVisit = { showOptionsDialog = true },
                            )
                            statusMessage?.let { msgRes ->
                                Spacer(Modifier.height(12.dp))
                                GlueckStatusBadge(
                                    text = stringResource(msgRes),
                                    tone = if (msgRes == R.string.g3_visit_pdf_saved) GlueckBadgeTone.Success else GlueckBadgeTone.Warning,
                                )
                            }
                            if (pendingAttachment != null) {
                                Spacer(Modifier.height(12.dp))
                                GlueckButton(
                                    text = stringResource(R.string.g3_visit_retry_link),
                                    onClick = vm::retryPendingAttachment,
                                    enabled = !busy,
                                    variant = GlueckButtonVariant.Secondary,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            // Keep detailed C06 prep/PDF workflow cards accessible via scroll below the Figma summary viewport.
                            Spacer(Modifier.height(140.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                GlueckButton(
                                    text = stringResource(R.string.g3_visit_new),
                                    onClick = { showCreateDialog = true },
                                    variant = GlueckButtonVariant.Secondary,
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                )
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
                                    reminderActive = reminderScheduled ?: (
                                        currentBundle.visit.status != VisitStatus.CANCELLED &&
                                            currentBundle.visit.status != VisitStatus.COMPLETED &&
                                            currentBundle.visit.scheduledAtEpochMillis > System.currentTimeMillis()
                                    ),
                                    busy = busy,
                                    onSaveOutcome = vm::savePostVisitRecord,
                                    onAttachNote = vm::attachPostVisitNote,
                                    onOpenC17 = onOpenC17,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                    } else {
                        Box(Modifier.padding(16.dp)) { LegacyReportPreview(preview) }
                    }
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 30.dp),
        ) {
            val ctaEnabled = !busy && currentBundle?.canExportPdf == true
            Button(
                onClick = vm::generateAndSavePdf,
                enabled = ctaEnabled,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlueckTheme.colors.saveCtaSurface,
                    contentColor = GlueckTheme.colors.onSaveCta,
                    disabledContainerColor = GlueckTheme.colors.saveCtaSurface.copy(alpha = 0.5f),
                    disabledContentColor = GlueckTheme.colors.onSaveCta.copy(alpha = 0.7f),
                ),
                modifier = Modifier.fillMaxWidth().height(54.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        color = GlueckTheme.colors.onSaveCta,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = if (busy) stringResource(R.string.g3_visit_generating_pdf) else stringResource(R.string.g3_visit_export_pdf),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.30).sp,
                    ),
                )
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

    if (showOptionsDialog) {
        VisitReportOptionsDialog(
            visits = visitsList,
            selectedVisitId = currentBundle?.visit?.visitId,
            period = period,
            scopes = scopes,
            groups = groups,
            onSelectVisit = vm::selectVisit,
            onSetPeriod = vm::setPeriod,
            onToggleScope = vm::toggleScope,
            onToggleGroup = vm::toggle,
            onDismiss = { showOptionsDialog = false },
        )
    }
    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text(stringResource(R.string.g3_visit_help)) },
            text = { G3Note(stringResource(R.string.g3_visit_private_excluded)) },
            confirmButton = { TextButton(onClick = { showHelpDialog = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }

    openedPdf?.let { pdf ->
        PdfViewerDialog(pdf = pdf, onClose = vm::closeOpenedPdf)
    }

    unavailableConfirmScopes?.let { missingScopes ->
        val labels = missingScopes.map { stringResource(it.labelRes) }.joinToString(", ")
        AlertDialog(
            onDismissRequest = { if (!busy) vm.dismissPartialExportPrompt() },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun VisitSummaryTopBar(back: () -> Unit, help: () -> Unit, options: () -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val iconTint = if (isDark) ComposeColor(0xFFD4D4D8) else ComposeColor(0xFF344054)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlueckCircleIconButton(
            iconRes = R.drawable.ic_chevron_left,
            contentDescription = stringResource(R.string.nav_back),
            sizeDp = 48.dp,
            bordered = false,
            onClick = back,
        )
        Spacer(Modifier.weight(1f))
        Surface(
            onClick = help,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.height(40.dp).semantics { role = Role.Button },
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = stringResource(R.string.g3_visit_help),
                    color = iconTint,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.40).sp,
                    ),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            onClick = options,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(48.dp).semantics { role = Role.Button },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.MailOutline,
                    contentDescription = stringResource(R.string.g3_report_options),
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun VisitSummaryTitle(visit: VisitDetail) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.g3_visit),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.displaySmall.copy(
                fontSize = 32.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.99).sp,
            ),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(
                R.string.g3_visit_profile_date,
                stringResource(R.string.g3_visit_profile_short),
                G3DateNumeric(visit.scheduledAtEpochMillis),
            ),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                letterSpacing = (-0.08).sp,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VisitRouteSummaryCard(visit: VisitDetail, bundle: VisitReportBundle, onSelectVisit: () -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val surface = MaterialTheme.colorScheme.surface
    val inkPrimary = MaterialTheme.colorScheme.onSurface
    val rowMuted = if (isDark) ComposeColor(0xFFB4B4BB) else ComposeColor(0xFF475467)
    val pillBg = if (isDark) ComposeColor(0xFF28282B) else ComposeColor(0xFFF2F4F7)
    val pillText = if (isDark) ComposeColor(0xFFD4D4D8) else ComposeColor(0xFF344054)
    val docColor = if (isDark) ComposeColor(0xFF75E0A7) else ComposeColor(0xFF067647)
    val dividerColor = if (isDark) ComposeColor(0xFF28282B) else ComposeColor(0xFFF2F4F7)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Card 1: Map + Home/Clinic route + 4 tags
        Surface(shape = RoundedCornerShape(24.dp), color = surface, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 6.dp)
                        .height(110.dp)
                        .clip(RoundedCornerShape(18.dp)),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val mapBg = if (isDark) ComposeColor(0xFF1A1F2B) else ComposeColor(0xFFEDF1F6)
                        val blockBg = if (isDark) ComposeColor(0xFF0F131B) else ComposeColor(0xFFF8FAFC)
                        val parkBg = if (isDark) ComposeColor(0xFF12291F) else ComposeColor(0xFFD8F0E1)
                        val treeBg = if (isDark) ComposeColor(0xFF173826) else ComposeColor(0xFFBFE6CF)
                        val roadBorder = if (isDark) ComposeColor(0xFF1E2430) else ComposeColor(0xFFDCE3EC)
                        val roadFill = if (isDark) ComposeColor(0xFF283041) else ComposeColor.White

                        drawRect(mapBg)
                        val r = CornerRadius(6.dp.toPx())
                        // City blocks matching Figma grid
                        drawRoundRect(blockBg, Offset(size.width * 0.03f, -12.dp.toPx()), Size(size.width * 0.16f, 44.dp.toPx()), r)
                        drawRoundRect(blockBg, Offset(size.width * 0.27f, -12.dp.toPx()), Size(size.width * 0.19f, 44.dp.toPx()), r)
                        drawRoundRect(blockBg, Offset(size.width * 0.52f, -12.dp.toPx()), Size(size.width * 0.15f, 44.dp.toPx()), r)
                        drawRoundRect(blockBg, Offset(size.width * 0.73f, -12.dp.toPx()), Size(size.width * 0.26f, 44.dp.toPx()), r)

                        drawRoundRect(blockBg, Offset(size.width * 0.03f, 48.dp.toPx()), Size(size.width * 0.16f, 74.dp.toPx()), r)
                        drawRoundRect(parkBg, Offset(size.width * 0.27f, 48.dp.toPx()), Size(size.width * 0.19f, 74.dp.toPx()), r)
                        drawCircle(treeBg, 7.dp.toPx(), Offset(size.width * 0.32f, 70.dp.toPx()))
                        drawCircle(treeBg, 8.dp.toPx(), Offset(size.width * 0.39f, 94.dp.toPx()))
                        drawCircle(treeBg, 5.dp.toPx(), Offset(size.width * 0.42f, 62.dp.toPx()))
                        drawRoundRect(blockBg, Offset(size.width * 0.52f, 48.dp.toPx()), Size(size.width * 0.15f, 74.dp.toPx()), r)
                        drawRoundRect(blockBg, Offset(size.width * 0.73f, 48.dp.toPx()), Size(size.width * 0.26f, 74.dp.toPx()), r)

                        // Roads: outer border + inner street
                        val roadY1 = 36.dp.toPx()
                        val roadX1 = size.width * 0.233f
                        val roadX2 = size.width * 0.70f
                        val roadXMid = size.width * 0.49f
                        drawLine(roadBorder, Offset(0f, roadY1), Offset(size.width, roadY1), strokeWidth = 16.dp.toPx())
                        drawLine(roadBorder, Offset(roadX1, 0f), Offset(roadX1, size.height), strokeWidth = 16.dp.toPx())
                        drawLine(roadBorder, Offset(roadX2, 0f), Offset(roadX2, size.height), strokeWidth = 16.dp.toPx())
                        drawLine(roadBorder, Offset(roadXMid, 0f), Offset(roadXMid, size.height), strokeWidth = 9.dp.toPx())

                        drawLine(roadFill, Offset(0f, roadY1), Offset(size.width, roadY1), strokeWidth = 12.dp.toPx())
                        drawLine(roadFill, Offset(roadX1, 0f), Offset(roadX1, size.height), strokeWidth = 12.dp.toPx())
                        drawLine(roadFill, Offset(roadX2, 0f), Offset(roadX2, size.height), strokeWidth = 12.dp.toPx())
                        drawLine(roadFill, Offset(roadXMid, 0f), Offset(roadXMid, size.height), strokeWidth = 6.dp.toPx())

                        // Route L-path with smooth rounded corner
                        val startY = 90.dp.toPx()
                        val cornerR = 8.dp.toPx()
                        val route = Path().apply {
                            moveTo(roadX1, startY)
                            lineTo(roadX1, roadY1 + cornerR)
                            quadraticTo(roadX1, roadY1, roadX1 + cornerR, roadY1)
                            lineTo(roadX2, roadY1)
                        }
                        drawPath(
                            route,
                            ComposeColor(0xFFAEE8DE),
                            style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        drawPath(
                            route,
                            ComposeColor(0xFF101828),
                            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        // Start hollow circle marker
                        drawCircle(ComposeColor.White, 8.dp.toPx(), Offset(roadX1, startY))
                        drawCircle(ComposeColor(0xFF101828), 6.dp.toPx(), Offset(roadX1, startY), style = Stroke(4.dp.toPx()))
                        // End rounded square marker
                        val endSize = 15.dp.toPx()
                        drawRoundRect(
                            ComposeColor(0xFF101828),
                            topLeft = Offset(roadX2 - endSize / 2f, roadY1 - endSize / 2f),
                            size = Size(endSize, endSize),
                            cornerRadius = CornerRadius(4.dp.toPx()),
                        )
                    }
                    val streetColor = if (isDark) ComposeColor(0xFF5B6577) else ComposeColor(0xFF98A2B3)
                    Text(
                        text = "Đ. SỐ 5",
                        color = streetColor,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 42.dp),
                    )
                    Text(
                        text = "Đ. TRUNG TÂM",
                        color = streetColor,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 74.dp, top = 46.dp)
                            .graphicsLayer { rotationZ = 90f },
                    )
                }

                Column(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.width(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .border(3.dp, inkPrimary, CircleShape),
                            )
                            Box(
                                Modifier
                                    .size(width = 2.dp, height = 12.dp)
                                    .background(if (isDark) ComposeColor(0xFF2C2C2F) else ComposeColor(0xFFEAECF0), CircleShape),
                            )
                            Box(
                                Modifier
                                    .size(12.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(inkPrimary),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.g3_visit_home),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.30).sp),
                                    color = inkPrimary,
                                )
                                Text(
                                    text = stringResource(R.string.g3_visit_departure_time),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, letterSpacing = (-0.51).sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.g3_visit_clinic),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.34).sp),
                                    color = inkPrimary,
                                )
                                Text(
                                    text = G3Time(visit.scheduledAtEpochMillis),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, letterSpacing = (-0.41).sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            R.string.g3_visit_tag_followup,
                            R.string.g3_visit_tag_appointment,
                            R.string.g3_visit_tag_saved,
                            R.string.g3_visit_tag_patient,
                        ).forEach { tag ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .height(28.dp)
                                    .clip(CircleShape)
                                    .background(pillBg)
                                    .padding(horizontal = 11.dp),
                            ) {
                                Text(
                                    text = stringResource(tag),
                                    color = pillText,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-0.50).sp,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 2: 6-row table + total summary
        Surface(shape = RoundedCornerShape(24.dp), color = surface, modifier = Modifier.fillMaxWidth()) {
            val medCount = bundle.includedItems.count { it.scope == VisitDataScope.MEDICATION }
            val docCount = bundle.savedDocuments.size + visit.linkedNoteDocIds.size
            val rows = listOf(
                Triple(R.string.g3_visit_row_date, G3DateNumeric(visit.scheduledAtEpochMillis, compact = true), rowMuted),
                Triple(R.string.g3_visit_row_time, G3Time(visit.scheduledAtEpochMillis), rowMuted),
                Triple(R.string.g3_visit_row_medication, stringResource(R.string.g3_visit_items_count, medCount), rowMuted),
                Triple(R.string.g3_visit_row_measurements, stringResource(R.string.g3_visit_items_count, bundle.healthTimelineEntries.size), rowMuted),
                Triple(R.string.g3_visit_row_documents, stringResource(R.string.g3_visit_files_count, docCount), docColor),
                Triple(R.string.g3_visit_row_notes, stringResource(R.string.g3_visit_items_count, visit.questions.size), rowMuted),
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { (label, value, valueColor) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(label),
                                color = rowMuted,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, letterSpacing = (-0.40).sp),
                            )
                            Text(
                                text = value,
                                color = valueColor,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, letterSpacing = (-0.40).sp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(dividerColor))
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onSelectVisit),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.g3_visit_summary_heading),
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.47).sp),
                            color = inkPrimary,
                        )
                        Text(
                            text = stringResource(R.string.g3_visit_profile_short),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, letterSpacing = (-0.42).sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(R.string.g3_visit_items_count, bundle.includedItems.size),
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.82).sp),
                        color = inkPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun VisitReportOptionsDialog(
    visits: List<VisitDetail>, selectedVisitId: String?, period: Int, scopes: Set<VisitDataScope>, groups: Set<VisitGroup>,
    onSelectVisit: (String) -> Unit, onSetPeriod: (Int) -> Unit, onToggleScope: (VisitDataScope) -> Unit,
    onToggleGroup: (VisitGroup) -> Unit, onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text(stringResource(R.string.g3_report_options)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visits.forEach { visit -> TextButton(onClick = { onSelectVisit(visit.visitId) }) { Text((if (visit.visitId == selectedVisitId) "✓  " else "") + visit.title) } }
            G3Choices(listOf(7, 14, 30), { it == period }, { stringResource(R.string.g3_n_days, it) }, onSetPeriod)
            G3Choices(VisitDataScope.entries, { it in scopes }, { stringResource(it.labelRes) }, onToggleScope)
            if (VisitDataScope.HEALTH_TRACKING in scopes) G3Choices(VisitGroup.entries, { it in groups }, { stringResource(it.label) }, onToggleGroup)
            G3Note(stringResource(R.string.g3_visit_private_excluded))
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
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
    reminderActive: Boolean,
    busy: Boolean,
    onSaveOutcome: (String, Boolean) -> Unit,
    onAttachNote: (android.net.Uri) -> Unit,
    onOpenC17: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val notePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onAttachNote(uri) }
    var outcomeText by rememberSaveable(visit.visitId, visit.postVisitSummary) {
        mutableStateOf(visit.postVisitSummary.orEmpty())
    }
    var rxChanged by rememberSaveable(visit.visitId, visit.prescriptionChanged) {
        mutableStateOf(visit.prescriptionChanged)
    }

    G3Section(stringResource(R.string.g3_visit_outcome)) {
        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GlueckStatusBadge(
                    text = stringResource(
                        if (reminderActive) R.string.g3_visit_reminder_active else R.string.g3_visit_reminder_off,
                    ),
                    tone = if (reminderActive) GlueckBadgeTone.Success else GlueckBadgeTone.Info,
                )
                GlueckTextField(
                    value = outcomeText,
                    onValueChange = { outcomeText = it },
                    label = stringResource(R.string.g3_visit_outcome_hint),
                    singleLine = false,
                )
                GlueckButton(
                    text = stringResource(R.string.g3_visit_attach_note),
                    onClick = { notePicker.launch(arrayOf("image/*", "application/pdf")) },
                    enabled = !busy,
                    variant = GlueckButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (visit.linkedNoteDocIds.isNotEmpty()) {
                    G3Note(stringResource(R.string.g3_visit_attached_count, visit.linkedNoteDocIds.size))
                }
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
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
