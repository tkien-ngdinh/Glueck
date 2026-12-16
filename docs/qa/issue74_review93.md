# PR #93 — đối soát review ngày 15/12/2026

Review gốc: [Uyên, 6347367641](https://github.com/tkien-ngdinh/Glueck/pull/93#pullrequestreview-6347367641).
Đây là phần bổ sung cho [biên bản nghiệm thu trước review](issue74_acceptance.md); số liệu cũ không đại diện cho diff mới.
Không đề nghị merge khi cold DAV còn FAIL, chứng từ cũ còn BLOCKED và owner chưa xác nhận.

## Sáu góp ý và phạm vi sửa

| Góp ý | File/thay đổi | Kiểm chứng | Còn chờ |
| --- | --- | --- | --- |
| Rules và quyền kho READ-only | `firebase/tests/g2.rules.test.mjs`: batch và transaction bằng SDK thật; không cần nới/sửa Rules | Actor không phải owner có MEDICATION READ/CONFIRM_INTAKE, kho READ: đọc được; full posting, movement/proof riêng và cặp riêng bị permission-denied, không ghi dở. Intake PENDING vẫn được. Cùng actor/docs/payload, chỉ thêm WRITE: ghi một lần, replay không trừ thêm | Quỳnh review Rules/schema chung |
| createIntake | `FirestoreG2Store.kt`: đọc existing, prescription, exact lot và ghi trong cùng transaction; quyền suspend kiểm trước callback; session/job guard trong callback; reads trước writes | SDK trên Android: cùng ID/payload hội tụ, khác payload Conflict; kiểm lại unit/product/hạn sau khi lot thay đổi; replay ID đã nhận sau lot hết hạn vẫn hợp lệ | Uyên review logic; không hứa rollback write đã gửi khi logout |
| DAV | `DavCatalogDao.kt`, hai test Android: trace checksum/open/schema/query; digest với direct buffer 256KiB, vẫn kiểm SHA-256 trước open | Tách prepare và cold tổng; DAO dùng chung đã có Singleton, không thêm binding giả. Checksum sai không mở DB. Xem bảng đo mới bên dưới | **FAIL ≤50ms**; Uyên quyết định cách hiểu ngưỡng, chưa chấp nhận ngoại lệ |
| Storage cũ | Chỉ audit đọc; không sửa bytes, metadata hay Rules | Tìm backup theo phạm vi bên dưới; 81 refs hiện tại đều HEAD500; fixture C21 mới không phải recovery | **BLOCKED**; cần owner dữ liệu xác nhận backup/phạm vi |
| DI | `G4DiModule.kt`: Singleton rõ cho provider Firestore hiện có, không tạo client/qualifier/project mới | Android kiểm cùng instance/app với FirebaseAuth, project/host/SSL đúng EMULATOR, real G2 graph và round-trip | Quỳnh xác nhận binding dùng chung và chính sách qualifier tương lai |
| UI và khả năng review | `Issue74UiMatrixTest.kt`: VI/EN × normal/Easy × C03/C04/C05/C21 × 5 state; bảng nhóm file dưới đây | Renderer thật với **presentation fixture**, tách khỏi kiểm chứng Firestore/OCR. Kiểm cuộn, callback xác nhận/retry, nút, date dialog, wrapping; field cuộn ngang/button ellipsis theo chính sách component không bị tính là clip ngoài ý muốn | Uyên review; system Camera/Picker manual walkthrough vẫn NOT RUN |

## Bản đồ file của toàn PR

Các đường Kotlin dưới đây nằm trong `app/src/main/java/com/glueck/app/`, trừ khi chỉ rõ. Đây là bản đồ đọc, không tách PR hay thay lịch sử.

| Nhóm | File chính cần đọc | Test/bằng chứng |
| --- | --- | --- |
| C03 | `features/g2_medication/ui/MedicationImportScreen.kt` (có C03PhotoPicker), `MedicationImportViewModel.kt`, `C03Review.kt`; data `C03CameraFiles.kt`, `MedicationOcr.kt`, `DavCatalogDao.kt`, `DavCatalogRepository.kt`, `G2Evidence.kt` | Test C03/parser/query/OCR và `Issue74InstrumentedTest` AC1; ảnh và inventory lượt review |
| C04–C05 | G2 data `FirestoreG2Store.kt`, `G2Repository.kt`, `G2PendingWrites.kt`, `G2PendingStore.kt`, `G2ReminderOwner.kt`, `G2ReminderSessions.kt`; UI `MedicationScheduleScreens.kt`, `G2SavedForms.kt`, `G2ViewModels.kt` | Rules actual SDK; createIntake/concurrent confirm/last-stock/crash; Alarm/receiver/PendingIntent hồi quy #56 |
| C21 | G2 UI `MedicationRecordScreens.kt`, `G2ViewModels.kt`, `G2NavGraph.kt`; data `G2Evidence.kt`, `G2ReminderOwner.kt`, `G2ReminderSessions.kt`, `FirestoreG2Store.kt` | Pinned revision/upload-link/process restart, saved plan/notification routing/namespace, ma trận VI/EN/Easy |
| Nền G2 và phần chung | `features/g2_medication/di/G2DiModule.kt`, data `G2Access.kt`, `G2Repository.kt`; `MainActivity.kt`, `GlueckApplication.kt`, navigation; G4 `di/G4DiModule.kt`; `firebase/firestore.rules`, `storage.rules`, `tests/g2.rules.test.mjs`; `docs/contracts/G2_medication_api.md` | C02/session/logout/ownership và recovery. Chủ chung: Quỳnh (DI/Rules), Kiên/Quỳnh (contract), Uyên (C01/auth), Kiên/Diệp (bootstrap/navigation). Chưa nhận owner approval |

Không sửa Kotlin API đọc G2/core contracts, GlueckDatabase hay migration trong lượt review; không thêm dependency, không nâng AGP/KSP/Gradle/JDK. C03 dùng ML Kit bundled đã có trong PR. Không import implementation nội bộ G1/G3/G4 vào G2.

## Storage: phạm vi và yêu cầu owner

Audit **17:55:28–17:55:34 GMT+7, 15/12/2026**, chỉ đọc:

- Tìm trong repo, thư mục cha `D:/2026-2027/PT MOBILE/Glueck` và backup liên quan: 14,382 tên file; 935 config/script/log ≤30MiB, loại `.git/node_modules/.venv/.gradle/.kotlin`; không có scan error. Không thấy `firebase-export-metadata.json`, `storage_export` hay export đã xác nhận. Không phải tìm toàn ổ đĩa.
- Shared Storage9199 list còn **81 object refs, cả 81 HEAD500**. Metadata detail GET cũng500; API list không cung cấp kích thước, ngày tạo hay checksum. Các trường này **không xác định**, không được ghi là0. Không có manifest trước sự cố nên chưa phân biệt chắc object cũ/mới hoặc tổng bytes mất.
- Không có bytes để thử restore ở bộ riêng. Metadata không tái tạo được nội dung. Không reset metadata, ghi đè Storage hoặc tạo file thế chỗ. C21 fixture mới chạy trong runtime và TEMP riêng, không chứng minh khôi phục cũ.
- Sự cố gốc: Firebase CLI cleanup blob directory TEMP chung trong lượt nghiệm thu trước; hiện chỉ dùng private TEMP. Chi tiết lịch sử trong biên bản trước review. Ca chứng từ cũ vẫn **BLOCKED do môi trường**, không quy thành lỗi ứng dụng.

Nội dung cần owner dữ liệu xác nhận: “Hiện81 refs shared Storage không đọc được; chưa xác định bytes/checksum hoặc phạm vi lịch sử. Xin xác nhận người sở hữu dữ liệu, đường dẫn export/backup có bytes và phạm vi object cần phục hồi. Nếu có backup, chỉ thử trên bộ Emulator/TEMP riêng, đối chiếu object/size/checksum và DocumentRepository trước bất kỳ thao tác bộ chung. Chưa có chấp thuận reset hay coi fixture mới là phục hồi.”

## Câu hỏi ngưỡng DAV gửi Uyên

“Ngưỡng≤50ms của #74 áp dụng cho query sau prepare đã kiểm SHA-256, hay cold tổng gồm checksum/open/schema/query? Lượt mới báo cả hai, còn cold vượt50ms nên giữ FAIL. Nhờ xác nhận tiêu chí/cách đo chấp nhận; chưa tự nhận ngoại lệ hoặc bỏ thời gian chuẩn bị.”

## Kết quả, thời gian và head

Head nền `207d02431861310f298f2522b44330a43d9e4088`, nhánh `feat/74-g2-ocr-dav-intake-vaccination`. Final commit được ghi trong PR description; commit này chứa source/test cùng biên bản, tránh SHA tự tham chiếu. [Manifest source](../assets/issue74/review93/source-manifest.json) ràng buộc bytes đã thử và Git blob; không gồm config/catalog/dataset. Diff review giữ nguyên Kotlin API đọc G2, #55/#56, dependency/toolchain, schema và Rules production.

Đã fetch `origin/main` tại `d89a633814ac2dfb0970db2db6d4467c7e30e07d` (#58). Lượt này giữ lịch sử nhánh, không rewrite hay tự sửa G3; main mới thêm G3/res/test, không đè các file sửa review. Main #72 đã tích hợp ở lượt trước. CI của PR kiểm integration với main; chưa merge PR.

**Môi trường:** Temurin21.0.13.1, wrapper9.6.0/AGP9.4.1/KSP2.2.10-2.0.2. EMULATOR app `com.glueck.app`, test `com.glueck.app.test`; build qua init script local ép mode và host127.0.0.1, không đưa config vào Git. AVD riêng Glueck74Audit20261215, API37, android-37.2 Google Play PS16k x86_64, serial127.0.0.1:5581/ADB5038. Không wipe; permissions được ghi nhận/khôi phục và reverse được gỡ sau mỗi driver.

Runtime app Auth9296/Firestore8186/Storage9396, project local `glueck-app-60a0d`; runtime Rules8187/9397, `demo-glueck-i74-review-final`. Từng runtime có working dir và TEMP/TMP riêng trên D; không reset hoặc xóa bộ dùng chung. Fixture mỗi ca dùng UUID mới/account-profile-household riêng, namespace `g2-i74-review-verified-20261215-*`; prepare/recover là cặp khai báo chung fixture, khác process. UI layout dùng presentation fixture riêng, không nhận là dữ liệu Firestore thật. DAV public55,030 dòng/35,139,584bytes cấp bằng `scripts/provision_dav_catalog.py --adb <SDK>/platform-tools/adb.exe --serial 127.0.0.1:5581 <external>/dav_catalog.sqlite`, snapshot/sidecar ở ngoài Git/APK.

| Kiểm tra | Kết quả mới | Log local dưới `app/build/issue74-review-20261215/` |
| --- | --- | --- |
| JVM wrapper/JDK21 | **PASS351/351**, fail0/skip0; buộc chạy lại task JVM | `gradle-ci-fix.txt`, XML `app/build/test-results/testDebugUnitTest/` |
| lintDebug | **PASS**, 0errors/79warnings/1hint | `gradle-ui-final.txt`, SARIF/HTML |
| assembleDebug và assembleDebugAndroidTest | **PASS**; testAPK được build lại sau thay đổi harness | `gradle-verified.txt`, `gradle-ui-final.txt` |
| Rules actual SDK | **PASS39/39**, 7suites, fail0/skip0; gồm2case READ-only mới | `rules-final.txt` |
| Android coverage đã đối soát | **PASS30/30 case executions**, 10 invocation groups, fail0/skip0 trong receipt được chọn sau sửa harness; có phase profiling lặp, không phải30 hàm khác nhau | `verified-device/` + `dispatch-device/` theo inventory |
| UI VI/EN × normal/Easy | **PASS4/4 JUnit**, **80/80 scenes** (4screen ×5state ×4configuration); không cộng80 thành JUnit count | `dispatch-device/ui-matrix.txt`, cache JSON/PNG |
| Hiệu năng cold DAV | **FAIL≤50ms**, dù test thu mẫu PASS | Bảng phase riêng dưới đây |
| Tài liệu cũ shared Storage | **BLOCKED**, không có bytes/export đã xác nhận | `storage-impact-current-summary.json`, `backup-search-current.json` |

CLI wrapper lần đủ bốn target:

```powershell
./gradlew.bat -I <RUN>/emulator.init.gradle :app:testDebugUnitTest --rerun :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --console=plain --max-workers=2 --no-parallel
```

Lần cuối chỉ ảnh hưởng harness: cùng wrapper/JDK21, `-Dorg.gradle.jvmargs=-Xmx1024m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8`, target `:app:lintDebug :app:assembleDebugAndroidTest`, `--max-workers=1`. Heap là tham số local, không sửa toolchain. Lượt `gradle-dispatch-fix.txt` trước đó **FAIL do native malloc/thiếu RAM**, có hs_err local, sau đó retry heap thấp **PASS**; không gán lỗi hạ tầng này cho ứng dụng. Một lần lint harness trước đó bắt `LocalContextConfigurationRead`, đã sửa dùng LocalConfiguration, không suppress.

Rules: `FIREBASE_TEST_PROJECT_ID=demo-glueck-i74-review-final FIRESTORE_EMULATOR_HOST=127.0.0.1:8187 FIREBASE_STORAGE_EMULATOR_HOST=127.0.0.1:9397 node --test --test-concurrency=1 firebase/tests/g2.rules.test.mjs firebase/tests/firestore.rules.test.mjs firebase/tests/c01.rules.test.mjs firebase/tests/storage.rules.test.mjs`; cấu hình đúng Rules/indexes repo, reset chỉ project fixture trong runtime riêng. Receipt test39 ca, duration45.900s.

Các lượt chưa đạt được giữ trung thực: `final-device`29executions/5fail/0skip (4UI assertion, 1recovery fixture; recovery-after-stop không chạy); `retry-device`6executions/4fail/0skip (recovery2PASS, UI4 vẫn fail assertion). Lượt `verified-device`30executions/5fail/0skip (UI4 và assertion thời điểm DAV1); `dispatch-device` chạy lại10executions/0fail/0skip để thay các receipt bị ảnh hưởng. Các lỗi harness là ngày thực hiện ở sát clock server, kiểm paragraph constraint thay vì line bounds, nhầm nhãn manual-confirm và suy IO dispatcher từ thời điểm coroutine hoàn tất. Không bỏ qua assertion: ngày fixture nằm quá khứ, check line bounds/1px, field cuộn ngang/ellipsis theo component, và callback DAO kiểm checksum/query chạy ngoài main thread. Production source không đổi giữa các lượt này; hai file test liên quan được build lại/rerun. Không dùng số test trước review hoặc receipt fail để kết luận PASS.

Rà ảnh cuối còn sửa fixture C04 chưa xác nhận để cả `stockPosting` và cờ tương thích cũ `stockDeducted` đều null, tránh ghép thông báo đã ghi nhận/PENDING vào occurrence chưa xác nhận. Lượt `ui-fixture-device` trước đó4JUnitPASS về layout nhưng ảnh vẫn chưa nhất quán do cờ cũ; không dùng ảnh đó. Lượt `ui-final-device` chạy lại **4/4JUnit,80/80scenes**, fail0/skip0; `gradle-ui-final.txt` lint/build PASS trên testAPK cuối. Không sửa production vì phát hiện này; coverage30 bên trên dùng receipt UI cuối thay receipt UI trước. Đã đối chiếu215file production với fingerprint trước thiết bị: không thay đổi trong các lượt hiệu chỉnh harness.

[Inventory420 case records +80 scenes](../assets/issue74/review93/test-results.json) có mode, fixture, command, log và run/fail/skip theo nhóm. Raw logs, toàn bộ screenshot, APK, AVD, crash và dataset giữ local; chỉ chọn ảnh synthetic/JSON tổng hợp an toàn.

| AC/vùng | Kết quả mới |
| --- | --- |
| AC1/C03 | **PASS fixture mới**: bundled ML Kit Latin thật, FTS5 top5, sửa/chọn/xác nhận Compose, stable source/ID và durable retry. Ảnh xoay/URI release, receipt chỉ draft không có lịch. [OCR](../assets/issue74/review93/AC1-ocr-review.png) |
| AC2/C04–C05 | **PASS fixture mới**: Home → AlarmManager notification thật → đúng S04 → confirm; một intake/movement, tồn giảm một lần; concurrent actors/occurrences, edit/snooze/cancel, denied permissions và restart journal. [Notification](../assets/issue74/review93/AC2-notification.png), [intake/stock](../assets/issue74/review93/AC2-intake.png) |
| AC3/C21 | **PASS chỉ fixture mới**: upload/link retry cùngID, đúng savedRevision sau revision mới, đúng bytes, reopen/process restart, plan/reminder/tap đúng S21. [Certificate](../assets/issue74/review93/AC3-certificate.png), [plan](../assets/issue74/review93/AC3-plan.png). Chứng từ cũ vẫn BLOCKED |
| Quyền/DI/createIntake | **PASS** Rules39 và AVD2case mới: tx snapshot/idempotency/lot recheck, same-instance/configuredAuth/Firestore và roundtrip; không đồng nghĩa owner đã approve |
| #56 vùng bị ảnh hưởng | **PASS** 2receiver permission executions, 3Alarm/PendingIntent, 2local ownership/FakeAuth, BOOT dispatcher/revoke, prepare/recover. Không nhận full reboot/Doze đã chạy |
| AC4 | CI trước review207d024 đã SUCCESS. CI trên commit mới phải đọc live head sau push và ghi trong PR, **chưa có kết quả tại commit biên bản này**. Reviewer/owner approval còn chờ |

Ảnh matrix được chọn: [VI/Easy C03](../assets/issue74/review93/UI-vi-easy-C03.png), [EN/Easy C04](../assets/issue74/review93/UI-en-easy-C04.png), [VI/normal C05](../assets/issue74/review93/UI-vi-normal-C05.png), [EN/normal C21](../assets/issue74/review93/UI-en-normal-C21.png). 80scenes dùng renderer thật với fixture bố cục, không thay test backend/OCR/notification thật.

## DAV phase, không loại thời gian chuẩn bị

Baseline trước tối ưu: checksum47.63–78.54ms/query0.85–1.48ms/cold tổng51.22–89.56ms. Trial direct-buffer từng có cold58.385ms; một lượt fresh-process trước đó141.473ms. Đây là mẫu nhỏ với OS cache giữ nguyên, không gọi p95 toàn catalog hay cache cold sau reboot. Không chạy lại toàn benchmark #56.

Lượt phase cuối (fresh app process, DAO mới từng sample; OS cache không xóa), milliseconds:

| Mẫu | Checksum | Open | Schema | Prepare | Search sau prepare | Query | Cold tổng |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 0 | 67.924 | 3.341 | 5.519 | 78.960 | 4.578 | 2.328 | 85.833 |
| 1 | 50.149 | 0.247 | 0.244 | 50.688 | 2.959 | 1.477 | 53.786 |
| 2 | 46.321 | 0.238 | 0.291 | 46.865 | 2.887 | 1.705 | 49.855 |
| 3 | 46.497 | 0.206 | 0.289 | 47.003 | 2.483 | 1.275 | 49.564 |
| 4 | 47.605 | 0.508 | 0.262 | 48.393 | 2.684 | 1.526 | 51.144 |

Shared DAO prepare+search đầu **49.974ms**, warm 2.647, 3.761, 2.542, 1.908, 1.697ms. Chuẩn bị gồm SHA-256 đầy đủ + schema trước khi cho query; public constructor/nguồn/null giữ nguyên. Chưa được reviewer xác nhận cách hiểu ngưỡng, kết luận **cold FAIL**, không lấy warm để thay.

## APK và thời gian

- `app/build/outputs/apk/debug/app-debug.apk`: 78,469,560bytes; SHA-256 `2884616a1260bbdc4afa485dc70d608cb2c4fb9f7fda6a3f2dcf82dc57315df9`.
- `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`: 1,447,066bytes; SHA-256 `189171bcc27c92f1cb680e026b65184c9631ea7b7714b28e50a0cf6404d518e5`.

Các hash được đối chiếu bản cài AVD. TestAPK cuối chỉ thay harness DAV/UI; appAPK giữ nguyên giữa các invocation.

- `permissions`: 2026-12-15 20:32:23 +07:00 → 2026-12-15 20:32:33 +07:00; PASS1, fail0/skip0.
- `receiver-denied`: 2026-12-15 20:32:35 +07:00 → 2026-12-15 20:32:39 +07:00; PASS1, fail0/skip0.
- `main`: 2026-12-15 20:32:40 +07:00 → 2026-12-15 20:35:01 +07:00; PASS12, fail0/skip0.
- `receiver-granted`: 2026-12-15 20:35:02 +07:00 → 2026-12-15 20:35:09 +07:00; PASS1, fail0/skip0.
- `alarm-regression`: 2026-12-15 20:35:10 +07:00 → 2026-12-15 20:35:40 +07:00; PASS3, fail0/skip0.
- `recovery-prepare`: 2026-12-15 20:35:41 +07:00 → 2026-12-15 20:35:53 +07:00; PASS1, fail0/skip0.
- `recovery-after-stop`: 2026-12-15 20:35:54 +07:00 → 2026-12-15 20:36:04 +07:00; PASS1, fail0/skip0.
- `dav-profile-isolated`: 2026-12-15 20:39:50 +07:00 → 2026-12-15 20:39:55 +07:00; PASS1, fail0/skip0.
- `dav`: 2026-12-15 20:38:02 +07:00 → 2026-12-15 20:38:11 +07:00; PASS5, fail0/skip0.
- `ui-matrix`: 2026-12-15 20:49:43 +07:00 → 2026-12-15 20:51:20 +07:00; PASS4, fail0/skip0.

**NOT RUN:** FIREBASE production, API khác/máy thật, system Camera/Photo Picker walkthrough thủ công, bộ OCR30ảnh, PDF nhiều trang, full physical reboot/benchmark Doze. Activity-result fixture cấp ảnh synthetic nhưng ML Kit OCR thực chạy trên thiết bị. Không biến các giới hạn này thành PASS hay yêu cầu mới nếu Issue không bắt buộc. Không full T03, lịch lặp, tự chuyển đơn vị/phác đồ hay stock-pending reconciliation mới.

**Phạm vi commit:** chỉ các file review đã rà và QA/ảnh synthetic; giữ local `gradle/gradle-daemon-jvm.properties`, `local.properties.properties`, catalog/sidecar, dataset, logs/build/crash/AVD/Emulator. Không force-push, không thay reviewer, không merge/đóng Issue. FAIL/BLOCKED và owner/reviewer chưa xác nhận vẫn được giữ rõ khi gửi review lại.


## CI follow-up trên head6baccced

[Android CI49555968617](https://github.com/tkien-ngdinh/Glueck/actions/runs/49555968617) **FAIL:364tests/1fail** tại `confirmedPhotoRowsReplayAcrossAnImporterAndSkipNeverWrites`. Main#58 được checkout cùng PR nên CI có13test G3 thêm; không dùng count364 thay count351 local. Đây là assertion fixture đọc kết quả ngay sau `runCurrent()` trong khi Fake C01 hash nội dung trên real Dispatchers.IO. Ca chạy riêng trên Windows PASS trước sửa, không coi lần pass đó chứng minh không có lỗi timing.

Sửa **chỉ JVM test**: đợi `form.first { !it.saving }` ở ba lượt save/retry trước các assert ID/evidence/no-write cho dòng bỏ qua. Không thêm sleep, bỏ assertion hoặc sửa G1/production. Rerun đầy đủ wrapper/JDK21 bốn target sau sửa: **351/351 JVM PASS,fail0/skip0; lintDebug/assembleDebug/assembleDebugAndroidTest PASS**, log `gradle-ci-fix.txt`. Source manifest320blob đã cập nhật cho test mới.

Android/Rules receipts phía trên thuộc production và Android-test sources **không đổi** từ6baccced; không gọi đó là lượt chạy thiết bị mới sau sửa JVM fixture. Hai APK đã cài được lưu riêng trong build local và đối chiếu hash trước/sau. Hash artifact build sau sửa và việc khớp artifact cài được ghi riêng trong `buildAfterCiFix` của inventory, không giả nhận đã cài APK mới. Head cuối và CI rerun được gắn bằng link trong PR description sau push; không lấy CI207d024 hoặc lần CI thất bại làm PASS.
