# Sườn Chuẩn Bị Vấn Đáp Cho 4 Thành Viên (`G1, G2, G4, G5`) — **Glueck (`CSC13009`)**

> **Mục đích:** Tài liệu sườn cô đọng để **Uyên, Tân, Quỳnh, Diệp** tự rà soát lại phần mình làm, tự viết/nói thành câu trả lời hoàn chỉnh bằng ngôn ngữ của mình trước khi thầy hỏi trực tiếp trên **App – Code – Git**.  
> **Lưu ý từ bảng điểm lớp trước (`h07-GK` & `Project`):** Thầy hỏi để kiểm tra **bạn có thật sự tự code phần của mình không**, có hiểu **lý do kỹ thuật** và **chủ điểm môn học (`W01–W11`)** đằng sau code không. Không cần học thuộc lòng văn mẫu — chỉ cần làm theo **3 bước tự ôn (30–45 phút/người)** dưới đây:
> 1. **Đọc mục A & B** của gói mình, mở thử từng file theo số dòng trên IDE để nhớ vị trí code.
> 2. **Tự trả lời thành tiếng mục C** (mỗi câu 2–3 ý ngắn gọn: *làm gì → dùng công nghệ nào của môn học → tại sao làm vậy*).
> 3. **Nếu thầy hỏi câu chung về tổng thể app** *(ví dụ: "Sao có vài màn G5/G1 chưa chạy Firebase?")*: Nhớ đáp đúng 1 ý thống nhất với Kiên — *"25/25 màn đều đã xong UI Figma + `DataSourceMode.FAKE` (5 màn/người); đến `main` (`1b9b878`) đã `41/45 issues Done`, `403/403` unit tests và `48/48` Rules E2E pass. Buổi Milestone hôm nay ưu tiên nghiệm thu các luồng lõi chạy thật `FIREBASE` (và `C11` LiveKit qua Emulator `0.0.0.0`), phần real mở rộng và `T02b` FCM (`PR #105` giữ Draft sau demo) chốt nốt trước đóng băng 20/12."*

---

## 1. Nguyễn Thanh Hạ Uyên (`G1` · `nguyenthanhhauyen`)
**Phạm vi sở hữu:** `C01` (Hồ sơ & Kho tài liệu), `C11` (Gọi Video/Audio 1–1 LiveKit), `C16` (Không gian riêng tư), `C18` (Yêu cầu trợ giúp), `C19` (Bộ hồ sơ ngoại tuyến) + Nền **`T01` (Auth/Session)** + **CI/CD & Release Lead**.

### A. Điểm sáng & Chủ điểm môn học phải nói được
- **`T01` Auth & Cleanup (`W08` Firebase Auth):** Quản lý vòng đời đăng nhập và `SessionCleanupRegistry` (tự động xóa sạch dữ liệu phiên nhạy cảm khi đăng xuất/đổi người dùng).
- **`C16` Bảo mật Sinh trắc (`W10` Biometric Auth):** Kết hợp `BiometricPrompt` với mã hóa cục bộ **AES-GCM** sử dụng khóa trong **Android Keystore phần cứng**.
- **`C19` Bộ hồ sơ ngoại tuyến (`W08` Services/WorkManager):** Tải đóng gói hồ sơ kèm manifest & **SHA-256 checksum** để kiểm tra toàn vẹn tệp khi mở lại lúc mất mạng.
- **`C11` Gọi Video 1–1 Real-time (`#82` Done):** Dùng **LiveKit Android SDK** + server cấp token có kiểm tra quyền `CallPolicy` (tách biệt với quyền đọc hồ sơ y tế) và ngắt cuộc gọi khi bị thu hồi quyền. *(Note thực tế trên `main` `e6b3973`: Project Firebase đang dùng gói **Spark Free** chưa bật Blaze nên Cloud Functions chưa lên Cloud; gọi `C11` thật chỉ chạy khi nối **Emulator `0.0.0.0` (`PR #102`) + LiveKit Cloud** và máy nhận `S11` mở sẵn do `T02b` FCM đang ở `PR #105`)*.
- **Lưu ý G1 còn `Unavailable` ở real mode:** `TimelineAdapter` (`C01`, `ProfileViewModel` tự ẩn mượt) và `HelpRequestRepository` (`C18`) đang bind `Unavailable*` trong `G1DiModule` (L123–208).

