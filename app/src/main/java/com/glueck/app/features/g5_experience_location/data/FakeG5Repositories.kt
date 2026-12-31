package com.glueck.app.features.g5_experience_location.data

import androidx.appcompat.app.AppCompatDelegate
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.SyncAdapter
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncResult
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.features.g5_experience_location.model.ArticleAiSummary
import com.glueck.app.features.g5_experience_location.model.AssistantActionItem
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.model.EmergencyCardUpdate
import com.glueck.app.features.g5_experience_location.model.EmergencyContact
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.model.FamilyQueueItem
import com.glueck.app.features.g5_experience_location.model.QueueCategory
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.model.TrustedReadingRepository
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.model.WidgetPreviewData
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

private const val ONE_HOUR_MILLIS = 3_600_000L
private const val TWENTY_FOUR_HOURS_MILLIS = 24L * ONE_HOUR_MILLIS
private const val SEVEN_DAYS_MILLIS = 7L * TWENTY_FOUR_HOURS_MILLIS

private fun isEnglishLocale(): Boolean {
    val appLocale = AppCompatDelegate.getApplicationLocales().get(0)
    return (appLocale ?: Locale.getDefault()).language.equals("en", ignoreCase = true)
}

private fun tr(vi: String, en: String): String = if (isEnglishLocale()) en else vi

@Singleton
class FakeEmergencyCardRepository internal constructor(
    private val accessChecker: AccessChecker,
    private val medicationProvider: MedicationSummaryProvider,
    private val healthTimelineQuery: HealthTimelineQuery,
    private val clock: () -> Long,
) : EmergencyCardRepository {

    private val overrides = mutableMapOf<String, EmergencyCardUpdate>()
    private val lockScreenShares = mutableMapOf<String, Boolean>()

    @Inject
    constructor(
        accessChecker: AccessChecker,
        medicationProvider: MedicationSummaryProvider,
        healthTimelineQuery: HealthTimelineQuery,
    ) : this(
        accessChecker = accessChecker,
        medicationProvider = medicationProvider,
        healthTimelineQuery = healthTimelineQuery,
        clock = { System.currentTimeMillis() },
    )

    override suspend fun loadEmergencyCard(
        actorId: String,
        profileId: String,
        simulateStale: Boolean,
    ): Result<EmergencyCardSnapshot> {
        val access = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.EMERGENCY_CARD,
            action = CareAction.READ,
        )
        if (access.isFailure) return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())

        val now = clock()
        val medsResult = medicationProvider.currentMedications(profileId).getOrNull()
        val timelineResult = healthTimelineQuery.healthTimeline(
            profileId = profileId,
            fromInclusiveEpochMillis = now - SEVEN_DAYS_MILLIS,
            untilExclusiveEpochMillis = now + ONE_HOUR_MILLIS,
        ).getOrNull()

        val activeMeds = medsResult?.items.orEmpty().map { med ->
            val strength = med.product.strengthText?.let { " $it" }.orEmpty()
            val dose = med.doseText?.let { " - $it" }.orEmpty()
            "${med.product.displayName}$strength$dose"
        }.ifEmpty {
            listOf(
                tr("Metformin 500mg - 1 viên sau ăn sáng", "Metformin 500mg - 1 tablet after breakfast"),
                tr("Amlodipine 5mg - 1 viên buổi tối", "Amlodipine 5mg - 1 tablet in the evening"),
            )
        }

        val latestEntry = timelineResult?.entries?.firstOrNull()
        val latestVitals = latestEntry?.let { entry ->
            val unit = entry.unit?.let { " $it" }.orEmpty()
            "${entry.label}: ${entry.recordedValue}$unit"
        } ?: tr("Huyết áp: 128/78 mmHg", "Blood pressure: 128/78 mmHg")

        val baseUpdated = listOfNotNull(
            medsResult?.updatedAtEpochMillis,
            timelineResult?.updatedAtEpochMillis,
        ).minOrNull() ?: (now - 2 * ONE_HOUR_MILLIS)

        val effectiveUpdatedAt = if (simulateStale) {
            now - 36 * ONE_HOUR_MILLIS
        } else {
            baseUpdated
        }
        val isStale = simulateStale || (now - effectiveUpdatedAt > TWENTY_FOUR_HOURS_MILLIS)
        val saved = overrides[profileId]

        return Result.success(
            EmergencyCardSnapshot(
                profileId = profileId,
                displayName = saved?.displayName ?: "Nguyễn Minh Anh",
                bloodType = saved?.bloodType ?: "O+",
                allergies = saved?.allergies ?: listOf("Penicillin", tr("Hải sản có vỏ", "Shellfish")),
                conditions = saved?.conditions ?: listOf(tr("Tăng huyết áp", "Hypertension"), tr("Đái tháo đường type 2", "Type 2 Diabetes")),
                activeMedications = activeMeds,
                latestVitalsSummary = latestVitals,
                contacts = saved?.contacts ?: listOf(
                    EmergencyContact(tr("Mẹ", "Mom"), tr("Liên hệ gia đình", "Family contact"), "0903 112 233"),
                    EmergencyContact("Nguyễn Thu Hà", tr("Người chăm sóc", "Caregiver"), "0918 445 566"),
                ),
                sourceUpdatedAtEpochMillis = effectiveUpdatedAt,
                isStaleSource = isStale,
                lockScreenShareEnabled = lockScreenShares[profileId] ?: saved?.lockScreenShareEnabled ?: false,
            ),
        )
    }

    override suspend fun saveEmergencyCard(
        actorId: String,
        update: EmergencyCardUpdate,
    ): Result<EmergencyCardSnapshot> {
        val access = accessChecker.checkAccess(
            actorId = actorId,
            profileId = update.profileId,
            scope = CareScope.EMERGENCY_CARD,
            action = CareAction.WRITE,
        )
        if (access.isFailure) return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
        overrides[update.profileId] = update
        lockScreenShares[update.profileId] = update.lockScreenShareEnabled
        return loadEmergencyCard(actorId, update.profileId, simulateStale = false)
    }

    override suspend fun setLockScreenShareEnabled(
        actorId: String,
        profileId: String,
        enabled: Boolean,
    ): Result<EmergencyCardSnapshot> {
        val access = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.EMERGENCY_CARD,
            action = CareAction.WRITE,
        )
        if (access.isFailure) return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
        lockScreenShares[profileId] = enabled
        return loadEmergencyCard(actorId, profileId, simulateStale = false)
    }
}

