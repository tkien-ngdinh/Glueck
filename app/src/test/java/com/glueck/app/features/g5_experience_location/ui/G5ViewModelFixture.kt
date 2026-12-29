package com.glueck.app.features.g5_experience_location.ui

import com.glueck.app.core.contracts.AiDataCleanupRegistry
import androidx.lifecycle.SavedStateHandle
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.CabinetStockSnapshot
import com.glueck.app.core.contracts.HealthTimelineEntry
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g5_experience_location.data.AssistantSessionStore
import com.glueck.app.features.g5_experience_location.data.FakeEmergencyCardRepository
import com.glueck.app.features.g5_experience_location.data.FakeLocationShareContract
import com.glueck.app.features.g5_experience_location.data.FakeTrustedReadingRepository
import com.glueck.app.features.g5_experience_location.data.FakeVietnameseAssistantRepository
import com.glueck.app.features.g5_experience_location.ui.assistant.AssistantViewModel
import com.glueck.app.features.g5_experience_location.ui.emergency.EmergencyCardViewModel
import com.glueck.app.features.g5_experience_location.ui.location.LocationSharingViewModel
import com.glueck.app.features.g5_experience_location.ui.reading.TrustedReadingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before

@OptIn(ExperimentalCoroutinesApi::class)
abstract class G5ViewModelFixture {
    protected val dispatcher: TestDispatcher = UnconfinedTestDispatcher()
    protected var nowMillis: Long = 1_800_000_000_000L
    protected var medicationUpdatedAtMillis: Long = nowMillis - 60_000L
    private val clock: () -> Long = { nowMillis + dispatcher.scheduler.currentTime }

    protected val cleanup = SessionCleanupRegistry()
    protected val auth = FakeAuthRepository(cleanup)
    protected val accessChecker = FakeAccessChecker(clock = clock, seedDefaults = true)
    protected val locationContract = FakeLocationShareContract(accessChecker, clock)

    protected val medicationProvider = object : MedicationSummaryProvider {
        override suspend fun currentMedications(profileId: String): Result<MedicationSnapshot<ActiveMedication>> =
            Result.success(
                MedicationSnapshot(
                    profileId = profileId,
                    items = listOf(
                        ActiveMedication(
                            medicationId = "med-1",
                            product = MedicationProduct("Metformin", "500mg", "Viên nén", null),
                            doseText = "1 viên sau ăn sáng",
                            source = MedicationUseSource(
                                MedicationUseSourceKind.CONFIRMED_PRESCRIPTION,
                                "rx-1",
                                medicationUpdatedAtMillis,
                            ),
                            lastRecordedIntake = null,
                        ),
                    ),
                    revision = 1L,
                    updatedAtEpochMillis = medicationUpdatedAtMillis,
                ),
            )

        override suspend fun upcomingIntakes(
            profileId: String,
            untilExclusiveEpochMillis: Long,
        ): Result<MedicationSnapshot<MedicationOccurrence>> =
            Result.success(MedicationSnapshot(profileId, emptyList(), 1L, medicationUpdatedAtMillis))

        override suspend fun openIntakes(
            profileId: String,
            fromInclusiveEpochMillis: Long,
            untilExclusiveEpochMillis: Long,
        ): Result<MedicationSnapshot<MedicationOccurrence>> =
            Result.success(MedicationSnapshot(profileId, emptyList(), 1L, medicationUpdatedAtMillis))
    }

    protected val cabinetStockQuery = object : CabinetStockQuery {
        override suspend fun stock(householdId: String): Result<CabinetStockSnapshot> =
            Result.success(CabinetStockSnapshot(householdId, medicationUpdatedAtMillis, emptyList()))
    }

    protected val healthTimelineQuery = object : HealthTimelineQuery {
        override suspend fun healthTimeline(
            profileId: String,
            fromInclusiveEpochMillis: Long,
            untilExclusiveEpochMillis: Long,
        ): Result<HealthTimelineSnapshot> = Result.success(
            HealthTimelineSnapshot(
                profileId = profileId,
                fromInclusiveEpochMillis = fromInclusiveEpochMillis,
                untilExclusiveEpochMillis = untilExclusiveEpochMillis,
                entries = listOf(
                    HealthTimelineEntry(
                        source = SourceRef(SourceType.HEALTH_LOG, "bp-1"),
                        occurredAtEpochMillis = medicationUpdatedAtMillis,
                        recordedAtEpochMillis = medicationUpdatedAtMillis,
                        label = "Huyết áp",
                        recordedValue = "126/78",
                        unit = "mmHg",
                    ),
                ),
                revision = 1L,
                updatedAtEpochMillis = medicationUpdatedAtMillis,
            ),
        )
    }

