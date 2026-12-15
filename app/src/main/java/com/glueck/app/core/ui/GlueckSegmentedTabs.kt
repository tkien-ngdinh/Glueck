package com.glueck.app.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode

/**
 * Pill-shaped segmented tab control matching Figma S04 ("Hôm nay / Đã qua / Sắp tới")
 * and S07 ("Sáng / Trưa / Tối") with Light/Dark and EasyMode support.
 */
@Composable
fun GlueckSegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compactLabelSize: Boolean = false,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, label ->
                val isSelected = index == selectedIndex
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, extended.cardBorder) else null,
                    shadowElevation = if (isSelected) 1.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (spacing.minTouchTarget > 48.dp) spacing.minTouchTarget else 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSelect(index) }
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                        },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.sm),
                    ) {
                        Text(
                            text = label,
                            style = when {
                                compactLabelSize && isSelected -> MaterialTheme.typography.labelLarge
                                compactLabelSize -> GlueckTextStyles.label14Medium
                                isSelected -> GlueckTextStyles.title15SemiBold
                                else -> GlueckTextStyles.label15Medium
                            }.scaledForEasyMode(),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                extended.textMuted
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
