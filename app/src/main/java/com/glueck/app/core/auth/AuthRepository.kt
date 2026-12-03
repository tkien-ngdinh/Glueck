package com.glueck.app.core.auth

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * T01 Auth, Session & Active Profile Context — owned by G1 (Uyên).
 * Mọi gói đọc người dùng/hồ sơ hiện tại qua interface này; KHÔNG gọi FirebaseAuth trực tiếp.
 *
 * Đăng xuất hoặc đổi sang tài khoản khác sẽ chạy toàn bộ handler trong [SessionCleanupRegistry].
 */
interface AuthRepository {
    val currentSession: StateFlow<UserSession>

    /** Đăng nhập demo (Fake). Nếu uid khác phiên đang đăng nhập → dọn cache (ACCOUNT_SWITCH). */
    suspend fun signInDemo(role: CareRole): Result<UserSession>

    /** Đổi hồ sơ đang xem. Lỗi [com.glueck.app.core.contracts.ContractError.Unauthenticated] nếu chưa đăng nhập. */
    suspend fun setActiveProfile(profileId: String): Result<Unit>

    /** Đăng xuất: chạy cleanup rồi xóa phiên. Phiên luôn bị đóng kể cả khi có handler lỗi. */
    suspend fun signOut(): Result<Unit>
}

/** Hồ sơ đang hoạt động; null nếu chưa đăng nhập. */
val AuthRepository.activeProfileId: Flow<String?>
    get() = currentSession.map { if (it.isSignedIn) it.activeProfileId else null }.distinctUntilChanged()
