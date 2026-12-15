package com.glueck.app.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.GlueckTheme

enum class GlueckBadgeTone {
    Success,
    Warning,
    Danger,
    Info,
    Neutral,
    Teal,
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
    bordered: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.labelMedium,
    leadingDotColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = GlueckTheme.spacing.md,
        vertical = GlueckTheme.spacing.xs,
    ),
    shape: Shape = RoundedCornerShape(999.dp),
) {
    val extended = GlueckTheme.colors
    val spacing = GlueckTheme.spacing

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val (containerColor, contentColor, borderColor) = when (tone) {
        GlueckBadgeTone.Success -> if (isDark) {
            Triple(Color(0xFF1B332A), Color(0xFF75E0A7), Color(0xFF75E0A7).copy(alpha = 0.28f))
        } else {
            Triple(extended.successContainer, extended.onSuccessContainer, Color(0xFFABEFC6))
        }
        GlueckBadgeTone.Warning -> if (isDark) {
            Triple(Color(0xFF3B2C1B), Color(0xFFFDB022), Color(0xFFFDB022).copy(alpha = 0.28f))
        } else {
            Triple(extended.warningContainer, extended.onWarningContainer, Color(0xFFFEDF89))
        }
        GlueckBadgeTone.Danger -> if (isDark) {
            Triple(Color(0xFF3A2222), Color(0xFFFDA29B), Color(0xFF904541))
        } else {
            Triple(extended.dangerContainer, extended.onDangerContainer, Color(0xFFFECDCA))
        }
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
        GlueckBadgeTone.Teal -> if (isDark) {
            Triple(Color(0xFF182D2F), Color(0xFF8BE2E3), Color(0xFF49C8C3))
        } else {
            Triple(Color(0xFFEAF8F5), Color(0xFF006B6D), Color(0xFFAEE8DE))
        }
    }

    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = if (bordered) BorderStroke(1.dp, borderColor) else null,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            modifier = Modifier.padding(contentPadding),
        ) {
            if (leadingDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(leadingDotColor),
                )
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = text,
                style = textStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
