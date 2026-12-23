package com.glueck.app.features.g4_care_coordination.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.Charcoal750
import com.glueck.app.core.designsystem.Charcoal800
import com.glueck.app.core.designsystem.Cyan600
import com.glueck.app.core.designsystem.Cyan700
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.MintTintDark
import com.glueck.app.core.designsystem.Slate100
import com.glueck.app.core.designsystem.Slate200
import com.glueck.app.core.designsystem.Slate50
import com.glueck.app.core.designsystem.Slate500
import com.glueck.app.core.designsystem.Slate900
import com.glueck.app.core.designsystem.Teal300
import com.glueck.app.core.designsystem.Teal50
import com.glueck.app.core.designsystem.Zinc150
import com.glueck.app.core.designsystem.Zinc500
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.features.g4_care_coordination.data.SupportEventItem

/**
 * Shared Figma-aligned UI primitives for C10 support engagement forms and the community
 * coordination event board across S09 (`2930:1300` / `2930:1429`) and S10 (`2929:2546` / `2929:2674`).
 */

/**
 * Filled rounded input box matching Glueck Figma forms (S02 / S09-EVENTS / S10-SHEET).
 *
 * When [insideLabel] is provided, renders a compact muted label inside the top of the box
 * above a bold value (no floating Material Outlined border cut). Otherwise renders a clean
 * placeholder-driven filled input.
 *
 * @param value Current text value.
 * @param onValueChange Callback invoked when text changes.
 * @param placeholder Hint shown when [value] is blank.
 * @param modifier Layout modifier.
 * @param insideLabel Optional compact label rendered inside the top of the input box.
 * @param singleLine Whether the input restricts text to a single line.
 */
@Composable
fun G4FilledInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    insideLabel: String? = null,
    singleLine: Boolean = true,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val containerColor = if (isDark) Charcoal800 else Slate100
    val borderColor = if (isDark) Charcoal750 else Slate200
    val labelColor = if (isDark) Zinc500 else Slate500
    val valueColor = if (isDark) Zinc150 else Slate900
    val accentColor = if (isDark) Teal300 else Cyan700

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (insideLabel != null) 58.dp else 48.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 14.dp,
                    vertical = if (insideLabel != null) 10.dp else 13.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (!insideLabel.isNullOrBlank()) {
                Text(
                    text = insideLabel,
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                cursorBrush = SolidColor(accentColor),
                textStyle = (if (insideLabel != null) {
                    GlueckTextStyles.title15SemiBold
                } else {
                    GlueckTextStyles.body13Regular
                }).scaledForEasyMode().copy(color = valueColor),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = labelColor,
                                maxLines = if (singleLine) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Full-width deep-teal pill CTA with white text in BOTH Light and Dark themes
 * (`Cyan700` Light / `Cyan600` Dark — WCAG AA contrast >= 5.5:1), matching `S10 · SHEET · C10`.
 *
 * @param text Localized button label.
 * @param onClick Click handler.
 * @param modifier Layout modifier.
 * @param enabled Whether the button accepts interaction.
 * @param leadingIcon Optional leading vector icon.
 */
@Composable
fun G4TealPrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val spacing = GlueckTheme.spacing
    val bgColor = if (isDark) Cyan600 else Cyan700

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = bgColor,
            contentColor = Color.White,
            disabledContainerColor = bgColor.copy(alpha = spacing.disabledAlpha),
            disabledContentColor = Color.White.copy(alpha = spacing.disabledAlpha),
        ),
        contentPadding = PaddingValues(horizontal = spacing.lg, vertical = 12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = spacing.minTouchTarget),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Full-width teal-outlined secondary pill button matching `"Đăng sự kiện cộng đồng"`
 * on both `S09 · EVENTS · C10` and `S10 · SHEET · C10` across Light and Dark themes.
 *
 * @param text Localized button label.
 * @param onClick Click handler.
 * @param modifier Layout modifier.
 * @param enabled Whether the button accepts interaction.
 * @param leadingIcon Optional leading vector icon.
 */
@Composable
fun G4TealOutlinedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val spacing = GlueckTheme.spacing
    val tealColor = if (isDark) Teal300 else Cyan700

    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(
            width = 1.5.dp,
            color = if (enabled) tealColor else tealColor.copy(alpha = spacing.disabledAlpha),
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = tealColor,
        ),
        contentPadding = PaddingValues(horizontal = spacing.lg, vertical = 11.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = spacing.minTouchTarget),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = tealColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tealColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Shared C10 community & care-coordination event board used on S09 ([wrapInCard] = true)
 * and inside the S10 bottom sheet ([wrapInCard] = false).
 *
 * Renders the section heading, two filled gray inputs, the teal-outlined post button, and
 * compact tinted event rows with a leading teal indicator dot and single combined metadata line.
 *
 * @param events Current list of [SupportEventItem] records visible to the actor.
 * @param titleInput Draft event title text.
 * @param detailInput Draft optional coordination detail text.
 * @param onTitleChanged Callback when [titleInput] updates.
 * @param onDetailChanged Callback when [detailInput] updates.
 * @param onPostEvent Callback when user submits a new community event.
 * @param wrapInCard Whether to enclose the entire board inside a single rounded card (S09).
 * @param modifier Layout modifier.
 */
@Composable
fun G4CommunityEventsBoard(
    events: List<SupportEventItem>,
    titleInput: String,
    detailInput: String,
    onTitleChanged: (String) -> Unit,
    onDetailChanged: (String) -> Unit,
    onPostEvent: () -> Unit,
    wrapInCard: Boolean,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors

    val boardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.g4_c10_events_section, events.size),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            G4FilledInputBox(
                value = titleInput,
                onValueChange = onTitleChanged,
                placeholder = stringResource(R.string.g4_c10_event_title_label),
            )
            G4FilledInputBox(
                value = detailInput,
                onValueChange = onDetailChanged,
                placeholder = stringResource(R.string.g4_c10_event_detail_label),
                singleLine = false,
            )
            G4TealOutlinedPillButton(
                text = stringResource(R.string.g4_c10_btn_post_event),
                onClick = onPostEvent,
            )
            if (events.isEmpty()) {
                Text(
                    text = stringResource(R.string.g4_c10_events_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            } else {
                events.forEach { ev ->
                    G4CommunityEventRow(event = ev)
                }
            }
        }
    }

    if (wrapInCard) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder),
            modifier = modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                boardContent()
            }
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            boardContent()
        }
    }
}

@Composable
private fun G4CommunityEventRow(event: SupportEventItem) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val extended = GlueckTheme.colors
    val rowBg = if (isDark) Charcoal800 else Slate50
    val dotOuter = if (isDark) MintTintDark else Teal50
    val dotInner = if (isDark) Teal300 else Cyan700

    val metaLine = listOf(event.createdAtLabel, event.actorName, event.detail)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" · ")

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = rowBg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(dotOuter),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotInner),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
