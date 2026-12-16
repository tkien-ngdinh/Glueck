package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.ShortReportLine
import com.glueck.app.core.contracts.ShortReportPurpose
import com.glueck.app.core.contracts.ShortReportRequest
import com.glueck.app.core.contracts.ShortReportSection
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.AesGcmCipher
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakePrivateSpaceRepository
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g1_profile_comms.model.Mood
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.demoMedicationFixtures
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.glueck.app.features.g3_tracking_chat.viewmodel.VisitViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class ShortReportAndVisitPdfTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private var now = 1_800_000_000_000L
    private val access = FakeAccessChecker(clock = { now })
    private val channels = FakeChannelAccessChecker()
    private val profileDocs = FakeProfileDocumentStore(auth, access, channels, cleanup, { now }, seedDefaults = true)
    private val medicationApi = FakeG2MedicationReadApi(auth, demoMedicationFixtures(now), { now })
    private val healthReadApi = FakeG3HealthReadApi(auth, access, now)
    private val careHandoffProvider = FakeCareHandoffSummaryProvider(auth, access)
    private val visitRepo = FakeVisitRepository(auth, access, { now })
    private val encoder = PdfByteEncoder { request ->
        val text = buildString {
            appendLine("%PDF-1.4")
            appendLine("TITLE=${request.title}")
            request.subtitle?.let { appendLine("SUBTITLE=$it") }
            if (request.isStaleSource) appendLine("STALE=${request.staleWarningText}")
            appendLine("DISCLAIMER=${request.disclaimerText}")
            request.sections.forEach { section ->
                appendLine("SECTION:${section.scope?.name}:${section.heading}")
                section.lines.forEach { line ->
                    appendLine("LINE:${line.label}=${line.value}")
                }
            }
            appendLine("REFS=${request.sourceRefs.joinToString(",")}")
        }
        EncodedPdfResult(text.toByteArray(StandardCharsets.UTF_8), pageCount = 1)
    }
    private val renderer = G3ShortReportRenderer(auth, access, encoder, dispatcher)
    private val assembler = VisitReportAssembler(
        authRepository = auth,
        accessChecker = access,
        profileRepository = profileDocs,
        medicationProvider = medicationApi,
        healthTimelineQuery = healthReadApi,
        careHandoffProvider = careHandoffProvider,
        documentRepository = profileDocs,
        timelineAdapter = profileDocs,
        shortReportRenderer = renderer,
        visitRepository = visitRepo,
        ioDispatcher = dispatcher,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun shortReportRenderer_enforcesSessionPurposePermissionAndSectionScopes() = runTest(dispatcher) {
        val iceRequest = ShortReportRequest(
            profileId = G3_DEMO_PROFILE,
            purpose = ShortReportPurpose.EMERGENCY_CARD,
            title = "Thẻ thông tin khẩn cấp (ICE)",
            subtitle = "Hồ sơ demo · Nhóm máu O+",
            generatedAtEpochMillis = now,
            reviewedAtEpochMillis = now - 3_600_000L,
            isStaleSource = true,
            staleWarningText = "Nguồn dữ liệu đã cũ, cần rà lại.",
            sections = listOf(
                ShortReportSection(
                    heading = "Thuốc đang sử dụng",
                    scope = CareScope.MEDICATION,
                    lines = listOf(ShortReportLine("Metformin", "500mg - 1 viên sáng")),
                ),
            ),
            sourceRefs = listOf("ICE-reviewed:${now - 3_600_000L}"),
        )

        // Signed out -> Unauthenticated
        assertTrue(renderer.renderCompactPdf(iceRequest).exceptionOrNull() is ContractError.Unauthenticated)

        // VIEW_ONLY has EMERGENCY_CARD:READ but NOT EXPORT_REPORT -> Forbidden
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        auth.setActiveProfile(G3_DEMO_PROFILE).getOrThrow()
        assertTrue(renderer.renderCompactPdf(iceRequest).exceptionOrNull() is ContractError.Forbidden)

        // FAMILY_CAREGIVER has EMERGENCY_CARD:EXPORT_REPORT + MEDICATION:READ -> Succeeds for C12!
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        auth.setActiveProfile(G3_DEMO_PROFILE).getOrThrow()
        val icePdf = renderer.renderCompactPdf(iceRequest).getOrThrow()
        assertEquals("application/pdf", icePdf.mimeType)
        assertTrue(icePdf.excludedPrivateNotes)
        assertEquals(64, icePdf.checksumSha256.length)
        assertTrue(icePdf.includedScopes.containsAll(setOf(CareScope.EMERGENCY_CARD, CareScope.MEDICATION)))

        // FAMILY_CAREGIVER lacks HEALTH_TRACKING:READ -> rejected if unauthorized section scope is injected
        val unauthorizedSectionReq = iceRequest.copy(
            sections = iceRequest.sections + ShortReportSection(
                heading = "Chỉ số",
                scope = CareScope.HEALTH_TRACKING,
                lines = listOf(ShortReportLine("Cân nặng", "62 kg")),
            ),
        )
        assertTrue(renderer.renderCompactPdf(unauthorizedSectionReq).exceptionOrNull() is ContractError.Forbidden)

        // FAMILY_CAREGIVER lacks VISITS_REPORTS:EXPORT_REPORT -> rejected for VISIT_SUMMARY
        val visitReq = iceRequest.copy(purpose = ShortReportPurpose.VISIT_SUMMARY)
        assertTrue(renderer.renderCompactPdf(visitReq).exceptionOrNull() is ContractError.Forbidden)

        // OWNER succeeds for VISIT_SUMMARY, and expired grant preserves Expired
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        assertTrue(renderer.renderCompactPdf(visitReq).isSuccess)
        val ownerGrant = access.listVisibleProfiles(owner.uid).getOrThrow().single { it.profileId == G3_DEMO_PROFILE }
        access.upsertGrant(ownerGrant.copy(expiresAtEpochMillis = now))
        assertTrue(renderer.renderCompactPdf(visitReq).exceptionOrNull() is ContractError.Expired)
    }

    @Test
    fun c06Assembler_includesOnlySelectedScopesAndExcludesItemsAndPrivateNotes() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()

        // Create a PrivateNote (C16) to prove C06 PDF never leaks private notes
        val privateSpace = FakePrivateSpaceRepository(auth, AesGcmCipher())
        val secretPrivateText = "SECRET-PRIVATE-NOTE-DO-NOT-EXPORT-999"
        privateSpace.save("note-01", secretPrivateText, Mood.LOW).getOrThrow()

        val visit = visitRepo.getVisit(G3_DEMO_PROFILE, "visit-01").getOrThrow()

        // Select ONLY MEDICATION (exclude PROFILE_CORE & HEALTH_TRACKING)
        val medOnlyBundle = assembler.buildBundle(
            profileId = G3_DEMO_PROFILE,
            visit = visit,
            periodDays = 14,
            selectedScopes = setOf(VisitDataScope.MEDICATION),
            selectedHealthGroups = VisitGroup.entries.toSet(),
            excludedItemIds = emptySet(),
        ).getOrThrow()

        val medExport = assembler.exportAndSavePdf(medOnlyBundle, now).getOrThrow()
        val pdfText = medExport.report.pdfBytes.toString(StandardCharsets.UTF_8)

        assertTrue(pdfText.contains("SECTION:MEDICATION"))
        assertFalse(pdfText.contains("SECTION:PROFILE_CORE"))
        assertFalse(pdfText.contains("SECTION:HEALTH_TRACKING"))
        assertFalse(pdfText.contains("SECTION:CARE_TASKS_HANDOFF"))
        assertFalse(pdfText.contains(secretPrivateText))
        assertEquals(DocumentType.VISIT_REPORT_PDF, medExport.document.type)
        assertEquals(CareScope.VISITS_REPORTS, medExport.document.scope)
        assertTrue(SourceRef(SourceType.VISIT, "visit-01") in medExport.document.links)

        // Verify saved PDF can be re-opened via DocumentRepository with identical bytes
        val reopenedBytes = assembler.readSavedDocumentBytes(
            medExport.document.documentId,
            medExport.document.revision,
        ).getOrThrow()
        assertTrue(reopenedBytes.contentEquals(medExport.report.pdfBytes))

        // Exclude an individual health log item when HEALTH_TRACKING is selected
        val fullBundle = assembler.buildBundle(
            profileId = G3_DEMO_PROFILE,
            visit = visit,
            periodDays = 14,
            selectedScopes = setOf(VisitDataScope.PROFILE_CORE, VisitDataScope.HEALTH_TRACKING),
            selectedHealthGroups = VisitGroup.entries.toSet(),
            excludedItemIds = setOf("log:health-log-weight-01"),
        ).getOrThrow()
        val filteredExport = assembler.exportAndSavePdf(fullBundle, now + 1000L).getOrThrow()
        val filteredText = filteredExport.report.pdfBytes.toString(StandardCharsets.UTF_8)

        assertTrue(filteredText.contains("SECTION:PROFILE_CORE"))
        assertTrue(filteredText.contains("SECTION:HEALTH_TRACKING"))
        assertFalse(filteredText.contains("62 kg"))
        assertTrue(filteredText.contains("25 min"))
        assertFalse(filteredText.contains(secretPrivateText))
    }

    @Test
    fun c06Assembler_omitsUngrantedSubScopesWhenCaregiverHasVisitAccessOnly() = runTest(dispatcher) {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val caregiverGrant = access.listVisibleProfiles(G3_DEMO_CAREGIVER).getOrThrow()
            .single { it.profileId == G3_DEMO_PROFILE }
        // Grant caregiver VISITS_REPORTS + MEDICATION, but NOT HEALTH_TRACKING or PROFILE_CORE
        access.upsertGrant(
            caregiverGrant.copy(
                scopes = mapOf(
                    CareScope.VISITS_REPORTS to setOf(CareAction.READ, CareAction.WRITE, CareAction.EXPORT_REPORT),
                    CareScope.MEDICATION to setOf(CareAction.READ),
                ),
                revision = caregiverGrant.revision + 1L,
            ),
        )

        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        auth.setActiveProfile(G3_DEMO_PROFILE).getOrThrow()

        val visit = visitRepo.getVisit(G3_DEMO_PROFILE, "visit-01").getOrThrow()
        val bundle = assembler.buildBundle(
            profileId = G3_DEMO_PROFILE,
            visit = visit,
            periodDays = 14,
            selectedScopes = setOf(
                VisitDataScope.PROFILE_CORE,
                VisitDataScope.MEDICATION,
                VisitDataScope.HEALTH_TRACKING,
                VisitDataScope.CARE_TASKS_HANDOFF,
            ),
            selectedHealthGroups = VisitGroup.entries.toSet(),
            excludedItemIds = emptySet(),
        ).getOrThrow()

        assertEquals(
            ScopeLoadStatus.DENIED,
            bundle.scopeStates.single { it.scope == VisitDataScope.PROFILE_CORE }.status,
        )
        assertEquals(
            ScopeLoadStatus.DENIED,
            bundle.scopeStates.single { it.scope == VisitDataScope.HEALTH_TRACKING }.status,
        )
        assertEquals(
            ScopeLoadStatus.DENIED,
            bundle.scopeStates.single { it.scope == VisitDataScope.CARE_TASKS_HANDOFF }.status,
        )
        assertEquals(
            ScopeLoadStatus.LOADED,
            bundle.scopeStates.single { it.scope == VisitDataScope.MEDICATION }.status,
        )

        val exported = assembler.exportAndSavePdf(bundle, now).getOrThrow()
        val text = exported.report.pdfBytes.toString(StandardCharsets.UTF_8)
        assertTrue(text.contains("SECTION:MEDICATION"))
        assertFalse(text.contains("SECTION:PROFILE_CORE"))
        assertFalse(text.contains("SECTION:HEALTH_TRACKING"))
        assertFalse(text.contains("SECTION:CARE_TASKS_HANDOFF"))
        assertNotNull(owner)
    }

    @Test
    fun c06Assembler_includesC09CareHandoffsWhenGrantedAndSelected() = runTest(dispatcher) {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val caregiverGrant = access.listVisibleProfiles(G3_DEMO_CAREGIVER).getOrThrow()
            .single { it.profileId == G3_DEMO_PROFILE }
        access.upsertGrant(
            caregiverGrant.copy(
                scopes = mapOf(
                    CareScope.VISITS_REPORTS to setOf(CareAction.READ, CareAction.WRITE, CareAction.EXPORT_REPORT),
                    CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ),
                ),
                revision = caregiverGrant.revision + 1L,
            ),
        )
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        auth.setActiveProfile(G3_DEMO_PROFILE).getOrThrow()

        val visit = visitRepo.getVisit(G3_DEMO_PROFILE, "visit-01").getOrThrow()
        val bundle = assembler.buildBundle(
            profileId = G3_DEMO_PROFILE,
            visit = visit,
            periodDays = 14,
            selectedScopes = setOf(VisitDataScope.CARE_TASKS_HANDOFF),
            selectedHealthGroups = VisitGroup.entries.toSet(),
            excludedItemIds = emptySet(),
        ).getOrThrow()
        assertEquals(
            ScopeLoadStatus.LOADED,
            bundle.scopeStates.single { it.scope == VisitDataScope.CARE_TASKS_HANDOFF }.status,
        )
        val exported = assembler.exportAndSavePdf(bundle, now).getOrThrow()
        val text = exported.report.pdfBytes.toString(StandardCharsets.UTF_8)
        assertTrue(text.contains("SECTION:CARE_TASKS_HANDOFF"))
        assertTrue(text.contains("Nhắc đo huyết áp buổi sáng"))

        // Revoking CARE_TASKS_HANDOFF drops it cleanly on rebuild
        access.upsertGrant(
            caregiverGrant.copy(
                scopes = mapOf(
                    CareScope.VISITS_REPORTS to setOf(CareAction.READ, CareAction.WRITE, CareAction.EXPORT_REPORT),
                ),
                revision = caregiverGrant.revision + 2L,
            ),
        )
        val afterRevoke = assembler.buildBundle(
            profileId = G3_DEMO_PROFILE,
            visit = visit,
            periodDays = 14,
            selectedScopes = setOf(VisitDataScope.CARE_TASKS_HANDOFF),
            selectedHealthGroups = VisitGroup.entries.toSet(),
            excludedItemIds = emptySet(),
        ).getOrThrow()
        assertEquals(
            ScopeLoadStatus.DENIED,
            afterRevoke.scopeStates.single { it.scope == VisitDataScope.CARE_TASKS_HANDOFF }.status,
        )
        assertNotNull(owner)
    }

    @Test
    fun visitViewModel_supportsVisitSelectionCreationPdfSaveReopenAndOutcome() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val vm = VisitViewModel(visitRepo, healthReadApi, visitRepo, assembler, null)
        vm.open(G3_DEMO_PROFILE, "visit-01")

        assertTrue(vm.state.value is UiState.Success)
        assertEquals(2, vm.visitsList.value.size)
        assertEquals("visit-01", vm.bundle.value?.visit?.visitId)

        // Create a new visit and switch to it
        vm.createVisit("Khám mắt định kỳ", "Chị Minh", 5)
        val createdVisit = vm.bundle.value?.visit
        assertNotNull(createdVisit)
        assertEquals("Khám mắt định kỳ", createdVisit?.title)

        // Add question & generate + save PDF (FakeProfileDocumentStore reads bytes on Dispatchers.IO)
        vm.addQuestion("Có cần nhỏ mắt hàng ngày không?")
        vm.generateAndSavePdf()
        val status = vm.statusMessage.first { it != null }
        assertEquals(R.string.g3_visit_pdf_saved, status)
        val savedDocs = vm.bundle.first { (it?.savedDocuments?.size ?: 0) == 1 }!!.savedDocuments
        assertEquals(1, savedDocs.size)

        // Re-open saved PDF
        vm.openSavedPdf(savedDocs.first())
        val opened = vm.openedPdf.first { it != null }
        assertNotNull(opened)
        assertEquals(savedDocs.first().documentId, opened?.documentId)
        vm.closeOpenedPdf()

        // Record post-visit outcome with prescription change (for C17 handoff)
        vm.savePostVisitRecord("Bác sĩ kê thêm thuốc nhỏ mắt mới", prescriptionChanged = true)
        assertEquals(VisitStatus.COMPLETED, vm.bundle.value?.visit?.status)
        assertTrue(vm.bundle.value?.visit?.prescriptionChanged == true)
    }
}