### B. Shortcut Code & PR chính chủ (Mở ngay khi thầy kiểm tra Git/Code)
- **PR tiêu biểu đã merge:** `#88` (`T01 + C01` thật), `#91` (`C16 + C19` thật), `#94` (`C11` LiveKit `#82`), `#98` (5 màn `G1` + Account UI `#73`).
- **Files cần mở thuộc vị trí (kèm số dòng):**
  - `app/src/main/java/com/glueck/app/core/auth/FirebaseAuthRepository.kt` & `SessionCleanupRegistry.kt`
  - `.../features/g1_profile_comms/ui/privacy/DeviceAuth.kt` (`authenticateDevice` L18, `BiometricPrompt.AuthenticationCallback` L34)
  - `.../features/g1_profile_comms/data/EncryptedPrivateSpaceRepository.kt` (`EncryptedPrivateSpaceRepository` L26)
  - `.../features/g1_profile_comms/data/FileOfflinePackRepository.kt` (`FileOfflinePackRepository` L56, SHA-256 `hash` L523)
  - `.../features/g1_profile_comms/data/LiveKitCallMedia.kt` (`LiveKitCallMedia` L39) & `FirebaseCallLauncher.kt` (L27) & `functions/src/g1_rtc/`

### C. Sườn câu hỏi thầy có thể hỏi (Tự gạch đầu dòng câu trả lời)
1. *Tại sao C16 đã dùng BiometricPrompt rồi còn phải mã hóa AES-GCM bằng Android Keystore?*  
   → Gợi ý: Biometric chỉ là cổng xác thực UI; nếu máy bị root/truy cập file thô, dữ liệu vẫn phải nằm ở dạng mã hóa AES-GCM và key lưu trong Keystore phần cứng.
2. *Nếu người dùng đang tải bộ hồ sơ C19 mà rớt mạng giữa chừng hoặc tệp bị lỗi thì xử lý sao?*  
   → Gợi ý: `OfflinePackDownloadWorker` (WorkManager) tự resume khi có mạng và đối chiếu mã băm SHA-256 trước khi cho mở offline.
3. *Nếu đang gọi LiveKit C11 mà chủ hồ sơ thu hồi quyền thì cuộc gọi có tiếp tục được không?*  
   → Gợi ý: Không; token server và listener `CallPolicy` (`FirebaseCallLauncher`) kiểm tra theo thời gian thực và ngắt phòng gọi ngay khi quyền bị thu hồi.
4. *Vai trò CI/CD Lead của em vận hành như thế nào trong repo?*  
   → Gợi ý: `android-ci.yml` (unit test, lint, build APK artifact), `functions-ci.yml`, `secret-scan.yml` chặn commit file mật (`google-services.json`, `.env`).

### D. Checklist Riêng Cho Uyên Khi Ngồi Bấm Máy Song Song Với Kiên (Live Demo)
- **Trước giờ lên demo (verify trên `main` `1b9b878` — `#85`):**
  1. Đã merge xong `#75/#99`, `#77/#100`, `#79/#96`, `#80/#101`, `#83`, `#84/#103`, `PR #102` và `PR #104` (dòng Ngôn ngữ riêng + giãn nút `S04`); hiện chỉ giữ `PR #105` (`#81` FCM) ở Draft chờ merge ngay sau demo.
  2. Chuẩn bị 2 máy Android thật: máy chính chiếu thầy đăng nhập **`owner@glueck.local`** (nhớ bật khóa màn hình/vân tay cho `BiometricPrompt` `C16`), máy phụ của Uyên đăng nhập **`external_helper@glueck.local`** (bắt buộc email `DemoAccounts` để có `activeProfileId = "profile-self-001"` + `CareRole.OWNER`; nếu dùng APK `FAKE` dự phòng thì chạm logo Login chọn *"Chủ hồ sơ"*), tắt hết thông báo cá nhân, và **nạp sẵn `dav_catalog.sqlite` + `.sha256` vào `filesDir`** của máy demo.
  3. Ghim sẵn dữ liệu cho `profile-self-001`: đơn thuốc mẫu `C03`, **liều `S04` tạo đúng ngày `18/12`** (liều ngày cũ trong Firestore hết hạn lúc 0h; `FAKE` đã fix ở `PR #104`), **copy sẵn `householdId` cho `S05`**, bộ offline `C19`, chỉ số `C07` + **WHO `C08` trên `profile-self-001`**, và **`visit-01` cho `S06`**. Nếu muốn demo thật `C11` LiveKit thì phải chạy nối **Emulator `0.0.0.0` + LiveKit Cloud** và mở sẵn `S11` trên máy Uyên.
