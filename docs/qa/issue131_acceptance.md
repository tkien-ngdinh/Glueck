# Nghiệm thu issue #131

**Trạng thái:** chưa đủ để nghiệm thu. QA-01 đã đạt trên máy thật với Cloud. QA-04 đã đạt phần hai máy cùng xác nhận và trừ kho một lần. Còn nhắc sau khi khởi động lại (chưa đạt, cần chạy lại) và nhắc trong Doze (đạt một phần).

Ngày chạy: 31/12/2026 và 01/01/2027.

## Đã có

| Phần | Kiểm bằng |
| --- | --- |
| Mở chứng từ qua C01 ở đúng revision, sai liên kết hoặc loại thì từ chối, mất quyền thì đóng ảnh và chặn lần mở sau, quyền khác đổi thì giữ, chuyển trang lỗi mạng thì giữ trang cũ | `EvidenceViewerTest` |
| Ảnh hóa đơn chép sang gia đình, chép lỗi vẫn lưu được hóa đơn, ảnh được ghi nợ và chép lại khi tải S05, lỗi liên tiếp thì giãn dần | `EvidenceViewerTest` |
| Sự kiện C03, C04, C17, C21; sửa ghi nhầm thì gỡ; lỗi mạng, timeout, từ chối quyền thì ghi nợ và gửi lại | `G2TimelineTest` |
| Nút "Xem ảnh" ở S03, S05, S17; hộp thoại ảnh và PDF dùng chung với S21; Sáng, Tối, Easy Mode; vùng chạm 48/56 dp; lỗi mở ảnh | `Issue131PaperCaptureTest` 4/4 trên AVD API 37, 1080×2400, 420 dpi, vi-VN, cỡ chữ 1.0. So với Figma: `docs/reviews/issue-131/README.md` |
| Rules với người chăm sóc có `WRITE` và chủ hồ sơ: ghi, gỡ, ghi lại | Script tạm trên Firestore Emulator, không commit |
| Bản chép hóa đơn ở `FIREBASE`: người có quyền kho `WRITE` tạo, đánh dấu và liên kết được; người chỉ có `READ` xem được; người lạ bị từ chối | Script tạm, không commit: `firestore.rules` trên Firestore Emulator và `functions/src/g4_storage/storageCore.ts` với kho trong bộ nhớ. Render và Supabase thật: xem QA-01 bước 2 |
| `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug` | Đạt |

## Chưa có

- **`Issue131InstrumentedTest`:** reviewer đã chạy đạt trên AVD API 34 với Firebase Emulator, tại commit `4e0f6ee`. Chưa chạy lại sau khi thêm phần ghi nợ ảnh hóa đơn. Ở `EMULATOR`, `storage.rules` chưa có đường dẫn chứng từ của gia đình nên ảnh không chép được và S05 mở bản gốc.
- **Phần còn lại của QA-01, QA-04:** xem bảng dưới.

## QA-01, QA-04 trên máy thật với `FIREBASE`

@tkien-ngdinh chạy trên Xiaomi 23117RA68G (Android 16, HyperOS, chủ hồ sơ) và máy ảo Pixel 8 (Android 17, người chăm sóc), hai đợt:

