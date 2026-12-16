# Issue #75 — S04 đã chạy AVD, visual CHƯA ĐẠT

Ngày: 16/12/2026, GMT+7. Nhánh `feat/75-g2-figma-screens`, HEAD `2184fd1` + thay đổi chưa commit.
Main tại base đã tích hợp #89/#93. Giữ nguyên checkout #74 và các file local của nó.
Reviewer chính duy nhất: @nguyenthanhhauyen. Chưa commit/push/mở PR/gửi comment.

## Kết quả trên source cuối

| Kiểm tra | Kết quả |
| --- | --- |
| Unit | PASS: 372 tests, fail0/error0/skip0, XML mới trong app/build/test-results/testDebugUnitTest |
| lintDebug | PASS; báo cáo app/build/reports/lint-results-debug.html |
| assembleDebug / assembleDebugAndroidTest | PASS; capture test đã biên dịch thật |
| Capture S04 Sáng/Tối × Normal/Easy | PASS 4/4; 8 PNG đầu/cuối màn |
| S04 EN hoãn → xác nhận | PASS 1/1; kiểm state SNOOZED rồi RECORDED qua route/VM/callback thật ở FAKE |
| Đối chiếu S04 với frame | CHƯA ĐẠT — xem các sai khác bên dưới |
| State thiếu quyền/read-only/error/retry và notification target | NOT RUN trên bản UI mới |
| S03/S05/S17/S21 capture/IME/hành vi | NOT RUN; đã biên dịch capture, chưa nhận là nghiệm thu |

Đã mở PNG S04 gốc, ảnh Android Normal/Easy/scroll/EN và các panel Figma/Android/overlay/diff.
Runner exit code/RGB không được dùng làm kết luận UI PASS.

## Môi trường thực tế

Executor là PowerShell7.7.0 trên Windows10.0.26300, không phải WSL/container Linux. Worktree Windows truy cập được.
JDK có sẵn: `C:\Users\tranl\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2`;
`java -version`: Temurin21.0.13.1+2. Chỉ đặt JAVA_HOME cho terminal; không nâng toolchain hoặc đưa config máy vào Git.
SDK: `C:\Users\tranl\AppData\Local\Android\Sdk`; adb/emulator dùng từ SDK này.
Đã kiểm cổng5038 được ghi trong QA #74; ban đầu không có AVD online trên server riêng đó.

AVD nghiệm thu mới riêng: **Glueck75Capture**, userdata tại
`D:\2026-2027\PT MOBILE\Glueck\issue75-local\avd`; serial thực tế **emulator-5584**, ADB **5038**.
Image sẵn có: android-37.2/google_apis_playstore_ps16k/x86_64. Đã xác minh API37,1080×2400,420dpi,
vi-VN,font_scale1.0 và bật soft keyboard. [device_env](../assets/issue75/s04-20261216-134213/device_env.txt).
Không wipe/tắt AVD người dùng và không chạy lại Firebase Emulator chung.

Các lỗi môi trường đã xử lý: ổ C đầy → Kotlin cache/JVM paging lỗi; chuyển userdata/TEMP riêng sang D;
chỉ dừng daemon/compiler #75 cũ giữ classes.jar; giới hạn worker/heap. AVD #75 đầu bị XML data hỏng do disk full,
giữ lại userdata lỗi và tạo Glueck75Capture mới trên D. Không kết luận máy thiếu Java từ PATH trống.

## Source và APK được thử

- [Source manifest cuối](../assets/issue75/s04-20261216-134213/source-manifest.json): SHA256 từng file app/src,
  ràng buộc dirty worktree thay vì nhận riêng HEAD là toàn bộ code đã thử.
- App APK SHA256: `3386a2ecccbff030224ff145d425b8739a6fb944bc747f5f11af7062a5698673`.
- AndroidTest APK SHA256: `f5bebdd5d791d381f8121165b08d878379dd54377c6f21be834c428537eb1804`.
- Raw build log local: `D:\2026-2027\PT MOBILE\Glueck\issue75-local\build-clock-easy.txt`:
  BUILD SUCCESSFUL,95 tasks,26 executed/69 up-to-date. Không đưa APK/config/dataset vào thay đổi Git.

## Bảng route / design

Tất cả route ở `G2NavGraph.kt`; prefix link node:
`https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=`.

