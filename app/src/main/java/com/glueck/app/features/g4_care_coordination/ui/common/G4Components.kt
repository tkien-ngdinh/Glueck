package com.glueck.app.features.g4_care_coordination.ui.common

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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.UiStateHost
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.ShiftStatus
import java.text.DateFormat
import java.util.Date

@Composable
fun G4Screen(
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
fun <T> G4StateHost(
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
fun G4SectionHeader(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        trailing?.invoke()
    }
}

@Composable
fun G4SectionTitle(@StringRes textRes: Int) {
    G4SectionHeader(title = stringResource(textRes))
}

@Composable
fun G4SectionTitleText(text: String) {
    G4SectionHeader(title = text)
}

@Composable
fun G4BodyText(text: String, muted: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
    )
}

@Composable
fun G4HeroCard(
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
fun G4CardColumn(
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
fun G4IconBox(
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
fun G4ActionRow(content: @Composable () -> Unit) {
    val spacing = GlueckTheme.spacing
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        content()
    }
}

@Composable
fun G4ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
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
fun G4Notice(
    @StringRes messageRes: Int?,
    isError: Boolean = false,
) {
    if (messageRes == null) return
    val colors = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val (bg, fg) = if (isError) {
        colors.dangerContainer to colors.onDangerContainer
    } else {
        colors.infoContainer to colors.onInfoContainer
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = bg,
        contentColor = fg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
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
fun g4RoleLabelRes(role: CareRole): Int = when (role) {
    CareRole.OWNER -> R.string.g4_role_owner
    CareRole.CARE_RECIPIENT -> R.string.g4_role_care_recipient
    CareRole.FAMILY_CAREGIVER -> R.string.g4_role_family_caregiver
    CareRole.EXTERNAL_HELPER -> R.string.g4_role_external_helper
    CareRole.VIEW_ONLY -> R.string.g4_role_view_only
}

@Composable
fun g4AccountLabel(accountId: String): String = when (accountId) {
    FakeAccessChecker.ACTOR_OWNER -> stringResource(R.string.g4_role_owner)
    FakeAccessChecker.ACTOR_CARE_RECIPIENT -> stringResource(R.string.g4_role_care_recipient)
    FakeAccessChecker.ACTOR_FAMILY_CAREGIVER -> stringResource(R.string.g4_role_family_caregiver)
    FakeAccessChecker.ACTOR_EXTERNAL_HELPER -> stringResource(R.string.g4_role_external_helper)
    FakeAccessChecker.ACTOR_VIEW_ONLY -> stringResource(R.string.g4_role_view_only)
    else -> accountId
}

@Composable
fun g4FormatTime(epochMillis: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
        .format(Date(epochMillis))
}

@StringRes
fun g4ScopeLabelRes(scope: CareScope): Int = when (scope) {
    CareScope.PROFILE_CORE -> R.string.g4_scope_profile_core
    CareScope.MEDICATION -> R.string.g4_scope_medication
    CareScope.HOUSEHOLD_INVENTORY -> R.string.g4_scope_household_inventory
    CareScope.VISITS_REPORTS -> R.string.g4_scope_visits_reports
    CareScope.HEALTH_TRACKING -> R.string.g4_scope_health_tracking
    CareScope.MATERNAL_CHILD -> R.string.g4_scope_maternal_child
    CareScope.VACCINATION -> R.string.g4_scope_vaccination
    CareScope.CARE_TASKS_HANDOFF -> R.string.g4_scope_care_tasks
    CareScope.SUPPORT_SHIFTS -> R.string.g4_scope_support_shifts
    CareScope.EMERGENCY_CARD -> R.string.g4_scope_emergency_card
    CareScope.SHARED_ASSETS -> R.string.g4_scope_shared_assets
    CareScope.LOCATION_SHARING -> R.string.g4_scope_location
    CareScope.CARE_CHAT -> R.string.g4_scope_care_chat
    CareScope.ACCESS_MANAGEMENT -> R.string.g4_scope_access_management
}

@StringRes
fun g4ShiftStatusRes(status: ShiftStatus): Int = when (status) {
    ShiftStatus.SCHEDULED -> R.string.g4_s10_shift_scheduled
    ShiftStatus.IN_PROGRESS -> R.string.g4_s10_shift_in_progress
    ShiftStatus.COMPLETED -> R.string.g4_s10_shift_completed
    ShiftStatus.NEEDS_REPLACEMENT -> R.string.g4_s10_shift_needs_replacement
}
