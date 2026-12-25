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

## Ảnh app của mọi trạng thái mới

Ảnh thay cho frame Figma chưa có. Khi có frame thì bổ sung sau. Mọi ảnh chụp trên cùng AVD ở trên, chữ hệ thống bằng tiếng Anh vì máy ảo đặt `en-US`, còn app đặt `vi-VN`. Dữ liệu là dữ liệu mẫu cố định.

### Thông báo

| Trạng thái | Sáng | Tối |
| --- | --- | --- |
| `REMINDER-SHADE`<br>Thông báo nhắc có hai nút “Đã uống” và “Hoãn” | <img src="android/states/REMINDER-SHADE_light.png" width="200" alt="REMINDER-SHADE Sáng"> | <img src="android/states/REMINDER-SHADE_dark.png" width="200" alt="REMINDER-SHADE Tối"> |

### S04 · lượt chưa xác nhận

| Trạng thái | Sáng | Tối |
| --- | --- | --- |
| `S04-DOSE`<br>Mở từ nút “Đã uống” | <img src="android/states/S04-DOSE_light.png" width="200" alt="S04-DOSE Sáng"> | <img src="android/states/S04-DOSE_dark.png" width="200" alt="S04-DOSE Tối"> |
| `S04-DOSE-SNOOZE`<br>Mở từ nút “Hoãn” | <img src="android/states/S04-DOSE-SNOOZE_light.png" width="200" alt="S04-DOSE-SNOOZE Sáng"> | <img src="android/states/S04-DOSE-SNOOZE_dark.png" width="200" alt="S04-DOSE-SNOOZE Tối"> |
| `S04-DOSE-OPENED`<br>Mở từ thân thông báo | <img src="android/states/S04-DOSE-OPENED_light.png" width="200" alt="S04-DOSE-OPENED Sáng"> | <img src="android/states/S04-DOSE-OPENED_dark.png" width="200" alt="S04-DOSE-OPENED Tối"> |
| `S04-DOSE-LIST`<br>Mở từ danh sách, chưa tới giờ: không có thẻ ghi chú | <img src="android/states/S04-DOSE-LIST_light.png" width="200" alt="S04-DOSE-LIST Sáng"> | <img src="android/states/S04-DOSE-LIST_dark.png" width="200" alt="S04-DOSE-LIST Tối"> |
| `S04-DOSE-SNOOZED`<br>Đã hoãn: có giờ nhắc và giờ đã đặt | <img src="android/states/S04-DOSE-SNOOZED_light.png" width="200" alt="S04-DOSE-SNOOZED Sáng"> | <img src="android/states/S04-DOSE-SNOOZED_dark.png" width="200" alt="S04-DOSE-SNOOZED Tối"> |
| `S04-DOSE-ERROR`<br>Ghi lỗi | <img src="android/states/S04-DOSE-ERROR_light.png" width="200" alt="S04-DOSE-ERROR Sáng"> | <img src="android/states/S04-DOSE-ERROR_dark.png" width="200" alt="S04-DOSE-ERROR Tối"> |
| `S04-DOSE-CORRECTED`<br>Đã sửa hai lần: “Đã trả kho” và “Chờ kho” | <img src="android/states/S04-DOSE-CORRECTED_light.png" width="200" alt="S04-DOSE-CORRECTED Sáng"> | <img src="android/states/S04-DOSE-CORRECTED_dark.png" width="200" alt="S04-DOSE-CORRECTED Tối"> |
| `S04-EDIT`<br>Sửa lịch | <img src="android/states/S04-EDIT_light.png" width="200" alt="S04-EDIT Sáng"> | <img src="android/states/S04-EDIT_dark.png" width="200" alt="S04-EDIT Tối"> |
| `S04-CANCEL`<br>Hộp thoại hủy lịch | <img src="android/states/S04-CANCEL_light.png" width="200" alt="S04-CANCEL Sáng"> | <img src="android/states/S04-CANCEL_dark.png" width="200" alt="S04-CANCEL Tối"> |
| `S04-CANCEL-HELD`<br>Hộp thoại chặn hủy lịch khi lượt đang “Chờ kho” | <img src="android/states/S04-CANCEL-HELD_light.png" width="200" alt="S04-CANCEL-HELD Sáng"> | <img src="android/states/S04-CANCEL-HELD_dark.png" width="200" alt="S04-CANCEL-HELD Tối"> |

### S04 · lượt đã xác nhận và sửa

