package com.glueck.app.features.g5_experience_location.ui.home

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.SyncConflictItem
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.SyncConflictDialog
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.model.FamilyQueueItem
import com.glueck.app.features.g5_experience_location.model.QueueCategory
import com.glueck.app.features.g5_experience_location.model.WidgetPreviewData
import com.glueck.app.features.g5_experience_location.ui.common.G5ActionRow
import com.glueck.app.features.g5_experience_location.ui.common.G5BodyText
import com.glueck.app.features.g5_experience_location.ui.common.G5CardColumn
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5HeroCard
import com.glueck.app.features.g5_experience_location.ui.common.G5IconBox
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5Screen
import com.glueck.app.features.g5_experience_location.ui.common.G5SectionTitle
import com.glueck.app.features.g5_experience_location.ui.common.G5SectionTitleText
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.ui.common.g5AccountLabel
import com.glueck.app.features.g5_experience_location.ui.common.g5RoleLabelRes

@Composable
fun G5HomeRoute(
    onOpen: (GlueckScreen, String?) -> Unit,
    viewModel: G5HomeViewModel = hiltViewModel(),
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val easyMode by viewModel.easyMode.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val conflicts by viewModel.conflicts.collectAsStateWithLifecycle()
    val showDialog by viewModel.showConflictDialog.collectAsStateWithLifecycle()
    val resolving by viewModel.resolvingAction.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    G5HomeScreen(
        session = session,
        easyMode = easyMode,
        state = state,
        conflicts = conflicts,
        showConflictDialog = showDialog,
        resolvingAction = resolving,
        messageRes = message,
        onSignIn = viewModel::signIn,
        onSignOut = viewModel::signOut,
        onToggleEasyMode = viewModel::setEasyMode,
        onRetry = viewModel::retry,
        onSimulateConflict = viewModel::simulateSyncConflict,
        onOpenConflictDialog = viewModel::openConflictDialog,
        onDismissConflictDialog = viewModel::dismissConflictDialog,
        onResolveConflict = viewModel::resolveConflict,
        onOpen = onOpen,
    )
}

