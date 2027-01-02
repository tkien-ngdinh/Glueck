package com.glueck.app.core.designsystem

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Immutable
data class GlueckExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val danger: Color,
    val onDanger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val backgroundGradientTop: Color,
    val backgroundGradientBottom: Color,
    val navPillSurface: Color,
    val navPillBorder: Color,
    val navGlowCenter: Color,
    val onNavGlow: Color,
    val navIconUnselected: Color,
    val cardBorder: Color,
    val borderStrong: Color,
    val raisedSurface: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val inverseCta: Color,
    val onInverseCta: Color,
    val brandAction: Color,
    val onBrandAction: Color,
    val brandGradientStart: Color,
    val brandGradientEnd: Color,
    val brandSoft: Color,
    val onBrandSoft: Color,
    val dotIndicator: Color,
    val heroGradientStart: Color,
    val heroGradientMid: Color,
    val heroGradientEnd: Color,
    val heroGlowTopRight: Color,
    val heroGlowBottomLeft: Color,
    val heroAccentWarm: Color,
    val heroBadgeSurface: Color,
    val heroBadgeText: Color,
    val onHeroGradient: Color,
    val progressPrimary: Color,
    val progressSecondary: Color,
    val sectionAccentOverview: Color,
    val sectionAccentNext: Color,
    val sectionAccentPast: Color,
    val statTintPrimary: Color,
    val statTintSecondary: Color,
    val shareAccentContainer: Color,
    val onShareAccentContainer: Color,
    val saveCtaSurface: Color,
    val onSaveCta: Color,
    val switchActiveTrack: Color,
    val bannerWarmTint: Color,
)

internal val GlueckLightExtendedColors = GlueckExtendedColors(
    success = Emerald700,
    onSuccess = Neutral0,
    successContainer = Emerald50,
    onSuccessContainer = Emerald700,
    warning = Amber700,
    onWarning = Neutral0,
    warningContainer = Gold100,
    onWarningContainer = Amber900,
    danger = Red700,
    onDanger = Neutral0,
    dangerContainer = Red100,
    onDangerContainer = Red900,
    info = Blue700,
    onInfo = Neutral0,
    infoContainer = Blue100,
    onInfoContainer = Blue900,
    backgroundGradientTop = Teal50,
    backgroundGradientBottom = Zinc100,
    navPillSurface = Teal50,
    navPillBorder = Cyan200,
    navGlowCenter = Cyan400,
    onNavGlow = Cyan700,
    navIconUnselected = Slate700,
    cardBorder = Slate200,
    borderStrong = Slate300,
    raisedSurface = Zinc50,
    textSecondary = Slate700,
    textMuted = Slate500,
    inverseCta = Slate900,
    onInverseCta = Neutral0,
    brandAction = Cyan700,
    onBrandAction = Neutral0,
    brandGradientStart = Cyan800,
    brandGradientEnd = Cyan700,
    brandSoft = Teal50,
    onBrandSoft = Cyan700,
    dotIndicator = Red500,
    heroGradientStart = Cyan975,
    heroGradientMid = Teal450,
    heroGradientEnd = Teal250,
    heroGlowTopRight = Teal150,
    heroGlowBottomLeft = Teal650,
    heroAccentWarm = Sage300,
    heroBadgeSurface = Teal100,
    heroBadgeText = Cyan975,
    onHeroGradient = Neutral0,
    progressPrimary = Cyan700,
    progressSecondary = Cyan400,
    sectionAccentOverview = Cyan700,
    sectionAccentNext = Cyan700,
    sectionAccentPast = Cyan700,
    statTintPrimary = MintTintLight,
    statTintSecondary = CreamTintLight,
    shareAccentContainer = Pink50,
    onShareAccentContainer = Pink600,
    saveCtaSurface = Slate900,
    onSaveCta = Neutral0,
    switchActiveTrack = Slate900,
    bannerWarmTint = Peach50,
)

internal val GlueckDarkExtendedColors = GlueckExtendedColors(
    success = Emerald300,
    onSuccess = Green900,
    successContainer = Green900,
    onSuccessContainer = Emerald300,
    warning = Gold300,
    onWarning = Amber900,
    warningContainer = Amber900,
    onWarningContainer = Gold100,
    danger = Red300,
    onDanger = Red900,
    dangerContainer = Red900,
    onDangerContainer = Red100,
    info = Blue300,
    onInfo = Blue900,
    infoContainer = Blue900,
    onInfoContainer = Blue100,
    backgroundGradientTop = Cyan950,
    backgroundGradientBottom = Charcoal950,
    navPillSurface = Charcoal900,
    navPillBorder = Teal300,
    navGlowCenter = Teal300,
    onNavGlow = Neutral0,
    navIconUnselected = Zinc150,
    cardBorder = Charcoal750,
    borderStrong = Charcoal700,
    raisedSurface = Charcoal850,
    textSecondary = Zinc300,
    textMuted = Zinc500,
    inverseCta = Zinc150,
    onInverseCta = Slate900,
    brandAction = Cyan700,
    onBrandAction = Neutral0,
    brandGradientStart = Teal975,
    brandGradientEnd = Cyan700,
    brandSoft = Cyan900,
    onBrandSoft = Teal300,
    dotIndicator = Red500,
    heroGradientStart = Cyan975,
    heroGradientMid = Teal450,
    heroGradientEnd = Teal250,
    heroGlowTopRight = Teal150,
    heroGlowBottomLeft = Teal650,
    heroAccentWarm = Sage300,
    heroBadgeSurface = Teal100,
    heroBadgeText = Cyan975,
    onHeroGradient = Neutral0,
    progressPrimary = Teal300,
    progressSecondary = Cyan400,
    sectionAccentOverview = Orange500,
    sectionAccentNext = Emerald500,
    sectionAccentPast = Teal275,
    statTintPrimary = MintTintDark,
    statTintSecondary = CreamTintDark,
    shareAccentContainer = Pink900,
    onShareAccentContainer = Pink300,
    saveCtaSurface = Cyan700,
    onSaveCta = Neutral0,
    switchActiveTrack = Emerald500,
    bannerWarmTint = Charcoal850,
)

