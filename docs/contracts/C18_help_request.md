# Contract: HelpRequestRepository (`C18`)

- **Chủ sở hữu (Provider):** `Uyên - G1`
- **Bên tiêu thụ (Consumers):** `G1 (S18)`
- **Issue GitHub:** `#112`
- **Vị trí Kotlin Interface:** `features/g1_profile_comms/model/G1Models.kt` (`HelpRequestRepository`, nội bộ G1)
- **Trạng thái:** `[x] Bản Fake · [x] Bản Emulator/Firebase (#112)`

---

## 1. Mục đích

Một người trong nhóm chăm sóc nhờ người khác giúp việc (đi mua thuốc, đưa đi khám, ở cùng). Người gửi chọn 1–10 người nhận; **một** người nhận nhận việc, rồi người gửi hoặc người nhận việc đánh dấu xong. Kết quả chỉ là trạng thái yêu cầu, **không chứng minh việc chăm sóc đã xảy ra**.

## 2. Trạng thái

`WAITING` → `CLAIMED` → `COMPLETED`; người gửi hủy được từ `WAITING`/`CLAIMED` → `CANCELLED`. Trạng thái xong là cuối. Mỗi thay đổi tăng `revision` một đơn vị; `claim(requestId, baseRevision)` thua (`Conflict`) nếu `revision` đã đổi.

## 3. Bản thật: `help_requests/{requestId}`

| Trường | Ý nghĩa |
|---|---|
| `requesterAccountId`, `recipientAccountIds`, `participants` | người gửi, 1–10 người nhận, và cả hai gộp (để truy vấn `array-contains`) |
| `profileId` | hồ sơ đang chọn của người gửi lúc gửi; quyết định quyền và để `T02b` định tuyến push |
| `reason` | `PICK_UP_ITEMS` `TRANSPORT` `KEEP_COMPANY` `OTHER` |
| `note` | tối đa 500 ký tự. **Không đưa vào push.** |
| `status`, `claim {accountId, claimedAtEpochMillis}`, `revision` | trạng thái |
| `locationShare {shareId, mode, createdAtEpochMillis, expiresAtEpochMillis}` | tùy chọn; thẻ C24 của người gửi, **không có tọa độ**; `profileId` là của yêu cầu |
| `createdAtEpochMillis`, `respondByEpochMillis` | hạn phản hồi 15 phút; sau đó S18 nhắc người gửi liên hệ người khác |

## 4. Ghi qua server (`POST /help/*`)

App chỉ **đọc** `help_requests` (listener Firestore); rules chặn mọi lệnh ghi từ client. Mỗi thay đổi là một route trên server Render (Bearer Firebase ID Token), chạy trong một transaction Firestore.

| Route | Body | Điều kiện |
|---|---|---|
| `/help/create` | `requestId`, `recipientAccountIds`, `profileId`, `reason`, `note`, `locationShare?` | `profileId` bắt buộc; người gửi là chủ hồ sơ hoặc có `WRITE` trên `PROFILE_CORE`, `CARE_TASKS_HANDOFF` hoặc `SUPPORT_SHIFTS`; C02 `call_policies` **của đúng `profileId`** cho phép người gửi → từng người nhận |
| `/help/claim` | `requestId`, `baseRevision` | là người nhận, C02 người gửi → người nhận còn hiệu lực trên hồ sơ đó, người nhận có `WRITE` (như `/help/create`), còn `WAITING` đúng `revision` |
| `/help/cancel` | `requestId` | chỉ người gửi |
| `/help/complete` | `requestId` | người gửi, hoặc người nhận việc khi còn đủ hai điều kiện của `/help/claim` |

- **Trả lời:** `{"ok":true,"request":{...}}`; lỗi dùng cùng dạng và mã như `/calls/*` (C11 mục 6.1).
- **C02:** đọc trong cùng transaction với lệnh ghi, nên quyền thu hồi sau lúc gửi chặn được việc nhận và hoàn tất.
- **Idempotency:** `requestId` do app sinh. Gửi lại cùng hồ sơ và nội dung trả về yêu cầu đã lưu; hồ sơ hoặc nội dung khác trên cùng ID là `Conflict`. Nhận lại hoặc đóng lại việc của chính mình trả về kết quả cũ.

