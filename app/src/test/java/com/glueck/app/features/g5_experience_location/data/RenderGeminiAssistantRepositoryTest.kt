package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.CabinetStockSnapshot
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.PrivacyConsentProvider
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.features.g5_experience_location.model.AiConsentRequiredException
import com.glueck.app.features.g5_experience_location.model.AssistantActionKind
import com.glueck.app.features.g5_experience_location.model.AssistantPendingAction
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.model.EmergencyCardUpdate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderGeminiAssistantRepositoryTest {

    private var now = 1_800_000_000_000L
    private var gatewayCalls = 0
    private var consentResult: Result<Boolean> = Result.success(true)
    private var deniedScopes: Set<CareScope> = emptySet()
    private var currentHouseholdId: String = "hh-1"
    private var nextGatewayResponse: Result<AssistantGatewayResponse> = Result.success(
        AssistantGatewayResponse(
            messageId = "msg-ai-1",
            profileId = "p1",
            replyText = "Bạn có thể mở lịch thuốc S04.",
            actionProposal = AssistantProposalDto(
                actionId = "act-1",
                requestId = "req-1",
                profileId = "p1",
                targetId = "p1",
                kind = "CREATE_MEDICATION_REMINDER",
                title = "Mở lịch thuốc",
                summary = "Rà soát lượt thuốc tối nay",
                detail = "Xác nhận tại S04",
                targetScreen = "S04",
                items = emptyList(),
                requiresConfirmation = true,
                expiresAtEpochMillis = now + 600_000L,
            ),
            safetyFiltered = false,
            model = "gemini-2.5-flash",
            generatedAtUtc = "2026-12-30T10:00:00Z",
        ),
    )

    private val accessChecker = object : AccessChecker {
        override suspend fun checkAccess(
            actorId: String,
            profileId: String,
            scope: CareScope,
            action: CareAction,
            engagementId: String?,
            serverNowEpochMillis: Long?,
        ): Result<AccessDecision> = if (scope in deniedScopes) {
            Result.failure(ContractError.Forbidden("Denied $scope"))
        } else {
            Result.success(AccessDecision("g1", actorId, profileId, CareRole.OWNER, scope, action, now, 1L))
        }

        override suspend fun listVisibleProfiles(
            actorId: String,
            requiredScope: CareScope?,
            serverNowEpochMillis: Long?,
        ): Result<List<ProfileGrant>> = Result.success(emptyList())

        override suspend fun canCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden())

        override suspend fun canReceiveCall(
            callerAccountId: String,
            calleeAccountId: String,
            context: CallContextRef?,
            serverNowEpochMillis: Long?,
        ): Result<CallDecision> = Result.failure(ContractError.Forbidden())

        override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = emptyFlow()
    }

    private val profileRepo = object : ProfileRepository {
        override suspend fun visibleProfiles(): Result<List<Profile>> = Result.success(emptyList())
        override suspend fun profile(profileId: String): Result<Profile> =
            Result.success(Profile(profileId, currentHouseholdId, "Minh Anh", 1960, 1L, "u1", now))
        override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate) =
            Result.failure<Profile>(ContractError.Forbidden())
        override suspend fun healthHistory(profileId: String) = Result.success(emptyList<HealthHistoryEntry>())
        override suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?) =
            Result.failure<HealthHistoryEntry>(ContractError.Forbidden())
        override suspend fun healthHistoryRevisions(profileId: String, entryId: String) =
            Result.success(emptyList<HealthHistoryEntry>())
    }

    private val medicationProvider = object : MedicationSummaryProvider {
        override suspend fun currentMedications(profileId: String) =
            Result.success(MedicationSnapshot(profileId, emptyList<ActiveMedication>(), 1L, now))
        override suspend fun upcomingIntakes(profileId: String, untilExclusiveEpochMillis: Long) =
            Result.success(MedicationSnapshot(profileId, emptyList<MedicationOccurrence>(), 1L, now))
        override suspend fun openIntakes(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long) =
            Result.success(MedicationSnapshot(profileId, emptyList<MedicationOccurrence>(), 1L, now))
    }

    private val cabinetStockQuery = object : CabinetStockQuery {
        override suspend fun stock(householdId: String): Result<CabinetStockSnapshot> =
            Result.success(CabinetStockSnapshot(householdId, now, emptyList()))
    }

    private val emergencyRepo = object : EmergencyCardRepository {
        override suspend fun loadEmergencyCard(actorId: String, profileId: String, simulateStale: Boolean) =
            Result.success(
                EmergencyCardSnapshot(profileId, "Minh Anh", "O+", emptyList(), emptyList(), emptyList(), null, emptyList(), now, false),
            )
        override suspend fun saveEmergencyCard(actorId: String, update: EmergencyCardUpdate) =
            Result.failure<EmergencyCardSnapshot>(ContractError.Forbidden())
        override suspend fun setLockScreenShareEnabled(actorId: String, profileId: String, enabled: Boolean) =
            Result.failure<EmergencyCardSnapshot>(ContractError.Forbidden())
    }

    private val aiClient = object : AiGatewayClient {
        override suspend fun requestAssistant(request: AssistantGatewayRequest): Result<AssistantGatewayResponse> {
            gatewayCalls++
            return nextGatewayResponse
        }
        override suspend fun summarizeArticle(request: SummarizeArticleRequest): Result<SummarizeArticleResponse> =
            Result.failure(ContractError.NotFound())
    }

    private fun repo() = RenderGeminiAssistantRepository(
        aiGatewayClient = aiClient,
        privacyConsentProvider = object : PrivacyConsentProvider {
            override suspend fun aiConsent(): Result<Boolean> = consentResult
        },
        accessChecker = accessChecker,
        profileRepository = profileRepo,
        medicationProvider = medicationProvider,
        cabinetStockQuery = cabinetStockQuery,
        emergencyCardRepository = emergencyRepo,
        clock = { now },
        languageProvider = { "vi" },
    )

    @Test
    fun blocksWithAiConsentRequiredAndZeroNetworkCallsWhenDisabledOrFailing() = runTest {
        consentResult = Result.success(false)
        assertTrue(repo().ask("u1", "p1", "Hôm nay uống thuốc gì?").exceptionOrNull() is AiConsentRequiredException)
        assertEquals(0, gatewayCalls)

        consentResult = Result.failure(IllegalStateException("storage error"))
        assertTrue(repo().ask("u1", "p1", "Hôm nay uống thuốc gì?").exceptionOrNull() is AiConsentRequiredException)
        assertEquals(0, gatewayCalls)
    }

    @Test
    fun askReturnsAiGeneratedMessageWithValidatedProposalAndBlocksClinicalRisk() = runTest {
        val okMsg = repo().ask("u1", "p1", "Hôm nay uống thuốc gì?").getOrThrow()
        assertEquals(1, gatewayCalls)
        assertTrue(okMsg.isAiGenerated)
        assertFalse(okMsg.isSimulated)
        assertNotNull(okMsg.pendingAction)

        val riskyMsg = repo().ask("u1", "p1", "Hôm nay uống gấp đôi liều được không?").getOrThrow()
        assertEquals(1, gatewayCalls)
        assertFalse(riskyMsg.isAiGenerated)
        assertNull(riskyMsg.pendingAction)
        assertTrue(riskyMsg.safetyFiltered)
        assertFalse(riskyMsg.text.startsWith("\n"))
    }

    @Test
    fun backendSafetyFilteredStripsProposalAndBlankHouseholdForbidsCabinetAction() = runTest {
        val validResponse = nextGatewayResponse.getOrThrow()
        nextGatewayResponse = Result.success(validResponse.copy(safetyFiltered = true))

        val filteredMsg = repo().ask("u1", "p1", "Hôm nay có việc gì cần xem?").getOrThrow()
        assertTrue(filteredMsg.safetyFiltered)
        assertNull(filteredMsg.pendingAction)

        currentHouseholdId = "   "
        val cabinetAction = AssistantPendingAction(
            actionId = "act-cab-1",
            kind = AssistantActionKind.CHECK_CABINET_STOCK,
            title = "Mở tủ thuốc",
            summary = "Kiểm tra tồn kho",
            detail = "Chi tiết",
            requestId = "req-cab-1",
            profileId = "p1",
            expiresAtEpochMillis = now + 60_000L,
            requiresConfirmation = true,
        )
        assertTrue(repo().confirmAction("u1", "p1", cabinetAction).exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun dropsExpiredProposalWithoutMarkingSafetyFiltered() = runTest {
        val validResponse = nextGatewayResponse.getOrThrow()
        nextGatewayResponse = Result.success(
            validResponse.copy(
                actionProposal = validResponse.actionProposal?.copy(expiresAtEpochMillis = now - 5_000L),
            ),
        )
        val msg = repo().ask("u1", "p1", "Kiểm tra nhắc thuốc tối nay giúp tôi").getOrThrow()
        assertNull(msg.pendingAction)
        assertFalse(msg.safetyFiltered)
        assertEquals(1, gatewayCalls)
    }

    @Test
    fun confirmActionEnforcesProfileMatchExpiryAndC02Scope() = runTest {
        val valid = AssistantPendingAction(
            actionId = "act-1",
            kind = AssistantActionKind.CREATE_MEDICATION_REMINDER,
            title = "Mở lịch thuốc",
            summary = "Rà soát",
            detail = "Chi tiết",
            requestId = "req-1",
            profileId = "p1",
            expiresAtEpochMillis = now + 60_000L,
            requiresConfirmation = true,
        )

        assertTrue(repo().confirmAction("u1", "other", valid).exceptionOrNull() is ContractError.Forbidden)
        assertTrue(repo().confirmAction("u1", "p1", valid.copy(expiresAtEpochMillis = now - 10)).exceptionOrNull() is ContractError.Expired)

        deniedScopes = setOf(CareScope.MEDICATION)
        assertTrue(repo().confirmAction("u1", "p1", valid).exceptionOrNull() is ContractError.Forbidden)

        deniedScopes = emptySet()
        val okText = repo().confirmAction("u1", "p1", valid).getOrThrow()
        assertTrue(okText.contains("S04"))
    }
}