@Singleton
class FakeFamilyHomeRepository internal constructor(
    private val medicationProvider: MedicationSummaryProvider,
    private val healthTimelineQuery: HealthTimelineQuery,
    private val locationShareContract: LocationShareContract,
    private val clock: () -> Long,
) : FamilyHomeRepository {

    @Inject
    constructor(
        medicationProvider: MedicationSummaryProvider,
        healthTimelineQuery: HealthTimelineQuery,
        locationShareContract: LocationShareContract,
    ) : this(
        medicationProvider = medicationProvider,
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
        if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())

        val effectiveProfileId = profileId.ifBlank { "profile-self-001" }
        val now = clock()
        val upcoming = medicationProvider.openIntakes(
            profileId = effectiveProfileId,
            fromInclusiveEpochMillis = now - 4 * ONE_HOUR_MILLIS,
            untilExclusiveEpochMillis = now + 12 * ONE_HOUR_MILLIS,
        ).getOrNull()

        val timeline = healthTimelineQuery.healthTimeline(
            profileId = effectiveProfileId,
            fromInclusiveEpochMillis = now - TWENTY_FOUR_HOURS_MILLIS,
            untilExclusiveEpochMillis = now + ONE_HOUR_MILLIS,
        ).getOrNull()

        val visibleLocations = locationShareContract.getVisibleSessions(
            actorId = actorId,
            profileId = effectiveProfileId,
            nowEpochMillis = now,
        ).getOrNull().orEmpty().count { it.status == LocationShareStatus.ACTIVE }

        val queue = mutableListOf<FamilyQueueItem>()

        if (conflictCount > 0) {
            queue.add(
                FamilyQueueItem(
                    id = "queue-sync-conflict",
                    title = tr("Cần xử lý $conflictCount xung đột đồng bộ", "Resolve $conflictCount sync conflicts"),
                    subtitle = tr("Chạm để đối chiếu bản trên máy và máy chủ", "Tap to compare local and server versions"),
                    category = QueueCategory.SYNC,
                    urgent = true,
                    targetScreen = ScreenId.S13,
                ),
            )
        }

        val nextMed = upcoming?.items?.firstOrNull()
        if (nextMed != null) {
            queue.add(
                FamilyQueueItem(
                    id = "queue-med-${nextMed.occurrenceId}",
                    title = "${nextMed.product.displayName} ${nextMed.product.strengthText.orEmpty()}".trim(),
                    subtitle = nextMed.doseText ?: tr("Liều thuốc sắp tới cần xác nhận", "Upcoming dose needs confirmation"),
                    category = QueueCategory.MEDICATION,
                    urgent = true,
                    targetScreen = ScreenId.S14,
                ),
            )
        } else {
            queue.add(
                FamilyQueueItem(
                    id = "queue-med-default",
                    title = tr("Kiểm tra lịch uống thuốc buổi tối", "Check evening medication schedule"),
                    subtitle = tr("Nhắc người thân xác nhận liều 19:00", "Remind family member to confirm 19:00 dose"),
                    category = QueueCategory.MEDICATION,
                    urgent = false,
                    targetScreen = ScreenId.S14,
                ),
            )
        }

        val latestVital = timeline?.entries?.firstOrNull()
        if (latestVital != null) {
            val unit = latestVital.unit?.let { " $it" }.orEmpty()
            queue.add(
                FamilyQueueItem(
                    id = "queue-health-${latestVital.source.sourceId}",
                    title = "${latestVital.label}: ${latestVital.recordedValue}$unit",
                    subtitle = tr("Chỉ số sức khỏe ghi nhận gần nhất", "Most recent health reading"),
                    category = QueueCategory.HEALTH,
                    urgent = false,
                    targetScreen = ScreenId.S12,
                ),
            )
        }

        if (visibleLocations > 0) {
            queue.add(
                FamilyQueueItem(
                    id = "queue-location-active",
                    title = tr("Đang chia sẻ vị trí ($visibleLocations phiên)", "Sharing location ($visibleLocations active)"),
                    subtitle = tr("Có giới hạn thời gian - có thể dừng ngay", "Time-limited - stop anytime"),
                    category = QueueCategory.LOCATION,
                    urgent = false,
                    targetScreen = ScreenId.S24,
                ),
            )
        }

        val widget = WidgetPreviewData(
            profileName = "Ông Nguyễn Văn An",
            nextMedicationTitle = nextMed?.product?.displayName ?: "Metformin 500mg",
            nextMedicationTime = "19:00",
            pendingSyncCount = pendingSyncCount,
            conflictCount = conflictCount,
            activeLocationShareCount = visibleLocations,
        )

        return Result.success(
            FamilyHomeSnapshot(
                profileId = profileId,
                profileName = "Ông Nguyễn Văn An",
                queue = queue,
                widget = widget,
            ),
        )
    }
}

