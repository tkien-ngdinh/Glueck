# Nghiệm thu issue #131

**Trạng thái:** chưa đủ để nghiệm thu. Phần dữ liệu và timeline đã xong và có test. Còn thiếu giao diện mở ảnh, máy thật và Cloud.

Ngày chạy: 30/12/2026.

## Đã có

| Phần | Kiểm bằng |
| --- | --- |
| Mở chứng từ qua C01 ở đúng revision, sai liên kết hoặc loại thì từ chối, mất quyền thì đóng ảnh và chặn lần mở sau | `EvidenceViewerTest` |
| Ảnh hóa đơn chép sang gia đình, chép lỗi vẫn lưu được hóa đơn | `EvidenceViewerTest` |
| Sự kiện C03, C04, C17, C21; sửa ghi nhầm thì gỡ; lỗi mạng, timeout, từ chối quyền thì ghi nợ và gửi lại | `G2TimelineTest` |
| Rules với người chăm sóc có `WRITE` và chủ hồ sơ: ghi, gỡ, ghi lại | Script tạm trên Firestore Emulator, không commit |
| `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug` | Đạt |

## Chưa có

- **Giao diện S03, S05, S17:** chưa có nút mở ảnh. Trang Glueck trong Figma chưa có frame cho các trạng thái này, và issue yêu cầu có frame cùng link node trước khi viết Compose. S21 dùng hộp thoại có sẵn.
- **`Issue131InstrumentedTest`:** đã viết và biên dịch, chưa chạy. Máy phát triển không đủ dung lượng đĩa để tạo phân vùng cho AVD.
- **QA-01, QA-04 trên máy thật với `FIREBASE`:** chưa chạy, cần điện thoại và `app/google-services.json`.

## Lỗi cần chủ Rules xử lý

Người chăm sóc chỉ có `MEDICATION × READ/CONFIRM_INTAKE` ghi nhận được lượt uống nhưng không gỡ được mục timeline sau khi sửa. Firestore báo vượt trần 1.000 biểu thức ở `update` của `profiles/{id}/timeline`. S01 vì vậy vẫn hiện lượt đã sửa là đã uống.

## Chạy lại test trên máy ảo

Đặt `USE_FIREBASE_EMULATOR=true`, bật emulator Auth, Firestore và Storage, cài APK debug và androidTest rồi chạy:

```powershell
adb shell am instrument -w -e issue131 true -e class com.glueck.app.features.g2_medication.data.Issue131InstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```
