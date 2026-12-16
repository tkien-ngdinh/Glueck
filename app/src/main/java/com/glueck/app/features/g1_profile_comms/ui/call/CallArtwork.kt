package com.glueck.app.features.g1_profile_comms.ui.call

import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/* Artwork of Figma 2062:5607: two background glows, the orb (2062:5652) and the waves (2062:5668). */

private val Teal = Color(0xFF078A89)
private val Aqua = Color(0xFF8BE2E3)
private val Sand = Color(0xFFFDDCAB)

internal fun Modifier.callGlows(): Modifier = drawBehind {
    // The frame's two elliptical gradients (2062:5613, 2062:5615), fading out at 70% of their radius.
    fun glow(color: Color, center: Offset, radiusX: Float, radiusY: Float) {
        scale(1f, radiusY / radiusX, center) {
            drawCircle(
                brush = Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radiusX),
                radius = radiusX,
                center = center,
            )
        }
    }
    glow(Color(0x29008C8B), Offset(size.width, 0f), size.width * 0.35f, size.height * 0.14f)
    glow(Color(0x47006B6D), Offset(size.width * 0.5f, size.height * 0.52f), size.width * 0.42f, size.height * 0.238f)
}

private val ringColors = arrayOf(
    0f to Teal,
    0.25f to Aqua,
    0.5f to Sand,
    0.75f to Color(0xFF008C8B),
    1f to Teal,
)

/** Soft light around the orb. A gradient rather than a blur, which does nothing below Android 12. */
internal fun Modifier.orbHalo(): Modifier = drawBehind {
    val radius = size.minDimension * 0.62f
    drawCircle(
        Brush.radialGradient(
            0.72f to Teal.copy(alpha = 0.40f),
            1f to Teal.copy(alpha = 0f),
            center = center,
            radius = radius,
        ),
        radius,
    )
}

internal fun Modifier.orbRing(): Modifier = drawBehind {
    val width = 3.dp.toPx()
    rotate(-90f) {
        drawCircle(
            Brush.sweepGradient(colorStops = ringColors, center = center),
            radius = (size.minDimension - width) / 2f,
            style = Stroke(width),
        )
    }
}

internal fun Modifier.orbSphere(): Modifier = drawBehind {
    val radius = size.minDimension / 2f
    drawCircle(
        Brush.radialGradient(
            0f to Color.White,
            0.16f to Color(0xFFAEE8DE),
            0.40f to Color(0xFF49C8C3),
            0.66f to Color(0xFF006B6D),
            1f to Color(0xFF102A56),
            center = Offset(size.width * 0.30f, size.height * 0.25f),
            radius = size.width * 0.75f,
        ),
        radius,
    )
    // Inner shadow from the lower right and the warm reflection near the bottom.
    drawCircle(
        Brush.radialGradient(
            0.62f to Color.Transparent,
            1f to Color(0x8C07090F),
            center = Offset(size.width * 0.40f, size.height * 0.38f),
            radius = radius * 1.2f,
        ),
        radius,
    )
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0x8CFDDCAB), Color(0x00FDDCAB)),
            center = Offset(size.width * 0.70f, size.height * 0.80f),
            radius = size.width * 0.34f,
        ),
        radius,
    )
}

internal fun Modifier.callWaves(): Modifier = drawWithCache {
    val period = 97.dp.toPx()
    fun wave(amplitude: Float, shift: Float): Path {
        val path = Path()
        var x = 0f
        while (x <= size.width) {
            val y = size.height / 2f + amplitude * sin((x / period + shift) * 2f * PI).toFloat()
            if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            x += 4f
        }
        return path
    }
    val waves = listOf(
        Triple(wave(13.dp.toPx(), 0.00f), Teal, 2.5.dp.toPx()),
        Triple(wave(8.dp.toPx(), 0.06f), Aqua.copy(alpha = 0.7f), 2.dp.toPx()),
        Triple(wave(5.dp.toPx(), 0.12f), Sand.copy(alpha = 0.6f), 1.5.dp.toPx()),
    )
    onDrawBehind {
        waves.forEach { (path, color, width) ->
            // The ends fade out, as the frame's mask does.
            val brush = Brush.horizontalGradient(
                0f to color.copy(alpha = 0f),
                0.2f to color,
                0.8f to color,
                1f to color.copy(alpha = 0f),
            )
            drawPath(path, brush, style = Stroke(width))
        }
    }
}
