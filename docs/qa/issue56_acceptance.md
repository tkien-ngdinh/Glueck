# Nghiệm thu Issue #56 — AlarmManager và DAV thật

> Snapshot trước review tại commit046d52f. Source đã thay đổi sau review; kết quả chạy lại và trạng thái xử lý góp ý ở [báo cáo sửa review](issue56_review.md). Số liệu dưới đây giữ nguyên để đối chiếu lịch sử.

Bản này đủ bằng chứng để gửi review kỹ thuật. Chưa kết luận PASS toàn bộ hiệu năng hoặc hoàn tất issue. Reviewer duy nhất: **@nguyenthanhhauyen**.

## Bản được kiểm tra và phạm vi

Mốc nền là `027ed363a80f7bc476375d4e5f23eb41b7255308` (origin/main, đã chứa UI #50/#66). **Mốc nền này chưa chứa triển khai #56.** Implementation, unit/instrumentation tests và tài liệu #56 được nộp trong PR của nhánh `feat/56-g2-real-alarm-dav`. Git commit của PR và manifest source bên dưới cùng định danh bản được nghiệm thu.

- T02a thật: AndroidLocalReminderScheduler, LocalReminderStore bền vững, desired snapshot/version/tombstone và journal cancellation. Giữ nguyên chữ ký contract, watermark, delta và reconcile.
- Android thật: explicit immutable PendingIntent có URI namespace/occurrence, RTC_WAKEUP exact hoặc fallback INEXACT, boot/time/exact-grant receivers và onResume reconcile. Receiver đọc local state, không tạo lại demo khi boot và không gọi mạng.
- S04 nối scheduler thật, capability/permission UI, notification generic mở occurrence qua kiểm quyền. Notification không xác nhận uống hoặc trừ kho.
- S03 dùng DavCatalogRepository/searchTopFive trên IO, SHA-256 preparation, debounce 200 ms, cancellation/latest-query-wins, Loading/Empty/Error/Retry và mapping nguyên gốc.
- **Còn Fake:** auth/session và dữ liệu nghiệp vụ G2 (lịch demo khởi tạo khi vào S04 có quyền, intake, inventory, draft import và OCR mô phỏng). Local alarm/snapshot và catalog lookup là thật. Không tích hợp OCR thật, Firestore transaction hoặc bật Firebase toàn app.
- Toolchain giữ nguyên main: JDK21, Gradle9.6.0, AGP9.4.1, Kotlin2.2.10, KSP2.2.10-2.0.2. Không sửa Room T03 hoặc API gói khác.

## Thiết bị và liên kết bằng chứng

Nghiệm thu bước 8 chạy **ngày 12/12/2026, Asia/Saigon (+07), khoảng 08:44–09:15**, trên AVD riêng **Glueck56Acceptance, serial emulator-5580, API 37**, Google sdk_gphone16k_x86_64, x86_64, RAM cấu hình3072 MiB. Fingerprint `google/sdk_gphone16k_x86_64/emu64xa16k:17/CP41.260831.015/16516427:user/dev-keys`, Bundled SQLite3.46.0, FTS5 enabled.

**Phân biệt emulator-5554:** các log thao tác/benchmark trước bước 8 trên AVD Medium_Phone/emulator-5554 là lượt riêng, không phải bằng chứng của bảng này. Trong bước 8, AVD người dùng emulator-5554 được giữ nguyên. Các số dưới đây chỉ lấy từ emulator-5580, không lấy số cũ #31.

Bằng chứng chọn lọc được lưu cùng repository tại [docs/assets/issue56](../assets/issue56/). PR có thể link trực tiếp các file này, không phụ thuộc đường dẫn ổ C của tác giả. Chỉ có dữ liệu demo. DB/checksum sidecar, APK, ZIP tổng, toàn bộ build/reports và config local **không được commit**. File evidence-sha256.json chỉ là manifest hash bằng chứng, không phải sidecar catalog.

- [Ảnh notification thường](../assets/issue56/A3-notification-final.png), [notification sau reboot](../assets/issue56/A7-notification-final.png), [video Home/process death](../assets/issue56/A3-normal-process-death.mp4).
- [S03 query cuối](../assets/issue56/S03-rapid-query.png), [S04 VI/Dark/EasyMode](../assets/issue56/S04-vi-darktrue-easytrue.png), [bill đã lưu](../assets/issue56/S03-bill-no-schedule.png), [kho trừ một lần](../assets/issue56/S05-single-deduction.png).
- [Log DAV native](../assets/issue56/DAV-api37.txt), [log UI](../assets/issue56/S03-api37.txt), [log alarm tổng hợp](../assets/issue56/alarm-proof.txt), [runner/counts đã chọn](../assets/issue56/accepted-tests.json).
- [Manifest source đã nghiệm thu](../assets/issue56/source-manifest.json), [đối chiếu source/APK trước nộp](../assets/issue56/source-apk-verification.json), [hash bằng chứng chọn lọc](../assets/issue56/evidence-sha256.json).

App APK SHA-256 giữ nguyên suốt nghiệm thu:
`0ef76a9d3cc4ced531da333d1b124fa0cc146f3e0763d0a7d87543eaada6722a`.

Test APK giai đoạn alarm đầu: `e5d15d2e09ef9d7a3c6c98080ec72edb9ef1eeaf618f6be19b9e12ac1e1a08df`.
Test APK guarded chạy DAV/matrix/receiver: `904bf435ba93cf53514271ccaf95b53475a1f3f96c50a58cd548be27df68ec0a`.
Test APK cuối có A1 timed: `56c8d63461785d5feb9e7de443f8b6c8cf6e15f26f861f7304cb0f36f5056f67`.

Sau nghiệm thu chỉ chỉnh tài liệu và chọn bằng chứng. Source app/test không đổi, được đối chiếu lại bằng manifest và APK SHA-256. Trong source manifest, sha256 là byte file working copy lúc nghiệm thu, gitContentSha256 là nội dung Git sau chuẩn hóa CRLF/LF. Không chạy lại toàn bộ chỉ để lặp kết quả.

## Alarm A1–A8

| Mã | Kết quả | Expected/actual |
| --- | --- | --- |
| A1 | PASS | Duplicate/update cùng occurrence có một PI. Aa/BB hash collision vẫn độc lập. Ca timed đi qua giờ cũ có0 notification, giờ mới đúng1, cancel hai lần có0. |
| A2 | PASS | New/same-version reconcile không nhân đôi, cancel giữ watermark. Version cũ Conflict và file state không đổi byte. Lịch độc lập được giữ. |
| A3 | PASS | Occurrence S04 thật được update tới thời điểm gần qua T02a, Home/kill process, receiver OS và notification thật xuất hiện. |
| A4 | PASS | Thu hồi exact bằng UID appops, mở lại app kiểm capability, UI báo INEXACT và OS có window. Cấp lại exact: grant event reconcile một alarm cùng due time, window0. Không giả định revoke có broadcast. |
| A5 | PASS | POST_NOTIFICATIONS bị từ chối trong khi exact được cấp. UI báo tắt notification, receiverProcessed=true nhưng notifications=0, không gọi đó là delivered. |
| A6 | PASS | Forced deep idle thật, IDLE trước và sau trigger; system notification được lấy khi còn IDLE. Cuối ca unforce/battery reset. |
| A7 | PASS | adb reboot thật, boot ID đổi, boot complete và mở khóa nhưng chưa mở Glueck. Alarm còn hiệu lực tự phục hồi đúng due time, không trùng, canceled companion không sống lại. |
| A8 | PASS | run-as kill -9 khác force-stop. Stale version không phát. Logout/đổi tài khoản xóa lịch phiên cũ, mở lại không phục hồi. |

| Ca | Due epoch ms | Notification epoch ms | Giờ dự kiến +07 | Giờ nhận +07 | Trễ |
| --- | ---: | ---: | --- | --- | ---: |
| Thường/process death | 1797040450051 | 1797040450826 | 08:54:10.051 | 08:54:10.826 | 775 ms |
| Doze | 1797040053068 | 1797040054280 | 08:47:33.068 | 08:47:34.280 | 1212 ms |
| Reboot | 1797040279861 | 1797040280772 | 08:51:19.861 | 08:51:20.772 | 911 ms |

Mỗi ca trên có một observation. A1 timed bổ sung: oldDue1797041694098, newDue1797041705098, nhận1797041705139, trễ41 ms. Không suy ra p95 alarm từ các mẫu đơn này.

S04 hiện không có form chỉnh giờ gần. Các stage prepare đọc occurrence đã enrollment từ UI S04, rồi gọi scheduler.update trên occurrence đó để đủ gần quan sát. Reboot không chạy prepare lần nữa, không dùng seed hoặc now để chứng minh phục hồi. Không force-stop/clear-data trước reboot.

Trong harness đã có lần JUnit không nhận method không trả void, observer reboot chạy trước due, và am kill không kết thúc PID. Đã sửa/chạy lại đúng, chỉ runner cuối thành công được tính. Ảnh A6 chụp Home và A5 chụp trong chuyển màn không được chọn. IDLE/system dump chứng minh Doze, XML/assert chứng minh permission. Local full log giữ các lần thử để audit.

## DAV và phạm vi ngưỡng50 ms

Catalog thật có55.030 dòng medicines và55.030 dòng FTS5,35.139.584 bytes. SHA-256 host/transfer/final giống nhau:
`2f68deece7b910b95f970b9a19276e5bf56c0cf0b146bb1c5a1667f52226890c`.

Các series p95 dưới đây được đo mới trên emulator-5580:
- Preparation, first prepared và first unprepared: mỗi query10 fresh DAO samples.
- Warm DAO/repository:20 warm-up,60 timed calls mỗi query/series.
- UI:3 warm-up,12 timed samples mỗi query, gồm debounce200 ms và Compose synchronization/polling.
- P95 nearest rank;10/12 samples có p95 bằng max. Fresh DAO không đồng nghĩa cold storage, OS page cache có thể đã ấm.

Đơn vị ms, mọi ô là p95:

| Query | Prep/checksum | First prepared | First unprepared gồm verify | Warm DAO | Warm repository | UI gồm debounce |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| cephalothin | 66.577 | 4.378 | 67.184 | 2.427 | 3.524 | 681.668 |
| amoxicillin | 51.363 | 4.829 | 60.862 | 4.394 | 4.951 | 499.281 |
| 200mg | 54.435 | 7.876 | 62.241 | 8.557 | 9.799 | 422.891 |
| viên nén | 52.936 | 33.134 | 85.474 | 36.015 | 35.161 | 505.599 |
| traphaco | 53.068 | 3.719 | 54.989 | 3.034 | 4.587 | 413.434 |
| thuoc a | 50.475 | 4.372 | 52.351 | 4.502 | 5.015 | 449.850 |
| zzzxxyyqq | 50.850 | 2.611 | 58.881 | 2.346 | 2.750 | 370.347 |
| rỗng | 57.154 | 0.765 | 0.834 | 0.677 | 1.608 | 232.486 |

**Warm DAO p95 cao nhất36,015 ms; cold gồm checksum85,474 ms; UI gồm debounce681,668 ms.** Maximum warm sample DAO36.612 ms, repository41.452 ms. Screen entry tới field enabled2394.348 ms là một observation gồm navigation/preparation/test synchronization.

| Kiểm tra | Kết quả | Giới hạn |
| --- | --- | --- |
| First prepared/warm query p95<50 ms | PASS | Preparation/verify tách khỏi lookup, đúng luồng S03 enable field sau khi prepare thành công. |
| Cold lookup gồm checksum<50 ms | FAIL | P95 cao nhất85,474 ms, không bỏ checksum để giảm số. |
| UI end-to-end<50 ms | FAIL | Debounce200 ms đã vượt50 ms, p95 cao nhất681,668 ms. |
| Missing DB/checksum sai/Retry | PASS | Lỗi nguồn rõ ràng, không fallback3 dòng mẫu. IO không chặn main-thread caller. |
| Mapping/null/latest query/top5 | PASS | Giữ source ID/null/chuỗi rỗng, chọn đúng trường; rapid query kết quả cuối thắng. Full source comparison55.030 dòng chạy lại. |
| Storage-cold/page cache | NOT RUN | Không có bằng chứng page cache lạnh. |

**Chờ reviewer xác nhận cách áp dụng AC50 ms:** chỉ lookup sau preparation hay gồm cold/checksum/toàn UI. Không ghi PASS toàn bộ hiệu năng. Empty search short-circuit trước DB nhưng source gate UI vẫn verify trước khi enable.

## Lệnh, test và hồi quy

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
.\gradlew.bat :app:testDebugUnitTest --rerun --console=plain
.\gradlew.bat :app:assembleDebugAndroidTest :app:lintDebug --console=plain
python -B scripts/provision_dav_catalog.py --serial emulator-5580 --adb "$adb" "$catalog"
```

Build thành công. JVM đã thực thi lại:232 tests,25 suites,0failures/errors/skips. Lint0errors,39warnings; không đổi toolchain theo gợi ý nâng version. [Build](../assets/issue56/build.txt), [JVM rerun](../assets/issue56/unit-rerun.txt), [tóm tắt XML/lint](../assets/issue56/local-checks.json).

Runner: `com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner`. Prefix lệnh `adb -s emulator-5580 shell am instrument -w -r`, sau đó class/args:

| Class | Args | Thực chạy/skip |
| --- | --- | --- |
| com.glueck.app.features.g2_medication.data.DavCatalogInstrumentedTest | -e davSnapshot true | 3/0 |
| com.glueck.app.features.g2_medication.ui.DavS03InstrumentedTest | -e davSnapshot true | 1/0 |
| com.glueck.app.features.g2_medication.ui.DavS03RetryInstrumentedTest | -e davRetry true, process riêng | 1/0 |
| com.glueck.app.core.navigation.AppNavigationTest và com.glueck.app.core.notification.ReminderPendingIntentTest | -e class hai class ngăn bằng dấu phẩy | 4/0 |
| com.glueck.app.core.notification.ReminderReceiverTest | -e reminderPermission denied/granted, revoke/grant thật tương ứng | 2/0 |
| com.glueck.app.features.g2_medication.ui.G2AcceptanceScreensTest | -e screenAcceptance true -e language vi/en -e dark true/false -e easy true/false | 8/0 |
| com.glueck.app.core.notification.AlarmAcceptanceTest | -e alarmAcceptance true -e class Class#method,12 stage đã chọn | 12/0 |

Tổng31 lượt test Android thành công đã chọn,0skip, gồm stage chuẩn bị/quan sát có phụ thuộc và các lượt tham số; không phải31 test độc lập. Không tính skip là đạt. Các stage cũ chạy trước opt-in guard; bản cuối thêm guard và A1 timed, không đổi production.

Python full-snapshot comparison mới:1 test/0skip, giữ mọi cột55.030 dòng/null/empty, FTS5/integrity/hash. Không dùng Python timing làm số Android.

S03/S04/S05/S17/S21 mở đủ VI/EN × Light/Dark × EasyMode off/on:8 runs,40 captures, title/locale asserts. Theme được cấu hình bằng GlueckTheme trong instrumentation, không phải40 thao tác Settings. Kiểm trực quan5 ảnh đại diện. Bill lưu nháp không đổi hash scheduler store. Bấm Confirm intake hai lần chỉ ghi/trừ một lần, LOT0013→2, LOT002 vẫn5.

## CI và việc còn chờ

**Tại thời điểm chốt nghiệm thu local và viết tài liệu: CI NOT RUN.** Kết quả local không thay thế GitHub Actions. Sau khi tạo PR, trạng thái từng check phải đọc trực tiếp ở tab Checks đúng head SHA. PR body/chat sẽ cập nhật kết quả thật, không sửa lịch sử local thành CI PASS.

Cần reviewer xác nhận ngưỡng50 ms, cách giữ enrollment qua boot khi auth nghiệp vụ còn Fake và các điểm nối application/manifest/core notification. Delivery đánh dấu đã xử lý trước khi gọi notify để chặn lặp; notification bị tắt không đồng nghĩa đã uống hoặc đã nhìn thấy thông báo.

NOT RUN: máy vật lý, API34–36, storage-cold, stress quota nhiều allow-while-idle, OEM battery policy, power-cut đúng cửa sổ persistence/registration và kiểm từng pixel mọi ảnh. AVD nghiệm thu đã thoát forced idle/reset battery và tắt. Không còn thao tác tay bắt buộc cho local API37. Approval/merge là việc reviewer quyết định; không tự đóng issue.
