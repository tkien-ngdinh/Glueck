package com.glueck.app.core.data

enum class AppLanguagePreference(val languageTag: String?) {
    SYSTEM(null),
    VIETNAMESE("vi"),
    ENGLISH("en"),
    ;

    companion object {
        fun fromLanguageTag(tag: String?): AppLanguagePreference {
            if (tag.isNullOrBlank()) return SYSTEM
            return when (tag.lowercase().substringBefore('-')) {
                "vi" -> VIETNAMESE
                "en" -> ENGLISH
                else -> VIETNAMESE
            }
        }
    }
}
