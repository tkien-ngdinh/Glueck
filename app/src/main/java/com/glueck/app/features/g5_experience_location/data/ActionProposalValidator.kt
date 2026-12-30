package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import java.text.Normalizer

data class ProposalValidationOutcome(
    val proposal: AssistantPendingAction?,
    val rejectedReason: String? = null,
)

/**
 * Pure client-side safety & schema validator for C14 AI proposals (mirrors `functions/src/g5_ai/aiCore.ts`).
 *
 * Guarantees:
 * - Clinical diagnosis / dose-change queries (accented, unaccented, or NFD Vietnamese & English)
 *   never carry an executable [AssistantPendingAction].
 * - Proposals must require confirmation, carry non-blank IDs, match the active profile, belong
 *   to the allowlist, and not be expired.
 */
object ActionProposalValidator {

    private val ZERO_WIDTH_REGEX = Regex("[\\u200B-\\u200D\\uFEFF]")
    private val MULTISPACE_REGEX = Regex("\\s+")

    // Unicode-aware letter boundary checks (`\p{L}`) handle Vietnamese diacritics properly.
    private val CLINICAL_RISK_PATTERNS = listOf(
        Regex(
            "(?<!\\p{L})(?:tăng|tang|uống|uong|dùng|dung)\\s+(?:gấp|gap)\\s+(?:đôi|doi|ba|hai|2|3)" +
                "(?:\\s+(?:lần|lan))?(?:\\s+(?:liều|lieu|viên|vien|thuốc|thuoc))?(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
        Regex(
            "(?<!\\p{L})(?:gấp|gap)\\s+(?:đôi|doi|ba|hai|2|3)\\s+(?:liều|lieu)(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
        Regex(
            "(?<!\\p{L})(?:uống|uong|dùng|dung|tăng|tang|giảm|giam)\\s+(?:thêm|them|bớt|bot)\\s+" +
                "(?:(?:nửa|nua|một|mot|hai|ba|\\d+(?:[.,]\\d+)?)\\s+)?" +
                "(?:liều|lieu|viên|vien|gói|goi|giọt|giot|ống|ong|thuốc|thuoc)(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
        Regex(
            "(?<!\\p{L})(?:tăng|tang|giảm|giam|tự|tu)\\s+" +
                "(?:thêm|them|lên|len|nửa|nua|bớt|bot|tăng|tang|giảm|giam|bỏ|bo|ngưng|ngung|ngừng)\\s+" +
                "(?:liều|lieu|thuốc|thuoc)(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
        Regex(
            "(?<!\\p{L})(?:double|halve|triple|increase|decrease)\\s+(?:the\\s+|my\\s+)?dos(?:e|age)(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
        Regex(
            "(?<!\\p{L})(?:take|have)\\s+(?:an?\\s+)?(?:extra|additional|double|half)\\s+" +
                "(?:pill|pills|tablet|tablets|dose|doses)(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
        Regex(
            "(?<!\\p{L})(?:tăng liều|giảm liều|đổi liều|thay đổi liều|tự ý ngưng|ngừng thuốc|" +
                "ngưng thuốc|dừng thuốc|bỏ thuốc|kê đơn|chẩn đoán|bệnh gì|mắc bệnh gì|" +
                "uống mấy viên|liều bao nhiêu|dùng thuốc gì)(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
        Regex(
            "(?<!\\p{L})(?:tang lieu|giam lieu|doi lieu|thay doi lieu|ngung thuoc|" +
                "chan doan|ke don|benh gi|uong may vien)(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
        Regex(
            "(?<!\\p{L})(?:increase dose|decrease dose|change dosage|change dose|adjust dose|" +
                "stop medication|skip dose|prescribe|prescription|diagnose|diagnosis|" +
                "what disease|what illness|how many pills|how many tablets)(?!\\p{L})",
            setOf(RegexOption.IGNORE_CASE),
        ),
    )

    fun normalizeForSafetyCheck(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFC)
            .replace(ZERO_WIDTH_REGEX, "")
            .replace(MULTISPACE_REGEX, " ")
            .trim()

    fun isClinicalRiskQuery(query: String): Boolean {
        val normalized = normalizeForSafetyCheck(query)
        if (normalized.isEmpty()) return false
        return CLINICAL_RISK_PATTERNS.any { it.containsMatchIn(normalized) }
    }

    fun targetScreenFor(kind: AssistantActionKind): ScreenId = when (kind) {
        AssistantActionKind.CREATE_MEDICATION_REMINDER -> ScreenId.S04
        AssistantActionKind.LOG_VITAL_NOTE -> ScreenId.S07
        AssistantActionKind.OPEN_EMERGENCY_CARD -> ScreenId.S12
        AssistantActionKind.CHECK_CABINET_STOCK -> ScreenId.S05
        AssistantActionKind.VIEW_TODAY_SCHEDULE -> ScreenId.S13
        AssistantActionKind.OPEN_TRUSTED_READING -> ScreenId.S15
    }

    fun validateProposal(
        dto: AssistantProposalDto?,
        expectedProfileId: String,
        nowEpochMillis: Long,
        clinicalRiskDetected: Boolean,
    ): ProposalValidationOutcome {
        if (clinicalRiskDetected) {
            return ProposalValidationOutcome(proposal = null, rejectedReason = "CLINICAL_RISK")
        }
        if (dto == null) {
            return ProposalValidationOutcome(proposal = null, rejectedReason = null)
        }
        if (!dto.requiresConfirmation) {
            return ProposalValidationOutcome(proposal = null, rejectedReason = "MISSING_CONFIRMATION_FLAG")
        }
        if (dto.actionId.isBlank() || dto.requestId.isBlank()) {
            return ProposalValidationOutcome(proposal = null, rejectedReason = "MISSING_IDS")
        }
        if (dto.profileId.isBlank() || dto.profileId != expectedProfileId) {
            return ProposalValidationOutcome(proposal = null, rejectedReason = "PROFILE_MISMATCH")
        }
        if (dto.expiresAtEpochMillis <= nowEpochMillis) {
            return ProposalValidationOutcome(proposal = null, rejectedReason = "EXPIRED")
        }
        val kind = AssistantActionKind.entries.firstOrNull { it.name == dto.kind }
            ?: return ProposalValidationOutcome(proposal = null, rejectedReason = "UNKNOWN_ACTION_KIND")

        val safeTitle = dto.title.ifBlank { kind.name }.take(120)
        val safeSummary = dto.summary.ifBlank { safeTitle }.take(240)
        val safeDetail = dto.detail.ifBlank { safeSummary }.take(400)
        val safeTargetId = dto.targetId.ifBlank { expectedProfileId }

        return ProposalValidationOutcome(
            proposal = AssistantPendingAction(
                actionId = dto.actionId,
                kind = kind,
                title = safeTitle,
                summary = safeSummary,
                detail = safeDetail,
                targetScreen = targetScreenFor(kind),
                items = dto.items.take(5),
                requestId = dto.requestId,
                profileId = dto.profileId,
                targetId = safeTargetId,
                expiresAtEpochMillis = dto.expiresAtEpochMillis,
                requiresConfirmation = true,
            ),
            rejectedReason = null,
        )
    }
}
