# Rà cuối #74 — cập nhật sau tích hợp main

Theo yêu cầu commit/push/mở PR tiếp theo, đã commit đúng allowlist64 file thành `b3f9cc3` và merge main `cd9f674` thành `57092539cc87bde0b804f8d9fa1e29d01aff6320`. Không có xung đột; giữ cả G1/C19 và G2 startup cleanup. Implementation G1/core khớp main, PR diff không đưa thay đổi G1 của #72 thành feature #74. Chỉ sửa dòng trắng EOF được staged diff check phát hiện, không đổi hành vi.

Kiểm tra mới trên cây tích hợp: **351 JVM / 37 Rules / 22 Android PASS**, fail0/skip0; lint0 errors/78 warnings/1 hint; hai APK PASS,95 task executed. [QA hiện hành](issue74_acceptance.md) thay toàn bộ count/hash/nền trước đó. 319 source gitBlob được đối chiếu để ràng buộc commit QA kế tiếp với source đã thử.

Được phép mở PR có ghi giới hạn; **chưa đủ điều kiện merge**: cold DAV còn FAIL50ms, bytes shared Storage cũ BLOCKED, CI và reviewer cần xác minh trên đúng head PR. Không tự merge hoặc đóng Issue. Cấu hình riêng/dataset/artifact giữ local. Các dòng “chưa commit/main chưa tích hợp” bên dưới là snapshot trước khi người dùng cho phép thao tác, không phải trạng thái hiện tại.

<details>
<summary>Snapshot rà cuối trước khi được phép commit — gồm allowlist64 file và owner review</summary>

# Rà cuối và chuẩn bị review #74 — 15/12/2026

**Chưa sẵn sàng gửi như PR hoàn tất để nghiệm thu/merge.** Có thể duyệt nội dung draft và phạm vi code; chưa commit, push, tạo PR, yêu cầu reviewer hay gửi comment.

## Đối chiếu main và lịch sử

- Fetch thành công: `origin/main = cd9f6745a7e13b5d8185201966ee8b37e21147ce`, merge #72/C16/C19. Nhánh hiện tại vẫn `feat/74-g2-ocr-dav-intake-vaccination`, HEAD `60b68ba1b12b1e4c71f6c455e662866d28d581a4` với diff #74 chưa commit.
- #50 (`027ed36`), #56 (`fb7ccc3`) và #55 (`60b68ba`) đều là ancestor của HEAD và main mới. Không có diff ở implementation G1, `core/auth`, `core/contracts`, `core/database`, `core/notification` hoặc consumer G3/G5 so với HEAD nền. Không thay GlueckDatabase/schema Room, receiver, delivery journal hoặc chính sách T02a không phát bù.
- Năm file giao với #72: `app/build.gradle.kts`, `GlueckApplication.kt`, hai `strings.xml`, `gradle/libs.versions.toml`. Preview ba chiều bằng file tạm, chuẩn hóa LF như Git clean, **0 textual conflict** cả năm. Preview giữ cả ML Kit và biometric, cả startup cleanup G2 và C19, tài nguyên hai gói. Chưa áp preview lên source/index và chưa merge/rebase lịch sử.
- **NOT RUN trên cây đã tích hợp cd9f674**. Không dùng 332/37/22 của cây cũ để tuyên bố main mới đã qua test. Trước khi mở PR thực, cần tích hợp main theo quy trình sau khi được phép xử lý commit, giữ cả hai phía và chạy lại build/JVM/lint cùng vùng G2/C19 startup bị giao nhau.

## Rà nội dung và kết quả

