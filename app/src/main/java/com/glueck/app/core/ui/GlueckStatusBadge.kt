package com.glueck.app.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.GlueckTheme

enum class GlueckBadgeTone {
    Success,
    Warning,
    Danger,
    Info,
    Neutral,
}

/**
 * Semantic status pill using WCAG AA container/onContainer pairs (never raw emojis).
 */
@Composable
fun GlueckStatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: GlueckBadgeTone = GlueckBadgeTone.Info,
    icon: ImageVector? = null,
) {
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing

    val (containerColor, contentColor) = when (tone) {
        GlueckBadgeTone.Success -> extended.successContainer to extended.onSuccessContainer
        GlueckBadgeTone.Warning -> extended.warningContainer to extended.onWarningContainer
        GlueckBadgeTone.Danger -> extended.dangerContainer to extended.onDangerContainer
        GlueckBadgeTone.Info -> extended.infoContainer to extended.onInfoContainer
        GlueckBadgeTone.Neutral -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