| Màn | Route / argument | Composable | Node Sáng / Tối | Version / PNG | Kết quả |
| --- | --- | --- | --- | --- | --- |
| S03 | medication/import/{profileId}; profile-self-001 | MedicationImportContent | 2062-3219 / 2062-3437 | Chưa xác minh; thiếu 2 PNG gốc | NOT RUN |
| S04 | medication/today/{profileId}; profile-self-001 | S04ScheduleSections → MedicationTodayContent | 2062-645 / 2062-928 | Manifest bàn giao2026-12-11T22:29:54.073Z;412×1481 | Visual CHƯA ĐẠT; route capture4/4 |
| S05 | inventory/{householdId}; household-demo-001 | HouseholdInventoryContent / PurchaseDraftForm | 2062-3659 / 2062-3991 | Chưa xác minh; thiếu 2 PNG gốc | NOT RUN |
| S17 | medication/transition/{changeSetId}; cs-01 | PrescriptionTransitionContent | 2062-6651 / 2062-6743 | Chưa xác minh; thiếu 2 PNG gốc | NOT RUN |
| S21 | vaccination/{profileId}; profile-self-001 | VaccinationLogContent / SavedVaccinations | 2062-7581 / 2062-7864 | Chưa xác minh; thiếu 2 PNG gốc | NOT RUN |

PNG S04 đúng tên/node/kích thước theo manifest repo; chưa xác minh version Figma live mới hơn.
S04_light.png SHA256 `7dc89d24c6f2d4eea80ad3598ba87a560f5f227abd045896711226347be20f3c`;
S04_dark.png SHA256 `be5bc805c21fca18ba37c15aab2053a93822efd7948e942bb579836720482943`.
Tám PNG còn lại chưa được bổ sung. DESIGN_SYSTEM.md có dark node khác cho S05/S17/S21;
giữ node user chỉ định trong bảng và chờ xác minh Figma. Không crop board/Android làm ảnh chuẩn.

## S04: thay đổi và đối chiếu

Frame: utility row → title → tabs → Tổng quan → Lượt tiếp theo → Đã qua → floating navigation.
Dùng GlueckTheme, typography/spacing, GlueckSegmentedTabs và GlueckCard của #69.
S04ScheduleSections thêm phân nhóm/filter và số đếm từ DaySchedule; giữ callback/VM/lifecycle/arguments.
S04 dùng title/nền theo mẫu, card không viền; sửa nút Kho bị lặp sau vòng capture đầu.
Nhãn tab dùng variant compact để tránh sát chữ ở Easy. Giữ confirm/snooze/revise với occurrenceId/scheduleVersion.

Sau vòng chụp → soi → sửa → chụp lại, kết quả **CHƯA ĐẠT**:

1. Shell vẫn có header Glueck/version/globe thay utility search/bell/avatar; vị trí back/title còn khác frame.
2. Tổng quan thiếu cấu trúc panel, kích thước, month/filter/progress/trend theo frame.
   DaySchedule không cung cấp thống kê tuần; số đếm hiện là số lượt trong schedule, chưa thay được số liệu tuần.
3. Lượt dùng vẫn là card có CTA hiển thị trực tiếp; chưa chuyển thành hàng compact dùng icon/asset thuốc và tỷ lệ frame.
4. Fixture hiện chỉ có một lượt Demo A,0 recorded/1 open; chưa có fixture hình ảnh đầy đủ 3 upcoming/3 past như frame.
   Chưa kiểm rỗng từng nhóm/tab, permission/read-only và reminder/error/retry bằng ảnh trên bản UI mới.
5. EN title xuống hai dòng, không cắt chữ trong ảnh đã mở; vẫn cần kiểm EN Easy/các state khác.
6. Light bottom bar Liquid Glass khác PNG gốc nền tối: đây là quyết định có sẵn #69 trong DESIGN_SYSTEM.md,
   không phải sai khác mới được #75 tự duyệt. Không đổi thanh đáy dùng chung để làm chỉ số RGB đẹp hơn.

Đề xuất cần reviewer chốt: cách trình bày khi thiếu dữ liệu thống kê tuần và trạng thái mở chi tiết để giữ các CTA nghiệp vụ.
Chưa có sai khác mới nào được đánh dấu đã duyệt. Header/compact rows còn là phần triển khai của người làm, không phải lỗi môi trường.

## Fixture và lệnh tái hiện

Capture mở MainActivity, dùng production GlueckShell/NavHost, đăng nhập FAKE owner, navigateToScreen và assert route/arguments.
Debug-only G2CaptureDependencies truy cập graph app thật. Fake medication fixture và clock UI đều cố định epoch1797419880000.
Các fixture kho/tiêm và coverage state của bốn màn còn lại chưa được nhận là ổn định/hoàn tất.

