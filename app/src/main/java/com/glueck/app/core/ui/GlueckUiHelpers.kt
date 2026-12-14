package com.glueck.app.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.GlueckTheme

/**
 * Page background matching Figma 28:106: clean surface in Light mode,
 * subtle edge ambient glow in Dark mode.
 */
fun Modifier.glueckPageBackground(): Modifier = composed {
    val bgColor = MaterialTheme.colorScheme.background
    val extended = GlueckTheme.colors
    val isDark = bgColor.luminance() < 0.2f
    drawWithCache {
        val w = size.width
        val h = size.height
        val topRightGlow = Brush.radialGradient(
            colors = listOf(
                extended.heroGlowBottomLeft.copy(alpha = 0.22f),
                Color.Transparent,
            ),
            center = Offset(w * 0.95f, h * 0.04f),
            radius = w * 0.78f,
        )
        val bottomLeftGlow = Brush.radialGradient(
            colors = listOf(
                extended.warningContainer.copy(alpha = 0.20f),
                Color.Transparent,
            ),
            center = Offset(w * 0.08f, h * 0.96f),
            radius = w * 0.75f,
        )
        onDrawBehind {
            drawRect(color = bgColor)
            if (isDark) {
                drawRect(brush = topRightGlow)
                drawRect(brush = bottomLeftGlow)
            }
        }
    }
}

/**
 * Circular profile avatar supporting a photo [avatarRes] or an [initials] fallback.
 */
@Composable
fun GlueckAvatar(
    initials: String,
    modifier: Modifier = Modifier,
    @DrawableRes avatarRes: Int? = null,
    sizeDp: Dp = 44.dp,
    borderWidth: Dp = 1.dp,
    borderColor: Color = GlueckTheme.colors.cardBorder,
) {
    val extended = GlueckTheme.colors
    Surface(
        shape = CircleShape,
        color = extended.brandSoft,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier.size(sizeDp),
    ) {
        if (avatarRes != null) {
            Image(
                painter = painterResource(avatarRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(sizeDp)
                    .clip(CircleShape),
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = initials,
                    style = if (sizeDp >= 64.dp) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    color = extended.onBrandSoft,
                )
            }
        }
    }
}

/**
 * 4-layer radial mesh gradient matching Figma 28:106 Hero Cards and the Glueck brand mark.
 */
fun Modifier.glueckHeroMesh(): Modifier = composed {
    val extended = GlueckTheme.colors
    drawWithCache {
        val w = size.width
        val h = size.height
        val bottomLeftGlow = Brush.radialGradient(
            colors = listOf(
                extended.heroGlowBottomLeft,
                extended.heroGlowBottomLeft.copy(alpha = 0.45f),
                Color.Transparent,
            ),
            center = Offset(w * 0.12f, h * 0.88f),
            radius = w * 0.72f,
        )
        val bottomCenterGlow = Brush.radialGradient(
            colors = listOf(
                extended.heroGradientEnd,
                extended.heroGradientMid.copy(alpha = 0.75f),
                Color.Transparent,
            ),
            center = Offset(w * 0.62f, h * 0.94f),
            radius = w * 0.78f,
        )
        val bottomRightGlow = Brush.radialGradient(
            colors = listOf(
                extended.heroGradientEnd,
                extended.heroGlowTopRight.copy(alpha = 0.85f),
                Color.Transparent,
            ),
            center = Offset(w * 0.92f, h * 0.92f),
            radius = w * 0.62f,
        )
        val topRightGlow = Brush.radialGradient(
            colors = listOf(
                extended.heroGlowTopRight,
                extended.heroGradientMid.copy(alpha = 0.45f),
                Color.Transparent,
            ),
            center = Offset(w * 0.92f, h * 0.08f),
            radius = w * 0.72f,
        )
        val topLeftAnchor = Brush.radialGradient(
            colors = listOf(
                extended.heroGradientStart,
                extended.heroGradientStart.copy(alpha = 0.65f),
                Color.Transparent,
            ),
            center = Offset(w * 0.14f, h * 0.12f),
            radius = w * 0.56f,
        )
        onDrawBehind {
            drawRect(color = extended.heroGradientStart)
            drawRect(brush = bottomLeftGlow)
            drawRect(brush = bottomCenterGlow)
            drawRect(brush = bottomRightGlow)
            drawRect(brush = topRightGlow)
            drawRect(brush = topLeftAnchor)
        }
    }
}

