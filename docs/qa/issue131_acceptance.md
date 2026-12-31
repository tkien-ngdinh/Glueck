# Nghiệm thu issue #131

**Trạng thái:** chưa đủ để nghiệm thu. Dữ liệu, timeline và giao diện mở ảnh đã xong và có test. Còn thiếu máy thật và Cloud (QA-01, QA-04).

Ngày chạy: 31/12/2026.

## Đã có

| Phần | Kiểm bằng |
| --- | --- |
| Mở chứng từ qua C01 ở đúng revision, sai liên kết hoặc loại thì từ chối, mất quyền thì đóng ảnh và chặn lần mở sau, quyền khác đổi thì giữ, chuyển trang lỗi mạng thì giữ trang cũ | `EvidenceViewerTest` |
| Ảnh hóa đơn chép sang gia đình, chép lỗi vẫn lưu được hóa đơn, ảnh được ghi nợ và chép lại khi tải S05, lỗi liên tiếp thì giãn dần | `EvidenceViewerTest` |
| Sự kiện C03, C04, C17, C21; sửa ghi nhầm thì gỡ; lỗi mạng, timeout, từ chối quyền thì ghi nợ và gửi lại | `G2TimelineTest` |
| Nút "Xem ảnh" ở S03, S05, S17; hộp thoại ảnh và PDF dùng chung với S21; Sáng, Tối, Easy Mode; vùng chạm 48/56 dp; lỗi mở ảnh | `Issue131PaperCaptureTest` 4/4 trên AVD API 37, 1080×2400, 420 dpi, vi-VN, cỡ chữ 1.0. So với Figma: `docs/reviews/issue-131/README.md` |
| Rules với người chăm sóc có `WRITE` và chủ hồ sơ: ghi, gỡ, ghi lại | Script tạm trên Firestore Emulator, không commit |
| Bản chép hóa đơn ở `FIREBASE`: người có quyền kho `WRITE` tạo, đánh dấu và liên kết được; người chỉ có `READ` xem được; người lạ bị từ chối | Script tạm, không commit: `firestore.rules` trên Firestore Emulator và `functions/src/g4_storage/storageCore.ts` với kho trong bộ nhớ. Chưa gọi Render và Supabase thật |
| `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug` | Đạt |

## Chưa có

- **`Issue131InstrumentedTest`:** reviewer đã chạy đạt trên AVD API 34 với Firebase Emulator, tại commit `4e0f6ee`. Chưa chạy lại sau khi thêm phần ghi nợ ảnh hóa đơn. Ở `EMULATOR`, `storage.rules` chưa có đường dẫn chứng từ của gia đình nên ảnh không chép được và S05 mở bản gốc.
- **QA-01, QA-04 trên máy thật với `FIREBASE`:** chưa chạy, cần điện thoại và `app/google-services.json`.

## Lỗi cần chủ Rules xử lý

Người chăm sóc chỉ có `MEDICATION × READ/CONFIRM_INTAKE` ghi nhận được lượt uống nhưng không gỡ được mục timeline sau khi sửa. Firestore báo vượt trần 1.000 biểu thức ở `update` của `profiles/{id}/timeline`. S01 vì vậy vẫn hiện lượt đã sửa là đã uống.

## Chạy lại test trên máy ảo

Giao diện (không cần Firebase, ảnh lưu ở `files/review89` của app):

```powershell
adb shell am instrument -w -e class com.glueck.app.features.g2_medication.ui.Issue131PaperCaptureTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```

Dữ liệu và timeline:

Đặt `USE_FIREBASE_EMULATOR=true`, bật emulator Auth, Firestore và Storage, cài APK debug và androidTest rồi chạy:

```powershell
adb shell am instrument -w -e issue131 true -e class com.glueck.app.features.g2_medication.data.Issue131InstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```
