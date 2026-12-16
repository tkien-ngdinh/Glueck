# Issue #73: năm màn G1, UI tài khoản và nút gọi của #82

## Màn hình

Figma: file `2Vbh4lukNRRKH7iwZkuGGT`, bản `.fig` ngày 11/12 (commit `6d26b3c0`). Mỗi ảnh trong `compare/` gồm ba cột: Figma, app, chênh lệch (nhân 3).

| Mã | Route | File Compose (`features/g1_profile_comms/ui/`) | Frame Sáng / Tối | So sánh |
|---|---|---|---|---|
| S01 | tab `g1_profile_comms`, route S01 | `profile/ProfileScreen.kt` | [2062:215](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-215) / [2062:428](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-428) | [Sáng](compare/S01_light.png) · [Tối](compare/S01_dark.png) |
| S11 | route S11 | `call/CallScreen.kt` | [2062:5607](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-5607) / [2062:5737](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-5737) | [Sáng](compare/S11_light.png) · [Tối](compare/S11_dark.png) |
| S16 | route S16 | `privacy/PrivateSpaceScreen.kt` | [2062:6451](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-6451) / [2062:6549](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-6549) | [Sáng](compare/S16_light.png) · [Tối](compare/S16_dark.png) |
| S18 | route S18 | `help/HelpScreen.kt` | [2062:6839](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-6839) / [2062:6938](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-6938) | [Sáng](compare/S18_light.png) · [Tối](compare/S18_dark.png) |
| S19 | route S19 | `offline/OfflinePackScreen.kt` | [2062:7041](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-7041) / [2062:7114](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-7114) | [Sáng](compare/S19_light.png) · [Tối](compare/S19_dark.png) |
| APP-LOGIN | tab `g1_profile_comms` khi chưa đăng nhập | `account/AccountScreens.kt` | [2062:2783](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-2783) / [2062:2869](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2062-2869) | [Sáng](compare/APP-LOGIN_light.png) · [Tối](compare/APP-LOGIN_dark.png) |
| APP-SIGNUP | `account/signup` | như trên | [2074:760](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2074-760) / [2074:861](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2074-861) | [Sáng](compare/APP-SIGNUP_light.png) · [Tối](compare/APP-SIGNUP_dark.png) |
| APP-FORGOT | `account/forgot` | như trên | [2074:966](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2074-966) / [2074:1020](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2074-1020) | [Sáng](compare/APP-FORGOT_light.png) · [Tối](compare/APP-FORGOT_dark.png) |
| APP-RESET-SENT | `account/reset-sent` | như trên | [2074:1078](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2074-1078) / [2074:1158](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2074-1158) | [Sáng](compare/APP-RESET-SENT_light.png) · [Tối](compare/APP-RESET-SENT_dark.png) |
| APP-VERIFY-EMAIL | `account/verify` | như trên | [2074:1242](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2074-1242) / [2074:1321](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/?node-id=2074-1321) | [Sáng](compare/APP-VERIFY-EMAIL_light.png) · [Tối](compare/APP-VERIFY-EMAIL_dark.png) |

## Đăng nhập email (cấu hình demo: Auth Emulator)

[Nhập email](android/vi_APP-LOGIN_login-filled.png) → [vào trang chủ](android/vi_APP-LOGIN_home-after-login.png). Chỉ chạy Auth Emulator, không seed Firestore, nên trang chủ (G5) báo không có dữ liệu.

## Nút `End call` (#82)

Nút được ghim ở đáy, orb/video co theo chỗ còn lại. Test kiểm tra nút hiển thị ở cả "Đang kết nối" và "Đang gọi".

- [Đang gọi](android/vi_S11-in-call_light_normal.png)
- [Đang gọi, Easy mode](android/vi_S11-in-call_light_easy.png)

Cuộc gọi trong ảnh là mô phỏng (FAKE). Chưa kiểm với khung video LiveKit thật.

## Điểm khác Figma, cần thống nhất

