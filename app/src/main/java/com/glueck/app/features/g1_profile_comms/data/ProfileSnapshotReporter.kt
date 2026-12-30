package com.glueck.app.features.g1_profile_comms.data

import android.content.Context
import com.glueck.app.R
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.ShortReportLine
import com.glueck.app.core.contracts.ShortReportPurpose
import com.glueck.app.core.contracts.ShortReportRenderer
import com.glueck.app.core.contracts.ShortReportRequest
import com.glueck.app.core.contracts.ShortReportSection
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import javax.inject.Inject

/** Texts of the summary PDF, in the app's language. */
data class ProfileSnapshotLabels(
    val title: String,
    val profileHeading: String,
    val name: String,
    val birthYear: String,
    val historyEmpty: String,
    val declared: String,
    val fromDocument: String,
    val medicationHeading: String,
    val medicationEmpty: String,
    val medicationUnavailable: String,
    val noDose: String,
    val kinds: Map<HealthHistoryKind, String>,
)

fun interface ProfileSnapshotLabelSource {
    fun labels(nowEpochMillis: Long): ProfileSnapshotLabels
}

class AndroidProfileSnapshotLabelSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ProfileSnapshotLabelSource {
    override fun labels(nowEpochMillis: Long) = ProfileSnapshotLabels(
        title = context.getString(
            R.string.g1_s19_summary_title,
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(nowEpochMillis)),
        ),
        profileHeading = context.getString(R.string.g1_s19_summary_profile),
        name = context.getString(R.string.g1_s19_summary_name),
        birthYear = context.getString(R.string.g1_s19_summary_birth_year),
        historyEmpty = context.getString(R.string.g1_s19_summary_history_empty),
        declared = context.getString(R.string.g1_s19_summary_declared),
        fromDocument = context.getString(R.string.g1_s19_summary_from_document),
        medicationHeading = context.getString(R.string.g1_s19_summary_meds),
        medicationEmpty = context.getString(R.string.g1_s19_summary_meds_empty),
        medicationUnavailable = context.getString(R.string.g1_s19_summary_meds_unavailable),
        noDose = context.getString(R.string.g1_s19_summary_no_dose),
        kinds = mapOf(
            HealthHistoryKind.ALLERGY to context.getString(R.string.g1_kind_allergy),
            HealthHistoryKind.CONDITION to context.getString(R.string.g1_kind_condition),
            HealthHistoryKind.SURGERY to context.getString(R.string.g1_kind_surgery),
            HealthHistoryKind.FAMILY_HISTORY to context.getString(R.string.g1_kind_family),
            HealthHistoryKind.OTHER to context.getString(R.string.g1_kind_other),
        ),
    )
}

/** A rendered summary that is not stored yet. Saving the same one again never makes a second document. */
class ProfileSnapshot(internal val request: NewDocument, internal val bytes: ByteArray) {
    val profileId: String get() = request.targetId
    val documentId: String get() = request.documentId
}

/**
 * C19: turns the current profile into a PDF through the shared [ShortReportRenderer] and stores it as
 * a normal C01 document, so an offline pack treats it like any other file.
 *
 * It reads the declared profile, active health history and current medicines only. Private notes (C16),
 * chats, calls and location (C24) have no path into it. It is stored under VISITS_REPORTS, the scope
 * whose EXPORT_REPORT right the renderer checks.
 */
class ProfileSnapshotReporter internal constructor(
    private val profiles: ProfileRepository,
    private val medications: MedicationSummaryProvider,
    private val renderer: ShortReportRenderer,
    private val documents: DocumentRepository,
    private val labelSource: ProfileSnapshotLabelSource,
    private val clock: () -> Long,
) {
    @Inject
    constructor(
        profiles: ProfileRepository,
        medications: MedicationSummaryProvider,
        renderer: ShortReportRenderer,
        documents: DocumentRepository,
        labelSource: ProfileSnapshotLabelSource,
    ) : this(profiles, medications, renderer, documents, labelSource, System::currentTimeMillis)

    suspend fun render(profileId: String): Result<ProfileSnapshot> {
        val profile = profiles.profile(profileId).getOrElse { return Result.failure(it) }
        val history = profiles.healthHistory(profileId).getOrElse { return Result.failure(it) }
        // The pack is still useful without medicines, but it must say they are missing, not that there are none.
        val medicines = medications.currentMedications(profileId).getOrNull()
        val now = clock()
        val labels = labelSource.labels(now)

        val core = buildList {
            add(coreLine(labels.name, profile.displayName))
            profile.birthYear?.let { add(coreLine(labels.birthYear, it.toString())) }
            val active = history.filter { it.draft.isActive }
            active.forEach {
                val source = if (it.draft.sourceKind == RecordSourceKind.FROM_DOCUMENT) labels.fromDocument else labels.declared
                add(coreLine(labels.kinds.getValue(it.draft.kind), it.draft.text, source))
            }
            if (active.isEmpty()) add(coreLine(labels.kinds.getValue(HealthHistoryKind.ALLERGY), labels.historyEmpty))
        }
        val medication = medicines?.items.orEmpty().map {
            ShortReportLine(
                label = listOfNotNull(it.product.displayName, it.product.strengthText).joinToString(" "),
                value = it.doseText ?: labels.noDose,
                sourceScope = CareScope.MEDICATION,
            )
        }
        val report = renderer.renderCompactPdf(
            ShortReportRequest(
                profileId = profileId,
                purpose = ShortReportPurpose.VISIT_SUMMARY,
                title = labels.title,
                generatedAtEpochMillis = now,
                sections = listOf(
                    ShortReportSection(labels.profileHeading, core, CareScope.PROFILE_CORE),
                    ShortReportSection(
                        labels.medicationHeading, medication, CareScope.MEDICATION,
                        if (medicines == null) labels.medicationUnavailable else labels.medicationEmpty,
                    ),
                ),
                sourceRefs = listOf("C01 rev ${profile.revision}"),
            ),
        ).getOrElse { return Result.failure(it) }

        return Result.success(
            ProfileSnapshot(
                NewDocument(
                    documentId = "doc-${UUID.randomUUID()}",
                    targetId = profileId,
                    scope = CareScope.VISITS_REPORTS,
                    type = DocumentType.VISIT_REPORT_PDF,
                    title = labels.title,
                    mimeType = report.mimeType,
                ),
                report.pdfBytes,
            ),
        )
    }

    suspend fun save(snapshot: ProfileSnapshot): Result<MedicalDocument> =
        documents.addDocument(snapshot.request) { snapshot.bytes.inputStream() }

    private fun coreLine(label: String, value: String, source: String? = null) =
        ShortReportLine(label, value, source, CareScope.PROFILE_CORE)
}
