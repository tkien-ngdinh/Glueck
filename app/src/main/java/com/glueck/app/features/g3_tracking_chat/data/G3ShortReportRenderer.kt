package com.glueck.app.features.g3_tracking_chat.data

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.RenderedPdfReport
import com.glueck.app.core.contracts.ShortReportLine
import com.glueck.app.core.contracts.ShortReportRequest
import com.glueck.app.core.contracts.ShortReportRenderer
import com.glueck.app.core.contracts.ShortReportSection
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class G3IoDispatcher

internal data class EncodedPdfResult(
    val bytes: ByteArray,
    val pageCount: Int,
)

internal fun interface PdfByteEncoder {
    fun encode(request: ShortReportRequest): EncodedPdfResult
}

@Singleton
internal class AndroidPdfByteEncoder @Inject constructor() : PdfByteEncoder {
    override fun encode(request: ShortReportRequest): EncodedPdfResult {
        val document = PdfDocument()
        return try {
            val pageWidth = 595
            val pageHeight = 842
            val margin = 42f
            val contentWidth = pageWidth - margin * 2
            val footerY = pageHeight - 28f
            val maxContentY = footerY - 24f

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(16, 42, 67)
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(14, 107, 100)
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(34, 41, 47)
                textSize = 11f
                typeface = Typeface.DEFAULT
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(96, 111, 123)
                textSize = 9.5f
                typeface = Typeface.DEFAULT
            }
            val warningPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(166, 68, 22)
                textSize = 10.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val rulePaint = Paint().apply {
                color = Color.rgb(214, 222, 228)
                strokeWidth = 1f
            }

            var pageNumber = 1
            var currentPage = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            var canvas = currentPage.canvas
            var y = margin

            val isEnglish = Locale.getDefault().language.equals("en", ignoreCase = true)
            fun flipPage() {
                val pageFooter = if (isEnglish) "Glueck · Page $pageNumber" else "Glueck · Trang $pageNumber"
                canvas.drawText(pageFooter, margin, footerY, mutedPaint)
                document.finishPage(currentPage)
                pageNumber += 1
                currentPage = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = currentPage.canvas
                y = margin
            }

            fun ensureSpace(heightNeeded: Float) {
                if (y + heightNeeded > maxContentY) {
                    flipPage()
                }
            }

            fun drawWrapped(text: String, paint: Paint, x: Float = margin, width: Float = contentWidth, lineGap: Float = 5f) {
                val lines = wrapText(text, paint, width)
                val lineHeight = paint.textSize + lineGap
                for (line in lines) {
                    ensureSpace(lineHeight)
                    canvas.drawText(line, x, y + paint.textSize, paint)
                    y += lineHeight
                }
            }

            drawWrapped(request.title, titlePaint, lineGap = 6f)
            request.subtitle?.takeIf { it.isNotBlank() }?.let { drawWrapped(it, bodyPaint) }
            val generatedText = if (isEnglish) {
                "Generated: ${formatUtcDateTime(request.generatedAtEpochMillis)}"
            } else {
                "Ngày tạo: ${formatUtcDateTime(request.generatedAtEpochMillis)}"
            }
            val reviewedText = request.reviewedAtEpochMillis?.let {
                if (isEnglish) " · Source reviewed: ${formatUtcDateTime(it)}" else " · Rà soát nguồn: ${formatUtcDateTime(it)}"
            }.orEmpty()
            drawWrapped("$generatedText$reviewedText", mutedPaint)

            val scopeNames = request.sections.mapNotNull { it.scope?.name }.distinct().ifEmpty {
                listOf(request.purpose.requiredScope.name)
            }
            val scopeLine = if (isEnglish) {
                "Scopes: ${scopeNames.joinToString(", ")} · Excludes Private Notes (C16)"
            } else {
                "Phạm vi: ${scopeNames.joinToString(", ")} · Không bao gồm Ghi chú riêng (C16)"
            }
            drawWrapped(scopeLine, mutedPaint)

            if (request.isStaleSource) {
                val warning = request.staleWarningText?.takeIf { it.isNotBlank() }
                    ?: if (isEnglish) "Warning: Source data is stale; review before relying on it." else "Cảnh báo: Nguồn dữ liệu đã cũ, cần rà soát lại trước khi áp dụng."
                y += 4f
                drawWrapped(warning, warningPaint)
            }

            val disclaimer = request.disclaimerText?.takeIf { it.isNotBlank() }
                ?: if (isEnglish) "Notice: User-provided summary only; does not diagnose or replace medical advice." else "Lưu ý: Tài liệu tổng hợp thông tin người dùng cung cấp; không chẩn đoán hay thay thế tư vấn y tế."
            drawWrapped(disclaimer, mutedPaint)

            y += 6f
            ensureSpace(8f)
            canvas.drawLine(margin, y, pageWidth - margin, y, rulePaint)
            y += 12f

            for (section in request.sections) {
                ensureSpace(headingPaint.textSize + 24f)
                drawWrapped(section.heading, headingPaint, lineGap = 4f)
                if (section.lines.isEmpty()) {
                    val emptyText = section.emptyPlaceholder?.takeIf { it.isNotBlank() }
                        ?: if (isEnglish) "No data in the selected scope." else "Không có dữ liệu trong phạm vi đã chọn."
                    drawWrapped("• $emptyText", mutedPaint, x = margin + 8f, width = contentWidth - 8f)
                } else {
                    for (line in section.lines) {
                        val suffix = line.sourceNote?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                        drawWrapped("• ${line.label}: ${line.value}$suffix", bodyPaint, x = margin + 8f, width = contentWidth - 8f)
                    }
                }
                y += 8f
            }

            if (request.sourceRefs.isNotEmpty()) {
                ensureSpace(24f)
                canvas.drawLine(margin, y, pageWidth - margin, y, rulePaint)
                y += 10f
                val refPrefix = if (isEnglish) "References:" else "Nguồn tham chiếu:"
                drawWrapped("$refPrefix ${request.sourceRefs.joinToString(" | ")}", mutedPaint)
            }

            val finalFooter = if (isEnglish) "Glueck · Page $pageNumber" else "Glueck · Trang $pageNumber"
            canvas.drawText(finalFooter, margin, footerY, mutedPaint)
            document.finishPage(currentPage)

            val out = ByteArrayOutputStream()
            document.writeTo(out)
            EncodedPdfResult(out.toByteArray(), pageNumber)
        } finally {
            document.close()
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        for (paragraph in text.split('\n')) {
            val words = paragraph.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                result += ""
                continue
            }
            var current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = StringBuilder(candidate)
                } else {
                    if (current.isNotEmpty()) {
                        result += current.toString()
                    }
                    if (paint.measureText(word) <= maxWidth) {
                        current = StringBuilder(word)
                    } else {
                        // Break long token safely
                        var chunk = StringBuilder()
                        for (ch in word) {
                            val next = chunk.toString() + ch
                            if (paint.measureText(next) <= maxWidth) {
                                chunk.append(ch)
                            } else {
                                if (chunk.isNotEmpty()) result += chunk.toString()
                                chunk = StringBuilder().append(ch)
                            }
                        }
                        current = chunk
                    }
                }
            }
            if (current.isNotEmpty()) result += current.toString()
        }
        return result
    }

    private fun formatUtcDateTime(epochMillis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(epochMillis))
}

