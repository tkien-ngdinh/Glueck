# Contract: PushEventRouter (`T02b`)

- **Chủ sở hữu (Provider):** `Quỳnh · G4`
- **Bên tiêu thụ (Consumers):** `G1 (C11, C18)`, `G3 (C25)`, `G4 (C02, C09, C10, C23)`, `G5 (T03)`
- **Issue GitHub:** `#26`
- **Vị trí Kotlin Interface:** `app/src/main/java/com/glueck/app/core/contracts/PushEventRouter.kt`
- **Khung Cloud Function:** `functions/src/g4_push/dispatchPushEvent.ts`
- **Trạng thái:** `[x] Chốt chữ ký (Interface) · [x] Bản Fake · [x] Hoàn thiện FCM Functions, Rules & Android FCM Router (#81)`

---

## 1. Mục đích & Ranh giới sở hữu
- `T02b` chuẩn hóa hạ tầng định tuyến thông báo đẩy dùng chung (FCM data-only payload) và kiểm duyệt an toàn trước khi mở màn hình trong app.
- **Tách bạch với `T02a` (G2):** `T02a` chỉ phụ trách lịch nhắc cục bộ trên máy (`AlarmManager`), còn `T02b` phụ trách sự kiện từ máy chủ/người khác gửi tới (`C11`, `C18`, `C25`, `C02`, `T03`).
- **Quy tắc bảo mật tuyệt đối (Zero-PHI/PII in Push):**
  - Payload FCM chỉ dùng **Allowlist 9 trường tối thiểu** (`eventId`, `eventType`, `targetRouteId`, `genericTitleKey`, `occurredAtEpochMillis`, các ID mờ theo ngữ cảnh `profileId`, `engagementId`, `senderAccountId`, và `recipientAccountId` do server tự đóng dấu theo từng người nhận để chống lộ thông báo chéo trên máy dùng chung).
  - **Cấm tuyệt đối** đưa tên thuốc, đơn thuốc, bệnh sử, tọa độ GPS hay nội dung tin nhắn riêng vào payload FCM hoặc tiêu đề màn hình khóa.

---

## 2. Bảng ánh xạ `PushEventType` → Trường bắt buộc → Quyền C02 → Deep-Link

Mọi sự kiện đều bắt buộc 5 trường nền: `eventId`, `eventType`, `targetRouteId`, `genericTitleKey`, `occurredAtEpochMillis`. Ngoài ra, các trường ngữ cảnh bắt buộc theo từng `eventType` được áp dụng đồng nhất ở cả `PushPayloadSanitizer` (Android) và `validateAndBuildPushPayload` (Functions):

| `PushEventType` | Luồng | `genericTitleKey` | Trường ngữ cảnh bắt buộc | Kiểm tra quyền khi mở (`AccessChecker`) | Deep-Link (`GlueckScreen`) | `PushRouteDirective` |
|---|---|---|---|---|---|---|
| `CALL_INCOMING` | `C11` (G1) | `push_title_call_incoming` | `senderAccountId` | `canCall(senderAccountId, currentUid, context)` | `calls/{callId}` | `NAVIGATE` |
| `CALL_MISSED` | `C11` (G1) | `push_title_call_missed` | `senderAccountId` | `canCall(senderAccountId, currentUid, context)` *(chặn mở nếu quyền gọi đã thu hồi/hết hạn sau khi push gửi)* | `calls/{callId}` | `NAVIGATE` |
| `CALL_REVOKED` | `C11` (G1) | `push_title_call_revoked` | *(Không)* | Chỉ kiểm phiên đăng nhập *(bỏ qua `canCall` vì quyền vừa bị thu hồi)* | `calls/{callId}` | `DISCONNECT_CALL` |
| `HELP_REQUEST_CREATED` / `CLAIMED` / `UNCLAIMED` | `C18` (G1) | `push_title_help_request` | `profileId` | `checkAccess(PROFILE_CORE, READ)` *(hoặc `CARE_TASKS_HANDOFF, READ` nếu theo đợt `engagementId`)* | `help/{requestId}` | `NAVIGATE` |
| `CHAT_MESSAGE_NEW` | `C25` (G3) | `push_title_chat_message` | `profileId` | `checkAccess(CARE_CHAT, READ)` | `channels/{channelId}` | `NAVIGATE` |
| `ACCESS_CHANGED` | `C02` (G4) | `push_title_access_changed` | *(Không)* | Kiểm phiên đăng nhập | `access/{profileId}` | `REFRESH_ACCESS` |
| `SYNC_HINT` | `T03` (G5) | `push_title_sync_hint` | *(Không)* | Kiểm phiên đăng nhập | `home` | `TRIGGER_SYNC` |

---

## 3. Quy tắc An toàn & Map lỗi (`ContractError`)
- **Allowlist & Required-Field Sanitizer (`PushPayloadSanitizer` & `dispatchPushEvent.ts`):** Mọi key ngoài danh sách trắng, thiếu trường ngữ cảnh bắt buộc theo `eventType`, `genericTitleKey` không khớp `eventType`, hoặc ID chứa khoảng trắng / `..` đều bị chặn và trả về `ContractError.Forbidden` (HTTP `400` trên Functions).
- **Xác minh quyền khi mở:**
  - Chưa đăng nhập (`AuthRepository.currentSession`) → `ContractError.Unauthenticated`.
  - Grant / `CallPolicy` hết hạn theo giờ máy chủ → `ContractError.Expired`.
  - Không có quyền hoặc đã bị thu hồi sau khi push được gửi → `ContractError.Forbidden`.
  - Chế độ `EMULATOR`/`FIREBASE` trong `#26` (chưa cấu hình FCM thật) → `ContractError.NotFound` (fail-closed, không khởi tạo `FakePushEventRouter`).

