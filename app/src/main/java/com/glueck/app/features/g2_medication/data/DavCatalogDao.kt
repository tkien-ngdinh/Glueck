package com.glueck.app.features.g2_medication.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest

data class DavCatalogDrug(
    val sourceId: Long,
    val medicineName: String,
    val normalizedName: String,
    val registrationNumber: String,
    val activeIngredientText: String?,
    val strengthText: String?,
    val dosageForm: String?,
    val manufacturerName: String?,
    val sourceUrl: String,
    val retrievedAtUtc: String,
    val rank: Double?,
)

/** Which field an S03 search looks at. */
enum class DavScope { ALL, NAME, REGISTRATION }

/** Separate immutable catalog, never part of T03's Room outbox database. */
class DavCatalogDao internal constructor(
    private val catalogFile: File,
    private val checksumFile: File,
    private val timing: ((String, Long) -> Unit)?,
) {
    constructor(catalogFile: File, checksumFile: File) : this(catalogFile, checksumFile, null)
    private val provisioning = File(catalogFile.parentFile, ".dav_provisioning")
    private fun requireStableSnapshot() = check(!provisioning.exists()) { "DAV provisioning in progress" }
    private val driver = BundledSQLiteDriver()
    @Volatile private var verified = false

    /** [DavScope.ALL] falls back to the registration number, which the FTS table does not index. */
    fun search(query: String, scope: DavScope = DavScope.ALL): List<DavCatalogDrug> {
        val expression = DavSearchQuery.toMatchExpression(query) ?: return emptyList()
        return when (scope) {
            DavScope.ALL -> match(expression).ifEmpty { if (query.any(Char::isDigit)) byRegistration(query) else emptyList() }
            DavScope.NAME -> match("name : ($expression)")
            DavScope.REGISTRATION -> byRegistration(query)
        }
    }

    private fun byRegistration(query: String): List<DavCatalogDrug> {
        val literal = query.trim().replace(Regex("[\\\\%_]")) { "\\" + it.value }
        return connection().use { db ->
            db.prepare(BY_REGISTRATION_SQL).use { statement ->
                statement.bindText(1, "%$literal%")
                buildList { while (statement.step()) add(statement.drug(rankColumn = null)) }
            }
        }
    }

    private fun match(expression: String): List<DavCatalogDrug> {
        return connection().use { db ->
            timed("query") {
                db.prepare(SEARCH_SQL).use { statement ->
                    statement.bindText(1, expression)
                    buildList {
                        while (statement.step()) add(statement.drug(rankColumn = 10))
                    }
                }
            }
        }
    }

    fun findBySourceId(sourceId: Long): DavCatalogDrug? = connection().use { db ->
        db.prepare(BY_ID_SQL).use { statement ->
            statement.bindLong(1, sourceId)
            if (statement.step()) statement.drug(rankColumn = null) else null
        }
    }

    private fun connection(): SQLiteConnection {
        prepare()
        // The provisioner replaces this verified pair only with the app stopped.
        val verifiedUri = catalogFile.toURI().toASCIIString() + "?immutable=1"
        val db = timed("open") { driver.open(verifiedUri, SQLITE_OPEN_READONLY or SQLITE_OPEN_URI) }
        try {
            // Map the catalog read-only so broad FTS ranking can reuse OS-cached pages.
            db.prepare("PRAGMA mmap_size = 67108864").use { it.step() }
            return db
        } catch (error: Exception) {
            db.close()
            throw error
        }
    }

    /** Verify the external pair before enabling lookup. Successful verification is process-local. */
    fun prepare() {
        requireStableSnapshot()
        if (verified) return
        synchronized(this) {
            if (verified) return
            require(catalogFile.isFile && checksumFile.isFile) {
                "DAV catalog or SHA-256 sidecar is missing in app filesDir"
            }
            timed("checksum") {
                val expected = checksumFile.readText().trim().split(Regex("\\s+"), limit = 2).first()
                require(expected.matches(Regex("[0-9a-fA-F]{64}"))) { "Invalid DAV checksum sidecar" }
                val digest = MessageDigest.getInstance("SHA-256")
                catalogFile.inputStream().channel.use { channel ->
                    // Feed a bounded direct buffer without an app-owned large heap staging array.
                    val buffer = ByteBuffer.allocateDirect(256 * 1024)
                    while (channel.read(buffer) >= 0) {
                        buffer.flip()
                        digest.update(buffer)
                        buffer.clear()
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                require(expected.equals(actual, ignoreCase = true)) { "DAV catalog SHA-256 mismatch" }
            }
            timed("open") { driver.open(catalogFile.absolutePath, SQLITE_OPEN_READONLY) }.use { db ->
                timed("schema") {
                    db.prepare("SELECT value FROM catalog_metadata WHERE key='schema_version'").use { statement ->
                        require(statement.step() && statement.getText(0) == "1") { "Unsupported DAV catalog schema" }
                    }
                    db.prepare("SELECT value FROM catalog_metadata WHERE key='fts_version'").use { statement ->
                        require(statement.step() && statement.getText(0) == "5") { "DAV catalog is not FTS5" }
                    }
                }
            }
            verified = true
        }
    }

    private inline fun <T> timed(stage: String, work: () -> T): T {
        val callback = timing ?: return work()
        val start = System.nanoTime()
        try {
            return work()
        } finally {
            callback(stage, System.nanoTime() - start)
        }
    }

    private fun SQLiteStatement.drug(rankColumn: Int?): DavCatalogDrug = DavCatalogDrug(
        sourceId = getLong(0),
        medicineName = getText(1),
        normalizedName = getText(2),
        registrationNumber = getText(3),
        activeIngredientText = textOrNull(4),
        strengthText = textOrNull(5),
        dosageForm = textOrNull(6),
        manufacturerName = textOrNull(7),
        sourceUrl = getText(8),
        retrievedAtUtc = getText(9),
        rank = rankColumn?.let { getDouble(it) },
    )

    private fun SQLiteStatement.textOrNull(index: Int) = if (isNull(index)) null else getText(index)

    private companion object {
        // SQLite's SQLITE_OPEN_READONLY flag; BundledSQLite's constants are internal to AndroidX.
        const val SQLITE_OPEN_READONLY = 0x00000001
        const val SQLITE_OPEN_URI = 0x00000040
        const val COLUMNS = "m.source_id,m.medicine_name,m.normalized_name,m.registration_number," +
            "m.active_ingredient_text,m.strength_text,m.dosage_form,m.manufacturer_name," +
            "m.source_url,m.retrieved_at_utc"
        // Rank and limit FTS rows before loading original fields from the medicine table.
        const val SEARCH_SQL = "WITH candidates AS (" +
            "SELECT rowid,bm25(medicines_fts,8.0,4.0,3.0,2.0,1.0) AS score FROM medicines_fts " +
            "WHERE medicines_fts MATCH ? ORDER BY score,rowid LIMIT 5) " +
            "SELECT $COLUMNS,c.score FROM candidates c JOIN medicines m ON m.source_id=c.rowid " +
            "ORDER BY c.score,c.rowid"
        const val BY_REGISTRATION_SQL = "SELECT $COLUMNS FROM medicines m WHERE m.registration_number LIKE ? ESCAPE '\\' " +
            "ORDER BY length(m.registration_number),m.source_id LIMIT 5"
        const val BY_ID_SQL = "SELECT $COLUMNS FROM medicines m WHERE m.source_id=?"
    }
}