@Singleton
class FakeVietnameseAssistantRepository internal constructor(
    private val medicationProvider: MedicationSummaryProvider,
    private val cabinetStockQuery: CabinetStockQuery,
    private val clock: () -> Long,
) : VietnameseAssistantRepository {

    @Inject
    constructor(
        medicationProvider: MedicationSummaryProvider,
        cabinetStockQuery: CabinetStockQuery,
    ) : this(
        medicationProvider = medicationProvider,
        cabinetStockQuery = cabinetStockQuery,
        clock = { System.currentTimeMillis() },
    )

    private val seq = AtomicLong(0L)

    override suspend fun ask(
        actorId: String,
        profileId: String,
        query: String,
    ): Result<AssistantMessage> {
        if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())
        val normalized = query.trim().lowercase()
        val now = clock()
        val actionNum = seq.incrementAndGet()

        if (ActionProposalValidator.isClinicalRiskQuery(query)) {
            return Result.success(
                AssistantMessage(
                    messageId = "msg-bot-$actionNum",
                    isFromUser = false,
                    text = tr(
                        "Glueck không chẩn đoán bệnh hay hướng dẫn thay đổi liều thuốc. Vui lòng trao đổi với bác sĩ hoặc dược sĩ.",
                        "Glueck cannot diagnose or advise changing medication doses. Please consult a doctor or pharmacist.",
                    ),
                    timestampEpochMillis = now,
                    pendingAction = null,
                    actionConfirmed = null,
                    isAiGenerated = false,
                    isSimulated = true,
                    safetyFiltered = true,
                ),
            )
        }

        val pendingAction = when {
            normalized.contains("hồ sơ khám") ||
                normalized.contains("4 giờ chiều") ||
                normalized.contains("nhắc việc cho hà") -> {
                AssistantPendingAction(
                    actionId = "act-$actionNum",
                    kind = AssistantActionKind.CREATE_MEDICATION_REMINDER,
                    title = tr("3 mục · cần xác nhận", "3 items · confirm"),
                    summary = tr("Chuẩn bị hồ sơ · Nhắc lúc 16:00 · Nhắn cho Hà", "Prepare docs · Remind 16:00 · Message Ha"),
                    detail = tr("Dữ liệu chỉ được áp dụng khi bạn bấm Xác nhận.", "Changes apply only after you tap Confirm."),
                    targetScreen = ScreenId.S04,
                    items = listOf(
                        AssistantActionItem(tr("Chuẩn bị hồ sơ", "Prepare documents"), tr("Mẹ · lịch khám hôm nay", "Mom · today's visit"), tr("1 việc", "1 task")),
                        AssistantActionItem(tr("Nhắc lúc 16:00", "Remind at 16:00"), tr("Nhắc trên thiết bị này", "On this device"), "16:00"),
                        AssistantActionItem(tr("Nhắn cho Hà", "Message Ha"), tr("Kênh chăm sóc gia đình", "Family care channel"), tr("1 tin", "1 msg")),
                    ),
                )
            }
            normalized.contains("tủ thuốc") ||
                normalized.contains("kho") ||
                normalized.contains("tồn") ||
                normalized.contains("cabinet") ||
                normalized.contains("stock") -> {
                val stock = cabinetStockQuery.stock("household-01").getOrNull()
                val lowCount = stock?.items?.count { it.alert.name == "LOW" || it.alert.name == "OUT_OF_STOCK" } ?: 1
                AssistantPendingAction(
                    actionId = "act-$actionNum",
                    kind = AssistantActionKind.CHECK_CABINET_STOCK,
                    title = tr("Xác nhận kiểm tra tủ thuốc gia đình", "Confirm cabinet stock check"),
                    summary = tr("Hiện có $lowCount mục sắp hết hoặc cần bổ sung trong tủ thuốc chung.", "$lowCount item(s) are low or need restocking."),
                    detail = tr("Mở danh sách kiểm tra tồn kho thuốc và ghi nhận mục cần mua thêm?", "Open medicine stock list to review items to restock?"),
                    targetScreen = ScreenId.S05,
                )
            }
            normalized.contains("huyết áp") ||
                normalized.contains("chỉ số") ||
                normalized.contains("đo") ||
                normalized.contains("blood pressure") ||
                normalized.contains("vital") -> {
                AssistantPendingAction(
                    actionId = "act-$actionNum",
                    kind = AssistantActionKind.LOG_VITAL_NOTE,
                    title = tr("Xác nhận ghi chỉ số huyết áp", "Confirm blood pressure log"),
                    summary = tr("Chuẩn bị lưu chỉ số tham khảo: 126/78 mmHg vào nhật ký sức khỏe.", "Ready to save reading: 126/78 mmHg to health journal."),
                    detail = tr("Dữ liệu chỉ được lưu khi bạn bấm Xác nhận bên dưới.", "Saved only after you tap Confirm below."),
                    targetScreen = ScreenId.S07,
                )
            }
            normalized.contains("khẩn cấp") ||
                normalized.contains("cấp cứu") ||
                normalized.contains("ice") ||
                normalized.contains("emergency") ||
                normalized.contains("115") -> {
                AssistantPendingAction(
                    actionId = "act-$actionNum",
                    kind = AssistantActionKind.OPEN_EMERGENCY_CARD,
                    title = tr("Xác nhận mở Thẻ khẩn cấp", "Confirm opening Emergency Card"),
                    summary = tr("Mở nhanh thông tin nhóm máu, dị ứng và liên hệ khẩn cấp của hồ sơ.", "Quickly view blood type, allergies, and emergency contacts."),
                    detail = tr("Lưu ý: Thẻ khẩn cấp chỉ hỗ trợ tra cứu nhanh, không thay thế gọi 115.", "Note: Emergency Card is for quick reference and does not replace calling 115."),
                    targetScreen = ScreenId.S12,
                )
            }
            else -> {
                val meds = medicationProvider.currentMedications(profileId).getOrNull()?.items.orEmpty()
                val medName = meds.firstOrNull()?.product?.displayName ?: "Metformin 500mg"
                AssistantPendingAction(
                    actionId = "act-$actionNum",
                    kind = AssistantActionKind.CREATE_MEDICATION_REMINDER,
                    title = tr("Xác nhận đặt nhắc uống thuốc", "Confirm medication reminder"),
                    summary = tr("Đề xuất tạo nhắc lịch 19:00 cho $medName.", "Proposed 19:00 reminder for $medName."),
                    detail = tr("Trợ lý không tự ý thay đổi lịch thuốc nếu chưa có xác nhận từ bạn.", "Assistant never changes your schedule without your confirmation."),
                    targetScreen = ScreenId.S04,
                )
            }
        }

        val replyText = when {
            pendingAction.items.isNotEmpty() ->
                tr("Mình đã chuẩn bị các hành động.\nHãy kiểm tra trước khi xác nhận.", "I've prepared these actions.\nPlease review before confirming.")
            pendingAction.kind == AssistantActionKind.CHECK_CABINET_STOCK ->
                tr("Tôi đã tra cứu thông tin tủ thuốc gia đình. Vui lòng xem thẻ xác nhận bên dưới trước khi thực hiện.", "I checked the family medicine cabinet. Please review and confirm below.")
            pendingAction.kind == AssistantActionKind.LOG_VITAL_NOTE ->
                tr("Tôi đã chuẩn bị bản ghi chỉ số huyết áp cho hồ sơ. Hãy kiểm tra và xác nhận trước khi lưu.", "I prepared the blood pressure entry. Please review and confirm to save.")
            pendingAction.kind == AssistantActionKind.OPEN_EMERGENCY_CARD ->
                tr("Bạn có thể mở ngay Thẻ khẩn cấp bằng thẻ xác nhận bên dưới.", "You can open the Emergency Card using the card below.")
            else ->
                tr("Tôi đã tóm tắt thuốc đang dùng và chuẩn bị đề xuất nhắc uống lúc 19:00. Vui lòng xác nhận để áp dụng.", "I summarized your current medications and prepared a 19:00 reminder proposal. Please confirm to apply.")
        }

        return Result.success(
            AssistantMessage(
                messageId = "msg-bot-$actionNum",
                isFromUser = false,
                text = replyText,
                timestampEpochMillis = now,
                pendingAction = pendingAction.copy(
                    requestId = "req-fake-$actionNum",
                    profileId = profileId,
                    targetId = profileId,
                    expiresAtEpochMillis = now + 10L * 60L * 1000L,
                    requiresConfirmation = true,
                ),
                actionConfirmed = null,
                isAiGenerated = false,
                isSimulated = true,
            ),
        )
    }

    override suspend fun confirmAction(
        actorId: String,
        profileId: String,
        action: AssistantPendingAction,
    ): Result<String> {
        if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())
        return Result.success("Đã thực hiện: ${action.title}")
    }
}

