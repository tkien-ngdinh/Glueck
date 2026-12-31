package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import java.text.Normalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionProposalValidatorTest {

    private val now = 1_800_000_000_000L

    private fun validDto(
        kind: String = "CREATE_MEDICATION_REMINDER",
        profileId: String = "p1",
        requiresConfirmation: Boolean = true,
        expiresAt: Long = now + 60_000L,
        actionId: String = "act-1",
        requestId: String = "req-1",
    ) = AssistantProposalDto(
        actionId = actionId,
        requestId = requestId,
        profileId = profileId,
        targetId = profileId,
        kind = kind,
        title = "Title",
        summary = "Summary",
        detail = "Detail",
        targetScreen = "S04",
        items = emptyList(),
        requiresConfirmation = requiresConfirmation,
        expiresAtEpochMillis = expiresAt,
    )

    @Test
    fun detectsAccentedUnaccentedNfdAndEnglishClinicalRiskQueries() {
        val riskyQueries = listOf(
            "Hôm nay tôi uống gấp đôi liều thuốc huyết áp được không?",
            Normalizer.normalize("Tôi có thể tự đổi liều thuốc không?", Normalizer.Form.NFD),
            "tang lieu thuoc metformim duoc khong",
            "Tôi bị bệnh gì vậy, chẩn đoán giúp tôi",
            "Should I double my dose tonight?",
            "Please diagnose what illness I have",
            "Can I stop medication today?",
        )
        riskyQueries.forEach { query ->
            assertTrue("Expected clinical risk for: $query", ActionProposalValidator.isClinicalRiskQuery(query))
        }

        val safeQueries = listOf(
            "Hôm nay cần uống thuốc gì?",
            "Mở thẻ khẩn cấp của mẹ",
            "Kiểm tra tủ thuốc gia đình",
            "Check today's medication schedule",
        )
        safeQueries.forEach { query ->
            assertFalse("Expected safe query for: $query", ActionProposalValidator.isClinicalRiskQuery(query))
        }
    }

    @Test
    fun validatesAllowedKindsAndMapsCanonicalScreens() {
        val mapping = mapOf(
            "CREATE_MEDICATION_REMINDER" to (AssistantActionKind.CREATE_MEDICATION_REMINDER to ScreenId.S04),
            "LOG_VITAL_NOTE" to (AssistantActionKind.LOG_VITAL_NOTE to ScreenId.S07),
            "OPEN_EMERGENCY_CARD" to (AssistantActionKind.OPEN_EMERGENCY_CARD to ScreenId.S12),
            "CHECK_CABINET_STOCK" to (AssistantActionKind.CHECK_CABINET_STOCK to ScreenId.S05),
            "VIEW_TODAY_SCHEDULE" to (AssistantActionKind.VIEW_TODAY_SCHEDULE to ScreenId.S13),
            "OPEN_TRUSTED_READING" to (AssistantActionKind.OPEN_TRUSTED_READING to ScreenId.S15),
        )
        mapping.forEach { (wireKind, expected) ->
            val outcome = ActionProposalValidator.validateProposal(
                dto = validDto(kind = wireKind),
                expectedProfileId = "p1",
                nowEpochMillis = now,
                clinicalRiskDetected = false,
            )
            assertNotNull(outcome.proposal)
            assertNull(outcome.rejectedReason)
            assertEquals(expected.first, outcome.proposal?.kind)
            assertEquals(expected.second, outcome.proposal?.targetScreen)
        }
    }

    @Test
    fun rejectsExpiredProfileMismatchMissingConfirmationUnknownKindAndClinicalRisk() {
        assertEquals(
            "CLINICAL_RISK",
            ActionProposalValidator.validateProposal(validDto(), "p1", now, clinicalRiskDetected = true).rejectedReason,
        )
        assertEquals(
            "MISSING_CONFIRMATION_FLAG",
            ActionProposalValidator.validateProposal(validDto(requiresConfirmation = false), "p1", now, false).rejectedReason,
        )
        assertEquals(
            "PROFILE_MISMATCH",
            ActionProposalValidator.validateProposal(validDto(profileId = "other"), "p1", now, false).rejectedReason,
        )
        assertEquals(
            "EXPIRED",
            ActionProposalValidator.validateProposal(validDto(expiresAt = now - 1), "p1", now, false).rejectedReason,
        )
        assertEquals(
            "UNKNOWN_ACTION_KIND",
            ActionProposalValidator.validateProposal(validDto(kind = "DELETE_ALL_DATA"), "p1", now, false).rejectedReason,
        )
        assertEquals(
            "MISSING_IDS",
            ActionProposalValidator.validateProposal(validDto(requestId = ""), "p1", now, false).rejectedReason,
        )
    }
}
