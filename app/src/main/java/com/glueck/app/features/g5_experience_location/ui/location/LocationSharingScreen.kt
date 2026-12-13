package com.glueck.app.features.g5_experience_location.ui.location

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.ui.common.G5ActionRow
import com.glueck.app.features.g5_experience_location.ui.common.G5BodyText
import com.glueck.app.features.g5_experience_location.ui.common.G5CardColumn
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5HeroCard
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5Screen
import com.glueck.app.features.g5_experience_location.ui.common.G5SectionTitleText
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.ui.common.g5FormatTime

@Composable
fun LocationSharingRoute(
    onBack: () -> Unit,
    viewModel: LocationSharingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val mode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val ttl by viewModel.selectedTtl.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val isError by viewModel.isErrorMessage.collectAsStateWithLifecycle()

    LocationSharingScreen(
        state = state,
        selectedMode = mode,
        selectedTtl = ttl,
        busy = busy,
        messageRes = message,
        isErrorMessage = isError,
        onBack = onBack,
        onRetry = viewModel::retry,
        onSelectMode = viewModel::selectMode,
        onSelectTtl = viewModel::selectTtl,
        onStartSharing = viewModel::startSharing,
        onUpdatePoint = viewModel::simulatePointUpdate,
        onStopSharing = viewModel::stopSharing,
    )
}

@Composable
fun LocationSharingScreen(
    state: UiState<List<LocationShareSession>>,
    selectedMode: LocationShareMode,
    selectedTtl: LocationShareTtl,
    busy: Boolean,
    messageRes: Int?,
    isErrorMessage: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectMode: (LocationShareMode) -> Unit,
    onSelectTtl: (LocationShareTtl) -> Unit,
    onStartSharing: () -> Unit,
    onUpdatePoint: (String) -> Unit,
    onStopSharing: (String) -> Unit,
) {
    G5Screen(titleRes = GlueckScreen.S24LocationSharing.titleRes, onBack = onBack) {
        G5CardColumn {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                G5BodyText(stringResource(R.string.g5_s24_privacy_notice))
            }
        }

        G5Notice(messageRes, isError = isErrorMessage)

        G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s24_empty) { sessions ->
            val activeSession = sessions.firstOrNull { it.status == LocationShareStatus.ACTIVE }

            if (activeSession != null) {
                ActiveLocationHeroCard(
                    session = activeSession,
                    busy = busy,
                    onUpdatePoint = { onUpdatePoint(activeSession.shareId) },
                    onStopSharing = { onStopSharing(activeSession.shareId) },
                )
            } else {
                StartSharingCard(
                    selectedMode = selectedMode,
                    selectedTtl = selectedTtl,
                    busy = busy,
                    onSelectMode = onSelectMode,
                    onSelectTtl = onSelectTtl,
                    onStartSharing = onStartSharing,
                )
            }

            if (sessions.isNotEmpty()) {
                G5SectionTitleText(stringResource(R.string.g5_s24_sessions_title, sessions.size))
                sessions.forEach { session ->
                    LocationSessionCard(session)
                }
            }
        }
    }
}