- **Quy tắc tay bấm lúc Kiên thuyết minh:**
  1. **Đi đúng 4 Cảnh theo nhịp Kiên nói** — không bấm nhanh vượt lời thoại của Kiên, cũng không bấm thừa sang màn ngoài kịch bản. Vào **`SettingsScreen` qua Avatar trên `S13` Home** (vì `TopAppBar` nút Quả cầu ẩn ở các màn full-screen Figma) rồi bấm thẳng dòng **`"Ngôn ngữ"`** riêng (đã tách ở `PR #104`) để mở dialog đổi VI/EN.
  2. **Vùng CẤM BẤM trên APK `FIREBASE` / `EMULATOR` (`main` `1b9b878`):** Tuyệt đối **không bấm** vào `C14` AI, `C24` GPS, `C12/C15` (còn `Unavailable*` ở `G5DiModule`), `C18` Trợ giúp (`G1`), `S20` Mục tiêu (bị chặn `supportsLive = false` ở `G3NavGraph`), các nút ghi ở `S10/S22/S23`, `S17` nút Xem/Áp dụng, hoặc 4 nút phụ trên `S05` — và **không bấm gọi `C11`** nếu chạy APK `FIREBASE` Spark thuần hoặc `FAKE` không nối Emulator `0.0.0.0`.
  3. **Khi chuyển cảnh Ngắt mạng (`C19`):** Kéo thanh thông báo bật Chế độ máy bay thật nhanh rồi mở ngay tab Hồ sơ → Bộ ngoại tuyến; sau khi Kiên nói xong phần offline thì bật lại Wi-Fi/4G ngay để kịp chạy Cảnh 4 (`C25` Chat & `C06` PDF). Lưu ý ở `S07` màn mở đầu là form nhập (nút `Lịch sử` mới có biểu đồ), còn ở `S06` nút Mở/Chia sẻ PDF và lọc loại trừ nằm ở phần cuộn xuống dưới.

---

## 2. Trần Lê Xuân Tân (`G2` · `TLXT`)
**Phạm vi sở hữu:** `C03` (Nhập thuốc OCR & DAV 55k), `C04` (Điều phối đợt uống thuốc), `C05` (Kho thuốc gia đình), `C17` (Đối chiếu đơn tái khám), `C21` (Sổ tiêm chủng) + Nền **`T02a` (AlarmManager)** + **QA Automation & DAV Data Lead**.

### A. Điểm sáng & Chủ điểm môn học phải nói được
- **`C03` OCR + 55.030 ID thuốc DAV (`W07` SQLite):** Dùng **chụp/chọn ảnh qua `FileProvider` (`C03PhotoProvider`) + `ML Kit Text Recognition`** đọc đơn thuốc, sau đó tra cứu cục bộ trên **55.030 dòng danh mục Cục Quản lý Dược (DAV)** bằng **SQLite FTS5** (tốc độ dưới 10ms offline) kèm xác minh **SHA-256** sidecar (lưu ý file catalog nằm ngoài APK và cần provision vào `filesDir`).
- **`T02a` Nhắc lịch bền vững (`W08` Local Notification & BroadcastReceiver):** Đặt lịch bằng `AlarmManager` (xử lý `ExactAlarm`, vượt **Doze Mode**) kèm `BootCompletedReceiver` và `TimeChangeReceiver` để khôi phục lịch nhắc khi máy reboot hoặc đổi múi giờ.
- **`C04` & `C05` Chống trừ kho trùng lặp (`W08` Firestore Transaction):** Dùng transaction kết hợp khóa chống trùng (`occurrenceId` / `g2_intake_postings`) để dù 2 người nhà bấm xác nhận cùng lúc cũng chỉ trừ tồn kho đúng 1 lần.

