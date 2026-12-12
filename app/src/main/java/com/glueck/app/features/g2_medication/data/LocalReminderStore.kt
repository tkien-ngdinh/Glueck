package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.contracts.LocalReminderScheduleSource
import com.glueck.app.core.contracts.ReminderOccurrence
import com.glueck.app.core.contracts.ReminderScheduleSnapshot
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class StoredReminderSchedule(
    val snapshot: ReminderScheduleSnapshot,
    val pendingCancellations: Set<String> = emptySet(),
    val delivered: Set<String> = emptySet(),
    val deliveryPending: Set<String> = emptySet(),
    val processed: Set<String> = delivered,
)

/** One process-scoped instance serializes source reads, durable writes, and alarm changes. */
internal class LocalReminderStore(
    private val file: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val atomicReplace: (staged: File, target: File) -> Unit,
) : LocalReminderScheduleSource {
    private val mutex = Mutex()

    override suspend fun currentSchedules(): Result<List<ReminderScheduleSnapshot>> =
        access { schedules -> schedules.values.map { it.snapshot } }

    suspend fun <T> access(block: suspend (Map<String, StoredReminderSchedule>) -> T): Result<T> =
        withContext(io) { mutex.withLock { reminderResult { block(read()) } } }

    /** Called inside [access]. Only a complete, synced file is renamed into the committed path. */
    fun write(schedules: Map<String, StoredReminderSchedule>) {
        val staged = File(file.parentFile, file.name + ".new")
        FileOutputStream(staged).use { stream ->
            val output = DataOutputStream(BufferedOutputStream(stream))
            output.writeInt(FORMAT)
            output.writeInt(schedules.size)
            for ((snapshot, pendingCancellations, delivered, deliveryPending, processed) in schedules.values) {
                output.writeId(snapshot.scheduleId)
                output.writeLong(snapshot.scheduleVersion)
                output.writeInt(snapshot.reminders.size)
                for (reminder in snapshot.reminders) {
                    output.writeId(reminder.occurrenceId)
                    output.writeLong(reminder.triggerAtEpochMillis)
                    output.writeLong(reminder.expiresAtEpochMillis)
                    output.writeId(reminder.sourceId)
                }
                output.writeInt(pendingCancellations.size)
                pendingCancellations.forEach { output.writeId(it) }
                output.writeInt(delivered.size)
                delivered.forEach { output.writeId(it) }
                output.writeInt(deliveryPending.size)
                deliveryPending.forEach { output.writeId(it) }
                output.writeInt(processed.size)
                processed.forEach { output.writeId(it) }
            }
            output.flush()
            stream.fd.sync()
        }
        atomicReplace(staged, file)
    }

    private fun read(): Map<String, StoredReminderSchedule> {
        // An uncommitted .new file is ignored. Only an accessible directory without a committed file is new.
        if (!file.exists() && file.parentFile?.list()?.contains(file.name) == false) return emptyMap()
        return DataInputStream(BufferedInputStream(file.inputStream())).use { input ->
            val format = input.readInt()
            checkFormat(format in LEGACY_FORMAT..FORMAT)
            val schedules = linkedMapOf<String, StoredReminderSchedule>()
            val desiredIds = mutableSetOf<String>()
            repeat(input.readCount()) {
                val scheduleId = input.readId()
                val version = input.readLong()
                checkFormat(version >= 1L && scheduleId !in schedules)
                val reminders = List(input.readCount()) {
                    ReminderOccurrence(input.readId(), input.readLong(), input.readLong(), input.readId()).also {
                        checkFormat(it.triggerAtEpochMillis > 0L && it.expiresAtEpochMillis > it.triggerAtEpochMillis)
                        checkFormat(desiredIds.add(it.occurrenceId))
                    }
                }
                val cancelCount = input.readCount()
                val pending = mutableSetOf<String>()
                repeat(cancelCount) { checkFormat(pending.add(input.readId())) }
                checkFormat(reminders.none { it.occurrenceId in pending })
                val delivered = mutableSetOf<String>()
                if (format >= POSTED_FORMAT) repeat(input.readCount()) { checkFormat(delivered.add(input.readId())) }
                checkFormat(delivered.all { id -> reminders.any { it.occurrenceId == id } })
                val deliveryPending = mutableSetOf<String>()
                val processed = delivered.toMutableSet()
                // v2 used delivered for blocked notifications too; migrate as processed, not post proof.
                if (format < FORMAT) delivered.clear()
                if (format == FORMAT) {
                    repeat(input.readCount()) { checkFormat(deliveryPending.add(input.readId())) }
                    processed.clear()
                    repeat(input.readCount()) { checkFormat(processed.add(input.readId())) }
                }
                val ids = reminders.map { it.occurrenceId }.toSet()
                checkFormat(ids.containsAll(deliveryPending + processed) && processed.containsAll(delivered))
                checkFormat(deliveryPending.intersect(processed).isEmpty())
                schedules[scheduleId] = StoredReminderSchedule(
                    ReminderScheduleSnapshot(scheduleId, version, reminders), pending, delivered, deliveryPending, processed,
                )
            }
            checkFormat(input.read() == -1)
            schedules
        }
    }

    private fun DataOutputStream.writeId(id: String) {
        writeInt(id.length)
        writeChars(id)
    }

    private fun DataInputStream.readId(): String {
        val length = readInt()
        checkFormat(length in 1..(available() / Char.SIZE_BYTES))
        return CharArray(length) { readChar() }.concatToString().also { checkFormat(it.isNotBlank()) }
    }

    private fun DataInputStream.readCount(): Int = readInt().also {
        // Every record has at least one four-byte length. Bound allocation by bytes remaining.
        checkFormat(it in 0..(available() / Int.SIZE_BYTES))
    }

    private fun checkFormat(valid: Boolean) {
        if (!valid) throw IOException("Invalid local reminder file")
    }

    private companion object {
        const val LEGACY_FORMAT = 0x54303201
        const val POSTED_FORMAT = 0x54303202
        const val FORMAT = 0x54303203
    }
}
