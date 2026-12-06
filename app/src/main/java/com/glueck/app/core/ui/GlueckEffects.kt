package com.glueck.app.core.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.Cyan400

/**
 * Draws the signature soft radial Cyan glow behind active or featured icons
 * while remaining compatible with minSdk = 24 without heavy RenderEffect blur.
 */
fun Modifier.glueckRadialGlow(
    alpha: Float = 1f,
    glowRadius: Dp = 28.dp,
    glowColor: Color = Cyan400,
): Modifier = drawBehind {
    if (alpha > 0.01f) {
        val radiusPx = glowRadius.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to glowColor.copy(alpha = 0.72f * alpha),
                    0.38f to glowColor.copy(alpha = 0.44f * alpha),
                    0.70f to glowColor.copy(alpha = 0.16f * alpha),
                    1.0f to Color.Transparent,
                ),
                center = center,
                radius = radiusPx,
            ),
            radius = radiusPx,
            center = center,
        )
    }
}
