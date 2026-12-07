# Contract: SyncCore & ConflictEnvelope (`T03`)

- **Chủ sở hữu (Provider):** Diệp · G5
- **Bên tiêu thụ (Consumers):** Toàn nhóm (`G1–G4` qua `SyncAdapter` ở Tuần 2; toàn app dùng `SyncConflictDialog`)
- **Issue GitHub:** `#32` — [tkien-ngdinh/Glueck#32](https://github.com/tkien-ngdinh/Glueck/issues/32)
- **Vị trí Kotlin Interface:** [SyncContracts.kt](../../app/src/main/java/com/glueck/app/core/contracts/SyncContracts.kt)
- **Trạng thái:** `[x] Chốt chữ ký (Interface) · [x] Bản Fake · [x] Khung Room Outbox & WorkManager · [ ] Bản Emulator/Firebase (Tuần 2 W2-9)`

---

## 1. Mục đích & Ranh giới sở hữu

`T03` cung cấp lõi đồng bộ ngoại tuyến thống nhất cho toàn bộ ứng dụng dựa trên `SyncOutboxEntity` trong [GlueckDatabase.kt](../../app/src/main/java/com/glueck/app/core/database/GlueckDatabase.kt).

### Ràng buộc Single Outbox Queue
- **Không** để Room và Firestore SDK tự chạy 2 hàng đợi ngoại tuyến độc lập trên cùng một entity.
- Mọi thao tác ghi ngoại tuyến ở các gói `G1–G4` đều đi qua `SyncEngine.enqueue(SyncOperation)` (hoặc adapter đăng ký với `SyncEngine`) để giữ thứ tự, chống ghi trùng bằng `operationId`, và phát hiện xung đột theo `baseRevision`.
- Consumer không sửa trực tiếp bảng `sync_outbox`; chỉ giao tiếp qua `SyncEngine` và dùng chung `SyncConflictDialog` tại [SyncConflictDialog.kt](../../app/src/main/java/com/glueck/app/core/ui/SyncConflictDialog.kt).

---

## 2. Kotlin Interface & DTO

```kotlin
interface SyncEngine {
    fun observeOutbox(): Flow<List<SyncOutboxItem>>
    fun observeOutboxForAccount(accountId: String): Flow<List<SyncOutboxItem>>
    fun observeConflicts(): Flow<List<SyncConflictItem>>
    fun observeConflictsForAccount(accountId: String): Flow<List<SyncConflictItem>>
    suspend fun enqueue(operation: SyncOperation): Result<SyncEnqueueOutcome>
    suspend fun syncPending(accountId: String? = null): Result<SyncBatchSummary>
    suspend fun resolveConflict(operationId: String, resolution: SyncConflictResolution): Result<Unit>
    suspend fun retryOperation(operationId: String): Result<Unit>
    suspend fun clearAccountOutbox(accountId: String): Result<Unit>
}

interface SyncAdapter {
    val entityType: String
    suspend fun push(operation: SyncOperation): SyncResult
    suspend fun acceptServerVersion(
        entityId: String,
        serverPayloadJson: String,
        serverRevision: Long?,
    ): Result<Unit> = Result.success(Unit)
}

data class SyncOperation(
    val operationId: String,
    val accountId: String,
    val profileId: String? = null, // null cho dữ liệu cấp hộ gia đình (kho thuốc C05 / thiết bị C22)
    val entityType: String,
    val entityId: String,
    val baseRevision: Long,
    val payloadJson: String,
    val createdAtEpochMs: Long,
)

sealed interface SyncResult {
    data class Accepted(val newRevision: Long, val syncedAtEpochMs: Long = 0L) : SyncResult
    data class Conflict(
        val base: String?,
        val local: String,
        val server: String,
        val serverRevision: Long? = null,
    ) : SyncResult
    data class Forbidden(val reason: String = "Forbidden", val error: ContractError? = null) : SyncResult
    data class Retryable(val reason: String, val error: ContractError? = null) : SyncResult
}
```

---

## 3. Quy tắc Idempotency, Xung đột & WorkManager

1. **Idempotency theo `operationId`:**
   - `SyncOutboxEntity` đặt `operationId` làm `@PrimaryKey` và dùng `OnConflictStrategy.IGNORE`.
   - Khi retry hoặc enqueue lại cùng `operationId`, `SyncEngine.enqueue` trả `SyncEnqueueOutcome.ALREADY_EXISTS` và tuyệt đối **không** tạo bản ghi thứ 2.
2. **Xử lý kết quả từ `SyncAdapter.push`:**
   - `Accepted(newRevision)` → cập nhật `baseRevision = newRevision`, chuyển trạng thái `SYNCED`.
   - `Conflict(base, local, server, serverRevision)` → giữ trạng thái `CONFLICT` (chờ rà soát), lưu đủ 3 payload để `SyncConflictDialog` hiển thị cho người dùng chọn `KEEP_LOCAL` hoặc `KEEP_SERVER`.
   - `Forbidden(reason, error)` → giữ trạng thái `FORBIDDEN` (chờ rà soát quyền / `C02`), không tự retry vô hạn. Quy ước map lỗi từ `C02`: `ContractError.Forbidden` / `ContractError.Expired` giữ `FORBIDDEN` chờ rà soát, còn `ContractError.Unauthenticated` trả `Retryable` chờ làm mới phiên.
   - `Retryable(reason, error)` → giữ `PENDING`, tăng `retryCount`, báo `SyncOutboxWorker` trả `Result.retry()` theo backoff mũ (`BackoffPolicy.EXPONENTIAL`, 30s).
3. **Cách ly theo tài khoản & Khôi phục `IN_FLIGHT`:**
   - Mọi `SyncOperation` mang `accountId` (và `profileId` tùy chọn) để `observeOutboxForAccount`, `observeConflictsForAccount`, `syncPending(accountId)` và `clearAccountOutbox(accountId)` không rò rỉ hoặc đẩy nhầm dữ liệu khi đổi tài khoản. Tuần 2 nối `clearAccountOutbox(accountId)` vào `SessionCleanupRegistry` (`T01`) và `AccessChecker.observeAccessChanged` (`C02`).
   - Đầu mỗi lượt `syncPending()`, các bản ghi đang kẹt `IN_FLIGHT` (do app tắt đột ngột) được đưa về `PENDING`, và từng item gọi `adapter?.push` được bọc `runCatching` riêng để không làm chết cả batch.
4. **UI Xung đột dùng chung (`SyncConflictDialog`):**
   - Tuân thủ [DESIGN_TOKEN_RULES.md](../DESIGN_TOKEN_RULES.md): dùng `GlueckTheme.colors` / `GlueckTheme.spacing`, `GlueckButton`, `GlueckCard`, `GlueckStatusBadge`, hỗ trợ `EasyMode` (cuộn được, vùng chạm ≥ `56.dp`, nhãn VI/EN đầy đủ).

---

## 4. Hành vi Fake Implementation

`FakeSyncEngine` (bind trong `G5DiModule`) vận hành trên `SyncOutboxStore` (`RoomSyncOutboxStore` ở runtime, `InMemorySyncOutboxStore` trong unit test JVM):
- Nếu chưa có `SyncAdapter` cho `entityType`, mặc định giả lập `Accepted(baseRevision + 1)`.
- Khi test/adapter trả `Conflict`, `Forbidden`, hoặc `Retryable`, `FakeSyncEngine` chuyển trạng thái outbox tương ứng để các gói `G1–G4` kiểm thử luồng offline và dialog xung đột ngay từ Tuần 1.

---

## 5. Phụ lục Spike: `SpeechRecognizer` & `TextToSpeech` tiếng Việt cho `C14`

Kết quả khảo sát nhanh cho màn `S14` (Trợ lý tiếng Việt, triển khai đầy đủ ở Tuần 2):
- **Speech-to-Text (`android.speech.SpeechRecognizer`):**
  - Dùng `RecognizerIntent.EXTRA_LANGUAGE = "vi-VN"` và `EXTRA_PARTIAL_RESULTS = true`.
  - Yêu cầu quyền runtime `RECORD_AUDIO`; cần kiểm tra `SpeechRecognizer.isRecognitionAvailable(context)` trước khi mở mic vì một số máy thiếu Google Speech Services hoặc thiết bị emulator không có gói ngôn ngữ offline.
  - **Rủi ro ngoại tuyến:** Nhận dạng `vi-VN` mặc định cần mạng trừ khi người dùng đã tải gói offline tiếng Việt trong Google App. Vì vậy `C14` bắt buộc có fallback nhập chữ trực tiếp và thông báo rõ trạng thái mic/mạng.
- **Text-to-Speech (`android.speech.tts.TextToSpeech`):**
  - Khởi tạo `setLanguage(Locale("vi", "VN"))`; kiểm tra mã trả về `LANG_MISSING_DATA` / `LANG_NOT_SUPPORTED` để fallback hiển thị văn bản hoặc gợi ý tải dữ liệu giọng nói tiếng Việt.
  - Chuẩn bị utterance ID theo từng thẻ trả lời để đồng bộ nút Phát/Dừng trên UI (phục vụ cả `C14` lẫn `C15` nghe đọc bài).

---

## 6. Ký duyệt giữa Provider & Consumers
- [x] Provider (`G5 · Diệp`) mở PR kèm unit test chống trùng `operationId` và giả lập `Conflict` / `Forbidden` / `Retryable`
- [ ] Reviewer kỹ thuật (`@TLXT`) duyệt logic outbox & `SyncContracts`
- [ ] Reviewer (`@doquynh1`) xác nhận hợp đồng liên gói
