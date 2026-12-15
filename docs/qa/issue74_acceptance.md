# Nghiệm thu Issue #74 — 15/12/2026

**Chưa đủ điều kiện kết luận toàn bộ PASS.** Fixture mới đạt kiểm tra chức năng trên AVD; cold DAV vượt 50 ms. Chứng từ cũ của Storage Emulator dùng chung bị ảnh hưởng bởi sự cố trong lượt nghiệm thu và chưa khôi phục được. Không commit, push, mở PR, merge hoặc đóng Issue.

## Sự cố Storage và khả năng khôi phục

Lượt chạy ban đầu tách cổng nhưng chưa tách `TEMP/TMP`. Firebase CLI 15.39.0 dùng thư mục `%TEMP%/firebase/storage/blobs` chung giữa các Storage Emulator; khi dừng, `StorageEmulator.stop()` gọi `Persistence.deleteAll()`. Việc dừng/crash bộ test đã xóa thư mục bytes cũng được bộ dùng chung sử dụng. Đây là sai sót cô lập môi trường của lượt nghiệm thu, không phải bằng chứng lỗi ứng dụng G2.

Kiểm tra chỉ đọc lúc **10:11:34 GMT+7**: bộ dùng chung còn **81 metadata**, ba object lấy mẫu đều trả **HTTP 500** khi HEAD và thư mục blobs không còn. Không có checksum/đọc bytes trước sự cố nên chưa xác định được toàn bộ phạm vi mất bytes. Đã tạo lại thư mục blobs **rỗng** để dịch vụ có thể ghi tiếp; **không khôi phục được chứng từ cũ**, không thay bằng file tổng hợp và không reset metadata. Không in tên object, credential hoặc nội dung sức khỏe.

Theo yêu cầu tìm backup, đã kiểm tra repo, thư mục cha `D:/2026-2027/PT MOBILE/Glueck`, thư mục liên quan `issue31-backup-20261203-153451-905`, config/script/log và command line Emulator: `firebase-export-metadata.json`, `storage_export`, `--import`, `--export-on-exit`, `emulators:export`. **Không tìm thấy export/đường dẫn bytes trong phạm vi này**; không khẳng định đã quét toàn bộ ổ đĩa. Metadata đơn thuần không thể tái tạo bytes. Khôi phục dữ liệu cũ và đọc lại qua DocumentRepository: **BLOCKED**, 0 lần chạy xác minh khôi phục. Không thử import hoặc ghi đè Storage dùng chung khi không có backup.

Log chỉ giữ local trong `app/build/issue74-full-20261215-025256/`: `shared-storage-impact.json`, `shared-storage-check.json`, `recovery-search.json`, `recovery-search-expanded.json`, `emulator-process-export-flags.json`. Các lượt tiếp theo tách cả working directory, cổng và `TEMP/TMP` trên D. PASS của C21 bên dưới chỉ áp dụng **fixture mới**, không chứng minh khôi phục dữ liệu cũ.

## Mã và môi trường đã thử