**Fixture S04 cần app FAKE sạch trên AVD nghiệm thu riêng trước mỗi lượt runner.** Ca EN confirm để lại reminder/data local;
reset fixture trong memory chưa đủ để chạy lại trên app đã có state cũ. Đã quan sát timeout4/4, sau clear app trên
AVD riêng Glueck75Capture thì capture4/4 PASS. Không áp dụng clear app lên AVD/thiết bị người dùng hoặc dữ liệu thật.

```powershell
$env:JAVA_HOME='C:\Users\tranl\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2'
$env:ANDROID_HOME='C:\Users\tranl\AppData\Local\Android\Sdk'
$env:ANDROID_ADB_SERVER_PORT='5038'
# PATH: SDK platform-tools + Python có Pillow; lần này dùng Pillow13 cài vào thư mục riêng #75.
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --console=plain --max-workers=1 '-Pkotlin.compiler.execution.strategy=in-process' '-Dorg.gradle.jvmargs=-Xmx2048m -XX:ActiveProcessorCount=4'
# Chỉ sau khi xác minh adb emu avd name là Glueck75Capture và app chỉ chứa FAKE disposable:
adb -s emulator-5584 shell pm clear com.glueck.app
adb -s emulator-5584 install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5584 shell pm grant com.glueck.app android.permission.POST_NOTIFICATIONS
adb -s emulator-5584 shell appops set com.glueck.app SCHEDULE_EXACT_ALARM allow
$prefix='com.glueck.app.features.g2_medication.ui.G2RouteCaptureTest#'
$methods=@('s04LightNormal','s04DarkNormal','s04LightEasy','s04DarkEasy') | ForEach-Object { "$prefix$_" }
.\scripts\run_visual_review.ps1 -Serial emulator-5584 -Screens S04 -TestClass ($methods -join ',') -RequireEasy -SkipBuild -FigmaDir docs/assets/figma -NavScreens S04 -OutputDir build/visual-review/<new-directory>
# EN: set app locale en, then:
adb -s emulator-5584 shell am instrument -w -e language en -e class com.glueck.app.features.g2_medication.ui.G2RouteCaptureTest#s04SnoozeAndConfirm com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
# Khôi phục app locale sau ca EN.
```

## Bằng chứng và phần tiếp tục

- [Báo cáo cuối](../assets/issue75/s04-20261216-134213/diff/index.html), 8 ảnh VI và 2 ảnh EN trong thư mục android/.
- [Lượt trước khi cố định clock UI/compact tab](../assets/issue75/s04-20261216-132547/diff/index.html), giữ manifest riêng.
- Lượt đầu trước sửa nút Kho/title nằm local visual-S04-20261216-131636; không dùng kết quả đó cho source cuối.
- Người làm #75 cần hoàn thiện header/overview/compact rows, fixture đủ dữ liệu và state/callback coverage rồi chạy lại.
- Reviewer @nguyenthanhhauyen cần chốt trạng thái thiết kế thiếu dữ liệu tuần/chi tiết; người có quyền Figma cần xuất tám PNG còn thiếu.
  Không cần người dùng hỗ trợ thêm về JDK/SDK/AVD ở thời điểm này.
- S17 real có thể rỗng; không tạo backend/demo mới để lấp. FAKE UI không chứng minh production DAV/Storage PASS.
  Giữ nguyên giới hạn DAV/Storage và chứng từ cũ của #74.

## File thay đổi

- `app/src/main/java/com/glueck/app/features/g2_medication/ui/S04ScheduleSections.kt`: nhóm/filter/tổng quan S04.
- `app/src/main/java/com/glueck/app/features/g2_medication/ui/G2NavGraph.kt`: tích hợp S04, giữ callbacks và clock UI tùy chọn.
- `app/src/main/java/com/glueck/app/features/g2_medication/ui/G2Components.kt`: title/nền riêng S04, CompositionLocal clock capture.
- `app/src/main/java/com/glueck/app/features/g2_medication/ui/MedicationScheduleScreens.kt`: card S04 không viền.
- `app/src/main/java/com/glueck/app/features/g2_medication/data/FakeG2MedicationReadApi.kt`: reset/restore fixture và clock FAKE.
- `app/src/debug/java/com/glueck/app/features/g2_medication/ui/G2CaptureDependencies.kt`: entry point debug.
- `app/src/androidTest/java/com/glueck/app/features/g2_medication/ui/G2RouteCaptureTest.kt`: capture route, clock, theme/Easy/scroll/IME và smoke action S04.
- `app/src/androidTest/java/com/glueck/app/features/g2_medication/ui/G2AcceptanceScreensTest.kt`: assertion title S04 mới.
- `docs/qa/issue75_visual_review.md`, `docs/qa/issue75_pr_draft.md`, `docs/assets/issue75/`: QA, PR dự thảo và bằng chứng.

