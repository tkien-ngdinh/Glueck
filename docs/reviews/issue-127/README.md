# Issue #127 — Bằng chứng kiểm thử & review giao diện G5 (`S13`, `S12`, `S15`, `S24`, `T03`)

- **Issue:** `tkien-ngdinh/Glueck#127` — `[G5 / C13, C12, C15 & T03] Nối dữ liệu thật Trang chủ S13, xuất PDF thật & stale nguồn C12, lưu trạng thái đọc C15 & conflict thật T03`
- **Branch:** `feat/127-s13-live-home-c12-pdf-c15-room-t03` (base `origin/main` @ `4917f7e`)
- **Commits:**
  - `a7d7390` — `feat(g5): wire LiveFamilyHomeRepository and live S13 profile/queue (#127)`
  - `bef1d65` — `feat(g5): export real C12 PDF via ShortReportRenderer and upstream stale check (#127)`
  - `4872f5b` — `feat(g5): persist C15 reading state and topic preferences in Room v4 (#127)`
  - `3f49c5a` — `fix(g5): wire real T03 Firestore conflict flow on S13 and S24 external share warning (#127)`

---

## 1. Frame Figma đối chiếu (Sáng / Tối)

| Màn hình | Route / Module | Node Figma Sáng | Node Figma Tối | Ghi chú |
|---|---|---|---|---|
| **S13** | Home / `G5HomeScreen` | `2062:1615` | `2062:2012` | Nối `LiveFamilyHomeRepository`, switcher hồ sơ thật, card trạng thái T03 dưới fold |
| **S12** | Emergency Card / `EmergencyCardScreen` | `2062:1389` | `2062:1500` | Xuất PDF thật qua `ShortReportRenderer`, `G5ReportFileProvider`, stale check nguồn |
| **S15** | Trusted Reading / `TrustedReadingScreen` | `2062:6173` | `2062:6312` | Lưu bookmark, vị trí cuộn và tùy chọn chủ đề trong Room v4 |
| **S24** | Location Sharing / `LocationSharingScreen` | `2062:9037` | `2062:9214` | Hộp thoại cảnh báo không thể thu hồi trước khi mở Google Maps / chia sẻ liên kết tĩnh |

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
| `./gradlew :app:testDebugUnitTest` | **PASS** | `497/497` tests (`0` fail, `0` error, `0` skip); riêng `g5_experience_location`: `67/67` tests |
| `./gradlew :app:lintDebug` | **PASS** | `0` error (toàn repo: `293` warning, `5` note; riêng G5: `3` warning) |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` | **PASS** | Build thành công cả bản `FAKE` và bản `EMULATOR` (`USE_FIREBASE_EMULATOR=true` tạm thời, đã khôi phục `false`) |
| `G5RouteCaptureTest` (`FAKE` mode) | **PASS** | `OK (26 tests)` trong `151.944s` (bao gồm Light/Dark × Normal/EasyMode + `acceptC12EmergencyCardFlows` + `acceptC15TrustedReadingFlows`), `28` PNG |
| `GlueckDatabaseMigrationTest` (Room v2 → v4) | **PASS** | `OK (1 test)` trong `0.475s` — xem [migration_test.log](migration_test.log) |
| `FirestoreEmulatorSyncTest` (`EMULATOR` mode) | **PASS** | `OK (1 test)` trong `13.392s` (Auth `9099`, Firestore `8080`, JDK 25 JBR) — xem [emulator_sync_test.log](emulator_sync_test.log) |

---

## 4. Báo cáo visual review & sai khác có chủ đích

Báo cáo HTML đầy đủ: [visual-review/diff/index.html](visual-review/diff/index.html)

| Screen | Theme | Region | Mean dRGB | >15 (%) | Đánh giá |
|---|---|---|---|---|---|
| `S12` | light | full | `12.11` | `9.71%` | Khớp sát Figma, không cắt/chồng chữ |
| `S12` | dark | full | `13.10` | `10.92%` | Khớp sát Figma, EasyMode sạch |
| `S13` | light | top | `25.24` | `24.93%` | Dữ liệu Hero đến trực tiếp từ `C04` (`FakeG2DataSource` hiển thị `Demo A`) |
| `S13` | light | nav | `116.34` | `61.03%` | Sai khác artifact: file Figma `S13_light.png` gắn pill nav tối, còn app light theme dùng pill sáng mờ khớp `GlueckTheme` |
| `S13` | light | scroll | `17.01` | `10.78%` | Khớp layout Figma; thêm card đồng bộ T03 gọn phía dưới fold |
| `S13` | dark | top | `24.90` | `25.83%` | Dữ liệu động từ `C04`/`C06`/`C07`/`C24` |
| `S13` | dark | nav | `16.23` | `17.79%` | Khớp sát Figma dark nav |
| `S13` | dark | scroll | `19.03` | `24.07%` | Sạch ở cả Normal & EasyMode |
| `S15` | light | full | `13.77` | `9.79%` | Khớp sát Figma |
| `S15` | dark | full | `13.48` | `10.93%` | Khớp sát Figma, EasyMode sạch |
| `S24` | light | full | `116.98` | `52.67%` | Nền MapLibre render đen trong `decorView.draw(Canvas)` (chụp software); bottom sheet, countdown & CTA sạch |
| `S24` | dark | full | `31.90` | `58.55%` | Bottom sheet, countdown & nút hành động đúng token dark |

Ảnh nổi bật đã kiểm tra trực tiếp:
- `S13`: [vi_S13_light_normal.png](visual-review/android/vi_S13_light_normal.png), [vi_S13_light_normal_scroll.png](visual-review/android/vi_S13_light_normal_scroll.png), [vi_S13_dark_normal.png](visual-review/android/vi_S13_dark_normal.png), [vi_S13_light_easy.png](visual-review/android/vi_S13_light_easy.png)
- `S12`: [vi_S12_light_normal.png](visual-review/android/vi_S12_light_normal.png), [vi_S12_dark_easy.png](visual-review/android/vi_S12_dark_easy.png)
- `S15`: [vi_S15_light_normal.png](visual-review/android/vi_S15_light_normal.png), [vi_S15_dark_easy.png](visual-review/android/vi_S15_dark_easy.png)
- `S24`: [vi_S24_light_normal.png](visual-review/android/vi_S24_light_normal.png), [vi_S24_light_easy.png](visual-review/android/vi_S24_light_easy.png), [vi_S24_dark_easy.png](visual-review/android/vi_S24_dark_easy.png)
- `T03` Emulator dialog: [t03_sync_conflict_dialog.png](emulator/t03_sync_conflict_dialog.png)

> **Lưu ý trung thực về bằng chứng Emulator:**
> 1. Trong `emulator/t03_sync_conflict_dialog.png`, `SyncConflictDialog` thật (`emergency_card · Gốc 1 / Máy chủ 2`, `Bản trên máy`, `Giữ bản trên máy`, `Dùng bản máy chủ`) hiển thị đúng phía sau popup hệ thống `System UI isn't responding` của AVD (do áp lực RAM host khi chạy đồng thời emulator API 37). Test `FirestoreEmulatorSyncTest` vẫn hoàn tất toàn bộ assertion (`rev 1 → conflict rev 2 → KEEP_LOCAL → rev 3 → signOut cleanup`) và trả `OK (1 test)`.
> 2. Các luồng tương tác riêng lẻ trên UI ở chế độ `EMULATOR` (profile switcher `S13`, Sharesheet PDF + stale `S12`, kill-app restore `S15`, dialog cảnh báo `S24`) chưa chụp bộ ảnh `EMULATOR` riêng; các hành vi này được xác thực qua JVM unit test (`67/67`), `GlueckDatabaseMigrationTest` (`OK`), `G5RouteCaptureTest` (`OK 26/26`, bao gồm `acceptC12EmergencyCardFlows` & `acceptC15TrustedReadingFlows`), và `FirestoreEmulatorSyncTest` (`OK`).