- **S01:** tên và số liệu lấy từ dữ liệu; "Sinh năm" thay cho thành phố (hồ sơ không có trường này); "Chia sẻ hồ sơ" không ghi số người; thêm thẻ "Liên lạc & riêng tư" dưới nút đăng xuất để tới S11/S16/S19; chuông mở S18.
- **S11:** nút phụ là micro và đổi camera (Figma: bàn phím, camera); chữ trên hai thẻ theo trạng thái thật. Điều khiển demo (chỉ FAKE) mở bằng cách nhấn giữ dòng trạng thái; "Cuộc gọi mô phỏng" hiện bằng toast.
- **S16:** thêm "Thêm ghi chú" và "Dữ liệu của tôi".
- **S18:** bốn loại việc theo contract (Figma vẽ năm chip); ô chọn là người nhận (dữ liệu có ba người); hàng cao 48dp để đủ vùng chạm; ô mô tả mở bằng icon trong thẻ gửi; yêu cầu đã gửi thu gọn; không có mã yêu cầu.
- **S19:** "Dung lượng" thay "Mã bộ hồ sơ" (dữ liệu không có mã). Giả lập lỗi tải (chỉ FAKE): nhấn giữ tiêu đề.
- **Tài khoản:** chọn nhanh vai trò demo mở từ biểu tượng ở APP-LOGIN (ẩn ở bản cloud); "chưa gửi email thật" hiện bằng toast; Google, Điều khoản và Quyền riêng tư báo chưa có; "Ghi nhớ tài khoản" mới là giao diện.
- **Chữ:** dùng line height 100% và đủ tracking của frame. Đổi lại, dòng chữ nhỏ trên Android ngắn hơn Figma khoảng 5–10%.
- **Ba số liệu lấy theo file `.fig` trong repo, khác với review:**
  - Vòng quanh badge rộng `size + 40dp` (node 2062:6859/6860 và 2062:7132/7133: stroke 10 và 20), không phải `size + 30dp`.
  - Nút back của năm màn tài khoản ở `(24, 52)` (node 2062:2789, 2074:971), không phải `(16, 56)`.
  - Ở theme Sáng, Figma vẽ stroke ngoài đè kín stroke trong nên vòng chỉ có một màu; app vẫn vẽ hai màu `#EAF8F5` + `#F5FAFF` ở S19 theo review.
- **Đổi câu chữ:** tiêu đề S18 thành "Yêu cầu trợ giúp", hai lựa chọn thành "Đưa đi khám" và "Lấy thuốc".
- **Ba trạng thái chưa có frame Figma:** mình không được cấp quyền sửa file Figma nên chưa tạo được frame như `AGENTS.md` yêu cầu. Nhờ @tkien-ngdinh thêm vào giúp, theo đúng màn trong code:

| Trạng thái | Sáng | Tối |
|---|---|---|
| S11: danh bạ để chọn người gọi | [ảnh](android/vi_S11-contacts_light_normal.png) | [ảnh](android/vi_S11-contacts_dark_normal.png) |
| S19: chọn tài liệu trước khi lưu | [ảnh](android/vi_S19-select_light_normal.png) | [ảnh](android/vi_S19-select_dark_normal.png) |
| S16: lúc chưa mở khóa | [ảnh](android/vi_S16-locked_light_normal.png) | [ảnh](android/vi_S16-locked_dark_normal.png) |

## Cách chụp và kết quả kiểm

Máy thật OPPO CPH1989, Android 11, 1080×2340. Ảnh được dàn trang ở bề ngang 412 dp bằng `-e frameWidth 412`, nên chiều cao còn 893 dp và footer cao hơn Figma. Ảnh trong `compare/` cắt frame Figma theo chiều cao đó.

Vị trí mép các khối chính đã đo, lệch khoảng 1dp; các mã màu trong review đã lấy mẫu trên ảnh chụp và có đúng. **Chưa chạy trên AVD API 37 và chưa chạy `visual_review.py`** (script chỉ nhận ảnh 1080×2400). Ảnh lúc mở bàn phím chưa đưa vào vì chụp toàn màn hình máy thật bị dính thông báo cá nhân.

| Kiểm tra | Kết quả |
|---|---|
| `testDebugUnitTest`, `lintDebug`, `assembleDebug` | Đạt |
| `G1RouteCaptureTest` (thường và Easy, Sáng và Tối) | Đạt |
| `EmailSignInEvidenceTest` | Đạt |
| `G2AcceptanceScreensTest` (vi) | Đạt |
| `AppNavigationTest` | 2/3 lỗi trên máy này; code gốc (`4df455e`) cũng lỗi ở cùng hai chỗ: tab "Hôm nay" và tiêu đề S02 |
