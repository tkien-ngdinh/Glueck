package com.glueck.app.features.g4_care_coordination.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckGradientBackground
import com.glueck.app.core.ui.GlueckStatusBadge

/**
 * Shared top header for G4 detail screens with accessible back touch target and FAKE data badge.
 */
@Composable
fun G4ScreenHeader(
    title: String,
    subtitle: String? = null,
    onNavigateBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            if (onNavigateBack != null) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.sizeIn(
                        minWidth = spacing.minTouchTarget,
                        minHeight = spacing.minTouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.g4_back_content_desc),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            GlueckStatusBadge(
                text = stringResource(R.string.g4_fake_mode_badge),
                tone = GlueckBadgeTone.Info,
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Displays inline localized success/error feedback for G4 screen interactions.
 */
@Composable
fun G4FeedbackBanner(
    feedback: G4FeedbackMessage?,
    modifier: Modifier = Modifier,
) {
    if (feedback == null) return
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val container = if (feedback.isError) extended.dangerContainer else extended.successContainer
    val content = if (feedback.isError) extended.onDangerContainer else extended.onSuccessContainer
    val icon = if (feedback.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle

    GlueckCard(containerColor = container, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = content)
            Text(
                text = stringResource(feedback.messageRes),
                style = MaterialTheme.typography.bodyMedium,
                color = content,
            )
        }
    }
}

/**
 * Root G4 Hub screen allowing direct 1-tap navigation to S02, S09, S10, S22, and S23.
 */
@Composable
fun G4CareHubScreen(
    onOpenScreen: (GlueckScreen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val entries = listOf(
        Triple(GlueckScreen.S02AccessSharing, Icons.Rounded.Security, GlueckBadgeTone.Info),
        Triple(GlueckScreen.S09CareTasksHandoff, Icons.Rounded.TaskAlt, GlueckBadgeTone.Success),
        Triple(GlueckScreen.S10SupportShifts, Icons.Rounded.CalendarMonth, GlueckBadgeTone.Warning),
        Triple(GlueckScreen.S22SharedAssets, Icons.Rounded.MedicalServices, GlueckBadgeTone.Neutral),
        Triple(GlueckScreen.S23ShiftReplacement, Icons.Rounded.SwapHoriz, GlueckBadgeTone.Danger),
    )

    GlueckGradientBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            G4ScreenHeader(
                title = stringResource(R.string.g4_hub_title),
                subtitle = stringResource(R.string.g4_hub_subtitle),
            )

            entries.forEach { (screen, icon, tone) ->
                G4HubEntryCard(
                    screen = screen,
                    icon = icon,
                    tone = tone,
                    onOpen = { onOpenScreen(screen) },
                )
            }

            DisclaimerBanner()
        }
    }
}

@Composable
private fun G4HubEntryCard(
    screen: GlueckScreen,
    icon: ImageVector,
    tone: GlueckBadgeTone,
    onOpen: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    GlueckCard(onClick = onOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckStatusBadge(
                    text = "${screen.screenId.name} · ${screen.flowCode}",
                    tone = tone,
                    icon = icon,
                )
                Text(
                    text = screen.routePattern,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(screen.titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(screen.summaryRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GlueckButton(
                text = stringResource(R.string.g4_hub_open_action),
                onClick = onOpen,
                variant = GlueckButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(name = "G4 Hub Light", showBackground = true)
@Composable
private fun PreviewG4HubLight() {
    GlueckTheme(darkTheme = false, easyMode = false) { G4CareHubScreen(onOpenScreen = {}) }
}

@Preview(name = "G4 Hub Dark Easy", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewG4HubDarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { G4CareHubScreen(onOpenScreen = {}) }
}