@Singleton
class FakeTrustedReadingRepository @Inject constructor() : TrustedReadingRepository {

    private val articles = listOf(
        TrustedArticle(
            articleId = "art-01",
            title = "Chuẩn bị hồ sơ đi khám",
            summary = "Hướng dẫn sắp xếp đơn thuốc, kết quả xét nghiệm và chỉ số đo tại nhà trước buổi khám.",
            body = "Mang theo toa thuốc hiện hành, sổ đo huyết áp 7 ngày gần nhất và thẻ bảo hiểm y tế. " +
                "Kiểm tra danh sách câu hỏi cần trao đổi với bác sĩ trước khi đến phòng khám.",
            topic = ReadingTopic.ELDERLY_CARE,
            sourceOrganization = "Nguồn đính kèm",
            verifiedBy = "BS. CKII Trần Minh Quân",
            publishedDateLabel = "18/12",
            referenceCode = "BYT-THH-2026-01",
            readMinutes = 4,
            sourceUrl = "https://moh.gov.vn/",
            targetAgeGroup = "ELDERLY",
        ),
        TrustedArticle(
            articleId = "art-02",
            title = "Sắp xếp hồ sơ",
            summary = "Cách phân loại đơn thuốc, kết quả xét nghiệm và giấy ra viện theo từng thành viên gia đình.",
            body = "Đặt hồ sơ theo thứ tự thời gian mới nhất ở trên cùng và đánh dấu dị ứng thuốc ngoài bìa.",
            topic = ReadingTopic.ELDERLY_CARE,
            sourceOrganization = "Bộ Y tế Việt Nam",
            verifiedBy = "Hội đồng Chuyên môn",
            publishedDateLabel = "18/12",
            referenceCode = "BYT-HS-2026-02",
            readMinutes = 3,
            sourceUrl = "https://moh.gov.vn/",
            targetAgeGroup = "ALL",
        ),
        TrustedArticle(
            articleId = "art-03",
            title = "Theo dõi sinh hoạt",
            summary = "Đo huyết áp vào cùng khung giờ sáng và tối mỗi ngày, nghỉ ngơi ít nhất 5 phút trước khi đo.",
            body = "Đặt vòng bít ngang tim, không uống cà phê hoặc hút thuốc trước đo 30 phút. " +
                "Ghi lại chỉ số tâm thu, tâm trương và nhịp tim kèm bối cảnh đo để bác sĩ theo dõi xu hướng.",
            topic = ReadingTopic.CHRONIC_CARE,
            sourceOrganization = "Hội Tim mạch học Việt Nam",
            verifiedBy = "BS. CKII Trần Minh Quân",
            publishedDateLabel = "11/2026",
            referenceCode = "BYT-THH-2026-03",
            readMinutes = 4,
            sourceUrl = "https://vnha.org.vn/",
            targetAgeGroup = "ADULT",
        ),
        TrustedArticle(
            articleId = "art-04",
            title = "Chuẩn bị tái khám",
            summary = "Nguyên tắc 5 đúng khi nhắc người thân uống thuốc và đối chiếu đơn trước lịch tái khám.",
            body = "Đúng người, đúng thuốc, đúng liều, đúng đường dùng và đúng giờ giúp giảm sai sót khi nhiều người cùng chăm sóc.",
            topic = ReadingTopic.MEDICATION_SAFETY,
            sourceOrganization = "Cục Quản lý Dược - Bộ Y tế",
            verifiedBy = "DS. CKI Nguyễn Thu Hà",
            publishedDateLabel = "10/2026",
            referenceCode = "QLD-AT-2026-08",
            readMinutes = 3,
            sourceUrl = "https://dav.gov.vn/",
            targetAgeGroup = "ALL",
        ),
        TrustedArticle(
            articleId = "art-05",
            title = "Chăm sóc gia đình",
            summary = "Phòng ngừa té ngã trong sinh hoạt gia đình cho người lớn tuổi với ánh sáng và tay vịn an toàn.",
            body = "Sử dụng thảm chống trượt, đèn cảm biến ban đêm và giày dép có đế bám tốt giúp giảm đáng kể nguy cơ chấn thương.",
            topic = ReadingTopic.FALL_PREVENTION,
            sourceOrganization = "Tổ chức Y tế Thế giới (WHO)",
            verifiedBy = "WHO Ageing & Health Guide",
            publishedDateLabel = "09/2026",
            referenceCode = "WHO-FALL-2026-03",
            readMinutes = 5,
            sourceUrl = "https://www.who.int/health-topics/ageing",
            targetAgeGroup = "ELDERLY",
        ),
    )

