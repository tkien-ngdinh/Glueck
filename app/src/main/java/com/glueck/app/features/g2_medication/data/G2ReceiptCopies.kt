package com.glueck.app.features.g2_medication.data

import android.content.Context
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/*
 * C05 (#131): the original bill photo stays in the profile, which other members of the household cannot open. Their S05
 * reads a copy kept with the household. The bill is always saved first, so a failed copy never fails the command: it is
 * noted by ID, like a timeline entry, and made from the original the next time S05 loads.
 */

/** A saved bill whose photo the household does not have yet. Only IDs, so no health data is stored here. */
internal data class OwedReceiptCopy(
    val accountId: String,
    val householdId: String,
    val profileId: String,
    val receiptId: String,
    val original: DocumentRevisionRef,
)

internal interface OwedReceiptStore {
    fun all(accountId: String, householdId: String): List<OwedReceiptCopy>
    fun add(copy: OwedReceiptCopy)
    fun remove(copy: OwedReceiptCopy)
}

internal class PrefsOwedReceiptStore @Inject constructor(@ApplicationContext context: Context) : OwedReceiptStore {
    private val lines = OwedLines(context, "g2_owed_receipts")

    override fun all(accountId: String, householdId: String) = lines.all().mapNotNull { parts ->
        val revision = parts.getOrNull(5)?.toLongOrNull() ?: return@mapNotNull null
        OwedReceiptCopy(parts[0], parts[1], parts[2], parts[3], DocumentRevisionRef(parts[4], revision))
    }.filter { it.accountId == accountId && it.householdId == householdId }

    override fun add(copy: OwedReceiptCopy) = lines.add(encode(copy))
    override fun remove(copy: OwedReceiptCopy) = lines.remove(encode(copy))

    private fun encode(copy: OwedReceiptCopy) = listOf(copy.accountId, copy.householdId, copy.profileId, copy.receiptId,
        copy.original.documentId, copy.original.revision.toString())
}

/** Long enough for a photo on a slow network; a request that hangs must not block the copies behind it. */
private const val COPY_TIMEOUT_MILLIS = 60_000L

/** The wait after the first failed copy. It doubles with every further failure, up to [MAX_WAIT_MILLIS]. */
private const val FIRST_WAIT_MILLIS = 30_000L
private const val MAX_WAIT_MILLIS = 6 * 3_600_000L

@Singleton
internal class G2ReceiptCopies @Inject constructor(
    private val evidence: G2Evidence,
    private val owed: OwedReceiptStore,
    private val access: G2Access,
    private val clock: G2Clock,
    @param:G2SessionScope private val background: CoroutineScope,
) {
    private val copying = Mutex()

    /** Failures of one photo since the app started, and when it may be downloaded again. Guarded by [copying]. */
    private class Failed(val times: Int, val nextAt: Long)
    private val failed = mutableMapOf<Pair<String, DocumentRevisionRef>, Failed>()

    /** Call after the bill is committed. Never fails and never waits for the photo to upload. */
    fun committed(entry: MedicationImport) {
        val householdId = entry.householdId ?: return
        val original = entry.evidence ?: return
        val copy = OwedReceiptCopy(access.session.value.uid, householdId, entry.profileId, entry.id, original)
        // Noted first, so a process that dies while copying still owes the photo.
        g2Result { owed.add(copy) }
        background.launch { copying.withLock { send(copy) } }
    }

    /** Makes the copies [householdId] still misses, without holding up the screen that asked. */
    fun retry(householdId: String) {
        val account = access.session.value.uid
        background.launch {
            copying.withLock { g2Result { owed.all(account, householdId) }.getOrNull()?.forEach { send(it) } }
        }
    }

    private suspend fun send(copy: OwedReceiptCopy) {
        val settled = withTimeoutOrNull(COPY_TIMEOUT_MILLIS) { g2Result { deliver(copy) }.getOrDefault(false) } ?: false
        if (settled) g2Result { owed.remove(copy) }
    }

    /** True once there is nothing left to do for [copy]. Any other failure leaves it owed. */
    private suspend fun deliver(copy: OwedReceiptCopy): Boolean {
        val session = access.session.value
        if (session.uid != copy.accountId) return false
        // Asked before the photo is downloaded, so a member who lost the right does not fetch it for nothing.
        access.require(copy.householdId, CareScope.HOUSEHOLD_INVENTORY, CareAction.WRITE)
        if (evidence.hasHouseholdReceipt(copy.householdId, copy.receiptId)) return true
        // Every attempt downloads the whole photo, and S05 asks each time it reloads: a copy that keeps failing must wait.
        val photoKey = copy.householdId to copy.original
        val before = failed[photoKey]
        if (before != null && clock.now() < before.nextAt) return false
        val times = (before?.times ?: 0) + 1
        val wait = (FIRST_WAIT_MILLIS shl (times - 1).coerceAtMost(16)).coerceAtMost(MAX_WAIT_MILLIS)
        // Counted before it starts, so a copy that hangs until the timeout waits as well.
        failed[photoKey] = Failed(times, clock.now() + wait)
        val source = SourceRef(SourceType.STOCK_RECEIPT, copy.receiptId)
        return try {
            val photo = evidence.open(EvidenceSource(copy.profileId, CareScope.MEDICATION, DocumentType.PURCHASE_RECEIPT,
                source, copy.original))
            access.requireCurrentSession(session)
            // Lines read from one photo share the original, so they share the copy as well.
            evidence.attach(copy.householdId, "g2-receipt-${copy.original.documentId.removePrefix("g2-evidence-")}", source,
                CareScope.HOUSEHOLD_INVENTORY, DocumentType.PURCHASE_RECEIPT, photo)
            failed.remove(photoKey)
            true
        } catch (_: ContractError.NotFound) {
            true // The photo was deleted.
        } catch (error: ContractError.Conflict) {
            // With a revision, the ID already holds something else, which sending again cannot change. Without one the
            // request itself was refused, so it stays owed.
            if (error.serverRevision == null) throw error
            true
        }
    }
}
