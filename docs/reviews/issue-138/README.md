# Issue #138 · Kiểm kê giữa lần ghi nhầm và lần sửa

Ngày 26/12/2026, nhánh `fix/138-c05-stocktake-double-return`, đã merge `main` tại `b28fc7a`. AVD API 37, Auth và Firestore emulator với Rules trong repo.

## Cách sửa

Mỗi lần kiểm kê ghi ID bút toán của nó vào `lastStocktakeId` của lô. Bút toán trừ kho của lần uống chép lại giá trị đang có trên lô. Khi sửa, hai giá trị khác nhau nghĩa là lô đã được đếm lại sau lần ghi: số tồn giữ nguyên và `reversal` là `COUNTED`. So ID thay vì so giờ, vì giờ của hai máy có thể lệch.

## Kiểm tra

| Phần | Kiểm tra | Kết quả |
| --- | --- | --- |
| Các bước trong issue | `C04CorrectionInstrumentedTest` pha `counted`, SDK thật: tồn 10, ghi nhầm còn 9, kiểm kê 10, sửa vẫn 10. Gửi lại lệnh không đổi gì | Đạt |
| Không có kiểm kê ở giữa | Cùng pha: ghi và sửa lại lần hai sau kiểm kê, kho trừ một lần và trả một lần. Các pha `record`, `reopen`, `race` của #126 chạy lại | Đạt |
| Rules | `g2.rules.test.mjs` 36/36, `firestore.rules.test.mjs` và `c10.rules.test.mjs` đạt. Ca mới: cộng kho sau kiểm kê bị từ chối, ghi `COUNTED` khi chưa kiểm kê hoặc khi thiếu quyền kho bị từ chối, chỉ kiểm kê mới đổi được dấu | Đạt |
| FAKE | `C04CorrectionTest`: kiểm kê sau lần ghi, trước lần ghi, và kiểm kê lô khác | Đạt |
| Giao diện | `Issue126StatesCaptureTest`: Sáng/Tối × Normal/Easy tiếng Việt, Sáng × Normal/Easy tiếng Anh | Đạt |
| `testDebugUnitTest`, `lintDebug`, `assembleDebug` | 540/540 unit test, lint 0 lỗi | Đạt |

## Ảnh

Trạng thái mới dùng lại nhãn và thẻ ghi chú có sẵn, không thêm component. Chưa có frame Figma.

- `S04-DOSE-COUNTED`: lịch sử sửa hiện "Đã kiểm kê".
- `S04-CORRECT-STOCK`: thẻ ghi chú báo trước rằng lô đã kiểm kê thì số tồn giữ nguyên.

![S04 sau khi lô được kiểm kê](s04-stocktake.png)

## Giới hạn

Ghi đầy đủ trong [contract G2](../../contracts/G2_medication_api.md):

- Kiểm kê ra đúng số đang ghi thì C05 không lưu gì, nên không có dấu và lần sửa sau đó vẫn cộng kho.
- Kiểm kê từ trước khi có `lastStocktakeId` không được nhận ra.
- Người không có quyền kho xác nhận lại một lượt "Chờ kho" đã được kiểm kê thì lô chưa bị trừ, cần kiểm kê lại.
- Sau khi deploy Rules mới, bản app cũ không kiểm kê được cho tới khi cập nhật.

Chưa chạy với Firebase cloud và máy thật.

## Chạy lại

Cần APK bật `USE_FIREBASE_EMULATOR`:

```powershell
adb shell am instrument -w -e issue126 counted -e class com.glueck.app.features.g2_medication.data.C04CorrectionInstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.glueck.app.features.g2_medication.ui.Issue126StatesCaptureTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```