    private val readArticleIds = mutableSetOf<String>()
    private val readingStates = mutableMapOf<String, com.glueck.app.features.g5_experience_location.model.ArticleReadingState>()
    private val topicPreferences = mutableMapOf<ReadingTopic, com.glueck.app.features.g5_experience_location.model.TopicPreference>()

    override suspend fun listArticles(topic: ReadingTopic, ageGroup: String?): Result<List<TrustedArticle>> {
        val normalizedAge = ageGroup?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "ALL" }
        val filtered = articles.filter { article ->
            val hasSource = article.sourceOrganization.isNotBlank()
            val matchesTopic = topic == ReadingTopic.ALL || article.topic == topic
            val matchesAge = normalizedAge == null ||
                article.targetAgeGroup.equals("ALL", ignoreCase = true) ||
                article.targetAgeGroup.equals(normalizedAge, ignoreCase = true)
            hasSource && matchesTopic && matchesAge
        }.map { it.copy(isRead = it.articleId in readArticleIds) }
        return Result.success(filtered)
    }

    override suspend fun markArticleRead(articleId: String): Result<Unit> {
        readArticleIds.add(articleId)
        return Result.success(Unit)
    }

    override suspend fun getReadingStates() = readingStates.toMap()

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean): Result<Unit> {
        val existing = readingStates[articleId]
        readingStates[articleId] = com.glueck.app.features.g5_experience_location.model.ArticleReadingState(
            articleId = articleId,
            isBookmarked = bookmarked,
            scrollItemIndex = existing?.scrollItemIndex ?: 0,
            scrollOffsetPx = existing?.scrollOffsetPx ?: 0,
        )
        return Result.success(Unit)
    }

    override suspend fun saveScrollPosition(articleId: String, itemIndex: Int, offsetPx: Int): Result<Unit> {
        val existing = readingStates[articleId]
        readingStates[articleId] = com.glueck.app.features.g5_experience_location.model.ArticleReadingState(
            articleId = articleId,
            isBookmarked = existing?.isBookmarked ?: false,
            scrollItemIndex = itemIndex.coerceAtLeast(0),
            scrollOffsetPx = offsetPx.coerceAtLeast(0),
        )
        return Result.success(Unit)
    }

    override suspend fun getTopicPreferences() = topicPreferences.toMap()

    override suspend fun setTopicPreference(
        preference: com.glueck.app.features.g5_experience_location.model.TopicPreference,
    ): Result<Unit> {
        topicPreferences[preference.topic] = preference
        return Result.success(Unit)
    }

    override suspend fun clearTopicPreference(topic: ReadingTopic): Result<Unit> {
        topicPreferences.remove(topic)
        return Result.success(Unit)
    }

    private val aiSummaryCache = mutableMapOf<String, ArticleAiSummary>()

    override suspend fun getCachedSummary(
        article: TrustedArticle,
        language: String,
    ): ArticleAiSummary? {
        val lang = if (language == "en") "en" else "vi"
        val version = computeArticleVersion(article)
        val bodyHash = computeArticleBodySha256(article.body)
        return aiSummaryCache["${article.articleId}::$version::$lang"]
            ?.takeIf { it.contentHash == bodyHash && it.articleId == article.articleId }
            ?.copy(fromCache = true)
    }

    override suspend fun summarizeArticle(
        article: TrustedArticle,
        language: String,
        forceRefresh: Boolean,
    ): Result<ArticleAiSummary> {
        val lang = if (language == "en") "en" else "vi"
        if (!forceRefresh) {
            getCachedSummary(article, lang)?.let { return Result.success(it) }
        }
        val normalizedBody = article.body.trim()
        if (normalizedBody.length < MIN_ARTICLE_SUMMARY_BODY_CHARS) {
            return Result.failure(
                InsufficientArticleContentException(
                    "Article body must be at least $MIN_ARTICLE_SUMMARY_BODY_CHARS characters",
                ),
            )
        }
        val version = computeArticleVersion(article)
        val hash = computeArticleBodySha256(normalizedBody)
        val created = ArticleAiSummary(
            articleId = article.articleId,
            version = version,
            language = lang,
            contentHash = hash,
            summaryText = article.summary.ifBlank { normalizedBody.take(180) },
            fromCache = false,
            model = "fake-preview",
            generatedAtEpochMs = System.currentTimeMillis(),
        )
        aiSummaryCache["${article.articleId}::$version::$lang"] = created
        return Result.success(created)
    }
}

/**
 * Demo [SyncAdapter] registered in FAKE mode so S13 can demonstrate [SyncConflictDialog] end-to-end.
 */
object DemoConflictSyncAdapter : SyncAdapter {
    override val entityType: String = "emergency_card"
    private val conflictedOperationIds = mutableSetOf<String>()

    override suspend fun push(operation: SyncOperation): SyncResult {
        if (operation.operationId !in conflictedOperationIds) {
            conflictedOperationIds.add(operation.operationId)
            return SyncResult.Conflict(
                base = "Nhóm máu O+, Dị ứng Penicillin",
                local = operation.payloadJson,
                server = "Nhóm máu O+, Dị ứng Penicillin, Liên hệ 0903 112 233",
                serverRevision = operation.baseRevision + 1L,
            )
        }
        return SyncResult.Accepted(
            newRevision = operation.baseRevision + 1L,
            syncedAtEpochMs = System.currentTimeMillis(),
        )
    }
}
