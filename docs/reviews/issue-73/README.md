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
- [Đang gọi, Easy mode, màn 360×780 dp](android/vi_S11-in-call_light_easy.png)

Cuộc gọi trong ảnh là mô phỏng (FAKE). Chưa kiểm với khung video LiveKit thật.

## Điểm khác Figma, cần thống nhất

- **S01:** tên và số liệu lấy từ dữ liệu; "Sinh năm" thay cho thành phố (hồ sơ không có trường này); "Chia sẻ hồ sơ" không ghi số người; thêm thẻ "Liên lạc & riêng tư" dưới nút đăng xuất để tới S11/S16/S19; chuông mở S18.
- **S11:** nút phụ là micro và đổi camera (Figma: bàn phím, camera); chữ trên hai thẻ theo trạng thái thật; có ghi chú và điều khiển demo khi mô phỏng.
- **S16:** thêm "Thêm ghi chú" và "Dữ liệu của tôi".
- **S18:** bốn loại việc theo contract (Figma vẽ năm chip); ô chọn là người nhận; thêm ô mô tả; không có mã yêu cầu.
- **S19:** "Dung lượng" thay "Mã bộ hồ sơ" (dữ liệu không có mã).
- **Tài khoản:** login có thêm dòng mở vai trò demo (ẩn ở bản cloud); các màn đăng ký, quên mật khẩu, xác minh ghi rõ chưa gửi email thật; Google chưa hỗ trợ; "Ghi nhớ tài khoản" mới là giao diện.
- **Chữ cỡ nhỏ:** giảm giãn chữ âm còn 20% để độ rộng dòng khớp Figma.
- **Đổi câu chữ:** tiêu đề S18 thành "Yêu cầu trợ giúp", hai lựa chọn thành "Đưa đi khám" và "Lấy thuốc".
- **Ba trạng thái chưa có frame Figma:** mình không được cấp quyền sửa file Figma nên chưa tạo được frame như `AGENTS.md` yêu cầu. Nhờ @tkien-ngdinh thêm vào giúp, theo đúng màn trong code:

| Trạng thái | Sáng | Tối |
|---|---|---|
| S11: danh bạ để chọn người gọi | [ảnh](android/vi_S11-contacts_light_normal.png) | [ảnh](android/vi_S11-contacts_dark_normal.png) |
| S19: chọn tài liệu trước khi lưu | [ảnh](android/vi_S19-select_light_normal.png) | [ảnh](android/vi_S19-select_dark_normal.png) |
| S16: lúc chưa mở khóa | [ảnh](android/vi_S16-locked_light_normal.png) | [ảnh](android/vi_S16-locked_dark_normal.png) |

## Cách chụp và kết quả kiểm

Máy thật OPPO CPH1989, Android 11. Ảnh so Figma được dàn trang ở bề ngang 412 dp bằng `-e frameWidth 412`; thanh điều hướng ba nút của máy làm footer cao hơn Figma. **Chưa chạy trên AVD API 37 và chưa chạy `run_visual_review.ps1`.**

| Kiểm tra | Kết quả |
|---|---|
| `testDebugUnitTest`, `lintDebug`, `assembleDebug` | Đạt |
| `G1RouteCaptureTest` (thường và Easy, Sáng và Tối) | Đạt |
| `EmailSignInEvidenceTest` | Đạt |
| `G2AcceptanceScreensTest` (vi) | Đạt |
| `AppNavigationTest` | 2/3 lỗi trên máy này; code gốc (`4df455e`) cũng lỗi ở cùng hai chỗ: tab "Hôm nay" và tiêu đề S02 |
