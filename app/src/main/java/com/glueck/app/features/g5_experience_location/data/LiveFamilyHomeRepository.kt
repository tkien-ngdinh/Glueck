package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.VisitSummaryProvider
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.model.FamilyQueueItem
import com.glueck.app.features.g5_experience_location.model.HomeProfileOption
import com.glueck.app.features.g5_experience_location.model.QueueCategory
import com.glueck.app.features.g5_experience_location.model.WidgetPreviewData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live implementation of [FamilyHomeRepository] for S13 (C13) in EMULATOR / FIREBASE modes.
 *
 * Strictly adheres to G5 package isolation: reads cross-profile data exclusively through
 * `core/contracts` interfaces and checks C02 [AccessChecker] per scope before reading.
 * Uses deterministic, explainable priority rules (no AI for triage/priority ranking).
 */
@Singleton
class LiveFamilyHomeRepository internal constructor(
    private val profileRepository: ProfileRepository,
    private val accessChecker: AccessChecker,
    private val medicationProvider: MedicationSummaryProvider,
    private val visitSummaryProvider: VisitSummaryProvider,
    private val timelineAdapter: TimelineAdapter,
    private val healthTimelineQuery: HealthTimelineQuery,
    private val locationShareContract: LocationShareContract,
    private val clock: () -> Long,
) : FamilyHomeRepository {

    @Inject
    constructor(
        profileRepository: ProfileRepository,
        accessChecker: AccessChecker,
        medicationProvider: MedicationSummaryProvider,
        visitSummaryProvider: VisitSummaryProvider,
        timelineAdapter: TimelineAdapter,
        healthTimelineQuery: HealthTimelineQuery,
        locationShareContract: LocationShareContract,
    ) : this(
        profileRepository = profileRepository,
        accessChecker = accessChecker,
        medicationProvider = medicationProvider,
        visitSummaryProvider = visitSummaryProvider,
        timelineAdapter = timelineAdapter,
        healthTimelineQuery = healthTimelineQuery,
        locationShareContract = locationShareContract,
        clock = { System.currentTimeMillis() },
    )

    override suspend fun loadHomeSnapshot(
        actorId: String,
        profileId: String,
        pendingSyncCount: Int,
        conflictCount: Int,
    ): Result<FamilyHomeSnapshot> {
        if (actorId.isBlank()) {
            return Result.failure(ContractError.Unauthenticated())
        }

        val now = clock()
        val visibleProfiles = profileRepository.visibleProfiles()
            .getOrNull()
            .orEmpty()
            .map { HomeProfileOption(profileId = it.profileId, displayName = it.displayName) }

        val resolvedProfile = visibleProfiles.firstOrNull { it.profileId == profileId }
            ?: profileRepository.profile(profileId).getOrNull()?.let {
                HomeProfileOption(profileId = it.profileId, displayName = it.displayName)
            }
            ?: visibleProfiles.firstOrNull()

        val activeProfileId = resolvedProfile?.profileId ?: profileId
        val activeProfileName = resolvedProfile?.displayName.orEmpty()

        val rawItems = mutableListOf<FamilyQueueItem>()

        // 1. T03 Sync conflicts (highest operational priority)
        if (conflictCount > 0) {
            rawItems.add(
                FamilyQueueItem(
                    id = "queue-sync-conflict",
                    title = tr("Cần xử lý $conflictCount xung đột đồng bộ", "Resolve $conflictCount sync conflicts"),
                    subtitle = tr("Chạm để đối chiếu bản trên máy và máy chủ", "Tap to compare local and server versions"),
                    category = QueueCategory.SYNC,
                    urgent = true,
                    targetScreen = ScreenId.S13,
                    priorityReason = tr("Ưu tiên 1 · Xung đột đồng bộ T03", "Priority 1 · T03 sync conflict"),
                    priorityOrder = 10,
                    timeLabel = "T03",
                ),
            )
        }

        // 2. C04 Medications (overdue first, then upcoming within 12h)
        var nextMedTitle: String? = null
        var nextMedTime: String? = null
        val canReadMeds = hasReadAccess(actorId, activeProfileId, CareScope.MEDICATION)
        if (canReadMeds) {
            val openIntakes = medicationProvider.openIntakes(
                profileId = activeProfileId,
                fromInclusiveEpochMillis = now - TWENTY_FOUR_HOURS_MILLIS,
                untilExclusiveEpochMillis = now + TWELVE_HOURS_MILLIS,
            ).getOrNull()?.items.orEmpty()

            val sortedMeds = openIntakes.sortedBy { it.dueAtEpochMillis }
            sortedMeds.take(MAX_MED_ITEMS).forEach { occ ->
                val isOverdue = occ.dueAtEpochMillis < now
                val isDueSoon = !isOverdue && (occ.dueAtEpochMillis - now) <= ONE_HOUR_MILLIS
                val timeLabel = formatTime(occ.dueAtEpochMillis)
                if (nextMedTitle == null) {
                    nextMedTitle = "${occ.product.displayName} ${occ.product.strengthText.orEmpty()}".trim()
                    nextMedTime = timeLabel
                }
                val title = "${occ.product.displayName} ${occ.product.strengthText.orEmpty()}".trim()
                val subtitle = buildString {
                    append(if (isOverdue) tr("Quá giờ lúc $timeLabel", "Overdue since $timeLabel") else tr("Đến giờ lúc $timeLabel", "Due at $timeLabel"))
                    occ.doseText?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                }
                val reason = when {
                    isOverdue -> tr("Ưu tiên 2 · Liều thuốc quá giờ", "Priority 2 · Overdue medication")
                    isDueSoon -> tr("Ưu tiên 3 · Liều thuốc sắp đến (< 1 giờ)", "Priority 3 · Due within 1 hour")
                    else -> tr("Ưu tiên 4 · Liều thuốc trong 12 giờ tới", "Priority 4 · Upcoming within 12 hours")
                }
                rawItems.add(
                    FamilyQueueItem(
                        id = "queue-med-${occ.occurrenceId}",
                        title = title,
                        subtitle = subtitle,
                        category = QueueCategory.MEDICATION,
                        urgent = isOverdue || isDueSoon,
                        targetScreen = ScreenId.S04,
                        priorityReason = reason,
                        priorityOrder = when {
                            isOverdue -> 20
                            isDueSoon -> 30
                            else -> 40
                        },
                        timeLabel = timeLabel,
                    ),
                )
            }
        }

        // 3. C24 Active location sharing sessions
        val canReadLocation = hasReadAccess(actorId, activeProfileId, CareScope.LOCATION_SHARING)
        val activeLocations = if (canReadLocation) {
            locationShareContract.getVisibleSessions(
                actorId = actorId,
                profileId = activeProfileId,
                nowEpochMillis = now,
            ).getOrNull().orEmpty().filter { it.status == LocationShareStatus.ACTIVE }
        } else {
            emptyList()
        }
        if (activeLocations.isNotEmpty()) {
            val hasSos = activeLocations.any { it.isEmergencySos }
            rawItems.add(
                FamilyQueueItem(
                    id = "queue-location-active-$activeProfileId",
                    title = if (hasSos) {
                        tr("Đang phát SOS vị trí (${activeLocations.size} phiên)", "SOS location active (${activeLocations.size})")
                    } else {
                        tr("Đang chia sẻ vị trí (${activeLocations.size} phiên)", "Sharing location (${activeLocations.size} active)")
                    },
                    subtitle = tr("Có giới hạn thời gian — có thể dừng ngay", "Time-limited — stop anytime"),
                    category = QueueCategory.LOCATION,
                    urgent = hasSos,
                    targetScreen = ScreenId.S24,
                    priorityReason = if (hasSos) {
                        tr("Ưu tiên 1 · Tín hiệu vị trí SOS", "Priority 1 · Emergency SOS location")
                    } else {
                        tr("Ưu tiên 4 · Phiên vị trí đang mở", "Priority 4 · Active location share")
                    },
                    priorityOrder = if (hasSos) 15 else 45,
                    timeLabel = if (hasSos) "SOS" else "LIVE",
                ),
            )
        }

        // 4. C06 Upcoming visits via TimelineAdapter + VisitSummaryProvider
        val canReadVisits = hasReadAccess(actorId, activeProfileId, CareScope.VISITS_REPORTS)
        if (canReadVisits) {
            val visitItems = timelineAdapter.timeline(
                TimelineQuery(
                    targetId = activeProfileId,
                    fromInclusiveEpochMillis = now - TWO_HOURS_MILLIS,
                    untilExclusiveEpochMillis = now + SEVEN_DAYS_MILLIS,
                    sourceTypes = setOf(SourceType.VISIT),
                    limit = 5,
                ),
            ).getOrNull()?.items.orEmpty()

            visitItems.take(MAX_VISIT_ITEMS).forEach { item ->
                val summary = visitSummaryProvider.visitSummary(
                    profileId = activeProfileId,
                    visitId = item.event.source.sourceId,
                ).getOrNull()
                if (summary != null) {
                    val within24h = (summary.scheduledAtEpochMillis - now) <= TWENTY_FOUR_HOURS_MILLIS
                    rawItems.add(
                        FamilyQueueItem(
                            id = "queue-visit-${summary.visitId}",
                            title = summary.title,
                            subtitle = tr(
                                "Lịch khám lúc ${formatDateTime(summary.scheduledAtEpochMillis)}",
                                "Visit at ${formatDateTime(summary.scheduledAtEpochMillis)}",
                            ),
                            category = QueueCategory.HEALTH,
                            urgent = within24h,
                            targetScreen = ScreenId.S06,
                            priorityReason = if (within24h) {
                                tr("Ưu tiên 3 · Lịch khám trong 24 giờ tới", "Priority 3 · Visit within 24 hours")
                            } else {
                                tr("Ưu tiên 5 · Lịch khám 7 ngày tới", "Priority 5 · Visit within 7 days")
                            },
                            priorityOrder = if (within24h) 35 else 55,
                            timeLabel = formatTime(summary.scheduledAtEpochMillis),
                        ),
                    )
                }
            }
        }

        // 5. C07 Latest vital reading
        val canReadTracking = hasReadAccess(actorId, activeProfileId, CareScope.HEALTH_TRACKING)
        if (canReadTracking) {
            val latestVital = healthTimelineQuery.healthTimeline(
                profileId = activeProfileId,
                fromInclusiveEpochMillis = now - TWENTY_FOUR_HOURS_MILLIS,
                untilExclusiveEpochMillis = now + ONE_HOUR_MILLIS,
            ).getOrNull()?.entries?.firstOrNull()
            if (latestVital != null) {
                val unit = latestVital.unit?.let { " $it" }.orEmpty()
                rawItems.add(
                    FamilyQueueItem(
                        id = "queue-health-${latestVital.source.sourceId}",
                        title = "${latestVital.label}: ${latestVital.recordedValue}$unit",
                        subtitle = tr("Chỉ số sức khỏe ghi nhận gần nhất", "Most recent health reading"),
                        category = QueueCategory.HEALTH,
                        urgent = false,
                        targetScreen = ScreenId.S07,
                        priorityReason = tr("Ưu tiên 6 · Nhật ký sức khỏe gần nhất", "Priority 6 · Latest health reading"),
                        priorityOrder = 60,
                        timeLabel = formatTime(latestVital.occurredAtEpochMillis),
                    ),
                )
            }
        }

        // 6. T03 Pending outbox indicator (if no conflict card already surfaced)
        if (pendingSyncCount > 0 && conflictCount == 0) {
            rawItems.add(
                FamilyQueueItem(
                    id = "queue-sync-pending",
                    title = tr("Đang chờ đồng bộ $pendingSyncCount thay đổi", "$pendingSyncCount changes pending sync"),
                    subtitle = tr("Sẽ tự đẩy lên khi có kết nối ổn định", "Will sync automatically when online"),
                    category = QueueCategory.SYNC,
                    urgent = false,
                    targetScreen = ScreenId.S13,
                    priorityReason = tr("Ưu tiên 7 · Hàng đợi ngoại tuyến T03", "Priority 7 · T03 offline queue"),
                    priorityOrder = 70,
                    timeLabel = "T03",
                ),
            )
        }

        // Deduplicate by id and sort deterministically by priorityOrder then id
        val deduplicatedSorted = rawItems
            .distinctBy { it.id }
            .sortedWith(compareBy<FamilyQueueItem> { it.priorityOrder }.thenBy { it.id })

        val widget = WidgetPreviewData(
            profileName = activeProfileName,
            nextMedicationTitle = nextMedTitle,
            nextMedicationTime = nextMedTime,
            pendingSyncCount = pendingSyncCount,
            conflictCount = conflictCount,
            activeLocationShareCount = activeLocations.size,
        )

        return Result.success(
            FamilyHomeSnapshot(
                profileId = activeProfileId,
                profileName = activeProfileName,
                queue = deduplicatedSorted,
                widget = widget,
                availableProfiles = visibleProfiles,
            ),
        )
    }

    private suspend fun hasReadAccess(actorId: String, profileId: String, scope: CareScope): Boolean {
        if (profileId.isBlank()) return false
        return accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = scope,
            action = CareAction.READ,
        ).isSuccess
    }

    private fun formatTime(epochMs: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))

    private fun formatDateTime(epochMs: Long): String =
        SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(epochMs))

    private fun tr(vi: String, en: String): String =
        if (Locale.getDefault().language == "en") en else vi

    private companion object {
        const val ONE_HOUR_MILLIS = 60L * 60L * 1000L
        const val TWO_HOURS_MILLIS = 2L * ONE_HOUR_MILLIS
        const val TWELVE_HOURS_MILLIS = 12L * ONE_HOUR_MILLIS
        const val TWENTY_FOUR_HOURS_MILLIS = 24L * ONE_HOUR_MILLIS
        const val SEVEN_DAYS_MILLIS = 7L * TWENTY_FOUR_HOURS_MILLIS
        const val MAX_MED_ITEMS = 3
        const val MAX_VISIT_ITEMS = 2
    }
}