| Thuộc tính | Giá trị |
| --- | --- |
| Repo | `D:/2026-2027/PT MOBILE/Glueck/Glueck` |
| Nhánh | `feat/74-g2-ocr-dav-intake-vaccination` |
| HEAD nền | `60b68ba1b12b1e4c71f6c455e662866d28d581a4` — nền main có #50/#55/#56 |
| Diff trước chạy | 34 tracked modified, 24 untracked entries theo `git status --short`; index rỗng. Giữ toàn bộ công việc đã có và config riêng. |
| Diff được nghiệm thu | 313 file nguồn/build/contract trong [manifest SHA-256](../assets/issue74/source-manifest.json). Hash manifest: `6eb622c4c1305b2f942b316fc3b8d6a3bbab7d743567a0a92027e9bb3808c2df`. Không gồm config riêng, dataset và tài liệu/bằng chứng QA. |
| Mapping commit cuối | **PENDING** — chỉ cập nhật sau khi được phép commit; hiện là HEAD nền + diff theo manifest, không phải test trên một commit PR. |
| Thời gian | Bắt đầu 15/12/2026 09:54:47 GMT+7; lượt Android cuối 14:26:46–14:31:47; tổng hợp Android 14:32:23; Rules chạy lại trên mã cuối và kết thúc 14:38:36. Có gián đoạn hạ tầng, không phải chạy liên tục. |
| Mode / package | **EMULATOR**, `com.glueck.app`; test `com.glueck.app.test`. FAKE chỉ trong unit/local ownership fixture đã ghi riêng. |
| Build override | Init script local: `USE_FIREBASE_EMULATOR=true`, `USE_FIREBASE_CLOUD=false`, host `127.0.0.1`; SHA-256 script `0abf7e1b675de3ef7f97f547ba6b9ac3ecc134304839f84a5f53739a520f2e23`. Không sửa config riêng. |
| Toolchain | Temurin **21.0.13.1**, wrapper Gradle 9.6.0, AGP 9.4.1, KSP 2.2.10-2.0.2; không nâng toolchain. Node 26.10.0, Firebase CLI 15.39.0. |
| Android | minSdk 24, target 37; AVD nghiệm thu **Glueck74Audit20261215**, API **37**, image `android-37.2/google_apis_playstore_ps16k/x86_64`, SwiftShader. |
| Serial cuối | **127.0.0.1:5581**, console 5580, ADB server riêng `tcp:127.0.0.1:5038`. |
| AVD riêng | Userdata trong thư mục build trên D, không wipe/copy/ghi đè userdata AVD người dùng. Khởi chạy 2 core, yêu cầu 2048 MiB; guest báo MemTotal 4,007,048 kB. Một số app hệ thống không cần thiết chỉ bị disable trên AVD test này để giảm tải. |
| AVD ban đầu | `Medium_Phone`, emulator-5580, API37. Transport mất trong áp lực bộ nhớ; không chủ động wipe/tắt. Thử khởi động lại giữ userdata gặp thiếu dung lượng C, sau đó dùng AVD riêng. |
| App Emulator riêng | Auth **9296**, Firestore **8186**, Storage **9396**, project `glueck-app-60a0d` chỉ trên instance local. `adb reverse` 9099→9296, 8080→8186, 9199→9396; đã gỡ mappings sau chạy. |
| Rules Emulator riêng | Firestore **8187**, Storage **9397**, project `demo-glueck-i74-20261215-final`; nạp đúng Rules/indexes trong repo. Không dùng Fake/mutex để chứng minh cạnh tranh nguồn. |
| DAV | Snapshot public 55,030 dòng, 35,139,584 bytes, FTS5; provision bằng `scripts/provision_dav_catalog.py` qua Python venv có sẵn. Catalog và checksum sidecar nằm ngoài Git/APK. |
| Fixture | Ảnh Latin tổng hợp, nhãn Synthetic, tài khoản/hồ sơ/household UUID mới theo từng ca với namespace `g2-i74-full-20261215-*`. Không dữ liệu sức khỏe thật. |

Hai ca crash dùng cặp prepare/recover **được khai báo** chung fixture, force-stop giữa hai invocation và kiểm PID khác nhau. Các ca khác tự tạo fixture; không dựa dữ liệu còn từ ca trước. Rules reset chỉ project test trên instance riêng. Cleanup thiết bị giới hạn namespace/ID của ca. Log/AVD/APK/dataset phần lớn nằm trong build hoặc ngoài repo, không đưa vào Git.

## Kết quả chạy mới

[Danh mục từng test](../assets/issue74/test-results.json) có 391 case records (332 JVM + 37 Rules + 22 Android), mode, fixture, trạng thái, số chạy/fail/skip và khóa trỏ tới lệnh thực tế. Không lấy số test của các chặng trước. `NOT RUN/BLOCKED` được liệt kê riêng với số chạy 0.

