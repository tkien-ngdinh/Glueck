package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.HealthTimelineSnapshot
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.RecordSourceKind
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
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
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
    private val vaccinationQuery = object : com.glueck.app.core.contracts.VaccinationScheduleQuery {
        override suspend fun doses(profileId: String): Result<com.glueck.app.core.contracts.VaccinationDoseSnapshot> =
            Result.success(
                com.glueck.app.core.contracts.VaccinationDoseSnapshot(
                    profileId = profileId,
                    items = listOf(
                        com.glueck.app.core.contracts.VaccinationDose(
                            doseId = "dose-1",
                            name = "Cúm mùa",
                            status = com.glueck.app.core.contracts.VaccinationDoseStatus.COMPLETED,
                            appointmentAtEpochMillis = null,
                            performedAtEpochMillis = now - DAY_MILLIS,
                            lotText = "LOT-A1",
                            hasCertificate = true,
                            duplicateReviewPending = false,
                            version = 1L,
                        ),
                    ),
                ),
            )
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
        vaccinationQuery = vaccinationQuery,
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
                    lines = listOf(ShortReportLine("Metformin", "500mg - 1 viên sáng", sourceScope = CareScope.MEDICATION)),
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
                lines = listOf(ShortReportLine("Cân nặng", "62 kg", sourceScope = CareScope.HEALTH_TRACKING)),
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

        // Exclude an individual health log item when HEALTH_TRACKING is selected (use latest visit revision)
        val fullBundle = assembler.buildBundle(
            profileId = G3_DEMO_PROFILE,
            visit = medExport.updatedVisit,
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
        vm.busy.first { !it }
        assertNotNull(opened)
        assertEquals(savedDocs.first().documentId, opened?.documentId)
        vm.closeOpenedPdf()

        // Record post-visit outcome with prescription change (for C17 handoff)
        vm.savePostVisitRecord("Bác sĩ kê thêm thuốc nhỏ mắt mới", prescriptionChanged = true)
        vm.busy.first { !it }
        assertEquals(VisitStatus.COMPLETED, vm.bundle.first { it?.visit?.status == VisitStatus.COMPLETED }?.visit?.status)
        assertTrue(vm.bundle.value?.visit?.prescriptionChanged == true)
    }

    @Test
    fun shortReportRenderer_rejectsNullScopeMismatchedScopeAndPrivateMarkersBeforeEncoding() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val encodeCalls = AtomicInteger(0)
        val countingEncoder = PdfByteEncoder { req ->
            encodeCalls.incrementAndGet()
            encoder.encode(req)
        }
        val checkedRenderer = G3ShortReportRenderer(auth, access, countingEncoder, dispatcher)

        // 1. Null section scope is rejected before encoding
        val nullScopeReq = ShortReportRequest(
            profileId = G3_DEMO_PROFILE,
            purpose = ShortReportPurpose.EMERGENCY_CARD,
            title = "ICE Card",
            generatedAtEpochMillis = now,
            sections = listOf(
                ShortReportSection("Unscoped Section", listOf(ShortReportLine("Key", "Val", sourceScope = CareScope.EMERGENCY_CARD)), scope = null),
            ),
        )
        assertTrue(checkedRenderer.renderCompactPdf(nullScopeReq).exceptionOrNull() is ContractError.Conflict)

        // 1b. Line missing sourceScope inside an otherwise valid section is rejected before encoding
        val nullLineScopeReq = nullScopeReq.copy(
            sections = listOf(
                ShortReportSection(
                    heading = "Thuốc",
                    scope = CareScope.MEDICATION,
                    lines = listOf(ShortReportLine("Thuốc A", "1 viên", sourceScope = null)),
                ),
            ),
        )
        assertTrue(checkedRenderer.renderCompactPdf(nullLineScopeReq).exceptionOrNull() is ContractError.Conflict)

        // 2. Disallowed section scope for purpose (e.g. CARE_CHAT or EMERGENCY_CARD inside VISIT_SUMMARY)
        val disallowedScopeReq = nullScopeReq.copy(
            purpose = ShortReportPurpose.VISIT_SUMMARY,
            sections = listOf(
                ShortReportSection("Chat", listOf(ShortReportLine("Msg", "Hi", sourceScope = CareScope.CARE_CHAT)), scope = CareScope.CARE_CHAT),
            ),
        )
        assertTrue(checkedRenderer.renderCompactPdf(disallowedScopeReq).exceptionOrNull() is ContractError.Conflict)

        // 3. Mismatched line sourceScope vs section.scope
        val spoofedLineScopeReq = nullScopeReq.copy(
            sections = listOf(
                ShortReportSection(
                    heading = "Thuốc",
                    scope = CareScope.MEDICATION,
                    lines = listOf(ShortReportLine("Cân nặng", "62 kg", sourceNote = "C07 · 2026-12-15", sourceScope = CareScope.HEALTH_TRACKING)),
                ),
            ),
        )
        assertTrue(checkedRenderer.renderCompactPdf(spoofedLineScopeReq).exceptionOrNull() is ContractError.Conflict)

        // 4. Mismatched sourceNote prefix even when sourceScope claims section scope ("khai sai scope")
        val mismatchedNoteReq = nullScopeReq.copy(
            sections = listOf(
                ShortReportSection(
                    heading = "Thuốc",
                    scope = CareScope.MEDICATION,
                    lines = listOf(ShortReportLine("Cân nặng", "62 kg", sourceNote = "C07 · 2026-12-15", sourceScope = CareScope.MEDICATION)),
                ),
            ),
        )
        assertTrue(checkedRenderer.renderCompactPdf(mismatchedNoteReq).exceptionOrNull() is ContractError.Conflict)

        // 5. PrivateNote marker inside lines
        val privateMarkerReq = nullScopeReq.copy(
            sections = listOf(
                ShortReportSection(
                    heading = "Hồ sơ",
                    scope = CareScope.PROFILE_CORE,
                    lines = listOf(ShortReportLine("Ghi chú", "nội dung", sourceNote = "c16_private", sourceScope = CareScope.PROFILE_CORE)),
                ),
            ),
        )
        assertTrue(checkedRenderer.renderCompactPdf(privateMarkerReq).exceptionOrNull() is ContractError.Conflict)
        assertEquals(0, encodeCalls.get())
    }

    @Test
    fun exportAndSavePdf_stopsWhenGrantRevokedOrRevisionChangesDuringExport() = runTest(dispatcher) {
        val owner = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val ownerGrant = access.listVisibleProfiles(owner.uid).getOrThrow().single { it.profileId == G3_DEMO_PROFILE }

        // Part A: Grant revoked during encoder.encode -> renderer fails post-encode check & C01 never called
        var revokeOnEncode = false
        val racingEncoder = PdfByteEncoder { req ->
            if (revokeOnEncode) {
                kotlinx.coroutines.runBlocking {
                    access.upsertGrant(
                        ownerGrant.copy(
                            scopes = ownerGrant.scopes - CareScope.HEALTH_TRACKING,
                            revision = ownerGrant.revision + 1L,
                        ),
                    )
                }
            }
            encoder.encode(req)
        }
        val racingRenderer = G3ShortReportRenderer(auth, access, racingEncoder, dispatcher)
        val racingAssembler = VisitReportAssembler(
            auth, access, profileDocs, medicationApi, healthReadApi, careHandoffProvider,
            profileDocs, profileDocs, racingRenderer, visitRepo, vaccinationQuery, dispatcher,
        )

        val visit = visitRepo.getVisit(G3_DEMO_PROFILE, "visit-01").getOrThrow()
        val bundle = racingAssembler.buildBundle(
            G3_DEMO_PROFILE, visit, 14, setOf(VisitDataScope.HEALTH_TRACKING), VisitGroup.entries.toSet(), emptySet(),
        ).getOrThrow()

        revokeOnEncode = true
        val revokedDuringEncode = racingAssembler.exportAndSavePdf(bundle, now)
        assertTrue(revokedDuringEncode.exceptionOrNull() is ContractError.Forbidden)
        assertTrue(profileDocs.documents(DocumentQuery(targetId = G3_DEMO_PROFILE, types = setOf(DocumentType.VISIT_REPORT_PDF))).getOrThrow().isEmpty())

        // Part B: Source visit modified after render but before save (pre-save snapshot guard)
        access.upsertGrant(ownerGrant) // restore full scopes
        revokeOnEncode = false
        val freshBundle = racingAssembler.buildBundle(
            G3_DEMO_PROFILE, visit, 14, setOf(VisitDataScope.MEDICATION), VisitGroup.entries.toSet(), emptySet(),
        ).getOrThrow()
        val mutatingRenderer = object : com.glueck.app.core.contracts.ShortReportRenderer {
            override suspend fun renderCompactPdf(request: ShortReportRequest) =
                racingRenderer.renderCompactPdf(request).also {
                    // Simulate another client updating visit checklist right before C01 addDocument
                    visitRepo.updatePreparation(
                        G3_DEMO_PROFILE, visit.visitId, visit.revision,
                        VisitPreparationUpdate(
                            visit.title, visit.companionName, visit.scheduledAtEpochMillis,
                            visit.status, visit.checklist, visit.questions + "Câu hỏi mới từ thiết bị khác",
                        ),
                    ).getOrThrow()
                }
        }
        val staleAssembler = VisitReportAssembler(
            auth, access, profileDocs, medicationApi, healthReadApi, careHandoffProvider,
            profileDocs, profileDocs, mutatingRenderer, visitRepo, vaccinationQuery, dispatcher,
        )
        val staleErr = staleAssembler.exportAndSavePdf(freshBundle, now + 2000L).exceptionOrNull()
        assertTrue(staleErr is ContractError.Conflict)
        assertTrue(profileDocs.documents(DocumentQuery(targetId = G3_DEMO_PROFILE, types = setOf(DocumentType.VISIT_REPORT_PDF))).getOrThrow().isEmpty())
    }

    @Test
    fun exportAndSavePdf_stopsWithConflictWhenHistoryMedicationTimelineOrCareChangesBeforeSave() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val visit = visitRepo.getVisit(G3_DEMO_PROFILE, "visit-01").getOrThrow()

        var mutateMedicationLabel = false
        var mutateHealthValue = false
        var mutateCareLabel = false

        val mutatingMedProvider = object : MedicationSummaryProvider by medicationApi {
            override suspend fun currentMedications(profileId: String): Result<MedicationSnapshot<ActiveMedication>> =
                medicationApi.currentMedications(profileId).map { snap ->
                    if (!mutateMedicationLabel) snap
                    else snap.copy(
                        items = snap.items.map {
                            it.copy(product = it.product.copy(displayName = "${it.product.displayName} (đã sửa tên)"))
                        },
                    )
                }
        }
        val mutatingTimeline = object : HealthTimelineQuery {
            override suspend fun healthTimeline(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long): Result<HealthTimelineSnapshot> =
                healthReadApi.healthTimeline(profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis).map { snap ->
                    if (!mutateHealthValue) snap
                    else snap.copy(entries = snap.entries.map { it.copy(recordedValue = "999") }) // same revision, changed value
                }
        }
        val mutatingCare = object : CareHandoffSummaryProvider {
            override suspend fun listCareSummaries(profileId: String): Result<List<CareHandoffSummaryItem>> =
                careHandoffProvider.listCareSummaries(profileId).map { items ->
                    if (!mutateCareLabel) items
                    else items.map { it.copy(label = "${it.label} (đã sửa nhãn)") } // same itemId & value, changed label
                }
        }

        val dynamicAssembler = VisitReportAssembler(
            auth, access, profileDocs, mutatingMedProvider, mutatingTimeline, mutatingCare,
            profileDocs, profileDocs, renderer, visitRepo, vaccinationQuery, dispatcher,
        )

        // 1. C01 HealthHistory modified after buildBundle
        val hBundle = dynamicAssembler.buildBundle(
            G3_DEMO_PROFILE, visit, 14, setOf(VisitDataScope.PROFILE_CORE), VisitGroup.entries.toSet(), emptySet(),
        ).getOrThrow()
        profileDocs.saveHealthHistory(
            G3_DEMO_PROFILE,
            HealthHistoryDraft("hist-race-01", HealthHistoryKind.ALLERGY, "Sulfonamide", RecordSourceKind.USER_DECLARED),
            baseRevision = null,
        ).getOrThrow()
        assertTrue(dynamicAssembler.exportAndSavePdf(hBundle, now + 3000L).exceptionOrNull() is ContractError.Conflict)

        // 2. G2 Medication displayName modified (same medicationId & doseText)
        val mBundle = dynamicAssembler.buildBundle(
            G3_DEMO_PROFILE, visit, 14, setOf(VisitDataScope.MEDICATION), VisitGroup.entries.toSet(), emptySet(),
        ).getOrThrow()
        mutateMedicationLabel = true
        assertTrue(dynamicAssembler.exportAndSavePdf(mBundle, now + 4000L).exceptionOrNull() is ContractError.Conflict)
        mutateMedicationLabel = false

        // 3. C07 HealthTimeline recordedValue modified without revision bump
        val tBundle = dynamicAssembler.buildBundle(
            G3_DEMO_PROFILE, visit, 14, setOf(VisitDataScope.HEALTH_TRACKING), VisitGroup.entries.toSet(), emptySet(),
        ).getOrThrow()
        mutateHealthValue = true
        assertTrue(dynamicAssembler.exportAndSavePdf(tBundle, now + 5000L).exceptionOrNull() is ContractError.Conflict)
        mutateHealthValue = false

        // 4. C09 CareHandoff label modified (same itemId & value)
        val cBundle = dynamicAssembler.buildBundle(
            G3_DEMO_PROFILE, visit, 14, setOf(VisitDataScope.CARE_TASKS_HANDOFF), VisitGroup.entries.toSet(), emptySet(),
        ).getOrThrow()
        mutateCareLabel = true
        assertTrue(dynamicAssembler.exportAndSavePdf(cBundle, now + 6000L).exceptionOrNull() is ContractError.Conflict)
        mutateCareLabel = false

        assertTrue(profileDocs.documents(DocumentQuery(targetId = G3_DEMO_PROFILE, types = setOf(DocumentType.VISIT_REPORT_PDF))).getOrThrow().isEmpty())
    }

    @Test
    fun exportAndSavePdf_failsExplicitlyOnLinkOrAttachErrorsAndSupportsRetryWithoutDuplicate() = runTest(dispatcher) {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        var failLink = true
        val flakyDocs = object : DocumentRepository by profileDocs {
            override suspend fun link(documentId: String, source: SourceRef): Result<MedicalDocument> =
                if (failLink) Result.failure(ContractError.Network("Link temporary timeout")) else profileDocs.link(documentId, source)
        }
        var failAttach = false
        val flakyVisits = object : VisitRepository by visitRepo {
            override suspend fun attachReportDocument(profileId: String, visitId: String, docRef: DocumentRevisionRef): Result<VisitDetail> =
                if (failAttach) Result.failure(ContractError.Retryable("Attach failed")) else visitRepo.attachReportDocument(profileId, visitId, docRef)
        }

        val flakyAssembler = VisitReportAssembler(
            auth, access, profileDocs, medicationApi, healthReadApi, careHandoffProvider,
            flakyDocs, profileDocs, renderer, flakyVisits, vaccinationQuery, dispatcher,
        )
        val vm = VisitViewModel(flakyVisits, healthReadApi, flakyVisits, flakyAssembler, null)
        vm.open(G3_DEMO_PROFILE, "visit-01")

        // Step 1: documentRepository.link fails -> ViewModel reports error & exposes pending retry (never silent success!)
        vm.generateAndSavePdf()
        val firstFailStatus = vm.statusMessage.first { it != null }
        vm.busy.first { !it }
        assertEquals(R.string.g3_visit_pdf_link_failed, firstFailStatus)
        val pending = vm.pendingAttachment.value
        assertNotNull(pending)

        // Step 2: Retry fails at attachReportDocument -> still retains pending attachment & fails explicitly
        failLink = false
        failAttach = true
        vm.retryPendingAttachment()
        vm.busy.first { !it }
        assertEquals(R.string.g3_visit_pdf_link_failed, vm.statusMessage.value)
        assertNotNull(vm.pendingAttachment.value)

        // Step 3: Attach recovers -> retry finishes cleanly WITHOUT creating a duplicate C01 document
        failAttach = false
        vm.retryPendingAttachment()
        val finalStatus = vm.statusMessage.first { it == R.string.g3_visit_pdf_saved }
        vm.busy.first { !it }
        assertEquals(R.string.g3_visit_pdf_saved, finalStatus)
        assertEquals(null, vm.pendingAttachment.value)
        val allDocs = profileDocs.documents(DocumentQuery(targetId = G3_DEMO_PROFILE, types = setOf(DocumentType.VISIT_REPORT_PDF))).getOrThrow()
        assertEquals(1, allDocs.size)
        assertTrue(visitRepo.getVisit(G3_DEMO_PROFILE, "visit-01").getOrThrow().savedReportDocIds.any { it.documentId == allDocs.single().documentId })
    }

    @Test
    fun assemblerAndVm_distinguishUnavailableSourcesFromEmptyRestrictPeriodKeepDraftOnErrorAndListPendingChecklist() = runTest(dispatcher) {
        val prevLocale = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("vi"))
        try {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val failingProfileRepo = object : ProfileRepository by profileDocs {
            override suspend fun profile(profileId: String): Result<Profile> =
                Result.failure(ContractError.Network("C01 offline"))
        }
        val failingTimeline = object : HealthTimelineQuery {
            override suspend fun healthTimeline(profileId: String, fromInclusiveEpochMillis: Long, untilExclusiveEpochMillis: Long): Result<HealthTimelineSnapshot> =
                Result.failure(ContractError.Retryable("C07 down"))
        }
        val partialAssembler = VisitReportAssembler(
            auth, access, failingProfileRepo, medicationApi, failingTimeline, careHandoffProvider,
            profileDocs, profileDocs, renderer, visitRepo, vaccinationQuery, dispatcher,
        )
        val visit = visitRepo.getVisit(G3_DEMO_PROFILE, "visit-01").getOrThrow()

        // Invalid periodDays rejected
        assertTrue(
            partialAssembler.buildBundle(G3_DEMO_PROFILE, visit, 10, setOf(VisitDataScope.MEDICATION), VisitGroup.entries.toSet(), emptySet())
                .exceptionOrNull() is ContractError.Conflict,
        )

        val bundle = partialAssembler.buildBundle(
            G3_DEMO_PROFILE,
            visit,
            14,
            setOf(VisitDataScope.PROFILE_CORE, VisitDataScope.HEALTH_TRACKING, VisitDataScope.MEDICATION),
            VisitGroup.entries.toSet(),
            emptySet(),
        ).getOrThrow()

        assertEquals(ScopeLoadStatus.UNAVAILABLE, bundle.scopeStates.single { it.scope == VisitDataScope.PROFILE_CORE }.status)
        assertEquals(ScopeLoadStatus.UNAVAILABLE, bundle.scopeStates.single { it.scope == VisitDataScope.HEALTH_TRACKING }.status)
        assertTrue(bundle.profileLoadFailed)

        // Default export blocked on unavailable scopes -> VM asks confirmation
        var failQuestionSave = true
        val guardVisits = object : VisitRepository by visitRepo {
            override suspend fun updatePreparation(profileId: String, visitId: String, baseRevision: Long, update: VisitPreparationUpdate): Result<VisitDetail> =
                if (failQuestionSave) Result.failure(ContractError.Network("Offline")) else visitRepo.updatePreparation(profileId, visitId, baseRevision, update)
        }
        val vm = VisitViewModel(guardVisits, failingTimeline, guardVisits, partialAssembler, null)
        vm.open(G3_DEMO_PROFILE, "visit-01")

        // Question draft preserved on failure, cleared only on success
        vm.onQuestionDraftChanged("Có cần nhịn ăn sáng không?")
        vm.addQuestion()
        assertEquals("Có cần nhịn ăn sáng không?", vm.questionDraft.value)
        failQuestionSave = false
        vm.addQuestion()
        assertEquals("", vm.questionDraft.value)

        // Export stops with confirmation prompt, then succeeds only on explicit confirmation with warning
        vm.generateAndSavePdf()
        val promptScopes = vm.unavailableConfirmScopes.first { it != null }
        vm.busy.first { !it }
        assertTrue(promptScopes?.containsAll(listOf(VisitDataScope.PROFILE_CORE, VisitDataScope.HEALTH_TRACKING)) == true)
        vm.confirmPartialPdfExport()
        val confirmedStatus = vm.statusMessage.first { it != null }
        vm.busy.first { !it }
        assertEquals(R.string.g3_visit_pdf_saved, confirmedStatus)

        val savedDoc = vm.bundle.first { (it?.savedDocuments?.size ?: 0) == 1 }!!.savedDocuments.single()
        val text = partialAssembler.readSavedDocumentBytes(savedDoc.documentId, savedDoc.revision).getOrThrow().toString(StandardCharsets.UTF_8)
        assertTrue(text.contains("Đã chuẩn bị="))
        assertTrue(text.contains("Cần hoàn tất (chưa xong)="))
        assertTrue(text.contains("Cảnh báo: Nguồn chưa tải được"))
        } finally {
            java.util.Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun reportFileStore_isolatesDuplicateShareFilenamesAndCleansUpOnSessionReset() = runTest(dispatcher) {
        val tempRoot: File = Files.createTempDirectory("g3-share-test").toFile()
        try {
            val store = G3ReportFileStore(
                cacheRoot = tempRoot,
                cleanup = cleanup,
                ioDispatcher = dispatcher,
                uriResolver = { f -> android.net.Uri.EMPTY },
            )
            val f1 = store.writeShareTargetFile("visit-01-v1.pdf", "FIRST".toByteArray())
            val f2 = store.writeShareTargetFile("visit-01-v1.pdf", "SECOND".toByteArray())

            assertFalse(f1.absolutePath == f2.absolutePath)
            assertEquals("visit-01-v1.pdf", f1.name)
            assertEquals("visit-01-v1.pdf", f2.name)
            assertEquals("FIRST", f1.readText())
            assertEquals("SECOND", f2.readText())

            store.clearShareCache()
            assertFalse(f1.exists())
            assertFalse(f2.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun toShortReportRequest_usesEnglishLabelsInEnglishLocale() = runTest(dispatcher) {
        val prevLocale = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.ENGLISH)
            auth.signInDemo(CareRole.OWNER).getOrThrow()
            val visit = visitRepo.getVisit(G3_DEMO_PROFILE, "visit-01").getOrThrow()
            val bundle = assembler.buildBundle(
                profileId = G3_DEMO_PROFILE,
                visit = visit,
                periodDays = 14,
                selectedScopes = setOf(VisitDataScope.PROFILE_CORE, VisitDataScope.VACCINATION),
                selectedHealthGroups = VisitGroup.entries.toSet(),
                excludedItemIds = emptySet(),
            ).getOrThrow()

            val req = assembler.toShortReportRequest(bundle, now)
            assertTrue(req.title.startsWith("Visit Preparation Report"))
            assertTrue(req.subtitle.orEmpty().startsWith("Profile:"))
            assertTrue(req.disclaimerText.orEmpty().contains("Private Notes (C16)"))
            assertEquals("1. Visit Details & Preparation", req.sections.first().heading)
            assertTrue(req.sections.first().lines.any { it.label == "Visit" })
            assertTrue(req.sections.first().lines.any { it.label == "Date" })
            assertTrue(req.sections.drop(1).all { it.emptyPlaceholder == "No data or excluded by user." })
            // No leftover Vietnamese strings in report metadata/headings (profile displayName is user data)
            assertFalse(req.title.contains("Báo cáo"))
            assertFalse(req.subtitle.orEmpty().startsWith("Hồ sơ:"))
            val allLines = req.sections.flatMap { it.lines }
            assertTrue(allLines.any { it.label == "Profile name" })
            assertFalse(allLines.any { it.label == "Họ tên hồ sơ" })
            assertFalse(allLines.any { it.value.contains("Năm sinh") })
            assertFalse(allLines.any { it.value.contains("Chưa ghi hướng dẫn liều") })
        } finally {
            java.util.Locale.setDefault(prevLocale)
        }
    }
}
