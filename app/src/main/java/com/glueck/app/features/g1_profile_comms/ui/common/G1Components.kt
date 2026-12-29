package com.glueck.app.features.g1_profile_comms.ui.common

import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.glueck.app.core.ui.GlueckSwitch
import com.glueck.app.core.auth.UserSession
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.UiStateHost
import java.text.DateFormat
import java.util.Date

/**
 * Page frame shared by the G1 screens. The scroll state lives here, outside [UiStateHost], so a
 * data update does not jump back to the top.
 */
@Composable
fun G1Screen(
    @StringRes titleRes: Int,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GlueckTheme.spacing
    // The shell's Scaffold is transparent, so without this the text outside cards stays black in dark theme.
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
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                        )
                    }
                }
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
            }
            content()
        }
    }
}

/** [UiStateHost] with an empty message that belongs to the screen. */
@Composable
fun <T> G1StateHost(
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
fun SectionTitle(@StringRes textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.titleMedium,
        // Outside a card nothing sets the content colour, and the default is black in dark theme too.
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
fun CardColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlueckCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm), content = content)
    }
}

@Composable
fun BodyText(text: String, muted: Boolean = false) {
    Text(
        text = text,
        style = if (muted) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    )
}

/** Result of the last action. */
@Composable
fun Notice(@StringRes messageRes: Int?) {
    if (messageRes == null) return
    GlueckCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text = stringResource(messageRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
    ) {
        content()
    }
}

@Composable
fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        // The selected colour alone is too faint to tell on from off.
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
        modifier = Modifier.heightIn(min = GlueckTheme.spacing.minTouchTarget),
    )
}

@Composable
fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = GlueckTheme.spacing.minTouchTarget)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        // The row carries the semantics; the switch is the shared 44x26 one.
        GlueckSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.size(width = 44.dp, height = 26.dp).clearAndSetSemantics {},
        )
    }
}

/** Buttons that only exist in FAKE mode, visibly separated from the real actions. */
@Composable
fun DemoPanel(content: @Composable () -> Unit) {
    CardColumn {
        BodyText(stringResource(R.string.g1_demo_panel), muted = true)
        ActionRow(content)
    }
}

@Composable
fun ConfirmDialog(
    @StringRes titleRes: Int,
    text: String,
    @StringRes confirmRes: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(titleRes)) },
        text = { Text(text) },
        confirmButton = {
            GlueckButton(
                text = stringResource(confirmRes),
                onClick = onConfirm,
                variant = if (danger) GlueckButtonVariant.Danger else GlueckButtonVariant.Primary,
            )
        },
        dismissButton = {
            GlueckButton(
                text = stringResource(R.string.g1_cancel),
                onClick = onDismiss,
                variant = GlueckButtonVariant.Secondary,
            )
        },
    )
}

@Composable
fun TextDialog(title: String, lines: List<String>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm),
            ) {
                lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { GlueckButton(text = stringResource(R.string.action_close), onClick = onDismiss) },
    )
}

private fun demoAccountRes(accountId: String): Int? = when (accountId) {
    "fake-owner-001" -> R.string.g1_account_owner
    "fake-care_recipient-001" -> R.string.g1_account_care_recipient
    "fake-family_caregiver-001" -> R.string.g1_account_family_caregiver
    "fake-external_helper-001" -> R.string.g1_account_external_helper
    "fake-view_only-001" -> R.string.g1_account_view_only
    else -> null
}

/** Demo accounts are shown by role, others by name. An account ID is never printed in full. */
@Composable
fun accountName(accountId: String, displayName: String? = null): String =
    demoAccountRes(accountId)?.let { stringResource(it) }
        ?: displayName?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.g1_care_member, accountId.takeLast(4))

@Composable
fun formatTime(epochMillis: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale).format(Date(epochMillis))
}

/** Demo accounts are named by role in the current language; a real account keeps its own name. */
@Composable
fun ownerName(session: UserSession): String =
    demoAccountRes(session.uid)?.let { stringResource(it) } ?: session.displayName