| Kiểm tra | Kết quả | Log local |
| --- | --- | --- |
| `testDebugUnitTest`, JDK21 | **PASS 332/332**, fail 0, skip 0 | XML `app/build/test-results/testDebugUnitTest/`; `gradle-retry.txt` |
| `lintDebug` | **PASS**, 0 errors, 62 warnings, 1 hint | `app/build/reports/lint-results-debug.html`; `gradle-harness-fix.txt` |
| `assembleDebug` | **PASS** | `gradle-retry.txt` |
| `assembleDebugAndroidTest` sau sửa harness | **PASS** | `gradle-harness-fix.txt` |
| Rules actual SDK/transaction | **PASS 37/37**, 7 suites, fail 0, skip 0 | `rules-current-source.txt` (chạy lại 14:38, 36.487 s) |
| Android DAV | **PASS 4/4**, fail 0, skip 0; timing xét riêng bên dưới | `device-resumed/dav.txt` |
| Android thiếu quyền | **PASS 1/1**, fail 0, skip 0 | `device-resumed/permissions.txt` |
| Receiver notification denied/granted | **PASS 1+1**, fail 0, skip 0 | `device-resumed/receiver-{denied,granted}.txt` |
| G2 xuyên luồng + ownership | **PASS 10/10**, fail 0, skip 0; 8 EMULATOR + 2 local FakeAuth ownership | `device-resumed/main.txt` |
| Alarm/PendingIntent hồi quy #56 | **PASS 3/3**, fail 0, skip 0 | `device-resumed/alarm-regression.txt` |
| Process death prepare/recover | **PASS 1+1**, fail 0, skip 0 | `device-resumed/recovery-{prepare,after-stop}.txt` |

Log tương đối trong bảng nằm dưới `app/build/issue74-full-20261215-025256/`, trừ đường dẫn đầy đủ đã ghi. Android tổng cộng **22/22**, không cộng số của những lượt lỗi/diagnostic. Invocation và thời gian GMT+7 từng nhóm có trong JSON.

## AC → kịch bản → bằng chứng

| AC/phạm vi | Kịch bản và đầu ra đã kiểm | Trạng thái / bằng chứng |
| --- | --- | --- |
| AC1 / C03 | Ảnh tổng hợp → ML Kit Latin bundled thực → DAV DAO FTS5 thực top 5 → sửa/chọn/xác nhận trên Compose → giữ ID/source/null → lưu import và C01 revision ổn định; retry và mở lại không nhân bản. | **PASS** EMULATOR/API37; `c03ImageOcrDavExplicitConfirmationPersistsChosenSource`, `confirmedImportRecoversFromEncryptedDiskAndReplaysOneFirestoreDocument`; [ảnh rà soát OCR](../assets/issue74/AC1-ocr-review.png). |
| C03 nhận ảnh / hóa đơn | Ảnh xoay, activity-result URI rồi mất quyền, OCR thật từ ảnh đã giữ; xác nhận receipt chỉ tạo PurchaseDraft, không active medicine/occurrence/reminder. | **PASS** AVD `c03RotatedPhotoPickerImageSurvivesUriReleaseAndOnlyCreatesReceiptDraft`. Thao tác thủ công system Camera/Photo Picker **NOT RUN**; fixture cấp activity result, không giả OCR. |
| C03 lỗi / query | Parser không suy liều; no-match/nhập tay, rỗng/lỗi OCR/URI, DAV lỗi không thành list mẫu, latest-query-wins, không WRITE không xác nhận, retry ID và conflict payload. | **PASS** JVM; xem các case G2ViewModelTest/G2PendingWritesTest trong JSON. Những ca này là unit fixtures, không phải bằng chứng OCR thiết bị độc lập. |
| AC2 / C04/C05 | Lịch lưu bền → scheduler Android thật → Home → notification thật → chạm mở đúng S04 → UI xác nhận; cùng occurrence chỉ 1 intake/movement, tồn **7.5→6.25** và replay không giảm thêm. | **PASS** `c04c05RegistersAndPostsAlarmThenCommitsOneMovementForConcurrentConfirmations`; [notification](../assets/issue74/AC2-notification.png), [intake](../assets/issue74/AC2-intake.png). |
| C04 phiên bản / retry | Sửa, snooze giữ scheduledAt/dueAt theo contract, hủy version cũ; lỗi đăng ký/cancel alarm có retry sau persist; process chết rồi replay journal không ghi lại intake/movement, tồn **3→2**. | **PASS** AVD edit/snooze/cancel + crash prepare/recover; JVM pending commands. Không chạy AlarmManager trong transaction Firestore. |
| C05 cạnh tranh nguồn | Hai authenticated client/actor dùng request khác nhau cùng occurrence → một lần ghi; hai occurrence tranh lượng cuối → không âm. Kiểm đơn vị/lot hết hạn/mapping, household không đọc hồ sơ. | **PASS** Rules SDK transactions + AVD `c04c05SeparateOccurrencesCompeteForLastUnitsOnFirestore`; nguồn Firestore Emulator độc lập với Fake. |
| C04/C05 quyền | WRITE khác CONFIRM_INTAKE; thiếu/thu hồi quyền kho vẫn ghi intake hợp lệ với stock pending, không tạo movement; tách profile và household/colliding IDs/TTL. Thiếu exact/notification permission thể hiện trạng thái giảm khả năng nhắc. | **PASS** Rules + JVM + AVD permissions; mode/case được ghi riêng trong JSON. |
| AC3 / C21 chứng từ | Upload/link lỗi rồi retry cùng documentId; tạo revision mới nhưng bản ghi vẫn mở **saved revision gốc** qua C01, so đúng bytes và dialog; missing/denied không đổi sang latest. Mở lại process vẫn đọc revision đã lưu. | **PASS chỉ fixture mới** EMULATOR; `c21OpensPinnedRevisionAndSchedulesFromSavedAppointment`, crash recover; [chứng từ tổng hợp](../assets/issue74/AC3-certificate.png). Chứng từ cũ bị mất bytes: **BLOCKED**. |
| AC3 / C21 kế hoạch và routing | Plan đã lưu, tách ngày hẹn/ngày thực hiện; nhắc Android thật khi Home, chạm notification mở đúng hồ sơ/plan S21; sửa/hoãn/hoàn thành/hủy tăng version, giữ history, stale target bị từ chối. | **PASS** AVD C21 + Rules lifecycle + JVM namespace/replay; [plan từ notification](../assets/issue74/AC3-plan.png). Không tính phác đồ. |
| Ownership / cleanup / hồi quy #56 | Giữ S04 cũ, G2 namespace lạ fail-closed, C21 ownership có generation/account guard. BOOT dispatcher thực phục hồi đúng reminder đã lưu; revokeSharing loại durable target và PendingIntent. Logout/account switch từ chối dữ liệu cũ, kể cả chứng từ và kho. | **PASS** AVD `bootDispatcherAndSharingRevocationRestoreOnlyOwnedSavedReminders`, G2ReminderOwnerTest, recovery; JVM và Rules. BOOT dispatcher được gọi trên thiết bị, **không phải** controlled full reboot. |
| #56 scheduler invariants | PendingIntent identity, duplicate/update/cancel/version, old due không phát / new due phát một / canceled không phát; receiver kiểm action/version/notification permission. | **PASS** 3 Alarm/PendingIntent + 2 receiver invocations mới. Không dùng bằng chứng #56 cũ thay cho mã ownership mới. |

