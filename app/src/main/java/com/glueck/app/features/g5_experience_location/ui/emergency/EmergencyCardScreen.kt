package com.glueck.app.features.g5_experience_location.ui.emergency

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bloodtype
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.model.EmergencyContact
import com.glueck.app.features.g5_experience_location.ui.common.G5BodyText
import com.glueck.app.features.g5_experience_location.ui.common.G5CardColumn
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5IconBox
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5Screen
import com.glueck.app.features.g5_experience_location.ui.common.G5SectionTitle
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.ui.common.G5WarningCard
import com.glueck.app.features.g5_experience_location.ui.common.g5FormatTime

@Composable
fun EmergencyCardRoute(
    onBack: () -> Unit,
    viewModel: EmergencyCardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val simulateStale by viewModel.simulateStale.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    EmergencyCardScreen(
        state = state,
        simulateStale = simulateStale,
        messageRes = message,
        onBack = onBack,
        onRetry = viewModel::retry,
        onToggleSimulateStale = viewModel::toggleSimulateStale,
        onCall115 = viewModel::triggerEmergencyCall115,
    )
}

@Composable
fun EmergencyCardScreen(
    state: UiState<EmergencyCardSnapshot>,
    simulateStale: Boolean,
    messageRes: Int?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleSimulateStale: () -> Unit,
    onCall115: () -> Unit,
) {
    G5Screen(titleRes = GlueckScreen.S12EmergencyCard.titleRes, onBack = onBack) {
        G5WarningCard(isDanger = true) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                Icon(imageVector = Icons.Rounded.Warning, contentDescription = null)
                Text(
                    text = stringResource(R.string.g5_s12_not_medical_emergency),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            GlueckButton(
                text = stringResource(R.string.g5_s12_call_115),
                onClick = onCall115,
                variant = GlueckButtonVariant.Danger,
                leadingIcon = Icons.Rounded.Call,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        G5Notice(messageRes)

        G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s12_empty) { card ->
            val updatedLabel = g5FormatTime(card.sourceUpdatedAtEpochMillis)
            if (card.isStaleSource) {
                G5WarningCard(isDanger = false) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                    ) {
                        Icon(imageVector = Icons.Rounded.Warning, contentDescription = null)
                        Text(
                            text = stringResource(R.string.g5_s12_stale_warning, updatedLabel),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else {
                GlueckStatusBadge(
                    text = stringResource(R.string.g5_s12_source_fresh, updatedLabel),
                    tone = GlueckBadgeTone.Success,
                    icon = Icons.Rounded.CheckCircle,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            G5ChoiceChip(
                label = stringResource(R.string.g5_s12_toggle_stale),
                selected = simulateStale,
                onClick = onToggleSimulateStale,
            )

            G5CardColumn {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = card.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    GlueckStatusBadge(
                        text = stringResource(R.string.g5_s12_blood_type, card.bloodType),
                        tone = GlueckBadgeTone.Danger,
                        icon = Icons.Rounded.Bloodtype,
                    )
                }

                HorizontalDivider()

                G5SectionTitle(R.string.g5_s12_allergies)
                card.allergies.forEach { G5BodyText(it) }

                HorizontalDivider()

                G5SectionTitle(R.string.g5_s12_conditions)
                card.conditions.forEach { G5BodyText(it) }
            }

            G5CardColumn {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                ) {
                    G5IconBox(icon = Icons.Rounded.LocalPharmacy)
                    G5SectionTitle(R.string.g5_s12_medications)
                }
                card.activeMedications.forEach { G5BodyText(it) }

                card.latestVitalsSummary?.let { vitals ->
                    HorizontalDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                    ) {
                        G5IconBox(icon = Icons.Rounded.Favorite)
                        Column {
                            G5SectionTitle(R.string.g5_s12_latest_vitals)
                            G5BodyText(vitals)
                        }
                    }
                }
            }

            G5SectionTitle(R.string.g5_s12_contacts)
            G5CardColumn {
                card.contacts.forEachIndexed { index, contact ->
                    if (index > 0) HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = contact.name, style = MaterialTheme.typography.titleSmall)
                            G5BodyText(contact.relation, muted = true)
                        }
                        GlueckStatusBadge(
                            text = contact.phone,
                            tone = GlueckBadgeTone.Info,
                            icon = Icons.Rounded.Call,
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EmergencyCardScreenPreview() {
    GlueckTheme {
        EmergencyCardScreen(
            state = UiState.Success(
                EmergencyCardSnapshot(
                    profileId = "profile-self-001",
                    displayName = "Ông Nguyễn Văn An (1952)",
                    bloodType = "O+",
                    allergies = listOf("Penicillin", "Hải sản có vỏ"),
                    conditions = listOf("Tăng huyết áp", "Đái tháo đường type 2"),
                    activeMedications = listOf("Metformin 500mg - 1 viên sau ăn sáng"),
                    latestVitalsSummary = "Huyết áp: 128/78 mmHg",
                    contacts = listOf(EmergencyContact("Chị Minh", "Con gái", "0903 112 233")),
                    sourceUpdatedAtEpochMillis = 1_700_000_000_000L,
                    isStaleSource = true,
                ),
            ),
            simulateStale = true,
            messageRes = null,
            onBack = {},
            onRetry = {},
            onToggleSimulateStale = {},
            onCall115 = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun EmergencyCardEasyModePreview() {
    GlueckTheme(easyMode = true) {
        EmergencyCardScreen(
            state = UiState.Success(
                EmergencyCardSnapshot(
                    profileId = "profile-self-001",
                    displayName = "Ông Nguyễn Văn An (1952)",
                    bloodType = "O+",
                    allergies = listOf("Penicillin"),
                    conditions = listOf("Tăng huyết áp"),
                    activeMedications = listOf("Metformin 500mg"),
                    latestVitalsSummary = "Huyết áp: 128/78 mmHg",
                    contacts = listOf(EmergencyContact("Chị Minh", "Con gái", "0903 112 233")),
                    sourceUpdatedAtEpochMillis = 1_700_000_000_000L,
                    isStaleSource = false,
                ),
            ),
            simulateStale = false,
            messageRes = null,
            onBack = {},
            onRetry = {},
            onToggleSimulateStale = {},
            onCall115 = {},
        )
    }
}
