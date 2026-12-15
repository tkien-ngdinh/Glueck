package com.glueck.app.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
)

/**
 * Floating Pill Bottom Bar with soft shadow, filled active Lucide icons,
 * close label spacing, and Option A Radial Glow indicator.
 */
@Composable
fun GlueckBottomBar(
    items: List<GlueckNavItem>,
    selectedId: String,
    onSelect: (GlueckNavItem) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = false,
) {
    val extended = GlueckTheme.colors

    val navSurfaceBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF191B21),
            Color(0xFF121418),
            Color(0xFF0C0D10),
        ),
    )
    val navBorderBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF54CBC6),
            Color(0xFF213233),
            Color(0xFF46BCB7),
        ),
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(36.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, navBorderBrush),
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 372.dp)
                .heightIn(min = 72.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(navSurfaceBrush),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    val isSelected = item.id == selectedId
                    GlueckNavBarItem(
                        item = item,
                        isSelected = isSelected,
                        showLabels = showLabels,
                        onClick = { onSelect(item) },
                        modifier = if (isSelected && !showLabels) {
                            Modifier.width(100.dp)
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
    showLabels: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing
    val interactionSource = remember { MutableInteractionSource() }

    val glowAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        label = "navGlowAlpha",
    )
    val unselectedNavTint = Color(0xFFB4B4BB)
    val iconTint by animateColorAsState(
        targetValue = if (isSelected) Color.White else unselectedNavTint,
        label = "navIconTint",
    )
    val labelColor by animateColorAsState(
        targetValue = if (isSelected) Color.White else unselectedNavTint,
        label = "navLabelColor",
    )

    val pillShape = RoundedCornerShape(28.dp)
    Surface(
        shape = pillShape,
        color = if (isSelected && !showLabels) Color(0xFF3A3B40) else Color.Transparent,
        border = if (isSelected && !showLabels) {
            BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
        } else {
            null
        },
        modifier = modifier
            .heightIn(min = if (showLabels) spacing.minTouchTarget else 56.dp)
            .clip(pillShape)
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
                modifier = Modifier
                    .size(36.dp)
                    .glueckRadialGlow(alpha = glowAlpha, glowRadius = 28.dp),
            ) {
                val iconSize = if (isSelected) 24.dp else 22.dp
                val activeRes = if (isSelected) (item.selectedIconRes ?: item.iconRes) else item.iconRes
                if (activeRes != null) {
                    Icon(
                        painter = painterResource(activeRes),
                        contentDescription = item.label,
                        tint = iconTint,
                        modifier = Modifier.size(iconSize),
                    )
                } else {
                    Icon(
                        imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                        contentDescription = item.label,
                        tint = iconTint,
                        modifier = Modifier.size(iconSize),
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