---

## 5. Checklist 5 điểm Issue #127 & tuân thủ hợp đồng

1. **S13 (`LiveFamilyHomeRepository`):** Đã bind `LiveFamilyHomeRepository` trong `G5DiModule` cho `EMULATOR`/`FIREBASE` (loại bỏ binding `UnavailableFamilyHomeRepository`). Tổng hợp & khử trùng qua contract `C04`, `C06`, `C07`, `C24`, `T03`; đồng bộ `activeProfileId` ngược về `T01`; lắng nghe `C02` `accessChecker.observeAccessChanged(uid)`; dọn sạch state khi đổi hồ sơ/đăng xuất.
2. **C12 (`EmergencyCardViewModel` / `FirestoreIceCardSource`):** Bỏ chuỗi `"fixture C12"`; gọi `ShortReportRenderer.renderCompactPdf(...)` xuất PDF thật trong RAM + cache nội bộ qua `G5ReportFileProvider` (`${applicationId}.c12.report`) có dọn cache khi đăng xuất và kiểm tra `canonicalPath`. Nâng cấp `isStaleSource` so sánh timestamp `G2`, `C01` `healthHistory` và `C07` timeline với `sourceUpdatedAtEpochMs`.
3. **C15 (`TrustedReading` + Room v4):** Bổ sung `care_article_reading_state` và `care_topic_preferences` (`GlueckDatabase` v3 → v4, `MIGRATION_3_4`), lưu bookmark, vị trí cuộn, tùy chọn *"Ẩn / Ít bài như thế này"*, lý do gợi ý, từ chối nguồn thiếu `sourceOrganization`, dọn sạch khi đăng xuất.
4. **T03 & S24:** Dùng `FirestoreEmergencyCardSyncAdapter` thật cho `EMULATOR`/`FIREBASE`. Trên `S13`, nút **"Kiểm tra"** gọi `syncNow()` (chỉ flush hàng đợi thật, tuyệt đối không chèn dữ liệu giả vào Firestore); `KEEP_LOCAL` kiểm tra đầy đủ `conflictCount`, `forbiddenCount`, `retryableCount`; dùng `SYNC_CONFLICT_ENTITY_ID = "ice-card-sync"` để không ghi đè `emergency_card/default`. Trên `S24`, thêm xác thực tọa độ WGS-84 hữu hạn, cảnh báo không thể thu hồi cho liên kết tĩnh Google Maps / Sharesheet, thông báo lỗi khi `point == null` và tự đóng dialog khi đổi/dừng phiên.
5. **Stub grep check:**
   ```text
   app/src/main/java/com/glueck/app/features/g5_experience_location/data/FakeG5Repositories.kt:594:object DemoConflictSyncAdapter : SyncAdapter {
   app/src/main/java/com/glueck/app/features/g5_experience_location/data/UnavailableG5Sources.kt:38:internal object UnavailableFamilyHomeRepository : FamilyHomeRepository {
   app/src/main/java/com/glueck/app/features/g5_experience_location/di/G5DiModule.kt:14:import com.glueck.app.features.g5_experience_location.data.DemoConflictSyncAdapter
   app/src/main/java/com/glueck/app/features/g5_experience_location/di/G5DiModule.kt:98:                adapters = mapOf(DemoConflictSyncAdapter.entityType to DemoConflictSyncAdapter),
   ```
   - Zero `"fixture C12"`.
   - `UnavailableFamilyHomeRepository` không còn được bind ở bất kỳ nhánh DI nào.
   - `DemoConflictSyncAdapter` chỉ nằm trong nhánh `DataSourceMode.FAKE` của `G5DiModule.kt`.

