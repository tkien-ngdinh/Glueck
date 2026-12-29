package com.glueck.app.features.g1_profile_comms.ui.privacy

import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.model.Mood
import com.glueck.app.features.g1_profile_comms.model.PrivateNote
import com.glueck.app.features.g1_profile_comms.ui.common.ownerName
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.ConfirmDialog
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaCard
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.PillButton
import com.glueck.app.features.g1_profile_comms.ui.common.PillStyle
import com.glueck.app.features.g1_profile_comms.ui.common.SparkleCard
import com.glueck.app.features.g1_profile_comms.ui.common.ToggleRow
import com.glueck.app.features.g1_profile_comms.ui.common.figmaText
import com.glueck.app.features.g1_profile_comms.ui.common.heroMesh
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun PrivateSpaceRoute(
    onBack: () -> Unit,
    viewModel: PrivateSpaceViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val authPrompt by viewModel.authPrompt.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val aiCleanup by viewModel.aiCleanup.collectAsStateWithLifecycle()
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var confirmClearAi by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var showData by remember { mutableStateOf(false) }

    SecureWindow()

    // Recent Apps can show the app live, still resumed, so FLAG_SECURE and ON_STOP do not cover that.
    // Only the window focus changes there.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val content = (state as? UiState.Success)?.data
    val unlocked = content as? PrivateSpaceContent.Unlocked

    // Leaving the screen or the app locks the space again.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        confirmDeleteAll = false
        editing = false
        showData = false
        viewModel.lock()
    }

    FigmaPage(
        footer = {
            if (content != null) {
                PillButton(
                    text = stringResource(if (unlocked != null) R.string.g1f_s16_lock else R.string.g1_s16_unlock),
                    onClick = if (unlocked != null) viewModel::lock else viewModel::requestUnlock,
                    modifier = Modifier.fillMaxWidth(),
                    height = 54.dp,
                )
            }
        },
    ) {
        BackButton(onBack)
        Gap(14)
        Text(
            text = stringResource(GlueckScreen.S16PrivateSpace.titleRes),
            style = figmaText(32, FontWeight.Bold, -0.93f),
            modifier = Modifier.semantics { heading() },
        )
        Gap(5)
        Text(
            text = stringResource(R.string.g1f_s16_subtitle, ownerName(viewModel.owner)),
            style = figmaText(14, FontWeight.Normal, -0.41f),
            color = GlueckTheme.colors.textMuted,
        )
        Gap(17)
        Notice(message)
        G1StateHost(state, viewModel::retry, R.string.g1_s16_empty) { data ->
            StatusHero(unlocked = data is PrivateSpaceContent.Unlocked)
        }
        if (unlocked != null) {
            Column(Modifier.alpha(if (windowFocused) 1f else 0f)) {
                Gap(18)
                Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.g1f_s16_saved_notes),
                        style = figmaText(13, FontWeight.SemiBold, -0.42f),
                        color = GlueckTheme.colors.textMuted,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    // Plain text keeps the frame's 16dp line; Compose widens the touch area itself.
                    Text(
                        text = stringResource(R.string.g1f_s16_add),
                        style = figmaText(13, FontWeight.SemiBold, -0.45f),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(role = Role.Button) {
                                // A form left from an earlier edit must not overwrite that note.
                                viewModel.newNote()
                                editing = true
                            }
                            .padding(horizontal = 8.dp),
                    )
                }
                Gap(18)
                NotesCard(unlocked.notes) {
                    viewModel.editNote(it)
                    editing = true
                }
            }
        }
        if (content != null) {
            Gap(16)
            SparkleCard(
                title = stringResource(R.string.g1f_s16_reauth_title),
                body = stringResource(R.string.g1f_s16_reauth_body),
            )
        }
        if (unlocked != null) {
            TextButton(onClick = { showData = true }) {
                Text(stringResource(R.string.g1_s16_data_title), style = figmaText(14, FontWeight.SemiBold, -0.4f))
            }
        }
    }

    if (editing && unlocked != null) {
        NoteDialog(
            isExisting = unlocked.notes.any { it.noteId == form.noteId },
            form = form,
            onText = { viewModel.editForm(text = it) },
            onMood = { viewModel.editForm(mood = it) },
            onSave = {
                viewModel.saveNote()
                editing = false
            },
            onDelete = {
                form.noteId?.let(viewModel::deleteNote)
                editing = false
            },
            onDismiss = { editing = false },
            visible = windowFocused,
        )
    }
    if (confirmClearAi && unlocked != null) {
        AlertDialog(
            onDismissRequest = { confirmClearAi = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.g1_s16_clear_ai)) },
            text = { Text(stringResource(R.string.g1_s16_clear_ai_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAi = false
                        showData = true
                        viewModel.clearAiData()
                    },
                ) { Text(stringResource(R.string.g1_delete), color = GlueckTheme.colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAi = false }) { Text(stringResource(R.string.g1_cancel)) }
            },
        )
    }
    if (showData && unlocked != null) {
        AlertDialog(
            onDismissRequest = { showData = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.g1_s16_data_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                    ToggleRow(
                        label = stringResource(R.string.g1_s16_ai_consent),
                        checked = unlocked.aiConsent,
                        onCheckedChange = viewModel::setAiConsent,
                    )
                    Text(stringResource(R.string.g1_s16_scope_note), style = MaterialTheme.typography.bodySmall)
                    TextButton(
                        onClick = {
                            showData = false
                            confirmClearAi = true
                        },
                    ) {
                        Text(stringResource(R.string.g1_s16_clear_ai))
                    }
                    aiCleanup?.let {
                        Text(
                            when {
                                it.failed.isNotEmpty() -> stringResource(
                                    R.string.g1_s16_ai_clear_failed,
                                    it.removedItems,
                                    it.failed.joinToString(),
                                )
                                it.removed.isEmpty() -> stringResource(R.string.g1_s16_ai_none)
                                else -> stringResource(
                                    R.string.g1_s16_ai_cleared,
                                    it.removedItems,
                                    it.removed.entries.joinToString { (name, count) -> "$name: $count" },
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(
                        onClick = {
                            showData = false
                            confirmDeleteAll = true
                        },
                        enabled = unlocked.notes.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.g1_s16_delete_all), color = GlueckTheme.colors.danger)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showData = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }

    val activity = LocalActivity.current as? FragmentActivity
    val authTitle = stringResource(R.string.g1_s16_biometric_title)
    val authSubtitle = stringResource(R.string.g1_s16_biometric_subtitle)
    val authCancel = stringResource(R.string.g1_s16_biometric_cancel)
    if (authPrompt && viewModel.deviceAuth) {
        LaunchedEffect(Unit) {
            if (activity == null) {
                viewModel.onAuthUnavailable()
            } else {
                authenticateDevice(activity, authTitle, authSubtitle, authCancel) {
                    when (it) {
                        DeviceAuthResult.SUCCESS -> viewModel.onAuthResult(true)
                        DeviceAuthResult.CANCELLED -> viewModel.onAuthResult(false)
                        DeviceAuthResult.UNAVAILABLE -> viewModel.onAuthUnavailable()
                    }
                }
            }
        }
    } else if (authPrompt) {
        // FAKE mode: stands in for BiometricPrompt.
        ConfirmDialog(
            titleRes = R.string.g1_s16_auth_title,
            text = stringResource(R.string.g1_s16_auth_body),
            confirmRes = R.string.g1_s16_auth_confirm,
            onConfirm = { viewModel.onAuthResult(true) },
            onDismiss = { viewModel.onAuthResult(false) },
        )
    }
    if (confirmDeleteAll) {
        ConfirmDialog(
            titleRes = R.string.g1_s16_delete_all,
            text = stringResource(R.string.g1_s16_delete_all_body),
            confirmRes = R.string.g1_delete,
            onConfirm = {
                confirmDeleteAll = false
                viewModel.deleteAll()
            },
            onDismiss = { confirmDeleteAll = false },
            danger = true,
        )
    }
}

@Composable
private fun StatusHero(unlocked: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(28.dp))
            .heroMesh()
            // White 12% ring with the brighter highlight along the top edge.
            .border(
                1.dp,
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.40f),
                    0.3f to Color.White.copy(alpha = 0.12f),
                    1f to Color.White.copy(alpha = 0.12f),
                ),
                RoundedCornerShape(28.dp),
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(44.dp).background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp)),
        ) {
            Icon(painterResource(R.drawable.ic_g1_phone), null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(R.string.g1f_s16_hero_title),
                style = figmaText(15, FontWeight.SemiBold, -0.35f),
                color = Color.White,
            )
            Text(
                stringResource(if (unlocked) R.string.g1f_s16_hero_open else R.string.g1_s16_locked_title),
                style = figmaText(13, FontWeight.Normal, -0.46f),
                color = Color.White.copy(alpha = 0.8f),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 28.dp)
                .background(Color.White, CircleShape)
                .padding(horizontal = 10.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(if (unlocked) Color(0xFF006B6D) else GlueckTheme.colors.textMuted, CircleShape),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(if (unlocked) R.string.g1f_s16_badge_open else R.string.g1f_s16_badge_locked),
                style = figmaText(12, FontWeight.SemiBold, -0.45f),
                color = Color(0xFF006B6D),
            )
        }
    }
}

