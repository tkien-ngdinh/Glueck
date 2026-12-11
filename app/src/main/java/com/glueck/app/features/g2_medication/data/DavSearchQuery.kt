package com.glueck.app.features.g2_medication.data

import java.text.Normalizer
import java.util.Locale

/** Only literal tokens reach the bound FTS5 MATCH parameter. */
internal object DavSearchQuery {
    fun tokens(input: String): List<String> {
        val folded = Normalizer.normalize(
            Normalizer.normalize(input, Normalizer.Form.NFKC).lowercase(Locale.ROOT),
            Normalizer.Form.NFKD,
        ).replace(Regex("\\p{M}+"), "").replace('đ', 'd')
        return folded.split(Regex("[^\\p{L}\\p{N}]+"))
            .filter(String::isNotEmpty).distinct().take(8)
    }

    fun toMatchExpression(input: String): String? =
        tokens(input).takeIf { it.isNotEmpty() }?.joinToString(" AND ") { "\"$it\"" }
}
