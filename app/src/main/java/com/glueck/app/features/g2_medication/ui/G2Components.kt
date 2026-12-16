package com.glueck.app.features.g2_medication.ui

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import com.glueck.app.R
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g2_medication.data.EvidenceInput
import com.glueck.app.features.g2_medication.data.SCHEDULE_ZONE
import java.io.FileNotFoundException
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal val LocalG2ReviewTime = staticCompositionLocalOf<Long?> { null }

@Composable
internal fun G2Page(
    @StringRes title: Int,
    onBack: (() -> Unit)?,
    scheduleStyle: Boolean = false,
    inventoryAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (scheduleStyle) {
        S04Page(onBack, inventoryAction, content)
        return
    }
    val spacing = GlueckTheme.spacing
    val headerColor = MaterialTheme.colorScheme.onBackground
    Box(Modifier.fillMaxSize().then(if (scheduleStyle) Modifier.glueckPageBackground() else Modifier).imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(spacing.screenPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.sizeIn(
                        minWidth = spacing.minTouchTarget, minHeight = spacing.minTouchTarget,
                    )) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(R.string.g2_back),
                            tint = headerColor,
                        )
                    }
                }
                Text(
                    stringResource(if (scheduleStyle) R.string.showcase_s04_title else title),
                    modifier = Modifier.semantics { heading() },
                    style = if (scheduleStyle) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineSmall,
                    color = headerColor,
                )
            }
            content()
        }
    }
}

@Composable
internal fun G2Card(content: @Composable ColumnScope.() -> Unit) {
    GlueckCard {
        Column(verticalArrangement = Arrangement.spacedBy(GlueckTheme.spacing.sm), content = content)
    }
}

@Composable
internal fun G2Heading(text: String) {
    Text(
        text,
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
internal fun G2Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun G2Feedback(@StringRes message: Int, error: Boolean = false) {
    Text(
        stringResource(message),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
internal fun <T> G2Content(
    state: UiState<T>,
    @StringRes empty: Int,
    retry: () -> Unit,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        UiState.Loading -> G2Card {
            CircularProgressIndicator()
            G2Feedback(R.string.state_loading)
        }
        UiState.Empty -> G2Card { G2Feedback(empty) }
        is UiState.Error -> G2Card {
            G2Feedback(state.messageResId ?: R.string.state_error_generic, error = true)
            G2SecondaryButton(R.string.action_retry, retry)
        }
        is UiState.Success -> content(state.data)
    }
}

@Composable
internal fun G2SecondaryButton(
    @StringRes label: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    GlueckButton(stringResource(label), onClick, Modifier.fillMaxWidth(), GlueckButtonVariant.Secondary, enabled, loading)
}

@Composable
internal fun G2EvidencePicker(
    @StringRes label: Int,
    onPick: (EvidenceInput) -> Unit,
    enabled: Boolean,
    loading: Boolean = false,
    imagesOnly: Boolean = false,
) {
    if (LocalInspectionMode.current) {
        G2SecondaryButton(label, onClick = {}, enabled = enabled, loading = loading)
        return
    }
    val resolver = LocalContext.current.contentResolver
    val fallbackTitle = stringResource(R.string.g2_evidence_file)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val title = runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull().orEmpty().ifBlank { fallbackTitle }
            val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
                ?: if (imagesOnly) "image/*" else "application/octet-stream"
            onPick(EvidenceInput(
                title = title,
                mimeType = mimeType,
                uri = uri,
                content = DocumentContentSource { resolver.openInputStream(uri) ?: throw FileNotFoundException() },
            ))
        }
    }
    G2SecondaryButton(
        label,
        onClick = { picker.launch(if (imagesOnly) arrayOf("image/*") else arrayOf("image/*", "application/pdf")) },
        enabled = enabled,
        loading = loading,
    )
}

@Composable
internal fun g2Locale(): Locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.ROOT

@Composable
internal fun g2Date(epochMillis: Long, zone: String = SCHEDULE_ZONE): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, g2Locale()).apply {
        timeZone = TimeZone.getTimeZone(zone)
    }.format(Date(epochMillis))

@Composable
internal fun g2Time(epochMillis: Long, zone: String = SCHEDULE_ZONE): String =
    DateFormat.getTimeInstance(DateFormat.SHORT, g2Locale()).apply {
        timeZone = TimeZone.getTimeZone(zone)
    }.format(Date(epochMillis))

@Composable
internal fun G2RetryPending(state: UiState<Boolean>, busy: Boolean, retry: () -> Unit) {
    if ((state as? UiState.Success)?.data == true) {
        G2SecondaryButton(R.string.g2_retry_pending, retry, enabled = !busy)
    }
}