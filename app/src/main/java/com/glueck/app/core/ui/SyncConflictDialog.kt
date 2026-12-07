package com.glueck.app.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.glueck.app.R
import com.glueck.app.core.contracts.SyncConflictItem
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.designsystem.GlueckTheme

/**
 * Shared app-wide dialog for resolving T03 offline sync conflicts.
 * Consumes Glueck semantic tokens, supports EasyMode typography & touch targets,
 * and presents clear Local vs Server comparison without hardcoded colors or emojis.
 */
@Composable
fun SyncConflictDialog(
    conflict: SyncConflictItem,
    onKeepLocal: () -> Unit,
    onKeepServer: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    localSummary: String = conflict.localPayloadJson,
    serverSummary: String = conflict.serverPayloadJson,
    baseSummary: String? = conflict.basePayloadJson,
    resolvingAction: SyncConflictResolution? = null,
) {
    val isResolving = resolvingAction != null
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    val badgeText = if (conflict.serverRevision != null) {
        stringResource(
            R.string.sync_conflict_badge_with_server,
            conflict.entityType,
            conflict.baseRevision,
            conflict.serverRevision,
        )
    } else {
        stringResource(
            R.string.sync_conflict_badge,
            conflict.entityType,
            conflict.baseRevision,
        )
    }

    Dialog(onDismissRequest = { if (!isResolving) onDismiss() }) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder),
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(spacing.xl),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = extended.warningContainer,
                        contentColor = extended.onWarningContainer,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SyncProblem,
                                contentDescription = stringResource(R.string.sync_conflict_icon_desc),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.sync_conflict_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                }

                GlueckStatusBadge(
                    text = badgeText,
                    tone = GlueckBadgeTone.Warning,
                )

                Text(
                    text = stringResource(R.string.sync_conflict_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ConflictVersionCard(
                    title = stringResource(R.string.sync_conflict_local_label),
                    summary = localSummary,
                    icon = Icons.Rounded.PhoneAndroid,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                )

                ConflictVersionCard(
                    title = stringResource(R.string.sync_conflict_server_label),
                    summary = serverSummary,
                    icon = Icons.Rounded.CloudDone,
                    containerColor = extended.infoContainer.copy(alpha = 0.55f),
                )

                if (!baseSummary.isNullOrBlank()) {
                    ConflictVersionCard(
                        title = stringResource(R.string.sync_conflict_base_label),
                        summary = baseSummary,
                        icon = Icons.Rounded.History,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    GlueckButton(
                        text = stringResource(R.string.sync_conflict_keep_local),
                        onClick = onKeepLocal,
                        variant = GlueckButtonVariant.Primary,
                        enabled = !isResolving,
                        loading = resolvingAction == SyncConflictResolution.KEEP_LOCAL,
                        leadingIcon = Icons.Rounded.PhoneAndroid,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    GlueckButton(
                        text = stringResource(R.string.sync_conflict_keep_server),
                        onClick = onKeepServer,
                        variant = GlueckButtonVariant.Secondary,
                        enabled = !isResolving,
                        loading = resolvingAction == SyncConflictResolution.KEEP_SERVER,
                        leadingIcon = Icons.Rounded.CloudDone,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    TextButton(
                        onClick = onDismiss,
                        enabled = !isResolving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = spacing.minTouchTarget),
                    ) {
                        Text(
                            text = stringResource(R.string.sync_conflict_defer),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictVersionCard(
    title: String,
    summary: String,
    icon: ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
) {
    val spacing = GlueckTheme.spacing
    GlueckCard(containerColor = containerColor) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
