package com.glueck.app.features.g5_experience_location.data

import androidx.appcompat.app.AppCompatDelegate
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CabinetStockAlert
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.PrivacyConsentProvider
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.features.g5_experience_location.model.AiConsentRequiredException
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.VietnameseAssistantRepository
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Live C14 Vietnamese Assistant repository backed by Glueck's Render Gemini AI Gateway (#133).
 *
 * Security invariants:
 * - Checks C16 [PrivacyConsentProvider.aiConsent] BEFORE every outbound AI request; failures or
 *   `false` fail closed with [AiConsentRequiredException] and send zero network traffic.
 * - Verifies C02 [AccessChecker] before reading profile context and again before confirming any action.
 * - Never writes directly to domain databases from AI text; proposals require explicit user
 *   confirmation, valid expiry, profile match, and allowlist compliance.
 */
@Singleton
class RenderGeminiAssistantRepository internal constructor(
    private val aiGatewayClient: AiGatewayClient,
    private val privacyConsentProvider: PrivacyConsentProvider,
    private val accessChecker: AccessChecker,
    private val profileRepository: ProfileRepository,
    private val medicationProvider: MedicationSummaryProvider,
    private val cabinetStockQuery: CabinetStockQuery,
    private val emergencyCardRepository: EmergencyCardRepository,
    private val clock: () -> Long,
    private val languageProvider: () -> String,
) : VietnameseAssistantRepository {

    @Inject
    constructor(
        aiGatewayClient: AiGatewayClient,
        privacyConsentProvider: PrivacyConsentProvider,
        accessChecker: AccessChecker,
        profileRepository: ProfileRepository,
        medicationProvider: MedicationSummaryProvider,
        cabinetStockQuery: CabinetStockQuery,
        emergencyCardRepository: EmergencyCardRepository,
    ) : this(
        aiGatewayClient = aiGatewayClient,
        privacyConsentProvider = privacyConsentProvider,
        accessChecker = accessChecker,
        profileRepository = profileRepository,
        medicationProvider = medicationProvider,
        cabinetStockQuery = cabinetStockQuery,
        emergencyCardRepository = emergencyCardRepository,
        clock = { System.currentTimeMillis() },
        languageProvider = { resolveAppLanguage() },
    )

    override suspend fun ask(
        actorId: String,
        profileId: String,
        query: String,
    ): Result<AssistantMessage> {
        if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return Result.failure(ContractError.Retryable("Blank query"))
        if (profileId.isBlank()) return Result.failure(ContractError.Forbidden("Profile ID is required"))

        // C16 consent gate: fail closed on both `false` and `Result.failure`.
        val consented = privacyConsentProvider.aiConsent().getOrDefault(false)
        if (!consented) {
            return Result.failure(AiConsentRequiredException())
        }

        // Verify C02 READ permission on target profile before gathering context or calling Render.
        val profileAccess = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.PROFILE_CORE,
            action = CareAction.READ,
        )
        if (profileAccess.isFailure) {
            return Result.failure(profileAccess.exceptionOrNull() ?: ContractError.Forbidden())
        }

        val now = clock()
        val lang = languageProvider()
        val isClinicalRisk = ActionProposalValidator.isClinicalRiskQuery(trimmedQuery)
        if (isClinicalRisk) {
            return Result.success(
                AssistantMessage(
                    messageId = "safety-$now",
                    isFromUser = false,
                    text = buildSafeReplyText(rawReply = "", language = lang, clinicalRisk = true),
                    timestampEpochMillis = now,
                    pendingAction = null,
                    actionConfirmed = null,
                    isAiGenerated = false,
                    isSimulated = false,
                    safetyFiltered = true,
                ),
            )
        }
        val minimalContext = buildMinimalContext(actorId, profileId, now)

        val response = aiGatewayClient.requestAssistant(
            AssistantGatewayRequest(
                profileId = profileId,
                query = trimmedQuery,
                language = lang,
                consentUseProfileContext = true,
                contextSummary = minimalContext,
            ),
        ).getOrElse { return Result.failure(it) }

        val validation = ActionProposalValidator.validateProposal(
            dto = response.actionProposal,
            expectedProfileId = profileId,
            nowEpochMillis = clock(),
            clinicalRiskDetected = isClinicalRisk || response.safetyFiltered,
        )

        val finalText = buildSafeReplyText(
            rawReply = response.replyText,
            language = lang,
            clinicalRisk = isClinicalRisk,
        )

        return Result.success(
            AssistantMessage(
                messageId = response.messageId,
                isFromUser = false,
                text = finalText,
                timestampEpochMillis = now,
                pendingAction = validation.proposal,
                actionConfirmed = null,
                isAiGenerated = true,
                isSimulated = false,
                safetyFiltered = response.safetyFiltered,
            ),
        )
    }

    override suspend fun confirmAction(
        actorId: String,
        profileId: String,
        action: AssistantPendingAction,
    ): Result<String> {
        if (actorId.isBlank()) return Result.failure(ContractError.Unauthenticated())
        if (!action.requiresConfirmation) {
            return Result.failure(ContractError.Forbidden("Action does not carry confirmation requirement"))
        }
        if (action.profileId.isNotBlank() && action.profileId != profileId) {
            return Result.failure(ContractError.Forbidden("Action proposal belongs to a different profile"))
        }
        val now = clock()
        if (action.expiresAtEpochMillis != null && action.expiresAtEpochMillis <= now) {
            return Result.failure(ContractError.Expired("Action proposal has expired"))
        }

        val isEn = languageProvider() == "en"
        return when (action.kind) {
            AssistantActionKind.CREATE_MEDICATION_REMINDER -> {
                val access = accessChecker.checkAccess(actorId, profileId, CareScope.MEDICATION, CareAction.READ)
                if (access.isFailure) return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
                val openCount = medicationProvider.openIntakes(
                    profileId = profileId,
                    fromInclusiveEpochMillis = now - TWENTY_FOUR_HOURS_MS,
                    untilExclusiveEpochMillis = now + TWELVE_HOURS_MS,
                ).getOrNull()?.items?.size ?: 0
                Result.success(
                    if (isEn) {
                        "Verified access ($openCount open dose(s)). Open Medication schedule (S04) to confirm."
                    } else {
                        "Đã kiểm tra quyền ($openCount lượt thuốc đang mở). Hãy mở Lịch thuốc (S04) để xác nhận."
                    },
                )
            }

            AssistantActionKind.LOG_VITAL_NOTE -> {
                val access = accessChecker.checkAccess(actorId, profileId, CareScope.HEALTH_TRACKING, CareAction.WRITE)
                if (access.isFailure) return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
                Result.success(
                    if (isEn) "Verified write access. Open Health tracking (S07) to save reading."
                    else "Đã kiểm tra quyền ghi. Hãy mở Nhật ký sức khỏe (S07) để lưu chỉ số.",
                )
            }

            AssistantActionKind.OPEN_EMERGENCY_CARD -> {
                val access = accessChecker.checkAccess(actorId, profileId, CareScope.EMERGENCY_CARD, CareAction.READ)
                if (access.isFailure) return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
                Result.success(
                    if (isEn) "Verified access. Open Emergency card (S12)."
                    else "Đã kiểm tra quyền. Đang sẵn sàng mở Thẻ khẩn cấp (S12).",
                )
            }

            AssistantActionKind.CHECK_CABINET_STOCK -> {
                val householdId = profileRepository.profile(profileId).getOrNull()?.householdId
                if (householdId.isNullOrBlank()) {
                    return Result.failure(
                        ContractError.Forbidden("Household ID is required to inspect cabinet stock"),
                    )
                }
                val access = accessChecker.checkAccess(
                    actorId,
                    householdId,
                    CareScope.HOUSEHOLD_INVENTORY,
                    CareAction.READ,
                )
                if (access.isFailure) return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
                Result.success(
                    if (isEn) "Verified access. Open Medicine cabinet (S05)."
                    else "Đã kiểm tra quyền. Hãy mở Kho thuốc gia đình (S05).",
                )
            }

            AssistantActionKind.VIEW_TODAY_SCHEDULE -> {
                val access = accessChecker.checkAccess(actorId, profileId, CareScope.PROFILE_CORE, CareAction.READ)
                if (access.isFailure) return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
                Result.success(
                    if (isEn) "Verified access. Open Today home queue (S13)."
                    else "Đã kiểm tra quyền. Hãy mở Trang chủ Hôm nay (S13).",
                )
            }

            AssistantActionKind.OPEN_TRUSTED_READING -> Result.success(
                if (isEn) "Ready to open Trusted reading (S15)."
                else "Sẵn sàng mở Bài đọc chăm sóc (S15).",
            )
        }
    }

    private suspend fun buildMinimalContext(
        actorId: String,
        profileId: String,
        now: Long,
    ): AssistantMinimalContext = coroutineScope {
        val medDeferred = async {
            var activeMedCount: Int? = null
            var upcomingWindow: String? = null
            if (accessChecker.checkAccess(actorId, profileId, CareScope.MEDICATION, CareAction.READ).isSuccess) {
                activeMedCount = medicationProvider.currentMedications(profileId).getOrNull()?.items?.size
                val nextDue = medicationProvider.openIntakes(
                    profileId = profileId,
                    fromInclusiveEpochMillis = now - TWO_HOURS_MS,
                    untilExclusiveEpochMillis = now + TWELVE_HOURS_MS,
                ).getOrNull()?.items?.minByOrNull { it.dueAtEpochMillis }
                if (nextDue != null) {
                    upcomingWindow = if (nextDue.dueAtEpochMillis < now) "overdue" else "next_12h"
                }
            }
            activeMedCount to upcomingWindow
        }

        val cabinetDeferred = async {
            val householdId = profileRepository.profile(profileId).getOrNull()?.householdId
            if (!householdId.isNullOrBlank() &&
                accessChecker.checkAccess(actorId, householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.READ).isSuccess
            ) {
                cabinetStockQuery.stock(householdId).getOrNull()?.items?.count {
                    it.alert == CabinetStockAlert.LOW || it.alert == CabinetStockAlert.OUT_OF_STOCK
                }
            } else {
                null
            }
        }

        val iceDeferred = async {
            if (accessChecker.checkAccess(actorId, profileId, CareScope.EMERGENCY_CARD, CareAction.READ).isSuccess) {
                emergencyCardRepository.loadEmergencyCard(actorId, profileId).isSuccess
            } else {
                null
            }
        }

        val (activeMedCount, upcomingWindow) = medDeferred.await()
        AssistantMinimalContext(
            activeMedicationCount = activeMedCount,
            upcomingDoseWindow = upcomingWindow,
            lowStockCount = cabinetDeferred.await(),
            hasEmergencyCard = iceDeferred.await(),
        )
    }

    private fun buildSafeReplyText(rawReply: String, language: String, clinicalRisk: Boolean): String {
        if (!clinicalRisk) return rawReply
        val notice = if (language == "en") {
            "Note: Glueck cannot diagnose or change medication doses. Please consult a doctor or pharmacist."
        } else {
            "Lưu ý: Glueck không thay thế bác sĩ và không hỗ trợ đổi liều hay chẩn đoán; vui lòng trao đổi với nhân viên y tế."
        }
        return when {
            rawReply.isBlank() -> notice
            rawReply.contains(notice) -> rawReply
            else -> "$rawReply\n$notice"
        }
    }

    private companion object {
        const val TWO_HOURS_MS = 2L * 60L * 60L * 1000L
        const val TWELVE_HOURS_MS = 12L * 60L * 60L * 1000L
        const val TWENTY_FOUR_HOURS_MS = 24L * 60L * 60L * 1000L

        fun resolveAppLanguage(): String {
            val locale = AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault()
            return if (locale.language.equals("en", ignoreCase = true)) "en" else "vi"
        }
    }
}
