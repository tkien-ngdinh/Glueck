package com.glueck.app.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModulePlaceholderScreen(
    @StringRes titleRes: Int,
    @StringRes descriptionRes: Int,
    @StringRes ownerRes: Int,
    @StringRes featuresRes: Int,
    packageName: String,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        GlueckCard(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = stringResource(descriptionRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(modifier = Modifier.height(spacing.xs))
                Text(
                    text = stringResource(
                        R.string.placeholder_owner_label,
                        stringResource(ownerRes),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    GlueckStatusBadge(
                        text = stringResource(R.string.placeholder_package_label, packageName),
                        tone = GlueckBadgeTone.Info,
                    )
                    GlueckStatusBadge(
                        text = stringResource(
                            R.string.placeholder_features_label,
                            stringResource(featuresRes),
                        ),
                        tone = GlueckBadgeTone.Neutral,
                    )
                }
            }
        }

        GlueckCard {
            Column(
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.state_empty_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.state_empty_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        DisclaimerBanner()
    }
}
