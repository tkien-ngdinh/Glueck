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
// Latin OCR often drops the accents of a unit: "vỉ" is read as "vi".
private const val COUNTED = """(\d+(?:[.,]\d+)?)"""
private val purchaseSuffix = Regex("""\s+(?:×\s*|x\s+)$COUNTED(?:\s+(h[ộo]p|v[ỉi]|chai|[ốo]ng|g[óo]i|box(?:es)?|packs?|bottles?))?\s*$""", RegexOption.IGNORE_CASE)

// Prescriptions write "SL: 14 viên". The label makes any unit safe, also one that OCR read without its accents.
private val quantitySuffix = Regex("""\s+(?:SL|S[ốoó]\s+l[ưu][ợoơ]ng)\s*[:.]?\s*$COUNTED(?:\s*(\p{L}{2,12}))?\s*$""", RegexOption.IGNORE_CASE)
private val strengthSuffix = Regex("""(?<![\p{L}\d.,])\d[\d.,]*\s?(?:mcg|µg|mg|g|ml|iu|ui|%)(?:\s?/\s?\d*[.,]?\d*\s?(?:ml|mg|g|l|viên|liều))?$""", RegexOption.IGNORE_CASE)

/** Keeps the source verbatim and only removes obvious layout markers from the search query. */
internal fun c03Query(text: String): String = text.trim().replaceFirst(linePrefix, "")
    .replaceFirst(quantitySuffix, "").replaceFirst(purchaseSuffix, "").trim()

/** What one printed line says. A field that the line does not show stays null; nothing is guessed or converted. */
internal data class C03Fields(val name: String, val strength: String?, val quantity: String?, val unit: String?)

internal fun c03Fields(text: String): C03Fields {
    val source = text.trim().replaceFirst(linePrefix, "")
    val counted = quantitySuffix.find(source) ?: purchaseSuffix.find(source)
    val product = c03Query(text)
    val strength = strengthSuffix.find(product)?.value
    return C03Fields(
        name = product.removeSuffix(strength.orEmpty()).trim(),
        strength = strength,
        quantity = counted?.groupValues?.get(1),
        unit = counted?.groupValues?.get(2)?.ifEmpty { null },
    )
}

internal fun c03PhotoRequest(profileId: String, kind: ImportKind, fingerprint: String): String =
    "photo-" + sha256Hex("$profileId\u0000${kind.name}\u0000$fingerprint".toByteArray())
