package com.glueck.app.features.g5_experience_location.widget

import com.glueck.app.core.navigation.ScreenId

enum class WidgetLayoutStyle {
    COMPACT,
    WIDE,
}

enum class WidgetSnapshotState {
    READY,
    EMPTY,
    STALE,
    LOCKED_SIGNED_OUT,
    LOCKED_NO_ACCESS,
    NEEDS_CONFIG,
}

/**
 * Per-instance Glance AppWidget configuration keyed by Android [appWidgetId].
 * Only profiles owned by [accountId] are permitted; [hideSensitiveDetails] defaults to true.
 */
data class WidgetConfiguration(
    val appWidgetId: Int,
    val accountId: String,
    val profileId: String,
    val profileDisplayName: String,
    val layoutStyle: WidgetLayoutStyle = WidgetLayoutStyle.WIDE,
    val hideSensitiveDetails: Boolean = true,
    val showEmergencyContactButton: Boolean = true,
    val updatedAtEpochMillis: Long = 0L,
)

/**
 * Minimal read-only projection rendered by the Glance AppWidget.
 * Never serves as the source of truth for medication confirmations.
 */
data class WidgetSnapshot(
    val appWidgetId: Int,
    val state: WidgetSnapshotState,
    val accountId: String?,
    val profileId: String?,
    val profileLabel: String,
    val primaryHeadline: String,
    val nextTimeLabel: String?,
    val secondaryLine: String?,
    val targetScreen: ScreenId,
    val layoutStyle: WidgetLayoutStyle,
    val showEmergencyContactButton: Boolean,
    val lastUpdatedEpochMillis: Long,
    val isStale: Boolean,
)
