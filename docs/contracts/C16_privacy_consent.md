# C16 · Consent dùng AI và dọn dữ liệu AI

Chủ gói: **G1**. Mã nguồn: `core/contracts/PrivacyContracts.kt`.

## `PrivacyConsentProvider`

```kotlin
suspend fun aiConsent(): Result<Boolean>
```

- Trả lời cho **tài khoản đang đăng nhập** (T01). Mặc định `false` cho tới khi người dùng bật trên S16.
- `EMULATOR`/`FIREBASE`: lưu theo tài khoản trên máy, giữ qua khởi động lại. `FAKE`: trong RAM.
- Gọi lại trước **mỗi** lần gửi dữ liệu cho trợ lý. `Result.failure` phải được hiểu là không đồng ý.

Dùng (ví dụ cho C14):

```kotlin
class AssistantRepository @Inject constructor(private val consent: PrivacyConsentProvider) {
    suspend fun mayUseData() = consent.aiConsent().getOrDefault(false)
}
```

## `AiDataCleanupRegistry`

Gói nào giữ hội thoại hoặc cache AI thì đăng ký một `AiDataCleaner` (trả về số mục đã xóa):

```kotlin
registry.register("c14-history") { history.deleteAll() }
```

S16 gọi `clearAll()` và báo số mục đã xóa cùng các bộ dọn bị lỗi. Một bộ dọn lỗi không chặn bộ khác.

Hiện G1 đăng ký `session-cache` (xóa `cacheDir`). C14 chưa lưu hội thoại xuống máy nên chưa đăng ký.