/**
 * 3-layer radial mesh gradient matching the Figma AI "Hỏi" pill button.
 */
fun Modifier.glueckAskMesh(): Modifier = composed {
    val extended = GlueckTheme.colors
    drawWithCache {
        val w = size.width
        val h = size.height
        val midGlow = Brush.radialGradient(
            colors = listOf(
                extended.heroGradientMid,
                extended.heroGlowBottomLeft.copy(alpha = 0.5f),
                Color.Transparent,
            ),
            center = Offset(w * 0.48f, h * 0.85f),
            radius = w * 0.75f,
        )
        val warmHighlight = Brush.radialGradient(
            colors = listOf(
                extended.heroAccentWarm,
                Color.Transparent,
            ),
            center = Offset(w * 0.86f, h * 0.15f),
            radius = w * 0.60f,
        )
        val aquaGlow = Brush.radialGradient(
            colors = listOf(
                extended.heroGradientEnd,
                Color.Transparent,
            ),
            center = Offset(w * 0.85f, h * 0.88f),
            radius = w * 0.65f,
        )
        onDrawBehind {
            drawRect(color = extended.heroGradientStart)
            drawRect(brush = midGlow)
            drawRect(brush = warmHighlight)
            drawRect(brush = aquaGlow)
        }
    }
}

/**
 * Circular TopBar icon button matching Figma 44dp visual circle while preserving
 * accessible touch targets (48dp / 56dp in EasyMode) when [onClick] is provided.
 */
@Composable
fun GlueckCircleIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    showDot: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val interactionModifier = if (onClick != null) {
        Modifier
            .defaultMinSize(minWidth = spacing.minTouchTarget, minHeight = spacing.minTouchTarget)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.then(interactionModifier),
    ) {
        Box {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = contentDescription,
                        tint = extended.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (showDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(extended.dotIndicator),
                )
            }
        }
    }
}

/**
 * Teal gradient icon container matching Figma feature cards and quick-action tiles.
 * Set [useMesh] = true only for the Glueck brand mark.
 */
@Composable
fun GlueckTealIconBox(
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    sizeDp: Int = 44,
    iconSizeDp: Int = 22,
    useMesh: Boolean = false,
) {
    val extended = GlueckTheme.colors
    val bgModifier = if (useMesh) {
        Modifier.glueckHeroMesh()
    } else {
        Modifier.background(
            Brush.linearGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.primary,
                    extended.heroGradientMid,
                ),
            ),
        )
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = Color.Transparent,
        modifier = modifier
            .size(sizeDp.dp)
            .clip(MaterialTheme.shapes.small)
            .then(bgModifier),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = extended.onHeroGradient,
                modifier = Modifier.size(iconSizeDp.dp),
            )
        }
    }
}

/**
 * Figma-aligned form input with external label above a 52dp rounded box,
 * optional 52x52 leading unit pill, and Dark-safe primary cursorBrush.
 */
@Composable
fun GlueckLabeledInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingPillText: String? = null,
    trailingBadge: (@Composable () -> Unit)? = null,
    pillShape: Boolean = false,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val inputShape = if (pillShape) RoundedCornerShape(999.dp) else MaterialTheme.shapes.small

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = extended.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingPillText != null) {
                Surface(
                    shape = inputShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.size(width = 52.dp, height = 52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = leadingPillText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Surface(
                shape = inputShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.lg, vertical = spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    if (trailingBadge != null) {
                        Spacer(modifier = Modifier.width(spacing.sm))
                        trailingBadge()
                    }
                }
            }
        }
    }
}

/**
 * Figma-aligned compact pill switch (44x26dp track, 20dp thumb) with accessible touch target.
 */
@Composable
fun GlueckSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val trackColor = when {
        checked -> extended.switchActiveTrack
        isDark -> extended.raisedSurface
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val thumbColor = when {
        checked -> extended.onHeroGradient
        isDark -> Color.White
        else -> extended.textMuted
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = spacing.minTouchTarget, minHeight = spacing.minTouchTarget)
            .toggleable(
                value = checked,
                onValueChange = onCheckedChange,
                role = Role.Switch,
            ),
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 26.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(trackColor)
                .padding(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}
