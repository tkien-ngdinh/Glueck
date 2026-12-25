# Bằng chứng nghiệm thu Issue #125 (PR #136)

Môi trường chi tiết xem tại [device_env.txt](device_env.txt). Toàn bộ dữ liệu là tài khoản và hồ sơ tổng hợp QA, không chứa secret, mật khẩu hay token.

## 1. Chế độ `EMULATOR` (bản sửa cuối sau `74f59be`, Auth `:9099` + Firestore `:8080`)
- `emulator-s07-main-dark.png` — S07 mặc định hiển thị ngày hôm nay (`25/12`, đã gỡ mặc định cứng `"18/12"` trên luồng thật).
- `emulator-s20-water-loaded-dark.png` — S20 tạo mục tiêu Nước uống `1.000 ml`, nhận `400 ml` từ S07 (`Hoàn thành trong tuần: 1 ngày`).
- `emulator-s20-reopen-dark.png` — S20 giữ nguyên `1.000 ml` và `1 ngày` sau `force-stop` và cold reopen.
- `emulator-s08-child-linked-dark.png` — S08 tạo và liên kết hồ sơ bé `Be125`, tên hiển thị ngay trên màn sau khi lưu.

## 2. Chế độ `FIREBASE` QA (`glueck-qa-125` + Render QA)
- **Push / FCM (`5c2aaf1`):** `firebase-fcm-delivery.png`, `firebase-s07-app-triggered-push.png`, `firebase-s07-push-route-light.png` (chạm thông báo mở đúng S07), `firebase-s07-water-history-light.png`, `firebase-s20-water-goal-light.png`, `firebase-s20-next-week-preview-light.png`, `firebase-s20-reopen.png`, `firebase-s20-evidence-s07.png`, `firebase-s08-due-preview-light.png`.
- **S07 (`74f59be`):** `android-74f59be-s07-main-dark.png`, `android-74f59be-s07-water-light.png`, `android-74f59be-s07-water-dark.png`, `android-74f59be-s07-sleep-light.png`, `android-74f59be-s07-symptom-persisted-light.png`, `android-74f59be-s07-symptoms-dark.png`, `android-74f59be-s07-symptoms-easymode.png`.
- **S08 (`74f59be`):** `android-74f59be-s08-child-link-refresh-light.png`, `android-74f59be-s08-pregnancy-loaded-dark.png`, `android-74f59be-s08-pregnancy-easymode.png`, `android-74f59be-s08-child-profile-no-mother-links-light.png`.
- **S20 (`74f59be`):** `android-74f59be-s20-steps-goal-light.png`, `android-74f59be-s20-steps-history-reopen-light.png`, `android-74f59be-s20-steps-dark.png`, `android-74f59be-s20-steps-easymode.png`, `android-74f59be-s20-water-light.png`, `android-74f59be-s20-water-dark.png`, `android-74f59be-s20-sleep-light.png`, `android-74f59be-s20-sleep-dark.png`, `android-74f59be-s20-sleep-history-light.png`, `android-74f59be-s20-profile-switch-child-empty-light.png`, `android-74f59be-s20-revoked-live-light.png`.