| Vùng | Kết luận |
| --- | --- |
| Dependency/toolchain | `app/build.gradle.kts` và version catalog chỉ thêm `com.google.mlkit:text-recognition:16.0.1`, Latin model bundled. [Hướng dẫn chính thức](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) ghi API23+, phù hợp minSdk24. Không đổi AGP/KSP/Gradle/JDK; JDK21. `gradle/libs.versions.toml` **nên commit**, không phải config riêng. |
| API và mode | Giữ chữ ký MedicationSummaryProvider/CabinetStockQuery và null/DAV/source/revision. Hilt dùng Provider chọn Fake riêng hoặc Firestore thật trong EMULATOR/FIREBASE. Không thấy import implementation/data nội bộ gói khác trong G2. FIREBASE cloud chưa nghiệm thu. |
| Schema/migration | Collection/field và fixed decimal sáu chữ số lẻ có trong [contract G2](../contracts/G2_medication_api.md). Schema additive, đọc fallback ID/zone/status của bản cũ được mô tả; không có migration Room. Journal app-private mã hóa/AtomicFile phục vụ retry lệnh đã xác nhận, không nhận là dữ liệu đã đồng bộ/T03 đầy đủ. |
| Quyền/phiên | G2Access nối Auth/C02, kiểm active profile cho MEDICATION/VACCINATION và quyền household riêng; guard phiên trước/sau I/O và trước ghi transaction; cleanup hủy công việc và hủy khóa journal. Không hứa rollback Firestore write đã gửi lúc logout. |
| C03/lifecycle | Camera FileProvider riêng và Photo Picker, OCR Latin thật, xử lý EXIF/URI/rỗng/lỗi/cancel, recognizer đóng khi Google Task hoàn tất; latest-query-wins. Có xác nhận từng dòng và provenance; bill chỉ tạo PurchaseDraft, không suy liều từ DAV. |
| C04/C05 | ID occurrence và movement bền; Firestore transaction kiểm version/tồn/lot/đơn vị, chống hai actor và hai occurrence tranh tồn. Intake hợp lệ có stock PENDING/UNLINKED nếu không xuất được. Persist trước, AlarmManager/cancel/reconcile sau transaction; journal và tải lại hỗ trợ retry. |
| C21/chứng từ | C01 scope hồ sơ VACCINATION, VACCINATION_CERTIFICATE, SourceRef và ID bền trước upload; link-stage retry và ghim revision gốc. Stream/PDF descriptor/renderer có use/close; không public URL, Storage path hoặc import G1. Scope household không được tuyên bố hỗ trợ. |
| Ownership/routing | S04 namespace được giữ; S21 có kiểm version/ACTIVE/quyền và generation/account; namespace lạ fail-closed. Đường BOOT dispatcher/cancel/recovery và PendingIntent có bằng chứng chạy mới trong lượt nghiệm thu. |
| Rules | Diff khoảng 317 dòng: validator typed G2, transaction pairing, liên kết posting không đọc được qua quyền kho, C21 và sửa slice revision đầu C01. Đây là thay đổi Rules đáng kể cần security review riêng theo phạm vi, không coi UI guard là đủ. Có test Rules/SDK transaction thực. |
| Hygiene | 63 file ứng viên trước tài liệu rà cuối này; không thấy pattern credential thực trong tập nguồn/doc ứng viên. Hai config local được đọc cấu trúc, không in giá trị và không đưa vào danh sách commit. Năm ảnh là fixture tổng hợp đã xem; APK/log/dataset/AVD giữ ngoài Git. Đây là kiểm tra local, không tuyên bố CI Secret Scan xanh. |

Không tìm được lỗi production mới cần chỉnh trong chặng rà cuối. Không sửa source production/test đã nghiệm thu. Kiểm lại **313/313 hash nguồn khớp** manifest, VI/EN có cùng khóa G2, không trùng tên resource, ancestry #50/#55/#56 PASS, index rỗng và `git diff --check` PASS. Vì không có thay đổi code, không chạy lại hay cộng thêm 332/37/22 thành một lượt test mới.

## AC và điều kiện còn thiếu

