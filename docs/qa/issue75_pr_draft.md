## Liên kết Issue
Closes #75

## Gói / Luồng nghiệp vụ
- G2; C03/C04/C05/C17/C21.
- Reviewer chính duy nhất: @nguyenthanhhauyen.

## Mô tả thay đổi
DỰ THẢO CHƯA ĐỦ ĐIỀU KIỆN MỞ PR. S04 đã có phân nhóm/filter và số đếm từ schedule thật,
đổi title/nền theo mẫu #69, bỏ viền card và sửa nút Kho lặp. Giữ callback confirm/snooze/revise và version.
Capture qua MainActivity + production NavHost đã build/chạy; debug entry point cấp fixture FAKE,
clock thuốc và clock UI cố định, có ảnh Light/Dark/Normal/Easy/scroll và ca EN hoãn/xác nhận.
S04 vẫn chưa đạt bố cục frame. Bốn màn còn lại thiếu tám PNG gốc và chưa được nghiệm thu.
Không đổi contract/backend/OCR/DAV/AlarmManager hoặc G4.

## Đối chiếu tiêu chí hoàn thành
- [ ] Bám Figma và đủ state/callback cho cả năm màn.
- [ ] Đủ VI/EN/Easy/scroll/IME và permission/read-only/error/retry.
- [x] Build/unit/lint/debug/AndroidTest APK qua trên source cuối.
- [x] Capture S04 qua route thật:4/4; EN hoãn/xác nhận:1/1 (FAKE).
- [ ] Reviewer đã đối chiếu và duyệt các sai khác có chủ đích.

## Cách kiểm tra & Thiết bị đã thử
Windows/Temurin21.0.13.1. AVD riêng Glueck75Capture,API37,1080×2400,420dpi,vi-VN,font1.0;
serial emulator-5584,ADB5038. FAKE synthetic medication fixture, epoch1797419880000.
Xem [QA và lệnh tái hiện](issue75_visual_review.md), gồm precondition app FAKE sạch trên AVD riêng trước capture.

Đã chạy wrapper: :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest.
Unit372/372,fail0/error0/skip0; lint/APK PASS. Không dùng kết quả production #74 thay cho UI FAKE.
Source:2184fd1 + dirty worktree được ràng buộc bằng [manifest](../assets/issue75/s04-20261216-134213/source-manifest.json).

## Ảnh chụp / Nguồn Figma
- [Báo cáo Figma/Android/overlay/diff](../assets/issue75/s04-20261216-134213/diff/index.html).
- [Sáng](../assets/issue75/s04-20261216-134213/android/vi_S04_light_normal.png) /
  [Tối](../assets/issue75/s04-20261216-134213/android/vi_S04_dark_normal.png) /
  [Easy Sáng](../assets/issue75/s04-20261216-134213/android/vi_S04_light_easy.png) /
  [Easy Tối](../assets/issue75/s04-20261216-134213/android/vi_S04_dark_easy.png).
- [EN](../assets/issue75/s04-20261216-134213/android/en_S04_light_normal.png), ảnh scroll cùng thư mục.
- S04 PNG gốc theo manifest bàn giao2026-12-11T22:29:54.073Z,412×1481; chưa xác minh version live mới hơn.

| Màn | Sáng | Tối | Android Sáng/Tối/Easy |
| --- | --- | --- | --- |
| S03 | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-3219) | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-3437) | NOT RUN |
| S04 | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-645) | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-928) | Capture PASS; visual CHƯA ĐẠT |
| S05 | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-3659) | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-3991) | NOT RUN |
| S17 | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6651) | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6743) | NOT RUN |
| S21 | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-7581) | [Frame](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-7864) | NOT RUN |

## Sai khác và phần còn chờ
S04 còn sai header, cấu trúc/tỷ lệ Tổng quan và hàng compact/icon/CTA. Chưa có thống kê tuần tương ứng trong DaySchedule;
cần reviewer chốt trạng thái thiếu nguồn. Fixture mới chỉ có một lượt, chưa khớp dữ liệu frame đầy đủ.
Thanh đáy Light Liquid Glass kế thừa quyết định #69. Chưa có sai khác mới nào được reviewer duyệt.
Thiếu quyền/read-only/error/retry/notification target và bốn màn khác: NOT RUN trên bản UI mới.
S17 real có thể rỗng; không thêm backend/demo mới để lấp. Giữ giới hạn DAV/Storage của #74.

## Checklist trước khi gửi review
- [x] Nhánh feat/75-g2-figma-screens đúng quy ước.
- [x] Unit/lint/APK thành công.
- [ ] Hoàn tất đủ năm màn và nghiệm thu theo PNG gốc.
- [ ] Reviewer tự chạy đúng source và duyệt sai khác.
- [x] Không đổi contract hoặc sửa gói khác.
- [x] Không đưa secret/config local/dataset/APK vào thay đổi.

## Cập nhật bản S04 chốt 16/12/2026

Ba vùng header/overview/dose rows đã triển khai và kiểm qua route thật.
Bộ bắt buộc PASS trên source cuối:372 unit,lint,2APK; capture4/4,state matrix9/9,EN1/1,shell2/2.
[Bằng chứng cuối](../assets/issue75/s04-20261216-151219/diff/index.html) /
[QA cập nhật](issue75_visual_review.md#kết-quả-chốt-s04--16122026-1512-gmt7-thay-kết-luận-source-cũ-ở-trên).
S04 có thể gửi reviewer kiểm, chưa đủ điều kiện approve Figma: thiếu data/control thống kê tuần,
header Back/avatar fallback và tương tác mở dialog cần chốt; chưa kiểm chạm notification hệ thống/pending write retry.
Bốn màn còn lại thiếu8PNG. PR vẫn là dự thảo nội dung, chưa mở; reviewer chính duy nhất @nguyenthanhhauyen.
