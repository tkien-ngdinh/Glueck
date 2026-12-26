package com.glueck.app.features.g2_medication.ui

import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.features.g2_medication.data.DavCatalogDrug
import com.glueck.app.features.g2_medication.data.DavSearchQuery
import com.glueck.app.features.g2_medication.data.MedicationOcr
import com.glueck.app.features.g2_medication.data.PendingEvidence
import com.glueck.app.features.g2_medication.di.G2DiModule
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * C03-T08 (#126): the real OCR, parser and DAV search on 30 synthetic documents. Run with `-e davSnapshot true` after
 * provisioning the external catalog. It writes files/c03_benchmark.json; docs/qa/issue126_ocr_benchmark.md explains it.
 */
@RunWith(AndroidJUnit4::class)
class C03OcrBenchmarkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private class Tally { val hits = linkedMapOf<String, Int>(); var lines = 0 }

    @Test
    fun measuresFieldsAndTopFiveOnThirtyDocuments() = runBlocking<Unit> {
        assumeTrue(
            "Set -e davSnapshot true and provision the external catalog",
            InstrumentationRegistry.getArguments().getString("davSnapshot") == "true",
        )
        val truth = JSONObject(asset("ground-truth.json").decodeToString())
        val documents = truth.getJSONArray("documents").objects()
        assertTrue("At least 30 documents", documents.size >= 30)
        assertEquals("Prescriptions and receipts", setOf("PRESCRIPTION", "RECEIPT"), documents.map { it.getString("kind") }.toSet())
        val dao = G2DiModule.provideDavCatalogDao(context)
        val ocr = MedicationOcr()
        val tallies = linkedMapOf<String, Tally>()
        val rows = JSONArray()

        // Recognition itself takes about 8 s an image on an x86_64 emulator, one image at a time inside ML Kit.
        for (document in documents) {
            val image = ocr.prepare(PendingEvidence(document.getString("file"), "image/jpeg", asset(document.getString("file"))))
            val readings = c03Lines(ocr.read(image)).map(C03Line::text)
            image.preview?.recycle()
            for (line in document.getJSONArray("lines").objects()) {
                val id = line.getLong("davId")
                val drug = requireNotNull(dao.findBySourceId(id)) { "Ground truth $id is not in the catalog" }
                assertEquals("Ground truth matches the catalog", drug.medicineName.trim(), line.getString("name"))
                val printed = line.getString("text")
                // The reviewer picks the line on screen; here it is the reading closest to the printed product.
                val read = readings.minByOrNull { distance(fold(c03Query(it)), fold(c03Query(printed))) }.orEmpty()
                val fields = c03Fields(read)
                val expected = c03Fields(printed)
                val results = dao.search(c03Query(read))
                val outcome = linkedMapOf(
                    "name" to (fold(fields.name) == fold(expected.name)),
                    "strength" to (fold(fields.strength.orEmpty()) == fold(line.getString("strength"))),
                    "quantity" to (fields.quantity == line.getString("quantity")),
                    "unit" to (fold(fields.unit.orEmpty()) == fold(line.getString("unit"))),
                    "top1" to (results.firstOrNull()?.sourceId == id),
                    "top5" to results.any { it.sourceId == id },
                    "top5SameProduct" to results.any { it.sameProductAs(drug) },
                    "top5BeforeParser" to dao.search(previousQuery(read)).any { it.sourceId == id },
                    // What search alone can reach when the text is read without a mistake.
                    "top5PerfectText" to dao.search(c03Query(printed)).any { it.sourceId == id },
                    "top5SameProductPerfectText" to dao.search(c03Query(printed)).any { it.sameProductAs(drug) },
                )
                for (group in listOf("all", document.getString("kind"), document.getString("condition"))) {
                    val tally = tallies.getOrPut(group) { Tally() }
                    tally.lines++
                    outcome.forEach { (name, hit) -> tally.hits[name] = (tally.hits[name] ?: 0) + if (hit) 1 else 0 }
                }
                rows.put(JSONObject().put("file", document.getString("file")).put("davId", id).put("printed", printed)
                    .put("read", read).put("query", c03Query(read)).put("outcome", JSONObject(outcome as Map<*, *>)))
            }
        }

        val summary = JSONObject()
        tallies.forEach { (group, tally) ->
            summary.put(group, JSONObject(tally.hits as Map<*, *>).put("lines", tally.lines))
            Log.i(TAG, "$group lines=${tally.lines} ${tally.hits}")
        }
        val report = JSONObject().put("api", Build.VERSION.SDK_INT).put("device", Build.MODEL)
            .put("documents", documents.size).put("summary", summary).put("rows", rows)
        File(context.filesDir, "c03_benchmark.json").writeText(report.toString(1))
        val all = tallies.getValue("all")
        // Measured 45 and 50 of 59 on 24/12/2026. The floors leave room for another device, not for a broken parser.
        assertTrue("Top-5 fell to ${all.hits["top5"]}", all.hits.getValue("top5") >= 41)
        assertTrue("Quantity fell to ${all.hits["quantity"]}", all.hits.getValue("quantity") >= 46)
        assertEquals(documents.sumOf { it.getJSONArray("lines").length() }, all.lines)
    }

    /** The query of the app before #126, kept to show what the new parsing changes. */
    private fun previousQuery(text: String) = text.trim().replaceFirst(Regex("""^\s*\d{1,2}[.)]\s+"""), "")
        .replaceFirst(Regex("""\s+(?:×\s*|x\s+)\d+(?:[.,]\d+)?(?:\s+(?:hộp|vỉ|chai|ống|gói))?\s*$""", RegexOption.IGNORE_CASE), "").trim()

    /** Many registrations share one name and strength, and the printed line cannot tell them apart. */
    private fun DavCatalogDrug.sameProductAs(other: DavCatalogDrug) =
        fold(medicineName) == fold(other.medicineName) && fold(strengthText.orEmpty()) == fold(other.strengthText.orEmpty())

    /** Without accents, case, spaces and punctuation, as the DAV search compares text. */
    private fun fold(text: String) = DavSearchQuery.fold(text).filter(Char::isLetterOrDigit)

    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            }
            previous = current
        }
        return previous[b.length]
    }

    private fun asset(name: String) = instrumentation.context.assets.open("c03-benchmark/$name").use { it.readBytes() }
    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

    private companion object { const val TAG = "C03Benchmark" }
}