    protected val emergencyRepo = FakeEmergencyCardRepository(
        accessChecker = accessChecker,
        medicationProvider = medicationProvider,
        healthTimelineQuery = healthTimelineQuery,
        clock = clock,
    )
    protected val assistantRepo = FakeVietnameseAssistantRepository(
        medicationProvider = medicationProvider,
        cabinetStockQuery = cabinetStockQuery,
        clock = clock,
    )
    protected val readingRepo = FakeTrustedReadingRepository()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    protected suspend fun signIn(role: CareRole) {
        auth.signInDemo(role).getOrThrow()
    }

    protected fun emergencyViewModel(
        profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID,
        customAccessChecker: com.glueck.app.core.contracts.AccessChecker = accessChecker,
        customRepository: com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository = emergencyRepo,
        customShortReportRenderer: com.glueck.app.core.contracts.ShortReportRenderer = fakeShortReportRenderer,
        pdfStrings: com.glueck.app.features.g5_experience_location.ui.emergency.EmergencyCardPdfStrings =
            object : com.glueck.app.features.g5_experience_location.ui.emergency.EmergencyCardPdfStrings {
                override fun copy() = com.glueck.app.features.g5_experience_location.ui.emergency.EmergencyCardPdfStrings.forLocale(
                    java.util.Locale.forLanguageTag("vi"),
                )
            },
    ) =
        EmergencyCardViewModel(
            savedState = SavedStateHandle(mapOf("profileId" to profileId)),
            auth = auth,
            repository = customRepository,
            shortReportRenderer = customShortReportRenderer,
            accessChecker = customAccessChecker,
            pdfStrings = pdfStrings,
            marker = Unit,
        )

    protected val fakeShortReportRenderer = object : com.glueck.app.core.contracts.ShortReportRenderer {
        override suspend fun renderCompactPdf(
            request: com.glueck.app.core.contracts.ShortReportRequest,
        ): Result<com.glueck.app.core.contracts.RenderedPdfReport> {
            // Verify contract scope parity just like G3ShortReportRenderer does
            val invalidSection = request.sections.any { section ->
                section.scope == null ||
                    section.scope !in request.purpose.allowedSectionScopes ||
                    section.lines.any { it.sourceScope != section.scope }
            }
            if (invalidSection || request.sections.isEmpty()) {
                return Result.failure(com.glueck.app.core.contracts.ContractError.Conflict(message = "Invalid report scopes"))
            }
            return Result.success(
                com.glueck.app.core.contracts.RenderedPdfReport(
                    fileName = "ice_${request.profileId}.pdf",
                    mimeType = "application/pdf",
                    pdfBytes = "%PDF-1.4\n%test".toByteArray(),
                    pageCount = 1,
                    checksumSha256 = "test-sha256",
                    generatedAtEpochMillis = request.generatedAtEpochMillis,
                    includedScopes = request.sections.mapNotNull { it.scope }.toSet(),
                    excludedPrivateNotes = true,
                ),
            )
        }
    }

    protected val aiData = AiDataCleanupRegistry()
    protected val chats = AssistantSessionStore(cleanup, aiData)

    protected fun assistantViewModel(profileId: String = FakeAccessChecker.DEFAULT_PROFILE_ID) =
        AssistantViewModel(
            savedState = SavedStateHandle(mapOf("profileId" to profileId)),
            auth = auth,
            repository = assistantRepo,
            chats = chats,
        )

    protected fun readingViewModel() = TrustedReadingViewModel(auth, readingRepo)

    protected fun locationViewModel() = LocationSharingViewModel(auth, locationContract)

    protected inline fun <reified T> UiState<Any>.data(): T {
        assertTrue("Expected Success but was $this", this is UiState.Success)
        return (this as UiState.Success).data as T
    }
}