### B. Shortcut Code & PR chính chủ (Mở ngay khi thầy kiểm tra Git/Code)
- **PR tiêu biểu:** `#44` (DAV FTS5 catalog), `#86` (`T02a` Alarm + DAV), `#93` (G2 OCR, kho thuốc, tiêm chủng `#74`), `#99` (`#75` UI 5 màn G2 — đã merge) + fix `#102/#103/#104` (giữ `householdId`, polish S04/S05/S21, giãn nút `S04` & nhắc ngày trước ở `FAKE`). *(Lưu ý thực tế ở `FIREBASE`: `S04` cần liều đúng ngày `18/12`; trên `S05`, thống kê tuần `"Đã nhập 12 / Đã cấp 8 hộp"` là số mẫu cố định, 4 nút phụ + nút `S17` chưa nối action).*
- **Files cần mở thuộc vị trí (kèm số dòng `main` `1b9b878`):**
  - `.../features/g2_medication/data/DavCatalogDao.kt` (`DavCatalogDao` L28, `search` L40, `prepare()` kiểm tra SHA-256 L95)
  - `.../features/g2_medication/data/AndroidLocalReminderScheduler.kt` (L18) & `core/notification/BootCompletedReceiver.kt`
  - `.../features/g2_medication/data/FirestoreG2Store.kt` (`createIntake` L100, `reviseIntake` L158)
  - `.../features/g2_medication/data/MedicationOcr.kt`

### C. Sườn câu hỏi thầy có thể hỏi (Tự gạch đầu dòng câu trả lời)
1. *Tại sao danh mục 55.030 thuốc DAV lại dùng SQLite FTS5 tách riêng ngoài Room (`GlueckDatabase`)?*  
   → Gợi ý: Đây là dữ liệu tham chiếu tĩnh dung lượng lớn (immutable read-only, mở qua `BundledSQLiteDriver` với `?immutable=1` + `mmap_size`), tách riêng giúp không làm phình/migrate nhầm Room database giao dịch (`SyncOutbox`) và dễ kiểm tra toàn vẹn bằng SHA-256.
2. *Nếu điện thoại người lớn tuổi hết pin tắt nguồn bật lại thì báo thức uống thuốc có mất không?*  
   → Gợi ý: Không, nhờ `BootCompletedReceiver` (và `TimeChangeReceiver`) lắng nghe sự kiện hệ thống rồi gọi `ReminderReconcileRunner` đọc lại `LocalReminderStore` đặt lịch lại với `AlarmManager`.
3. *Làm sao ngăn OCR nhận diện sai tên thuốc gây nguy hiểm cho người dùng?*  
   → Gợi ý: OCR chỉ tạo bản nháp và trả danh sách ứng viên khớp đa thuộc tính từ DAV; bắt buộc người dùng rà lại và bấm xác nhận từng dòng, đặc biệt hóa đơn mua thuốc (`bill`) chỉ nhập kho chứ không tự tạo lịch uống.

---

## 3. Đỗ Quỳnh (`G4` · `doquynh1`)
**Phạm vi sở hữu:** `C02` (Chia sẻ hồ sơ & Phân quyền RBAC), `C09` (Kế hoạch chăm sóc & Bàn giao ca), `C10` (Đợt hỗ trợ & Phân ca), `C22` (Mượn thiết bị QR), `C23` (Thay ca hỗ trợ) + Nền **`T02b` (FCM Push Router)** + **BE Lead, Security & BA Logic**.

### A. Điểm sáng & Chủ điểm môn học phải nói được
- **`C02` Phân quyền 5 vai trò & Server-side Enforcement (`W08` Firebase Security):** Kiểm soát 5 vai trò (`OWNER`, `CARE_RECIPIENT`, `FAMILY_CAREGIVER`, `EXTERNAL_HELPER`, `VIEW_ONLY`) đồng bộ cả ở Kotlin Contract (`FirestoreAccessChecker`) lẫn **hơn 900 dòng `firestore.rules` và `storage.rules`**. Quyền cấp theo `Scope × Action` và có **TTL (thời hạn)**; thu hồi quyền phát sinh hiệu lực tức thì.
- **`C09` Sổ bàn giao bất biến (`append-only`):** Mọi bản bàn giao ca không cho phép ghi đè/xóa lịch sử cũ; nếu cần sửa đổi phải ghi thêm `addendum` có dấu thời gian và người ghi.
- **`T02b` FCM Push Event Router (`W08` Remote Notifications — `PR #105` `#81` giữ Draft sau demo):** Nguyên tắc **Zero-PII Push** (`PushPayloadSanitizer`) — thông báo đẩy chỉ mang mã sự kiện/ID để app tự fetch theo quyền, tuyệt đối không nhúng tên bệnh/thuốc/tọa độ vào payload FCM. Đã hoàn thiện `21/21` Functions unit tests + `8/8` (`50/50`) Rules + `1/1` Emulator push E2E + `standaloneServer.ts` (chạy được với Spark Free). *(Trên `main` `1b9b878`, `G4DiModule` L98–155 vẫn bind `UnavailablePushEventRouter`, còn `C10/C22/C23` fail closed trong `FirestoreG4CareRepository` L374–390).*

