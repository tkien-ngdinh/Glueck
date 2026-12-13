package com.glueck.app.features.g5_experience_location.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.UiStateHost
import java.text.DateFormat
import java.util.Date

@Composable
fun G5Screen(
    @StringRes titleRes: Int,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GlueckTheme.spacing
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.size(spacing.minTouchTarget)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
fun <T> G5StateHost(
    state: UiState<T>,
    onRetry: () -> Unit,
    @StringRes emptyRes: Int,
    content: @Composable (T) -> Unit,
) {
    if (state == UiState.Empty) {
        GlueckCard {
            Text(stringResource(emptyRes), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    UiStateHost(state = state, onRetry = onRetry, modifier = Modifier.fillMaxWidth()) { data ->
        Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md)) {
            content(data)
        }
    }
}

@Composable
fun G5SectionTitle(@StringRes textRes: Int) {
    G5SectionTitleText(stringResource(textRes))
}

@Composable
fun G5SectionTitleText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
fun G5BodyText(text: String, muted: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
    )
}

@Composable
fun G5HeroCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlueckCard(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer) {
            Column(
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                content = content,
            )
        }
    }
}

@Composable
fun G5WarningCard(
    modifier: Modifier = Modifier,
    isDanger: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlueckTheme.colors
    val container = if (isDanger) colors.dangerContainer else colors.warningContainer
    val onContainer = if (isDanger) colors.onDangerContainer else colors.onWarningContainer
    GlueckCard(
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        containerColor = container,
    ) {
        CompositionLocalProvider(LocalContentColor provides onContainer) {
            Column(
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
                content = content,
            )
        }
    }
}

@Composable
fun G5CardColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlueckCard(modifier = modifier) {
        Column(
            verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            content = content,
        )
    }
}

@Composable
fun G5IconBox(
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.size(40.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun G5ActionRow(content: @Composable () -> Unit) {
    val spacing = GlueckTheme.spacing
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        content()
    }
}

@Composable
fun G5ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
        modifier = Modifier.heightIn(min = GlueckTheme.spacing.minTouchTarget),
    )
}

@Composable
fun G5Notice(
    @StringRes messageRes: Int?,
    isError: Boolean = false,
) {
    if (messageRes == null) return
    val colors = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val (bg, fg, icon) = if (isError) {
        Triple(colors.dangerContainer, colors.onDangerContainer, Icons.Rounded.Warning)
    } else {
        Triple(colors.infoContainer, colors.onInfoContainer, Icons.Rounded.Info)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.small,
        color = bg,
        contentColor = fg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(spacing.sm))
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@StringRes
fun g5RoleLabelRes(role: CareRole): Int = when (role) {
    CareRole.OWNER -> R.string.g5_role_owner
    CareRole.CARE_RECIPIENT -> R.string.g5_role_care_recipient
    CareRole.FAMILY_CAREGIVER -> R.string.g5_role_family_caregiver
    CareRole.EXTERNAL_HELPER -> R.string.g5_role_external_helper
    CareRole.VIEW_ONLY -> R.string.g5_role_view_only
}

@Composable
fun g5AccountLabel(accountId: String): String = when (accountId) {
    "fake-owner-001" -> stringResource(R.string.g5_role_owner)
    "fake-care_recipient-001" -> stringResource(R.string.g5_role_care_recipient)
    "fake-family_caregiver-001" -> stringResource(R.string.g5_role_family_caregiver)
    "fake-external_helper-001" -> stringResource(R.string.g5_role_external_helper)
    "fake-view_only-001" -> stringResource(R.string.g5_role_view_only)
    else -> accountId
}

@Composable
fun g5FormatTime(epochMillis: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
        .format(Date(epochMillis))
}