- Đợt 1, 31/12/2026, commit `b6ed9dc`: [kết quả](https://github.com/tkien-ngdinh/Glueck/pull/147#issuecomment-8257136926).
- Đợt 2, 01/01/2027, commit `96a371e`: [kết quả](https://github.com/tkien-ngdinh/Glueck/pull/147#issuecomment-8276717589), [ảnh](https://github.com/tkien-ngdinh/Glueck/tree/5bcdc63ccd9c90f97b9895206e759534a25ace1a/docs/reviews/issue-131/real-device-96a371e).

| Bước | Kết quả |
| --- | --- |
| QA-01 · 1. Đơn thuốc ở S03, tra DAV, lưu, xem ảnh | Đạt (đợt 1). Ảnh mẫu chọn từ thư viện, chưa bấm chụp bằng camera |
| QA-01 · 2. Hóa đơn ở S03, nhập kho, xem ảnh ở S05 | Đạt (đợt 2). Chủ kho và người chỉ có `READ` đều mở được ảnh; sổ nợ bản chép trống. Grant `WRITE` của chủ kho được tạo tay trên Firestore Console, xem mục dưới |
| QA-01 · 3. S17 xem ảnh đơn tái khám | Đạt (đợt 1) |
| QA-01 · 4. S21 mở chứng nhận tiêm | Đạt (đợt 1) |
| QA-01 · 5. Tắt hẳn app, mở lại, xem S01 | Đạt (đợt 1) |
| QA-01 · 6. Thu hồi quyền khi đang mở ảnh | Đạt (cả hai đợt). Đợt 2: thêm quyền thì ảnh vẫn mở, thu hồi thì ảnh đóng ngay |
| QA-04 · 1–2. Nhắc trong Doze | Đạt một phần (đợt 1). Chỉ ép được `light idle`; thông báo trễ 64 giây, đến sau khi thoát Doze |
| QA-04 · 3. Khởi động lại máy rồi chờ nhắc | **Chưa đạt** (đợt 2), cần chạy lại. Xem mục dưới |
| QA-04 · 4. Hai máy cùng xác nhận | Đạt. S01 có đúng một mục (đợt 1). Tồn kho 20 → 18, lịch sử lô ở cả hai máy chỉ có một lần trừ (đợt 2) |

Sau đợt 2, code G2 có ba sửa nhỏ, mới kiểm bằng test tự động và build, chưa chạy lại trên thiết bị: S04 nhận số lô hiện trên kho, số ít tiếng Anh, và S21 không hiện lỗi chuyển trang hai lần.

## Nhắc sau khi khởi động lại

Đợt 2 đặt nhắc lúc 15:05, khởi động lại lúc khoảng 15:00. Sau đó không có thông báo và không còn alarm của app.

- `BootCompletedReceiver` có chạy, nhưng gần 4 phút sau mới tới lượt, nên có thể đã qua 15:05. Log chưa đủ để biết chắc, vì đồng hồ điện thoại và máy tính lệch khoảng 2 phút.
- Nếu đã qua giờ thì app chạy đúng hợp đồng: T02a **không bù nhắc quá giờ** (`docs/contracts/T02a_local_scheduler.md`, test `lateBootAndDeniedNotificationDoNotBecomeCatchUpOrIntake`).
- HyperOS đang tắt quyền Tự khởi chạy của app. Chưa rõ ảnh hưởng.
- Bước này từng đạt trên máy ảo API 37 ở #56 (`docs/qa/issue56_acceptance.md`, ca A7), chưa đạt trên máy thật.

Chạy lại: bật Tự khởi chạy, đặt nhắc sau ít nhất 15 phút, khởi động lại, mở khóa và không mở app. Khoảng 5 phút sau, kiểm tra alarm đã có lại chưa. Nếu receiver đã chạy trước giờ nhắc mà vẫn không có alarm thì đó là lỗi cần sửa.

## Vì sao phải tạo tay quyền ghi kho

`FirestoreAccessChecker` cần một grant `HOUSEHOLD__{id}__{uid}` cho mọi người, kể cả chủ kho. S02 tạo `households/{id}` nhưng không tạo grant cho chủ kho, và chỉ cấp `READ` cho người khác. Do đó trên Cloud chưa ai có `HOUSEHOLD_INVENTORY × WRITE` qua app, trong khi `docs/contracts/C02_access_checker.md` ghi `OWNER` có `READ`, `WRITE`. `firestore.rules` đã cho chủ kho ghi. Phần này thuộc G4.

## Lỗi cần chủ Rules xử lý

Người chăm sóc chỉ có `MEDICATION × READ/CONFIRM_INTAKE` ghi nhận được lượt uống nhưng không gỡ được mục timeline sau khi sửa. Firestore báo vượt trần 1.000 biểu thức ở `update` của `profiles/{id}/timeline`. S01 vì vậy vẫn hiện lượt đã sửa là đã uống.

Nguyên nhân: `update` kiểm quyền hai lần, cho mục cũ rồi cho mục mới. Khi phạm vi và đợt hỗ trợ không đổi thì hai lần cho cùng kết quả. Cách sửa đề xuất cho chủ Rules, thay dòng kiểm quyền mục mới:

```
&& profileTimelineAccess(profileId, resource.data, 'WRITE')
&& ((request.resource.data.scope == resource.data.scope
      && request.resource.data.engagementId == resource.data.engagementId)
    || profileTimelineAccess(profileId, request.resource.data, 'WRITE'));
```

Đã thử trên Firestore Emulator với bản sao của Rules, chưa sửa trong `firebase/`: người chỉ có `READ` + `CONFIRM_INTAKE` gỡ và ghi lại được; chuyển mục sang phạm vi không có quyền hoặc chỉ có `READ` thì vẫn bị từ chối; `firestore.rules.test.mjs` 20/20 và `g2.rules.test.mjs` 36/36.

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
