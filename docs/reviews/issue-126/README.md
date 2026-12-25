# Issue #126 · S04 và S05: bản nháp và ảnh Android

Trang Glueck trong Figma chưa có frame cho các trạng thái này. Đây là **bản nháp dựng lại từ lớp của frame nguồn, không phải ảnh xuất từ Figma**. Ngày 25/12/2026, chủ G2 báo leader đã đồng ý viết Compose theo bản nháp này. Reviewer chưa duyệt giao diện.

| Frame | Trạng thái | Node nguồn (Sáng / Tối) | Node Glueck đích (Sáng / Tối) |
| --- | --- | --- | --- |
| `S04-DOSE` | Mở lượt từ nút thông báo | S17 `2062:6651` / `2062:6743`, qua S05-LOT; thẻ ghi chú Loopra 46 Top up `51:99845` / `51:110073` | Chưa có |
| `S04-DOSE-RECORDED` | Lượt đã xác nhận, có lịch sử sửa | Như trên; thẻ danh sách S04 `2062:645` / `2062:928` | Chưa có |
| `S04-CORRECT` | Nhập lý do sửa | Loopra 68 Transfer `51:102809` / `51:113125`, S07 `2062:1215` / `2062:1300` | Chưa có |
| `S05-LOT-DAYS` | Đủ dữ liệu để tính ngày | S05 chi tiết lô, từ S17 `2062:6651` / `2062:6743` | Chưa có |
| `S05-LOT-NODATA` | Thiếu dữ liệu hoặc khác đơn vị | Như trên | Chưa có |

Các node nguồn của phần S05 lấy từ [bảng đối chiếu PR 116](../pr-116/README.md).

![Tổng quan 5 frame Sáng và Tối](overview.png)

## So với ảnh Android

AVD API 37, 1080×2400, 420 dpi, `vi-VN`, cỡ chữ hệ thống 1.0. Hàng trên là bản nháp, hàng dưới là app.

![Sáng](android/compare_light.png)

![Tối](android/compare_dark.png)

EasyMode, gồm cả lúc mở bàn phím: VI Sáng, VI Tối, EN Sáng.

![EasyMode](android/easy.png)

Lượt đang "Chờ kho" không hủy được lịch, hộp thoại dùng lại kiểu của "Hủy lịch uống": VI Sáng, VI Tối, VI EasyMode, EN EasyMode. Trạng thái này thêm sau review nên chưa có bản nháp.

![Chưa hủy được lịch](android/cancel_held.png)

Tỷ lệ điểm ảnh lệch trên 15, đo bằng `scripts/visual_review.py`, tính cả thanh trạng thái:

| Frame | Sáng | Tối |
| --- | --- | --- |
| `S04-DOSE` | 3,90% | 4,05% |
| `S04-DOSE-RECORDED` | 3,24% | 3,55% |
| `S04-CORRECT` | 3,52% | 3,48% |
| `S05-LOT-DAYS` | 2,93% | 3,00% |
| `S05-LOT-NODATA` | 3,52% | 3,60% |

Khác bản nháp có chủ đích: mỗi dòng trong "Lịch sử sửa" có thêm giờ của lần ghi cũ, vì `CorrectionEvent` phải giữ được lần ghi trước. Ảnh `S05-LOT-NODATA` dùng dữ liệu test "8 viên", bản nháp ghi "5 hộp"; bố cục không đổi.

Chụp lại, đổi `vi-VN` thành `en` để có ảnh tiếng Anh. Ảnh nằm ở `files/review89/` của app:

```powershell
adb shell cmd locale set-app-locales com.glueck.app --locales vi-VN
```

```powershell
adb shell am instrument -w -e class com.glueck.app.features.g2_medication.ui.S04IntakeCaptureTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```

## Cần reviewer chốt

- Trước đây S04 mở lượt trong hộp thoại nổi. Nay là trang đầy đủ, dùng lại bố cục chi tiết lô của S05. "Sửa lịch" và "Hủy lịch" chuyển lên đầu trang, thao tác bên trong giữ nguyên.
- Vị trí hai nút không đổi theo nút vừa bấm trên thông báo, để tránh bấm nhầm. Chỉ thẻ ghi chú đổi theo.

## Chữ theo trạng thái

| Chỗ | Trường hợp | Chữ |
| --- | --- | --- |
| Thẻ ghi chú `S04-DOSE` | Bấm "Đã uống" | Bạn vừa chọn “Đã uống” từ thông báo |
| | Bấm "Hoãn" | Bạn vừa chọn “Hoãn” từ thông báo |
| | Mở từ danh sách | Không hiện thẻ |
| Thẻ ghi chú `S04-CORRECT` | Kho đã trừ, người sửa có quyền kho | Lượng đã trừ được trả lại kho |
| | Kho đã trừ, người sửa không có quyền kho | Kho chưa đổi, chờ người có quyền kho |
| | Kho chưa trừ | Không có gì để trả lại kho |
| `S04-CORRECT` | Lý do trống hoặc quá 200 ký tự | Nút lưu tắt |
| Hộp thoại "Hủy lịch" | Lượt đang "Chờ kho" | Chưa hủy được lịch, kèm cách trả thuốc về kho |
| S17, áp dụng đổi đơn | Dừng hoặc đổi thuốc có lượt "Chờ kho" | Một lượt đang chờ trả thuốc về kho nên chưa áp dụng thay đổi nào |
| Đủ dùng (hồ sơ đang chọn), S05 | Lô hết trước lịch | 4 ngày |
| | Lịch hết trước lô | Hết lịch đã đặt (4 ngày) |
| | Thiếu dữ liệu | Chưa đủ dữ liệu quy đổi |

## Đưa vào Figma

1. Mở trang **Glueck Android · Bản triển khai**, kéo 10 file SVG trong `figma/` vào vùng G2, cạnh S04 và S05. Chữ là lớp text dùng font Google Sans Flex, sửa trực tiếp được.
2. Đặt tên frame theo mã ở bảng trên, thêm "Sáng" hoặc "Tối".
3. Điền node đích vào bảng, rồi xuất lại PNG 1× từ Figma để thay ảnh nháp.
