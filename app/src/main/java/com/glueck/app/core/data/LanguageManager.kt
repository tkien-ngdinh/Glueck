package com.glueck.app.core.data

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages persisted per-app language preference via AndroidX AppCompat per-app locales.
 */
@Singleton
class LanguageManager @Inject constructor() {
    private val _preference = MutableStateFlow(AppLanguagePreference.SYSTEM)
    val preference: StateFlow<AppLanguagePreference> = _preference.asStateFlow()

    fun syncOnLaunch() {
        val currentAppCompat = AppCompatDelegate.getApplicationLocales()
        val resolved = if (!currentAppCompat.isEmpty) {
            AppLanguagePreference.fromLanguageTag(currentAppCompat[0]?.toLanguageTag())
        } else {
            AppLanguagePreference.SYSTEM
        }
        _preference.value = resolved
    }

    fun selectLanguage(choice: AppLanguagePreference) {
        _preference.value = choice
        val desiredLocales = when (val tag = choice.languageTag) {
            null -> LocaleListCompat.getEmptyLocaleList()
            else -> LocaleListCompat.forLanguageTags(tag)
        }
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != desiredLocales.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(desiredLocales)
        }
    }
}
