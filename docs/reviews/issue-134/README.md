# Bằng chứng nghiệm thu issue #134 (PR #148)

- **Ngày chạy kiểm chứng:** 31/12/2026
- **Thiết bị chính (chuẩn `docs/UI_VISUAL_REVIEW.md`):** AVD `Pixel_8` (`sdk_gphone16k_x86_64`), **API 37, 1080×2400 px, 420 dpi** ([device_env.txt](pixel8-api37/device_env.txt))
- **Thiết bị thật đối chiếu:** Xiaomi Redmi `23117RA68G` (`emerald_global`), **API 36, 1080×2400 px, 440 dpi** ([device_env.txt](redmi-api36/device_env.txt))
- **Môi trường:** Firebase Emulators (`auth :9099`, `firestore :8080`, `storage :9199`) + standalone Node backend (`:8081`).

## 1. Kết quả kiểm tra tự động (sau khi sửa review vòng 2 của `@bicdiep`)

| Lệnh / Bộ kiểm thử | Kết quả |
|---|---|
| `functions` `npm test` (`tsc` + unit tests) | **86/86 PASS** (gồm regression `#148 r2 Blocker 1`: `EXTERNAL_HELPER(eng-A)` bị chặn `403` khi tạo kênh `FAMILY`) |
| `firebase/tests/c25_full.rules.test.mjs` | **4/4 PASS** |
| Live security E2E (`c25_r2_security_e2e.mjs` — `profile_grants` thật + `:9099` + `:8080` + `:8081`) | **5/5 PASS** (`EXTERNAL_HELPER(eng-A)` → `403` trên `FAMILY` và `eng-B`, `200` trên `eng-A`; `FAMILY_MEMBER` → `200` trên `FAMILY`; `DOCUMENT_REF` spoof `CARE_CHAT` → `403 RECIPIENT_MISSING_SCOPE`) |
| `:app:testDebugUnitTest` (G1 + G3) | **30 suite, 270 test, 0 fail, 0 error** |
| `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest` | **BUILD SUCCESSFUL** |
| `Pixel_8` (API 37) `G3TrackingMigrationTest` + `C06PdfInstrumentedTest` + `Issue134RedmiE2ETest` | **PASS** (`Issue134RedmiE2ETest` solo: `OK (1 test)` / `52.4s`) |
| `Redmi 23117RA68G` (API 36) `G3TrackingMigrationTest` + `C06PdfInstrumentedTest` + `Issue134RedmiE2ETest` | **PASS** (`Issue134RedmiE2ETest` solo: `OK (1 test)` / `48.7s`) |

## 2. Đối chiếu Figma vs Android (`Pixel_8` API 37)

| Màn / trạng thái | Figma | Ảnh đối chiếu 4 cột (Figma / Android / 50% Overlay / 3× \|ΔRGB\|) | Chỉ số |
|---|---|---|---|
| `S25` · Danh sách kênh | `3378:1211` ([PNG](figma/s25_list_figma.png)) | [s25_list_light_diff.png](diff/s25_list_light_diff.png) | mean ΔRGB `22.7`, `>15: 20.6%` (lệch chủ yếu do status bar thật & dữ liệu trống) |
| `S25` · Phòng chat Live & Reply | `3378:1317` ([PNG](figma/s25_chat_figma.png)) | [s25_chat_reply_light_diff.png](diff/s25_chat_reply_light_diff.png) | mean ΔRGB `17.4`, `>15: 17.6%` (lệch chủ yếu do status bar thật & dữ liệu E2E) |

Mở báo cáo HTML cục bộ tại [diff/index.html](diff/index.html).

## 3. Bộ ảnh `Pixel_8` (API 37 · tiếng Việt) & `Redmi 23117RA68G` (API 36 · tiếng Anh)

| Màn / trạng thái | Sáng | Tối | EasyMode |
|---|---|---|---|
| `S25` · Danh sách kênh (`Pixel_8` API 37) | [s25_list_light.png](pixel8-api37/s25_list_light.png) | [s25_list_dark.png](pixel8-api37/s25_list_dark.png) | [s25_list_easy.png](pixel8-api37/s25_list_easy.png) |
| `S25` · Phòng chat Live (`Pixel_8` API 37) | [s25_chat_light.png](pixel8-api37/s25_chat_light.png) | [s25_chat_dark.png](pixel8-api37/s25_chat_dark.png) | [s25_chat_easy.png](pixel8-api37/s25_chat_easy.png) |
| `S25` · Trả lời trích dẫn (`Pixel_8` API 37) | [s25_chat_reply_light.png](pixel8-api37/s25_chat_reply_light.png) | — | — |
| `S06` · Hành trình khám (`Pixel_8` API 37) | [s06_visit_light.png](pixel8-api37/s06_visit_light.png) | [s06_visit_dark.png](pixel8-api37/s06_visit_dark.png) | [s06_visit_easy.png](pixel8-api37/s06_visit_easy.png) |
| `S06` · PDF Viewer kèm mục 6 C21 (`Pixel_8` API 37) | [s06_pdf_viewer.png](pixel8-api37/s06_pdf_viewer.png) | — | — |
| `S06` · PDF Viewer EN kèm mục 6 C21 (`Redmi` API 36) | [s06_pdf_viewer.png](redmi-api36/s06_pdf_viewer.png) | — | — |

*(Ghi chú: `s06_pdf_viewer.png` ở cả 2 thư mục được giữ từ lần chụp đã render xong trang PDF C21 vì `VisitScreen.kt` không thay đổi trong vòng sửa cuối; ảnh `s25_*` và `s06_visit_*` được chụp mới trực tiếp trên commit vòng 2.)*

## 4. Hạng mục cần xác nhận / kiểm thử cloud ngoài phạm vi tự động

- Chờ `@nguyenthanhhauyen` xác nhận đồng ý mở allowlist MIME & trần `20 MiB` riêng cho `CareScope.CARE_CHAT` trong `g1_profile_comms`.
- Chờ `@doquynh1` xác nhận `firebase/firestore.rules` (`channelOpenTo`), `functions/src/g4_push/pushCore.ts`, `functions/src/g4_storage/storageCore.ts`.
- Render backend `https://glueck.onrender.com/healthz` đang trả `502` — sau khi redeploy cần test thực tế 2 tài khoản đồng thời cho luồng gọi C11 2 chiều và upload/download Supabase media/voice/video.
