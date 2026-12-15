package com.glueck.app.features.g2_medication.ui

import com.glueck.app.features.g2_medication.data.ImportKind
import com.glueck.app.features.g2_medication.data.sha256Hex

internal enum class C03ReviewStatus { REVIEW, SKIPPED, CONFIRMED }

internal data class C03Line(
    val number: Int,
    val originalText: String,
    val text: String = originalText,
    val status: C03ReviewStatus = C03ReviewStatus.REVIEW,
) {
    val id get() = "line-$number"
}

internal fun c03Lines(readings: List<String>): List<C03Line> =
    readings.asSequence().map(String::trim).filter(String::isNotEmpty).take(50)
        .mapIndexed { index, text -> C03Line(index + 1, text) }.toList()

private val linePrefix = Regex("""^\s*\d{1,2}[.)]\s+""")
private val purchaseSuffix = Regex("""\s+(?:×\s*|x\s+)\d+(?:[.,]\d+)?(?:\s+(?:hộp|vỉ|chai|ống|gói|box(?:es)?|packs?|bottles?))?\s*$""", RegexOption.IGNORE_CASE)

/** Keeps the source verbatim and only removes obvious layout markers from the search query. */
internal fun c03Query(text: String): String = text.trim().replaceFirst(linePrefix, "")
    .replaceFirst(purchaseSuffix, "").trim()

internal fun c03PhotoRequest(profileId: String, kind: ImportKind, fingerprint: String): String =
    "photo-" + sha256Hex("$profileId\u0000${kind.name}\u0000$fingerprint".toByteArray())