### B. Shortcut Code & PR chính chủ (Mở ngay khi thầy kiểm tra Git/Code)
- **PR tiêu biểu:** `#42` (Firebase Project + Emulator setup), `#43` (`AccessChecker` contract), `#87` (`FirestoreAccessChecker` + Rules `#54`), `#95` (`C02` & `C09` E2E `#78`), `#96` (`#79` UI 5 màn G4 + 4 màn chung — đã merge) + `#83` (`7/7` bộ Rules/E2E = `48/48` tests & `403/403` app unit tests). *(Đang mở `PR #105` `#81` giữ merge ngay sau demo).*
- **Files cần mở thuộc vị trí (kèm số dòng):**
  - `firebase/firestore.rules` (`isGrantValidNow` L101, `hasDocumentAccess` L147, `match /profile_grants/` L447, `match /handoffs/` L757) & `firebase/storage.rules`
  - `.../features/g4_care_coordination/data/FirestoreAccessChecker.kt` (`FirestoreAccessChecker` L108)
  - `.../features/g4_care_coordination/data/FirestoreG4CareRepository.kt` (L36)
  - `functions/src/g4_push/dispatchPushEvent.ts` & `core/notification/PushPayloadSanitizer.kt`

### C. Sườn câu hỏi thầy có thể hỏi (Tự gạch đầu dòng câu trả lời)
1. *Tại sao không kiểm tra quyền bằng câu lệnh `if (role == ...)` trên app Android mà phải viết 900 dòng `firestore.rules`?*  
   → Gợi ý: Kiểm tra trên client chỉ phục vụ UI và rất dễ bị bypass nếu gọi thẳng API Firebase; đặt logic `isGrantValidNow` và kiểm tra `Scope × Action` tại `firestore.rules` đảm bảo server luôn chặn truy cập trái phép hoặc hết hạn TTL.
2. *Tại sao quyền gọi điện (`CallPolicy`) lại tách khỏi quyền đọc hồ sơ y tế (`ProfileGrant`)?*  
   → Gợi ý: Để một người thân ở xa có thể gọi video hỏi thăm người già mà không mặc định xem được tiền sử bệnh/tài liệu nhạy cảm, và ngược lại người chỉ xem không tự ý gọi làm phiền.
3. *Cách test bảo mật Rules của em như thế nào?*  
   → Gợi ý: Viết test tự động chạy trên **Firebase Local Emulator Suite** trong `firebase/tests/` (`c02_c09_e2e.test.mjs`, `firestore.rules.test.mjs`, `storage.rules.test.mjs`) kiểm chứng cả case được phép và case bị từ chối sau khi thu hồi.

---

## 4. Dương Thị Bích Diệp (`G5` · `bicdiep`)
**Phạm vi sở hữu:** `C12` (Thẻ khẩn cấp ICE), `C13` (Hàng đợi gia đình & Widget Glance), `C14` (Trợ lý tiếng Việt), `C15` (Bài đọc có nguồn + TTS), `C24` (Chia sẻ vị trí bản đồ) + Nền **`T03` (Room & Sync Core)** + **FE Lead & Design System/UX**.

