package com.glueck.app.features.g2_medication.data

import android.os.Build
import android.os.Looper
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows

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
    fun sourceFailuresAndIoDispatch() = runBlocking {
        val catalog = File(context.filesDir, "dav_catalog.sqlite")
        val sidecar = File(context.filesDir, "dav_catalog.sqlite.sha256")
        val invalid = File.createTempFile("dav-invalid", ".sha256", context.cacheDir)
        try {
            invalid.writeText("0".repeat(64))
            val missing = DavCatalogDao(File(context.cacheDir, "missing-" + invalid.name), sidecar)
            assertTrue(assertThrows(IllegalArgumentException::class.java) { missing.prepare() }.message!!.contains("missing"))
            val phases = mutableListOf<String>()
            val bad = DavCatalogDao(catalog, invalid) { stage, _ -> phases.add(stage) }
            assertTrue(assertThrows(IllegalArgumentException::class.java) { bad.search("cephalothin") }.message!!.contains("mismatch"))
            assertFalse("Checksum failure must prevent database opening", "open" in phases)
        } finally {
            invalid.delete()
        }

        val stages = java.util.Collections.synchronizedList(mutableListOf<String>())
        val repository = DavCatalogRepository(DavCatalogDao(catalog, sidecar) { stage, _ ->
            assertFalse("Catalog work must run off the main thread", Thread.currentThread() == Looper.getMainLooper().thread)
            stages.add(stage)
        })
        withContext(Dispatchers.Main) {
            repository.prepare()
            assertEquals(65588L, repository.searchTopFive("cephalothin 2000mg").first().sourceId)
        }
        assertTrue("Verification and query must both be observed", stages.containsAll(listOf("checksum", "query")))
    }

    @Test fun guardedCatalogSupportsSpacesAndRejectsConcurrentProvisioning() = runBlocking<Unit> {
        withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, "DAV có khoảng trắng " + System.nanoTime()).apply { mkdirs() }
            try {
                val db = File(folder, "catalog source.sqlite")
                val sha = File(folder, "catalog source.sqlite.sha256")
                File(context.filesDir, "dav_catalog.sqlite").copyTo(db)
                File(context.filesDir, "dav_catalog.sqlite.sha256").copyTo(sha)
                val dao = DavCatalogDao(db, sha)
                assertEquals(23235L, dao.search("cefixime 200mg").first().sourceId)
                val guard = File(folder, ".dav_provisioning")
                assertTrue(guard.mkdir())
                assertThrows(IllegalStateException::class.java) { dao.prepare() }
                assertThrows(IllegalStateException::class.java) { dao.search("cefixime") }
                assertTrue(guard.delete())
                assertEquals(23235L, dao.search("cefixime 200mg").first().sourceId)
            } finally { folder.deleteRecursively() }
        }
    }

    @Test
    fun topFiveLatencyOnRealSnapshot() = runBlocking {
        val failures = mutableListOf<String>()
        for ((query, hasRows) in DAV_BENCH_QUERIES) {
            val prep = mutableListOf<Double>()
            val first = mutableListOf<Double>()
            val unprepared = mutableListOf<Double>()
            repeat(COLD_COUNT) {
                val fresh = G2DiModule.provideDavCatalogDao(context)
                prep += measureDavMillis { fresh.prepare() }
                first += measureDavMillis { checkRows(query, fresh.search(query), hasRows) }
                val cold = G2DiModule.provideDavCatalogDao(context)
                unprepared += measureDavMillis { checkRows(query, cold.search(query), hasRows) }
            }
            val dao = G2DiModule.provideDavCatalogDao(context)
            val repository = DavCatalogRepository(dao)
            repository.prepare()
            repeat(WARMUP_COUNT) {
                dao.search(query)
                repository.searchTopFive(query)
            }
            val warmDao = List(SAMPLE_COUNT) { measureDavMillis { checkRows(query, dao.search(query), hasRows) } }
            val warmRepository = List(SAMPLE_COUNT) {
                measureDavMillis { checkRows(query, repository.searchTopFive(query), hasRows) }
            }
            Log.i(TAG, "query='${query.ifEmpty { "<empty>" }}' coldRuns=$COLD_COUNT warmup=$WARMUP_COUNT runs=$SAMPLE_COUNT " +
                "prep=${davStats(prep)} firstPrepared=${davStats(first)} firstUnprepared=${davStats(unprepared)} " +
                "dao=${davStats(warmDao)} repo=${davStats(warmRepository)}")
            if (listOf(first, warmDao, warmRepository).any { davP95(it) >= LIMIT_MS }) failures += query
        }
        assertTrue("Expected prepared first, warm DAO and warm repository p95 < $LIMIT_MS ms: $failures", failures.isEmpty())
    }

    private fun checkRows(query: String, results: List<DavCatalogDrug>, hasRows: Boolean) {
        assertTrue(query, if (hasRows) results.size in 1..5 else results.isEmpty())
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
        const val COLD_COUNT = 10
        const val WARMUP_COUNT = 20
        const val SAMPLE_COUNT = 60
        const val LIMIT_MS = 50.0
        val knownQueries = linkedMapOf(
            "cephalothin 2000mg" to 65588L,
            "cefixime 200mg" to 23235L,
            "chymotrypsin 5000iu" to 1L,
        )
    }
}
