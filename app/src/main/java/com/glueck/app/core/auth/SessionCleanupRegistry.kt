package com.glueck.app.core.auth

import java.util.concurrent.CopyOnWriteArrayList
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
