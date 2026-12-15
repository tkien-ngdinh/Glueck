package com.glueck.app.core.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val (containerColor, contentColor, borderColor) = when (tone) {
        GlueckBadgeTone.Success -> Triple(
            extended.successContainer,
            extended.onSuccessContainer,
            if (isDark) extended.onSuccessContainer.copy(alpha = 0.28f) else Color(0xFFABEFC6),
        )
        GlueckBadgeTone.Warning -> Triple(
            extended.warningContainer,
            extended.onWarningContainer,
            if (isDark) extended.onWarningContainer.copy(alpha = 0.28f) else Color(0xFFFEDF89),
        )
        GlueckBadgeTone.Danger -> Triple(
            extended.dangerContainer,
            extended.onDangerContainer,
            if (isDark) extended.onDangerContainer.copy(alpha = 0.28f) else Color(0xFFFECDCA),
        )
        GlueckBadgeTone.Info -> Triple(
            extended.infoContainer,
            extended.onInfoContainer,
            if (isDark) extended.onInfoContainer.copy(alpha = 0.28f) else Color(0xFFB2DDFF),
        )
        GlueckBadgeTone.Neutral -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            extended.cardBorder,
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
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
