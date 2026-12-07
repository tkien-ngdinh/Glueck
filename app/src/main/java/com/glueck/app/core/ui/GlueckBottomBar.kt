package com.glueck.app.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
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
) {
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = spacing.md, vertical = spacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = extended.navPillSurface,
            border = BorderStroke(1.dp, extended.cardBorder),
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.sm, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    GlueckNavBarItem(
                        item = item,
                        isSelected = item.id == selectedId,
                        onClick = { onSelect(item) },
                        modifier = Modifier.weight(1f),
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
    val iconTint by animateColorAsState(
        targetValue = if (isSelected) extended.onNavGlow else MaterialTheme.colorScheme.onSurface,
        label = "navIconTint",
    )
    val labelColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        label = "navLabelColor",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = spacing.minTouchTarget)
            .clip(MaterialTheme.shapes.large)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .semantics {
                role = Role.Tab
                selected = isSelected
            }
            .padding(horizontal = 2.dp, vertical = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .glueckRadialGlow(alpha = glowAlpha, glowRadius = 28.dp),
        ) {
            val iconSize = if (isSelected) 27.dp else 25.dp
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
