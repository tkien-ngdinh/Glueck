package com.glueck.app.features.g3_tracking_chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.ShortReportLine
import com.glueck.app.core.contracts.ShortReportPurpose
import com.glueck.app.core.contracts.ShortReportRequest
import com.glueck.app.core.contracts.ShortReportSection
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi
import com.glueck.app.features.g2_medication.data.demoMedicationFixtures
import com.glueck.app.features.g3_tracking_chat.data.AndroidPdfByteEncoder
import com.glueck.app.features.g3_tracking_chat.data.FakeCareHandoffSummaryProvider
import com.glueck.app.features.g3_tracking_chat.data.FakeG3HealthReadApi
import com.glueck.app.features.g3_tracking_chat.data.FakeVisitRepository
import com.glueck.app.features.g3_tracking_chat.data.G3ShortReportRenderer
import com.glueck.app.features.g3_tracking_chat.data.G3_DEMO_PROFILE
import com.glueck.app.features.g3_tracking_chat.data.VisitDataScope
import com.glueck.app.features.g3_tracking_chat.data.VisitGroup
import com.glueck.app.features.g3_tracking_chat.data.VisitReportAssembler
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class C06PdfInstrumentedTest {

    @Test
    fun androidPdfDocument_generatesValidVisitAndEmergencyPdfAndSavesToDocumentRepository() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = 1_797_408_000_000L
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val access = FakeAccessChecker(clock = { now })
        val channels = FakeChannelAccessChecker()
        val profileDocs = FakeProfileDocumentStore(auth, access, channels, cleanup, { now }, seedDefaults = true)
        val medicationApi = FakeG2MedicationReadApi(auth, demoMedicationFixtures(now), { now })
        val healthReadApi = FakeG3HealthReadApi(auth, access, now)
        val visitRepo = FakeVisitRepository(auth, access, { now })
        val careProvider = FakeCareHandoffSummaryProvider(auth, access)
        val encoder = AndroidPdfByteEncoder()
        val renderer = G3ShortReportRenderer(auth, access, encoder, Dispatchers.IO)
        val vaccinationQuery = object : com.glueck.app.core.contracts.VaccinationScheduleQuery {
            override suspend fun doses(profileId: String) = Result.success(
                com.glueck.app.core.contracts.VaccinationDoseSnapshot(
                    profileId = profileId,
                    items = listOf(
                        com.glueck.app.core.contracts.VaccinationDose(
                            doseId = "dose-1",
                            name = "Cúm mùa",
                            status = com.glueck.app.core.contracts.VaccinationDoseStatus.COMPLETED,
                            appointmentAtEpochMillis = null,
                            performedAtEpochMillis = now - 86_400_000L,
                            lotText = "LOT-A1",
                            hasCertificate = true,
                            duplicateReviewPending = false,
                            version = 1L,
                        ),
                    ),
                ),
            )
        }
        val assembler = VisitReportAssembler(
            authRepository = auth,
            accessChecker = access,
            profileRepository = profileDocs,
            medicationProvider = medicationApi,
            healthTimelineQuery = healthReadApi,
            careHandoffProvider = careProvider,
            documentRepository = profileDocs,
            timelineAdapter = profileDocs,
            shortReportRenderer = renderer,
            visitRepository = visitRepo,
            vaccinationQuery = vaccinationQuery,
            ioDispatcher = Dispatchers.IO,
        )

        auth.signInDemo(CareRole.OWNER).getOrThrow()

        // 1. C06 Visit PDF end-to-end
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
        val exported = assembler.exportAndSavePdf(bundle, now).getOrThrow()
        assertEquals(DocumentType.VISIT_REPORT_PDF, exported.document.type)
        assertEquals(CareScope.VISITS_REPORTS, exported.document.scope)

        val reopenedBytes = assembler.readSavedDocumentBytes(
            exported.document.documentId,
            exported.document.revision,
        ).getOrThrow()
        assertTrue(reopenedBytes.contentEquals(exported.report.pdfBytes))
        assertPdfValidAndRender(context, reopenedBytes, "c06_visit_demo.pdf", "c06_visit_demo_p1.png")

        // 2. C12 Emergency Card Short PDF via shared ShortReportRenderer
        val iceReq = ShortReportRequest(
            profileId = G3_DEMO_PROFILE,
            purpose = ShortReportPurpose.EMERGENCY_CARD,
            title = "Thẻ thông tin khẩn cấp (ICE)",
            subtitle = "Hồ sơ demo · Nhóm máu O+",
            generatedAtEpochMillis = now,
            reviewedAtEpochMillis = now - 3_600_000L,
            isStaleSource = false,
            sections = listOf(
                ShortReportSection(
                    heading = "Dị ứng đã biết",
                    scope = CareScope.PROFILE_CORE,
                    lines = listOf(ShortReportLine("Dị ứng", "Penicillin (dữ liệu mẫu)", sourceScope = CareScope.PROFILE_CORE)),
                ),
                ShortReportSection(
                    heading = "Thuốc đang sử dụng",
                    scope = CareScope.MEDICATION,
                    lines = listOf(ShortReportLine("Metformin 500mg", "1 viên sau ăn sáng", sourceScope = CareScope.MEDICATION)),
                ),
                ShortReportSection(
                    heading = "Liên hệ khẩn cấp",
                    scope = CareScope.EMERGENCY_CARD,
                    lines = listOf(ShortReportLine("Chị Mai (Con gái)", "0903 000 111 (mẫu)", sourceScope = CareScope.EMERGENCY_CARD)),
                ),
            ),
            sourceRefs = listOf("ICE-reviewed:${now - 3_600_000L}"),
        )
        val icePdf = renderer.renderCompactPdf(iceReq).getOrThrow()
        assertPdfValidAndRender(context, icePdf.pdfBytes, "c12_ice_demo.pdf", "c12_ice_demo_p1.png")
    }

    private fun assertPdfValidAndRender(context: Context, pdfBytes: ByteArray, pdfName: String, pngName: String) {
        val header = String(pdfBytes.copyOfRange(0, minOf(5, pdfBytes.size)))
        assertEquals("%PDF-", header)
        val outDir = File(context.filesDir, "issue76-demo").apply { mkdirs() }
        val pdfFile = File(outDir, pdfName).apply { writeBytes(pdfBytes) }
        val pngFile = File(outDir, pngName)
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdfRenderer ->
                assertTrue(pdfRenderer.pageCount >= 1)
                pdfRenderer.openPage(0).use { page ->
                    val width = 1080
                    val height = (width.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    FileOutputStream(pngFile).use { stream ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                    bitmap.recycle()
                }
            }
        }
        assertTrue(pngFile.exists() && pngFile.length() > 1000L)
    }
}