@Composable
private fun ActiveLocationHeroCard(
    session: LocationShareSession,
    busy: Boolean,
    onUpdatePoint: () -> Unit,
    onStopSharing: () -> Unit,
) {
    G5HeroCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                Icon(imageVector = Icons.Rounded.MyLocation, contentDescription = null)
                Text(
                    text = stringResource(R.string.g5_s24_map_preview),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            GlueckStatusBadge(
                text = stringResource(R.string.g5_s24_status_active),
                tone = GlueckBadgeTone.Success,
                icon = Icons.Rounded.LocationOn,
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                modifier = Modifier.padding(GlueckTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs),
            ) {
                val point = session.latestPoint
                if (point != null) {
                    Text(
                        text = stringResource(
                            R.string.g5_s24_coords,
                            point.latitude,
                            point.longitude,
                            point.accuracyMeters.toInt(),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.g5_s24_coords_hidden),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                G5BodyText(
                    stringResource(R.string.g5_s24_expires_at, g5FormatTime(session.expiresAtEpochMillis)),
                    muted = true,
                )
            }
        }

        GlueckButton(
            text = stringResource(R.string.g5_s24_stop_now),
            onClick = onStopSharing,
            variant = GlueckButtonVariant.Danger,
            enabled = !busy,
            loading = busy,
            leadingIcon = Icons.Rounded.Stop,
            modifier = Modifier.fillMaxWidth(),
        )

        if (session.mode == LocationShareMode.LIVE) {
            GlueckButton(
                text = stringResource(R.string.g5_s24_update_point),
                onClick = onUpdatePoint,
                enabled = !busy,
                variant = GlueckButtonVariant.Secondary,
                leadingIcon = Icons.Rounded.MyLocation,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun StartSharingCard(
    selectedMode: LocationShareMode,
    selectedTtl: LocationShareTtl,
    busy: Boolean,
    onSelectMode: (LocationShareMode) -> Unit,
    onSelectTtl: (LocationShareTtl) -> Unit,
    onStartSharing: () -> Unit,
) {
    G5CardColumn {
        Text(
            text = stringResource(R.string.g5_s24_mode_label),
            style = MaterialTheme.typography.titleSmall,
        )
        G5ActionRow {
            G5ChoiceChip(
                label = stringResource(R.string.g5_s24_mode_live),
                selected = selectedMode == LocationShareMode.LIVE,
                onClick = { onSelectMode(LocationShareMode.LIVE) },
            )
            G5ChoiceChip(
                label = stringResource(R.string.g5_s24_mode_snapshot),
                selected = selectedMode == LocationShareMode.SNAPSHOT,
                onClick = { onSelectMode(LocationShareMode.SNAPSHOT) },
            )
        }

        Text(
            text = stringResource(R.string.g5_s24_ttl_label),
            style = MaterialTheme.typography.titleSmall,
        )
        G5ActionRow {
            listOf(
                LocationShareTtl.MINUTES_15 to R.string.g5_s24_ttl_15,
                LocationShareTtl.MINUTES_30 to R.string.g5_s24_ttl_30,
                LocationShareTtl.MINUTES_60 to R.string.g5_s24_ttl_60,
            ).forEach { (ttl, labelRes) ->
                G5ChoiceChip(
                    label = stringResource(labelRes),
                    selected = selectedTtl == ttl,
                    onClick = { onSelectTtl(ttl) },
                )
            }
        }

        GlueckButton(
            text = stringResource(R.string.g5_s24_start),
            onClick = onStartSharing,
            loading = busy,
            leadingIcon = Icons.Rounded.PlayArrow,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun LocationSessionCard(session: LocationShareSession) {
    val (statusRes, tone, icon) = when (session.status) {
        LocationShareStatus.ACTIVE -> Triple(R.string.g5_s24_status_active, GlueckBadgeTone.Success, Icons.Rounded.LocationOn)
        LocationShareStatus.STOPPED -> Triple(R.string.g5_s24_status_stopped, GlueckBadgeTone.Neutral, Icons.Rounded.Stop)
        LocationShareStatus.EXPIRED -> Triple(R.string.g5_s24_status_expired, GlueckBadgeTone.Warning, Icons.Rounded.Schedule)
        LocationShareStatus.REVOKED -> Triple(R.string.g5_s24_status_revoked, GlueckBadgeTone.Danger, Icons.Rounded.Block)
    }

    G5CardColumn {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(
                    if (session.mode == LocationShareMode.LIVE) R.string.g5_s24_mode_live
                    else R.string.g5_s24_mode_snapshot,
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            GlueckStatusBadge(text = stringResource(statusRes), tone = tone, icon = icon)
        }
        val point = session.latestPoint
        if (point != null) {
            G5BodyText(
                stringResource(
                    R.string.g5_s24_coords,
                    point.latitude,
                    point.longitude,
                    point.accuracyMeters.toInt(),
                ),
            )
        } else {
            G5BodyText(stringResource(R.string.g5_s24_coords_hidden), muted = true)
        }
        G5BodyText(
            stringResource(R.string.g5_s24_expires_at, g5FormatTime(session.expiresAtEpochMillis)),
            muted = true,
        )
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LocationSharingScreenPreview() {
    GlueckTheme {
        LocationSharingScreen(
            state = UiState.Success(
                listOf(
                    LocationShareSession(
                        shareId = "loc-1",
                        ownerAccountId = "fake-owner-001",
                        profileId = "profile-self-001",
                        deviceId = "device-demo-01",
                        mode = LocationShareMode.LIVE,
                        ttl = LocationShareTtl.MINUTES_30,
                        status = LocationShareStatus.ACTIVE,
                        createdAtEpochMillis = 0L,
                        expiresAtEpochMillis = 1_800_000L,
                        latestPoint = LocationPoint(10.7626, 106.6602, 12f, 0L, 1L),
                    ),
                ),
            ),
            selectedMode = LocationShareMode.LIVE,
            selectedTtl = LocationShareTtl.MINUTES_30,
            busy = false,
            messageRes = null,
            isErrorMessage = false,
            onBack = {},
            onRetry = {},
            onSelectMode = {},
            onSelectTtl = {},
            onStartSharing = {},
            onUpdatePoint = {},
            onStopSharing = {},
        )
    }
}
