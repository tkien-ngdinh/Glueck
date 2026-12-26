package com.glueck.app.features.g5_experience_location.ui.emergency

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import com.glueck.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Localized strings used when building the C12 compact emergency card preview and PDF report.
 * Resolved dynamically at export time so VI/EN switches apply immediately.
 */
data class EmergencyCardPdfCopy(
    val fullNameLabel: String,
    val bloodTypeLabel: String,
    val allergyLabel: String,
    val conditionLabel: String,
    val medicationLabel: String,
    val medicationItemLabel: String,
    val vitalLabel: String,
    val vitalItemLabel: String,
    val contactLabel: String,
    val contactFallbackRelation: String,
    val sectionCoreHeading: String,
    val emptyAllergyPlaceholder: String,
    val sectionMedsHeading: String,
    val emptyMedsPlaceholder: String,
    val sectionVitalsHeading: String,
    val sectionIceHeading: String,
    val emptyIcePlaceholder: String,
    val reportTitle: String,
    val subtitleMinimal: (String) -> String,
    val subtitleWithBloodType: (String, String) -> String,
    val staleWarningText: String,
    val previewSubtitleMinimal: String,
    val previewSubtitleCompact: String,
)

interface EmergencyCardPdfStrings {
    fun copy(): EmergencyCardPdfCopy

    companion object {
        fun forLocale(locale: Locale = Locale.getDefault()): EmergencyCardPdfCopy =
            if (locale.language == "en") {
                EmergencyCardPdfCopy(
                    fullNameLabel = "Full name",
                    bloodTypeLabel = "Blood type",
                    allergyLabel = "Allergies",
                    conditionLabel = "Conditions",
                    medicationLabel = "Active medications",
                    medicationItemLabel = "Medication",
                    vitalLabel = "Latest reading",
                    vitalItemLabel = "Reading",
                    contactLabel = "Emergency contact",
                    contactFallbackRelation = "Contact",
                    sectionCoreHeading = "Profile & allergies",
                    emptyAllergyPlaceholder = "No allergies recorded (does not mean none exist).",
                    sectionMedsHeading = "Active medications",
                    emptyMedsPlaceholder = "No confirmed active medications.",
                    sectionVitalsHeading = "Latest health reading",
                    sectionIceHeading = "Emergency contacts (ICE)",
                    emptyIcePlaceholder = "No emergency contacts recorded.",
                    reportTitle = "Emergency Information Card (ICE)",
                    subtitleMinimal = { name -> "$name · Minimal share" },
                    subtitleWithBloodType = { name, blood -> "$name · Blood type $blood" },
                    staleWarningText = "Source data has changed or is outdated — review before use.",
                    previewSubtitleMinimal = "Minimal share (PDF)",
                    previewSubtitleCompact = "Compact emergency card (PDF)",
                )
            } else {
                EmergencyCardPdfCopy(
                    fullNameLabel = "Họ tên",
                    bloodTypeLabel = "Nhóm máu",
                    allergyLabel = "Dị ứng",
                    conditionLabel = "Bệnh nền",
                    medicationLabel = "Thuốc đang dùng",
                    medicationItemLabel = "Thuốc",
                    vitalLabel = "Chỉ số gần nhất",
                    vitalItemLabel = "Chỉ số",
                    contactLabel = "Liên hệ khẩn cấp",
                    contactFallbackRelation = "Liên hệ",
                    sectionCoreHeading = "Thông tin hồ sơ & dị ứng",
                    emptyAllergyPlaceholder = "Chưa khai báo dị ứng (không có nghĩa là không có).",
                    sectionMedsHeading = "Thuốc đang sử dụng",
                    emptyMedsPlaceholder = "Chưa có thuốc đang dùng được xác nhận.",
                    sectionVitalsHeading = "Chỉ số gần nhất",
                    sectionIceHeading = "Liên hệ khẩn cấp (ICE)",
                    emptyIcePlaceholder = "Chưa khai báo đầu mối liên hệ khẩn cấp.",
                    reportTitle = "Thẻ thông tin khẩn cấp (ICE)",
                    subtitleMinimal = { name -> "$name · Bản chia sẻ tối thiểu" },
                    subtitleWithBloodType = { name, blood -> "$name · Nhóm máu $blood" },
                    staleWarningText = "Nguồn dữ liệu đã thay đổi hoặc cũ — cần rà lại trước khi sử dụng.",
                    previewSubtitleMinimal = "Bản chia sẻ tối thiểu (PDF)",
                    previewSubtitleCompact = "Bản ngắn thẻ khẩn cấp (PDF)",
                )
            }
    }
}

@Singleton
class AndroidEmergencyCardPdfStrings @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : EmergencyCardPdfStrings {

    override fun copy(): EmergencyCardPdfCopy {
        val resCtx = localizedContext()
        return EmergencyCardPdfCopy(
            fullNameLabel = resCtx.getString(R.string.g5_s12_pdf_full_name_label),
            bloodTypeLabel = resCtx.getString(R.string.g5_s12_pdf_blood_type_label),
            allergyLabel = resCtx.getString(R.string.g5_s12_pdf_allergy_label),
            conditionLabel = resCtx.getString(R.string.g5_s12_pdf_condition_label),
            medicationLabel = resCtx.getString(R.string.g5_s12_pdf_medication_label),
            medicationItemLabel = resCtx.getString(R.string.g5_s12_pdf_medication_item_label),
            vitalLabel = resCtx.getString(R.string.g5_s12_pdf_vital_label),
            vitalItemLabel = resCtx.getString(R.string.g5_s12_pdf_vital_item_label),
            contactLabel = resCtx.getString(R.string.g5_s12_pdf_contact_label),
            contactFallbackRelation = resCtx.getString(R.string.g5_s12_pdf_contact_fallback_relation),
            sectionCoreHeading = resCtx.getString(R.string.g5_s12_pdf_section_core),
            emptyAllergyPlaceholder = resCtx.getString(R.string.g5_s12_pdf_empty_allergy),
            sectionMedsHeading = resCtx.getString(R.string.g5_s12_pdf_section_meds),
            emptyMedsPlaceholder = resCtx.getString(R.string.g5_s12_pdf_empty_meds),
            sectionVitalsHeading = resCtx.getString(R.string.g5_s12_pdf_section_vitals),
            sectionIceHeading = resCtx.getString(R.string.g5_s12_pdf_section_ice),
            emptyIcePlaceholder = resCtx.getString(R.string.g5_s12_pdf_empty_ice),
            reportTitle = resCtx.getString(R.string.g5_s12_pdf_title),
            subtitleMinimal = { name -> resCtx.getString(R.string.g5_s12_pdf_subtitle_minimal, name) },
            subtitleWithBloodType = { name, blood ->
                resCtx.getString(R.string.g5_s12_pdf_subtitle_blood_type, name, blood)
            },
            staleWarningText = resCtx.getString(R.string.g5_s12_pdf_stale_warning),
            previewSubtitleMinimal = resCtx.getString(R.string.g5_s12_pdf_preview_subtitle_minimal),
            previewSubtitleCompact = resCtx.getString(R.string.g5_s12_pdf_preview_subtitle_compact),
        )
    }

    private fun localizedContext(): Context {
        val appLocale = AppCompatDelegate.getApplicationLocales().get(0) ?: return context
        val config = Configuration(context.resources.configuration).apply {
            setLocale(appLocale)
        }
        return context.createConfigurationContext(config)
    }
}
