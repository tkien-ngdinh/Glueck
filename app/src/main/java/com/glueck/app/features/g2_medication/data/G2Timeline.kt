package com.glueck.app.features.g2_medication.data

import android.content.Context
import android.content.res.Configuration
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.ConfigurationCompat
import com.glueck.app.R
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineWithdrawal
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/*
 * C01 timeline entries of saved C03, C04, C17 and C21 records (#131). The record is always committed first, so
 * nothing here may turn a committed command into a failed one: an entry that could not be sent is noted by ID and
 * rebuilt from the saved record the next time its screen loads.
 */

/** A saved record that may own a timeline entry. */
internal enum class TimelineRecord { PRESCRIPTION, RECEIPT, INTAKE, TRANSITION, VACCINATION }

/** What a saved record means for the timeline. A null [at] takes its entry away. */
internal data class TimelineChange(
    val scope: CareScope,
    val source: SourceRef,
    val revision: Long,
    val at: Long?,
    val summary: String? = null,
)

// ───────────────────────────── mapping ─────────────────────────────

/** Preview lines, in the language the app shows when the entry is sent. */
internal interface G2TimelineText {
    fun prescription(product: MedicationProduct): String
    fun receipt(product: MedicationProduct): String
    fun intake(product: MedicationProduct): String
    fun transition(lines: Int): String
    fun vaccination(name: String): String
}

internal fun SavedPrescription.timelineChange(text: G2TimelineText) = TimelineChange(
    CareScope.MEDICATION, SourceRef(SourceType.PRESCRIPTION, id), 1L, savedAt, text.prescription(product),
)

/** Everyone who can read the cabinet sees this entry, so it never names the profile the bill was scanned for. */
internal fun SavedReceipt.timelineChange(text: G2TimelineText) = TimelineChange(
    CareScope.HOUSEHOLD_INVENTORY, SourceRef(SourceType.STOCK_RECEIPT, id), 1L, savedAt, text.receipt(product),
)

/** A recorded dose has an entry, a corrected one loses it, and a dose nobody recorded never had one. */
internal fun SavedIntake.timelineChange(text: G2TimelineText): TimelineChange? {
    val source = SourceRef(SourceType.MEDICATION_INTAKE, occurrence.occurrenceId)
    return when {
        occurrence.status == MedicationOccurrenceStatus.RECORDED -> TimelineChange(
            CareScope.MEDICATION, source, occurrence.scheduleVersion, recordedAt ?: changedAt, text.intake(occurrence.product),
        )
        corrections.isNotEmpty() -> TimelineChange(CareScope.MEDICATION, source, occurrence.scheduleVersion, at = null)
        else -> null
    }
}

/** C01 has no source type for a ChangeSet. It is a change of prescription, and its `cs-` ID never meets a prescription ID. */
internal fun AppliedTransition.timelineChange(text: G2TimelineText) = TimelineChange(
    CareScope.MEDICATION, SourceRef(SourceType.PRESCRIPTION, id), 1L, appliedAt, text.transition(lines.size),
)

/** Only a given dose is history: an appointment proves nothing yet. A merged or canceled entry leaves the timeline. */
internal fun SavedVaccination.timelineChange(text: G2TimelineText): TimelineChange? {
    val source = vaccinationSource(draft.id)
    return when {
        status == MERGED || status == CANCELED -> TimelineChange(CareScope.VACCINATION, source, version, at = null)
        given -> TimelineChange(CareScope.VACCINATION, source, version, performedAt ?: draft.date, text.vaccination(draft.name))
        else -> null
    }
}

internal class AndroidG2TimelineText @Inject constructor(@param:ApplicationContext private val context: Context) : G2TimelineText {
    override fun prescription(product: MedicationProduct) = string(R.string.g2_timeline_prescription, product.label())
    override fun receipt(product: MedicationProduct) = string(R.string.g2_timeline_receipt, product.label())
    override fun intake(product: MedicationProduct) = string(R.string.g2_timeline_intake, product.label())
    override fun transition(lines: Int) = appLanguage().resources.getQuantityString(R.plurals.g2_timeline_transition, lines, lines)
    override fun vaccination(name: String) = string(R.string.g2_timeline_vaccination, name)

    private fun string(id: Int, value: String) = appLanguage().getString(id, value)

    /** The application context can fall back to the device language, as in `ReminderNotifications`. */
    private fun appLanguage(): Context {
        val chosen = LocaleManagerCompat.getApplicationLocales(context)
        if (chosen.isEmpty) return context
        return context.createConfigurationContext(
            Configuration(context.resources.configuration).also { ConfigurationCompat.setLocales(it, chosen) },
        )
    }
}

internal fun MedicationProduct.label(): String {
    val strength = strengthText?.trim().orEmpty()
    return if (strength.isEmpty() || displayName.contains(strength, ignoreCase = true)) displayName else "$displayName $strength"
}

// ───────────────────────────── entries still owed ─────────────────────────────

/**
 * Only IDs are noted, so no health text is stored here. [note] tells two commits of one record apart: finishing the
 * older one must not strike out what the newer one still owes.
 */
internal data class OwedTimeline(
    val accountId: String,
    val targetId: String,
    val record: TimelineRecord,
    val id: String,
    val note: String = UUID.randomUUID().toString(),
)

internal interface OwedTimelineStore {
    fun all(accountId: String, targetId: String): List<OwedTimeline>
    fun add(entry: OwedTimeline)
    fun remove(entry: OwedTimeline)
}