---

## 6. Lệnh tái tạo kiểm thử

```powershell
# 1. Unit tests, lint, APKs
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest

# 2. Visual review (cấp tọa độ giả trước khi chạy để S24 nhận fix tức thì)
adb -s emulator-5554 emu geo fix 106.6602 10.7626
.\scripts\run_visual_review.ps1 -Screens S12,S13,S15,S24 -TestClass com.glueck.app.review.G5RouteCaptureTest -RequireEasy -SkipBuild -OutputDir docs/reviews/issue-127/visual-review

# 3. Room v2 -> v4 migration test
adb -s emulator-5554 shell am instrument -w -e class com.glueck.app.core.database.GlueckDatabaseMigrationTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner

# 4. Firebase Auth + Firestore Emulator sync test (tạm đặt USE_FIREBASE_EMULATOR=true, cần JDK 25)
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
cd firebase; firebase emulators:start --project glueck-app-60a0d --only auth,firestore
# Terminal khác:
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon
adb -s emulator-5554 install -r -t app\build\outputs\apk\debug\app-debug.apk
adb -s emulator-5554 install -r -t app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
adb -s emulator-5554 shell pm grant com.glueck.app android.permission.ACCESS_LOCAL_NETWORK
adb -s emulator-5554 shell am instrument -w -e class com.glueck.app.features.g5_experience_location.FirestoreEmulatorSyncTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```

> **Ghi chú kỹ thuật:** `G5RouteCaptureTest.captureS24` (dòng 278) đang dùng `waitUntil(5_000L)`, ngắn hơn worst-case `7.5s` của `LocationHelpers.getCurrentPointOrNull`. Không sửa file test ngoài phạm vi Issue #127 trong PR này; có thể tăng timeout ở PR dọn test sau.