## Tiếp tục S04 — bảng sửa theo ảnh 412×1481

| Vùng | Frame / lỗi trước | Nguyên nhân và sửa | Cách kiểm |
| --- | --- | --- | --- |
| Header | Utility44 ở y52, title x16; bản trước có TopAppBar/version/globe và title cạnh Back | GlueckApp chỉ ẩn TopAppBar tại route S04; S04Page sở hữu utility/heading, avatar fallback vì route chưa có portrait | Capture route Sáng/Tối/Normal/Easy; ProductionNavCaptureTest kiểm shell ngoài S04 |
| Tổng quan | Card380×334, panel340×160, padding20, corner26; trước chỉ có hai cột | S04Overview khôi phục panel/hình học, month từ dữ liệu, counts/progress từ schedule; thiếu weekly được báo rõ | Xem overlay; không dùng số14/3 hoặc trend8%/5% production |
| Hàng lượt | Icon60×60, hàng80, text15/13, badgecorner8 padding10×4 | S04DoseGroup dùng asset/tokens #69, chạm hàng mở chi tiết/callback cũ; selection đưa lên route để sống qua Loading sau hoãn | Capture, state matrix, hoãn/double-confirm + stock, read-only, long list |

Lượt ảnh trung gian local `visual-S04-20261216-140854` đã được mở cùng PNG gốc/overlay.
Đo biên trắng tại x25: Figma Tổng quan y243..563; Android y228..564: sửa header+15dp và giảm16dp phần note tuần trong panel.
Bổ sung minHeight318/392 và sectionAccentPast theo ShowcaseS04MedicationSchedule; không thêm token màu riêng.
Đã phát hiện/sửa crash khởi tạo vòng route khi tra GlueckScreen quá sớm, chỉ tra sau khi NavDestination có route.
Matrix trung gian PASS Loading/Empty/Error→Retry/LongEasy/notification+exact denied.
Readonly fixture sai activeProfile và mất selection sau hoãn đã được sửa; kết quả mới sẽ ghi sau khi chạy lại.

## KẾT QUẢ CHỐT S04 — 16/12/2026 15:12 GMT+7 (thay kết luận source cũ ở trên)

HEAD vẫn2184fd1, nhánh feat/75-g2-figma-screens; không commit/push/mở PR. Source cuối được ràng buộc bằng
[manifest](../assets/issue75/s04-20261216-151219/source-manifest.json), đã kiểm0 file mismatch sau tất cả test.
Môi trường giữ nguyên Glueck75Capture/emulator-5584/ADB5038/JDK21; không tạo lại AVD hoặc thay toolchain.

| Kiểm tra trên bản cuối | Kết quả / bằng chứng |
| --- | --- |
| Bộ Gradle bắt buộc | PASS; log local s04-reviewed-build.txt: BUILD SUCCESSFUL4m38s,95 tasks25 executed/70 up-to-date |
| Unit mới |372 tests,fail0/error0/skip0; XML app/build/test-results/testDebugUnitTest |
| lint/debug APK/AndroidTest APK | PASS |
| S04 Light/Dark × Normal/Easy | PASS4/4;8 PNG đầu/cuối; [report](../assets/issue75/s04-20261216-151219/diff/index.html) |
| Loading | PASS: delayed FAKE read → production VM Loading; ảnh state |
| Empty | PASS:0 occurrence → production VM Empty |
| Error → Retry | PASS: synthetic read failure, click Retry, phục hồi Success |
| Read-only | PASS: FAKE view-only với đúng profile; không có confirm/snooze trong chi tiết |
| Thiếu quyền đọc | PASS: profile khác → access denied |
| Notification target trong route | PASS: SavedStateHandle reminderOccurrence mở đúng chi tiết profile/occurrence; KHÔNG phải chạm notification hệ thống |
| Long/Easy | PASS:24 lượt, cuộn tới Demo24 rồi quay lại mở CTA Demo1 |
| Notification/exact permission denied | PASS: cả hai cảnh báo hiển thị; app FAKE trên AVD riêng |
| Snooze → double-confirm | PASS: giữ chi tiết qua reload; state SNOOZED → RECORDED; quantity8→7, không trừ hai lần; filter Upcoming mất lượt/Past có lượt |
| EN snooze/double-confirm | PASS1/1; [log](../assets/issue75/s04-20261216-151219/en-actions.txt) |
| Shell ngoài S04 | PASS2/2 ProductionNavCaptureTest, [log](../assets/issue75/s04-20261216-151219/shell-regression.txt) |
| Lịch ghi bền vững chờ retry | NOT RUN: fixture này mô phỏng read error, chưa seed pending write qua môi trường tích hợp thật |
| Chạm notification hệ thống | NOT RUN: ca target chỉ cấp SavedStateHandle; chưa phát/chạm notification qua PendingIntent trên bản UI này |
| Revise/cancel lịch thật | NOT RUN trong lượt này; FAKE không mở maySchedule, không dùng kết quả cũ #74 thay thế |

