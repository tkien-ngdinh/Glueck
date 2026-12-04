package com.glueck.app.features.g2_medication.data

import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.features.g2_medication.di.G2DiModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale
import kotlin.math.ceil

@RunWith(AndroidJUnit4::class)
class DavCatalogInstrumentedTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun requireExplicitSnapshotTest() {
        assumeTrue(
            "Set -e davSnapshot true and provision the external catalog",
            InstrumentationRegistry.getArguments().getString("davSnapshot") == "true",
        )
    }

    @Test
    fun realSnapshotSupportsTopFiveAndSourceLookup() {
        val dao = G2DiModule.provideDavCatalogDao(context)
        for ((query, expectedSourceId) in knownQueries) {
            val rows = dao.search(query)
            assertTrue(query, rows.size in 1..5)
            val first = rows.first()
            assertEquals(query, expectedSourceId, first.sourceId)
            assertNotNull(first.rank)
            assertEquals(first.copy(rank = null), dao.findBySourceId(expectedSourceId))
        }
        assertTrue(dao.search("zzzxxyyqq").isEmpty())
        assertNull(dao.findBySourceId(Long.MAX_VALUE))
        assertEquals("55030", scalar("SELECT count(*) FROM medicines"))
        assertEquals("55030", scalar("SELECT count(*) FROM medicines_fts"))
        assertEquals(INPUT_SHA256, scalar("SELECT value FROM catalog_metadata WHERE key='input_sha256'"))
        assertEquals("1", scalar("SELECT sqlite_compileoption_used('ENABLE_FTS5')"))
        Log.i(TAG, "API=${Build.VERSION.SDK_INT} device=${Build.MANUFACTURER}/${Build.MODEL} " +
            "fingerprint=${Build.FINGERPRINT} ABI=${Build.SUPPORTED_ABIS.first()} " +
            "sqlite=${scalar("SELECT sqlite_version()")} FTS5=enabled rows=55030")
    }

    @Test
    fun topFiveLatencyOnRealSnapshot() {
        val failures = mutableListOf<String>()
        for (query in knownQueries.keys + listOf("thuoc a", "200mg")) {
            val dao = G2DiModule.provideDavCatalogDao(context)
            val firstLookup = measureSearch(dao, query)
            repeat(WARMUP_COUNT) { dao.search(query) }
            val samples = DoubleArray(SAMPLE_COUNT) { measureSearch(dao, query) }.sorted()
            val median = (samples[(SAMPLE_COUNT - 1) / 2] + samples[SAMPLE_COUNT / 2]) / 2
            val p95 = samples[ceil(SAMPLE_COUNT * 0.95).toInt() - 1]
            val result = String.format(
                Locale.US,
                "query=%s warmup=%d runs=%d firstDaoMs=%.3f medianMs=%.3f p95Ms=%.3f maxMs=%.3f",
                query, WARMUP_COUNT, SAMPLE_COUNT, firstLookup, median, p95, samples.last(),
            )
            Log.i(TAG, result)
            if (p95 >= LIMIT_MS) failures += result
        }
        assertTrue("Expected p95 < $LIMIT_MS ms. ${failures.joinToString()}", failures.isEmpty())
    }

    private fun measureSearch(dao: DavCatalogDao, query: String): Double {
        val started = SystemClock.elapsedRealtimeNanos()
        val results = dao.search(query)
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000.0
        assertTrue(query, results.size in 1..5)
        return elapsedMs
    }

    private fun scalar(sql: String): String {
        val catalog = File(context.filesDir, "dav_catalog.sqlite")
        return BundledSQLiteDriver().open(catalog.absolutePath, SQLITE_OPEN_READONLY).use { db ->
            db.prepare(sql).use { statement ->
                assertTrue(sql, statement.step())
                statement.getText(0)
            }
        }
    }

    private companion object {
        const val TAG = "DavCatalogTest"
        const val INPUT_SHA256 = "714c589d5f332cf7fefef9a3cdc95798d6191a87ab709d19db1da774a0e17e19"
        const val SQLITE_OPEN_READONLY = 0x00000001
        const val WARMUP_COUNT = 30
        const val SAMPLE_COUNT = 100
        const val LIMIT_MS = 50.0
        val knownQueries = linkedMapOf(
            "cephalothin 2000mg" to 65588L,
            "cefixime 200mg" to 23235L,
            "chymotrypsin 5000iu" to 1L,
        )
    }
}
