# Contract: CallLauncher (`C11`)

- **Chủ sở hữu (Provider):** `Uyên - G1`
- **Bên tiêu thụ (Consumers):** `G3 (C25, màn S25)`, `G1 (C18)`
- **Issue GitHub:** `#28`
- **Vị trí Kotlin Interface:** `core/contracts/CallLauncher.kt`
- **Trạng thái:** `[x] Chốt chữ ký (Interface) · [x] Bản Fake · [ ] Bản Emulator/Firebase (#55)`

---

## 1. Mục đích & Ranh giới sở hữu

- **G1 sở hữu:** `CallSession`, trạng thái và kết quả cuộc gọi, phòng RTC. Consumer chỉ giữ `callId` và đọc trạng thái qua contract, không tự ghi lịch sử gọi.
- Chỉ gọi 1–1. Nhóm chat chọn một người để gọi.
- Kết quả cuộc gọi chỉ là metadata, **không chứng minh việc chăm sóc đã hoàn thành**.
- **Không hứa nhận được cuộc gọi đến khi app bị force-stop** (hệ thống không giao FCM cho app đã bị buộc dừng).
- Ngoài phạm vi v1: UI `S11` (#49), token production kiểm C02 (#55), báo cuộc gọi đến qua `T02b`, lịch sử/gọi lại.

## 2. Kotlin Interface & DTO

```kotlin
interface CallLauncher {
    suspend fun createCall(request: CreateCallRequest): Result<CallSessionSummary>
    suspend fun acceptCall(callId: String): Result<CallSessionSummary>
    suspend fun endCall(callId: String): Result<CallSessionSummary>
    fun observeCallState(callId: String): Flow<CallSessionSummary>
}

data class CreateCallRequest(
    val requestId: String,
    val calleeAccountId: String,
    val mediaType: CallMediaType,          // AUDIO | VIDEO
    val context: CallContextRef? = null,   // channelId / profileId / engagementId (C02)
)
```

`CallSessionSummary`: `callId`, `callerAccountId`, `calleeAccountId`, `mediaType`, `context`, `status`, `endReason`, `createdAtEpochMillis`, `connectedAtEpochMillis`, `endedAtEpochMillis`, `durationMillis`, `revision`, `isSimulated`.

### Trạng thái

`CREATED → RINGING → CONNECTING → IN_CALL ⇄ RECONNECTING → ENDED`. `ENDED` có thể đến từ mọi trạng thái. `IN_CALL` chỉ khi cả hai bên đã nối media.

`observeCallState` là luồng **snapshot** trạng thái mới nhất, không phải nhật ký sự kiện: collector xử lý chậm có thể bỏ qua trạng thái và `revision` trung gian, nhưng luôn nhận snapshot `ENDED` cuối rồi hoàn tất. Consumer không dựa vào việc thấy đủ từng bước chuyển.

### `CallEndReason`

| Giá trị | Khi nào |
|---|---|
| `COMPLETED` | Một bên kết thúc sau khi đã nối |
| `CANCELLED` | Người gọi hủy khi đang đổ chuông, hoặc một bên bỏ khi đang kết nối |
| `REJECTED` | Người nhận từ chối khi đang đổ chuông |
| `BUSY` | Bên được gọi đang có cuộc gọi khác |
| `MISSED` | Đổ chuông tới hết giờ |
| `PERMISSION_REVOKED` | C02 không còn cho phép (thu hồi, hết hạn, đóng đợt) |
| `FAILED` | Lỗi mạng hoặc media |

## 3. Quyền, Idempotency & Mã lỗi

- Actor luôn lấy từ `AuthRepository.currentSession` (T01).
- Quyền gọi chỉ đến từ `AccessChecker.canCall`, kèm đúng loại media (`allowedAudio` / `allowedVideo`). `context` và kênh chat **không** cấp thêm quyền.
- Kiểm quyền khi tạo, khi nhận, khi nối media và mỗi khi `observeAccessChanged` của một trong hai bên phát sự kiện.
- **Thu hồi giữa cuộc gọi:** cuộc gọi chuyển `ENDED` / `PERMISSION_REVOKED`. Bản thật (#55) phải ngắt participant/room ở máy chủ và từ chối cấp lại token, không chỉ đóng UI.
- Chỉ hai người trong cuộc gọi được đọc, nhận hoặc kết thúc. `callId` lạ và người ngoài cùng nhận `Forbidden`.
- `requestId`: gọi lại cùng yêu cầu trả về phiên đã tạo; dùng lại cho yêu cầu khác là `Conflict`.
- `endCall` trên phiên đã kết thúc trả về nguyên kết quả cũ. `endCall` không đòi còn quyền gọi.
- Đăng xuất / đổi tài khoản kết thúc cuộc gọi đang chạy của tài khoản đó. Từ lúc C11 đã dọn tới khi T01 đổi phiên, tài khoản cũ không tạo hay đổi được cuộc gọi (`Unauthenticated`). Việc chặn kết thúc cùng thao tác chuyển phiên, kể cả khi lỗi hoặc bị hủy; nếu T01 còn giữ tài khoản cũ thì tài khoản đó gọi lại được. Bản T01 thật phải chạy mỗi lần chuyển phiên (cleanup và đổi phiên) trong `coroutineScope` riêng.
- Hai người gọi nhau cùng lúc: phiên tạo trước được giữ; `createCall` còn lại nhận `Busy`.

| Tình huống | Kết quả |
|---|---|
| Chưa đăng nhập | `Unauthenticated` |
| Không có quyền gọi / sai loại media | `Forbidden` hoặc `Expired`, không tạo phiên |
| Người gọi đang có cuộc gọi | `Busy`, không tạo phiên |
| Người nhận đang bận | **Thành công**, phiên `ENDED` / `BUSY` (để hiện thẻ gọi) |
| Nhận cuộc gọi đã kết thúc | `Conflict` |
| Nguồn thật chưa cấu hình (EMULATOR/FIREBASE) | `NotFound` |

## 4. Gắn vào S25 (C25)

```kotlin
// Nút Gọi thoại / Video. requestId giữ nguyên khi retry cùng một lần bấm.
callLauncher.createCall(
    CreateCallRequest(requestId, peerAccountId, CallMediaType.VIDEO, CallContextRef(channelId = channelId)),
).onSuccess { call ->
    // Luôn lưu call.callId vào tin nhắn để hiện thẻ gọi, kể cả khi đã ENDED
    // (người nhận bận, hoặc retry requestId của phiên đã kết thúc).
    if (call.status != CallStatus.ENDED) { /* mở calls/{callId} */ }
}.onFailure { error ->
    // Không có callId nên không có thẻ: hiện thông báo tại S25 (vd. Busy: bạn đang có cuộc gọi khác).
}

// Thẻ kết quả cuộc gọi
callLauncher.observeCallState(callId)
    .catch { /* không phải người trong cuộc, hoặc phiên giả đã mất: hiện thẻ chung */ }
    .collect { call -> /* status, endReason, mediaType, durationMillis */ }
```

- Có nên bật nút gọi hay không: hỏi `AccessChecker.canCall`; `createCall` vẫn kiểm lại.
- Thành viên khác trong kênh không đọc được cuộc gọi 1–1 của hai người. C25 hiện thẻ chung cho họ.

## 5. Hành vi Fake Implementation

`FakeCallLauncher` (bind trong `G1DiModule` khi `DataSourceMode.FAKE`): lưu trong bộ nhớ, không có media, mọi phiên `isSimulated = true`.

- Cặp gọi được theo seed của `FakeAccessChecker`: `fake-owner-001` với `fake-care_recipient-001`, `fake-family_caregiver-001`, `fake-external_helper-001`. Gọi `fake-view_only-001` để thử `Forbidden`.
- Cuộc gọi đi đứng ở `RINGING` cho tới khi `endCall`.
- Các hàm `simulate*` (bận, cuộc gọi đến, bên kia nhận/kết thúc, hết chuông, nối, mất mạng, lỗi) chỉ dùng cho test và màn của G1. Gói khác không import `data/` của G1.

## 6. Spike LiveKit

Đã có trong PR này: `functions/src/g1_rtc/livekitToken.ts` (ký token một người, một phòng, TTL 10 phút) và `spikeToken.ts` (in token ở máy dev). Không export từ `index.ts` vì chưa kiểm Auth và C02.

```bash
cd functions
cp .env.example .env   # điền LIVEKIT_URL / API_KEY / API_SECRET
npm install && npm run build
node --env-file=.env lib/g1_rtc/spikeToken.js spike-room device-a
node --env-file=.env lib/g1_rtc/spikeToken.js spike-room device-b
```

**Chưa làm:** thêm LiveKit Android SDK và thử hai máy thật. Việc này cần sửa file build ngoài phạm vi #28:

- `io.livekit:livekit-android` trong `gradle/libs.versions.toml` và `app/build.gradle.kts`;
- repository JitPack trong `settings.gradle.kts` (dependency bắc cầu của SDK);
- quyền `INTERNET`, `CAMERA`, `RECORD_AUDIO` trong manifest.

## 7. Ký duyệt giữa Provider & Consumers

- [ ] Provider đã mở PR kèm unit test cho Fake implementation
- [ ] G3 (`@tkien-ngdinh`) xác nhận chữ ký đủ cho S25
- [ ] G1 xác nhận đủ cho `C18`
