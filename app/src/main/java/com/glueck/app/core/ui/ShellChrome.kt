package com.glueck.app.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf

/** Set by a tab whose current content has no bottom bar on its Figma frame. */
val LocalBottomBarHidden = staticCompositionLocalOf<MutableState<Boolean>> { mutableStateOf(false) }

/** Hides the shell's bottom bar for as long as this stays in the composition. */
@Composable
fun HideBottomBar() {
    val hidden = LocalBottomBarHidden.current
    DisposableEffect(hidden) {
        hidden.value = true
        onDispose { hidden.value = false }
    }
}
