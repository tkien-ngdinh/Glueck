# Contract: Auth, Session & Active Profile Context (`T01`)

- **Chủ sở hữu (Provider):** `Uyên · G1`
- **Bên tiêu thụ (Consumers):** `G1–G5` (đặc biệt `C16`, `C19`, `T03`)
- **Issue GitHub:** `#27`
- **Vị trí Kotlin Interface:** `app/src/main/java/com/glueck/app/core/auth/`
- **Trạng thái:** `[x] Chốt chữ ký (Interface) · [x] Bản Fake · [x] Bản Emulator/Firebase (#55)`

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
    suspend fun signInWithEmail(email: String, password: String): Result<UserSession>
    suspend fun registerEmail(email: String, password: String, name: String): Result<UserSession>
    suspend fun signInWithGoogle(idToken: String): Result<UserSession>
    suspend fun sendEmailVerification(): Result<Unit>
    suspend fun refreshEmailVerification(): Result<Boolean>
    suspend fun sendPasswordReset(email: String): Result<Unit>
    suspend fun setActiveProfile(profileId: String): Result<Unit>
    suspend fun setActiveProfileFor(uid: String, profileId: String): Result<Unit>
    suspend fun signOut(): Result<Unit>
}
val AuthRepository.activeProfileId: Flow<String?>   // null nếu chưa đăng nhập

data class UserSession(uid, displayName, email, isSignedIn, activeProfileId: String?, defaultRole: CareRole, needsEmailVerification: Boolean)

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

## 4b. `FirebaseAuthRepository` (EMULATOR / FIREBASE, #55)

- Phiên phản chiếu `FirebaseAuth` qua `AuthGateway`; chỉ `FirebaseAuthGateway` (cùng file) chạm `FirebaseAuth`.
- `signInDemo` chỉ ở `EMULATOR` (tài khoản `<role>@glueck.local`, tự tạo trong Auth Emulator); `FIREBASE` trả `Forbidden`. Hồ sơ `profile-self-001` và grant cho các vai trò demo cần được seed sẵn trong emulator (rules chỉ cho chủ hồ sơ ghi grant).
- `signInWithEmail(email, password)`: đăng nhập tài khoản Firebase thật (mọi mode thật); Fake trả `Forbidden`. Màn hình G1 (thẻ "Đăng nhập tài khoản") nhập email + mật khẩu, mật khẩu không được giữ trong state.
- Với tài khoản email chưa xác thực, `isSignedIn` phản ánh phiên Firebase và `needsEmailVerification` giữ người dùng ở màn xác thực. Sau khi mở link, app tải lại FirebaseUser và làm mới ID token. Email/Password trong emulator dùng link xác thực và đặt lại mật khẩu được emulator sinh ra.
- Google dùng Credential Manager với Web Client ID, gửi ID token trực tiếp vào AuthRepository. App đồng bộ hồ sơ chính qua C01 rồi gọi `setActiveProfileFor` trước khi vào Home. UID kèm theo ngăn kết quả đồng bộ cũ đặt hồ sơ cho tài khoản vừa chuyển.
- Sự kiện đổi phiên từ SDK được xét theo trạng thái FirebaseAuth hiện tại trong vùng khóa, nên sự kiện đến muộn không mở lại phiên đã đóng.
- Đổi tài khoản: cleanup `ACCOUNT_SWITCH` chạy **trước** khi đăng nhập tài khoản mới. Đăng xuất: cleanup tuần tự theo thứ tự đăng ký, không hủy giữa chừng, phiên luôn đóng. Thay đổi từ bên ngoài (token bị thu hồi...) cũng chạy cleanup. `lastCleanup` giữ `CleanupReport` gần nhất làm bằng chứng.

## 4c. `user_directory` (#112)

Để S11/S18 hiện tên thay cho mã UID, `FirebaseAuthRepository` ghi `user_directory/{uid}` mỗi khi có phiên đăng nhập (đăng nhập, đăng ký, khôi phục phiên) hoặc tên đổi.

- Trường: `displayName` (tên trong phiên, tối đa 80 ký tự), `updatedAt` (giờ server). **Không** lưu email đầy đủ hay dữ liệu sức khỏe.
- Rules: tài khoản đã đăng nhập được `get` theo ID, không được `list`; chỉ chủ `uid` được ghi.
- Đọc qua `UserDirectory.displayName(uid)` (chờ tối đa 2 giây, lỗi thì `null`). `FAKE` dùng `NoUserDirectory`.
- Không có tên thì UI hiện "Thành viên chăm sóc · #<4 ký tự cuối>", không in UID.

## 5. Ký duyệt giữa Provider & Consumers
- [ ] Provider đã mở PR kèm unit test cho Fake implementation
- [ ] Các Consumer chính (C16, C19, T03) đã comment xác nhận chữ ký đủ cho màn hình của mình
