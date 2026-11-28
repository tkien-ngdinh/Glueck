package com.glueck.app.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

// Starter scheme using temporary placeholder colors; FE Lead (@bicdiep) defines the
// official color scheme, shapes, spacing & EasyMode tokens in Issue #34.
private val DarkColorScheme = darkColorScheme(
    primary = PlaceholderPrimaryDark,
    onPrimary = PlaceholderOnPrimaryDark,
    primaryContainer = PlaceholderPrimaryContainerDark,
    onPrimaryContainer = PlaceholderOnPrimaryContainerDark,
    secondary = PlaceholderSecondary,
    tertiary = PlaceholderTertiary,
)

private val LightColorScheme = lightColorScheme(
    primary = PlaceholderPrimaryLight,
    onPrimary = PlaceholderOnPrimaryLight,
    primaryContainer = PlaceholderPrimaryContainerLight,
    onPrimaryContainer = PlaceholderOnPrimaryContainerLight,
    secondary = PlaceholderSecondary,
    tertiary = PlaceholderTertiary,
)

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
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = if (easyMode) GlueckEasyTypography else GlueckTypography,
        content = content,
    )
}
