# Bằng chứng nghiệm thu issue #128 (PR #142)

- **SHA mã nguồn được kiểm:** `84ad006`
- **Thiết bị:** chỉ có máy ảo Pixel 7 (AVD `Pixel_7`), API 34, `x86_64`, 1080×2400. Không có máy `arm64-v8a`.
- **Ngày chạy:** 28/12/2026

## 1. S16 · Xóa dữ liệu AI và `aiConsent`

**Bộ dọn (tạm):** dữ liệu AI duy nhất hiện có là hội thoại S14 đang giữ trong RAM của `AssistantViewModel` (G5). PR này thêm đăng ký bộ dọn ở đó và `AiDataCleanupRegistry.unregister` trong `core/contracts`. Đây là **sửa chéo sang gói G5**, tạm cho tới khi C14 có kho lịch sử ở #133. @bicdiep xem giúp.

- Unit test (`AssistantViewModelTest`): trước khi xóa có 2 tin, sau khi xóa còn 0; tài khoản khác không bị xóa; câu trả lời đang chờ không quay lại; hủy màn thì gỡ đăng ký.
- **Giới hạn:** rời màn trợ lý thì hội thoại đã bị bỏ, và từ màn đó chỉ có nút quay lại. Vì vậy khi thao tác tay, lúc vào tới S16 thường không còn gì để xóa. Ca "có dữ liệu trước/sau" mới kiểm bằng unit test, chưa kiểm trên Emulator. Chế độ `EMULATOR` chưa có trợ lý thật nên S16 báo "Chưa có dữ liệu trợ lý".
- Dòng **Cài đặt → Xóa lịch sử trợ lý · 12 tin nhắn** là số viết cứng trong `core/ui/SettingsScreen.kt`, không xóa dữ liệu nào. PR này chưa sửa.

**`aiConsent` (Firebase Emulator):** bật → buộc dừng app → mở lại, mở khóa bằng PIN: vẫn bật. Tắt → mở lại: vẫn tắt. Trạng thái đọc từ công tắc trên S16; việc đọc qua `PrivacyConsentProvider` chưa kiểm riêng trên máy.

## 2. S01 · Hành trình

| Bước | `EMULATOR` |
|---|---|
| Sửa hồ sơ | Đạt, lên bản 2 |
| Chụp ảnh, chọn ảnh, chọn PDF | Đạt cả ba |
| Mở bằng chứng | Ảnh và PDF 2 trang đều hiện |
| Gắn tài liệu vào tiền sử | Đạt, mục ghi "Từ tài liệu" |
| Lọc theo loại và ngày | Đạt, ngày 27/12 không có sự kiện |
| Buộc dừng rồi mở lại | Ảnh, PDF và Timeline vẫn đọc được |
| Thu hồi `VISITS_REPORTS` khi đang mở PDF | Preview tự đóng, tài liệu biến khỏi danh sách |

**`FAKE` chưa chạy đủ hành trình trên máy:** đã thử tải PDF, mở bằng chứng (kể cả bản release), và ở vòng trước là khai tiền sử có nguồn, mở lại từ Timeline. Sửa hồ sơ, chụp ảnh, chọn ảnh và lọc Timeline trên `FAKE` chỉ có unit test hoặc chưa thử tay.

Ảnh: [PDF](emulator_s01_pdf.png) · [ảnh sau khi mở lại](emulator_s01_photo_after_restart.png) · [lọc ngày](emulator_s01_date_filter.png)

Cách chạy `EMULATOR`: cổng 8080 trên máy này đang bị dịch vụ khác giữ, nên dùng bản build tạm trỏ Firestore sang cổng 8085. Thay đổi đó không nằm trong PR. Hồ sơ và grant của chủ hồ sơ được tạo tay trong Emulator.

**Android 7 (API 24–25):** giữ giới hạn hiện tại. PDF không xem trước được, app báo rõ trước khi lưu; ảnh vẫn xem được. Nhờ Kiên xác nhận chấp nhận giới hạn này.

