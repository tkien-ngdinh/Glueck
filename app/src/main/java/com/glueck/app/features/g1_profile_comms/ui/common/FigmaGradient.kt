package com.glueck.app.features.g1_profile_comms.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform

/** A Figma radial layer: colour stops and the first two rows of its gradient transform. */
class FigmaRadial(
    private val stops: Array<Pair<Float, Color>>,
    private val m00: Float,
    private val m02: Float,
    private val m11: Float,
    private val m12: Float,
) {
    /** Gradient space has its centre at (0.5, 0.5) with radius 0.5; this maps it back to the layer. */
    fun center(size: Size) = Offset((0.5f - m02) / m00 * size.width, (0.5f - m12) / m11 * size.height)
    fun radius(size: Size) = Offset(0.5f / m00 * size.width, 0.5f / m11 * size.height)
    fun brush(center: Offset, radius: Float): Brush =
        Brush.radialGradient(colorStops = stops, center = center, radius = radius)
}

/** Vertical base fill plus elliptical radial layers, exactly as stacked in the Figma frame. */
fun Modifier.figmaGradient(base: List<Color>?, vararg layers: FigmaRadial): Modifier = drawWithCache {
    val brushes = layers.map { layer ->
        val center = layer.center(size)
        val radius = layer.radius(size)
        Triple(center, radius, layer.brush(center, radius.x.coerceAtLeast(1f)))
    }
    onDrawBehind {
        if (base != null) drawRect(Brush.verticalGradient(base))
        brushes.forEach { (center, radius, brush) ->
            val scaleY = radius.y / radius.x
            withTransform({ scale(1f, scaleY, center) }) {
                // Undo the scale on the rect so it still covers the whole layer.
                drawRect(
                    brush = brush,
                    topLeft = Offset(0f, center.y - center.y / scaleY),
                    size = Size(size.width, size.height / scaleY),
                )
            }
        }
    }
}

private fun clear(color: Long) = Color(color).copy(alpha = 0f)

private fun glow(color: Long, at: Float, m00: Float, m02: Float, m11: Float, m12: Float) =
    FigmaRadial(arrayOf(0f to Color(color), at to clear(color)), m00, m02, m11, m12)

private fun anchor(inner: Long, mid: Long, m00: Float, m02: Float, m11: Float, m12: Float) =
    FigmaRadial(arrayOf(0f to Color(inner), 0.30f to Color(mid), 0.65f to clear(mid)), m00, m02, m11, m12)

/** Navy and aqua hero mesh: S01, S16 and the S19 badge. */
fun Modifier.heroMesh(): Modifier = figmaGradient(
    listOf(Color(0xFF006B6D), Color(0xFF078A89)),
    glow(0xFF8BE2E3, 0.60f, 0.56f, 0.39f, 0.62f, -0.12f),
    glow(0xFFAEE8DE, 0.60f, 0.71f, -0.21f, 0.56f, 0.50f),
    anchor(0xFF0A1A3F, 0xFF102A6B, 0.42f, 0.50f, 0.50f, 0.50f),
)

/** Teal mesh with a warm corner: the S18 and account badges. */
fun Modifier.warmMesh(): Modifier = figmaGradient(
    listOf(Color(0xFF007678), Color(0xFF008C8B)),
    glow(0xFFB4EFE3, 0.60f, 0.56f, 0.39f, 0.62f, -0.12f),
    glow(0xFFFDDCAB, 0.60f, 0.71f, -0.21f, 0.56f, 0.50f),
    anchor(0xFF062F34, 0xFF005556, 0.42f, 0.50f, 0.50f, 0.50f),
)

/** The 44dp brand mark above the sign-in forms. */
fun Modifier.brandMesh(): Modifier = figmaGradient(
    listOf(Color(0xFF078A89), Color(0xFF49C8C3), Color(0xFF8BE2E3)),
    glow(0xFF006B6D, 0.65f, 0.59f, 0.50f, 0.71f, 0f),
    glow(0xFFAEE8DE, 0.62f, 0.67f, -0.17f, 0.62f, 0.50f),
    anchor(0xFF0C111D, 0xFF101828, 0.42f, 0.50f, 0.53f, 0.50f),
)

/** The round sparkle mark in the note cards. */
fun Modifier.sparkleMesh(): Modifier = figmaGradient(
    listOf(Color(0xFF007678), Color(0xFF007678)),
    FigmaRadial(arrayOf(0f to Color(0xFFB4EFE3), 0.70f to Color(0xFF007678)), 0.71f, 0.25f, 0.71f, 0.29f),
)

/** The two full-screen glows of every dark frame. */
fun Modifier.darkPageGlows(): Modifier = figmaGradient(
    null,
    glow(0x242646AA, 0.70f, 0.83f, -0.33f, 1.67f, 0.50f),
    glow(0x2996481E, 0.70f, 0.71f, 0.50f, 1.32f, -0.82f),
)
