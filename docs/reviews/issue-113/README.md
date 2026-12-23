# Issue #113 · C17 đối chiếu đơn tái khám trên dữ liệu thật

## Kết quả kiểm tra

| Kiểm tra | Kết quả |
| --- | --- |
| `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` | 476 test đạt, sau khi merge `main` |
| `firebase/tests/g2.rules.test.mjs` | 26 test đạt, gồm ChangeSet 10 mục, 40 lượt hủy và 40 lượt tạo |
| `C17TransitionInstrumentedTest`, APK EMULATOR, AVD API 37 | 2 test đạt |
| `S17TransitionCaptureTest` và `G2RouteCaptureTest` với `screens=S17`, APK FAKE | 8 test đạt |

`C17TransitionInstrumentedTest` chạy với Auth và Firestore emulator cùng Rules trong repo:

- Mở S17 từ màn Thuốc, xác nhận từng mục, xem trước rồi áp dụng. Kiểm tra dữ liệu C04, báo thức T02a và PendingIntent của từng lượt, sau đó mở S04.
- Một mục có phiên bản cũ thì cả ChangeSet bị từ chối, lịch và báo thức giữ nguyên.
- Hai lần áp dụng cùng lúc và gửi lại đều chỉ tạo một bản ghi. Nội dung khác trên cùng ChangeSet bị từ chối.

## Đối chiếu Figma

| Màn | Frame nguồn (Sáng / Tối) | Ghi chú |
| --- | --- | --- |
| S17 | `2062:6651` / `2062:6743` | Route thật, dữ liệu FAKE cố định |
| S17-REVIEW, S17-DUE, S17-APPLIED | S17 `2062:6651` / `2062:6743` | Cùng bố cục, thêm nhãn "Cần xác nhận", "Đã áp dụng", thẻ cảnh báo kho và thẻ báo có lượt uống vừa đến giờ |
| S17-LINE, S17-PREVIEW, S17-SOURCES | Loopra 68 Transfer `51:102809` / `51:113125` | Dùng lại trang thao tác của S05. Reviewer đã đồng ý không cần frame Glueck riêng |

Sai khác của S17 do `scripts/visual_review.py` đo (`diff/index.html`):

| Theme | Sai khác trung bình | Điểm ảnh lệch trên 15 |
| --- | --- | --- |
| Sáng | 4.66 | 4.53% |
| Tối | 4.72 | 4.65% |

Phần lệch dễ thấy nhất là khối tiêu đề: chữ trong PNG Figma nằm lệch tâm, còn app căn giữa. Các trạng thái mới chưa có frame nên chưa có số đo.

## Thư mục

- `emulator/`: ảnh luồng thật ở chế độ EMULATOR, theo thứ tự thao tác.
- `android/`: ảnh dữ liệu cố định, Sáng/Tối, Normal/Easy. Ảnh `S17-*` dựng trang thật trong test, không có thanh đáy.
- `diff/`, `device_env.txt`: báo cáo so ảnh và cấu hình AVD.

## Chạy lại

Đặt `USE_FIREBASE_EMULATOR=true` trong `local.properties`, build và cài APK, cấp quyền thông báo, báo thức chính xác và `ACCESS_LOCAL_NETWORK` (API 37 chặn `10.0.2.2` khi thiếu quyền này), rồi từ `firebase/` chạy `firebase emulators:start --project glueck-app-60a0d --only auth,firestore`.

```
adb shell am instrument -w -e c17 true -e class com.glueck.app.features.g2_medication.data.C17TransitionInstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```