## DAV và các phần chưa kiểm chứng

Mẫu đo mới lúc **14:26:55 GMT+7**, query `cefixime 200mg`: ba DAO mới có verification **248.655900 / 404.554167 / 172.217258 ms**; năm truy vấn DAO đã chuẩn bị **4.504470 / 10.112546 / 4.930764 / 7.682751 / 4.187759 ms**. **FAIL tiêu chí cold ≤50 ms**. Test chức năng DAV PASS không biến tiêu chí hiệu năng này thành PASS. Chỉ 3 cold/5 warm, giữ OS cache; không suy ra p95 toàn catalog. Log `device-resumed/dav-sample.txt`.

| Phần | Trạng thái | Giới hạn |
| --- | --- | --- |
| Chứng từ cũ shared Storage | **BLOCKED**, run 0 | Không có backup bytes đã tìm thấy; không thể xác minh mở/khôi phục từ metadata. |
| FIREBASE production/cloud | **NOT RUN**, run 0 | Chỉ xác minh Emulator; không tuyên bố production ready. |
| API Android khác / máy thật | **NOT RUN**, run 0 | AVD API37 được nghiệm thu. |
| System Camera/Photo Picker thủ công | **NOT RUN**, run 0 | Đã test activity-result/URI/xoay và OCR thật. |
| Bộ OCR 30 ảnh / PDF nhiều trang | **NOT RUN**, run 0 | Ảnh Latin/PNG tổng hợp; không báo độ chính xác dataset. |
| Controlled reboot / Doze / toàn benchmark #56 | **NOT RUN**, run 0 | Đã chạy vùng ownership/BOOT dispatcher/cancel/recovery và Alarm thực bị ảnh hưởng; không bắt đầu lại toàn benchmark. |
| CI trên HEAD PR | **NOT RUN**, run 0 | Không có PR/workflow run trên head này. |
| VI/EN/Easy Mode toàn luồng bằng tay | **NOT RUN**, run 0 | Build/lint tài nguyên và unit state không thay thế walkthrough toàn bộ biến thể UI. |

