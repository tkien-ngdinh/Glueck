# Issue #139 · Mở lại lượt đã xác nhận của những ngày trước

Ngày 26/12/2026, nhánh `fix/139-c04-s04-earlier-recorded-doses`, đã merge `main` tại `b28fc7a`. AVD API 37.

## Cần reviewer chốt

Issue để ngỏ hai điểm, PR này chọn:

- **Khoảng ngày:** 7 ngày trước hôm nay, tính theo lúc ghi nhận. Đổi ở hằng số `EARLIER_DAYS`.
- **Vị trí:** thẻ "7 ngày trước" ở cuối tab **Đã qua**, lần ghi mới nhất nằm trên. Không có lượt nào thì không hiện thẻ. Tab **Hôm nay** và **Sắp tới** không đổi.

Chưa có frame Figma. Thẻ dùng lại tiêu đề, số lượt và dòng thuốc sẵn có của S04, không thêm component.

## Kiểm tra

| Phần | Kiểm tra | Kết quả |
| --- | --- | --- |
| Đi hết luồng trên màn | `S04IntakeCaptureTest#earlier*`, FAKE: ghi nhầm một lượt, sang hôm sau mở S04, vào **Đã qua**, mở lượt, sửa kèm lý do. Kho trả lại một lần, lượt mở lại trong **Hôm nay** | Đạt |
| Firestore SDK và Rules | `C04CorrectionInstrumentedTest` pha `earlier`, EMULATOR: lượt ghi 3 ngày trước có trong danh sách, 8 ngày trước thì không, lượt hôm nay không bị lặp. Gửi lệnh sửa hai lần, kho trả một lần | Đạt |
| Hôm nay không đổi | 14 ca S04 của `G2RouteCaptureTest`; `G2ViewModelTest`, `C04CorrectionTest` | Đạt |
| Mốc ngày | `C04CorrectionTest`: đúng 7 ngày, đầu ngày hôm nay, chỉ lấy lượt `RECORDED` | Đạt |
| `testDebugUnitTest`, `lintDebug`, `assembleDebug` | 542/542 unit test, lint 0 lỗi | Đạt |

Rules không đổi. Chưa chạy với Firebase cloud và máy thật.

Bản FAKE trước đây làm mất lượt cũ khỏi S04 sau khi sửa hoặc xác nhận lại, khác với Firestore. Phần này đã sửa cùng PR.

## Ảnh

Từ trái sang: EN Sáng EasyMode, EN Sáng, VI Tối EasyMode, VI Tối, VI Sáng EasyMode, VI Sáng.

![S04 với lượt của những ngày trước](s04-earlier.png)

## Chạy lại

```powershell
adb shell am instrument -w -e class com.glueck.app.features.g2_medication.ui.S04IntakeCaptureTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```

Với APK bật `USE_FIREBASE_EMULATOR`:

```powershell
adb shell am instrument -w -e issue126 earlier -e class com.glueck.app.features.g2_medication.data.C04CorrectionInstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```
