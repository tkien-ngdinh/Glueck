# Issue #127 — Bằng chứng kiểm thử & review giao diện G5 (`S13`, `S12`, `S15`, `S24`, `T03`)

- **Issue:** `tkien-ngdinh/Glueck#127` — `[G5 / C13, C12, C15 & T03] Nối dữ liệu thật Trang chủ S13, xuất PDF thật & stale nguồn C12, lưu trạng thái đọc C15 & conflict thật T03`
- **Pull Request:** `tkien-ngdinh/Glueck#137`
- **Branch:** `feat/127-s13-live-home-c12-pdf-c15-room-t03` (đã merge mới nhất `origin/main` @ `3d30fc8`)
- **Các commit:**
  - `a7d7390` — `feat(g5): wire LiveFamilyHomeRepository and live S13 profile/queue (#127)`
  - `bef1d65` — `feat(g5): export real C12 PDF via ShortReportRenderer and upstream stale check (#127)`
  - `4872f5b` — `feat(g5): persist C15 reading state and topic preferences in Room v4 (#127)`
  - `3f49c5a` — `fix(g5): wire real T03 Firestore conflict flow on S13 and S24 external share warning (#127)`
  - `bb2dde7` — `docs(g5): add issue-127 visual review and emulator smoke test evidence (#127)`
  - `ae4676c` — `chore(g5): merge origin/main and resolve strings/AccessChecker conflicts (#127)`
  - `4d4c86a` — `fix(g5): preserve C12 PDF preview on profile sync, localize PDF strings, and harden stale/share (#127)`
  - `cb832f1` — `fix(g5): sort S13 visits ascending, parallelize queries, propagate profile errors, and clean fallbacks (#127)`
  - `3daea48` — `fix(g5): wait for layout before restoring S15 scroll and guard early dispose/duplicate writes (#127)`
  - `62b6cc7` — `test(g5): add real EMULATOR end-to-end evidence test for issue #127`

---

## 1. Frame Figma đối chiếu (Sáng / Tối)

File chuẩn: [Glueck Android · Bản triển khai](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2061-2)

| Màn hình | Route / Composable | Node Sáng | Node Tối | Ghi chú |
|---|---|---|---|---|
| **S13** | Home / `G5HomeScreen` | [`2062:1615`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1615) | [`2062:2012`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-2012) | Nối `LiveFamilyHomeRepository`, switcher hồ sơ thật, card trạng thái T03 gọn dưới fold |
| **S12** | Emergency Card / `EmergencyCardScreen` | [`2062:1389`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1389) | [`2062:1500`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-1500) | Xuất PDF thật qua `ShortReportRenderer`, `G5ReportFileProvider` (`ClipData.newRawUri`), chuỗi song ngữ VI/EN, stale check theo từng bản ghi |
| **S15** | Trusted Reading / `TrustedReadingScreen` | [`2062:6173`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6173) | [`2062:6312`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-6312) | Lưu bookmark, vị trí cuộn (chờ layout `maxValue > 0`, guard `hasRestoredScroll`) và chủ đề ẩn trong Room v4 |
| **S24** | Location Sharing / `LocationSharingScreen` | [`2062:9037`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-9037) | [`2062:9214`](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2062-9214) | Hộp thoại cảnh báo không thể thu hồi trước khi mở Google Maps / chia sẻ liên kết tĩnh |

---

## 2. Môi trường kiểm thử

Xem [device_env.txt](device_env.txt):
- Device: `emulator-5554` (`Pixel_7`, `x86_64`, `API 37`)
- Display: `1080x2400`, `420 dpi`, `font_scale=1.0`
- Locale: `device_locale=vi-VN`, `app_locale=[vi-VN]`
- Fingerprint: `google/sdk_gphone64_x86_64/emu64xa:17/CE2A.260420.051.A2/16418371:user/release-keys`

---

## 3. Kết quả build, unit test, lint & instrumented tests