| Trạng thái | Sáng | Tối |
| --- | --- | --- |
| `S04-DOSE-RECORDED`<br>Kho đã trừ, có lịch sử sửa | <img src="android/states/S04-DOSE-RECORDED_light.png" width="200" alt="S04-DOSE-RECORDED Sáng"> | <img src="android/states/S04-DOSE-RECORDED_dark.png" width="200" alt="S04-DOSE-RECORDED Tối"> |
| `S04-RECORDED-PENDING`<br>Kho chờ đối soát | <img src="android/states/S04-RECORDED-PENDING_light.png" width="200" alt="S04-RECORDED-PENDING Sáng"> | <img src="android/states/S04-RECORDED-PENDING_dark.png" width="200" alt="S04-RECORDED-PENDING Tối"> |
| `S04-RECORDED-UNLINKED`<br>Chưa liên kết lô | <img src="android/states/S04-RECORDED-UNLINKED_light.png" width="200" alt="S04-RECORDED-UNLINKED Sáng"> | <img src="android/states/S04-RECORDED-UNLINKED_dark.png" width="200" alt="S04-RECORDED-UNLINKED Tối"> |
| `S04-CORRECT`<br>Sửa, kho được trả lại | <img src="android/states/S04-CORRECT_light.png" width="200" alt="S04-CORRECT Sáng"> | <img src="android/states/S04-CORRECT_dark.png" width="200" alt="S04-CORRECT Tối"> |
| `S04-CORRECT-IME`<br>Sửa, đang mở bàn phím | <img src="android/states/S04-CORRECT-IME_light.png" width="200" alt="S04-CORRECT-IME Sáng"> | <img src="android/states/S04-CORRECT-IME_dark.png" width="200" alt="S04-CORRECT-IME Tối"> |
| `S04-CORRECT-WAITING`<br>Sửa, người sửa không có quyền kho | <img src="android/states/S04-CORRECT-WAITING_light.png" width="200" alt="S04-CORRECT-WAITING Sáng"> | <img src="android/states/S04-CORRECT-WAITING_dark.png" width="200" alt="S04-CORRECT-WAITING Tối"> |
| `S04-CORRECT-NONE`<br>Sửa, kho chưa trừ | <img src="android/states/S04-CORRECT-NONE_light.png" width="200" alt="S04-CORRECT-NONE Sáng"> | <img src="android/states/S04-CORRECT-NONE_dark.png" width="200" alt="S04-CORRECT-NONE Tối"> |
| `S04-CORRECT-ERROR`<br>Lưu sửa đổi bị lỗi, lý do vẫn còn | <img src="android/states/S04-CORRECT-ERROR_light.png" width="200" alt="S04-CORRECT-ERROR Sáng"> | <img src="android/states/S04-CORRECT-ERROR_dark.png" width="200" alt="S04-CORRECT-ERROR Tối"> |

### S05 và S17

| Trạng thái | Sáng | Tối |
| --- | --- | --- |
| `S05-LOT-DAYS`<br>Lô hết trước lịch | <img src="android/states/S05-LOT-DAYS_light.png" width="200" alt="S05-LOT-DAYS Sáng"> | <img src="android/states/S05-LOT-DAYS_dark.png" width="200" alt="S05-LOT-DAYS Tối"> |
| `S05-LOT-SCHEDULE`<br>Lịch hết trước lô | <img src="android/states/S05-LOT-SCHEDULE_light.png" width="200" alt="S05-LOT-SCHEDULE Sáng"> | <img src="android/states/S05-LOT-SCHEDULE_dark.png" width="200" alt="S05-LOT-SCHEDULE Tối"> |
| `S05-LOT-NODATA`<br>Chưa đủ dữ liệu quy đổi | <img src="android/states/S05-LOT-NODATA_light.png" width="200" alt="S05-LOT-NODATA Sáng"> | <img src="android/states/S05-LOT-NODATA_dark.png" width="200" alt="S05-LOT-NODATA Tối"> |
| `S05-HISTORY-REVERSED`<br>Lịch sử lô: trả lại kho do sửa lần uống | <img src="android/states/S05-HISTORY-REVERSED_light.png" width="200" alt="S05-HISTORY-REVERSED Sáng"> | <img src="android/states/S05-HISTORY-REVERSED_dark.png" width="200" alt="S05-HISTORY-REVERSED Tối"> |
| `S17-HELD`<br>Đổi đơn bị chặn vì một lượt đang “Chờ kho” | <img src="android/states/S17-HELD_light.png" width="200" alt="S17-HELD Sáng"> | <img src="android/states/S17-HELD_dark.png" width="200" alt="S17-HELD Tối"> |
### EasyMode

EasyMode Sáng của các trạng thái trên, trừ những trạng thái đã có trong ảnh EasyMode và hộp thoại chặn hủy ở phần trước. `S17-HELD` đã chạy test ở EasyMode, chưa đính ảnh.

![EasyMode các trạng thái còn lại](android/states_easy.png)

Chụp lại bằng ba lớp dưới đây. Lệnh cài APK cần `-g` để app có quyền gửi thông báo.

```powershell
adb shell am instrument -w -e class com.glueck.app.features.g2_medication.ui.S04IntakeCaptureTest,com.glueck.app.features.g2_medication.ui.Issue126StatesCaptureTest,com.glueck.app.features.g2_medication.ui.ReminderShadeCaptureTest,com.glueck.app.features.g2_medication.ui.S17TransitionCaptureTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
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
