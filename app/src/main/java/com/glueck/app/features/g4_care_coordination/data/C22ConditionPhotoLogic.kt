package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.contracts.ContractError

/**
 * Pure validation and formatting helpers for C22 shared care asset selection and
 * `ConditionReport` photo attachments (#132).
 */
object C22ConditionPhotoLogic {

    /** Maximum photo size accepted by the Render Supabase Storage proxy (5 MiB). */
    const val MAX_PHOTO_BYTES = 5 * 1024 * 1024

    val ALLOWED_IMAGE_MIME_TYPES: Set<String> = setOf(
        "image/jpeg",
        "image/png",
        "image/webp",
    )

    /**
     * Validates raw image bytes and MIME type before uploading via C01 `DocumentRepository`.
     *
     * @param bytes Encoded image bytes.
     * @param mimeType Declared image MIME type.
     * @return [Result.success] with normalized lowercase MIME type, or [Result.failure] with
     * [ContractError.Forbidden] when invalid.
     */
    fun validatePhotoPayload(bytes: ByteArray, mimeType: String): Result<String> {
        if (bytes.isEmpty()) {
            return Result.failure(ContractError.Forbidden("Condition photo must not be empty"))
        }
        if (bytes.size > MAX_PHOTO_BYTES) {
            return Result.failure(ContractError.Forbidden("Condition photo exceeds 5 MB limit"))
        }
        val normalizedMime = mimeType.trim().lowercase()
        if (normalizedMime !in ALLOWED_IMAGE_MIME_TYPES) {
            return Result.failure(ContractError.Forbidden("Unsupported condition photo MIME type: $mimeType"))
        }
        return Result.success(normalizedMime)
    }

    /**
     * Extracts a compact equipment code suffix from [qrCode] (e.g. `"GLUECK-ASSET-BP01"` -> `"BP01"`).
     */
    fun shortAssetCode(qrCode: String): String {
        val cleaned = qrCode.trim()
        if (cleaned.isEmpty()) return "—"
        return cleaned.substringAfterLast('-').ifBlank { cleaned }
    }

    /**
     * Formats a concise selector chip label combining equipment name and short code
     * (e.g. `"Omron HEM-7120"` + `"GLUECK-ASSET-BP01"` -> `"Omron · BP01"`).
     */
    fun chipLabel(asset: CareAssetItem): String {
        val shortCode = shortAssetCode(asset.qrCode)
        val firstWord = asset.name.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        return if (firstWord.isNotEmpty() && !firstWord.equals(shortCode, ignoreCase = true)) {
            "$firstWord · $shortCode"
        } else {
            shortCode
        }
    }

    /**
     * Resolves a real dynamic custody/borrow record label for [asset] without hardcoded placeholders.
     */
    fun borrowRecordDisplay(asset: CareAssetItem): String {
        asset.activeCustodyRecordId?.takeIf { it.isNotBlank() }?.let { return it }
        asset.reservations.lastOrNull()?.let { slot ->
            return "${slot.reservationId.uppercase()} (${slot.windowLabel()})"
        }
        asset.conditionReports.lastOrNull()?.let { report ->
            return report.reportId.uppercase()
        }
        return asset.assetId.uppercase()
    }

    /**
     * Builds a deterministic-safe opaque document ID for C01 `DocumentRepository` (`SHARED_ASSETS`).
     */
    fun buildConditionPhotoDocumentId(assetId: String, phase: ConditionReportPhase, suffix: String): String {
        val safeAsset = assetId.replace(Regex("[^A-Za-z0-9._:-]"), "_").take(32).ifBlank { "asset" }
        val phaseTag = if (phase == ConditionReportPhase.CHECK_IN) "in" else "ret"
        val safeSuffix = suffix.replace(Regex("[^A-Za-z0-9._:-]"), "").take(24).ifBlank { "0" }
        return "c22-$safeAsset-$phaseTag-$safeSuffix"
    }
}
