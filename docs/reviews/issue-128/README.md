# Bằng chứng nghiệm thu issue #128 (PR #142)

- **SHA mã nguồn được kiểm:** `ca61a6d`
- **Thiết bị:** chỉ có máy ảo Pixel 7 (AVD `Pixel_7`), API 34, `x86_64`, 1080×2400. Không có máy `arm64-v8a`.
- **Ngày chạy:** 28/12/2026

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

Khối và kiểu dáng theo Figma, nhưng ở S18 các phần thêm đẩy thẻ gửi xuống khoảng 49 dp và chip loại yêu cầu có nội dung khác frame. Các phần thêm ở trên cần Kiên đồng ý vì chưa có trong frame. Ảnh S16 và S18 chụp trên `84ad006`; giao diện hai màn không đổi từ đó.

**Chưa đạt:**
- Chưa có frame Figma cho các trạng thái mới (sửa hồ sơ, tải lên, xem trước, lọc, thẻ cảnh báo, đính vị trí). Tài khoản của Uyên chỉ có quyền View; cần người có quyền sửa tạo frame và gắn link vào #128.
- Máy ảo là API 34, không phải API 37 như quy trình.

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
