# PR #116 · đối chiếu UI C05 với Figma

Các thao tác kho mở thành màn đầy đủ thay cho hộp thoại nổi. Trang Glueck trong Figma chưa có frame riêng cho năm màn này, nên bố cục và giá trị lớp lấy từ các frame gần nhất trong bản `.fig` đã bàn giao ở PR #89.

| Màn | Frame nguồn (Sáng / Tối) | Phần dùng lại |
| --- | --- | --- |
| S05-ISSUE | S23 `2062:8771` / `2062:8902`, Loopra 46 Top up `51:99845` / `51:110073` | Chip chế độ, thẻ số 56sp, 4 mức chọn nhanh, danh sách chọn lô, thẻ ghi chú |
| S05-TRANSFER | Loopra 68 Transfer `51:102809` / `51:113125`, S07 `2062:1215` / `2062:1300` | Tiêu đề và phụ đề, ô nhập 52dp, thẻ số 40sp |
| S05-STOCKTAKE | S23 `2062:8771` / `2062:8902` | Thẻ số với ô ghi chú 44dp ở giữa |
| S05-LOT | S17 `2062:6651` / `2062:6743` | Huy hiệu 72dp, tiêu đề 40sp, thẻ thông tin, hai nút 149/221dp |
| S05-HISTORY | Loopra 68 Transfer, S04 `2062:645` / `2062:928` | Danh sách lô, thẻ danh sách có vạch nhấn |

## Thư mục

- `figma/`: khung chuẩn 412×915, **bản nháp ghép từ lớp và nét chữ của các frame nguồn, không phải ảnh xuất từ Figma**. File SVG kéo thẳng vào Figma được để tạo frame Glueck chính thức.
- `android/`: ảnh chụp route S05 thật trên AVD API 37, 1080×2400, 420dpi, vi-VN. Hậu tố `-IME` là lúc đang mở bàn phím.
- `diff/index.html`: báo cáo của `scripts/visual_review.py`. Chỉ gồm năm màn mới. S05 được đo riêng phần đầu màn với PNG chính thức trong `docs/assets/figma`, số đo ở bảng dưới.

## Chênh lệch đo được

Không tính thanh trạng thái và vạch điều hướng của hệ thống. Cột giữa là sai khác RGB trung bình trên thang 255.

| Màn | Theme | Sai khác trung bình | Điểm ảnh lệch trên 24 |
| --- | --- | --- | --- |
| S05 | Sáng | 7.85 | 9.15% |
| S05 | Tối | 7.85 | 7.54% |
| S05-ISSUE | Sáng | 3.70 | 3.75% |
| S05-ISSUE | Tối | 3.64 | 3.59% |
| S05-TRANSFER | Sáng | 3.97 | 3.88% |
| S05-TRANSFER | Tối | 3.95 | 3.68% |
| S05-STOCKTAKE | Sáng | 3.57 | 3.58% |
| S05-STOCKTAKE | Tối | 3.51 | 3.39% |
| S05-LOT | Sáng | 1.93 | 2.06% |
| S05-LOT | Tối | 1.90 | 1.91% |
| S05-HISTORY | Sáng | 3.85 | 4.01% |
| S05-HISTORY | Tối | 3.87 | 3.93% |

Phần còn lại ở năm màn mới là viền khử răng cưa của chữ và độ lệch làm tròn dp. Ở S05, số đo còn gồm thanh đáy nổi: PNG Figma của S05 không có thanh này trong khung nhìn đầu.

## Chạy lại

Test `S05StockDialogCaptureTest` đi đúng luồng thật: xuất 2 hộp, chuyển lô sang Kệ A2 với ngưỡng 2, kiểm kê còn 5, mở chi tiết lô rồi lịch sử.
