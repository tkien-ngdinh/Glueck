package com.glueck.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import com.glueck.app.core.designsystem.GlueckTheme

/**
 * Full-screen subtle vertical gradient (Mint Mist -> White in Light, Deep Teal -> Dark Surface in Dark).
 */
@Composable
fun GlueckGradientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = GlueckTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        colors.backgroundGradientTop,
                        colors.backgroundGradientBottom,
                    ),
                ),
            ),
        content = content,
    )
}