---

## 4. Hành vi Fake Implementation & Spark Plan
- `FakePushEventRouter` (bind trong `G4DiModule` khi `DataSourceMode.FAKE`) kiểm tra thật qua `FakeAuthRepository` + `FakeAccessChecker` và phát `PushRouteResult(isSimulated = true)` trên `routedEvents`.
- Khung `functions/src/g4_push/dispatchPushEvent.ts` chạy ở chế độ stub (Spark / Local Emulator), kiểm tra `Authorization: Bearer ...` + allowlist + trường bắt buộc và trả `200 OK` kèm envelope FCM data-only; việc gọi `admin.messaging()` với FCM token vật lý thực hiện ở `#54`.

---


### 4.1. Đường triển khai chính & Kiểm thử CI không nâng Blaze (`#81`)
- **Đường triển khai chính (miễn phí 100%, không cần Blaze / thẻ thanh toán):** **Render Free Tier** chạy `functions/src/g4_push/standaloneServer.ts` (`node:http` thuần + `firebase-admin/messaging` trên gói Spark, giới hạn body 64KB trả HTTP `413` và rate-limit 30 req/phút theo `callerUid` lưu trong bộ nhớ theo từng instance — reset khi Render khởi động lại, phù hợp với mô hình 1 instance trên Render Free Tier).
- **Wrapper tương thích Firebase Emulator:** `dispatchPushEvent` trong `functions/src/index.ts` chỉ là lớp bọc mỏng gọi chung đúng hàm `handleDispatchPushHttp` để chạy đồng nhất trên Firebase Local Emulator và giữ cùng cấu trúc với `g1_rtc`.
- **Kiểm thử tự động trên CI (`.github/workflows/functions-ci.yml`):**
  - Kích hoạt trên cả `functions/**` và `firebase/**`.
  - Job `build-and-lint`: typecheck (`tsc --noEmit`), build, và chạy unit tests (`callCore.test.js`, `pushCore.test.js`).
  - Job `emulator-rules-and-push-e2e`: chạy `firebase emulators:exec` kiểm `firebase/tests/push.rules.test.mjs`, `firebase/tests/firestore.rules.test.mjs` và `functions/src/g4_push/pushEmulator.e2e.mjs` phủ **cả hai đường** (`handleDispatchPushHttp` lẫn HTTP server thật của `standaloneServer.ts`).
- **Quy tắc bảo mật & Vòng đời thiết bị Android:**
  - `users/{uid}/fcm_tokens/{tokenId}` (`tokenId = SHA-256(token)`): Chỉ chính chủ `uid` đọc/ghi/xóa; `FcmTokenManager.start()` (gọi từ `GlueckApplication`) tự đăng ký token khi đăng nhập/đổi tài khoản, lưu bền vững `(uid, tokenId)` qua `SharedPreferences`, và khi đăng xuất/đổi phiên sẽ xóa trên Firestore đồng thời gọi `FirebaseMessaging.deleteToken()` để vô hiệu hóa token cũ trên máy dùng chung.
  - `users/{uid}/push_inbox/{dedupeDocId}` (`dedupeDocId = SHA-256(callerUid + eventId)`): Server dùng transaction theo trạng thái `fcmStatus` (`PENDING` → `DELIVERED` | `FAILED`): chỉ dedupe khi đã `DELIVERED`, cho phép retry gửi lại khi FCM lỗi tạm thời mà không gửi trùng tới người nhận đã thành công; chỉ chính chủ `uid` được đọc.
  - `MainActivity` đọc `Intent` từ thông báo qua `openPushEvent`, kiểm lại quyền C02 qua `PushEventRouter.routeRawData` tại thời điểm bấm (bao gồm đối chiếu `recipientAccountId == session.uid`) trước khi điều hướng trong `GlueckApp`.
  - Quyền người gọi `HELP_REQUEST_*` theo ma trận C02: yêu cầu `WRITE` trên `PROFILE_CORE`, `CARE_TASKS_HANDOFF` hoặc `SUPPORT_SHIFTS` (khớp `EXTERNAL_HELPER` nhận ca/việc đúng đợt `C10`, chặn tài khoản chỉ đọc `VIEW_ONLY` hoặc lệch `engagementId`).
  - `CALL_REVOKED`: Server chỉ phát khi document `calls/{callId}` tồn tại và người nhận thuộc `participants`; consumer C11 chỉ ngắt cuộc gọi khi `targetRouteId` khớp cuộc gọi đang diễn ra.
## 5. Ký duyệt giữa Provider & Consumers
- [x] Provider (`Quỳnh · G4`) mở PR kèm unit test phân tuyến C11/C18/C25, thu hồi quyền sau push & lọc payload sạch
- [ ] Reviewer 1-1 (`@TLXT`) duyệt contract, sanitizer và khung `dispatchPushEvent.ts`