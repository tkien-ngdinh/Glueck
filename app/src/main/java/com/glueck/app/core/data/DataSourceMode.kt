package com.glueck.app.core.data

/**
 * Application-wide data source selector configured at DI startup.
 * UI Composables must never branch on FAKE / EMULATOR / FIREBASE directly.
 */
enum class DataSourceMode {
    FAKE,
    EMULATOR,
    FIREBASE,
}