internal class PrefsOwedTimelineStore @Inject constructor(
    @ApplicationContext context: Context,
) : OwedTimelineStore {
    private val lines = OwedLines(context, "g2_owed_timeline")

    override fun all(accountId: String, targetId: String) =
        lines.all().mapNotNull(::decode).filter { it.accountId == accountId && it.targetId == targetId }

    override fun add(entry: OwedTimeline) = lines.add(encode(entry))
    override fun remove(entry: OwedTimeline) = lines.remove(encode(entry))

    private fun encode(entry: OwedTimeline) = listOf(entry.accountId, entry.targetId, entry.record.name, entry.id, entry.note)

    private fun decode(parts: List<String>): OwedTimeline? {
        if (parts.size != 5) return null
        val record = TimelineRecord.entries.firstOrNull { it.name == parts[2] } ?: return null
        return OwedTimeline(parts[0], parts[1], record, parts[3], parts[4])
    }
}

/** What G2 still has to send after a commit, one line of IDs per item. */
internal class OwedLines(context: Context, name: String) {
    private val prefs by lazy { context.getSharedPreferences(name, Context.MODE_PRIVATE) }

    fun all(): List<List<String>> = stored().map { it.split(SEPARATOR) }

    @Synchronized
    fun add(parts: List<String>) = write(stored() + parts.joinToString(SEPARATOR))

    @Synchronized
    fun remove(parts: List<String>) = write(stored() - parts.joinToString(SEPARATOR))

    private fun stored(): Set<String> = prefs.getStringSet(KEY, null).orEmpty()

    private fun write(lines: Set<String>) {
        // commit, not apply: the process may be killed right after the command is acknowledged.
        prefs.edit().putStringSet(KEY, lines).commit()
    }

    private companion object {
        const val KEY = "entries"
        const val SEPARATOR = "\n"
    }
}

// ───────────────────────────── sending ─────────────────────────────

/** Reads a saved record again and maps it, so a late retry can never send an outdated state. */
internal fun interface TimelineRecords {
    /** Null when the record has no place on the timeline. */
    suspend fun change(targetId: String, record: TimelineRecord, id: String): TimelineChange?
}

internal class SavedTimelineRecords @Inject constructor(
    private val store: FirestoreG2Store,
    private val text: G2TimelineText,
) : TimelineRecords {
    override suspend fun change(targetId: String, record: TimelineRecord, id: String): TimelineChange? = when (record) {
        TimelineRecord.PRESCRIPTION -> store.prescription(targetId, id).timelineChange(text)
        TimelineRecord.RECEIPT -> store.receipt(targetId, id).timelineChange(text)
        TimelineRecord.INTAKE -> store.intake(targetId, id).timelineChange(text)
        TimelineRecord.TRANSITION -> store.appliedTransition(targetId, id).timelineChange(text)
        TimelineRecord.VACCINATION -> store.vaccination(targetId, id).timelineChange(text)
    }
}

/** A slow timeline must not keep a finished command on screen as if it were still being saved. */
private const val SEND_TIMEOUT_MILLIS = 5_000L

@Singleton
internal class G2Timeline @Inject constructor(
    private val timeline: TimelineAdapter,
    private val records: TimelineRecords,
    private val owed: OwedTimelineStore,
    private val access: G2Access,
    @param:G2SessionScope private val background: CoroutineScope,
) {
    private val retrying = Mutex()

    /** Call after the record is committed. Never fails: what cannot be sent now is noted for [retry]. */
    suspend fun committed(targetId: String, record: TimelineRecord, id: String) {
        val entry = OwedTimeline(access.session.value.uid, targetId, record, id)
        // Noted first, so a process that dies while sending still owes the entry.
        g2Result { owed.add(entry) }
        send(entry)
    }

    /** Sends what [targetId] still owes, without holding up the screen that asked. */
    fun retry(targetId: String) {
        val account = access.session.value.uid
        background.launch {
            g2Result {
                retrying.withLock {
                    owed.all(account, targetId).forEach { send(it) }
                }
            }
        }
    }

    private suspend fun send(entry: OwedTimeline): Boolean {
        val settled = withTimeoutOrNull(SEND_TIMEOUT_MILLIS) { g2Result { deliver(entry) }.getOrDefault(false) } ?: false
        if (settled) g2Result { owed.remove(entry) }
        return settled
    }

    /** True once there is nothing left to do for [entry]. */
    private suspend fun deliver(entry: OwedTimeline): Boolean {
        val session = access.session.value
        if (session.uid != entry.accountId) return false
        val change = try {
            records.change(entry.targetId, entry.record, entry.id)
        } catch (_: ContractError.NotFound) {
            null
        } ?: return true
        access.requireCurrentSession(session)
        val result = if (change.at == null) {
            timeline.withdraw(TimelineWithdrawal(entry.targetId, change.scope, change.source, change.revision))
        } else {
            timeline.publish(TimelineEvent(entry.targetId, change.scope, change.source, change.revision, change.at, change.summary))
        }
        val error = result.exceptionOrNull()
        // Conflict with a revision: this one or a newer one is already there. Without one, C01 found the request itself
        // wrong. That and a refusal stay owed: a corrected dose must not keep showing as taken once it can be withdrawn.
        return error == null || (error is ContractError.Conflict && error.serverRevision != null)
    }
}
