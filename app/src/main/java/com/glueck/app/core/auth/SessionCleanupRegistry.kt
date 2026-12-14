package com.glueck.app.core.auth

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** Lý do kích hoạt dọn dẹp phiên. */
enum class CleanupReason {
    SIGN_OUT,
    ACCOUNT_SWITCH,
}

/** Một bộ dọn dẹp dữ liệu nhạy cảm (ghi chú C16, offline C19, Room cache T03...). */
fun interface SessionCleanupHandler {
    suspend fun onSessionCleanup(reason: CleanupReason)
}

/** Kết quả chạy dọn dẹp: tên handler lỗi (nếu có) để log/giám sát. */
data class CleanupReport(
    val reason: CleanupReason,
    val succeeded: List<String>,
    val failed: Map<String, Throwable>,
) {
    val isClean: Boolean get() = failed.isEmpty()
}

/**
 * T01: nơi các gói đăng ký handler dọn cache nhạy cảm.
 * AuthRepository gọi [runAll] khi đăng xuất / đổi tài khoản.
 * Một handler lỗi KHÔNG được chặn các handler còn lại.
 */
@Singleton
class SessionCleanupRegistry @Inject constructor() {
    private class Entry(val name: String, val handler: SessionCleanupHandler)

    private val entries = CopyOnWriteArrayList<Entry>()

    /** Đăng ký handler; trùng [name] sẽ thay thế bản cũ (tránh đăng ký lặp). Trả về hàm hủy đăng ký. */
    fun register(name: String, handler: SessionCleanupHandler): () -> Unit {
        val entry = Entry(name, handler)
        entries.removeAll { it.name == name }
        entries.add(entry)
        return { entries.remove(entry) }
    }

    val registeredNames: List<String> get() = entries.map { it.name }

    private val transitions = AtomicInteger()

    /**
     * True from the moment T01 starts closing a session (sign-out, account switch) until it has
     * published the next one, or restored the previous one after a failed sign-in. Packages that write
     * on behalf of the signed-in account must refuse new work while it holds: T01 still reports the old
     * UID during that time.
     */
    val isTransitioning: Boolean get() = transitions.get() > 0

    /** T01 wraps every change of account in this, around the cleanup and the new sign-in. */
    suspend fun <T> duringTransition(block: suspend () -> T): T {
        transitions.incrementAndGet()
        try {
            return block()
        } finally {
            transitions.decrementAndGet()
        }
    }

    suspend fun runAll(reason: CleanupReason): CleanupReport {
        val ok = mutableListOf<String>()
        val failed = linkedMapOf<String, Throwable>()
        for (entry in entries.toList()) {
            try {
                entry.handler.onSessionCleanup(reason)
                ok += entry.name
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                failed[entry.name] = e
            }
        }
        return CleanupReport(reason, ok, failed)
    }
}
