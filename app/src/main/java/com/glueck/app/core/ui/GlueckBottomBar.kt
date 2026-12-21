package com.glueck.app.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.GlueckTheme

@Immutable
data class GlueckNavItem(
    val id: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    @param:DrawableRes val iconRes: Int? = null,
    @param:DrawableRes val selectedIconRes: Int? = iconRes,
    val iconSizeDp: Int = 24,
)

/**
 * Floating bottom navigation bar:
 * - Light Mode: translucent teal/cyan liquid glass surface with specular rim and frosted active pill.
 * - Dark Mode: dark metallic gradient with cyan border and bright outline icons.
 */
@Composable
fun GlueckBottomBar(
    items: List<GlueckNavItem>,
    selectedId: String,
    onSelect: (GlueckNavItem) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = false,
    expanded: Boolean = false,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val trackingDark = isDark && expanded
    val capsuleShape = RoundedCornerShape(if (trackingDark) 36.dp else 30.dp)

    val containerBgModifier = if (isDark) {
        val navSurfaceBrush = Brush.verticalGradient(
            colors = listOf(
                if (trackingDark) Color(0xFF243247) else Color(0xFF191B21),
                if (trackingDark) Color(0xFF172336) else Color(0xFF121418),
                if (trackingDark) Color(0xFF101828) else Color(0xFF0C0D10),
            ),
        )
        val navBorderBrush = Brush.horizontalGradient(
            colors = listOf(
                Color(0xFF54CBC6),
                Color(0xFF213233),
                Color(0xFF46BCB7),
            ),
        )
        Modifier
            .background(navSurfaceBrush, capsuleShape)
            .border(1.dp, navBorderBrush, capsuleShape)
    } else {
        val glassVerticalBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xD6FFFFFF),
                Color(0xBAEAF8F5),
                Color(0xC2D7F4F2),
            ),
        )
        val glassCyanSheen = Brush.horizontalGradient(
            colors = listOf(
                Color(0x2849C8C3),
                Color(0x148BE2E3),
                Color(0x28006B6D),
            ),
        )
        val glassTopSpecular = Brush.verticalGradient(
            0.0f to Color(0x66FFFFFF),
            0.35f to Color.Transparent,
        )
        val glassBorderBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xF2FFFFFF),
                Color(0x6649C8C3),
                Color(0xAAFFFFFF),
            ),
        )
        Modifier
            .background(glassVerticalBrush, capsuleShape)
            .background(glassCyanSheen, capsuleShape)
            .background(glassTopSpecular, capsuleShape)
            .border(1.dp, glassBorderBrush, capsuleShape)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = if (trackingDark) 24.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = capsuleShape,
            color = Color.Transparent,
            shadowElevation = if (isDark) 6.dp else 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 372.dp)
                .heightIn(min = if (trackingDark) 72.dp else 60.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(capsuleShape)
                    .then(containerBgModifier)
                    .padding(horizontal = 6.dp, vertical = if (trackingDark) 8.dp else 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    val isSelected = item.id == selectedId
                    GlueckNavBarItem(
                        item = item,
                        isSelected = isSelected,
                        isDark = isDark,
                        showLabels = showLabels,
                        expanded = trackingDark,
                        minHeight = if (trackingDark) 56.dp else 48.dp,
                        onClick = { onSelect(item) },
                        modifier = if (isSelected && !showLabels) {
                            Modifier.width(if (trackingDark) 100.dp else 82.dp)
                        } else {
                            Modifier.weight(1f)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GlueckNavBarItem(
    item: GlueckNavItem,
    isSelected: Boolean,
    isDark: Boolean,
    showLabels: Boolean,
    minHeight: androidx.compose.ui.unit.Dp,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val interactionSource = remember { MutableInteractionSource() }

    val targetTint = if (expanded) {
        if (isSelected) Color(0xFF78D9CB) else Color(0xFFE2E9F0)
    } else if (isDark) {
        if (isSelected) Color.White else extended.navIconUnselected
    } else {
        if (isSelected) extended.onNavGlow else extended.navIconUnselected
    }
    val iconTint by animateColorAsState(
        targetValue = targetTint,
        label = "navIconTint",
    )
    val labelColor by animateColorAsState(
        targetValue = targetTint,
        label = "navLabelColor",
    )

    val pillShape = RoundedCornerShape(24.dp)
    val pillModifier = if (isSelected) {
        if (isDark) {
            val darkPillBrush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF3E4046),
                    Color(0xFF1D1F24),
                ),
            )
            val darkPillBorder = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.26f),
                    Color.White.copy(alpha = 0.08f),
                ),
            )
            Modifier
                .background(darkPillBrush, pillShape)
                .border(1.dp, darkPillBorder, pillShape)
        } else {
            val lightPillBrush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xF2FFFFFF),
                    Color(0xB8C5EFEF),
                ),
            )
            val lightPillBorder = Brush.verticalGradient(
                colors = listOf(
                    Color.White,
                    Color(0x8849C8C3),
                ),
            )
            Modifier
                .background(lightPillBrush, pillShape)
                .border(1.dp, lightPillBorder, pillShape)
        }
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = maxOf(minHeight, spacing.minTouchTarget))
            .clip(pillShape)
            .then(pillModifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .semantics {
                role = Role.Tab
                selected = isSelected
                contentDescription = item.label
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(36.dp),
            ) {
                val resolvedIconSize = item.iconSizeDp.dp
                val outlineRes = item.iconRes
                if (outlineRes != null) {
                    Icon(
                        painter = painterResource(outlineRes),
                        contentDescription = item.label,
                        tint = iconTint,
                        modifier = Modifier.size(resolvedIconSize),
                    )
                } else {
                    Icon(
                        imageVector = item.unselectedIcon,
                        contentDescription = item.label,
                        tint = iconTint,
                        modifier = Modifier.size(resolvedIconSize),
                    )
                }
            }
            if (showLabels) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = labelColor,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
