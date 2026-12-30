package com.glueck.app.features.g5_experience_location.widget

import androidx.appcompat.app.AppCompatDelegate
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.HomeProfileOption
import com.glueck.app.features.g5_experience_location.model.QueueCategory
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds minimal, privacy-safe [WidgetSnapshot] projections for C13 Jetpack Glance AppWidgets.
 *
 * Security invariants:
 * - Only profiles owned directly by the signed-in account ([CareRole.OWNER] + matching ownerAccountId)
 *   may be bound to a home-screen widget; shared profiles are excluded.
 * - By default ([WidgetConfiguration.hideSensitiveDetails] = true), medicine names and health details
 *   are masked on the home screen.
 * - Signed-out, switched-account, or revoked-ownership states immediately produce locked snapshots
 *   containing zero profile names or clinical text.
 */
@Singleton
class WidgetSnapshotBuilder internal constructor(
    private val accessChecker: AccessChecker,
    private val profileRepository: ProfileRepository,
    private val homeRepository: FamilyHomeRepository,
    private val clock: () -> Long,
    private val isEnglishProvider: () -> Boolean,
) {

    @Inject
    constructor(
        accessChecker: AccessChecker,
        profileRepository: ProfileRepository,
        homeRepository: FamilyHomeRepository,
    ) : this(
        accessChecker = accessChecker,
        profileRepository = profileRepository,
        homeRepository = homeRepository,
        clock = { System.currentTimeMillis() },
        isEnglishProvider = {
            val locale = AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault()
            locale.language.equals("en", ignoreCase = true)
        },
    )

    suspend fun listEligibleOwnedProfiles(actorId: String): Result<List<HomeProfileOption>> {
        if (actorId.isBlank()) return Result.success(emptyList())
        val grants = accessChecker.listVisibleProfiles(actorId, CareScope.PROFILE_CORE)
            .getOrElse { return Result.failure(it) }
        val ownedIds = grants
            .filter {
                it.status == GrantStatus.ACTIVE &&
                    it.ownerAccountId == actorId &&
                    it.role == CareRole.OWNER
            }
            .map { it.profileId }
            .toSet()
        if (ownedIds.isEmpty()) return Result.success(emptyList())

        val profiles = profileRepository.visibleProfiles().getOrNull().orEmpty()
        val options = ownedIds.mapNotNull { id ->
            val displayName = profiles.firstOrNull { it.profileId == id }?.displayName
                ?.takeIf { it.isNotBlank() }
                ?: id
            HomeProfileOption(profileId = id, displayName = displayName)
        }
        return Result.success(options)
    }

    suspend fun buildSnapshot(
        config: WidgetConfiguration,
        session: UserSession,
    ): WidgetSnapshot {
        val now = clock()
        if (!session.isSignedIn || session.uid.isBlank() || session.uid != config.accountId) {
            return lockedSnapshot(
                appWidgetId = config.appWidgetId,
                layoutStyle = config.layoutStyle,
                state = WidgetSnapshotState.LOCKED_SIGNED_OUT,
                nowEpochMillis = now,
            )
        }

        val ownedGrants = accessChecker.listVisibleProfiles(session.uid, CareScope.PROFILE_CORE)
            .getOrNull()
            .orEmpty()
        val stillOwned = ownedGrants.any {
            it.profileId == config.profileId &&
                it.status == GrantStatus.ACTIVE &&
                it.ownerAccountId == session.uid &&
                it.role == CareRole.OWNER
        }
        if (!stillOwned) {
            return lockedSnapshot(
                appWidgetId = config.appWidgetId,
                layoutStyle = config.layoutStyle,
                state = WidgetSnapshotState.LOCKED_NO_ACCESS,
                nowEpochMillis = now,
            )
        }

        val homeResult = homeRepository.loadHomeSnapshot(
            actorId = session.uid,
            profileId = config.profileId,
            pendingSyncCount = 0,
            conflictCount = 0,
        )
        val homeSnapshot = homeResult.getOrNull() ?: return WidgetSnapshot(
            appWidgetId = config.appWidgetId,
            state = WidgetSnapshotState.STALE,
            accountId = session.uid,
            profileId = config.profileId,
            profileLabel = tr("Hồ sơ của bạn", "Your profile"),
            primaryHeadline = tr("Chưa thể cập nhật lịch", "Unable to refresh schedule"),
            nextTimeLabel = null,
            secondaryLine = tr("Chạm để mở trong ứng dụng", "Tap to open in app"),
            targetScreen = ScreenId.S13,
            layoutStyle = config.layoutStyle,
            showEmergencyContactButton = config.showEmergencyContactButton,
            lastUpdatedEpochMillis = now,
            isStale = true,
        )

        val profileLabel = if (config.hideSensitiveDetails) {
            tr("Hồ sơ của bạn", "Your profile")
        } else {
            homeSnapshot.profileName.ifBlank { config.profileDisplayName }
        }

        val nextItem = homeSnapshot.queue.firstOrNull { it.category != QueueCategory.SYNC }
        if (nextItem == null) {
            return WidgetSnapshot(
                appWidgetId = config.appWidgetId,
                state = WidgetSnapshotState.EMPTY,
                accountId = session.uid,
                profileId = config.profileId,
                profileLabel = profileLabel,
                primaryHeadline = tr("Không có việc sắp tới", "No upcoming tasks"),
                nextTimeLabel = null,
                secondaryLine = tr("Chạm để mở trang chủ", "Tap to open home"),
                targetScreen = ScreenId.S13,
                layoutStyle = config.layoutStyle,
                showEmergencyContactButton = config.showEmergencyContactButton,
                lastUpdatedEpochMillis = now,
                isStale = false,
            )
        }

        val headline = if (config.hideSensitiveDetails) {
            when (nextItem.category) {
                QueueCategory.MEDICATION -> tr("Liều thuốc kế tiếp", "Next medication dose")
                QueueCategory.LOCATION -> tr("Phiên chia sẻ vị trí", "Active location share")
                QueueCategory.HEALTH -> tr("Lịch chăm sóc sắp tới", "Upcoming care task")
                QueueCategory.SYNC -> tr("Kiểm tra đồng bộ", "Check sync status")
            }
        } else {
            nextItem.title.ifBlank {
                homeSnapshot.widget.nextMedicationTitle ?: tr("Việc chăm sóc sắp tới", "Upcoming care task")
            }
        }

        val timeLabel = nextItem.timeLabel?.takeIf { it.isNotBlank() }
            ?: homeSnapshot.widget.nextMedicationTime?.takeIf { it.isNotBlank() }

        val secondary = if (config.hideSensitiveDetails) {
            tr("Đã ẩn chi tiết - Chạm để mở ứng dụng", "Details hidden - Tap to open app")
        } else {
            nextItem.subtitle.ifBlank { tr("Chạm để mở chi tiết", "Tap for details") }
        }

        val targetScreen = when (nextItem.category) {
            QueueCategory.MEDICATION -> ScreenId.S04
            QueueCategory.LOCATION -> ScreenId.S24
            QueueCategory.HEALTH -> nextItem.targetScreen
            QueueCategory.SYNC -> ScreenId.S13
        }

        return WidgetSnapshot(
            appWidgetId = config.appWidgetId,
            state = WidgetSnapshotState.READY,
            accountId = session.uid,
            profileId = config.profileId,
            profileLabel = profileLabel,
            primaryHeadline = headline,
            nextTimeLabel = timeLabel,
            secondaryLine = secondary,
            targetScreen = targetScreen,
            layoutStyle = config.layoutStyle,
            showEmergencyContactButton = config.showEmergencyContactButton,
            lastUpdatedEpochMillis = now,
            isStale = false,
        )
    }

    fun lockedSnapshot(
        appWidgetId: Int,
        layoutStyle: WidgetLayoutStyle,
        state: WidgetSnapshotState = WidgetSnapshotState.LOCKED_SIGNED_OUT,
        nowEpochMillis: Long = clock(),
    ): WidgetSnapshot {
        val headline = if (state == WidgetSnapshotState.LOCKED_NO_ACCESS) {
            tr("Đã mất quyền xem hồ sơ", "Profile access revoked")
        } else {
            tr("Tiện ích đã khóa", "Widget locked")
        }
        val secondary = if (state == WidgetSnapshotState.LOCKED_NO_ACCESS) {
            tr("Mở ứng dụng để cấu hình lại", "Open app to reconfigure")
        } else {
            tr("Đăng nhập để xem lịch chăm sóc", "Sign in to view your schedule")
        }
        return WidgetSnapshot(
            appWidgetId = appWidgetId,
            state = state,
            accountId = null,
            profileId = null,
            profileLabel = "",
            primaryHeadline = headline,
            nextTimeLabel = null,
            secondaryLine = secondary,
            targetScreen = ScreenId.S13,
            layoutStyle = layoutStyle,
            showEmergencyContactButton = false,
            lastUpdatedEpochMillis = nowEpochMillis,
            isStale = false,
        )
    }

    fun markStaleIfExpired(
        snapshot: WidgetSnapshot,
        nowEpochMillis: Long = clock(),
        staleAfterMs: Long = DEFAULT_STALE_AFTER_MS,
    ): WidgetSnapshot {
        if (snapshot.state == WidgetSnapshotState.LOCKED_SIGNED_OUT ||
            snapshot.state == WidgetSnapshotState.LOCKED_NO_ACCESS ||
            snapshot.state == WidgetSnapshotState.NEEDS_CONFIG
        ) {
            return snapshot
        }
        val expired = (nowEpochMillis - snapshot.lastUpdatedEpochMillis) >= staleAfterMs
        return if (expired && !snapshot.isStale) {
            snapshot.copy(state = WidgetSnapshotState.STALE, isStale = true)
        } else {
            snapshot
        }
    }

    private fun tr(vi: String, en: String): String = if (isEnglishProvider()) en else vi

    companion object {
        const val DEFAULT_STALE_AFTER_MS = 30L * 60L * 1000L
    }
}
