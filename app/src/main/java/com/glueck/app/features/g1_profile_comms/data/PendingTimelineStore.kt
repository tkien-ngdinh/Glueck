package com.glueck.app.features.g1_profile_comms.data

import android.content.Context
import com.glueck.app.core.contracts.SourceType
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * A saved C01 record whose timeline entry may still be missing. Only IDs are kept: the event is
 * rebuilt from the record itself, so no health text is stored here.
 */
data class PendingTimeline(
    val accountId: String,
    val profileId: String,
    val sourceType: SourceType,
    val sourceId: String,
    val revision: Long,
)

/** Survives the process, so a publish that failed is finished later without saving the record again. */
interface PendingTimelineStore {
    fun all(accountId: String): List<PendingTimeline>

    fun add(entry: PendingTimeline)

    fun remove(entry: PendingTimeline)
}

class PrefsPendingTimelineStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : PendingTimelineStore {
    private val prefs by lazy { context.getSharedPreferences("g1_pending_timeline", Context.MODE_PRIVATE) }

    override fun all(accountId: String): List<PendingTimeline> =
        stored().mapNotNull(::decode).filter { it.accountId == accountId }

    @Synchronized
    override fun add(entry: PendingTimeline) = write(stored() + encode(entry))

    @Synchronized
    override fun remove(entry: PendingTimeline) = write(stored() - encode(entry))

    private fun stored(): Set<String> = prefs.getStringSet(KEY, null).orEmpty()

    private fun write(entries: Set<String>) {
        // commit, not apply: the process may be killed right after the record is written.
        prefs.edit().putStringSet(KEY, entries).commit()
    }

    private fun encode(entry: PendingTimeline) = with(entry) {
        listOf(accountId, profileId, sourceType.name, sourceId, revision.toString()).joinToString(SEPARATOR)
    }

    private fun decode(line: String): PendingTimeline? {
        val parts = line.split(SEPARATOR)
        if (parts.size != 5) return null
        val type = SourceType.entries.firstOrNull { it.name == parts[2] } ?: return null
        return PendingTimeline(parts[0], parts[1], type, parts[3], parts[4].toLongOrNull() ?: return null)
    }

    private companion object {
        const val KEY = "entries"
        const val SEPARATOR = "\n"
    }
}
