package com.glueck.app.core.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme

/**
 * Reference UI showcase screens (S04 List, S07 Form, S12 Priority Info) with mock data
 * so all 5 feature packages can align on hierarchy, spacing, Light/Dark, and EasyMode.
 */

@Composable
fun ShowcaseS04MedicationSchedule(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    GlueckGradientBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                text = stringResource(R.string.showcase_s04_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )

            // Primary focal point: next due medication dose
            GlueckCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.showcase_s04_due_time),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        GlueckStatusBadge(
                            text = stringResource(R.string.showcase_s04_due_soon),
                            tone = GlueckBadgeTone.Warning,
                            icon = Icons.Rounded.Schedule,
                        )
                    }
                    Text(
                        text = "Metformin 500mg",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s04_due_dose),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        GlueckButton(
                            text = stringResource(R.string.showcase_s04_action_taken),
                            onClick = {},
                            variant = GlueckButtonVariant.Primary,
                            leadingIcon = Icons.Rounded.Check,
                            modifier = Modifier.weight(1f),
                        )
                        GlueckButton(
                            text = stringResource(R.string.showcase_s04_action_snooze),
                            onClick = {},
                            variant = GlueckButtonVariant.Secondary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.showcase_s04_other_doses),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.showcase_s04_progress),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // Grouped medication list inside a single card separated by HorizontalDivider
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Medication,
                                contentDescription = null,
                                modifier = Modifier.padding(spacing.sm),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Amlodipine 5mg",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.showcase_s04_dose_1_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        GlueckStatusBadge(
                            text = stringResource(R.string.showcase_s04_action_taken),
                            tone = GlueckBadgeTone.Success,
                            icon = Icons.Rounded.Check,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Medication,
                                contentDescription = null,
                                modifier = Modifier.padding(spacing.sm),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Atorvastatin 20mg",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.showcase_s04_dose_2_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        GlueckStatusBadge(
                            text = stringResource(R.string.showcase_s04_waiting),
                            tone = GlueckBadgeTone.Neutral,
                        )
                    }
                }
            }

            DisclaimerBanner()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShowcaseS07HealthLogForm(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            text = stringResource(R.string.showcase_s07_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            val chipShape = RoundedCornerShape(999.dp)
            FilterChip(
                selected = true,
                onClick = {},
                shape = chipShape,
                label = { Text(stringResource(R.string.showcase_s07_chip_bp)) },
                modifier = Modifier.heightIn(min = spacing.minTouchTarget),
            )
            FilterChip(
                selected = false,
                onClick = {},
                shape = chipShape,
                label = { Text(stringResource(R.string.showcase_s07_chip_glucose)) },
                modifier = Modifier.heightIn(min = spacing.minTouchTarget),
            )
            FilterChip(
                selected = false,
                onClick = {},
                shape = chipShape,
                label = { Text(stringResource(R.string.showcase_s07_chip_hr)) },
                modifier = Modifier.heightIn(min = spacing.minTouchTarget),
            )
        }

        GlueckTextField(
            value = "128",
            onValueChange = {},
            label = stringResource(R.string.showcase_s07_systolic_label),
            supportingText = stringResource(R.string.showcase_s07_systolic_hint),
        )
        GlueckTextField(
            value = "210",
            onValueChange = {},
            label = stringResource(R.string.showcase_s07_diastolic_label),
            errorMessage = stringResource(R.string.showcase_s07_diastolic_error),
        )
        GlueckTextField(
            value = stringResource(R.string.showcase_s07_note_sample),
            onValueChange = {},
            label = stringResource(R.string.showcase_s07_note_label),
            singleLine = false,
        )

        Spacer(modifier = Modifier.height(spacing.xs))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {},
                modifier = Modifier.heightIn(min = spacing.minTouchTarget),
            ) {
                Text(
                    text = stringResource(R.string.showcase_s07_action_cancel),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            GlueckButton(
                text = stringResource(R.string.showcase_s07_action_save),
                onClick = {},
                variant = GlueckButtonVariant.Primary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShowcaseS12EmergencyCard(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text(
            text = stringResource(R.string.showcase_s12_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                Text(
                    text = stringResource(R.string.showcase_s12_patient),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = extended.danger,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s12_allergy_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = extended.danger,
                        )
                    }
                    Text(
                        text = "Penicillin",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = stringResource(R.string.showcase_s12_blood_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "O+",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = stringResource(R.string.showcase_s12_contact_sub),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    GlueckButton(
                        text = stringResource(R.string.showcase_s12_action_call),
                        onClick = {},
                        variant = GlueckButtonVariant.Danger,
                        leadingIcon = Icons.Rounded.Call,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Text(
                    text = stringResource(R.string.showcase_s12_meds_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Metformin 500mg",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s12_med_1_schedule),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Amlodipine 5mg",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s12_med_2_schedule),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        DisclaimerBanner()
    }
}

@Preview(name = "S04 Light Normal", showBackground = true)
@Composable
private fun PreviewS04LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS04DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Light EasyMode", showBackground = true)
@Composable
private fun PreviewS04LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS04DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S07 Light Normal", showBackground = true)
@Composable
private fun PreviewS07LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS07DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Light EasyMode", showBackground = true)
@Composable
private fun PreviewS07LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS07DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S12 Light Normal", showBackground = true)
@Composable
private fun PreviewS12LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS12EmergencyCard() }
}

@Preview(name = "S12 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS12DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS12EmergencyCard() }
}

@Preview(name = "S12 Light EasyMode", showBackground = true)
@Composable
private fun PreviewS12LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS12EmergencyCard() }
}

@Preview(name = "S12 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewS12DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS12EmergencyCard() }
}