@Singleton
internal class G3ShortReportRenderer @Inject constructor(
    private val authRepository: AuthRepository,
    private val accessChecker: AccessChecker,
    private val encoder: PdfByteEncoder,
    @G3IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ShortReportRenderer {

    override suspend fun renderCompactPdf(request: ShortReportRequest): Result<RenderedPdfReport> = g3Result {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) throw ContractError.Unauthenticated()
        if (request.profileId.isBlank()) throw ContractError.Conflict(message = "Blank profile ID")
        if (session.activeProfileId != request.profileId) throw ContractError.Forbidden()
        if (request.title.isBlank() || request.sections.isEmpty()) {
            throw ContractError.Conflict(message = "Report title and sections must not be empty")
        }

        val verifiedSections = validateAndSanitizeSections(request)
        val distinctSectionScopes = verifiedSections.mapNotNull { it.scope }.distinct()
        verifyPermissions(
            actorId = session.uid,
            profileId = request.profileId,
            purposeScope = request.purpose.requiredScope,
            sectionScopes = distinctSectionScopes,
        )

        val sanitizedRequest = ShortReportRequest(
            profileId = request.profileId,
            purpose = request.purpose,
            title = request.title.trim(),
            subtitle = request.subtitle?.trim(),
            generatedAtEpochMillis = request.generatedAtEpochMillis,
            reviewedAtEpochMillis = request.reviewedAtEpochMillis,
            isStaleSource = request.isStaleSource,
            staleWarningText = request.staleWarningText?.trim(),
            disclaimerText = request.disclaimerText?.trim(),
            sections = verifiedSections,
            sourceRefs = request.sourceRefs
                .map { it.trim() }
                .filter { it.isNotEmpty() && !CONTAINS_PRIVATE_NOTE_MARKER.containsMatchIn(it) },
        )

        val currentBeforeEncode = authRepository.currentSession.value
        if (!currentBeforeEncode.isSignedIn || currentBeforeEncode.uid != session.uid ||
            currentBeforeEncode.activeProfileId != request.profileId
        ) {
            throw ContractError.Forbidden()
        }

        val encoded = withContext(ioDispatcher) { encoder.encode(sanitizedRequest) }
        if (encoded.bytes.isEmpty()) {
            throw ContractError.Retryable("Generated PDF is empty")
        }

        val currentAfterEncode = authRepository.currentSession.value
        if (!currentAfterEncode.isSignedIn || currentAfterEncode.uid != session.uid ||
            currentAfterEncode.activeProfileId != request.profileId
        ) {
            throw ContractError.Forbidden()
        }
        verifyPermissions(
            actorId = currentAfterEncode.uid,
            profileId = request.profileId,
            purposeScope = request.purpose.requiredScope,
            sectionScopes = distinctSectionScopes,
        )

        val prefix = request.purpose.name.lowercase(Locale.ROOT)
        val safeProfile = request.profileId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val fileName = "glueck-$prefix-$safeProfile-${request.generatedAtEpochMillis / 1000L}.pdf"

        RenderedPdfReport(
            fileName = fileName,
            mimeType = "application/pdf",
            pdfBytes = encoded.bytes,
            pageCount = encoded.pageCount,
            checksumSha256 = sha256Hex(encoded.bytes),
            generatedAtEpochMillis = request.generatedAtEpochMillis,
            includedScopes = (distinctSectionScopes + request.purpose.requiredScope).toSet(),
            excludedPrivateNotes = true,
        )
    }

    private suspend fun verifyPermissions(
        actorId: String,
        profileId: String,
        purposeScope: CareScope,
        sectionScopes: List<CareScope>,
    ) {
        accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = purposeScope,
            action = CareAction.EXPORT_REPORT,
        ).getOrThrow()

        for (scope in sectionScopes) {
            accessChecker.checkAccess(
                actorId = actorId,
                profileId = profileId,
                scope = scope,
                action = CareAction.READ,
            ).getOrThrow()
        }
    }

    private fun validateAndSanitizeSections(request: ShortReportRequest): List<ShortReportSection> =
        request.sections.map { section ->
            val scope = section.scope
                ?: throw ContractError.Conflict(message = "Section '${section.heading}' must declare a non-null CareScope")
            if (scope !in request.purpose.allowedSectionScopes) {
                throw ContractError.Conflict(
                    message = "Section scope ${scope.name} is not allowed for ${request.purpose.name}",
                )
            }
            if (CONTAINS_PRIVATE_NOTE_MARKER.containsMatchIn(section.heading)) {
                throw ContractError.Conflict(message = "Private notes (C16) cannot be exported in ShortReportSection")
            }
            val cleanLines = section.lines.map { line ->
                val declaredLineScope = line.sourceScope
                    ?: throw ContractError.Conflict(
                        message = "Line '${line.label}' must declare a non-null sourceScope matching section scope ${scope.name}",
                    )
                if (declaredLineScope != scope) {
                    throw ContractError.Conflict(
                        message = "Line '${line.label}' declares sourceScope=${declaredLineScope.name} contradicting section scope ${scope.name}",
                    )
                }
                val combined = "${line.label} ${line.value} ${line.sourceNote.orEmpty()}"
                if (CONTAINS_PRIVATE_NOTE_MARKER.containsMatchIn(combined)) {
                    throw ContractError.Conflict(message = "Private notes (C16) cannot be included in report lines")
                }
                val inferredNoteScope = inferScopeFromSourceNote(line.sourceNote)
                if (inferredNoteScope != null && inferredNoteScope != scope) {
                    throw ContractError.Conflict(
                        message = "Line sourceNote '${line.sourceNote}' maps to ${inferredNoteScope.name} instead of ${scope.name}",
                    )
                }
                ShortReportLine(
                    label = line.label.trim(),
                    value = line.value.trim(),
                    sourceNote = line.sourceNote?.trim()?.takeIf { it.isNotEmpty() },
                    sourceScope = scope,
                )
            }
            ShortReportSection(
                heading = section.heading.trim(),
                lines = cleanLines,
                scope = scope,
                emptyPlaceholder = section.emptyPlaceholder?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

    private fun inferScopeFromSourceNote(sourceNote: String?): CareScope? {
        val trimmed = sourceNote?.trim()?.uppercase(Locale.ROOT) ?: return null
        return when {
            trimmed.startsWith("C01") -> CareScope.PROFILE_CORE
            trimmed.startsWith("G2") || trimmed.startsWith("C04") -> CareScope.MEDICATION
            trimmed.startsWith("C07") -> CareScope.HEALTH_TRACKING
            trimmed.startsWith("C09") -> CareScope.CARE_TASKS_HANDOFF
            trimmed.startsWith("C06") -> CareScope.VISITS_REPORTS
            trimmed.startsWith("C12") -> CareScope.EMERGENCY_CARD
            else -> null
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        val CONTAINS_PRIVATE_NOTE_MARKER = Regex("\\b(private_note|private[_-]?notes|c16_private)\\b", RegexOption.IGNORE_CASE)
    }
}
