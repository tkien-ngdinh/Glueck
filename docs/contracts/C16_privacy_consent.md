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

Gói nào giữ hội thoại hoặc cache AI thì đăng ký một `AiDataCleaner`. Cleaner nhận `accountId`, chỉ xóa dữ liệu AI **của tài khoản đó** thuộc miền của gói mình (không đụng tài khoản khác hay tệp tạm luồng khác đang dùng) và trả về số mục đã xóa:

```kotlin
registry.register("c14-history") { accountId -> history.deleteAll(accountId) }
```

S16 hỏi xác nhận, gọi `clearAll(accountId)` rồi báo số mục theo từng bộ dọn và các bộ bị lỗi. Một bộ dọn lỗi không chặn bộ khác.

Đang đăng ký: `AssistantSessionStore` (G5) giữ hội thoại S14 **trong RAM**, theo tài khoản và hồ sơ, từ lúc hỏi tới khi đăng xuất/đổi tài khoản hoặc app bị tắt. Rời S14 hội thoại vẫn còn; S16 xóa mọi hội thoại của tài khoản và báo số tin. Câu trả lời hoặc kết quả xác nhận về sau lúc xóa đều bị bỏ, nhưng hành động đã xác nhận vẫn chạy xong. Lưu lịch sử xuống máy là phần của #133 và phải đăng ký thêm ở đây.