| Hạng mục | Kết quả | Chi tiết |
|---|---|---|
| `./gradlew :app:testDebugUnitTest` | **PASS** | `559/559` tests (`0` fail, `0` error, `0` skip); riêng `g5_experience_location`: `73/73` tests |
| `./gradlew :app:lintDebug` | **PASS** | `0` error (toàn repo: `300` warning, `4` note; riêng G5: `4` warning) |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` | **PASS** | Build xanh cả `FAKE` và `EMULATOR` (đã khôi phục `USE_FIREBASE_EMULATOR=false` trong `local.properties`) |
| `G5RouteCaptureTest` (`FAKE` mode) | **PASS** | `OK (26 tests)` trong `66.77s`; giữ đúng **20 PNG** trong phạm vi `#127` (đã xóa 8 PNG thừa `vi_APP-SETTINGS_*`, `vi_S14_*`) |
| `GlueckDatabaseMigrationTest` (Room v2 → v4) | **PASS** | `OK (1 test)` trong `0.108s` — [migration_test.log](migration_test.log) |
| `FirestoreEmulatorSyncTest` (`EMULATOR` mode) | **PASS** | `OK (1 test)` trong `10.49s` (Auth `9099`, Firestore `8080`, JDK 25 JBR) — [emulator_sync_test.log](emulator_sync_test.log) |
| `Issue127EmulatorEvidenceTest` (`EMULATOR` mode) | **PASS** | `OK (5 tests)` trong `20.471s` — [emulator_evidence_test.log](emulator_evidence_test.log) |

---

## 4. Báo cáo visual review (`FAKE` mode, 20 PNG trong phạm vi `#127`)

Báo cáo HTML đầy đủ: [visual-review/diff/index.html](visual-review/diff/index.html)

| Screen | Theme | Region | Mean dRGB | >15 (%) | Đánh giá |
|---|---|---|---|---|---|
| `S12` | light | full | `12.11` | `9.71%` | Khớp sát Figma, không cắt/chồng chữ |
| `S12` | dark | full | `13.10` | `10.92%` | Khớp sát Figma, EasyMode sạch |
| `S13` | light | top | `25.24` | `24.93%` | Dữ liệu Hero đến trực tiếp từ `C04` (`FakeG2DataSource` hiển thị `Demo A`) |
| `S13` | light | nav | `116.34` | `61.03%` | Sai khác có chủ đích: file Figma `S13_light.png` gốc gắn pill tối, app light theme dùng pill sáng mờ khớp `GlueckTheme` |
| `S13` | light | scroll | `17.65` | `11.03%` | Đã thay thẻ giả `"Mẹ"` bằng `"Bản đồ gia đình và người chăm sóc / Chia sẻ vị trí có thời hạn"`; thêm card T03 gọn phía dưới fold |
| `S13` | dark | top | `24.90` | `25.83%` | Dữ liệu động từ `C04`/`C06`/`C07`/`C24` |
| `S13` | dark | nav | `16.23` | `17.79%` | Khớp sát Figma dark nav |
| `S13` | dark | scroll | `19.93` | `25.12%` | Sạch ở cả Normal & EasyMode |
| `S15` | light | full | `13.77` | `9.79%` | Khớp sát Figma |
| `S15` | dark | full | `13.48` | `10.93%` | Khớp sát Figma, EasyMode sạch |
| `S24` | light | full | `116.96` | `52.65%` | Nền MapLibre render đen trong `decorView.draw(Canvas)` (chụp software); bottom sheet, countdown & CTA sạch |
| `S24` | dark | full | `31.89` | `58.55%` | Bottom sheet, countdown & nút hành động đúng token dark |

---

## 5. Bằng chứng chạy thật `EMULATOR` mode (7 ảnh sạch, 0 popup hệ thống)

Toàn bộ ảnh dưới đây được chụp trực tiếp bằng Compose `captureToImage()` trong `Issue127EmulatorEvidenceTest` khi kết nối Firebase Auth (`9099`), Firestore (`8080`), Room v4 trên đĩa thật và `G3ShortReportRenderer` + `G5ReportFileProvider` thật:

| Luồng | Ảnh sạch | Xác thực |
|---|---|---|
| **S13 — Hàng đợi thật** | [emu_s13_live_home.png](emulator/emu_s13_live_home.png) | 2 hồ sơ thật từ Firestore (`Ông Nguyễn Văn An`, `Bé Minh Khôi`), lịch khám `Tái khám Tim mạch` (`Ưu tiên 3`), chỉ số `Huyết áp: 124/78 mmHg` (`Ưu tiên 6`), card đồng bộ T03 |
| **S13 — Sheet đổi hồ sơ** | [emu_s13_profile_switcher.png](emulator/emu_s13_profile_switcher.png) | `ModalBottomSheet` chọn hồ sơ gia đình hiển thị đúng badge `Đang chọn` |
| **S12 — Cảnh báo nguồn cũ (stale)** | [emu_s12_stale_banner.png](emulator/emu_s12_stale_banner.png) | ICE card trên Firestore cũ hơn bản ghi thuốc G2 (`ts + 60s`) kích hoạt cảnh báo đỏ & banner vàng |
| **S12 — Preview PDF thật** | [emu_s12_pdf_preview.png](emulator/emu_s12_pdf_preview.png) | `G3ShortReportRenderer.renderCompactPdf(...)` trả bytes `%PDF-`, URI `content://com.glueck.app.c12.report/...` qua `G5ReportFileProvider`, `Intent.ACTION_SEND` có `ClipData.newRawUri` |
| **S15 — Kill-app Room v4** | [emu_s15_kill_app_persistence.png](emulator/emu_s15_kill_app_persistence.png) | Đóng & mở lại `GlueckDatabase` v4 trên đĩa + tạo `TrustedReadingViewModel` mới → giữ nguyên `Xem bài đã lưu (1)`, offset cuộn `420px`, banner `Đang ẩn chủ đề: Phòng ngừa té ngã` + nút `Hiện lại` |
| **S24 — Cảnh báo chia sẻ ngoài app** | [emu_s24_external_share_warning.png](emulator/emu_s24_external_share_warning.png) | Phiên `LocationShareSession` thật trên Firestore Emulator → bấm **Chỉ đường** mở hộp thoại cảnh báo liên kết tĩnh không thể thu hồi (`Mở Google Maps`, `Chia sẻ liên kết`, `Hủy`) |
| **T03 — Xung đột đồng bộ thật** | [t03_sync_conflict_dialog.png](emulator/t03_sync_conflict_dialog.png) | Đã chụp lại sạch (không còn popup `System UI isn't responding`) — xác thực `rev 1 → conflict rev 2 → KEEP_LOCAL → rev 3 → signOut cleanup` |

---

## 6. Đối chiếu xử lý phản hồi review `@doquynh1`

### Bắt buộc sửa (5/5)
1. **Sửa tự đóng/xóa preview PDF C12 khi đồng bộ `activeProfileId` + chống bấm đúp + `ClipData` (`4d4c86a`):** `EmergencyCardViewModel.init` khóa theo `uid to resolveProfileId(activeProfile)`; thêm `isSharingPdf` và `ClipData.newRawUri("", uri)` trong `EmergencyCardScreen.kt`.
2. **Sắp tăng dần lịch khám & không nuốt lỗi tải hồ sơ S13 (`cb832f1`):** `visitItems.sortedBy { it.event.timestampUtcEpochMillis }.take(MAX_VISIT_ITEMS)`, `entries.maxByOrNull { it.occurredAtEpochMillis }`, giữ `visibleResult` và trả `Result.failure(...)` khi không có hồ sơ dự phòng.
3. **Sửa race ghi đè/clamp scroll S15 (`3daea48`):** chờ `snapshotFlow { listScrollState.maxValue }.first { it > 0 }` (timeout 1.5s) trước khi `scrollTo`, guard `hasRestoredScroll` trong `DisposableEffect.onDispose`.
4. **Kiểm tra `isStaleSource` theo từng bản ghi & tách song ngữ VI/EN cho PDF C12 (`4d4c86a`):** bỏ fallback `snapshot.updatedAtEpochMillis` (chỉ dùng `meds.maxOfOrNull { it.source.updatedAtEpochMillis }` và `entries.maxOfOrNull { it.recordedAtEpochMillis }`); tách 23 key `g5_s12_pdf_*` qua `EmergencyCardPdfStrings` + `AndroidEmergencyCardPdfStrings` (`AppCompatDelegate.getApplicationLocales()`).
5. **Bổ sung & làm sạch bằng chứng (`62b6cc7`, commit docs này):** chụp lại sạch `t03_sync_conflict_dialog.png`, bổ sung 6 ảnh `EMULATOR` thật cho `S13`/`S12`/`S15`/`S24`, gắn link trực tiếp tới Figma, xóa 8 PNG thừa (`vi_APP-SETTINGS_*`, `vi_S14_*`).