### A. Điểm sáng & Chủ điểm môn học phải nói được
- **Design System & Accessibility (`W05–W06` Compose + Figma):** Xây dựng trọn bộ `GlueckTheme` (`Color`, `Type`, `Shape`, `Spacing`) theo Figma Glueck hỗ trợ **Sáng/Tối**, chế độ chữ lớn **`EasyTypography` (`EasyMode`)**, vùng chạm tối thiểu `48dp` và hỗ trợ TalkBack.
- **`T03` Sync Core Offline-First (`W07–W08` Room + WorkManager):** Thiết kế `SyncOutboxEntity` trong `GlueckDatabase` sử dụng **`operationId` làm khóa chính (idempotent)** để chống ghi lặp khi retry, kết hợp `WorkManager` (`SyncOutboxWorker`) và phát hiện xung đột phiên bản `baseRevision` (`SyncConflictDialog`) để người dùng tự rà lại chứ không âm thầm ghi đè.
- **`S13` Home Fallback & Search Sheet + `C12/C15` (`#80, #84`):** Ở `PR #102, #103, #104` (đều đã merge vào `main` `1b9b878`), `UnavailableFamilyHomeRepository` (`S13`) đã sửa thành fallback rỗng sạch kèm bộ đếm sync `T03` thật, thanh Search mở Quick-Filter `ModalBottomSheet`, nối `APP-LOGIN` Figma thật, bottom bar `60dp`, tách dòng **`"Ngôn ngữ"`** riêng trong `SettingsScreen` và tool `scripts/run_visual_review.ps1`. Ở `PR #101` (`#80`), Thẻ ICE `C12` và Bài đọc TTS `C15` hoạt động trên **fixture `FAKE`** cùng `SettingsScreen` (Sáng/Tối, `EasyMode`, VI/EN). *(Lưu ý thực tế trên `main` `1b9b878`: `C12, C14, C15, C24` vẫn bind `Unavailable*` ở `EMULATOR`/`FIREBASE` trong `UnavailableG5Sources.kt`, và `build.gradle.kts` chưa gắn Glance/Maps SDK).*

### B. Shortcut Code & PR chính chủ (Mở ngay khi thầy kiểm tra Git/Code)
- **PR tiêu biểu:** `#47` (Design System), `#48` (`T03` SyncCore + Room Outbox `#32`), `#89` (Nền Compose & bộ asset Figma `#69`), `#92` (`Room + WorkManager` nối Emulator `#57`), `#101` (`#80` UI G5 + C12/C15), `#102, #103, #104` (`#84, #85` UI QA, `S13` Home/Search, `APP-LOGIN`, `Settings` Ngôn ngữ — đều đã merge).
- **Files cần mở thuộc vị trí (kèm số dòng):**
  - `app/src/main/java/com/glueck/app/core/designsystem/Theme.kt` (`GlueckTheme` L251/L269) & `Type.kt` (`scaledForEasyMode()` L294)
  - `app/src/main/java/com/glueck/app/core/database/GlueckDatabase.kt` (`SyncOutboxEntity` L19, `SyncOutboxDao` L38)
  - `.../features/g5_experience_location/data/RoomWorkManagerSyncEngine.kt` (L33) & `sync/SyncOutboxWorker.kt`
  - `.../features/g5_experience_location/ui/emergency/EmergencyCardScreen.kt` & `ui/reading/TrustedReadingScreen.kt`

### C. Sườn câu hỏi thầy có thể hỏi (Tự gạch đầu dòng câu trả lời)
1. *Nếu người dùng bấm sửa hồ sơ lúc mất mạng 2 lần rồi có mạng lại, làm sao tránh gửi trùng lên Firestore?*  
   → Gợi ý: Mỗi thao tác gắn 1 `operationId` duy nhất; `SyncOutboxDao.insertIfAbsent` bỏ qua bản trùng ở local, và phía Firestore lưu `sync_receipts/{operationId}` để đảm bảo chỉ thực thi 1 lần.
2. *Nếu trong lúc mất mạng có người nhà khác đã sửa dữ liệu trên server rồi thì sao?*  
   → Gợi ý: `RoomWorkManagerSyncEngine` so sánh `baseRevision` của máy với `serverRevision`; nếu lệch sẽ chuyển trạng thái sang `CONFLICT` và bật `SyncConflictDialog` cho người dùng quyết định.
3. *Lớp trước hay bị trừ điểm `"Layout chưa đúng"`, nhóm em kiểm soát giao diện như thế nào?*  
   → Gợi ý: Dùng chung `GlueckTheme` từ PR `#69`, mọi PR giao diện của 5 bạn đều phải chụp ảnh Sáng/Tối + `EasyMode` đặt cạnh ảnh xuất từ Figma (`docs/reviews/issue-80/`) để reviewer đối chiếu căn lề trước khi merge.
