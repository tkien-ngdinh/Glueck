# Issue #131 · Xem chứng từ trên S03, S05, S17, S21

Trang **Glueck Android · Bản triển khai**, section [`3293:1210`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-1210), tạo ngày 30/12/2026.

| Trạng thái | Màn | Node nguồn (Sáng / Tối) | Node Glueck đích (Sáng / Tối) | Ghi chú |
| --- | --- | --- | --- | --- |
| S03 · Đã lưu, xem ảnh đơn | `S03` | [`2062:3219`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-3219) / [`2062:3437`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-3437) | [`3293:2705`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2705) / [`3293:2706`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2706) | Nhân bản S03, cuộn tới phần vừa lưu. Thêm thẻ "Ảnh đơn thuốc" |
| S05 · Chi tiết lô, ảnh hóa đơn | `S05` | [`2062:6651`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6651) / [`2062:6743`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6743) | [`3293:2600`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2600) / [`3293:2557`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2557) | Trang chi tiết lô theo bản nháp `S05-LOT-DAYS` của #126, vốn dựng từ S17. Thêm thẻ "Ảnh hóa đơn" |
| S17 · Xem đơn, ảnh đơn tái khám | `S17` | [`2062:6651`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6651) / [`2062:6743`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6743) | [`3293:2673`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2673) / [`3293:2641`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2641) | Trang `S17-SOURCES` của #113, theo Loopra 68 Transfer `51:102809` / `51:113125`. Thêm mục "Ảnh đơn tái khám" |
| S05 · Xem ảnh hóa đơn | `S05` | [`3274:2262`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2262) / [`3274:2342`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2342) | [`3293:2435`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2435) / [`3293:2379`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2379) | Hộp thoại xem tệp của S19. S03 và S17 dùng chung hộp thoại này |
| S21 · Xem chứng nhận PDF | `S21` | [`2062:7581`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-7581) / [`2062:7864`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-7864) | [`3293:2703`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2703) / [`3293:2704`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3293-2704) | Nhân bản S21, phủ hộp thoại của S19. Thêm hàng chuyển trang |

Thẻ có nút "Xem ảnh" lấy từ thẻ "Mở offline" của S19 ([`3274:2262`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2262) / [`3274:2342`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3274-2342)): cùng font, cỡ chữ, màu, lề và bo góc.

Phần duy nhất chưa có mẫu trong Figma là hàng "‹ Trang 1/2 ›" cho PDF nhiều trang. Reviewer chưa duyệt các frame này.

## So với app

Mỗi ảnh gồm Figma, app và lớp chồng 50%. Ảnh Figma chụp thẳng từ frame ở mức 100% ngày 30/12/2026. Ảnh app do `Issue131PaperCaptureTest` chụp từ giao diện thật với dữ liệu cố định, trên AVD API 37, 1080×2400, 420 dpi, vi-VN, cỡ chữ 1.0.

| Trạng thái | Sáng | Tối |
| --- | --- | --- |
| S03 · Đã lưu, xem ảnh đơn | [ảnh](android/compare_S03-SAVED_light.png) | [ảnh](android/compare_S03-SAVED_dark.png) |
| S05 · Chi tiết lô, ảnh hóa đơn | [ảnh](android/compare_S05-LOT-PAPER_light.png) | [ảnh](android/compare_S05-LOT-PAPER_dark.png) |
| S17 · Xem đơn, ảnh đơn tái khám | [ảnh](android/compare_S17-SOURCES-PAPER_light.png) | [ảnh](android/compare_S17-SOURCES-PAPER_dark.png) |
| S05 · Xem ảnh hóa đơn | [ảnh](android/compare_PAPER-IMAGE_light.png) | [ảnh](android/compare_PAPER-IMAGE_dark.png) |
| S21 · Xem chứng nhận PDF | [ảnh](android/compare_PAPER-PDF_light.png) | [ảnh](android/compare_PAPER-PDF_dark.png) |

Easy Mode và trạng thái mở ảnh lỗi: [easy_mode.png](android/easy_mode.png). Chuyển trang PDF bị lỗi mạng (Sáng, Tối, Easy Mode Sáng, Easy Mode Tối): [paper_pdf_error.png](android/paper_pdf_error.png). Trang cũ được giữ, dòng lỗi dùng lại `G2Feedback` như dưới thẻ. Figma không có frame riêng cho các phần này.

Sai khác còn lại, chờ reviewer đồng ý:

- **S03, phần trên:** app hiện thuốc đã chọn và khóa nút quét vì đơn đã lưu. Frame giữ danh sách kết quả của mẫu S03 gốc. Phần mới của #131 nằm ở hai thẻ dưới.
- **S05, hộp thoại ảnh hóa đơn:** thấp hơn frame khoảng 12 dp vì Android tự căn giữa hộp thoại. Kích thước và khoảng cách bên trong khớp.
- **S05, thẻ thông tin lô:** đường kẻ của app nằm dưới "Vị trí cất giữ", của frame nằm dưới "Hạn dùng". Thẻ này có từ trước #131 nên không sửa.
- **S17, cột phải:** chữ trong frame lệch phải khoảng 4 dp do nhập từ SVG. App căn đúng lề thẻ.
- **Nút chuyển trang bị khóa:** app dùng token `disabledAlpha` 0,45, frame vẽ 0,38.
- **Thanh trạng thái** chỉ có trong ảnh app.

`figma/` chứa ảnh frame và SVG đã đưa vào Figma. Sau khi nhập, khoảng cách chữ và độ đậm được chỉnh lại trong Figma theo S19, vì bước nhập SVG làm mất hai giá trị này. `S03-SAVED` và `PAPER-PDF` là lớp phủ trong suốt, nằm trên bản nhân của S03 và S21.