## Lệnh và định danh artifact

Các lệnh dưới chạy từ repo root, `RUN_DIR=app/build/issue74-full-20261215-025256`, JDK21. Bốn target wrapper lần đầu gặp lock `classes.jar`; dừng daemon Gradle idle rồi chạy lại cùng target. Sau sửa chữ ký test helper `runBlocking<Unit>`, chạy lại lint và test APK; source production không đổi.

```powershell
.\gradlew.bat -I app/build/issue74-full-20261215-025256/emulator.init.gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --offline --no-daemon --console=plain --max-workers=2 --no-parallel --continue
.\gradlew.bat -I app/build/issue74-full-20261215-025256/emulator.init.gradle :app:lintDebug :app:assembleDebugAndroidTest --offline --no-daemon --console=plain --max-workers=2 --no-parallel

$env:FIREBASE_TEST_PROJECT_ID='demo-glueck-i74-20261215-final'
$env:FIRESTORE_EMULATOR_HOST='127.0.0.1:8187'
$env:FIREBASE_STORAGE_EMULATOR_HOST='127.0.0.1:9397'
node --test --test-concurrency=1 firebase/tests/g2.rules.test.mjs firebase/tests/firestore.rules.test.mjs firebase/tests/c01.rules.test.mjs firebase/tests/storage.rules.test.mjs

$env:ADB_SERVER_SOCKET='tcp:127.0.0.1:5038'
adb -s 127.0.0.1:5581 shell am instrument -w -r -e issue74 true -e issue74Run full-20261215 -e issue74Artifacts true -e class com.glueck.app.features.g2_medication.data.Issue74InstrumentedTest#c21OpensPinnedRevisionAndSchedulesFromSavedAppointment com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```

Đoạn instrumentation trên là một invocation trong nhóm main; **lệnh chính xác đã chạy của cả 8 invocation** nằm ở `commands`/`invocations` trong JSON. Driver local `run-device-resumed.ps1` cài hai APK, provision DAV, cấp/thu hồi rồi trả lại quyền exact/notification/network theo trạng thái trước trên AVD riêng, force-stop giữa nhóm, gỡ reverse sau chạy. Nó kiểm `OK (n tests)`, failure/skip codes và PID prepare/recover. Không chạy `pm clear` trên dữ liệu người dùng. `firebase/package.json` có npm test placeholder nên dùng trực tiếp bốn file test Node thực tế.

| APK | Bytes | SHA-256 |
| --- | ---: | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | 79,601,753 | `c9934542a761c8b44ddae440e5f9dae7571e334ef50fc99d836eebbe55ac4325` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | 1,360,316 | `24e6067e7e22aeb373783616b910ddf5b0a8fefa2792a143ac73a3860de1000d` |

Hash APK đã cài trên thiết bị được đọc lại và khớp cả hai file (`installed-apk-hashes.json`). Manifest nguồn và JSON tổng hợp không chứa nội dung config riêng/catalog. Chỉ năm PNG tổng hợp được chọn; log thô, userdata AVD, APK, dataset và sidecar không đưa vào Git.

## Các lượt lỗi và thay đổi trong chặng nghiệm thu

- **FAIL hạ tầng**: lock Gradle classes.jar ở lượt đầu; retry wrapper thành công. Một số lần khởi động Emulator sai project/config hoặc thiếu bộ nhớ native/Java không được cộng vào PASS; cấu hình cuối cùng dùng project đúng với Rules và Java tối đa 512 MiB/2 CPU, TEMP riêng.
- **FAIL test harness**: helper DAV ban đầu suy kiểu trả về Int làm JUnit từ chối method; đổi thành `runBlocking<Unit>`, build test APK/lint lại và toàn bộ 22 Android test cuối chạy lại.
- **FAIL hạ tầng thiết bị**: low-memory kill, transport default ADB mất và restart AVD gốc thiếu dung lượng C. Chuyển AVD riêng trên D và private ADB5038; không reset dữ liệu gốc. Có log exit-info/attempt riêng dưới build.
- **NOT RUN ở lần thử bị chặn**: automatic approval review tạm hết quota, lệnh không thực thi; tiếp tục sau khi được chạy lại. Không gán lỗi này cho ứng dụng.
- **Sự cố dữ liệu môi trường**: mất blobs shared Storage do TEMP dùng chung, mô tả ở đầu báo cáo. Các lượt sau tách TEMP, không thay đổi hay reset metadata cũ.
- Chặng này không sửa production code; thêm test AVD cho timing/BOOT/revocation, namespace fixture an toàn, cấu hình Rules tests nhận project/host qua biến môi trường với fallback cũ. Các thay đổi tính năng trước đó được giữ và nghiệm thu bằng mã hiện tại.