@Composable
fun G5HomeScreen(
    session: UserSession,
    easyMode: Boolean,
    state: UiState<FamilyHomeSnapshot>,
    conflicts: List<SyncConflictItem>,
    showConflictDialog: Boolean,
    resolvingAction: SyncConflictResolution?,
    messageRes: Int?,
    onSignIn: (CareRole) -> Unit,
    onSignOut: () -> Unit,
    onToggleEasyMode: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onSimulateConflict: () -> Unit,
    onOpenConflictDialog: () -> Unit,
    onDismissConflictDialog: () -> Unit,
    onResolveConflict: (String, SyncConflictResolution) -> Unit,
    onOpen: (GlueckScreen, String?) -> Unit,
) {
    val activeConflict = conflicts.firstOrNull()
    if (showConflictDialog && activeConflict != null) {
        SyncConflictDialog(
            conflict = activeConflict,
            onKeepLocal = { onResolveConflict(activeConflict.operationId, SyncConflictResolution.KEEP_LOCAL) },
            onKeepServer = { onResolveConflict(activeConflict.operationId, SyncConflictResolution.KEEP_SERVER) },
            onDismiss = onDismissConflictDialog,
            resolvingAction = resolvingAction,
        )
    }

    G5Screen(
        titleRes = GlueckScreen.byScreenId(ScreenId.S13).titleRes,
        onBack = null,
        subtitle = stringResource(R.string.g5_simulated_subtitle),
    ) {
        G5Notice(messageRes)

        G5CardColumn {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                ) {
                    Icon(imageVector = Icons.Rounded.Person, contentDescription = null)
                    Text(
                        text = stringResource(R.string.g5_s13_session_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (session.isSignedIn) {
                    GlueckStatusBadge(
                        text = g5AccountLabel(session.uid),
                        tone = GlueckBadgeTone.Success,
                    )
                }
            }
            G5BodyText(
                if (session.isSignedIn) {
                    stringResource(R.string.g5_s13_signed_in_as, g5AccountLabel(session.uid))
                } else {
                    stringResource(R.string.g5_s13_signed_out)
                },
            )
            G5ActionRow {
                CareRole.entries.forEach { role ->
                    G5RoleChip(
                        role = role,
                        selected = session.isSignedIn && session.defaultRole == role,
                        onClick = { onSignIn(role) },
                    )
                }
            }
            if (session.isSignedIn) {
                GlueckButton(
                    text = stringResource(R.string.g5_s13_sign_out),
                    onClick = onSignOut,
                    variant = GlueckButtonVariant.Secondary,
                )
            }
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.g5_s13_easy_mode_label),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    G5BodyText(stringResource(R.string.g5_s13_easy_mode_desc), muted = true)
                }
                Switch(
                    checked = easyMode,
                    onCheckedChange = onToggleEasyMode,
                )
            }
        }

        val profileId = session.activeProfileId ?: "profile-self-001"
        val s12 = GlueckScreen.byScreenId(ScreenId.S12)
        val s14 = GlueckScreen.byScreenId(ScreenId.S14)
        val s15 = GlueckScreen.byScreenId(ScreenId.S15)
        val s24 = GlueckScreen.byScreenId(ScreenId.S24)

        G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s13_queue_empty) { snapshot ->
            G5HeroCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(imageVector = Icons.Rounded.Widgets, contentDescription = null)
                        Text(
                            text = stringResource(R.string.g5_s13_widget_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    if (snapshot.widget.conflictCount > 0) {
                        GlueckStatusBadge(
                            text = stringResource(R.string.g5_s13_widget_conflict_alert, snapshot.widget.conflictCount),
                            tone = GlueckBadgeTone.Warning,
                            icon = Icons.Rounded.SyncProblem,
                        )
                    } else {
                        GlueckStatusBadge(
                            text = stringResource(R.string.g5_s13_widget_sync_ok),
                            tone = GlueckBadgeTone.Success,
                            icon = Icons.Rounded.CheckCircle,
                        )
                    }
                }
                Text(
                    text = snapshot.widget.profileName,
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = stringResource(
                        R.string.g5_s13_widget_next_med,
                        snapshot.widget.nextMedicationTitle ?: "Metformin 500mg",
                        snapshot.widget.nextMedicationTime ?: "19:00",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                GlueckButton(
                    text = stringResource(R.string.g5_s13_widget_open_ice),
                    onClick = { onOpen(s12, profileId) },
                    leadingIcon = Icons.Rounded.Favorite,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            G5SectionTitleText(stringResource(R.string.g5_s13_queue_title, snapshot.queue.size))
            G5CardColumn {
                snapshot.queue.forEachIndexed { index, item ->
                    if (index > 0) HorizontalDivider()
                    QueueItemRow(
                        item = item,
                        onClick = {
                            when (item.targetScreen) {
                                ScreenId.S13 -> onOpenConflictDialog()
                                ScreenId.S12 -> onOpen(s12, profileId)
                                ScreenId.S14 -> onOpen(s14, profileId)
                                ScreenId.S24 -> onOpen(s24, null)
                                else -> Unit
                            }
                        },
                    )
                }
            }

            G5CardColumn {
                G5SectionTitle(R.string.g5_s13_conflict_section)
                G5ActionRow {
                    GlueckButton(
                        text = stringResource(R.string.g5_s13_trigger_conflict),
                        onClick = onSimulateConflict,
                        variant = GlueckButtonVariant.Secondary,
                        leadingIcon = Icons.Rounded.SyncProblem,
                    )
                    if (activeConflict != null) {
                        GlueckButton(
                            text = stringResource(R.string.g5_s13_open_conflict_dialog),
                            onClick = onOpenConflictDialog,
                            leadingIcon = Icons.Rounded.SyncProblem,
                        )
                    }
                }
            }
        }

        G5SectionTitle(R.string.g5_s13_shortcuts_title)
        G5DestinationCard(s12, Icons.Rounded.Favorite) { onOpen(it, profileId) }
        G5DestinationCard(s14, Icons.Rounded.SmartToy) { onOpen(it, profileId) }
        G5DestinationCard(s15, Icons.Rounded.AutoStories) { onOpen(it, null) }
        G5DestinationCard(s24, Icons.Rounded.LocationOn) { onOpen(it, null) }

        DisclaimerBanner()
    }
}

@Composable
private fun G5RoleChip(
    role: CareRole,
    selected: Boolean,
    onClick: () -> Unit,
) {
    G5ChoiceChip(
        label = stringResource(g5RoleLabelRes(role)),
        selected = selected,
        onClick = onClick,
    )
}

@Composable
private fun QueueItemRow(
    item: FamilyQueueItem,
    onClick: () -> Unit,
) {
    val icon = when (item.category) {
        QueueCategory.MEDICATION -> Icons.Rounded.Medication
        QueueCategory.HEALTH -> Icons.Rounded.Favorite
        QueueCategory.SYNC -> Icons.Rounded.SyncProblem
        QueueCategory.LOCATION -> Icons.Rounded.LocationOn
    }
    GlueckCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md),
        ) {
            G5IconBox(icon = icon)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.title, style = MaterialTheme.typography.titleSmall)
                G5BodyText(item.subtitle, muted = true)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun G5DestinationCard(
    screen: GlueckScreen,
    icon: ImageVector,
    onClick: (GlueckScreen) -> Unit,
) {
    GlueckCard(onClick = { onClick(screen) }) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md),
        ) {
            G5IconBox(icon = icon)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs),
            ) {
                Text(
                    text = "${screen.screenId.name} - ${stringResource(screen.titleRes)}",
                    style = MaterialTheme.typography.titleSmall,
                )
                G5BodyText(stringResource(screen.summaryRes), muted = true)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun G5HomeScreenPreview() {
    GlueckTheme {
        G5HomeScreen(
            session = UserSession(
                uid = "fake-owner-001",
                displayName = "Owner",
                email = "owner@glueck.local",
                isSignedIn = true,
                activeProfileId = "profile-self-001",
                defaultRole = CareRole.OWNER,
            ),
            easyMode = false,
            state = UiState.Success(
                FamilyHomeSnapshot(
                    profileId = "profile-self-001",
                    profileName = "Ông Nguyễn Văn An",
                    queue = listOf(
                        FamilyQueueItem(
                            id = "q1",
                            title = "Metformin 500mg",
                            subtitle = "Liều thuốc buổi tối 19:00",
                            category = QueueCategory.MEDICATION,
                            urgent = true,
                            targetScreen = ScreenId.S14,
                        ),
                    ),
                    widget = WidgetPreviewData(
                        profileName = "Ông Nguyễn Văn An",
                        nextMedicationTitle = "Metformin 500mg",
                        nextMedicationTime = "19:00",
                        pendingSyncCount = 0,
                        conflictCount = 0,
                        activeLocationShareCount = 0,
                    ),
                ),
            ),
            conflicts = emptyList(),
            showConflictDialog = false,
            resolvingAction = null,
            messageRes = null,
            onSignIn = {},
            onSignOut = {},
            onToggleEasyMode = {},
            onRetry = {},
            onSimulateConflict = {},
            onOpenConflictDialog = {},
            onDismissConflictDialog = {},
            onResolveConflict = { _, _ -> },
            onOpen = { _, _ -> },
        )
    }
}
