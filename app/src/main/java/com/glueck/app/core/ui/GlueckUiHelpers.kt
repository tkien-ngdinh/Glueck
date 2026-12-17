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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode

/**
 * Page background matching Figma 28:106: clean surface in Light mode,
 * subtle top-right cool indigo & compact bottom-left bronze glow in Dark mode.
 */
fun Modifier.glueckPageBackground(showBottomGlow: Boolean = true): Modifier = composed {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.2f
    drawWithCache {
        val w = size.width
        val h = size.height
        val topRightGlow = Brush.radialGradient(
            colors = listOf(
                Color(0xFF223670).copy(alpha = 0.16f),
                Color.Transparent,
            ),
            center = Offset(w * 0.96f, 0f),
            radius = w * 0.55f,
        )
        val bottomLeftGlow = Brush.radialGradient(
            colors = listOf(
                Color(0xFFA45526).copy(alpha = 0.34f),
                Color(0xFF6E3B20).copy(alpha = 0.16f),
                Color.Transparent,
            ),
            center = Offset(0f, h),
            radius = w * 0.45f,
        )
        onDrawBehind {
            drawRect(color = bgColor)
            if (isDark) {
                drawRect(brush = topRightGlow)
                if (showBottomGlow) {
                    drawRect(brush = bottomLeftGlow)
                }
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
 * S13 Hero 4-layer mesh gradient + inner Ring border matching Figma 2062:1696..1703.
 */
fun Modifier.glueckHeroMesh(cornerRadius: Dp = 30.dp, showRing: Boolean = true): Modifier = composed {
    drawWithCache {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) {
            return@drawWithCache onDrawBehind {}
        }
        val rPx = cornerRadius.toPx()
        val baseLinear = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFF078A89),
                0.60f to Color(0xFF49C8C3),
                1.0f to Color(0xFF8BE2E3),
            ),
            start = Offset(w * 0.482f, 0f),
            end = Offset(w * 0.490f, h),
        )
        val leftTealCenter = Offset(w * 0.047f, h * 0.680f)
        val leftTeal = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFF006B6D),
                0.65f to Color(0xFF006B6D).copy(alpha = 0.34f),
                1.0f to Color.Transparent,
            ),
            center = leftTealCenter,
            radius = (w * 0.495f).coerceAtLeast(1f),
        )
        val topRightCenter = Offset(w * 0.905f, h * 0.015f)
        val topRightMint = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFFAEE8DE).copy(alpha = 0.91f),
                0.62f to Color(0xFFAEE8DE).copy(alpha = 0.45f),
                1.0f to Color.Transparent,
            ),
            center = topRightCenter,
            radius = (w * 0.47f).coerceAtLeast(1f),
        )
        val topLeftCenter = Offset(w * 0.080f, h * 0.047f)
        val topLeftAnchor = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to Color(0xFF0C111D).copy(alpha = 0.99f),
                0.30f to Color(0xFF101828),
                0.64f to Color(0xFF101828).copy(alpha = 0.66f),
                1.0f to Color.Transparent,
            ),
            center = topLeftCenter,
            radius = (w * 0.663f).coerceAtLeast(1f),
        )
        onDrawBehind {
            drawRect(brush = baseLinear)
            withTransform({
                scale(
                    scaleX = 1f,
                    scaleY = (0.465f * h) / (0.495f * w).coerceAtLeast(1f),
                    pivot = leftTealCenter,
                )
            }) {
                drawRect(
                    brush = leftTeal,
                    topLeft = Offset(-w, -h),
                    size = Size(w * 3f, h * 3f),
                )
            }
            withTransform({
                scale(
                    scaleX = 1f,
                    scaleY = (0.52f * h) / (0.47f * w).coerceAtLeast(1f),
                    pivot = topRightCenter,
                )
            }) {
                drawRect(
                    brush = topRightMint,
                    topLeft = Offset(-w, -h),
                    size = Size(w * 3f, h * 3f),
                )
            }
            withTransform({
                scale(
                    scaleX = 1f,
                    scaleY = (0.521f * h) / (0.663f * w).coerceAtLeast(1f),
                    pivot = topLeftCenter,
                )
            }) {
                drawRect(
                    brush = topLeftAnchor,
                    topLeft = Offset(-w, -h),
                    size = Size(w * 3f, h * 3f),
                )
            }
            if (showRing) {
                val strokePx = 1.dp.toPx()
                val inset = strokePx / 2f
                val ringR = (rPx - inset).coerceAtLeast(0f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.22f),
                    topLeft = Offset(inset, inset),
                    size = Size(w - strokePx, h - strokePx),
                    cornerRadius = CornerRadius(ringR, ringR),
                    style = Stroke(width = strokePx),
                )
            }
        }
    }
}