## 5. Push `T02b`

| Sự kiện | Gửi cho | Khi |
|---|---|---|
| `HELP_REQUEST_CREATED` | các người nhận | tạo mới |
| `HELP_REQUEST_CLAIMED` | người gửi | có người nhận việc |

- Server lưu `help_events/{eventId}` (`help-created-{requestId}`, `help-claimed-{requestId}`) **cùng transaction** với thay đổi rồi gửi ngay. Gửi hỏng hoặc server dừng giữa chừng thì bộ quét (30 giây, và lúc khởi động) gửi lại cho tới khi mọi người nhận đã có hoặc bị C02 từ chối, tối đa 24 giờ. `eventId` ổn định nên `push_inbox` chống giao trùng.
- Payload chỉ có ID mờ (`eventId`, `targetRouteId` = `requestId`, `profileId`), không có ghi chú hay tên. Quyền kiểm như `/dispatchPushEvent`: người gây sự kiện cần `WRITE`, người nhận cần `READ PROFILE_CORE`. `/help/claim` đòi `WRITE` trong cùng transaction, nên việc đã được nhận thì người gửi được báo (trừ khi quyền bị thu hồi trước lúc gửi).
- `HELP_REQUEST_UNCLAIMED` chưa dùng.

## 6. Code và kiểm thử

- Server: `functions/src/g1_help/` (`helpCore.ts`, `helpRoutes.ts`, test `helpRoutes.test.ts`).
- App: `features/g1_profile_comms/data/FirestoreHelpRequestRepository.kt` (đọc Firestore, ghi qua `CallBackendApi`).
- Test: `FirestoreHelpRequestRepositoryTest`, `firebase/tests/help.rules.test.mjs` (rules, cần Firestore Emulator).

## Dự phòng trên S18 (#128)

- `NEED_FOLLOW_UP` là trạng thái **suy ra trên máy**, không lưu server: `status == WAITING` và đã quá `respondByEpochMillis` (`HelpRequest.needsFollowUp`). Người gửi thấy thẻ cảnh báo kèm nút quay số.
- Nút **Gọi điện thoại** (`Intent.ACTION_DIAL`, không điền sẵn số vì danh bạ chưa có số điện thoại) hiện khi mất mạng, gửi lỗi mạng hoặc cần theo dõi.
- Đính vị trí: chỉ khi người gửi tự bật cho từng yêu cầu. S18 tạo một phiên C24 `SNAPSHOT` 15 phút với người nhận (tối đa 3) làm người xem và gửi `locationShare` cùng yêu cầu. Không lấy được vị trí thì yêu cầu vẫn được gửi.
- Server chỉ nhận `shareId` từ app: phiên `profiles/{profileId}/location_sessions/{shareId}` phải do người gửi tạo, đúng hồ sơ, chưa bị dừng/thu hồi và có đủ người nhận trong danh sách người xem; `mode` và thời hạn lấy từ phiên.
- Người nhận bấm **Xem vị trí** trên thẻ: app đọc đúng `shareId` qua `getVisibleSessions` của C24 rồi mở bản đồ. Phiên hết hạn, bị dừng hoặc thiếu quyền `LOCATION_SHARING` thì không có tọa độ.
- Một lần gửi giữ cố định `requestId`, hồ sơ, nội dung và thẻ; thử lại gửi đúng bản đó. Bị từ chối thì dừng phiên vị trí ngay. Không nhận được trả lời thì giữ để thử lại; nếu bỏ (sửa bản nháp, đổi hồ sơ, rời màn) thì chờ 60 giây xem yêu cầu có xuất hiện không rồi mới dừng phiên; nếu đọc lỗi tạm thời trong lúc chờ thì đăng ký lại listener (mỗi 5 giây), hết 60 giây vẫn chưa thấy mới dừng. Đổi tài khoản thì dừng phiên chưa xác nhận.
- Đọc vị trí máy qua `core/contracts/CurrentLocationProvider` (không phụ thuộc gói G5).