### Góp ý (4/4)
1. **Chạy song song 4 query trên S13 (`cb832f1`):** `coroutineScope { async { ... } }` cho C04, C24, C06, C07.
2. **Bỏ thẻ giả `"Mẹ"` & fallback `"profile-self-001"` trên cloud (`cb832f1`):** dùng `screen_s24_title` + `g5_s13_location_shortcut_sub`, truyền `activeProfile.orEmpty()` trong `G5HomeViewModel` (giữ `profileId.ifBlank { "profile-self-001" }` trong `FakeFamilyHomeRepository`).
3. **Kiểm tra `DemoConflictSyncAdapter.entityType`:** đã xác nhận khớp 100%: `FakeG5Repositories.kt:596` (`"emergency_card"`) == `FirestoreSyncAdapters.kt:261` (`"emergency_card"`).
4. **Dọn gọn nhỏ (`cb832f1`, `3daea48`):** đã xóa `g5_s13_active_profile_label`, xóa `UnavailableFamilyHomeRepository`, và bỏ qua ghi Room trùng lặp trong `TrustedReadingViewModel.saveScrollPosition`.

### Stub grep check
```text
app/src/main/java/com/glueck/app/features/g5_experience_location/data/FakeG5Repositories.kt:595:object DemoConflictSyncAdapter : SyncAdapter {
app/src/main/java/com/glueck/app/features/g5_experience_location/di/G5DiModule.kt:14:import com.glueck.app.features.g5_experience_location.data.DemoConflictSyncAdapter
app/src/main/java/com/glueck/app/features/g5_experience_location/di/G5DiModule.kt:104:                adapters = mapOf(DemoConflictSyncAdapter.entityType to DemoConflictSyncAdapter),
```
- **0** kết quả cho `UnavailableFamilyHomeRepository`.
- **0** kết quả cho `"fixture C12"`.
- `DemoConflictSyncAdapter` chỉ được đăng ký ở nhánh `DataSourceMode.FAKE`.

---

## 7. Lệnh tái tạo kiểm thử

```powershell
# 1. Unit tests, lint, APKs (FAKE mode)
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest

# 2. Visual review (cấp tọa độ giả trước khi chạy để S24 nhận fix tức thì)
adb -s emulator-5554 emu geo fix 106.6602 10.7626
.\scripts\run_visual_review.ps1 -Screens S12,S13,S15,S24 -TestClass com.glueck.app.review.G5RouteCaptureTest -RequireEasy -SkipBuild -OutputDir docs/reviews/issue-127/visual-review

# 3. Room v2 -> v4 migration test
adb -s emulator-5554 shell am instrument -w -e class com.glueck.app.core.database.GlueckDatabaseMigrationTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner

# 4. Firebase Auth + Firestore Emulator tests (tạm đặt USE_FIREBASE_EMULATOR=true, JDK 25 JBR)
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
cd firebase; firebase emulators:start --project glueck-app-60a0d --only auth,firestore
# Terminal khác:
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon
adb -s emulator-5554 install -r -t app\build\outputs\apk\debug\app-debug.apk
adb -s emulator-5554 install -r -t app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -s emulator-5554 shell pm grant com.glueck.app android.permission.ACCESS_LOCAL_NETWORK
adb -s emulator-5554 shell am instrument -w -e class com.glueck.app.features.g5_experience_location.FirestoreEmulatorSyncTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s emulator-5554 shell am instrument -w -e class com.glueck.app.features.g5_experience_location.Issue127EmulatorEvidenceTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```