| AC của Issue | Trạng thái được phép ghi |
| --- | --- |
| 1 — ảnh → OCR/DAV → xác nhận → lưu | **PASS fixture mới** trên AVD API37, ML Kit/FTS5 thật. Camera/Picker system UI thủ công NOT RUN. |
| 2 — nhắc thiết bị và tồn cập nhật một lần | **PASS fixture mới** trên AVD và Firestore Emulator; nguồn transaction thật, không chỉ Fake/mutex. |
| 3 — đúng chứng từ và nhắc từ bản đã lưu | **PASS fixture mới**: pinned revision, retry/link, nhắc/tap S21 và recovery. **BLOCKED với chứng từ cũ shared Storage**. |
| 4 — CI và reviewer trước merge | **NOT RUN / PENDING**: chưa có commit PR, workflow run hoặc approval. |
| Hiệu năng DAV cold ≤50ms | **FAIL**: 172.217–404.554ms, không được ghi hiệu năng toàn bộ PASS. |
| Base mới cd9f674 | **NOT RUN**: chỉ đã đối chiếu/preview, chưa tích hợp và kiểm thử. |

[Báo cáo nghiệm thu](issue74_acceptance.md) ghi 332 JVM + 37 Rules + 22 Android PASS trên **60b68ba + đúng diff theo manifest**, lint 0 errors/62 warnings/1 hint, debug và androidTest APK PASS; hash, mode/serial/fixture/log/ảnh ở [case inventory](../assets/issue74/test-results.json). Reviewer cần đọc sự cố Storage ở đầu báo cáo: CLI cleanup TEMP chung đã làm mất bytes; còn 81 metadata, ba mẫu HEAD500; chưa tìm được backup trong phạm vi repo/cha/backup liên quan và chưa khôi phục bytes. Đây là lỗi cô lập môi trường nghiệm thu, không gán thành lỗi ứng dụng hoặc PASS khôi phục.

Những việc chặn kết luận hoàn tất: tích hợp main mới và kiểm lại vùng giao; xử lý/đánh giá cold DAV; giữ trạng thái BLOCKED của bytes cũ cho tới khi có backup thực; CI và approval còn chờ chặng được phép tạo PR. Production/API khác/máy thật và các biến thể chưa chạy không được đổi thành PASS hoặc thành yêu cầu mới ngoài Issue.

## Quyền sở hữu cần review

- Reviewer chính: **@nguyenthanhhauyen**, gồm C01 revision đầu, upload/link retry, guard/cleanup.
- **@doquynh1**: `firebase/firestore.rules`, schema/transaction, C02 policy và bốn dòng export Firestore SDK trong `features/g4_care_coordination/di/G4DiModule.kt`. Đây là ngoại lệ DI dùng chung có chủ cần review; không đánh dấu checklist “không sửa nội bộ gói khác” đã đạt.
- **@tkien-ngdinh / @bicdiep**: MainActivity/GlueckApp, namespace/ownership/routing và recovery S04/S21. **@tkien-ngdinh / @doquynh1**: tài liệu contract/API đọc giữ tương thích consumer. Không sửa Kotlin core contract.
- Khi tích hợp #72: giữ `offlinePacks` startup injection, biometric dependency và toàn bộ G1 thay đổi từ main; nhờ owner G1 kiểm phần cleanup giao nhau.

## File nên commit và file giữ local

Danh sách chính xác **64 file** ở phần dưới, bao gồm tài liệu rà cuối này. Chỉ stage allowlist sau khi có yêu cầu riêng; chưa stage trong chặng này. File manifest là hash **source nghiệm thu**, không phải checksum catalog.

Hai untracked phải giữ local: `gradle/gradle-daemon-jvm.properties` (daemon toolchain/download metadata local) và `local.properties.properties` (mode/host/maps configuration riêng). Giữ nguyên nội dung và không xóa. Cũng giữ ngoài Git: `local.properties`, `.gradle/`, `app/build/**` (APK, log thô, AVD, Emulator/TEMP, preview main và PR draft local), `../raw-datasets/**` (DAV SQLite và checksum sidecar), credential/config Firebase nếu cấp local. Không stage bằng `git add .`.

