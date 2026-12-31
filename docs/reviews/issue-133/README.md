# Issue #133 — Bằng chứng kiểm thử & review giao diện G5 (`C13-Glance`, `C14-Voice/Gemini`, `C15-AI`)

- **Issue:** `tkien-ngdinh/Glueck#133` — `[G5 / C13-Glance, C14 & C15-AI] Xây Jetpack Glance AppWidget 2 bố cục, nối thật Trợ lý tiếng Việt C14 (STT/TTS + Render Gemini) & tóm tắt AI C15`
- **Branch:** `feat/133-c13-glance-widget-c14-voice-gemini-c15-ai` (tạo từ `main` @ `3c08c8f`)
- **Chủ task:** Diệp (`@bicdiep`) · **Reviewer cố định (1-1):** Quỳnh (`@doquynh1`)

---

## 1. Đối chiếu Frame Figma (Nguồn → Đích V2)

- **File chuẩn nhóm:** [Glueck Android · Bản triển khai](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=2061-2)
- **Section V2 đã duyệt:** [`Issue #133 - C13, C14 & C15 (Sáng & Tối)` (`node-id=3261-1822`)](https://www.figma.com/design/2Vbh4lukNRRKH7iwZkuGGT/Glueck?node-id=3261-1822) (`X=6900, Y=11600, W=3023, H=2130`, 2 hàng × 3 cặp Sáng/Tối)
- **File import gốc (Drafts):** [Glueck-Issue133-C13-C14-C15-v2](https://www.figma.com/design/w4Qngh7ZjJ3SOJgOXUYmdi/Glueck-Issue133-C13-C14-C15-v2?node-id=134-1) *(các bản nháp cũ `3245-1210` và `3260-1210` đã bị xóa)*

| Mã màn / trạng thái | Nguồn Glueck kế thừa | Hàng / Cột trên Section `3261-1822` | Triển khai Compose / Glance |
| --- | --- | --- | --- |
| **`C13-WIDGET`** (Sáng / Tối) | `S13` (`2062:1615`/`2062:2012`), `S16` (`2062:6451`/`2062:6549`) | Hàng 1 · Cặp 1 (`Compact 2×2` + `Wide 4×2` + Khóa/Đăng xuất) | `GlueckHomeAppWidget.kt`, `GlueckHomeWidgetReceiver.kt` |
| **`C13-WIDGET-CONFIG`** (Sáng / Tối) | `S16` (`2062:6451`/`2062:6549`), `S12` (`2062:1389`/`2062:1500`) | Hàng 1 · Cặp 2 (Preview mesh + chọn hồ sơ `OWNER` + tabs + switches) | `GlueckWidgetConfigActivity.kt` |
| **`S15-AI-SUMMARY`** (Sáng / Tối) | `S15` (`2062:6173`/`2062:6312`) | Hàng 1 · Cặp 3 (Thẻ `Gợi ý AI` + `Đã lưu ngoại tuyến` + disclaimer) | `TrustedReadingScreen.kt` |
| **`S14-VOICE`** (Sáng / Tối) | `S14` (`2062:5867`/`2062:6018`) | Hàng 2 · Cặp 1 (Đã chỉnh chống chồng chữ header card, thêm STT/TTS & 4 lối tắt) | `AssistantScreen.kt` |
| **`S14-CONSENT-OFF`** (Sáng / Tối) | `S14` + `S15`/`S16` | Hàng 2 · Cặp 2 (Cổng fail-closed C16 + 4 lối tắt ngoại tuyến) | `AssistantScreen.kt` (`ConsentOffContent`) |
| **`S14-MEDICAL-REFUSAL`** (Sáng / Tối) | `S14` + `S12` ICE card | Hàng 2 · Cặp 3 (Từ chối y khoa QA-06, không tạo hành động tự động) | `AssistantScreen.kt` (`MedicalRefusalCard`) |

---

## 2. Môi trường kiểm thử AVD

Xem [device_env.txt](visual-review/device_env.txt):

- **Device:** `emulator-5554` (`x86_64`, `API 37`)
- **Display:** `1080×2400`, `420 dpi`, `font_scale=1.0`
- **Locale:** `device_locale=vi-VN`, `app_locale=[vi-VN]`
- **Fingerprint:** `google/sdk_gphone64_x86_64/emu64xa:17/CE2A.260420.051.A2/16418371:user/release-keys`

---

## 3. Kết quả build, kiểm thử & rà soát bảo mật

| Hạng mục | Kết quả | Chi tiết |
| --- | --- | --- |
| `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest` | **PASS** | `BUILD SUCCESSFUL` (`0` lỗi, **`0` cảnh báo compiler**) |
| Unit tests (`:app:testDebugUnitTest`) | **PASS** | **`641/641`** (`77` suite, `0` fail, `0` error, `0` skip); riêng `g5_experience_location`: **`106/106`** |
| Lint (`:app:lintDebug`) | **PASS** | **`0` error** (toàn repo: `354` warning, `4` note; riêng `g5_experience_location`: `4` warning không chặn: `1` `AppBundleLocaleChanges`, `3` `UseKtx`) |
| `G5RouteCaptureTest` (`S13`, `S14`, `S15`) | **PASS** | `OK (12 tests)` trong `50.91s` — **16 PNG** *(chạy trên AVD ở commit trước; lượt sửa review PR `#145` không có AVD đang bật)* |
| `G5RouteCaptureTest#acceptC15TrustedReadingFlows` | **PASS** | `OK (1 test)` trong `12.73s` (`0cb3426`) — [c15_acceptance.log](c15_acceptance.log) |
| `Issue133StatesCaptureTest` (`S14-CONSENT-OFF`, `S14-MEDICAL-REFUSAL`, `S15-AI-SUMMARY`, `C13-WIDGET-CONFIG`) | **PASS** | `OK (14 tests)` trong `89.30s` (`0cb3426`) — **14 PNG** — [states_capture.log](states_capture.log) |
| `GlueckDatabaseMigrationTest` (Room v2 → v5) | **PASS** | `OK (1 test)` trong `0.206s` — [migration_test.log](migration_test.log) |
| Security & copy grep | **PASS** | `0` hit cho `UnavailableVietnameseAssistantRepository`, `UnavailableLocationShareContract`, `GEMINI_API_KEY`, `PrivacyConsentProvider {` (SAM), `0` dấu `·` trong `widget/`, `ui/assistant/`, `ui/reading/` |

### Lỗi thật phát hiện & sửa tận gốc khi chạy trên AVD

1. **Kotlin SAM `Result<Boolean>` double-boxing (`ClassCastException: kotlin.Result cannot be cast to java.lang.Boolean`):**
   - Trong `G1DiModule.kt:227`, `PrivacyConsentProvider { repository.aiConsent() }` (chuyển đổi SAM của `fun interface` có `suspend fun` trả `Result<Boolean>`) phát sinh lệnh `kotlin/Result.box-impl` thừa, gây bọc kép `Result(Result(false))` khi gọi từ `AssistantViewModel` (mọi chế độ `FAKE`/`EMULATOR`/`FIREBASE`) và ảnh hưởng cả `RenderGeminiAssistantRepository`.
   - **Khắc phục:** đổi sang `object : PrivacyConsentProvider` trong `G1DiModule.kt`, bỏ lambda bọc `consentCheck` trong `AssistantViewModel.kt`, kiểm chứng bằng `javap -c -p` (`0` lệnh `Result.box-impl`) và thêm unit test hồi quy `g1DiProviderReturnsUnboxedBooleanToAssistantViewModel()` trong `AssistantViewModelTest.kt`.
2. **S15 EasyMode bị cắt nhãn nút hành động:**
   - Trong `vi_S15_light_easy.png`, hàng 4 nút (`Đọc`, `Nghe đọc`, `Mở nguồn`, `Tóm tắt AI`) xếp 1×4 khiến 3 nút sau bị `...`.
   - **Khắc phục:** thêm `ReadingActionPillGroup` trong `TrustedReadingScreen.kt` để riêng EasyMode xếp lưới **2×2** (giữ nguyên 1×4 ở Normal).
3. **`GlueckWidgetConfigActivity` đồng bộ theme trong app:**
   - Inject `ThemeModeManager` để màn cấu hình widget đổi Sáng/Tối đồng bộ với cài đặt trong ứng dụng (không chỉ theo `isSystemInDarkTheme()`).
4. **Hồi quy `androidTest` cũ:**
   - Cập nhật `Issue127EmulatorEvidenceTest.kt` truyền `NoOpAiGatewayClient` và `object : PrivacyConsentProvider` tường minh cho constructor `FirestoreCareArticleRepository`.
5. **Bản vá củng cố sau tự re-review PR `#145`:**
   - **C15 C16 consent gate (`FirestoreCareArticleSource.kt`):** kiểm tra `PrivacyConsentProvider.aiConsent()` fail-closed (`AiConsentRequiredException`) trước khi gọi Render AI (vẫn trả bản cache Room hợp lệ khi `!forceRefresh`). Thêm test hồi quy trong `ArticleAiSummaryCacheTest.kt`.
   - **C13 widget re-login & `LOCKED_NO_ACCESS` (`GlueckHomeAppWidget.kt`):** thêm `resolveRenderedWidgetSnapshot(...)` đọc phiên đăng nhập hiện tại từ `AuthRepository` để chuyển widget sau đăng xuất/đăng nhập lại (hoặc mất quyền) về `NEEDS_CONFIG` mở `GlueckWidgetConfigActivity`; thêm stale badge trên Compact `2×2` (`g5_widget_stale_short`) và nâng chiều cao `WidgetPillButton` lên `44.dp`. Thêm test hồi quy trong `WidgetSnapshotBuilderTest.kt`.
   - **TTS & giọng nói (`G5TtsSpeaker.kt`, `AssistantScreen.kt`, `TrustedReadingScreen.kt`, `AssistantVoiceController.kt`, `AssistantViewModel.kt`):** gọi `onUtteranceFinished` trên main thread cả khi mất `AudioFocus`; đổi `LaunchedEffect` sang khóa `speakingMessageId` / `speakingId` kèm `rememberUpdatedState` để tránh đọc lại từ đầu khi state cập nhật; hiện thông báo khi bị từ chối quyền micro hoặc thiếu TTS (`g5_s14_tts_unavailable`).
   - **C14 QA-06 (`RenderGeminiAssistantRepository.kt`):** từ chối cục bộ ngay lập tức (0 lượt gọi mạng, chạy được ngoại tuyến) khi phát hiện câu hỏi rủi ro lâm sàng; chỉ đặt `safetyFiltered` theo cờ phản hồi Render/QA-06 chứ không bật cho lỗi kỹ thuật như đề xuất hết hạn. Thêm test hồi quy trong `RenderGeminiAssistantRepositoryTest.kt`.
   - **Dọn dẹp (`WidgetConfigStore.kt`, `GlueckWidgetLifecycle.kt`):** chuyển 5 lời gọi `SharedPreferences.edit()` sang KTX `prefs.edit { ... }` (giảm cảnh báo `UseKtx` của G5 từ `8 → 3`) và cập nhật KDoc cũ.
   - **Giữ nguyên `GlueckApp.kt` (`forceEnterApp = target != null`):** tránh bỏ qua cổng xác minh email/hồ sơ trong `LaunchFlow.kt`; người dùng đã đăng nhập vẫn bỏ qua splash và chờ `NavHost` gắn xong trước khi điều hướng deep-link.
6. **Xử lý review của `@doquynh1` trên PR `#145` (`pullrequestreview-6567566340`):**
   - **C13 pin callback, unique URI & refresh (`GlueckWidgetConfigActivity.kt`, `GlueckHomeWidgetReceiver.kt`, `WidgetDeepLink.kt`, `GlueckHomeAppWidget.kt`, `AndroidManifest.xml`):** thêm `GlueckWidgetPinResultReceiver` (`exported="false"`) nhận `PendingIntent` `successCallback` từ `requestPinAppWidget` để lưu cấu hình + enqueue WorkManager + refresh ngay khi launcher trả `EXTRA_APPWIDGET_ID` mới; gắn URI `glueck://widget/$appWidgetId/${screenId.name}` chống đè `PendingIntent` giữa 2 nút Wide Widget; siết allowlist `WIDGET_ALLOWED_SCREENS` (`S04`, `S06`, `S07`, `S12`, `S13`, `S24`); gắn `RefreshWidgetActionCallback` cho banner stale (Wide & Compact) và override `onUpdate()` gọi `enqueueImmediateRefresh`.
   - **Chống `"null"` trong JSON Render (`RenderAiGatewayClient.kt`):** thêm `JSONObject.optNonNullString(...)` dùng cho toàn bộ parser `/ai/assistant` và `/ai/summarize` kèm test hồi quy trong `RenderAiGatewayClientTest.kt`.
   - **TTS/STT concurrency & lifecycle (`G5TtsSpeaker.kt`, `AssistantVoiceController.kt`):** chống `engine == null` nếu `OnInitListener` chạy đồng bộ, thêm `@Volatile` + `focusLock`, gọi `abandonFocusLocked` trước khi xin focus mới; bỏ qua `SpeechRecognizer.onError` khi không còn ở trạng thái `Listening`.
   - **An toàn QA-06 & song song hóa (`RenderGeminiAssistantRepository.kt`):** truyền `clinicalRiskDetected = isClinicalRisk || response.safetyFiltered` vào `validateProposal`; `CHECK_CABINET_STOCK` từ chối `Forbidden` nếu `householdId` trống; sửa `buildSafeReplyText` không sinh `\n` đầu đoạn khi `rawReply` rỗng; chạy song song 3 nhánh `buildMinimalContext()` bằng `coroutineScope { async { ... } }`.
   - **Hoàn thiện & dọn mã:** `voiceLanguageTag` theo `LocalConfiguration.current`, `TrustedReadingViewModel.requestAiSummary()` dùng `try/finally` + `clearConsentErrors()` khi `ON_RESUME`, dùng hằng `MIN_ARTICLE_SUMMARY_BODY_CHARS`, xóa file chết `UnavailableG5Sources.kt`, thêm test allowlist + `GlueckWidgetCoordinator.wipeAllWidgetsOnLogout()` trong `WidgetSnapshotBuilderTest.kt`.
   - **Giữ nguyên `pushUpdateToAllWidgets()` khi `configs.isEmpty()` trong `GlueckWidgetCoordinator.refreshAllWidgets()`:** cần thiết để sau đăng xuất rồi đăng nhập lại, `GlueckHomeAppWidget.provideGlance()` chạy lại và chuyển widget từ `LOCKED_SIGNED_OUT` sang `NEEDS_CONFIG`.

---

## 4. Báo cáo visual review (`S13`, `S14`, `S15` — 16 PNG)

Báo cáo HTML đầy đủ: [visual-review/diff/index.html](visual-review/diff/index.html)

| Screen | Theme | Region | Mean dRGB | >15 (%) | Đánh giá & Sai khác có chủ đích |
| --- | --- | --- | --- | --- | --- |
| `S13` | light | top | `25.24` | `24.93%` | Dữ liệu Hero động từ `C04` (`Demo A`) |
| `S13` | light | nav | `116.34` | `61.03%` | Sai khác có chủ đích đã duyệt từ PR #89: pill sáng kính mờ trên Light theme |
| `S13` | light | scroll | `16.93` | `11.09%` | Thêm thẻ `Tiện ích màn hình chính` (`Cấu hình`) dưới thẻ T03 (dưới fold) |
| `S13` | dark | top | `24.90` | `25.83%` | Khớp token dark |
| `S13` | dark | nav | `16.23` | `17.79%` | Khớp Figma dark nav |
| `S13` | dark | scroll | `19.64` | `26.97%` | Thẻ `Tiện ích màn hình chính` đồng nhất ngôn ngữ S13 |
| `S14` | light | full | `40.10` | `28.11%` | Đã sửa chống chồng chữ ở header card `3 mục · cần xác nhận` / `Chưa thực hiện`; thêm badge `Dữ liệu mẫu`, nút `Nghe đọc`, 4 lối tắt ngoại tuyến & ghi chú STT trước khi gửi |
| `S14` | dark | full | `35.57` | `31.18%` | Khớp Figma V2 `S14-VOICE` Dark, sạch 1 lượt hội thoại, đủ 4 lối tắt ngoại tuyến |
| `S15` | light | full | `13.67` | `9.71%` | Thêm nút `Tóm tắt AI` thứ 4; Normal 1×4 sạch, EasyMode 2×2 không cắt chữ |
| `S15` | dark | full | `13.43` | `10.79%` | Khớp sát Figma S15 Dark |

---

## 5. Bằng chứng trạng thái mới của Issue `#133` (14 PNG sạch, 0 popup hệ thống)

| Trạng thái | Light Normal | Dark Normal | Light Easy | Dark Easy | Kiểm chứng |
| --- | --- | --- | --- | --- | --- |
| **`S14-CONSENT-OFF`** | [light](states/vi_S14-CONSENT-OFF_light_normal.png) | [dark](states/vi_S14-CONSENT-OFF_dark_normal.png) | [light_easy](states/vi_S14-CONSENT-OFF_light_easy.png) | [dark_easy](states/vi_S14-CONSENT-OFF_dark_easy.png) | Cổng fail-closed C16, CTA `Mở Quyền riêng tư`, 4 lối tắt ngoại tuyến |
| **`S14-MEDICAL-REFUSAL`** | [light](states/vi_S14-MEDICAL-REFUSAL_light_normal.png) | [dark](states/vi_S14-MEDICAL-REFUSAL_dark_normal.png) | — | — | Thẻ an toàn QA-06 viền đỏ coral, **không có nút `Xác nhận` tự động** |
| **`S15-AI-SUMMARY`** | [light](states/vi_S15-AI-SUMMARY_light_normal.png) | [dark](states/vi_S15-AI-SUMMARY_dark_normal.png) | [light_easy](states/vi_S15-AI-SUMMARY_light_easy.png) | [dark_easy](states/vi_S15-AI-SUMMARY_dark_easy.png) | Nạp lại cache sau khi tạo mới `TrustedReadingViewModel`, hiện đủ `Gợi ý AI` & `Đã lưu ngoại tuyến` |
| **`C13-WIDGET-CONFIG`** | [light](states/vi_C13-WIDGET-CONFIG_light_normal.png) | [dark](states/vi_C13-WIDGET-CONFIG_dark_normal.png) | [light_easy](states/vi_C13-WIDGET-CONFIG_light_easy.png) | [dark_easy](states/vi_C13-WIDGET-CONFIG_dark_easy.png) | Preview hero mesh, chỉ hồ sơ `OWNER`, tab `Nhỏ (2x2)` / `Rộng (4x2)`, switch ẩn thông tin, nút `Ghim tiện ích` |

---

## 6. Danh sách kiểm thử trên máy thật (`Cần máy thật`)

Những luồng phụ thuộc launcher, phần cứng micro/TTS và backend Render thật cần chạy xác nhận trên thiết bị Android thật khi review cùng `@doquynh1`:

- [ ] **Widget `C13` trên launcher thật:** ghim cả 2 cỡ `2×2` và `4×2` từ màn hình chính hoặc qua nút `Ghim tiện ích` trong `S13`, kiểm tra hiển thị `lastUpdated` và ẩn tên thuốc mặc định.
- [ ] **Widget `C13` sau khởi động lại & đăng xuất:** tắt/mở lại máy kiểm tra widget còn cấu hình hợp lệ; bấm **Đăng xuất** kiểm tra widget chuyển ngay về trạng thái khóa/trống (`LOCKED_SIGNED_OUT`).
- [ ] **Widget `C13` deep-link:** chạm vào widget khi đổi quyền/thu hồi quyền để xác nhận `WidgetDeepLinkVerifier` kiểm quyền lại tại thời điểm mở.
- [ ] **`S14` chế độ `FIREBASE` + Render Gemini:** xác nhận khi `aiConsent = false` không gửi mạng; bật consent ở `S16`; bấm micro nói tiếng Việt (`SpeechRecognizer`) → chữ điền vào ô nhập và sửa được trước khi gửi → gọi `POST /ai/assistant` trên Render → nghe đọc TTS (dừng khi mất `AudioFocus`/đổi hồ sơ/thoát màn) → bấm **Xác nhận** thực thi thật; thử câu hỏi đòi chẩn đoán/tăng liều để kiểm QA-06.
- [ ] **`S15` chế độ `FIREBASE` + offline cache:** gọi `POST /ai/summarize`, ngắt mạng, đóng mở lại app và xác nhận bản tóm tắt AI vẫn đọc được từ Room v5 (`Đã lưu ngoại tuyến`) và fallback đúng về trích đoạn gốc khi bài quá ngắn/thiếu consent/lỗi mạng.

---

## 7. Lệnh tái tạo kiểm thử cho reviewer

```powershell
# 1. Build, Unit Tests, Lint
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest

# 2. Visual review S13, S14, S15 (AVD API 37, 1080x2400, 420 dpi)
.\scripts\run_visual_review.ps1 -Serial emulator-5554 -Screens S13,S14,S15 `
  -TestClass "com.glueck.app.review.G5RouteCaptureTest#s13LightNormal,com.glueck.app.review.G5RouteCaptureTest#s13DarkNormal,com.glueck.app.review.G5RouteCaptureTest#s13LightEasy,com.glueck.app.review.G5RouteCaptureTest#s13DarkEasy,com.glueck.app.review.G5RouteCaptureTest#s14LightNormal,com.glueck.app.review.G5RouteCaptureTest#s14DarkNormal,com.glueck.app.review.G5RouteCaptureTest#s14LightEasy,com.glueck.app.review.G5RouteCaptureTest#s14DarkEasy,com.glueck.app.review.G5RouteCaptureTest#s15LightNormal,com.glueck.app.review.G5RouteCaptureTest#s15DarkNormal,com.glueck.app.review.G5RouteCaptureTest#s15LightEasy,com.glueck.app.review.G5RouteCaptureTest#s15DarkEasy" `
  -RequireEasy -SkipBuild -OutputDir docs/reviews/issue-133/visual-review

# 3. C15 acceptance, Room v2 -> v5 migration & 14 state captures
adb -s emulator-5554 shell am instrument -w -e class com.glueck.app.review.G5RouteCaptureTest#acceptC15TrustedReadingFlows com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s emulator-5554 shell am instrument -w -e class com.glueck.app.core.database.GlueckDatabaseMigrationTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s emulator-5554 shell am instrument -w -e class com.glueck.app.review.Issue133StatesCaptureTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
```
