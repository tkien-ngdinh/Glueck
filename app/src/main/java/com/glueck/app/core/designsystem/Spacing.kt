package com.glueck.app.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class GlueckSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 20.dp,
    val xxl: Dp = 24.dp,
    val screenPadding: Dp = 16.dp,
    val cardPadding: Dp = 16.dp,
    val minTouchTarget: Dp = 48.dp,
    val disabledAlpha: Float = 0.45f,
)

val StandardGlueckSpacing = GlueckSpacing()

val EasyGlueckSpacing = GlueckSpacing(
    cardPadding = 20.dp,
    minTouchTarget = 56.dp,
)

val LocalGlueckSpacing = staticCompositionLocalOf { StandardGlueckSpacing }