@Composable
private fun NotesCard(notes: List<PrivateNote>, onOpen: (PrivateNote) -> Unit) {
    val dark = isDarkTheme
    val locale = LocalConfiguration.current.locales[0]
    FigmaCard {
        if (notes.isEmpty()) {
            Text(stringResource(R.string.g1_s16_empty), style = figmaText(13, FontWeight.Normal, -0.4f))
        }
        notes.forEachIndexed { index, note ->
            if (index > 0) {
                Gap(12)
                HorizontalDivider(color = if (dark) Color(0xFF28282B) else Color(0xFFF2F4F7))
                Gap(12)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val even = index % 2 == 0
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp).background(
                        when {
                            even -> if (dark) Color(0xFF28282B) else Color(0xFFF2F4F7)
                            else -> if (dark) Color(0xFF078A89).copy(alpha = 0.16f) else Color(0xFFEAF8F5)
                        },
                        RoundedCornerShape(14.dp),
                    ),
                ) {
                    Icon(
                        painterResource(if (even) R.drawable.ic_g1_phone else R.drawable.ic_g1_monitor),
                        contentDescription = null,
                        tint = when {
                            even -> GlueckTheme.colors.textSecondary
                            else -> if (dark) Color(0xFF8BE2E3) else Color(0xFF005556)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = note.text.lineSequence().first(),
                        style = figmaText(15, FontWeight.SemiBold, -0.34f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.g1f_s16_edited,
                            SimpleDateFormat("dd/MM", locale).format(Date(note.updatedAtEpochMillis)),
                        ),
                        style = figmaText(13, FontWeight.Normal, -0.44f),
                        color = GlueckTheme.colors.textMuted,
                    )
                }
                // 36dp in the layout so the row stays 44dp; Compose still widens the touch area to 48dp.
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    Surface(
                        onClick = { onOpen(note) },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, GlueckTheme.colors.cardBorder),
                        modifier = Modifier.width(76.6.dp).heightIn(min = 36.dp),
                    ) {
                        Box(Modifier.height(36.dp).padding(start = 15.dp), Alignment.CenterStart) {
                            Text(stringResource(R.string.g1f_open), style = figmaText(13, FontWeight.SemiBold, -0.49f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteDialog(
    isExisting: Boolean,
    form: NoteForm,
    onText: (String) -> Unit,
    onMood: (Mood) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    visible: Boolean,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.alpha(if (visible) 1f else 0f),
        title = { Text(stringResource(if (isExisting) R.string.g1_s16_edit_note else R.string.g1_s16_new_note)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm)) {
                ActionRow {
                    Mood.entries.forEach {
                        ChoiceChip(stringResource(moodRes(it)), form.mood == it) { onMood(it) }
                    }
                }
                GlueckTextField(
                    value = form.text,
                    onValueChange = onText,
                    label = stringResource(R.string.g1_s16_note_label),
                    singleLine = false,
                )
                if (isExisting) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.g1_delete), color = GlueckTheme.colors.danger)
                    }
                }
            }
        },
        confirmButton = {
            PillButton(stringResource(R.string.g1_save), onSave, height = 44.dp, textSize = 14, enabled = form.text.isNotBlank())
        },
        dismissButton = {
            PillButton(stringResource(R.string.g1_cancel), onDismiss, style = PillStyle.Outline, height = 44.dp, textSize = 14)
        },
    )
}

/**
 * Keeps the notes out of screenshots and the stored Recent Apps preview while this screen is shown.
 * The system takes that preview before the lock above can redraw. Dialogs inherit the flag.
 */
@Composable
private fun SecureWindow() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private fun moodRes(mood: Mood) = when (mood) {
    Mood.GOOD -> R.string.g1_s16_mood_good
    Mood.OKAY -> R.string.g1_s16_mood_okay
    Mood.LOW -> R.string.g1_s16_mood_low
}
