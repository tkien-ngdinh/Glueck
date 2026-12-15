# Nghiệm thu Issue #74 sau tích hợp main — 15/12/2026

> Biên bản lịch sử của head `207d024`. CI trên head đó sau đó đã SUCCESS; approval vẫn tách riêng. Kết quả cho diff xử lý review #93 được ghi tại [issue74_review93.md](issue74_review93.md), không dùng lại số liệu bên dưới cho code mới.

**AC1–AC3 PASS trên fixture mới; chưa kết luận toàn bộ đạt hoặc đủ điều kiện merge.** Cold DAV còn FAIL 50 ms; bytes chứng từ cũ shared Storage chưa khôi phục và vẫn BLOCKED. CI/approval còn chờ tại thời điểm commit bằng chứng; xem live Checks trên đúng head PR.

## Commit, môi trường và artifact

| Mục | Giá trị |
| --- | --- |
| Nhánh | `feat/74-g2-ocr-dav-intake-vaccination` |
| Feature commit | `b3f9cc3` — chỉ 64 file #74 đã rà |
| Main tích hợp | `cd9f6745a7e13b5d8185201966ee8b37e21147ce` (#72); merge thường, không rewrite lịch sử |
| Commit source đã thử | `57092539cc87bde0b804f8d9fa1e29d01aff6320` — giữ cả C19 offlinePacks startup cleanup và G2 pending/camera/reminder cleanup, biometric và ML Kit |
| Head cuối | Commit chỉ cập nhật QA/ảnh kế tiếp; exact SHA được ghi trong PR description. Toàn bộ 319 source gitBlob được đối chiếu để áp kết quả cho head đó. Không cần nhét SHA tự tham chiếu vào chính commit chứa báo cáo. |
| Manifest source | [source-manifest.json](../assets/issue74/source-manifest.json), SHA-256 `d43338c1000a9f0cda1267e0d61ad9ce1641447600f94e9f1493e911b718ec5a`. `sha256` là bytes local đã thử, `gitBlob` ràng buộc nội dung Git qua khác biệt CRLF/LF. Không gồm config riêng, catalog hoặc QA. |
| Thời gian Android | 2026-12-15 15:15:29 +07:00 → 2026-12-15 15:19:34 +07:00; giờ GMT+7. Wrapper/Rules và invocation nằm trong log lượt mới `app/build/issue74-push-20261215-1500/`. |
| Mode/package | **EMULATOR**, `com.glueck.app`, test `com.glueck.app.test`; FakeAuth chỉ ở hai local ownership cases, không nhận là nguồn transaction thật |
| Toolchain | Temurin **21.0.13.1**, wrapper Gradle9.6.0, AGP9.4.1, KSP2.2.10-2.0.2; không nâng toolchain |
| Thiết bị | AVD riêng **Glueck74Audit20261215**, Android **API37**, image `android-37.2/google_apis_playstore_ps16k/x86_64`; serial **127.0.0.1:5581**, console5580; ADB riêng5038 |
| Cô lập | Userdata AVD trên D từ lượt test trước, không wipe. Auth/Firestore/Storage riêng **9296/8186/9396**, project `glueck-app-60a0d` local; Rules riêng **8187/9397**, project `demo-glueck-i74-20261215-push`. Mỗi bộ có working directory và TEMP/TMP riêng trên D, Java512MiB/2CPU. Không reset dữ liệu bộ dùng chung. |
| Fixture | Account/profile/household UUID mới từng ca, namespace `g2-i74-push-20261215-1500-*`, ảnh Latin và nhãn Synthetic. Cặp prepare/recover khai báo cùng fixture, force-stop giữa hai invocation và kiểm PID khác nhau. Không dùng dữ liệu sức khỏe thật hoặc ngầm dựa fixture ca trước. |
| DAV | Public snapshot 55,030 dòng, 35,139,584 bytes, FTS5; provision bằng script repo/Python venv có sẵn, SQLite và checksum sidecar ngoài Git/APK |
| App APK | 78,200,118 bytes; SHA-256 `75a5cfe1e311c0a69ec717ca85055551066b831dde41036d3710abf5b02d9010` |
| Test APK | 1,273,642 bytes; SHA-256 `aab29f6ce6a50937d1506de162a1c440fad64569bc650f68f008ec4cf1b4483f` |

Hash hai APK đã cài được đọc lại và đối chiếu với APK build. Payload health/credential không được in vào bằng chứng được chọn. Giữ raw logs, AVD, Emulator, APK và dataset ngoài Git; chỉ năm PNG tổng hợp và JSON test/source được đưa vào repo.

## Kết quả mới trên cây tích hợp

| Kiểm tra | Kết quả | Log |
| --- | --- | --- |
| JVM/JDK21 | **PASS 351/351**, fail0/error0/skip0, gồm 19 test G1 bổ sung từ #72 | XML `app/build/test-results/testDebugUnitTest/`; `gradle-online.txt` |
| lintDebug | **PASS**, 0 errors, 78 warnings, 1 hint | SARIF/HTML `app/build/reports/lint-results-debug.*` |
| assembleDebug / assembleDebugAndroidTest | **PASS**, wrapper thực thi 95/95 task, không lấy APK cũ | `gradle-online.txt` |
| Rules/SDK transaction | **PASS 37/37**, 7 suites, fail0/skip0 | `rules.txt` |
| Android DAV | **PASS 4/4**, timing xét riêng | `device-resumed/dav.txt` |
| Permission degraded / receiver denied / receiver granted | **PASS 1+1+1**, fail0/skip0 | `device-resumed/{permissions,receiver-denied,receiver-granted}.txt` |
| G2 workflows + ownership | **PASS 10/10**, 8 production graph EMULATOR + 2 local FakeAuth | `device-resumed/main.txt` |
| Alarm/PendingIntent hồi quy #56 | **PASS 3/3** | `device-resumed/alarm-regression.txt` |
| Force-stop prepare/recover | **PASS 1+1**, khác PID, giữ cùng fixture đã khai báo | `device-resumed/recovery-{prepare,after-stop}.txt` |

Android tổng **22/22**, fail0/skip0. [Inventory 410 case records](../assets/issue74/test-results.json) có tên test, fixture, mode, thiết bị, command và số chạy/fail/skip thực tế; không dùng count 332 hoặc APK từ lượt trước tích hợp main. Các log tương đối trong bảng nằm dưới `app/build/issue74-push-20261215-1500/`.

## AC → kịch bản → kết quả

| AC/vùng | Đầu ra đã kiểm | Kết quả/bằng chứng |
| --- | --- | --- |
| AC1 / C03 | ML Kit Latin bundled thật → DAV FTS5 top5 thật → sửa/chọn/xác nhận từng dòng trên Compose → giữ ID/source/null và lưu C01; retry/mở lại không nhân bản | **PASS fixture mới**, image OCR và encrypted journal replay cases; [OCR review](../assets/issue74/AC1-ocr-review.png) |
| C03 ảnh/bill/lỗi | Ảnh xoay và URI release; receipt chỉ PurchaseDraft, không active medicine/occurrence/reminder. JVM kiểm parser, no-match/nhập tay, empty/failure/denied OCR, DAV lỗi và latest-query-wins | **PASS** AVD + JVM theo mode trong inventory. Camera/Picker system UI thủ công **NOT RUN**, activity-result fixture cấp ảnh nhưng OCR thực chạy trên thiết bị |
| AC2 / C04/C05 | Persist lịch → AlarmManager/notification thật khi Home → tap đúng S04 → xác nhận UI; cùng occurrence chỉ một intake/movement, tồn7.5→6.25, replay không trừ thêm | **PASS fixture mới**; [notification](../assets/issue74/AC2-notification.png), [intake/stock](../assets/issue74/AC2-intake.png) |
| C04 edit/cancel/snooze/retry | Giữ ID/version/scheduledAt/dueAt/zone; persist trước, register/cancel/reconcile sau transaction. Process restart replay journal không ghi lại intake/movement, tồn3→2 | **PASS** AVD edits, crash prepare/recover; JVM pending codec/retry. Không chạy AlarmManager trong Firestore transaction |
| C05 transaction/quyền | Hai authenticated actor/request cùng occurrence chỉ ghi một lần; hai occurrence tranh lượng cuối không âm. Không xuất lot hết hạn/sai đơn vị/mapping; thiếu quyền kho vẫn giữ intake pending, không rò profile qua quyền kho | **PASS** Rules SDK transaction thực và AVD concurrency, không chỉ Fake/mutex. PROFILE MEDICATION/VACCINATION tách HOUSEHOLD_INVENTORY |
| AC3 / C21 chứng từ | C01 upload/link retry cùng ID, tạo revision mới nhưng mở đúng original saved revision và đúng bytes/dialog; thiếu/denied không đổi sang latest; còn đọc được qua process restart | **PASS chỉ fixture mới**; [certificate](../assets/issue74/AC3-certificate.png). Chứng từ cũ shared Storage **BLOCKED** |
| AC3 / C21 nhắc/routing | Plan lưu bền, tách appointment/performed, version/history cho sửa/hoãn/hoàn thành/hủy; Home → notification thật → đúng profile/plan S21, từ chối target cũ | **PASS** AVD + Rules lifecycle + JVM namespaces; [plan](../assets/issue74/AC3-plan.png). Không tự tính phác đồ |
| Ownership/#56 recovery | Giữ S04 cũ; namespace G2 lạ fail-closed; BOOT dispatcher phục hồi đúng ID/version, revokeSharing xóa durable target/PendingIntent; account/logout generation guard. PendingIntent duplicate/update/cancel và receiver quyền có phép chạy mới | **PASS** AVD/Rules/JVM theo inventory; BOOT dispatcher trên thiết bị không được gọi là controlled full reboot |
| AC4 / CI + approval | Chờ workflow trên đúng PR head và Uyên review trước merge | **PENDING tại commit bằng chứng**, xem live PR Checks; không tự merge/đóng Issue hoặc nhận đã approve |

## Hiệu năng và NOT RUN

Query `cefixime 200mg`, ba fresh DAO gồm verification: **82.841400, 68.769900, 61.795300 ms**; năm warm: **6.219700, 8.719500, 2.175300, 1.948600, 2.253900 ms**. **FAIL cold ≤50ms**. Chức năng DAV PASS không biến toàn hiệu năng thành PASS; chỉ 3 cold/5 warm, giữ OS cache, không suy p95 toàn catalog. Log `device-resumed/dav-sample.txt`.

**NOT RUN (run0)**: Firebase production/cloud, Android API khác/máy thật, camera/Picker system UI thủ công, walkthrough VI/EN/Easy toàn bộ, dataset OCR30 ảnh, multipage PDF, controlled full reboot/Doze/toàn benchmark #56. Chỉ chạy vùng ownership/BOOT/cancel/recovery bị ảnh hưởng. Không biến chúng thành PASS hoặc yêu cầu mới ngoài Issue.

## Sự cố shared Storage và backup — chưa khôi phục

Ở lượt nghiệm thu trước, bộ test chỉ tách cổng mà chưa tách TEMP/TMP. Firebase CLI15.39.0 dùng chung `%TEMP%/firebase/storage/blobs`; `StorageEmulator.stop()` gọi `Persistence.deleteAll()`. Dừng/crash bộ test đã xóa bytes tạm cũng được bộ dùng chung sử dụng. Đây là sai sót cô lập môi trường nghiệm thu, không phải bằng chứng lỗi G2.

Kiểm tra chỉ đọc **10:11:34 GMT+7**: còn **81 metadata**, ba object lấy mẫu HEAD đều **500**, thư mục blobs không còn. Không có checksum/đọc bytes trước sự cố nên chưa xác định được toàn bộ phạm vi mất bytes. Chỉ tạo lại thư mục **rỗng** để dịch vụ ghi tiếp; không khôi phục bytes cũ, reset metadata hoặc tạo chứng từ thay thế. Không in tên object, credential hay nội dung sức khỏe.

Đã tìm repo, thư mục cha `D:/2026-2027/PT MOBILE/Glueck` và backup liên quan `issue31-backup-20261203-153451-905`, config/script/log/command line Emulator cho `firebase-export-metadata.json`, `storage_export`, `--import`, `--export-on-exit`, `emulators:export`. **Không tìm thấy export/đường dẫn bytes trong phạm vi đó**, không nhận đã quét toàn ổ đĩa. Metadata không thể tái tạo bytes. Khôi phục và xác minh chứng từ cũ qua DocumentRepository vẫn **BLOCKED, run0**. Log tìm kiếm/impact giữ ở `app/build/issue74-full-20261215-025256/`; không import/ghi đè shared Storage. Lượt mới dùng TEMP riêng; C21 PASS ở đây không chứng minh khôi phục dữ liệu cũ.

## Lệnh tái lập và giới hạn source

```powershell
.\gradlew.bat -I app/build/issue74-push-20261215-1500/emulator.init.gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --console=plain --max-workers=2 --no-parallel --continue
```

Init script local bật EMULATOR, tắt FIREBASE_CLOUD, host127.0.0.1 qua adb reverse 8080→8186,9099→9296,9199→9396; không sửa config riêng. Node Rules dùng bốn file thực của repo, project/host qua env; npm test trong package là placeholder. Lệnh chính xác của tám Android invocation và từng nhóm test có trong JSON, driver local `run-device.ps1`; fixture/cleanup chỉ namespace riêng. Lượt offline đầu **FAIL hạ tầng dependency cache** do biometric1.1.0 từ main chưa có cache; online retry PASS, không nâng toolchain. AVD test riêng được dừng tạm lúc build để tránh thiếu RAM, không wipe hoặc tắt AVD người dùng.

Schema, fallback và transaction boundaries ở [contract G2](../contracts/G2_medication_api.md). Không thay GlueckDatabase/Room migration, receiver/delivery journal hoặc API Kotlin core. C01 dùng VACCINATION/VACCINATION_CERTIFICATE scope hồ sơ, không household. Logout không rollback write đã gửi. Reviewer chính **@nguyenthanhhauyen**; **@doquynh1** review Rules/schema/C02/G4 DI export; **@tkien-ngdinh / @bicdiep** review routing/ownership; chủ contracts review null/source/revision.

[Rà cuối và danh sách file](issue74_review.md) giữ lịch sử quyết định. Hai config local còn nguyên ngoài index; dataset/catalog/checksum, APK/build/log/AVD/credential không vào Git.
