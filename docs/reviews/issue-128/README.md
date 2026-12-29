# Bằng chứng nghiệm thu issue #128 (PR #142)

- **SHA mã nguồn được kiểm:** `ca61a6d`
- **Thiết bị:** chỉ có máy ảo Pixel 7 (AVD `Pixel_7`), API 34, `x86_64`, 1080×2400. Không có máy `arm64-v8a`.
- **Ngày chạy:** 28/12/2026; riêng các trạng thái mới ở mục 3 chụp ngày 29/12/2026 trên bản đã sửa giao diện
- **Giới hạn thiết bị:** mọi kết quả trong tài liệu này là của API 34 `x86_64`. Không có kết quả nào cho API 37 hoặc `arm64-v8a`.

## 1. S16 · Xóa dữ liệu AI và `aiConsent`

Hội thoại S14 nay nằm trong `AssistantSessionStore` (G5): giữ trong RAM theo tài khoản và hồ sơ, còn lại sau khi rời màn, mất khi đăng xuất hoặc tắt app. S16 xóa qua `AiDataCleanupRegistry`. Đây là **sửa chéo sang gói G5**, dùng cho tới khi C14 có kho lịch sử ở #133; **chờ @bicdiep xác nhận trong PR**.

| Hành trình trên máy ảo | S14 trước | S16 báo | S14 mở lại |
|---|---|---|---|
| `FAKE`, bản debug | [câu hỏi + trả lời](fake_s14_before.png) | "Đã xóa 2 mục (c14-session-chat: 2)." | [trống](fake_s14_after.png) |
| `EMULATOR`, bản release bật R8 | [câu hỏi](r8_emulator_s14_before.png) | "Đã xóa 1 mục (c14-session-chat: 1)." | [trống](r8_emulator_s14_after.png) |

