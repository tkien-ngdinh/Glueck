package com.glueck.app.features.g4_care_coordination.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.DisclaimerBanner
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.ui.common.G4ActionRow
import com.glueck.app.features.g4_care_coordination.ui.common.G4BodyText
import com.glueck.app.features.g4_care_coordination.ui.common.G4ChoiceChip
import com.glueck.app.features.g4_care_coordination.ui.common.G4HeroCard
import com.glueck.app.features.g4_care_coordination.ui.common.G4IconBox
import com.glueck.app.features.g4_care_coordination.ui.common.G4Screen
import com.glueck.app.features.g4_care_coordination.ui.common.G4SectionTitle
import com.glueck.app.features.g4_care_coordination.ui.common.g4AccountLabel
import com.glueck.app.features.g4_care_coordination.ui.common.g4RoleLabelRes

@Composable
fun G4HomeRoute(
    onOpen: (GlueckScreen, String?) -> Unit,
    viewModel: G4HomeViewModel = hiltViewModel(),
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    G4HomeScreen(session, viewModel::signIn, viewModel::signOut, onOpen)
}

@Composable
fun G4HomeScreen(
    session: UserSession,
    onSignIn: (CareRole) -> Unit,
    onSignOut: () -> Unit,
    onOpen: (GlueckScreen, String?) -> Unit,
) {
    G4Screen(
        titleRes = R.string.module_g4_title,
        onBack = null,
        subtitle = stringResource(R.string.g4_simulated_badge),
    ) {
        G4HeroCard {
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
                        text = stringResource(R.string.g4_home_session),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (session.isSignedIn) {
                    GlueckStatusBadge(
                        text = g4AccountLabel(session.uid),
                        tone = GlueckBadgeTone.Success,
                    )
                }
            }
            Text(
                text = if (session.isSignedIn) {
                    stringResource(R.string.g4_home_signed_in_as, g4AccountLabel(session.uid))
                } else {
                    stringResource(R.string.g4_home_signed_out)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            G4ActionRow {
                CareRole.entries.forEach { role ->
                    G4ChoiceChip(
                        label = stringResource(g4RoleLabelRes(role)),
                        selected = session.isSignedIn && session.defaultRole == role,
                        onClick = { onSignIn(role) },
                    )
                }
            }
            if (session.isSignedIn) {
                GlueckButton(
                    text = stringResource(R.string.g4_home_sign_out),
                    onClick = onSignOut,
                    variant = GlueckButtonVariant.Secondary,
                )
            }
        }

        G4SectionTitle(R.string.g4_home_screens_title)

        val profileId = session.activeProfileId ?: FakeAccessChecker.DEFAULT_PROFILE_ID
        G4DestinationCard(
            screen = GlueckScreen.byScreenId(ScreenId.S02),
            icon = Icons.Rounded.Security,
        ) { onOpen(it, profileId) }
        G4DestinationCard(
            screen = GlueckScreen.byScreenId(ScreenId.S09),
            icon = Icons.Rounded.Checklist,
        ) { onOpen(it, profileId) }
        G4DestinationCard(
            screen = GlueckScreen.byScreenId(ScreenId.S10),
            icon = Icons.Rounded.CalendarMonth,
        ) { onOpen(it, it.defaultSampleArg) }
        G4DestinationCard(
            screen = GlueckScreen.byScreenId(ScreenId.S22),
            icon = Icons.Rounded.QrCodeScanner,
        ) { onOpen(it, it.defaultSampleArg) }
        G4DestinationCard(
            screen = GlueckScreen.byScreenId(ScreenId.S23),
            icon = Icons.Rounded.SwapHoriz,
        ) { onOpen(it, it.defaultSampleArg) }

        DisclaimerBanner()
    }
}

@Composable
private fun G4DestinationCard(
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
            G4IconBox(icon = icon)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.xs),
            ) {
                Text(
                    text = "${screen.screenId.name} - ${stringResource(screen.titleRes)}",
                    style = MaterialTheme.typography.titleSmall,
                )
                G4BodyText(stringResource(screen.summaryRes), muted = true)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
