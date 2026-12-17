package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.ContractError
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** FAKE lookup uses #31's row shape and query normalization. */
@Singleton
class FakeG2DataSource @Inject constructor() {
    private val imports = ConcurrentHashMap<String, MedicationImport>()

    fun sampleMedicationCount(): Int = DavCatalogSample.entries.size

    fun search(query: String): List<DavCatalogDrug> {
        val terms = DavSearchQuery.tokens(query)
        if (terms.isEmpty()) return emptyList()
        return DavCatalogSample.entries.filter { drug ->
            val fields = listOfNotNull(
                drug.normalizedName, drug.registrationNumber, drug.activeIngredientText,
                drug.strengthText, drug.dosageForm, drug.manufacturerName,
            ).flatMap(DavSearchQuery::tokens)
            terms.all(fields::contains)
        }.take(5)
    }

    internal fun saveImport(entry: MedicationImport): MedicationImport {
        val existing = imports.putIfAbsent(entry.id, entry)
        if (existing != null && existing != entry) throw ContractError.Conflict()
        return existing ?: entry
    }
}

internal object DavCatalogSample {
    val entries = listOf(
        row(1L, "Demo A", null, null),
        row(2L, "Demo B", "100 mg", "DEMO-LAB"),
        row(3L, "Demo C", null, null),
    )

    /** The two rows the S03 frame shows before anything is typed; offered only to the FAKE profile. */
    val frameEntries = listOf(row(101L, "Mục thuốc A", null, null), row(102L, "Mục thuốc B", null, null))

    private fun row(id: Long, name: String, strength: String?, manufacturer: String?) = DavCatalogDrug(
        sourceId = id,
        medicineName = name,
        normalizedName = DavSearchQuery.tokens(name).joinToString(" "),
        registrationNumber = "DEMO-$id",
        activeIngredientText = null,
        strengthText = strength,
        dosageForm = null,
        manufacturerName = manufacturer,
        sourceUrl = "https://example.invalid/dav/demo/$id",
        retrievedAtUtc = "2026-11-27T00:00:00Z",
        rank = null,
    )
}