```text
app/build.gradle.kts
app/src/androidTest/java/com/glueck/app/features/g2_medication/data/G2ReminderOwnerTest.kt
app/src/androidTest/java/com/glueck/app/features/g2_medication/data/Issue74InstrumentedTest.kt
app/src/debug/AndroidManifest.xml
app/src/debug/java/com/glueck/app/features/g2_medication/data/Issue74EntryPoint.kt
app/src/main/AndroidManifest.xml
app/src/main/java/com/glueck/app/GlueckApp.kt
app/src/main/java/com/glueck/app/GlueckApplication.kt
app/src/main/java/com/glueck/app/MainActivity.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/AndroidLocalReminderScheduler.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/C03CameraFiles.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/CertificatePreview.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/FakeG2MedicationReadApi.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/FirestoreG2ReadApi.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/FirestoreG2Store.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2Access.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2Evidence.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2FakeModels.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2FirestoreFields.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2PendingStore.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2PendingWrites.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2ReminderOwner.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2ReminderSessions.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2Repository.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2SavedModels.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2SavedReminders.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/G2WriteCommand.kt
app/src/main/java/com/glueck/app/features/g2_medication/data/MedicationOcr.kt
app/src/main/java/com/glueck/app/features/g2_medication/di/G2DiModule.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/C03Review.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/G2Components.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/G2NavGraph.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/G2Previews.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/G2SavedForms.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/G2ViewModels.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/MedicationImportScreen.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/MedicationImportViewModel.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/MedicationRecordScreens.kt
app/src/main/java/com/glueck/app/features/g2_medication/ui/MedicationScheduleScreens.kt
app/src/main/java/com/glueck/app/features/g4_care_coordination/di/G4DiModule.kt
app/src/main/res/values-en/strings.xml
app/src/main/res/values/strings.xml
app/src/main/res/xml/c03_photo_paths.xml
app/src/test/java/com/glueck/app/features/g2_medication/data/FakeG2MedicationReadApiTest.kt
app/src/test/java/com/glueck/app/features/g2_medication/data/G2AccessTest.kt
app/src/test/java/com/glueck/app/features/g2_medication/data/G2PendingWritesTest.kt
app/src/test/java/com/glueck/app/features/g2_medication/ui/G2ViewModelTest.kt
docs/assets/issue74/AC1-ocr-review.png
docs/assets/issue74/AC2-intake.png
docs/assets/issue74/AC2-notification.png
docs/assets/issue74/AC3-certificate.png
docs/assets/issue74/AC3-plan.png
docs/assets/issue74/source-manifest.json
docs/assets/issue74/test-results.json
docs/contracts/C01_profile_document.md
docs/contracts/G2_medication_api.md
docs/qa/issue74_acceptance.md
docs/qa/issue74_review.md
firebase/firestore.rules
firebase/tests/c01.rules.test.mjs
firebase/tests/firestore.rules.test.mjs
firebase/tests/g2.rules.test.mjs
firebase/tests/storage.rules.test.mjs
gradle/libs.versions.toml
```

## Nội dung gửi duyệt

Commit message đề xuất:

```text
feat: complete G2 OCR, medication stock and vaccination flows (#74)

Persist confirmed imports and retry commands with stable IDs and C01 revision refs.
Use bundled Latin OCR, DAV review, saved reminders and atomic stock postings.
Route C21 reminders and pinned certificates with account and access guards.
Document emulator/AVD evidence, cold DAV failure and unrecovered Storage bytes.
```

PR dùng `.github/pull_request_template.md`, title cùng dòng đầu commit, có `Closes #74` và reviewer chính @nguyenthanhhauyen. Draft đầy đủ giữ local ở `app/build/issue74-final-review-20261215/PR.md`; chưa gửi GitHub. Các link branch trong draft chỉ hoạt động sau khi được phép push; bằng chứng hiện đọc trực tiếp trong checkout. Checklist CI/approval/base tích hợp chưa được đánh dấu đạt.


</details>