/**
 * S01 Profile Hero radial mesh gradient + Highlight & Ring border matching Figma 2062:452..466.
 */
fun Modifier.glueckProfileHeroMesh(cornerRadius: Dp = 30.dp): Modifier = composed {
    drawWithCache {
        val w = size.width
        val h = size.height
        val rPx = cornerRadius.toPx()
        val baseLinear = Brush.linearGradient(
            colors = listOf(
                Color(0xFF046A78),
                Color(0xFF037E7F),
                Color(0xFF058383),
            ),
            start = Offset(0f, h * 0.35f),
            end = Offset(w, h * 0.85f),
        )
        val bottomLeftAqua = Brush.radialGradient(
            colors = listOf(
                Color(0xFF7ADADA).copy(alpha = 0.78f),
                Color(0xFF39A8A8).copy(alpha = 0.48f),
                Color.Transparent,
            ),
            center = Offset(w * 0.28f, h * 0.98f),
            radius = w * 0.42f,
        )
        val topRightCenter = Offset(w * 0.94f, h * 0.08f)
        val topRightMint = Brush.radialGradient(
            colors = listOf(
                Color(0xFFA2E0D8).copy(alpha = 0.95f),
                Color(0xFF5FB6B2).copy(alpha = 0.45f),
                Color.Transparent,
            ),
            center = topRightCenter,
            radius = w * 0.34f,
        )
        val topLeftCenter = Offset(w * 0.22f, h * 0.12f)
        val topLeftAnchor = Brush.radialGradient(
            colors = listOf(
                Color(0xFF0A1D4A),
                Color(0xFF0E2E6B).copy(alpha = 0.94f),
                Color(0xFF0B4670).copy(alpha = 0.48f),
                Color.Transparent,
            ),
            center = topLeftCenter,
            radius = w * 0.44f,
        )
        val innerHighlightBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                Color.Transparent,
            ),
        )
        val ringBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF5D7EA0),
                Color(0xFF226B82),
                Color(0xFF4EB6B6),
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        )
        onDrawBehind {
            drawRect(brush = baseLinear)
            drawRect(brush = bottomLeftAqua)
            withTransform({
                scale(scaleX = 1.10f, scaleY = 0.48f, pivot = topRightCenter)
            }) {
                drawRect(
                    brush = topRightMint,
                    topLeft = Offset(-w, -h),
                    size = Size(w * 3f, h * 3f),
                )
            }
            withTransform({
                scale(scaleX = 1.36f, scaleY = 0.68f, pivot = topLeftCenter)
            }) {
                drawRect(
                    brush = topLeftAnchor,
                    topLeft = Offset(-w, -h),
                    size = Size(w * 3f, h * 3f),
                )
            }
            drawRoundRect(
                brush = innerHighlightBrush,
                cornerRadius = CornerRadius(rPx, rPx),
                style = Stroke(width = 0.5.dp.toPx()),
            )
            drawRoundRect(
                brush = ringBrush,
                cornerRadius = CornerRadius(rPx, rPx),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

/**
 * S14 Proposed Action Banner mesh gradient matching Figma 2062:5910 / 2062:6061.
 */
fun Modifier.glueckAssistantBannerMesh(cornerRadius: Dp = 20.dp): Modifier = composed {
    drawWithCache {
        val w = size.width
        val h = size.height
        val rPx = cornerRadius.toPx()
        val baseLinear = Brush.linearGradient(
            colors = listOf(
                Color(0xFF03777B),
                Color(0xFF048486),
                Color(0xFF058E8D),
            ),
            start = Offset(0f, h * 0.4f),
            end = Offset(w, h * 0.8f),
        )
        val bottomAquaCenter = Offset(w * 0.24f, h * 1.02f)
        val bottomLeftAqua = Brush.radialGradient(
            colors = listOf(
                Color(0xFF92E8E5).copy(alpha = 0.92f),
                Color(0xFF53C9C7).copy(alpha = 0.65f),
                Color.Transparent,
            ),
            center = bottomAquaCenter,
            radius = w * 0.44f,
        )
        val topRightCenter = Offset(w * 0.92f, h * 0.06f)
        val topRightMint = Brush.radialGradient(
            colors = listOf(
                Color(0xFFA8E5DD).copy(alpha = 0.95f),
                Color(0xFF5BBAB5).copy(alpha = 0.50f),
                Color.Transparent,
            ),
            center = topRightCenter,
            radius = w * 0.30f,
        )
        val topLeftCenter = Offset(w * 0.22f, h * 0.04f)
        val topLeftNavy = Brush.radialGradient(
            colors = listOf(
                Color(0xFF081B54),
                Color(0xFF0C2E6B).copy(alpha = 0.95f),
                Color(0xFF0B4672).copy(alpha = 0.50f),
                Color.Transparent,
            ),
            center = topLeftCenter,
            radius = w * 0.46f,
        )
        onDrawBehind {
            drawRect(brush = baseLinear)
            withTransform({
                scale(scaleX = 1.25f, scaleY = 0.48f, pivot = bottomAquaCenter)
            }) {
                drawRect(
                    brush = bottomLeftAqua,
                    topLeft = Offset(-w, -h),
                    size = Size(w * 3f, h * 3f),
                )
            }
            withTransform({
                scale(scaleX = 1.1f, scaleY = 0.55f, pivot = topRightCenter)
            }) {
                drawRect(
                    brush = topRightMint,
                    topLeft = Offset(-w, -h),
                    size = Size(w * 3f, h * 3f),
                )
            }
            withTransform({
                scale(scaleX = 1.35f, scaleY = 0.42f, pivot = topLeftCenter)
            }) {
                drawRect(
                    brush = topLeftNavy,
                    topLeft = Offset(-w, -h),
                    size = Size(w * 3f, h * 3f),
                )
            }
            val strokePx = 1.dp.toPx()
            val inset = strokePx / 2f
            val ringR = (rPx - inset).coerceAtLeast(0f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f),
                topLeft = Offset(inset, inset),
                size = Size(w - strokePx, h - strokePx),
                cornerRadius = CornerRadius(ringR, ringR),
                style = Stroke(width = strokePx),
            )
        }
    }
}

/**
 * S14 Header avatar orb gradient matching Figma 2062:5874.
 */
fun Modifier.glueckAssistantOrbMesh(): Modifier = composed {
    drawWithCache {
        val w = size.width
        val h = size.height
        val baseLinear = Brush.linearGradient(
            colors = listOf(
                Color(0xFF084E70),
                Color(0xFF03797A),
                Color(0xFF0A8C8B),
            ),
            start = Offset.Zero,
            end = Offset(w, h),
        )
        val topLeftNavy = Brush.radialGradient(
            colors = listOf(
                Color(0xFF031954),
                Color(0xFF09326C).copy(alpha = 0.90f),
                Color.Transparent,
            ),
            center = Offset(w * 0.22f, h * 0.18f),
            radius = w * 0.62f,
        )
        val bottomLeftAqua = Brush.radialGradient(
            colors = listOf(
                Color(0xFF68CECE).copy(alpha = 0.92f),
                Color(0xFF2AA3A3).copy(alpha = 0.55f),
                Color.Transparent,
            ),
            center = Offset(w * 0.28f, h * 0.92f),
            radius = w * 0.58f,
        )
        val topRightHighlight = Brush.radialGradient(
            colors = listOf(
                Color(0xFF6BC7C2).copy(alpha = 0.45f),
                Color.Transparent,
            ),
            center = Offset(w * 0.88f, h * 0.18f),
            radius = w * 0.40f,
        )
        onDrawBehind {
            drawRect(brush = baseLinear)
            drawRect(brush = topLeftNavy)
            drawRect(brush = bottomLeftAqua)
            drawRect(brush = topRightHighlight)
        }
    }
}

/**
 * S14 Bottom composer 3D spherical teal orb matching Figma 2062:6012.
 */
fun Modifier.glueckMicOrbMesh(): Modifier = composed {
    drawWithCache {
        val w = size.width
        val h = size.height
        val sphereBrush = Brush.radialGradient(
            0.00f to Color(0xFF9BEAE8),
            0.24f to Color(0xFF53BDBF),
            0.55f to Color(0xFF037B7D),
            0.85f to Color(0xFF004D50),
            1.00f to Color(0xFF003B3E),
            center = Offset(w * 0.34f, h * 0.30f),
            radius = w * 0.82f,
        )
        onDrawBehind {
            drawRect(color = Color(0xFF004346))
            drawRect(brush = sphereBrush)
        }
    }
}

/**
 * S13 Brand Mark dedicated artwork gradient + highlight ring matching Figma 2062:2036..2038.
 */
fun Modifier.glueckBrandMarkMesh(cornerRadius: Dp = 14.dp): Modifier = composed {
    drawWithCache {
        val w = size.width
        val h = size.height
        val rPx = cornerRadius.toPx()
        val baseLinear = Brush.linearGradient(
            colors = listOf(
                Color(0xFF0E1524),
                Color(0xFF2A8D8E),
                Color(0xFF76DAD9),
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        )
        val topRightMint = Brush.radialGradient(
            colors = listOf(
                Color(0xFF71C8C1).copy(alpha = 0.85f),
                Color.Transparent,
            ),
            center = Offset(w, 0f),
            radius = w * 0.85f,
        )
        val bottomLeftTeal = Brush.radialGradient(
            colors = listOf(
                Color(0xFF379F9F).copy(alpha = 0.80f),
                Color.Transparent,
            ),
            center = Offset(0f, h),
            radius = w * 0.70f,
        )
        val ringBrush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF5C9EA2),
                Color(0xFF8BE2E3),
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        )
        onDrawBehind {
            drawRect(brush = baseLinear)
            drawRect(brush = bottomLeftTeal)
            drawRect(brush = topRightMint)
            drawRoundRect(
                brush = ringBrush,
                cornerRadius = CornerRadius(rPx, rPx),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

/**
 * S04 Dose icon mesh gradient matching Figma 2062:1053 / 2062:1074.
 */
fun Modifier.glueckDoseIconMesh(): Modifier = composed {
    drawWithCache {
        val w = size.width
        val h = size.height
        val baseLinear = Brush.linearGradient(
            colors = listOf(
                Color(0xFF12285C),
                Color(0xFF086573),
                Color(0xFF23989E),
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        )
        val bottomRightAqua = Brush.radialGradient(
            colors = listOf(
                Color(0xFF89E0E1).copy(alpha = 0.90f),
                Color(0xFF42B5B6).copy(alpha = 0.45f),
                Color.Transparent,
            ),
            center = Offset(w * 0.70f, h * 1.04f),
            radius = w * 0.78f,
        )
        val topLeftNavy = Brush.radialGradient(
            colors = listOf(
                Color(0xFF10204A).copy(alpha = 0.90f),
                Color.Transparent,
            ),
            center = Offset(w * 0.08f, h * 0.08f),
            radius = w * 0.65f,
        )
        onDrawBehind {
            drawRect(brush = baseLinear)
            drawRect(brush = bottomRightAqua)
            drawRect(brush = topLeftNavy)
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
    sizeDp: Dp = 44.dp,
    bordered: Boolean = false,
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
                border = if (bordered) BorderStroke(1.dp, extended.cardBorder) else null,
                modifier = Modifier.size(sizeDp),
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
 * Supports custom corner radius, gradient stops, Brand Mark mesh, or Dose mesh.
 */
@Composable
fun GlueckTealIconBox(
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    sizeDp: Int = 44,
    iconSizeDp: Int = 22,
    cornerRadiusDp: Dp = 14.dp,
    gradientColors: List<Color>? = null,
    useMesh: Boolean = false,
    useBrandMark: Boolean = false,
    useDoseMesh: Boolean = false,
) {
    val extended = GlueckTheme.colors
    val shape = RoundedCornerShape(cornerRadiusDp)
    val bgModifier = when {
        useBrandMark -> Modifier.glueckBrandMarkMesh(cornerRadius = cornerRadiusDp)
        useDoseMesh -> Modifier.glueckDoseIconMesh()
        useMesh -> Modifier.glueckProfileHeroMesh(cornerRadius = cornerRadiusDp)
        gradientColors != null -> Modifier.background(
            Brush.linearGradient(
                colors = gradientColors,
                start = Offset.Zero,
                end = Offset.Infinite,
            ),
        )
        else -> Modifier.background(
            Brush.linearGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.primary,
                    extended.heroGradientMid,
                ),
            ),
        )
    }
    Surface(
        shape = shape,
        color = Color.Transparent,
        modifier = modifier
            .size(sizeDp.dp)
            .clip(shape)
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
 * optional 48x52 leading unit pill, and Dark-safe primary cursorBrush.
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
    inputTestTag: String? = null,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val inputShape = if (pillShape) RoundedCornerShape(999.dp) else MaterialTheme.shapes.small

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = GlueckTextStyles.label13Medium.scaledForEasyMode(),
            color = extended.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingPillText != null) {
                Surface(
                    shape = inputShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.size(width = 50.dp, height = 52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = leadingPillText,
                            style = GlueckTextStyles.title16Medium.scaledForEasyMode(),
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
                            letterSpacing = 0.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .then(if (inputTestTag != null) Modifier.testTag(inputTestTag) else Modifier),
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
        else -> Color.White
    }
    Box(
        contentAlignment = if (spacing.minTouchTarget == 48.dp) Alignment.CenterEnd else Alignment.Center,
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
