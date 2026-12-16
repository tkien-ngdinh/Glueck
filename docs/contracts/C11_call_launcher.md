# Contract: CallLauncher (`C11`)

- **Chủ sở hữu (Provider):** `Uyên - G1`
- **Bên tiêu thụ (Consumers):** `G3 (C25, màn S25)`, `G1 (C18)`
- **Issue GitHub:** `#28`
- **Vị trí Kotlin Interface:** `core/contracts/CallLauncher.kt`
- **Trạng thái:** `[x] Chốt chữ ký (Interface) · [x] Bản Fake · [x] Bản Emulator/Firebase (#82)`

---

## 1. Mục đích & Ranh giới sở hữu

- **G1 sở hữu:** `CallSession`, trạng thái và kết quả cuộc gọi, phòng RTC. Consumer chỉ giữ `callId` và đọc trạng thái qua contract, không tự ghi lịch sử gọi.
- Chỉ gọi 1–1. Nhóm chat chọn một người để gọi.
- Kết quả cuộc gọi chỉ là metadata, **không chứng minh việc chăm sóc đã hoàn thành**.
- **Không hứa nhận được cuộc gọi đến khi app bị force-stop** (hệ thống không giao FCM cho app đã bị buộc dừng).
- Ngoài phạm vi v1: UI `S11` (#49), báo cuộc gọi đến qua `T02b`, lịch sử/gọi lại.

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

## 6. Bản thật (EMULATOR / FIREBASE, #82)

Máy chủ quyết định mọi thứ; app chỉ gọi Cloud Functions (`asia-southeast1`) và đọc `calls/{callId}`.

| Thành phần | Vị trí |
|---|---|
| Máy trạng thái (thuần, test không cần Firebase) | `functions/src/g1_rtc/callCore.ts` |
| Firestore store + đọc `call_policies` (cùng luật với `FirestoreAccessChecker.canCall`) | `functions/src/g1_rtc/callStore.ts` |
| Callable `createCall` `acceptCall` `endCall` `reportCallMedia` `getCallToken`, trigger `onCallPolicyChanged`, quét `sweepRingingCalls` | `functions/src/g1_rtc/calls.ts` |
| Đóng phòng LiveKit ở máy chủ | `functions/src/g1_rtc/livekitAdmin.ts` |
| App: `FirebaseCallLauncher`, `FirebaseCallRemote`, `LiveKitCallMedia`, `FirestoreContactDirectory` | `features/g1_profile_comms/data/` |

- **Dữ liệu:** `calls/{callId}` chỉ máy chủ ghi, hai người trong cuộc đọc (rules). `call_requests` (idempotency) và `call_busy` (một cuộc gọi chưa xong mỗi tài khoản) không client nào đọc/ghi.
- **Token:** chỉ cấp cho người trong cuộc khi cuộc gọi đã `CONNECTING` trở đi, TTL 10 phút, một người một phòng (`call-{callId}`). Mỗi lần xin token đều kiểm lại C02; không còn quyền thì cuộc gọi chuyển `ENDED` / `PERMISSION_REVOKED` và không cấp token.
- **Thu hồi giữa cuộc gọi:** trigger `onCallPolicyChanged` kiểm lại các cuộc gọi chưa xong của cặp đó, kết thúc cuộc gọi không còn được phép và đóng phòng LiveKit (ngắt cả hai participant). Hết hạn theo đồng hồ không đổi document nào nên được chặn ở ba chỗ: TTL token không vượt `expiresAt`; app báo lại máy chủ đúng lúc hết hạn và `reportCallMedia` kiểm lại C02; `sweepRingingCalls` mỗi phút kiểm lại các cuộc gọi đang chạy. TTL token chỉ chặn lần nối mới, không tự ngắt người đã ở trong phòng.
- **`IN_CALL`:** mỗi bên gọi `reportCallMedia` (`CONNECTED` / `RECONNECTING` / `FAILED`) sau khi nối LiveKit; máy chủ chỉ sang `IN_CALL` khi cả hai đã `CONNECTED`.
- **Đổ chuông:** 45 giây. Quá hạn thì `accept` trả `Conflict` và cuộc gọi là `MISSED`; bản quét mỗi phút chốt các cuộc gọi không ai mở.
- **Cuộc gọi đến:** `T02b` ngoài phạm vi, nên S11 tự nghe `calls` có `calleeAccountId` là mình và `RINGING` khi đang mở.
- **Đăng xuất / đổi tài khoản:** `FirebaseCallLauncher` đăng ký cleanup `c11-active-calls`: rời phòng, kết thúc các cuộc gọi đang chạy, và từ lúc đó tới khi T01 đổi phiên thì trả `Unauthenticated`.
- **Quyền hệ thống:** `RECORD_AUDIO` bắt buộc (từ chối thì cuộc gọi kết thúc), `CAMERA` tùy chọn (từ chối thì chỉ có tiếng).

### Cấu hình

```bash
cd functions
cp .env.example .env   # LIVEKIT_URL / LIVEKIT_API_KEY / LIVEKIT_API_SECRET
npm install && npm test   # 12 test máy trạng thái, không cần LiveKit
```

Production: đặt ba biến trên cho Functions (`firebase functions:secrets` hoặc `.env` của project). Thiếu cấu hình thì `getCallToken` trả `NotFound`. `sweepRingingCalls` cần gói Blaze (Cloud Scheduler); không có nó thì vẫn đúng nhờ kiểm hạn lúc `accept`, chỉ cuộc gọi không ai mở nằm `RINGING` lâu hơn.

Spike một người (`spikeToken.ts`) giữ lại để thử LiveKit thủ công.

## 7. Ký duyệt giữa Provider & Consumers

- [ ] Provider đã mở PR kèm unit test cho Fake implementation
- [ ] G3 (`@tkien-ngdinh`) xác nhận chữ ký đủ cho S25
- [ ] G1 xác nhận đủ cho `C18`