## 3. Giao diện S01 / S16 / S18

Route: tab Hồ sơ (S01) → Không gian riêng tư (S16); biểu tượng Yêu cầu trợ giúp trên S01 (S18). Dữ liệu `FAKE`, tài khoản Chủ hồ sơ.

| Màn | Sáng | Tối | EasyMode | Node Figma (Sáng / Tối) |
|---|---|---|---|---|
| S01 | [ảnh](s01_light.png) | [ảnh](s01_dark.png) | [ảnh](s01_easymode.png) | `2062:215` / `2062:428` |
| S16 | [ảnh](s16_light.png) | [ảnh](s16_dark.png) | [ảnh](s16_easymode.png) | `2062:6451` / `2062:6549` |
| S18 | [ảnh](s18_light.png) | [ảnh](s18_dark.png) | [ảnh](s18_easymode.png) | `2062:6839` / `2062:6938` |

Hộp thoại [Dữ liệu của tôi](s16_data.png). Ảnh S16 chụp bằng bản build tạm đã bỏ `FLAG_SECURE`; bản trong PR vẫn chặn chụp màn hình.

**Chưa đạt:** chưa có frame Figma cho các trạng thái mới (sửa hồ sơ, tải lên, xem trước, lọc, thẻ cảnh báo, đính vị trí) vì tài khoản chỉ có quyền View, nên cũng chưa có overlay/diff.

## 4. Release và cấu hình build

- Bật tạm `optimization.enable = true`, chạy `assembleRelease`: `BUILD SUCCESSFUL`, qua `minifyReleaseWithR8` với `proguard-rules.pro`.
- APK ký bằng khóa debug, cài lên máy ảo `x86_64`: đăng nhập thử, S01 (tải và mở PDF, [ảnh](release_r8_pdf.png)), S16, S18; không có crash. Chỉ chạy ở chế độ `FAKE`, nên đường Firebase chưa được kiểm dưới R8.
- APK chứa `arm64-v8a`, `armeabi-v7a`, `x86_64`. **Chưa chạy trên máy `arm64-v8a`.**
- R8 trong PR vẫn tắt (`app/build.gradle.kts`) vì chưa chạy trên máy thật.
- Workflow `Secret & Hygiene Scan` riêng đang tắt thủ công; kết quả dùng để đối chiếu là bước quét trong Android CI.

## 5. C18 và phạm vi thay đổi

- Mất mạng, mở trình quay số, cảnh báo quá hạn: [review 6527485564](https://github.com/tkien-ngdinh/Glueck/pull/142#pullrequestreview-6527485564).
- Người nhận đọc thẻ C24 và ca hồi quy đối soát: [review 6530408184](https://github.com/tkien-ngdinh/Glueck/pull/142#pullrequestreview-6530408184).
- Ngoài danh sách thư mục của #128:
  - `core/location/`: để S18 đọc vị trí qua `core/contracts/CurrentLocationProvider` thay vì gọi code của G5.
  - `functions/src/g1_help/`: server phải lưu thẻ vị trí và xác thực phiên C24 thuộc người gửi, đúng hồ sơ, đủ người xem (yêu cầu từ review).
  - `features/g5_experience_location/ui/assistant/`: bộ dọn tạm ở mục 1.
- Server Render cần deploy lại để có `locationShare`.

## Gặp thêm khi chạy `EMULATOR` (chưa sửa)

Lần đăng nhập đầu tiên app crash một lần với `ContractError.Network: Unable to verify server time for TTL enforcement` từ `FirestoreAccessChecker.observeAccessChanged`: có nơi nghe luồng này mà không bắt lỗi. `ProfileViewModel` của G1 có bắt; cần rà `G5HomeViewModel` và phần của G3. Máy ảo cũng bị một lần ANR khi đang tải nặng (`dex2oat`), main thread lúc đó rảnh.
