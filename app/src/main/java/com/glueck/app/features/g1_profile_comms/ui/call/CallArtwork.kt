package com.glueck.app.features.g1_profile_comms.ui.call

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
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
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.ui.rememberPrefersReducedMotion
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
internal fun Modifier.orbHalo(alpha: () -> Float): Modifier = drawBehind {
    val radius = size.minDimension * 0.62f
    drawCircle(
        // The halo is wider than its box: a layer with alpha would clip it to a square.
        alpha = alpha(),
        brush = Brush.radialGradient(
            0.72f to Teal.copy(alpha = 0.40f),
            1f to Teal.copy(alpha = 0f),
            center = center,
            radius = radius,
        ),
        radius = radius,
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

/**
 * Reads of the running animation, made while drawing so a frame never recomposes the screen.
 * The defaults are the still artwork of the Figma frame.
 */
internal class CallMotion(
    val orbScale: () -> Float = { 1f },
    val haloAlpha: () -> Float = { 1f },
    val ringDegrees: () -> Float = { 0f },
    /** 0..1 through one loop of the slowest wave. */
    val wavePhase: () -> Float = { 0f },
    val waveSwell: () -> Float = { 1f },
)

@Composable
internal fun rememberCallMotion(status: CallStatus): CallMotion {
    if (status == CallStatus.ENDED || rememberPrefersReducedMotion()) return remember { CallMotion() }
    // A call being set up breathes faster than one that is connected.
    val breathMs = if (status == CallStatus.IN_CALL) 3_000 else 1_800
    return key(breathMs) {
        val transition = rememberInfiniteTransition(label = "s11CallArtwork")
        @Composable
        fun loop(from: Float, to: Float, millis: Int, mode: RepeatMode, easing: Easing, label: String) =
            transition.animateFloat(from, to, infiniteRepeatable(tween(millis, easing = easing), mode), label)

        val scale = loop(0.96f, 1.04f, breathMs, RepeatMode.Reverse, FastOutSlowInEasing, "orbScale")
        val halo = loop(0.7f, 1f, breathMs, RepeatMode.Reverse, FastOutSlowInEasing, "haloAlpha")
        val ring = loop(0f, 360f, 9_000, RepeatMode.Restart, LinearEasing, "ringDegrees")
        val phase = loop(0f, 1f, 3_200, RepeatMode.Restart, LinearEasing, "wavePhase")
        val swell = loop(0.88f, 1.12f, 2_400, RepeatMode.Reverse, FastOutSlowInEasing, "waveSwell")
        remember(transition) {
            CallMotion({ scale.value }, { halo.value }, { ring.value }, { phase.value }, { swell.value })
        }
    }
}

private class Wave(val amplitude: Float, val offset: Float, val loops: Int, val brush: Brush, val stroke: Stroke) {
    /** Reused every frame. */
    val path = Path()
}

internal fun Modifier.callWaves(motion: CallMotion): Modifier = drawWithCache {
    val period = 97.dp.toPx()
    // The ends fade out, as the frame's mask does.
    fun wave(amplitude: Float, offset: Float, loops: Int, color: Color, width: Float) = Wave(
        amplitude,
        offset,
        loops,
        Brush.horizontalGradient(
            0f to color.copy(alpha = 0f),
            0.2f to color,
            0.8f to color,
            1f to color.copy(alpha = 0f),
        ),
        Stroke(width),
    )
    // Whole numbers of loops, so no wave jumps when the phase starts over.
    val waves = listOf(
        wave(13.dp.toPx(), 0.00f, 1, Teal, 2.5.dp.toPx()),
        wave(8.dp.toPx(), 0.06f, 2, Aqua.copy(alpha = 0.7f), 2.dp.toPx()),
        wave(5.dp.toPx(), 0.12f, 3, Sand.copy(alpha = 0.6f), 1.5.dp.toPx()),
    )
    onDrawBehind {
        val phase = motion.wavePhase()
        val swell = motion.waveSwell()
        waves.forEach { wave ->
            val shift = wave.offset + phase * wave.loops
            wave.path.rewind()
            var x = 0f
            while (x <= size.width) {
                val y = size.height / 2f + wave.amplitude * swell * sin((x / period + shift) * 2f * PI).toFloat()
                if (x == 0f) wave.path.moveTo(x, y) else wave.path.lineTo(x, y)
                x += 4f
            }
            drawPath(wave.path, wave.brush, style = wave.stroke)
        }
    }
}
