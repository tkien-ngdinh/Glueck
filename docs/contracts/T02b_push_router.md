# Contract: PushEventRouter (`T02b`)

- **Chủ sở hữu (Provider):** `Quỳnh · G4`
- **Bên tiêu thụ (Consumers):** `G1 (C11, C18)`, `G3 (C25)`, `G4 (C02, C09, C10, C23)`, `G5 (T03)`
- **Issue GitHub:** `#26`
- **Vị trí Kotlin Interface:** `app/src/main/java/com/glueck/app/core/contracts/PushEventRouter.kt`
- **Khung Cloud Function:** `functions/src/g4_push/dispatchPushEvent.ts`
- **Trạng thái:** `[x] Chốt chữ ký (Interface) · [x] Bản Fake · [ ] Tích hợp FCM thật (Tuần 2 GĐ2a)`

---

## 1. Mục đích & Ranh giới sở hữu
- `T02b` chuẩn hóa hạ tầng định tuyến thông báo đẩy dùng chung (FCM data-only payload) và kiểm duyệt an toàn trước khi mở màn hình trong app.
- **Tách bạch với `T02a` (G2):** `T02a` chỉ phụ trách lịch nhắc cục bộ trên máy (`AlarmManager`), còn `T02b` phụ trách sự kiện từ máy chủ/người khác gửi tới (`C11`, `C18`, `C25`, `C02`, `T03`).
- **Quy tắc bảo mật tuyệt đối (Zero-PHI/PII in Push):**
    - Payload FCM chỉ dùng **Allowlist 8 trường tối thiểu** (`eventId`, `eventType`, `targetRouteId`, `genericTitleKey`, `occurredAtEpochMillis`, cùng các ID mờ tùy chọn `profileId`, `engagementId`, `senderAccountId`).
    - **Cấm tuyệt đối** đưa tên thuốc, đơn thuốc, bệnh sử, tọa độ GPS hay nội dung tin nhắn riêng vào payload FCM hoặc tiêu đề màn hình khóa.

---

## 2. Bảng ánh xạ `PushEventType` → Quyền C02 → Deep-Link

| `PushEventType` | Luồng | `genericTitleKey` | Kiểm tra quyền khi mở (`AccessChecker`) | Deep-Link (`GlueckScreen`) | `PushRouteDirective` |
|---|---|---|---|---|---|
| `CALL_INCOMING` | `C11` (G1) | `push_title_call_incoming` | `canCall(senderAccountId, currentUid, context)` | `calls/{callId}` | `NAVIGATE` |
| `CALL_REVOKED` | `C11` (G1) | `push_title_call_revoked` | Chỉ kiểm phiên đăng nhập *(bỏ qua `canCall` vì quyền vừa bị thu hồi)* | `calls/{callId}` | `DISCONNECT_CALL` |
| `CALL_MISSED` | `C11` (G1) | `push_title_call_missed` | Kiểm phiên đăng nhập *(gọi lại từ màn C11 kiểm `canCall` lại)* | `calls/{callId}` | `NAVIGATE` |
| `HELP_REQUEST_CREATED` / `CLAIMED` / `UNCLAIMED` | `C18` (G1) | `push_title_help_request` | `checkAccess(PROFILE_CORE, READ)` *(hoặc `CARE_TASKS_HANDOFF, READ` nếu theo đợt `engagementId`)* | `help/{requestId}` | `NAVIGATE` |
| `CHAT_MESSAGE_NEW` | `C25` (G3) | `push_title_chat_message` | `checkAccess(CARE_CHAT, READ)` | `channels/{channelId}` | `NAVIGATE` |
| `ACCESS_CHANGED` | `C02` (G4) | `push_title_access_changed` | Kiểm phiên đăng nhập | `access/{profileId}` | `REFRESH_ACCESS` |
| `SYNC_HINT` | `T03` (G5) | `push_title_sync_hint` | Kiểm phiên đăng nhập | `home` | `TRIGGER_SYNC` |

---

## 3. Quy tắc An toàn & Map lỗi (`ContractError`)
- **Allowlist Sanitizer (`PushPayloadSanitizer` & `dispatchPushEvent.ts`):** Mọi key ngoài danh sách trắng, `genericTitleKey` không khớp `eventType`, hoặc ID chứa khoảng trắng / `..` đều bị chặn và trả về `ContractError.Forbidden` (HTTP `400` trên Functions).
- **Xác minh quyền khi mở:**
    - Chưa đăng nhập (`AuthRepository.currentSession`) → `ContractError.Unauthenticated`.
    - Grant / `CallPolicy` hết hạn theo giờ máy chủ → `ContractError.Expired`.
    - Không có quyền hoặc bị thu hồi → `ContractError.Forbidden`.
    - Chế độ `EMULATOR`/`FIREBASE` trong Tuần 1 (chưa cấu hình FCM thật) → `ContractError.NotFound` (fail-closed, không khởi tạo `FakePushEventRouter`).

---

## 4. Hành vi Fake Implementation & Spark Plan
- `FakePushEventRouter` (bind trong `G4DiModule` khi `DataSourceMode.FAKE`) kiểm tra thật qua `FakeAuthRepository` + `FakeAccessChecker` và phát `PushRouteResult(isSimulated = true)` trên `routedEvents`.
- Khung `functions/src/g4_push/dispatchPushEvent.ts` chạy ở chế độ stub (Spark / Local Emulator), kiểm tra `Authorization: Bearer ...` + payload sạch và trả `200 OK` kèm envelope FCM data-only; việc gọi `admin.messaging()` với FCM token vật lý thuộc Tuần 2 (`GĐ2a`).

---

## 5. Ký duyệt giữa Provider & Consumers
- [x] Provider (`Quỳnh · G4`) mở PR kèm unit test phân tuyến C11/C18/C25 & lọc payload sạch
- [ ] Reviewer (`@nguyenthanhhauyen` — G1) xác nhận enum đủ cho `C11` (`CALL_INCOMING`, `CALL_REVOKED`, `CALL_MISSED`) và `C18`
- [ ] Consumer G3 (`@tkien-ngdinh`) xác nhận đủ cho `C25`