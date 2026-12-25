# Nghiệm thu #126

Ngày 25/12/2026, nhánh `feat/126-t02a-actions-c04-correction-c03-benchmark`. AVD API 37, Auth và Firestore emulator với Rules trong repo.

| Phần | Kiểm tra | Kết quả |
| --- | --- | --- |
| Nút thông báo T02a | `ReminderPendingIntentTest`, `ReminderReceiverTest#intakeButtonsOfTwoDosesAtOneTimeOpenTheirOwnDose`: hai lượt cùng giờ có 6 `PendingIntent` khác nhau, lịch tiêm không có nút | Đạt |
| Mở đúng lượt | `C04CorrectionInstrumentedTest` pha `record`: nút **Đã uống** của lượt 2 mở lượt 2, cả hai lượt vẫn `SCHEDULED`, thông báo lượt 1 còn nguyên ([ảnh S04](../assets/issue126/s04-opened-from-taken-button.png)) | Đạt |
| `CorrectionEvent` | Cùng pha: hai lệnh sửa đồng thời và một lần gửi lại chỉ cộng kho một lần; xác nhận rồi sửa lại lần hai có bút toán riêng | Đạt |
| Tắt hẳn và mở lại app | Pha `reopen` trong tiến trình mới: tồn 8,75, 2 lần sửa, 5 bút toán, gửi lại lệnh không đổi gì | Đạt |
| Ghi đồng thời trên một lô | Pha `race`: 4 vòng, mỗi vòng sửa 3 lượt cùng lúc. Rules từ chối lệnh ghi trên số dư cũ, app báo thử lại 4 lần. Mọi lượt đều `POSTED`, tồn về đủ 10 | Đạt |
| Lượt "Chờ kho" không hủy được | `g2.rules.test.mjs`, `C17TransitionTest`, `G2ViewModelTest`, hộp thoại trong `S04IntakeCaptureTest` | Đạt |
| Rules | `g2.rules.test.mjs` 33/33, `firestore.rules.test.mjs` 14/14, `c10.rules.test.mjs` 5/5 | Đạt |
| Số ngày tồn C05 | `C05SupplyEstimateTest` | Đạt |
| Giao diện S04, S05 | `S04IntakeCaptureTest`: 5 frame × Sáng/Tối × Normal/Easy, và sửa một lượt trên route FAKE: lưu lỗi thì giữ lý do, lưu lại thì kho được trả ([ảnh](../reviews/issue-126/README.md)) | Đạt |
| Trạng thái mới, thông báo | `Issue126StatesCaptureTest`, `ReminderShadeCaptureTest`, `S17TransitionCaptureTest`: [ảnh từng trạng thái ở Sáng và Tối](../reviews/issue-126/README.md#ảnh-app-của-mọi-trạng-thái-mới) | Đạt |
| Ngôn ngữ của thông báo | `ReminderReceiverTest#aReminderKeepsTheAppLanguageAfterTheAppIsClosed`: máy tiếng Anh, app tiếng Việt, đóng màn hình app rồi mới có nhắc. Thông báo vẫn là tiếng Việt | Đạt |
| VI/EN × Normal/Easy | `Issue74UiMatrixTest`: 4 màn × 5 trạng thái × 4 tổ hợp, 80/80 | Đạt |
| Route S04, S05 cũ | 7 ca S04 của `G2RouteCaptureTest`, `S05StockDialogCaptureTest#lightNormal` | Đạt |
| OCR và DAV | [Báo cáo 30 mẫu](issue126_ocr_benchmark.md) | Đã đo |

Chưa làm hoặc chưa kiểm:

- Frame của S04 và S05 chưa có trong Figma, [bản nháp](../reviews/issue-126/README.md) chưa được reviewer duyệt.
- Chưa chạy với Firebase cloud và máy thật.
- Kiểm kê xen giữa lần ghi nhầm và lần sửa làm kho cộng dư, và S04 chưa hiện lượt đã xác nhận từ hôm trước để sửa ([giới hạn đã biết](../contracts/G2_medication_api.md)).

Chạy lại phần emulator với APK bật `USE_FIREBASE_EMULATOR`. Pha `race` chạy riêng bằng `-e issue126 race`:

```powershell
adb shell am instrument -w -e issue126 record -e class com.glueck.app.features.g2_medication.data.C04CorrectionInstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
adb shell am force-stop com.glueck.app
adb shell am instrument -w -e issue126 reopen -e class com.glueck.app.features.g2_medication.data.C04CorrectionInstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```
