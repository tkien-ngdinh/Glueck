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
| `profileId` | hồ sơ đang chọn của người gửi lúc gửi; `T02b` cần để định tuyến push. Có thể `null` |
| `reason` | `PICK_UP_ITEMS` `TRANSPORT` `KEEP_COMPANY` `OTHER` |
| `note` | tối đa 500 ký tự. **Không đưa vào push.** |
| `status`, `claim {accountId, claimedAtEpochMillis}`, `revision` | trạng thái |
| `createdAtEpochMillis`, `respondByEpochMillis` | hạn phản hồi 15 phút; sau đó S18 nhắc người gửi liên hệ người khác |

- **Rules (`firestore.rules`, `g1HelpCreation`, `g1HelpTransition`)** là máy trạng thái: chỉ người gửi tạo (`WAITING`, `revision` 1), và nếu có `profileId` thì người gửi phải là chủ hồ sơ đó hoặc có `WRITE` trên `PROFILE_CORE`, `CARE_TASKS_HANDOFF` hoặc `SUPPORT_SHIFTS` (cùng điều kiện T02b đòi ở người gửi, nên không thể gắn push vào hồ sơ của người khác); chỉ người nhận nhận việc, đúng tên mình, khi còn `WAITING`; chỉ người gửi hủy; người gửi hoặc người nhận việc đánh dấu xong; mọi trường khác bất biến; không xóa. Người ngoài không đọc được.
- **C02:** rules không truy vấn được `call_policies`, nên app kiểm `AccessChecker.canCall` trước khi tạo (từng người nhận) và trước khi nhận việc. Một client giả mạo vẫn tạo được tài liệu cho người bất kỳ trong phạm vi hồ sơ của mình, nhưng `T02b` từ chối giao push cho ai C02 không cho phép, nên không ai bị báo.
- **Idempotency:** `requestId` do app sinh. Gửi lại cùng nội dung trả về yêu cầu đã lưu và không push lại; nội dung khác trên cùng ID là `Conflict`.
- **Giao dịch:** mỗi thay đổi là một `runTransaction` (đọc, quyết định, ghi), nên hai người nhận cùng bấm chỉ một người thắng.

## 4. Push `T02b`

| Sự kiện | Gửi cho | Khi |
|---|---|---|
| `HELP_REQUEST_CREATED` | các người nhận | sau khi tạo mới (không gửi lại khi retry) |
| `HELP_REQUEST_CLAIMED` | người gửi | sau khi có người nhận việc |

Payload chỉ có ID mờ (`eventId`, `targetRouteId` = `requestId`, `profileId`), không có ghi chú hay tên. Server `/dispatchPushEvent` kiểm quyền `WRITE` của người gọi và `READ PROFILE_CORE` của người nhận theo C02. Push là best effort: gửi hỏng không làm hỏng thay đổi, S18 vẫn đọc Firestore. `HELP_REQUEST_UNCLAIMED` chưa dùng.

## 5. Code và kiểm thử

- App: `features/g1_profile_comms/data/FirestoreHelpRequestRepository.kt` (kèm `HelpRequestStore`, `HelpPushNotifier` để test không cần Firebase). `UnavailableHelpRequestRepository` đã bỏ.
- Test: `FirestoreHelpRequestRepositoryTest` (logic + push), `firebase/tests/help.rules.test.mjs` (rules, cần Firestore Emulator).