## Giới hạn dữ liệu và review chung

Chi tiết lưu bền, stable ID, transaction và pending ngoài transaction ở [contract G2](../contracts/G2_medication_api.md). G2 dùng các collection hồ sơ/kho hiện có và `profiles/{id}/vaccinations`, phân biệt bằng `g2Kind`; không tạo backend/sync T03 mới hoặc thay GlueckDatabase. Hồ sơ yêu cầu MEDICATION/VACCINATION; kho yêu cầu HOUSEHOLD_INVENTORY. Chứng từ C21 dùng C01 scope hồ sơ, VACCINATION/VACCINATION_CERTIFICATE, SourceRef C21, ghim DocumentRevisionRef. Không tuyên bố C01 thật hỗ trợ chứng từ household hoặc rollback write đã gửi khi logout.

Review cần có: **@doquynh1** cho Rules/C02 và DI dùng chung G4; **@nguyenthanhhauyen** cho C01/revision/guard phiên và nghiệm thu Issue; **@tkien-ngdinh / @bicdiep** cho namespace, ownership và routing S04/C21; chủ API đọc G2 review tương thích null/source/revision. Chưa sửa nội bộ màn hình G3/consumer ngoài G2 trong chặng này.

Phần còn thiếu trước kết luận toàn bộ đạt: giải quyết/đánh giá tiêu chí cold DAV, tìm backup bytes cũ nếu có để khôi phục riêng và kiểm qua C01, đối soát các mục NOT RUN theo phạm vi Issue. Không ghi các mục này thành PASS hay yêu cầu production/máy thật mới ngoài Issue. Chưa có commit cuối để gắn kết quả; cần cập nhật mapping và chạy lại vùng ảnh hưởng nếu mã được sửa tiếp.

Rules đã chạy lại sau thay đổi fallback project/host của test, vẫn **37/37, fail 0, skip 0**. `rulesLatestRun` trong JSON ghi đúng working directory, lệnh emulators:exec, environment và thời điểm log; Rules Emulator riêng đã tự dừng. Kiểm manifest cuối: 313/313 hash nguồn khớp; HEAD không đổi, index rỗng.

Kết thúc lúc **14:41:10 GMT+7**: AVD `Glueck74Audit20261215`, ADB server riêng 5038 và các Emulator test riêng đã dừng; không còn listener 8186/8187/9396/9397/5038. Bộ dùng chung vẫn nghe 8080/9099/9199, không bị dừng ở bước kết thúc này; điều đó **không** chứng minh bytes cũ đã khôi phục. Userdata AVD test và log giữ local trên D để đối soát. Git cuối: 34 tracked modified, 31 untracked files (khác cách đếm directory entries của status trước chạy), staged 0, `git diff --check` PASS. Không đưa config riêng vào index.

## Rà cuối trước chuẩn bị commit/PR

Fetch ngày 15/12/2026 cho thấy `origin/main` mới là `cd9f6745a7e13b5d8185201966ee8b37e21147ce` (#72). HEAD nhánh chưa đổi. Kết quả trong báo cáo này vẫn thuộc **60b68ba + diff theo manifest**, không phải cây đã tích hợp main mới. Năm file giao nhau có preview ba chiều sạch sau chuẩn hóa LF, giữ cả cleanup C19 và G2, nhưng chưa merge/rebase hoặc áp preview. **NOT RUN** kiểm thử cây đã tích hợp cd9f674. Xem [rà cuối, danh sách file và điều kiện gửi review](issue74_review.md). Không tìm được lỗi production mới trong chặng rà cuối; source/test không đổi, 313/313 hash nguồn khớp, không tái sử dụng số test để nhận là một lượt chạy mới.