val LocalGlueckExtendedColors = staticCompositionLocalOf { GlueckLightExtendedColors }

internal val GlueckLightColorScheme = lightColorScheme(
    primary = Cyan700,
    onPrimary = Neutral0,
    primaryContainer = Teal50,
    onPrimaryContainer = Cyan800,
    secondary = Cyan600,
    onSecondary = Neutral0,
    secondaryContainer = Cyan50,
    onSecondaryContainer = Cyan800,
    tertiary = Amber700,
    onTertiary = Neutral0,
    tertiaryContainer = Gold400,
    onTertiaryContainer = Slate900,
    background = Zinc100,
    onBackground = Slate900,
    surface = Neutral0,
    onSurface = Slate900,
    surfaceVariant = Zinc50,
    onSurfaceVariant = Slate600,
    outline = Neutral500,
    outlineVariant = Slate200,
    error = Red700,
    onError = Neutral0,
    errorContainer = Red100,
    onErrorContainer = Red900,
)

internal val GlueckDarkColorScheme = darkColorScheme(
    primary = Teal300,
    onPrimary = Cyan950,
    primaryContainer = Cyan900,
    onPrimaryContainer = Cyan100,
    secondary = Cyan400,
    onSecondary = Cyan950,
    secondaryContainer = Cyan950,
    onSecondaryContainer = Cyan200,
    tertiary = Gold400,
    onTertiary = Slate900,
    tertiaryContainer = Amber700,
    onTertiaryContainer = Gold100,
    background = Charcoal950,
    onBackground = Zinc150,
    surface = Charcoal900,
    onSurface = Zinc150,
    surfaceVariant = Charcoal850,
    onSurfaceVariant = Zinc400,
    outline = Neutral500,
    outlineVariant = Charcoal750,
    error = Red300,
    onError = Red900,
    errorContainer = Red700,
    onErrorContainer = Red100,
)

val LocalGlueckEasyMode = staticCompositionLocalOf { false }
val LocalGlueckDarkTheme = staticCompositionLocalOf { false }

object GlueckTheme {
    val colors: GlueckExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalGlueckExtendedColors.current

    val spacing: GlueckSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalGlueckSpacing.current

    val isEasyMode: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalGlueckEasyMode.current

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalGlueckDarkTheme.current
}

@Composable
fun GlueckTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    easyMode: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> GlueckDarkColorScheme
        else -> GlueckLightColorScheme
    }

    val extendedColors = if (darkTheme) GlueckDarkExtendedColors else GlueckLightExtendedColors
    val spacing = if (easyMode) EasyGlueckSpacing else StandardGlueckSpacing
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(activity.window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalGlueckExtendedColors provides extendedColors,
        LocalGlueckSpacing provides spacing,
        LocalGlueckEasyMode provides easyMode,
        LocalGlueckDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = if (easyMode) GlueckEasyTypography else GlueckTypography,
            shapes = GlueckShapes,
            content = content,
        )
    }
}

internal object GlueckNavSurface {
    val darkFill = listOf(Charcoal910, Charcoal960, Charcoal990)
    val darkRim = listOf(Teal290, Teal990, Teal380)
    val darkSelection = listOf(Charcoal680, Charcoal880)
    val lightFill = listOf(Neutral0.copy(alpha = 214f / 255f), Teal50.copy(alpha = 186f / 255f), Teal110.copy(alpha = 194f / 255f))
    val lightSheen = listOf(Teal300.copy(alpha = 40f / 255f), Cyan300.copy(alpha = 20f / 255f), Cyan700.copy(alpha = 40f / 255f))
    val lightSpecular = Neutral0.copy(alpha = 0.4f)
    val lightRim = listOf(Neutral0.copy(alpha = 242f / 255f), Teal300.copy(alpha = 0.4f), Neutral0.copy(alpha = 170f / 255f))
    val lightSelection = listOf(Neutral0.copy(alpha = 242f / 255f), Cyan200.copy(alpha = 184f / 255f))
    val lightSelectionRim = listOf(Neutral0, Teal300.copy(alpha = 136f / 255f))
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