[Matrix9/9 + ảnh từng state](../assets/issue75/s04-20261216-151219/states/results.json).
Fixture FAKE không xác nhận production DAV/Storage/backend PASS.

APK cuối:
- app: SHA256 e6152b0fac529b461a0e94607bb0caafac21d9eaf6337717e88af16ca65a07dc
- androidTest: SHA25651ff05075678295b620a13438120dec781f7b86f780a904b9cfc3fbb221ba05c

### Ba vùng đã xử lý và sai khác chờ reviewer

1. Header: chỉ S04 ẩn TopAppBar chung; title/utility về đúng trục x16 và y theo frame, không thay shell các route khác.
   Back thay Search để giữ điều hướng; avatar dùng fallback?, không gắn ảnh mẫu vào hồ sơ thật. Chưa có bell/search callback ở contract này.
   Đây là đề xuất khác frame CHƯA ĐƯỢC DUYỆT, cần @nguyenthanhhauyen xác nhận trước nghiệm thu.
2. Tổng quan: khôi phục card380×334/corner26/padding20 và panel340×160, kiểu chữ #69, progress/count từ schedule.
   Month lấy từ occurrence; không giả month filter/trend/weekly stats. Hiển thị rõ thiếu dữ liệu tuần.
   Month/Chi tiết/trend theo frame chưa có nguồn/callback tương ứng; trạng thái thiếu dữ liệu và nhãn progress cần reviewer chốt.
3. Hàng lượt: icon60, padding10, text15/13, badgecorner8/padding10×4, nền past phẳng/accentPast.
   Chạm mở dialog chi tiết chứa nguyên callback/version #74. Selection giữ ở route qua Loading sau hoãn.
   Kiểu mở chi tiết là thay đổi tương tác cần reviewer xác nhận. Dataset1open/0past khác frame3open/3past;
   có fixture24row để kiểm long list, nhưng chưa có fixture1:1 đầy đủ tên/phụ đề/status của frame.

Đã chạy vòng ảnh140854 → sửa số đo header+15dp/panel−16dp/badge → ảnh142802 → chỉnh clearance cuộn33dp → ảnh151219.
Không thay PNG chuẩn/threshold/crop. Đã mở panel top/bottom/nav và ảnh Android Normal/Easy ở cả hai theme.
[Trước](../assets/issue75/s04-20261216-134213/diff/index.html) /
[Sau](../assets/issue75/s04-20261216-151219/diff/index.html).
Thanh đáy Light Liquid Glass kế thừa quyết định #69, không tự duyệt sai khác mới.

**S04 sẵn sàng để reviewer kiểm bản triển khai và quyết định sai khác, CHƯA đủ điều kiện duyệt đạt Figma.**
Không còn lỗi test đã chạy; các mục NOT RUN và thiếu dữ liệu/control nêu trên vẫn mở.
S03/S05/S17/S21 vẫn thiếu8PNG; đã kiểm lại thư mục không có ảnh mới. Không kết luận hoàn tất #75.

Lệnh build như mục trước. Lệnh capture dùng bốn method s04LightNormal/s04DarkNormal/s04LightEasy/s04DarkEasy,
-Screens S04 -RequireEasy -NavScreens S04 -Serial emulator-5584 -SkipBuild, OutputDir mới.
Matrix chạy riêng từng method: s04Loading,s04Empty,s04ErrorRetry,s04ReadOnly,s04AccessDenied,
s04SavedNotificationTarget,s04LongEasy,s04DegradedPermissions,s04SnoozeAndConfirm.
Mỗi ca reset app chỉ sau xác minh tên AVD Glueck75Capture; cấp đúng permission fixture, locale vi-VN.
EN phải reset app riêng trước chạy, tránh reminder state từ ca confirm trước. Không reset trên thiết bị/dữ liệu người dùng.

File bổ sung so với danh sách cũ: GlueckApp.kt (shell theo route S04),values/strings.xml và values-en/strings.xml
(chuỗi thiếu dữ liệu tuần), fixture/capture state mở rộng. Không đổi contract/backend/G4.
