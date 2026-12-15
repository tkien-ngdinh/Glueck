package com.glueck.app.features.g1_profile_comms.ui.privacy

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g1_profile_comms.model.Mood
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.CardColumn
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.ConfirmDialog
import com.glueck.app.features.g1_profile_comms.ui.common.G1Screen
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.SectionTitle
import com.glueck.app.features.g1_profile_comms.ui.common.ToggleRow
import com.glueck.app.features.g1_profile_comms.ui.common.formatTime

@Composable
fun PrivateSpaceRoute(
    onBack: () -> Unit,
    viewModel: PrivateSpaceViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val authPrompt by viewModel.authPrompt.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var confirmDeleteAll by remember { mutableStateOf(false) }

    SecureWindow()

    // Recent Apps can show the app live, still resumed, so FLAG_SECURE and ON_STOP do not cover that.
    // Only the window focus changes there.
    val windowFocused = LocalWindowInfo.current.isWindowFocused

    // Leaving the screen or the app locks the space again.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        confirmDeleteAll = false
        viewModel.lock()
    }

    G1Screen(titleRes = GlueckScreen.S16PrivateSpace.titleRes, onBack = onBack) {
        Notice(message)
        G1StateHost(state, viewModel::retry, R.string.g1_s16_empty) { content ->
            when (content) {
                PrivateSpaceContent.Locked -> CardColumn {
                    SectionTitle(R.string.g1_s16_locked_title)
                    BodyText(stringResource(R.string.g1_s16_locked_body))
                    GlueckButton(text = stringResource(R.string.g1_s16_unlock), onClick = viewModel::requestUnlock)
                }

                is PrivateSpaceContent.Unlocked -> Column(
                    modifier = Modifier.alpha(if (windowFocused) 1f else 0f),
                    verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md),
                ) {
                        GlueckButton(
                            text = stringResource(R.string.g1_s16_lock),
                            onClick = viewModel::lock,
                            variant = GlueckButtonVariant.Secondary,
                        )

                        CardColumn {
                            SectionTitle(
                                if (content.notes.any { it.noteId == form.noteId }) {
                                    R.string.g1_s16_edit_note
                                } else {
                                    R.string.g1_s16_new_note
                                },
                            )
                            ActionRow {
                                Mood.entries.forEach {
                                    ChoiceChip(stringResource(moodRes(it)), form.mood == it) { viewModel.editForm(mood = it) }
                                }
                            }
                            GlueckTextField(
                                value = form.text,
                                onValueChange = { viewModel.editForm(text = it) },
                                label = stringResource(R.string.g1_s16_note_label),
                                singleLine = false,
                            )
                            GlueckButton(
                                text = stringResource(R.string.g1_save),
                                onClick = viewModel::saveNote,
                                enabled = form.text.isNotBlank(),
                            )
                        }

                        SectionTitle(R.string.g1_s16_notes)
                        if (content.notes.isEmpty()) BodyText(stringResource(R.string.g1_s16_empty), muted = true)
                        content.notes.forEach { note ->
                            CardColumn {
                                GlueckStatusBadge(stringResource(moodRes(note.mood)))
                                BodyText(note.text)
                                BodyText(formatTime(note.updatedAtEpochMillis), muted = true)
                                ActionRow {
                                    GlueckButton(
                                        text = stringResource(R.string.g1_edit),
                                        onClick = { viewModel.editNote(note) },
                                        variant = GlueckButtonVariant.Secondary,
                                    )
                                    GlueckButton(
                                        text = stringResource(R.string.g1_delete),
                                        onClick = { viewModel.deleteNote(note.noteId) },
                                        variant = GlueckButtonVariant.Secondary,
                                    )
                                }
                            }
                        }

                        CardColumn {
                            SectionTitle(R.string.g1_s16_data_title)
                            ToggleRow(
                                label = stringResource(R.string.g1_s16_ai_consent),
                                checked = content.aiConsent,
                                onCheckedChange = viewModel::setAiConsent,
                            )
                            BodyText(stringResource(R.string.g1_s16_scope_note), muted = true)
                            GlueckButton(
                                text = stringResource(R.string.g1_s16_delete_all),
                                onClick = { confirmDeleteAll = true },
                                enabled = content.notes.isNotEmpty(),
                                variant = GlueckButtonVariant.Danger,
                            )
                        }
                }
            }
        }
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