- `EMULATOR` chưa có trợ lý thật (#133) nên chỉ có câu hỏi, không có câu trả lời.
- S16 chặn chụp màn hình (`FLAG_SECURE`), nên thông báo được đọc từ cây giao diện, không có ảnh.
- `AssistantViewModelTest`: `ask()` và `confirmAction()` kết thúc sau khi xóa, dù thành công hay lỗi, đều không hiện lại tin nhắn, phản hồi hay lỗi; hội thoại không lẫn giữa hai hồ sơ và mất khi hết phiên.
- Dòng **Cài đặt → Xóa lịch sử trợ lý · 12 tin nhắn** là số viết cứng trong `core/ui/SettingsScreen.kt`, không xóa dữ liệu nào. PR này chưa sửa.

**`aiConsent` (Firebase Emulator):** bật → buộc dừng app → mở lại, mở khóa bằng PIN: vẫn bật. Tắt → mở lại: vẫn tắt. Trạng thái đọc từ công tắc trên S16; việc đọc qua `PrivacyConsentProvider` chưa kiểm riêng trên máy.

## 2. S01 · Hành trình

| Bước | `EMULATOR` | `FAKE` |
|---|---|---|
| Sửa hồ sơ | Đạt, lên bản 2 | Đạt, [lên bản 2](fake_s01_edited.png) |
| Chụp ảnh, chọn ảnh | Đạt | Đạt, [mở ảnh vừa chụp](fake_s01_camera_evidence.png) |
| Chọn PDF, mở bằng chứng | Đạt, PDF 2 trang đều hiện | Đạt (vòng trước) |
| Gắn tài liệu vào tiền sử | Đạt, mục ghi "Từ tài liệu" | Đạt (vòng trước) |
| Lọc theo loại | Đạt | Đạt: [Tiền sử](fake_s01_filter_type.png) rỗng, [Tài liệu](fake_s01_filter_docs.png) có 3 sự kiện |
| Lọc theo ngày | Đạt, 27/12 rỗng | Đạt: [27/12](fake_s01_filter_date.png) rỗng, 28/12 có 3 sự kiện |
| Buộc dừng rồi mở lại | Ảnh, PDF và Timeline vẫn đọc được | Không áp dụng |
| Thu hồi `VISITS_REPORTS` khi đang mở PDF | Preview tự đóng, tài liệu biến khỏi danh sách | Chưa thử tay |

Cột `EMULATOR` chạy trên `84ad006`; phần G1 không đổi từ đó.

Ảnh `EMULATOR`: [PDF](emulator_s01_pdf.png) · [ảnh sau khi mở lại](emulator_s01_photo_after_restart.png) · [lọc ngày](emulator_s01_date_filter.png)

Cách chạy `EMULATOR`: cổng 8080 trên máy này đang bị dịch vụ khác giữ, nên dùng bản build tạm trỏ Firestore sang cổng 8085. Thay đổi đó không nằm trong PR. Hồ sơ và grant của chủ hồ sơ được tạo tay trong Emulator.

**Android 7 (API 24–25):** giữ giới hạn hiện tại. PDF không xem trước được, app báo rõ trước khi lưu; ảnh vẫn xem được.

## 3. Giao diện S01 / S16 / S18

Route: tab Hồ sơ (S01) → Không gian riêng tư (S16); biểu tượng Yêu cầu trợ giúp trên S01 (S18). Dữ liệu `FAKE`, tài khoản Chủ hồ sơ.

| Màn | Sáng | Tối | EasyMode | Node Figma (Sáng / Tối) |
|---|---|---|---|---|
| S01 | [ảnh](s01_light.png) | [ảnh](s01_dark.png) | [ảnh](s01_easymode.png) | `2062:215` / `2062:428` |
| S16 | [ảnh](s16_light.png) | [ảnh](s16_dark.png) | [ảnh](s16_easymode.png) | `2062:6451` / `2062:6549` |
| S18 | [ảnh](s18_light.png) | [ảnh](s18_dark.png) | [ảnh](s18_easymode.png) | `2062:6839` / `2062:6938` |

Hộp thoại [Dữ liệu của tôi](s16_data.png). Ảnh S16 chụp bằng bản build tạm đã bỏ `FLAG_SECURE`; bản trong PR vẫn chặn chụp màn hình.

Ảnh trong bảng là ảnh gốc 1080×2400. Phần dưới so với PNG Figma có sẵn trong `docs/assets/figma`, bằng `scripts/visual_review.py`:

| Vùng | Sáng | Tối | Khác biệt nhìn thấy |
|---|---|---|---|
| S01 đầu trang | [8,09%](S01_light_top_diff.png) | [8,10%](S01_dark_top_diff.png) | Nội dung dữ liệu |
| S01 cuộn | [5,53%](S01_light_scroll_diff.png) | [10,88%](S01_dark_scroll_diff.png) | Dữ liệu; thêm nhóm "Liên lạc & riêng tư" |
| S01 thanh điều hướng | [78,28%](S01_light_nav_diff.png) | [19,73%](S01_dark_nav_diff.png) | Kiểu "kính" của `GlueckBottomBar` dùng chung, đã ghi là có chủ đích trong `docs/UI_VISUAL_REVIEW.md` |
| S16 | [5,94%](S16_light_full_diff.png) | [6,16%](S16_dark_full_diff.png) | Thêm "Thêm ghi chú", "Dữ liệu của tôi"; danh sách ghi chú rỗng |
| S18 | [10,29%](S18_light_full_diff.png) | [11,00%](S18_dark_full_diff.png) | Thêm công tắc vị trí, người nhận thứ ba, liên kết gọi, danh sách yêu cầu |

Khối và kiểu dáng theo Figma, nhưng ở S18 các phần thêm đẩy thẻ gửi xuống khoảng 49 dp và chip loại yêu cầu có nội dung khác frame. Các phần thêm này nay có frame ở bảng bên dưới, cần Kiên duyệt. Ảnh S16 và S18 chụp trên `84ad006`; giao diện hai màn khi chưa mở hộp thoại không đổi từ đó.

### Trạng thái mới: frame Glueck và đối chiếu

File: [`Glueck-Android-Ban-trien-khai-issue-128.fig`](https://github.com/tkien-ngdinh/Glueck/blob/8cb5e7eb3905103d4d29922bd6b2d90417b57894/docs/reviews/issue-128/Glueck-Android-Ban-trien-khai-issue-128.fig) (nhánh `review/pr142-figma`, SHA-256 `798293cc…7ef7`), làm từ bản `.fig` đã bàn giao ở commit `6d26b3c0` (xuất 11/12/2026). Trang **Glueck Android · Bản triển khai** có thêm section **"Glueck G1 · Trạng thái mới S01, S16, S18 (issue #128)"** (`2128:1`) với 24 frame. 84.130 node gốc giữ nguyên.

Mỗi ô có cặp Sáng / Tối. Phần trăm là tỷ lệ điểm ảnh lệch quá 15/255 ở cỡ 412×915 dp, không tính thanh trạng thái, thanh điều hướng hệ thống và, ở S01 không mở hộp thoại, thanh điều hướng đáy.

| Trạng thái | Node Loopra nguồn | Node Glueck nguồn | Node mới trong `.fig` | Ảnh app 1080×2400 | Figma · app · overlay · diff |
|---|---|---|---|---|---|
| S01 · Hồ sơ và tiền sử có nguồn | `51:100548` / `51:110804` | `2062:215` / `2062:428` | `2128:2` / `2128:301` | [Sáng](states/app/S01-details_light.png) · [Tối](states/app/S01-details_dark.png) | [7,37%](states/diff/S01-details_light.png) / [7,55%](states/diff/S01-details_dark.png) |
| S01 · Sửa hồ sơ | `51:100548` / `51:110804` | `2062:215` / `2062:428` | `2128:604` / `2128:881` | [Sáng](states/app/S01-edit_light.png) · [Tối](states/app/S01-edit_dark.png) | [9,54%](states/diff/S01-edit_light.png) / [4,28%](states/diff/S01-edit_dark.png) |
| S01 · Kho bằng chứng và lọc dòng thời gian | `51:100548` / `51:110804` | `2062:215` / `2062:428` | `2128:1162` / `2128:1473` | [Sáng](states/app/S01-filter_light.png) · [Tối](states/app/S01-filter_dark.png) | [6,15%](states/diff/S01-filter_light.png) / [6,72%](states/diff/S01-filter_dark.png) |
| S01 · Thêm bằng chứng PDF | `51:100548` / `51:110804` | `2062:215` / `2062:428` | `2128:1788` / `2128:2078` | [Sáng](states/app/S01-upload_light.png) · [Tối](states/app/S01-upload_dark.png) | [3,89%](states/diff/S01-upload_light.png) / [4,09%](states/diff/S01-upload_dark.png) |
| S01 · Xem trước bằng chứng PDF | `51:100548` / `51:110804` | `2062:215` / `2062:428` | `2128:2372` / `2128:2641` | [Sáng](states/app/S01-preview_light.png) · [Tối](states/app/S01-preview_dark.png) | [17,86%](states/diff/S01-preview_light.png) / [11,01%](states/diff/S01-preview_dark.png) |
| S16 · Ghi chú và Dữ liệu của tôi | `51:101339` / `51:111615` | `2062:6451` / `2062:6549` | `2128:2914` / `2128:3015` | [Sáng](states/app/S16-notes_light.png) · [Tối](states/app/S16-notes_dark.png) | [5,91%](states/diff/S16-notes_light.png) / [5,99%](states/diff/S16-notes_dark.png) |
| S16 · Dữ liệu của tôi | `51:101339` / `51:111615` | `2062:6451` / `2062:6549` | `2128:3120` / `2128:3232` | [Sáng](states/app/S16-data_light.png) · [Tối](states/app/S16-data_dark.png) | [4,14%](states/diff/S16-data_light.png) / [3,97%](states/diff/S16-data_dark.png) |
| S16 · Xác nhận xóa dữ liệu AI | `51:101339` / `51:111615` | `2062:6451` / `2062:6549` | `2128:3348` / `2128:3456` | [Sáng](states/app/S16-clear_light.png) · [Tối](states/app/S16-clear_dark.png) | [4,21%](states/diff/S16-clear_light.png) / [3,99%](states/diff/S16-clear_dark.png) |
| S18 · Đính vị trí | `51:98250` / `51:108422` | `2062:6839` / `2062:6938` | `2128:3568` / `2128:3718` | [Sáng](states/app/S18-location_light.png) · [Tối](states/app/S18-location_dark.png) | [4,74%](states/diff/S18-location_light.png) / [4,79%](states/diff/S18-location_dark.png) |
| S18 · Không có mạng | `51:98250` / `51:108422` | `2062:6839` / `2062:6938` | `2128:3872` / `2128:4023` | [Sáng](states/app/S18-offline_light.png) · [Tối](states/app/S18-offline_dark.png) | [4,87%](states/diff/S18-offline_light.png) / [4,72%](states/diff/S18-offline_dark.png) |
| S18 · Cần theo dõi | `51:98250` / `51:108422` | `2062:6839` / `2062:6938` | `2128:4178` / `2128:4329` | [Sáng](states/app/S18-overdue_light.png) · [Tối](states/app/S18-overdue_dark.png) | [4,77%](states/diff/S18-overdue_light.png) / [4,62%](states/diff/S18-overdue_dark.png) |
| S18 · Yêu cầu có vị trí | `51:98250` / `51:108422` | `2062:6839` / `2062:6938` | `2128:4484` / `2128:4648` | [Sáng](states/app/S18-request_light.png) · [Tối](states/app/S18-request_dark.png) | [6,78%](states/diff/S18-request_light.png) / [6,99%](states/diff/S18-request_dark.png) |

Khác biệt còn lại:
- Viền chữ: khoảng cách chữ của Compose hẹp hơn Figma một chút, thấy rõ ở câu dài.
- S01 · Xem trước: app còn dòng "Đã lưu tài liệu." ở nền phía sau, đẩy nội dung nền xuống khoảng 50 dp. Hộp thoại không lệch.
- Thanh điều hướng đáy: kiểu "kính" dùng chung, có chủ đích theo `docs/UI_VISUAL_REVIEW.md`.
- S16 · Ghi chú: tên người, ngày sửa khác vì dữ liệu mẫu.

Lỗi giao diện thấy khi đối chiếu, đã sửa trong app:
- S01 theme Tối: tiêu đề "Kho bằng chứng", "Tiền sử đã khai báo", "Dòng thời gian" bị chữ đen trên nền đen (`SectionTitle`).
- Hộp thoại của S01, S16 dùng nền tím mặc định của Material, nay dùng màu `surface` của Glueck.
- Xem trước PDF: trang trắng lẫn vào hộp thoại trắng, nay có viền `cardBorder`.

Cần biết khi duyệt:
- **Frame được dựng sau khi đã có code**, theo màn đang chạy, nên không phải thiết kế duyệt trước. Diff cho thấy frame và app khớp nhau; bố cục vẫn cần Kiên duyệt.
- Section được ghi thẳng vào `.fig` bằng script. File đã giải nén và đọc lại được, nhưng **chưa mở thử trong ứng dụng Figma**.
- Cột Figma trong ảnh diff do script vẽ từ `.fig`, không phải PNG Figma xuất. Trên 6 frame gốc có sẵn PNG Figma, script lệch 1,3–1,7% điểm ảnh theo cùng ngưỡng.
- File chung đã có bản mới hơn (xuất 21/12). Hãy **chép riêng section này sang**, đừng thay cả file. Node sẽ đổi mã sau khi chép; mã trong bảng chỉ đúng với `.fig` này.

Chụp lại: `Issue128StatesCaptureTest` (`s01Light`, `s01Dark`, `s16Light`, `s16Dark`, `s18Light`, `s18Dark`). Chạy từng ca S01 trong tiến trình riêng vì dữ liệu `FAKE` giữ trong RAM. Test tự bỏ `FLAG_SECURE` để chụp S16; app không đổi.

Sau khi sửa giao diện: `testDebugUnitTest` 608/608 đạt, `lintDebug` 0 lỗi, 6 ca chụp đạt trên API 34.

**Chưa đạt:**
- Chưa có link node trong file Figma chung để gắn vào #128.
- Toàn bộ ảnh chụp trên API 34. Mình không có máy ảo hay máy API 37, nên cần người khác đối chiếu lại trên API 37 theo quy trình.

## 4. Release và cấu hình build

- Bật tạm `optimization.enable = true`, chạy `assembleRelease`: `BUILD SUCCESSFUL`, qua `minifyReleaseWithR8` với `proguard-rules.pro`.
- APK ký bằng khóa debug, cài lên máy ảo `x86_64`, không crash ở các đường sau:
  - `FAKE`: đăng nhập thử, S01 (tải và mở PDF, [ảnh](release_r8_pdf.png)), S16, S18 (chạy trên `84ad006`).
  - Firebase Emulator (Auth, Firestore, Storage): S01 tải PDF lên → mở → buộc dừng app → [mở lại](r8_emulator_s01_pdf_reopen.png), mã SHA-256 khớp tệp gốc; hành trình S14 → S16 → S14 ở mục 1. Firebase thật và S18 chưa chạy dưới R8 với Firebase.
- APK chứa `arm64-v8a`, `armeabi-v7a`, `x86_64`. **Chưa chạy trên máy `arm64-v8a`.**
- R8 trong PR vẫn tắt (`app/build.gradle.kts`) vì chưa chạy trên máy thật.
- Workflow `Secret & Hygiene Scan` riêng đang tắt thủ công; kết quả dùng để đối chiếu là bước quét trong Android CI.

## 5. C18 và phạm vi thay đổi

- Mất mạng, mở trình quay số, cảnh báo quá hạn: [review 6527485564](https://github.com/tkien-ngdinh/Glueck/pull/142#pullrequestreview-6527485564).
- Người nhận đọc thẻ C24 và ca hồi quy đối soát: [review 6530408184](https://github.com/tkien-ngdinh/Glueck/pull/142#pullrequestreview-6530408184).
- Ngoài danh sách thư mục của #128:
  - `core/location/`: để S18 đọc vị trí qua `core/contracts/CurrentLocationProvider` thay vì gọi code của G5.
  - `functions/src/g1_help/`: server phải lưu thẻ vị trí và xác thực phiên C24 thuộc người gửi, đúng hồ sơ, đủ người xem (yêu cầu từ review).
  - `features/g5_experience_location/ui/assistant/` và `data/AssistantSessionStore.kt`: kho hội thoại ở mục 1.
- Server Render cần deploy lại để có `locationShare`.

## Gặp thêm khi chạy `EMULATOR` (chưa sửa)

App crash với `ContractError.Network: Unable to verify server time for TTL enforcement` từ `FirestoreAccessChecker.observeAccessChanged` khi không xác minh được giờ server. Đã gặp ở lần đăng nhập đầu tiên, và lặp lại mỗi lần mở app khi Auth Emulator không còn tài khoản của phiên cũ. `G5HomeViewModel` nghe luồng này mà không bắt lỗi; `ChatViewModel` của G3 cũng vậy. Lỗi có sẵn trên `main`, nên tách việc riêng.
