# Nghiệm thu issue #131

**Trạng thái:** chưa đủ để nghiệm thu. Phần lớn QA-01 và QA-04 đã đạt trên máy thật với Cloud. Còn thiếu hóa đơn và kho (bị chặn quyền), kho trừ một lần, và nhắc sau khi khởi động lại.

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
- **Phần còn lại của QA-01, QA-04:** xem bảng dưới.

## QA-01, QA-04 trên máy thật với `FIREBASE`

@tkien-ngdinh chạy ngày 31/12/2026 tại commit `b6ed9dc`, trên Xiaomi 23117RA68G (Android 16) và máy ảo Pixel 8 (Android 17). Ảnh và log: [bình luận trên PR 147](https://github.com/tkien-ngdinh/Glueck/pull/147#issuecomment-8257136926).

| Bước | Kết quả |
| --- | --- |
| QA-01 · 1. Đơn thuốc ở S03, tra DAV, lưu, xem ảnh | Đạt. Ảnh mẫu chọn từ thư viện, chưa bấm chụp bằng camera |
| QA-01 · 2. Hóa đơn ở S03, nhập kho, xem ảnh ở S05 | **Chưa đạt**, bị chặn quyền `HOUSEHOLD_INVENTORY × WRITE`. Vì vậy bản chép hóa đơn cũng chưa kiểm |
| QA-01 · 3. S17 xem ảnh đơn tái khám | Đạt |
| QA-01 · 4. S21 mở chứng nhận tiêm | Đạt |
| QA-01 · 5. Tắt hẳn app, mở lại, xem S01 | Đạt |
| QA-01 · 6. Thu hồi quyền khi đang mở ảnh | Đạt tại `b6ed9dc`. Cách đóng ảnh đã đổi ở `c552e7b`, mới kiểm bằng unit test |
| QA-04 · 1–2. Nhắc trong Doze | Đạt một phần. Chỉ ép được `light idle`; thông báo trễ 64 giây, đến sau khi thoát Doze |
| QA-04 · 3. Khởi động lại máy rồi chờ nhắc | Chưa chạy |
| QA-04 · 4. Hai máy cùng xác nhận | S01 có đúng một mục. **Chưa kiểm** kho chỉ trừ một lần, vì chưa có lô để gắn |

## Vì sao kho bị chặn quyền

`FirestoreAccessChecker` cần một grant `HOUSEHOLD__{id}__{uid}` cho mọi người, kể cả chủ kho. S02 tạo `households/{id}` nhưng không tạo grant cho chủ kho, và chỉ cấp `READ` cho người khác. Do đó trên Cloud chưa ai có `HOUSEHOLD_INVENTORY × WRITE` qua app, trong khi `docs/contracts/C02_access_checker.md` ghi `OWNER` có `READ`, `WRITE`. `firestore.rules` đã cho chủ kho ghi. Phần này thuộc G4.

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
