package com.glueck.app.core.designsystem

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class DesignSystemContrastTest {

    @Test
    fun `light color scheme pairs meet WCAG AA 4_5 to 1`() {
        val scheme = GlueckLightColorScheme
        val pairs = listOf(
            "primary / onPrimary" to (scheme.onPrimary to scheme.primary),
            "secondary / onSecondary" to (scheme.onSecondary to scheme.secondary),
            "tertiary / onTertiary" to (scheme.onTertiary to scheme.tertiary),
            "error / onError" to (scheme.onError to scheme.error),
            "background / onBackground" to (scheme.onBackground to scheme.background),
            "surface / onSurface" to (scheme.onSurface to scheme.surface),
            "surfaceVariant / onSurfaceVariant" to (scheme.onSurfaceVariant to scheme.surfaceVariant),
            "primaryContainer / onPrimaryContainer" to (scheme.onPrimaryContainer to scheme.primaryContainer),
            "secondaryContainer / onSecondaryContainer" to (scheme.onSecondaryContainer to scheme.secondaryContainer),
            "tertiaryContainer / onTertiaryContainer" to (scheme.onTertiaryContainer to scheme.tertiaryContainer),
            "errorContainer / onErrorContainer" to (scheme.onErrorContainer to scheme.errorContainer),
        )
        assertAllMeetWcagAa("LightColorScheme", pairs)
    }

    @Test
    fun `dark color scheme pairs meet WCAG AA 4_5 to 1`() {
        val scheme = GlueckDarkColorScheme
        val pairs = listOf(
            "primary / onPrimary" to (scheme.onPrimary to scheme.primary),
            "secondary / onSecondary" to (scheme.onSecondary to scheme.secondary),
            "tertiary / onTertiary" to (scheme.onTertiary to scheme.tertiary),
            "error / onError" to (scheme.onError to scheme.error),
            "background / onBackground" to (scheme.onBackground to scheme.background),
            "surface / onSurface" to (scheme.onSurface to scheme.surface),
            "surfaceVariant / onSurfaceVariant" to (scheme.onSurfaceVariant to scheme.surfaceVariant),
            "primaryContainer / onPrimaryContainer" to (scheme.onPrimaryContainer to scheme.primaryContainer),
            "secondaryContainer / onSecondaryContainer" to (scheme.onSecondaryContainer to scheme.secondaryContainer),
            "tertiaryContainer / onTertiaryContainer" to (scheme.onTertiaryContainer to scheme.tertiaryContainer),
            "errorContainer / onErrorContainer" to (scheme.onErrorContainer to scheme.errorContainer),
        )
        assertAllMeetWcagAa("DarkColorScheme", pairs)
    }

    @Test
    fun `extended semantic color pairs meet WCAG AA 4_5 to 1 in light and dark`() {
        listOf(
            "LightExtendedColors" to Triple(
                GlueckLightExtendedColors,
                GlueckLightColorScheme.surface,
                GlueckLightColorScheme.onSurface,
            ),
            "DarkExtendedColors" to Triple(
                GlueckDarkExtendedColors,
                GlueckDarkColorScheme.surface,
                GlueckDarkColorScheme.onSurface,
            ),
        ).forEach { (label, triple) ->
            val (ext, surface, onSurface) = triple
            val pairs = listOf(
                "success / onSuccess" to (ext.onSuccess to ext.success),
                "successContainer / onSuccessContainer" to (ext.onSuccessContainer to ext.successContainer),
                "warning / onWarning" to (ext.onWarning to ext.warning),
                "warningContainer / onWarningContainer" to (ext.onWarningContainer to ext.warningContainer),
                "danger / onDanger" to (ext.onDanger to ext.danger),
                "dangerContainer / onDangerContainer" to (ext.onDangerContainer to ext.dangerContainer),
                "info / onInfo" to (ext.onInfo to ext.info),
                "infoContainer / onInfoContainer" to (ext.onInfoContainer to ext.infoContainer),
                "inverseCta / onInverseCta" to (ext.onInverseCta to ext.inverseCta),
                "brandSoft / onBrandSoft" to (ext.onBrandSoft to ext.brandSoft),
                "navPillSurface / onNavGlow" to (ext.onNavGlow to ext.navPillSurface),
                "navPillSurface / navIconUnselected" to (ext.navIconUnselected to ext.navPillSurface),
                "statTintPrimary / onSurface" to (onSurface to ext.statTintPrimary),
                "statTintSecondary / onSurface" to (onSurface to ext.statTintSecondary),
                "statTintPrimary / textSecondary" to (ext.textSecondary to ext.statTintPrimary),
                "statTintSecondary / textSecondary" to (ext.textSecondary to ext.statTintSecondary),
                "heroGradientStart / onHeroGradient" to (ext.onHeroGradient to ext.heroGradientStart),
                "heroBadgeSurface / heroBadgeText" to (ext.heroBadgeText to ext.heroBadgeSurface),
                "surface / textSecondary" to (ext.textSecondary to surface),
                "surface / textMuted" to (ext.textMuted to surface),
            )
            assertAllMeetWcagAa(label, pairs)
        }
    }

    @Test
    fun `outline border meets WCAG non-text 3_0 to 1 in light and dark`() {
        listOf(
            "LightOutline" to (GlueckLightColorScheme.outline to GlueckLightColorScheme.background),
            "DarkOutline" to (GlueckDarkColorScheme.outline to GlueckDarkColorScheme.background),
        ).forEach { (label, pair) ->
            val ratio = contrastRatio(pair.first, pair.second)
            assertTrue(
                "$label contrast ratio was %.2f:1, expected >= 3.00:1".format(ratio),
                ratio >= 3.0,
            )
        }
    }

    private fun assertAllMeetWcagAa(
        paletteName: String,
        pairs: List<Pair<String, Pair<Color, Color>>>,
    ) {
        pairs.forEach { (pairName, colors) ->
            val ratio = contrastRatio(colors.first, colors.second)
            assertTrue(
                "$paletteName [$pairName] contrast ratio was %.2f:1, expected >= 4.50:1".format(ratio),
                ratio >= 4.5,
            )
        }
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }
}
