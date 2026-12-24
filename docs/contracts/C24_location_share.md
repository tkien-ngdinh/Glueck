# Contract: LocationShareContract (`C24`)

- **Chủ sở hữu (Provider):** Diệp · G5
- **Bên tiêu thụ (Consumers):** G3 (`C25` Kênh trò chuyện), G1 (`C18` Trợ giúp)
- **Issue GitHub:** `#33` — [tkien-ngdinh/Glueck#33](https://github.com/tkien-ngdinh/Glueck/issues/33)
- **Vị trí Kotlin Interface:** [LocationShareContract.kt](../../app/src/main/java/com/glueck/app/core/contracts/LocationShareContract.kt)
- **Trạng thái:** `[x] Chốt chữ ký (Interface) · [x] Bản Fake · [ ] Bản Emulator/Firebase (Tuần 2–3)`

---

## 1. Mục đích & Ranh giới sở hữu

`C24` cung cấp hợp đồng chia sẻ vị trí có thời hạn (`SNAPSHOT` một lần hoặc `LIVE` theo thời gian thực) để G3 (`C25` Chat) và G1 (`C18` Trợ giúp) đính kèm thẻ vị trí (`LocationShareCardRef`: `shareId`, `mode`, `createdAtEpochMillis`, `expiresAtEpochMillis`) vào hội thoại mà **không tự thu thập GPS thô**.

### Ranh giới dữ liệu & Bảo mật
- Toàn bộ vòng đời phiên chia sẻ và tọa độ GPS thuộc quyền sở hữu độc quyền của G5 (`LocationShareContract`). Consumer không đọc/ghi trực tiếp bảng hoặc collection vị trí.
- Dữ liệu GPS **tuyệt đối không** được đưa vào:
  - Trợ lý AI (`C14`)
  - Payload thông báo đẩy FCM (`T02b`)
  - Hàng đợi ngoại tuyến (`T03` / `SyncEngine`) hay gói dữ liệu offline (`C19`)
- Ngoài phạm vi Tuần 1: Google Maps Compose & Location Foreground Service (triển khai ở Tuần 2–3).

---

## 2. Kotlin Interface & DTO

```kotlin
interface LocationShareContract {
    suspend fun createSession(request: CreateLocationShareRequest): Result<LocationShareSession>
    suspend fun updatePoint(shareId: String, actorId: String, point: LocationPoint): Result<LocationShareSession>
    suspend fun stopSession(shareId: String, actorId: String): Result<Unit>
    suspend fun getVisibleSessions(
        actorId: String,
        profileId: String? = null,
        nowEpochMillis: Long? = null,
    ): Result<List<LocationShareSession>>

    companion object {
        const val MAX_ACTIVE_BROADCAST_SESSIONS_PER_DEVICE = 1
        const val MAX_CONCURRENT_VIEWING_SESSIONS = 3
    }
}

enum class LocationShareMode { SNAPSHOT, LIVE }

enum class LocationShareTtl(val durationMinutes: Int) {
    MINUTES_15(15),
    MINUTES_30(30),
    MINUTES_60(60),
}

enum class LocationShareStatus { ACTIVE, STOPPED, EXPIRED, REVOKED }

data class LocationPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val capturedAtEpochMillis: Long,
    val sequence: Long,
)

data class CreateLocationShareRequest(
    val actorId: String,
    val profileId: String,
    val deviceId: String,
    val mode: LocationShareMode,
    val ttl: LocationShareTtl,
    val channelId: String? = null,
    val viewerAccountIds: Set<String> = emptySet(),
    val initialPoint: LocationPoint? = null,
    val requestId: String? = null,
    val isEmergencySos: Boolean = false,
)

data class LocationShareSession(
    val shareId: String,
    val ownerAccountId: String,
    val profileId: String,
    val deviceId: String,
    val channelId: String? = null,
    val mode: LocationShareMode,
    val ttl: LocationShareTtl,
    val status: LocationShareStatus,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val latestPoint: LocationPoint? = null,
    val lastSequence: Long = 0L,
    val viewerCount: Int = 0,
    val isEmergencySos: Boolean = false,
) {
    fun toCardRef(): LocationShareCardRef
}

data class LocationShareCardRef(
    val shareId: String,
    val profileId: String,
    val mode: LocationShareMode,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
)
```

---

## 3. Quy tắc quyền, Giới hạn phiên, Sequence & Mã lỗi

1. **Kiểm tra quyền qua `AccessChecker` (`C02`):**
   - `createSession`, `updatePoint`, `stopSession`: gọi `AccessChecker.checkAccess(actorId, profileId, CareScope.LOCATION_SHARING, CareAction.WRITE)`.
   - `getVisibleSessions`: gọi `AccessChecker.checkAccess(actorId, profileId, CareScope.LOCATION_SHARING, CareAction.READ)`.
   - Khi grant bị thu hồi hoặc hết hạn, mọi tọa độ bị ẩn (`latestPoint = null`), `updatePoint` trả `ContractError.Forbidden` hoặc `ContractError.Expired`, và `getVisibleSessions` từ chối truy cập với `ContractError.Forbidden` / `ContractError.Expired`.
2. **TTL & Giới hạn đồng thời:**
   - Chỉ hỗ trợ 3 mức TTL: **15 phút**, **30 phút**, **60 phút** (`LocationShareTtl`).
   - Tối đa **1 phiên phát (`ACTIVE`) / máy (`deviceId`)** và **3 phiên xem đồng thời** (`MAX_CONCURRENT_VIEWING_SESSIONS = 3`). Vượt ngưỡng trả `ContractError.Busy`.
3. **Chống điểm đến muộn (Out-of-order GPS) & Chế độ `SNAPSHOT`:**
   - Trong `updatePoint`, nếu `point.sequence <= session.lastSequence` (điểm đến muộn hoặc trùng), **tuyệt đối không ghi đè** điểm mới hơn đã lưu.
   - Với phiên `LocationShareMode.SNAPSHOT`, chỉ lưu tối đa 1 điểm duy nhất; nếu đã có `latestPoint` mà gọi `updatePoint` tiếp sẽ trả `ContractError.Conflict`.
   - Tọa độ phải hợp lệ (`latitude in -90.0..90.0`, `longitude in -180.0..180.0`, `accuracyMeters >= 0`).
4. **Ẩn tọa độ khi kết thúc:**
   - Khi phiên chuyển sang `EXPIRED` (`now >= expiresAtEpochMillis`), `STOPPED` (`stopSession`), hoặc `REVOKED`, `latestPoint` bắt buộc phải bằng `null`.
5. **Idempotency (`requestId`):**
   - `createSession` với cùng `requestId` không tạo phiên trùng lặp thứ 2.
6. **Mapping `ContractError`:**
   - `actorId` rỗng/chưa đăng nhập → `ContractError.Unauthenticated`
   - Thiếu quyền / bị thu hồi / không phải chủ phiên / phiên đã dừng → `ContractError.Forbidden`
   - Phiên hết hạn TTL hoặc grant hết hạn → `ContractError.Expired`
   - Vượt giới hạn 1 phiên phát/máy hoặc 3 phiên xem → `ContractError.Busy`
   - Không tìm thấy `shareId` → `ContractError.NotFound`

---

## 4. Hành vi Fake Implementation

[FakeLocationShareContract.kt](../../app/src/main/java/com/glueck/app/features/g5_experience_location/data/FakeLocationShareContract.kt) được bind vào `LocationShareContract` trong [G5DiModule.kt](../../app/src/main/java/com/glueck/app/features/g5_experience_location/di/G5DiModule.kt):
- Lưu phiên trong bộ nhớ (thread-safe bằng `Mutex`), kiểm tra quyền thật qua `AccessChecker` (`FakeAccessChecker` ở chế độ `FAKE`).
- Hỗ trợ inject `clock` trong unit test để kiểm thử chính xác thời điểm hết hạn TTL 15/30/60 phút, sequence đến muộn và thu hồi quyền.

---

## 5. Ký duyệt giữa Provider & Consumers
- [x] Provider (`G5 · Diệp`) đã mở PR kèm unit test kiểm sequence đến muộn, hết hạn TTL và thu hồi quyền
- [ ] Reviewer cố định (`@doquynh1` — vòng 1-1) duyệt PR #62
- [ ] Reviewer (`@nguyenthanhhauyen` — `G1 · C18`) duyệt contract & tích hợp thẻ vị trí
- [ ] Consumer (`@tkien-ngdinh` — `G3 · C25`) xác nhận đủ hàm hiển thị thẻ vị trí trong kênh chat
