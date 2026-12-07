package com.glueck.app.core.ui

import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glueck.app.core.designsystem.GlueckTheme

/**
 * Calming, purposeful motion timing tokens for Glueck (medical & family care UX).
 */
object GlueckMotionTokens {
    const val QuickMs = 140
    const val StandardMs = 220
    const val GentleMs = 300
    const val UrgentPulseMs = 1600
    const val PressedScale = 0.97f
    const val CardPressedScale = 0.985f
}

/**
 * Returns true if the user disabled animations in Android system accessibility settings.
 */
@Composable
fun rememberPrefersReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        scale == 0f
    }
}

/**
 * Draws the signature soft radial Cyan glow behind the active bottom navigation icon
 * while remaining compatible with minSdk = 24 without heavy RenderEffect blur.
 */
fun Modifier.glueckRadialGlow(
    alpha: Float = 1f,
    glowRadius: Dp = 28.dp,
    glowColor: Color? = null,
): Modifier = composed {
    val resolvedColor = glowColor ?: GlueckTheme.colors.navGlowCenter
    drawBehind {
        if (alpha > 0.01f) {
            val radiusPx = glowRadius.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to resolvedColor.copy(alpha = 0.72f * alpha),
                        0.38f to resolvedColor.copy(alpha = 0.44f * alpha),
                        0.70f to resolvedColor.copy(alpha = 0.16f * alpha),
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
}

/**
 * Subtle tactile press scale (1f -> 0.97f) for buttons and interactive cards.
 * Automatically disables when [enabled] is false or reduced motion is active.
 */
fun Modifier.glueckPressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = GlueckMotionTokens.PressedScale,
): Modifier = composed {
    val reducedMotion = rememberPrefersReducedMotion()
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = if (enabled && isPressed && !reducedMotion) pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (reducedMotion) snap() else tween(
            durationMillis = GlueckMotionTokens.QuickMs,
            easing = FastOutSlowInEasing,
        ),
        label = "glueckPressScale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Slow, gentle breathing pulse reserved strictly for emergency / SOS indicators (C12, C18).
 */
fun Modifier.glueckUrgentPulse(
    enabled: Boolean = true,
): Modifier = composed {
    val reducedMotion = rememberPrefersReducedMotion()
    if (!enabled || reducedMotion) return@composed this

    val transition = rememberInfiniteTransition(label = "glueckUrgentPulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = GlueckMotionTokens.UrgentPulseMs,
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "urgentPulseAlpha",
    )
    this.graphicsLayer { alpha = pulseAlpha }
}

fun glueckScreenEnterTransition(reducedMotion: Boolean): EnterTransition =
    if (reducedMotion) {
        EnterTransition.None
    } else {
        fadeIn(animationSpec = tween(GlueckMotionTokens.StandardMs, easing = FastOutSlowInEasing)) +
            slideInVertically(
                animationSpec = tween(GlueckMotionTokens.GentleMs, easing = FastOutSlowInEasing),
                initialOffsetY = { fullHeight -> fullHeight / 28 },
            )
    }

fun glueckScreenExitTransition(reducedMotion: Boolean): ExitTransition =
    if (reducedMotion) {
        ExitTransition.None
    } else {
        fadeOut(animationSpec = tween(GlueckMotionTokens.QuickMs, easing = FastOutSlowInEasing))
    }
