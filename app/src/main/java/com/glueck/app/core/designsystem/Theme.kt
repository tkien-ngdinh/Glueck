package com.glueck.app.core.designsystem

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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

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
    val navGlowCenter: Color,
    val onNavGlow: Color,
    val cardBorder: Color,
)

internal val GlueckLightExtendedColors = GlueckExtendedColors(
    success = Green700,
    onSuccess = Neutral0,
    successContainer = Green100,
    onSuccessContainer = Green900,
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
    backgroundGradientTop = Cyan100,
    backgroundGradientBottom = Neutral0,
    navPillSurface = Neutral0.copy(alpha = 0.94f),
    navGlowCenter = Cyan600,
    onNavGlow = Neutral0,
    cardBorder = Neutral200,
)

internal val GlueckDarkExtendedColors = GlueckExtendedColors(
    success = Green300,
    onSuccess = Green900,
    successContainer = Green900,
    onSuccessContainer = Green100,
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
    backgroundGradientBottom = Neutral950,
    navPillSurface = Neutral900.copy(alpha = 0.94f),
    navGlowCenter = Cyan600,
    onNavGlow = Neutral0,
    cardBorder = Neutral700,
)

val LocalGlueckExtendedColors = staticCompositionLocalOf { GlueckLightExtendedColors }

internal val GlueckLightColorScheme = lightColorScheme(
    primary = Cyan700,
    onPrimary = Neutral0,
    primaryContainer = Cyan200,
    onPrimaryContainer = Cyan800,
    secondary = Cyan600,
    onSecondary = Neutral0,
    secondaryContainer = Cyan50,
    onSecondaryContainer = Cyan800,
    tertiary = Amber700,
    onTertiary = Neutral0,
    tertiaryContainer = Gold400,
    onTertiaryContainer = Neutral900,
    background = Neutral0,
    onBackground = Neutral900,
    surface = Neutral0,
    onSurface = Neutral900,
    surfaceVariant = Cyan50,
    onSurfaceVariant = Neutral600,
    outline = Neutral500,
    outlineVariant = Neutral200,
    error = Red700,
    onError = Neutral0,
    errorContainer = Red100,
    onErrorContainer = Red900,
)

internal val GlueckDarkColorScheme = darkColorScheme(
    primary = Cyan300,
    onPrimary = Cyan900,
    primaryContainer = Cyan900,
    onPrimaryContainer = Cyan100,
    secondary = Cyan400,
    onSecondary = Cyan950,
    secondaryContainer = Cyan950,
    onSecondaryContainer = Cyan200,
    tertiary = Gold400,
    onTertiary = Neutral900,
    tertiaryContainer = Amber700,
    onTertiaryContainer = Gold100,
    background = Neutral950,
    onBackground = Neutral50,
    surface = Neutral900,
    onSurface = Neutral50,
    surfaceVariant = Neutral800,
    onSurfaceVariant = Neutral300,
    outline = Neutral500,
    outlineVariant = Neutral700,
    error = Red300,
    onError = Red900,
    errorContainer = Red700,
    onErrorContainer = Red100,
)

object GlueckTheme {
    val colors: GlueckExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalGlueckExtendedColors.current

    val spacing: GlueckSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalGlueckSpacing.current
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

    CompositionLocalProvider(
        LocalGlueckExtendedColors provides extendedColors,
        LocalGlueckSpacing provides spacing,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = if (easyMode) GlueckEasyTypography else GlueckTypography,
            shapes = GlueckShapes,
            content = content,
        )
    }
}
