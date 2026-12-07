package com.glueck.app.core.data

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages persisted EasyMode (large typography & 56dp touch targets) preference at app scope.
 */
@Singleton
class EasyModeManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _easyMode = MutableStateFlow(false)
    val easyMode: StateFlow<Boolean> = _easyMode.asStateFlow()

    fun syncOnLaunch() {
        _easyMode.value = prefs.getBoolean(KEY_EASY_MODE, false)
    }

    fun setEasyMode(enabled: Boolean) {
        _easyMode.value = enabled
        prefs.edit { putBoolean(KEY_EASY_MODE, enabled) }
    }

    private companion object {
        const val PREFS_NAME = "glueck_display_prefs"
        const val KEY_EASY_MODE = "easy_mode_enabled"
    }
}
