# Contract: Auth, Session & Active Profile Context (`T01`)

- **Chủ sở hữu (Provider):** `Uyên · G1`
- **Bên tiêu thụ (Consumers):** `G1–G5` (đặc biệt `C16`, `C19`, `T03`)
- **Issue GitHub:** `#27`
- **Vị trí Kotlin Interface:** `app/src/main/java/com/glueck/app/core/auth/`
- **Trạng thái:** `[x] Chốt chữ ký (Interface) · [x] Bản Fake · [ ] Bản Emulator/Firebase (Tuần 2, GĐ2a)`

---

## 1. Mục đích & Ranh giới sở hữu
- T01 cung cấp người dùng đang đăng nhập (`UserSession`), hồ sơ đang xem (`activeProfileId`) và cơ chế dọn cache nhạy cảm khi đăng xuất / đổi tài khoản.
- **Cấm** màn hình/gói khác gọi `FirebaseAuth.getInstance()`; chỉ inject `AuthRepository`.
- Dữ liệu hồ sơ (Profile) thuộc C01; T01 chỉ giữ **ID** hồ sơ đang active.

## 2. Kotlin Interface & DTO

```kotlin
interface AuthRepository {
    val currentSession: StateFlow<UserSession>
    suspend fun signInDemo(role: CareRole): Result<UserSession>
    suspend fun setActiveProfile(profileId: String): Result<Unit>
    suspend fun signOut(): Result<Unit>
}
val AuthRepository.activeProfileId: Flow<String?>   // null nếu chưa đăng nhập

data class UserSession(uid, displayName, email, isSignedIn, activeProfileId: String?, defaultRole: CareRole)

enum class CleanupReason { SIGN_OUT, ACCOUNT_SWITCH }
fun interface SessionCleanupHandler { suspend fun onSessionCleanup(reason: CleanupReason) }

@Singleton class SessionCleanupRegistry {
    fun register(name: String, handler: SessionCleanupHandler): () -> Unit  // trả hàm hủy đăng ký
    val registeredNames: List<String>
    suspend fun runAll(reason: CleanupReason): CleanupReport
}
```

### Cách đăng ký handler (Consumer)
```kotlin
@Inject lateinit var registry: SessionCleanupRegistry
registry.register("C16-notes") { reason -> noteCache.clearAll() }   // tên duy nhất, đăng ký lại = thay thế
```
Tên khuyến nghị: `C16-notes`, `C19-offline`, `T03-room`.

## 3. Quy tắc quyền, Idempotency & Mã lỗi
- Đăng xuất: chạy **toàn bộ** handler theo thứ tự đăng ký, rồi xóa phiên. Handler lỗi **không** chặn handler khác và **không** giữ phiên mở; lỗi được trả trong `CleanupReport.failed`.
- Đổi tài khoản (đăng nhập uid khác khi đang đăng nhập): chạy cleanup `ACCOUNT_SWITCH`.
- Đổi hồ sơ (`setActiveProfile`) **không** chạy cleanup; Consumer tự quan sát `activeProfileId` để tải lại dữ liệu theo hồ sơ.
- `setActiveProfile` khi chưa đăng nhập → `Result.failure(ContractError.Unauthenticated)`.
- Quyền thật sự do server + `AccessChecker` (C02) quyết định; `defaultRole` chỉ để UI.
- Handler phải idempotent (có thể chạy lặp) và tự bắt `CancellationException` đúng chuẩn coroutine.

## 4. Hành vi Fake Implementation
- Chưa đăng nhập: `uid=""`, `activeProfileId=null`.
- `signInDemo(role)`: uid `fake-<role>-001`, hồ sơ mặc định `profile-self-001` (OWNER) hoặc `profile-<role>-001`; hỗ trợ cả 5 `CareRole`.
- `DataSourceMode.FAKE` dùng `FakeAuthRepository`.

## 5. Ký duyệt giữa Provider & Consumers
- [ ] Provider đã mở PR kèm unit test cho Fake implementation
- [ ] Các Consumer chính (C16, C19, T03) đã comment xác nhận chữ ký đủ cho màn hình của mình
